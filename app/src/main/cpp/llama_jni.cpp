// Stateless llama.cpp JNI bridge for the expense tracker.
// Each call loads the model, generates one completion, and frees everything.
// SMS parsing is rare (a few messages/day), so cold-load simplicity beats
// a persistent context — no lifecycle, no leaks, no stale state.
#include <jni.h>

#include <algorithm>
#include <chrono>
#include <exception>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

#include <android/log.h>

#include "llama.h"

#define LOG_TAG "expensellama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int kCtxSize = 1024;  // 2-shot verdict prompt is ~450 tokens; keep
                                // headroom small so the compute buffer stays
                                // ~100MB (a 2048-wide batch blew past 500MB
                                // and got LMK-killed on 2GB devices).
constexpr int kBatchSize = 512;
constexpr int kUbatchSize = 128;
constexpr const char* kStopTag = "<end_function_call>";

// Cap at 4 threads: a 270M verdict call is tiny, and on 2-vCPU devices
// (or the emulator) 8 threads starve the UI thread into an ANR.
unsigned clip_threads() {
    unsigned hw = std::thread::hardware_concurrency();
    if (hw == 0) return 2;
    return std::min(hw, 4u);
}

void android_log_cb(enum ggml_log_level level, const char* text, void* /*user_data*/) {
    // Forward warnings/errors only — INFO tensor spam floods logcat.
    if (text == nullptr) return;
    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) {
        LOGE("%s", text);
    }
}

void install_log_once() {
    static bool installed = false;
    if (!installed) {
        llama_log_set(android_log_cb, nullptr);
        installed = true;
    }
}

