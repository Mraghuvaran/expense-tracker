// Session-cached llama.cpp JNI bridge for the expense tracker.
// Caches the loaded model weights across calls in a batch (resync of 100+
// SMS loads weights once instead of 100+ times) while creating a clean
// lightweight context per inference so no stale KV state can leak between
// messages. Thread-safe via std::mutex.
#include <jni.h>

#include <algorithm>
#include <chrono>
#include <exception>
#include <mutex>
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

constexpr int kCtxSize = 1024;
constexpr int kBatchSize = 512;
constexpr int kUbatchSize = 128;
constexpr const char* kDefaultStopTag = "<end_function_call>";

// Session-cached model weights guarded by g_mutex.
std::mutex g_mutex;
llama_model* g_cached_model = nullptr;
std::string g_cached_path;

void unload_cached_locked() {
    if (g_cached_model != nullptr) {
        llama_model_free(g_cached_model);
        g_cached_model = nullptr;
        g_cached_path.clear();
        LOGI("cached model unloaded");
    }
}

long long now_ms();

llama_model* ensure_model_locked(const std::string& path) {
    if (g_cached_model != nullptr && g_cached_path == path) {
        return g_cached_model;
    }
    unload_cached_locked();
    const long long t0 = now_ms();
    LOGI("load start: %s", path.c_str());
    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;  // CPU only: deterministic, no vendor blobs
    llama_model* m = llama_model_load_from_file(path.c_str(), mparams);
    if (m == nullptr) {
        LOGE("model load FAILED");
        return nullptr;
    }
    g_cached_model = m;
    g_cached_path = path;
    LOGI("model loaded in %lld ms (cached)", now_ms() - t0);
    return g_cached_model;
}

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

static jstring run_generate(
    JNIEnv* env,
    const std::string& model_path_s,
    const std::string& prompt_s,
    int max_tokens,
    const std::string& grammar_s,
    const std::string& grammar_root_s,
    const std::string& stop_tag_s,
    bool keep_cached) {
    std::lock_guard<std::mutex> lock(g_mutex);
    std::string out;
    bool ok = false;
    llama_context* ctx = nullptr;
    llama_sampler* smpl = nullptr;

    do {
        try {
            install_log_once();
            llama_model* model = ensure_model_locked(model_path_s);
            if (model == nullptr) break;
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
                if (!stop_tag_s.empty() && out.find(stop_tag_s) != std::string::npos) break;
                try {
                    llama_sampler_accept(smpl, tok);
                } catch (const std::exception& e) {
                    LOGW("grammar ended generation early: %s", e.what());
                    break;
                }
                llama_token arr[1] = {tok};
                llama_batch next = llama_batch_get_one(arr, 1);
                if (llama_decode(ctx, next) != 0) break;
            }
            ok = !out.empty();
            LOGI("generate done in %lld ms, %zu bytes, ok=%d", now_ms() - t1, out.size(), (int) ok);
        } catch (const std::exception& e) {
            LOGE("generate aborted: %s", e.what());
            ok = false;
        } catch (...) {
            LOGE("generate aborted: unknown exception");
            ok = false;
        }
    } while (false);

    if (smpl != nullptr) llama_sampler_free(smpl);
    if (ctx != nullptr) llama_free(ctx);
    if (!keep_cached) unload_cached_locked();

    if (!ok) return nullptr;
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_minimalist_expenses_ai_LlamaBridge_unloadSession(JNIEnv* /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    unload_cached_locked();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_minimalist_expenses_ai_LlamaBridge_generateWithSession(
    JNIEnv* env, jobject /*thiz*/, jstring jModelPath, jstring jPrompt,
    jint jMaxTokens, jstring jGrammar, jstring jGrammarRoot, jstring jStopTag) {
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
    std::string stop_tag_s = kDefaultStopTag;
    if (jGrammar != nullptr) {
        const char* g = env->GetStringUTFChars(jGrammar, nullptr);
        if (g != nullptr) { grammar_s = g; env->ReleaseStringUTFChars(jGrammar, g); }
    }
    if (jGrammarRoot != nullptr) {
        const char* gr = env->GetStringUTFChars(jGrammarRoot, nullptr);
        if (gr != nullptr) { grammar_root_s = gr; env->ReleaseStringUTFChars(jGrammarRoot, gr); }
    }
    if (jStopTag != nullptr) {
        const char* st = env->GetStringUTFChars(jStopTag, nullptr);
        if (st != nullptr) { stop_tag_s = st; env->ReleaseStringUTFChars(jStopTag, st); }
    }
    return run_generate(env, model_path_s, prompt_s, max_tokens, grammar_s, grammar_root_s, stop_tag_s, /*keep_cached=*/true);
}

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
        if (g != nullptr) { grammar_s = g; env->ReleaseStringUTFChars(jGrammar, g); }
    }
    if (jGrammarRoot != nullptr) {
        const char* gr = env->GetStringUTFChars(jGrammarRoot, nullptr);
        if (gr != nullptr) { grammar_root_s = gr; env->ReleaseStringUTFChars(jGrammarRoot, gr); }
    }
    return run_generate(env, model_path_s, prompt_s, max_tokens, grammar_s, grammar_root_s, kDefaultStopTag, /*keep_cached=*/false);
}
