#!/usr/bin/env python3
"""
Evaluates a fine-tuned SMS classifier (merged HF model or LoRA adapter)
against the held-out test.jsonl set and checks Go/No-Go acceptance gates.
"""

from __future__ import annotations

import argparse
import json
from collections import Counter
from pathlib import Path

import torch
from transformers import AutoModelForCausalLM, AutoTokenizer


def macro_f1(y_true: list, y_pred: list) -> float:
    labels = sorted(set(y_true) | set(y_pred))
    f1s = []
    for lbl in labels:
        tp = sum(1 for yt, yp in zip(y_true, y_pred) if yt == lbl and yp == lbl)
        fp = sum(1 for yt, yp in zip(y_true, y_pred) if yt != lbl and yp == lbl)
        fn = sum(1 for yt, yp in zip(y_true, y_pred) if yt == lbl and yp != lbl)
        prec = tp / (tp + fp) if (tp + fp) else 0.0
        rec = tp / (tp + fn) if (tp + fn) else 0.0
        f1s.append((2 * prec * rec / (prec + rec)) if (prec + rec) else 0.0)
    return sum(f1s) / len(f1s) if f1s else 0.0


def parse_json_obj(text: str) -> dict | None:
    s = text.find("{")
    e = text.find("}", s) if s >= 0 else -1
    if s < 0 or e <= s:
        return None
    try:
        return json.loads(text[s:e + 1])
    except Exception:
        return None


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--model", required=True, help="Merged HF model directory")
    ap.add_argument("--test", type=Path, default=Path("data/test.jsonl"))
    ap.add_argument("--limit", type=int, default=400)
    args = ap.parse_args()

    tok = AutoTokenizer.from_pretrained(args.model, trust_remote_code=True)
    model = AutoModelForCausalLM.from_pretrained(
        args.model,
        torch_dtype=torch.float16 if torch.cuda.is_available() else torch.float32,
        device_map="auto" if torch.cuda.is_available() else None,
        trust_remote_code=True,
    )
    model.eval()

    rows = [json.loads(line) for line in args.test.read_text(encoding="utf-8").splitlines() if line.strip()][:args.limit]
    valid_json = 0
    yt_spend, yp_spend = [], []
    yt_type, yp_type = [], []
    yt_cat, yp_cat = [], []
    amt_defect_tp = amt_defect_fn = 0

    for r in rows:
        gold = json.loads(r["completion"])
        inputs = tok(r["prompt"], return_tensors="pt").to(model.device)
        with torch.no_grad():
            gen = model.generate(**inputs, max_new_tokens=80, do_sample=False)
        out = tok.decode(gen[0][inputs["input_ids"].shape[1]:], skip_special_tokens=True)
        pred = parse_json_obj(out)
        if pred is None:
            pred = {}
        else:
            valid_json += 1

        yt_spend.append(bool(gold["is_spend"]))
        yp_spend.append(bool(pred.get("is_spend", False)))
        yt_type.append(gold["txn_type"])
        yp_type.append(pred.get("txn_type", "UNKNOWN"))
        if gold["is_spend"]:
            yt_cat.append(gold["category"])
            yp_cat.append(pred.get("category", "Other"))
        if not gold["amount_valid"]:
            if pred.get("amount_valid") is False:
                amt_defect_tp += 1
            else:
                amt_defect_fn += 1

    spend_f1 = macro_f1(yt_spend, yp_spend)
    type_f1 = macro_f1(yt_type, yp_type)
    cat_f1 = macro_f1(yt_cat, yp_cat)
    amt_recall = amt_defect_tp / (amt_defect_tp + amt_defect_fn) if (amt_defect_tp + amt_defect_fn) else 1.0
    json_rate = valid_json / len(rows) if rows else 0.0

    print("=== SMS CLASSIFIER EVALUATION ===")
    print(f"Samples               : {len(rows)}")
    print(f"Valid JSON rate       : {json_rate:.3f}")
    print(f"is_spend macro-F1     : {spend_f1:.3f}  (gate >= 0.95)")
    print(f"txn_type macro-F1     : {type_f1:.3f}  (gate >= 0.92)")
    print(f"category macro-F1     : {cat_f1:.3f}  (gate >= 0.88)")
    print(f"amount_invalid recall : {amt_recall:.3f}  (gate >= 0.85)")
    passed = spend_f1 >= 0.95 and type_f1 >= 0.92 and cat_f1 >= 0.88 and amt_recall >= 0.85
    print("VERDICT:", "PASS — ready for Q4_K_M GGUF export" if passed else "BELOW GATE — add examples or train longer")


if __name__ == "__main__":
    main()
