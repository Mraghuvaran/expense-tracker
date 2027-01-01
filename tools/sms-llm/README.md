# Custom Small LLM Fine-Tuning (`tools/sms-llm/`)

Turnkey pipeline to fine-tune an ultra-small on-device decision model (**`Qwen/Qwen3-0.6B`** ~390MB or **`google/gemma-3-270m-it`** ~200MB `Q4_K_M`) for Minimalist Expenses' exact multi-task GBNF JSON schema (`sms_classify_v1`):

```json
{"txn_type":"DEBIT","is_spend":true,"category":"Food & Drink","amount_valid":true,"merchant_clean_ok":true,"confidence":"HIGH"}
```

## Completed Kaggle T4 Decision-Model Benchmarks (Jan 2027)
| Kernel | Base Model | OOD Real-30 Dir | Real-30 FPR | Real-30 Mode | Real-30 9-Cat | OOD `flashflow` (200) | Artifact |
|---|---|---|---|---|---|---|---|
| `raghuvaranm/thx01-indian-sms-ft` *(v1 baseline)* | `doofz/THX-01` | 83.3% (25/30) | 20.0% | 76.0% | — | — | 325 MB INT8 ONNX |
| `raghuvaranm/laya-indian-sms-multitask-ft` | `convaiinnovations/laya-multilingual` | 90.0% (27/30) | **0.0%** | **96.0%** | 82.35% (14/17) | **100% / 100% / 100%** | 1.2 GB safetensors (Kaggle) |
| **`raghuvaranm/thx01-indian-sms-v2-ft` *(winner)*** | `doofz/THX-01` | **100.0% (30/30)** | **0.0%** | **96.0%** | **88.24% (15/17)** | **100% / 100% / 100%** | **310 MB INT8 ONNX** |

Scripts: [`kaggle_thx01_sms_v2.py`](kaggle_thx01_sms_v2.py) · [`kaggle_laya_sms_ft.py`](kaggle_laya_sms_ft.py)

## Dual Model Families Supported
1. **Non-autoregressive System 1 Decision Models** ([`train_decision_model.py`](train_decision_model.py)):
   - **`convaiinnovations/laya-multilingual`** (mmBERT-base, 100+ langs incl. Hinglish, Apache 2.0)
   - **`doofz/THX-01`** (322M mmBERT-base — upgrades your existing HF repo **`varanraghu/thx01-indian-sms`** INT8 ONNX export!)
   - Outputs `direction`, `category`, `payment_mode`, `is_spend`, `amount_valid`, `merchant_ok` in a **single forward pass** with temperature calibration + optional ONNX export.
2. **Ultra-Small Generative Decision LLMs** ([`train_lora.py`](train_lora.py) → [`export_gguf.py`](export_gguf.py)):
   - **`Qwen/Qwen3-0.6B`** (~390MB `Q4_K_M`) or **`google/gemma-3-270m-it`** (~200MB `Q4_K_M`)
   - Outputs compact 0-shot GBNF-locked JSON (`sms_classify_v1`), auto-activated by `ModelManager.activeModelFile()`.

## Datasets Already Tested & Ready
- **`4-alokk/flashflow-bank-sms`** (Hugging Face — 12,000 Indian bank SMS train+eval, OTPs, loan spam, TRAI alerts, UPI/IMPS/reversals)
- **`Sumeetgpt/indian-transaction-categorization-synthetic`** (Hugging Face, MIT — 970 Indian UPI/NEFT/IMPS narrations)
- Repo's own 637-entry `SmsMerchantCategories.kt` + Hinglish + adversarial bug-detection cases (`--count 8000` → **20,970 total rows**)
- Optional Kaggle CSVs/synthetic datasets once `kaggle auth login` is completed.

## Why This Beats the Generic 1-Bit Fallback
- **0-shot compact prompt** (~60–100 tokens vs ~450 tokens 2-shot) → much faster mobile prefill.
- **Multi-task validation**: classifies `txn_type`, `is_spend`, canonical 9 expense categories, AND checks `amount_valid` / `merchant_clean_ok` using adversarial training pairs (catching balance-grabbed amounts & helpline merchants!).
- **Strict GBNF enum lock**: zero hallucinated numbers, merchants, or off-taxonomy categories.
- **Auto-activated by `ModelManager.activeModelFile()`**: once `sms-classifier-v1-Q4_K_M.gguf` is placed in `filesDir/models/`, the app automatically switches to it and keeps the session-cached weights across `resync` batches.

## Quickstart (Kaggle Free T4/P100)
1. Open a new Kaggle Notebook with **GPU T4 x2** (or P100).
2. Attach public Indian bank SMS datasets (e.g. *Indian Banking Transaction Text*, *Financial Transaction Description*, *sms_data*).
3. Upload this folder (or clone the repo) and run `kaggle_finetune_sms_llm.ipynb`.
4. Download `gguf/sms-classifier-v1-Q4_K_M.gguf` and `gguf/model_manifest.json`.
5. Optionally copy your own scrubbed feedback JSONL from **Review → STATS → Copy Scrubbed Fine-Tune JSONL** and pass `--feedback-jsonl feedback.jsonl` to personalize further!

## Local Sanity Check (No GPU Needed)
```bash
python3 tools/sms-llm/dataset_builder.py --selftest
```
