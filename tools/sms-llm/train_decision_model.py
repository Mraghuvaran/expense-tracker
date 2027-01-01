#!/usr/bin/env python3
"""
Fine-tunes a non-autoregressive System 1 decision encoder (multilingual!)
for Indian bank SMS classification + validation in a SINGLE forward pass:
  - direction     (3-way: debit | credit | not_a_transaction)
  - category      (9-way canonical expense categories)
  - payment_mode  (7-way: upi | card | atm | auto_debit | netbanking | wallet | unknown)
  - is_spend      (binary noul)
  - amount_valid  (binary noul — catches balance-grabbed regex bugs!)
  - merchant_ok   (binary noul — catches helpline/generic merchant bugs!)

Supported encoder backbones:
  - convaiinnovations/laya-multilingual  (mmBERT-base, 100+ langs incl. Hinglish, Apache 2.0)
  - doofz/THX-01                         (mmBERT-base 322M — upgrades varanraghu/thx01-indian-sms!)
  - jhu-clsp/mmBERT-base                 (clean multilingual encoder base)

Outputs calibrated logits + temperature scalars + optional INT8 ONNX export
ready for Android ONNX Runtime / LiteRT or HF Hub upload.
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path

import torch
import torch.nn as nn
from torch.utils.data import DataLoader, Dataset
from transformers import AutoModel, AutoTokenizer, get_cosine_schedule_with_warmup

DIRECTIONS = ["debit", "credit", "not_a_transaction"]
CATEGORIES = [
    "Food & Drink", "Groceries", "Transport", "Shopping",
    "Bills & Utilities", "Rent & Home", "Health", "Transfers", "Other",
]
PAYMENT_MODES = ["upi", "card", "atm", "auto_debit", "netbanking", "wallet", "unknown"]


class DecisionDataset(Dataset):
    def __init__(self, path: Path, tokenizer, max_len: int = 256):
        self.rows = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
        self.tok = tokenizer
        self.max_len = max_len

    def __len__(self) -> int:
        return len(self.rows)

    def __getitem__(self, idx: int) -> dict:
        r = self.rows[idx]
        a = r["answers"]
        enc = self.tok(
            r["state"],
            truncation=True,
            max_length=self.max_len,
            padding="max_length",
            return_tensors="pt",
        )
        return {
            "input_ids": enc["input_ids"].squeeze(0),
            "attention_mask": enc["attention_mask"].squeeze(0),
            "direction": DIRECTIONS.index(a["direction"]),
            "category": CATEGORIES.index(a["category"]),
            "payment_mode": PAYMENT_MODES.index(a["payment_mode"]),
            "is_spend": float(bool(a["is_spend"])),
            "amount_valid": float(bool(a["amount_valid"])),
            "merchant_ok": float(bool(a["merchant_clean_ok"])),
        }


class MultiHeadDecisionModel(nn.Module):
    """Lightweight non-autoregressive multi-head decision engine over an encoder."""

    def __init__(self, backbone_name: str):
        super().__init__()
        self.encoder = AutoModel.from_pretrained(backbone_name, trust_remote_code=True)
        h = self.encoder.config.hidden_size
        self.norm = nn.LayerNorm(h)
        self.dropout = nn.Dropout(0.1)
        self.direction_head = nn.Linear(h, len(DIRECTIONS))
        self.category_head = nn.Linear(h, len(CATEGORIES))
        self.mode_head = nn.Linear(h, len(PAYMENT_MODES))
        self.is_spend_head = nn.Linear(h, 1)
        self.amount_valid_head = nn.Linear(h, 1)
        self.merchant_ok_head = nn.Linear(h, 1)

    def forward(self, input_ids: torch.Tensor, attention_mask: torch.Tensor):
        out = self.encoder(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state
        # Mean pooling with attention mask (works cleanly for ModernBERT / mmBERT)
        mask = attention_mask.unsqueeze(-1).float()
        pooled = (out * mask).sum(dim=1) / mask.sum(dim=1).clamp(min=1e-6)
        x = self.dropout(self.norm(pooled))
        return {
            "direction": self.direction_head(x),
            "category": self.category_head(x),
            "payment_mode": self.mode_head(x),
            "is_spend": self.is_spend_head(x).squeeze(-1),
            "amount_valid": self.amount_valid_head(x).squeeze(-1),
            "merchant_ok": self.merchant_ok_head(x).squeeze(-1),
        }


def fit_temperature(logits: torch.Tensor, labels: torch.Tensor) -> float:
    temp = nn.Parameter(torch.ones(1, device=logits.device))
    opt = torch.optim.LBFGS([temp], lr=0.05, max_iter=50)
    ce = nn.CrossEntropyLoss()

    def closure():
        opt.zero_grad()
        loss = ce(logits / temp.clamp(min=0.05), labels)
        loss.backward()
        return loss

    opt.step(closure)
    return float(temp.detach().clamp(min=0.05).item())


def evaluate(model, loader, device):
    model.eval()
    dir_ok = cat_ok = mode_ok = spend_ok = amt_ok = total = 0
    all_cat_logits, all_cat_labels = [], []
    with torch.no_grad():
        for b in loader:
            ids = b["input_ids"].to(device)
            mask = b["attention_mask"].to(device)
            out = model(ids, mask)
            dir_ok += (out["direction"].argmax(-1).cpu() == b["direction"]).sum().item()
            cat_ok += (out["category"].argmax(-1).cpu() == b["category"]).sum().item()
            mode_ok += (out["payment_mode"].argmax(-1).cpu() == b["payment_mode"]).sum().item()
            spend_ok += ((torch.sigmoid(out["is_spend"]).cpu() >= 0.5).float() == b["is_spend"]).sum().item()
            amt_ok += ((torch.sigmoid(out["amount_valid"]).cpu() >= 0.5).float() == b["amount_valid"]).sum().item()
            total += ids.size(0)
            all_cat_logits.append(out["category"].cpu())
            all_cat_labels.append(b["category"])
    cat_temp = fit_temperature(torch.cat(all_cat_logits), torch.cat(all_cat_labels))
    return {
        "direction_acc": dir_ok / max(total, 1),
        "category_acc": cat_ok / max(total, 1),
        "payment_mode_acc": mode_ok / max(total, 1),
        "is_spend_acc": spend_ok / max(total, 1),
        "amount_valid_acc": amt_ok / max(total, 1),
        "category_temperature": round(cat_temp, 4),
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--backbone", default="convaiinnovations/laya-multilingual")
    ap.add_argument("--data-dir", type=Path, default=Path("data"))
    ap.add_argument("--out-dir", type=Path, default=Path("out/decision-model"))
    ap.add_argument("--epochs", type=int, default=4)
    ap.add_argument("--batch-size", type=int, default=16)
    ap.add_argument("--lr", type=float, default=3e-5)
    ap.add_argument("--max-len", type=int, default=224)
    ap.add_argument("--export-onnx", action="store_true")
    args = ap.parse_args()

    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    tok = AutoTokenizer.from_pretrained(args.backbone, trust_remote_code=True)
    train_ds = DecisionDataset(args.data_dir / "decisions_train.jsonl", tok, args.max_len)
    val_ds = DecisionDataset(args.data_dir / "decisions_val.jsonl", tok, args.max_len)
    train_loader = DataLoader(train_ds, batch_size=args.batch_size, shuffle=True)
    val_loader = DataLoader(val_ds, batch_size=args.batch_size * 2)

    model = MultiHeadDecisionModel(args.backbone).to(device)
    opt = torch.optim.AdamW(model.parameters(), lr=args.lr, weight_decay=0.01)
    sched = get_cosine_schedule_with_warmup(opt, int(0.08 * len(train_loader) * args.epochs), len(train_loader) * args.epochs)
    ce = nn.CrossEntropyLoss(label_smoothing=0.03)
    bce = nn.BCEWithLogitsLoss()

    for epoch in range(1, args.epochs + 1):
        model.train()
        running = 0.0
        for b in train_loader:
            opt.zero_grad()
            out = model(b["input_ids"].to(device), b["attention_mask"].to(device))
            loss = (
                ce(out["direction"], b["direction"].to(device))
                + 1.5 * ce(out["category"], b["category"].to(device))
                + 0.7 * ce(out["payment_mode"], b["payment_mode"].to(device))
                + bce(out["is_spend"], b["is_spend"].to(device))
                + 1.2 * bce(out["amount_valid"], b["amount_valid"].to(device))
                + 0.8 * bce(out["merchant_ok"], b["merchant_ok"].to(device))
            )
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
            sched.step()
            running += loss.item()
        metrics = evaluate(model, val_loader, device)
        print(f"Epoch {epoch}/{args.epochs} loss={running / len(train_loader):.4f} val={json.dumps(metrics)}")

    args.out_dir.mkdir(parents=True, exist_ok=True)
    torch.save(model.state_dict(), args.out_dir / "decision_model.pt")
    tok.save_pretrained(args.out_dir)
    (args.out_dir / "metadata.json").write_text(
        json.dumps({
            "backbone": args.backbone,
            "directions": DIRECTIONS,
            "categories": CATEGORIES,
            "payment_modes": PAYMENT_MODES,
            "max_len": args.max_len,
            "val_metrics": metrics,
        }, indent=2),
        encoding="utf-8",
    )

    if args.export_onnx:
        model.eval().cpu()
        dummy_ids = torch.ones((1, args.max_len), dtype=torch.long)
        dummy_mask = torch.ones((1, args.max_len), dtype=torch.long)
        onnx_path = args.out_dir / "sms_decision_fp32.onnx"
        torch.onnx.export(
            model,
            (dummy_ids, dummy_mask),
            str(onnx_path),
            input_names=["input_ids", "attention_mask"],
            output_names=["direction", "category", "payment_mode", "is_spend", "amount_valid", "merchant_ok"],
            dynamic_axes={"input_ids": {0: "batch"}, "attention_mask": {0: "batch"}},
            opset_version=17,
        )
        print(f"Exported ONNX -> {onnx_path}")


if __name__ == "__main__":
    main()