long long now_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
               std::chrono::steady_clock::now().time_since_epoch())
        .count();
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_minimalist_expenses_ai_LlamaBridge_generateWithGrammar(
    JNIEnv* env, jobject /*thiz*/, jstring jModelPath, jstring jPrompt,
    jint jMaxTokens, jstring jGrammar, jstring jGrammarRoot) {
    const char* model_path = env->GetStringUTFChars(jModelPath, nullptr);
    const char* prompt = env->GetStringUTFChars(jPrompt, nullptr);
    if (model_path == nullptr || prompt == nullptr) {
        if (model_path != nullptr) env->ReleaseStringUTFChars(jModelPath, model_path);
        if (prompt != nullptr) env->ReleaseStringUTFChars(jPrompt, prompt);
        return nullptr;
    }
    const int max_tokens = (jMaxTokens > 0 && jMaxTokens < 512) ? (int) jMaxTokens : 200;
    std::string model_path_s(model_path);
    std::string prompt_s(prompt);
    env->ReleaseStringUTFChars(jModelPath, model_path);
    env->ReleaseStringUTFChars(jPrompt, prompt);

    std::string grammar_s;
    std::string grammar_root_s = "root";
    if (jGrammar != nullptr) {
        const char* g = env->GetStringUTFChars(jGrammar, nullptr);
        if (g != nullptr) {
            grammar_s = g;
            env->ReleaseStringUTFChars(jGrammar, g);
        }
    }
    if (jGrammarRoot != nullptr) {
        const char* gr = env->GetStringUTFChars(jGrammarRoot, nullptr);
        if (gr != nullptr) {
            grammar_root_s = gr;
            env->ReleaseStringUTFChars(jGrammarRoot, gr);
        }
    }

    std::string out;
    bool ok = false;

    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    llama_sampler* smpl = nullptr;

    do {
        try {
            install_log_once();
        const long long t0 = now_ms();
        LOGI("load start: %s", model_path_s.c_str());
        llama_model_params mparams = llama_model_default_params();
        mparams.n_gpu_layers = 0;  // CPU only: deterministic, no vendor blobs
        model = llama_model_load_from_file(model_path_s.c_str(), mparams);
        if (model == nullptr) {
            LOGE("model load FAILED");
            break;
        }
        LOGI("model loaded in %lld ms", now_ms() - t0);
        const llama_vocab* vocab = llama_model_get_vocab(model);

        llama_context_params cparams = llama_context_default_params();
        cparams.n_ctx = kCtxSize;
        cparams.n_batch = kBatchSize;
        cparams.n_ubatch = kUbatchSize;
        const unsigned n_threads = clip_threads();
        cparams.n_threads = (int32_t) n_threads;
        cparams.n_threads_batch = (int32_t) n_threads;
        ctx = llama_init_from_model(model, cparams);
        if (ctx == nullptr) break;

        // NOTE: add_special=false + parse_special=true. The prompt already
        // carries the literal "<bos>" of the FunctionGemma template; parsing
        // it as a special token yields exactly one BOS (double-BOS breaks
        // the fine-tune/base instruction behavior).
        const int n_prompt_guess = (int) prompt_s.size() + 8;
        std::vector<llama_token> prompt_tokens(n_prompt_guess);
        int n_prompt = llama_tokenize(vocab, prompt_s.c_str(), (int32_t) prompt_s.size(),
                                      prompt_tokens.data(), (int32_t) prompt_tokens.size(),
                                      /*add_special=*/false, /*parse_special=*/true);
        if (n_prompt < 0) {
            prompt_tokens.resize((size_t)(-n_prompt));
            n_prompt = llama_tokenize(vocab, prompt_s.c_str(), (int32_t) prompt_s.size(),
                                      prompt_tokens.data(), (int32_t) prompt_tokens.size(),
                                      false, true);
        }
        if (n_prompt < 1 || n_prompt > kCtxSize - max_tokens - 8) break;

        // Chunked prefill: the 3-shot prompt (~550 tokens) exceeds
        // n_batch (512), and llama_decode asserts on oversize batches
        // (ggml_abort → SIGABRT). Feed n_batch-sized pieces with
        // absolute positions; logits only on the final prompt token.
        {
            bool prefill_ok = true;
            for (int off = 0; off < n_prompt; off += kBatchSize) {
                const int n_eval = std::min(kBatchSize, n_prompt - off);
                llama_batch chunk = llama_batch_init(n_eval, 0, 1);
                chunk.n_tokens = n_eval;
                for (int j = 0; j < n_eval; j++) {
                    chunk.token[j] = prompt_tokens[(size_t)(off + j)];
                    chunk.pos[j] = (llama_pos)(off + j);
                    chunk.n_seq_id[j] = 1;
                    chunk.seq_id[j][0] = 0;
                    chunk.logits[j] = (int8_t)((off + j == n_prompt - 1) ? 1 : 0);
                }
                if (llama_decode(ctx, chunk) != 0) {
                    LOGE("prompt decode FAILED at offset %d", off);
                    prefill_ok = false;
                    llama_batch_free(chunk);
                    break;
                }
                llama_batch_free(chunk);
            }
            if (!prefill_ok) break;
        }
        LOGI("prompt decoded: %d tokens, generating up to %d", n_prompt, max_tokens);
        const long long t1 = now_ms();

        auto sparams = llama_sampler_chain_default_params();
        smpl = llama_sampler_chain_init(sparams);
        if (!grammar_s.empty()) {
            llama_sampler* g_smpl = llama_sampler_init_grammar(vocab, grammar_s.c_str(), grammar_root_s.c_str());
            if (g_smpl != nullptr) {
                LOGI("GBNF grammar sampler initialized successfully: %zu bytes, root: %s",
                     grammar_s.size(), grammar_root_s.c_str());
                llama_sampler_chain_add(smpl, g_smpl);
            } else {
                LOGE("GBNF grammar sampler compilation FAILED; falling back to unconstrained");
            }
        }
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());

        out.reserve(512);
        char piece[64];
        for (int i = 0; i < max_tokens; i++) {
            const llama_token tok = llama_sampler_sample(smpl, ctx, -1);
            if (llama_vocab_is_eog(vocab, tok)) break;
            const int n_piece =
                llama_token_to_piece(vocab, tok, piece, sizeof(piece), /*lstrip=*/0, /*special=*/true);
            if (n_piece > 0) out.append(piece, (size_t) n_piece);
            // Stop BEFORE accepting once the terminal tag is in the output.
            // The GBNF root rule is complete at that point, and llama.cpp
            // throws std::runtime_error("Unexpected empty grammar stack...")
            // on the next accept — an uncaught C++ exception aborts the whole
            // process (crash SIGABRT observed on device: accepting
            // <start_function_call> after completion). Breaking here keeps
            // the accepted history and the parsed verdict.
            if (out.find(kStopTag) != std::string::npos) break;
            try {
                llama_sampler_accept(smpl, tok);
            } catch (const std::exception& e) {
                // Defensive net: a grammar edge case ends generation
                // gracefully instead of killing the app. The caller treats a
                // short/absent result as "no verdict" and uses regex.
                LOGW("grammar ended generation early: %s", e.what());
                break;
            }
            // feed the sampled token back for the next step
            llama_token arr[1] = {tok};
            llama_batch next = llama_batch_get_one(arr, 1);
            if (llama_decode(ctx, next) != 0) break;
        }
        ok = !out.empty();
        LOGI("generate done in %lld ms, %zu bytes, ok=%d", now_ms() - t1, out.size(), (int) ok);
        } catch (const std::exception& e) {
            // Last-resort net: no exception may escape this JNI call, because
            // the caller is a coroutine on a background dispatcher and an
            // escaping C++ exception aborts the process. Degrade to
            // "no verdict" so the regex path handles this SMS.
            LOGE("generate aborted: %s", e.what());
            ok = false;
        } catch (...) {
            LOGE("generate aborted: unknown exception");
            ok = false;
        }
    } while (false);

    if (smpl != nullptr) llama_sampler_free(smpl);
    if (ctx != nullptr) llama_free(ctx);
    if (model != nullptr) llama_model_free(model);

    if (!ok) return nullptr;
    return env->NewStringUTF(out.c_str());
}
