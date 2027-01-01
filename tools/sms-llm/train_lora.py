#!/usr/bin/env python3
"""
LoRA / QLoRA fine-tuning for the ultra-small on-device SMS classifier.

Supported latest small decision models (pick one):
  - google/gemma-3-270m-it   (~200MB Q4_K_M — fastest, smallest footprint)
  - Qwen/Qwen3-0.6B          (~390MB Q4_K_M — strongest Hinglish & Indian brands)
  - HuggingFaceTB/SmolLM2-360M-Instruct (~230MB Q4_K_M — balanced CPU speed)

Uses completion-only cross-entropy loss so capacity focuses 100% on the
compact GBNF JSON classification & validation output.
"""

from __future__ import annotations

import argparse
from pathlib import Path

import torch
from datasets import load_dataset
from peft import LoraConfig, get_peft_model
from transformers import (
    AutoModelForCausalLM,
    AutoTokenizer,
    DataCollatorForSeq2Seq,
    Trainer,
    TrainingArguments,
)


def tokenize_completion_only(examples, tokenizer, max_len: int):
    input_ids_list = []
    labels_list = []
    attn_list = []
    for prompt, completion in zip(examples["prompt"], examples["completion"]):
        p_ids = tokenizer(prompt, add_special_tokens=True, truncation=True, max_length=max_len - 80)["input_ids"]
        c_text = completion + (tokenizer.eos_token or "")
        c_ids = tokenizer(c_text, add_special_tokens=False, truncation=True, max_length=80)["input_ids"]
        ids = p_ids + c_ids
        labels = [-100] * len(p_ids) + c_ids
        input_ids_list.append(ids)
        labels_list.append(labels)
        attn_list.append([1] * len(ids))
    return {"input_ids": input_ids_list, "labels": labels_list, "attention_mask": attn_list}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base-model", default="Qwen/Qwen3-0.6B", help="Base HF model id")
    ap.add_argument("--data-dir", type=Path, default=Path("data"))
    ap.add_argument("--out-dir", type=Path, default=Path("out/lora-adapter"))
    ap.add_argument("--epochs", type=float, default=3.0)
    ap.add_argument("--batch-size", type=int, default=8)
    ap.add_argument("--grad-accum", type=int, default=4)
    ap.add_argument("--lr", type=float, default=2e-4)
    ap.add_argument("--lora-r", type=int, default=16)
    ap.add_argument("--max-len", type=int, default=320)
    args = ap.parse_args()

    tokenizer = AutoTokenizer.from_pretrained(args.base_model, trust_remote_code=True)
    if tokenizer.pad_token is None:
        tokenizer.pad_token = tokenizer.eos_token

    dtype = torch.bfloat16 if torch.cuda.is_available() and torch.cuda.is_bf16_supported() else torch.float16
    model = AutoModelForCausalLM.from_pretrained(
        args.base_model,
        torch_dtype=dtype if torch.cuda.is_available() else torch.float32,
        device_map="auto" if torch.cuda.is_available() else None,
        trust_remote_code=True,
    )
    model.config.use_cache = False

    lora_cfg = LoraConfig(
        r=args.lora_r,
        lora_alpha=args.lora_r * 2,
        lora_dropout=0.05,
        bias="none",
        task_type="CAUSAL_LM",
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
    )
    model = get_peft_model(model, lora_cfg)
    model.print_trainable_parameters()

    ds = load_dataset(
        "json",
        data_files={
            "train": str(args.data_dir / "train.jsonl"),
            "validation": str(args.data_dir / "val.jsonl"),
        },
    )
    tok_ds = ds.map(
        lambda ex: tokenize_completion_only(ex, tokenizer, args.max_len),
        batched=True,
        remove_columns=ds["train"].column_names,
    )

    train_args = TrainingArguments(
        output_dir=str(args.out_dir),
        num_train_epochs=args.epochs,
        per_device_train_batch_size=args.batch_size,
        per_device_eval_batch_size=args.batch_size,
        gradient_accumulation_steps=args.grad_accum,
        learning_rate=args.lr,
        lr_scheduler_type="cosine",
        warmup_ratio=0.05,
        logging_steps=25,
        eval_strategy="epoch",
        save_strategy="epoch",
        load_best_model_at_end=True,
        fp16=torch.cuda.is_available() and dtype == torch.float16,
        bf16=torch.cuda.is_available() and dtype == torch.bfloat16,
        report_to="none",
    )

    trainer = Trainer(
        model=model,
        args=train_args,
        train_dataset=tok_ds["train"],
        eval_dataset=tok_ds["validation"],
        data_collator=DataCollatorForSeq2Seq(tokenizer, pad_to_multiple_of=8, return_tensors="pt"),
    )
    trainer.train()

    args.out_dir.mkdir(parents=True, exist_ok=True)
    model.save_pretrained(str(args.out_dir))
    tokenizer.save_pretrained(str(args.out_dir))
    print(f"Saved LoRA adapter -> {args.out_dir}")


if __name__ == "__main__":
    main()
