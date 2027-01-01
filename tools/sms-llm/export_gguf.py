#!/usr/bin/env python3
"""
Merges a LoRA adapter into the base model, converts to GGUF, quantizes to
Q4_K_M for Android (matching ModelManager.TUNED_MODEL_NAME), and writes a
SHA-256 manifest.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import subprocess
from pathlib import Path

import torch
from peft import PeftModel
from transformers import AutoModelForCausalLM, AutoTokenizer

TARGET_NAME = "sms-classifier-v1-Q4_K_M.gguf"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base-model", default="Qwen/Qwen3-0.6B")
    ap.add_argument("--adapter", type=Path, required=True)
    ap.add_argument("--merged-out", type=Path, default=Path("out/merged-fp16"))
    ap.add_argument("--gguf-out", type=Path, default=Path("out/gguf"))
    ap.add_argument("--llamacpp-dir", type=Path, required=True, help="Path to llama.cpp checkout")
    ap.add_argument("--quant", default="Q4_K_M")
    args = ap.parse_args()

    print(f"Merging {args.adapter} into {args.base_model}...")
    tok = AutoTokenizer.from_pretrained(args.base_model, trust_remote_code=True)
    base = AutoModelForCausalLM.from_pretrained(args.base_model, torch_dtype=torch.float16, trust_remote_code=True)
    merged = PeftModel.from_pretrained(base, str(args.adapter)).merge_and_unload()
    args.merged_out.mkdir(parents=True, exist_ok=True)
    merged.save_pretrained(str(args.merged_out), safe_serialization=True)
    tok.save_pretrained(str(args.merged_out))

    args.gguf_out.mkdir(parents=True, exist_ok=True)
    f16_path = args.gguf_out / "sms-classifier-v1-F16.gguf"
    q_path = args.gguf_out / TARGET_NAME

    subprocess.run([
        "python3", str(args.llamacpp_dir / "convert_hf_to_gguf.py"),
        str(args.merged_out), "--outfile", str(f16_path), "--outtype", "f16",
    ], check=True)

    quant_bin = args.llamacpp_dir / "build" / "bin" / "llama-quantize"
    subprocess.run([str(quant_bin), str(f16_path), str(q_path), args.quant], check=True)

    digest = sha256_file(q_path)
    manifest = {
        "model_name": TARGET_NAME,
        "base_model": args.base_model,
        "quant": args.quant,
        "prompt_schema": "sms_classify_v1",
        "bytes": q_path.stat().st_size,
        "sha256": digest,
    }
    manifest_path = args.gguf_out / "model_manifest.json"
    manifest_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(f"Exported {q_path} ({manifest['bytes'] / (1024*1024):.1f} MB) sha256={digest}")
    print(f"Push to device: adb push {q_path} /data/data/com.minimalist.expenses/files/models/{TARGET_NAME}")


if __name__ == "__main__":
    main()
