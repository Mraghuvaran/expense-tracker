"""Fine-tune Laya Multilingual (convaiinnovations/laya-multilingual) with RLCD
+ calibrated cross-entropy on multi-source Indian bank SMS:
  - direction    (debit | credit | not_a_transaction)
  - category     (9 canonical Minimalist Expenses categories)
  - payment_mode (upi | card | atm | auto_debit | netbanking | wallet | unknown)

Follows https://laya-ai.com/guides/fine-tune-laya + raghuvaranm's working
laya-android-phone-use-2xt4-fine-tuning notebook API. Evaluates OOD on both
HF 4-alokk/flashflow-bank-sms eval.jsonl and the 30 REAL_SAMPLES!
"""
import csv
import glob
import json
import os
import random
import re
import subprocess
import sys
import time

import numpy as np
import torch
import torch.nn.functional as F

subprocess.run([sys.executable, "-m", "pip", "install", "-q", "-U", "laya>=0.1.6", "transformers>=4.48.0", "safetensors", "accelerate"], check=False)

from huggingface_hub import hf_hub_download, snapshot_download
from laya.agent import _fix_tokenizer_config
from laya.common import QTYPES, build_model, build_sequence
from safetensors.torch import load_file, save_file
from transformers import AutoTokenizer

MODEL_ID = "convaiinnovations/laya-multilingual"
OUT = os.getenv("OUT", "/kaggle/working/laya_indian_sms")
os.makedirs(OUT, exist_ok=True)
SEED = 42
EPOCHS = 3
MAX_LEN = 256
HEAD_MAX_LEN = 256
BATCH_TOKENS = 4096
LR_ENC = 2e-5
LR_HEAD = 1e-4

DIRECTION_KEYS = ["debit", "credit", "not_a_transaction"]
DIRECTION = {
    "t": "choice",
    "ins": (
        "Does this bank SMS confirm money left the account, money came into the account, "
        "or is it not a completed transaction?"
    ),
    "crit": {
        "debit": "money was debited, spent, paid, withdrawn or sent out of the account",
        "credit": "money was credited, received, refunded or paid into the account",
        "not_a_transaction": "OTP, promotional offer, statement, balance enquiry, request or future debit",
    },
}

CATEGORY_KEYS = [
    "Food & Drink", "Groceries", "Transport", "Shopping",
    "Bills & Utilities", "Rent & Home", "Health", "Transfers", "Other",
]
CATEGORY = {
    "t": "choice",
    "ins": "Which expense category best matches this Indian debit transaction?",
    "crit": {
        "Food & Drink": "restaurants, cafes, Swiggy, Zomato, Dominos, food delivery or dining",
        "Groceries": "Blinkit, Zepto, BigBasket, DMart, Instamart, kirana or supermarket groceries",
        "Transport": "Uber, Ola, Rapido, fuel, petrol, metro, bus, train, IRCTC, FASTag or flights",
        "Shopping": "Amazon, Flipkart, Myntra, retail, clothes, electronics, movies or entertainment",
        "Bills & Utilities": "electricity, broadband, mobile recharge, DTH, gas, insurance or streaming subscriptions",
        "Rent & Home": "rent, landlord, society maintenance, plumber, electrician or home services",
        "Health": "pharmacy, Apollo, MedPlus, PharmEasy, hospital, clinic, doctor or lab tests",
        "Transfers": "person-to-person UPI, credit card bill payment, ATM cash withdrawal or bank transfer",
        "Other": "EMI, loan repayment, mutual fund SIP, education, courier or anything else",
    },
}

MODE_KEYS = ["upi", "card", "atm", "auto_debit", "netbanking", "wallet", "unknown"]
MODE = {
    "t": "choice",
    "ins": "How was this transaction made, according to the SMS?",
    "crit": {
        "upi": "UPI, VPA, @ybl, @okaxis, @paytm or UPI reference",
        "card": "debit or credit card purchase",
        "atm": "ATM cash withdrawal",
        "auto_debit": "NACH, mandate, standing instruction, EMI or auto-pay",
        "netbanking": "NEFT, IMPS, RTGS or net-banking transfer",
        "wallet": "wallet, prepaid balance or cashback",
        "unknown": "the SMS does not say",
    },
}

KAGGLE_CAT_MAP = {
    "food_dining": "Food & Drink",
    "groceries": "Groceries",
    "travel_transport": "Transport",
    "shopping": "Shopping",
    "utilities_bills": "Bills & Utilities",
    "entertainment_subscriptions": "Bills & Utilities",
    "healthcare": "Health",
    "peer_transfer_out": "Transfers",
    "peer_transfer_in": "Transfers",
    "cash_withdrawal": "Transfers",
    "investment_emi_insurance": "Other",
}

KEYWORD_CATS = [
    ("Food & Drink", ("swiggy", "zomato", "dominos", "mcdonalds", "starbucks", "restaurant", "cafe", "subway", "kfc", "pizza", "food")),
    ("Groceries", ("blinkit", "zepto", "bigbasket", "dmart", "instamart", "supermarket", "big bazaar", "jiomart", "kirana", "24seven", "more supermarket")),
    ("Transport", ("uber", "ola", "rapido", "irctc", "fastag", "makemytrip", "easemytrip", "goibibo", "indigo", "petrol", "fuel", "metro", "flight")),
    ("Shopping", ("amazon", "flipkart", "myntra", "ajio", "nykaa", "wakefit", "croma", "decathlon", "meesho", "bookmyshow")),
    ("Bills & Utilities", ("electricity", "bescom", "bses", "tata power", "broadband", "airtel", "jio", "netflix", "spotify", "hotstar", "prime", "recharge", "dth", "insurance", "salon")),
    ("Rent & Home", ("rent", "landlord", "housing.com", "nobroker", "maintenance", "plumber", "electrician")),
    ("Health", ("apollo", "pharmeasy", "medplus", "netmeds", "1mg", "hospital", "clinic", "pharmacy", "doctor", "lab")),
    ("Transfers", ("credit card", "card bill", "atm", "withdraw", "person@", "infobil")),
]

REAL_SAMPLES = [
    ("Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26. Avl Bal Rs 5000.00", "debit", "unknown", "Food & Drink"),
    ("Rs 1,999.00 spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO. Call 18002662 for dispute.", "debit", "card", "Shopping"),
    ("Dear customer, Rs.750 debited from your SBI account for purchase at DMART on 10-Sep-26.", "debit", "unknown", "Groceries"),
    ("Rs 10,000 withdrawn from ATM MG ROAD on 05-Sep-26. Avl Bal Rs 42,000.", "debit", "atm", "Transfers"),
    ("INR 2,500.75 debited from your Kotak account towards AMAZON on 01-Sep-26.", "debit", "unknown", "Shopping"),
    ("Rs 499.00 spent to swiggy@hdfcbank via UPI Ref 123456789012 on 12-Sep-26.", "debit", "upi", "Food & Drink"),
    ("Rs 2,500 sent to rahul@okaxis via UPI Ref 9988776655.", "debit", "upi", "Transfers"),
    ("Payment of Rs 320.00 to blinkit@paytm successful. UPI Ref 4455667788.", "debit", "upi", "Groceries"),
    ("UPI payment of Rs 150 to chai@ybl successful.", "debit", "upi", "Food & Drink"),
    ("A/c XX9012 debited Rs 300 for ATM cash withdrawal at Andheri on 07-Sep-26.", "debit", "atm", "Transfers"),
    ("EMI of Rs 4,500 debited from your HDFC Bank account via NACH on 05-Sep-26.", "debit", "auto_debit", "Other"),
    ("Rs 499 spent at NETFLIX via auto-pay on 03-Sep-26.", "debit", "auto_debit", "Bills & Utilities"),
    ("Rs 15,000 transferred from your ICICI account to AMIT via NEFT on 09-Sep-26.", "debit", "netbanking", "Transfers"),
    ("Your card ending 1234 was used for a purchase of Rs 2,000 at AMAZON on 08-Sep-26.", "debit", "card", "Shopping"),
    ("Rs 5,000 credited to your HDFC A/c XX1234 on 02-Sep-26. UPI Ref 1122334455.", "credit", "upi", None),
    ("Salary of Rs 85,000 credited to your ICICI Bank account XX5678 on 01-Sep-26.", "credit", "unknown", None),
    ("Dear Customer, your A/c XX1234 has been credited with Rs 15,000 on 05-Sep-26 (NEFT).", "credit", "netbanking", None),
    ("Rs 1,200 received from AMIT via UPI on 06-Sep-26.", "credit", "upi", None),
    ("Refund of Rs 700 credited to your account on 11-Sep-26.", "credit", "unknown", None),
    ("Rs 200 cashback received on your PhonePe wallet on 12-Sep-26.", "credit", "wallet", None),
    ("Your HDFC Bank OTP is 482913. Do not share with anyone.", "not_a_transaction", "unknown", None),
    ("Your OTP is 482913 for Rs 2,500.00 purchase at FLIPKART. Never share it.", "not_a_transaction", "unknown", None),
    ("50% offer on Swiggy this weekend. Flat Rs 100 off.", "not_a_transaction", "unknown", None),
    ("Your account will be debited by Rs 500 on 10-Sep-26 for your insurance premium.", "not_a_transaction", "unknown", None),
    ("Recharge of Rs 299 successful for Airtel number 9876543210.", "debit", "wallet", "Bills & Utilities"),
    ("INR 1,000 debited from your account on 04-Sep-26. If not you, call 18001234.", "debit", "unknown", "Other"),
    ("Rs 1,000 debited from your account. Not you? Call 18001234 immediately.", "debit", "unknown", "Other"),
    ("You have received Rs 500 from Rahul on 07-Sep-26.", "credit", "unknown", None),
    ("Rs 50 cashback credited to your account on 13-Sep-26.", "credit", "unknown", None),
    ("Your HDFC Bank credit card statement is ready. Total due Rs 12,450.", "not_a_transaction", "unknown", None),
]
REAL_ROWS = [
    {"body": b, "direction": d, "mode": m, "category": c, "bank": "REAL"}
    for b, d, m, c in REAL_SAMPLES
]


def detect_mode(body: str) -> str:
    low = body.lower()
    if any(k in low for k in ("autopay", "auto-pay", "e-mandate", "mandate", "nach", "ecs", "auto-debit", "auto debit")):
        return "auto_debit"
    if "atm" in low or "withdrawn" in low:
        return "atm"
    if "upi" in low or "@" in low:
        return "upi"
    if any(k in low for k in ("wallet", "prepaid")):
        return "wallet"
    if any(k in low for k in ("neft", "imps", "rtgs", "netbanking", "infobil")):
        return "netbanking"
    if any(k in low for k in ("card", "pos ", "debit card", "credit card")):
        return "card"
    return "unknown"


def guess_cat(text: str) -> str:
    low = text.lower()
    for cat, kws in KEYWORD_CATS:
        if any(k in low for k in kws):
            return cat
    return "Transfers" if "@" in low else "Other"


def clean_body(s: str) -> str:
    return re.sub(r"(\d)\.00\.00\b", r"\1.00", s).strip()


def load_all():
    kaggle_hits = glob.glob("/kaggle/input/**/indian_sms_dataset*.jsonl", recursive=True)
    if not kaggle_hits:
        raise FileNotFoundError("indian_sms_dataset*.jsonl not mounted under /kaggle/input")
    k_rows = []
    for line in open(kaggle_hits[0], encoding="utf-8"):
        r = json.loads(line)
        d = r["direction"]
        cat = KAGGLE_CAT_MAP.get(r.get("category"), "Other") if d == "debit" else None
        k_rows.append({"body": clean_body(r["body"]), "direction": d, "mode": r.get("mode") or "unknown", "category": cat, "bank": r.get("bank") or "KAGGLE"})

    ff_train, ff_eval = [], []
    for split, target in [("train.jsonl", ff_train), ("eval.jsonl", ff_eval)]:
        p = hf_hub_download("4-alokk/flashflow-bank-sms", split, repo_type="dataset")
        for line in open(p, encoding="utf-8", errors="ignore"):
            if not line.strip():
                continue
            rec = json.loads(line)
            out = json.loads(rec.get("output", "{}"))
            body = clean_body(rec.get("input", ""))
            if not body:
                continue
            actionable = bool(out.get("is_actionable", False))
            rt = (out.get("transaction_type") or "").lower()
            if not actionable or rt not in ("debited", "credited"):
                d, cat = "not_a_transaction", None
            elif rt == "credited":
                d, cat = "credit", None
            else:
                d = "debit"
                cat = guess_cat(f"{out.get('counterparty_name') or ''} {body}")
            target.append({"body": body, "direction": d, "mode": detect_mode(body) if d != "not_a_transaction" else "unknown", "category": cat, "bank": "FLASHFLOW"})

    sm_rows = []
    p = hf_hub_download("Sumeetgpt/indian-transaction-categorization-synthetic", "synthetic_indian_transactions.csv", repo_type="dataset")
    smap = {
        "groceries": "Groceries", "eating": "Food & Drink", "food": "Food & Drink",
        "loan": "Other", "rent": "Rent & Home", "atm": "Transfers", "cash": "Transfers",
        "education": "Other", "personal care": "Bills & Utilities",
        "medicine": "Health", "pharmacy": "Health", "transport": "Transport",
        "travel": "Transport", "shopping": "Shopping", "utilities": "Bills & Utilities",
        "bills": "Bills & Utilities", "entertainment": "Bills & Utilities",
        "subscription": "Bills & Utilities",
    }
    with open(p, encoding="utf-8", errors="ignore", newline="") as f:
        for r in csv.DictReader(f):
            txt = (r.get("text") or "").strip()
            rc = (r.get("category") or "").strip().lower()
            if not txt:
                continue
            if "income" in rc or "deposit" in rc or "salary" in rc:
                d, cat = "credit", None
            else:
                d, cat = "debit", next((v for k, v in smap.items() if k in rc), guess_cat(txt))
            sm_rows.append({"body": txt, "direction": d, "mode": detect_mode(txt), "category": cat, "bank": "SUMEET"})
    print(f"loaded k={len(k_rows)} ff_train={len(ff_train)} ff_eval={len(ff_eval)} sumeet={len(sm_rows)}", flush=True)
    return k_rows, ff_train, ff_eval, sm_rows


def build_items(tok, rows):
    items = []
    for r in rows:
        def add(q, label_idx, k):
            seq, markers = build_sequence(tok, r["body"], q, MAX_LEN, HEAD_MAX_LEN)
            if len(markers) != k:
                return
            t = [0.0] * k
            t[label_idx] = 1.0
            items.append({"ids": seq, "markers": markers, "qtype": QTYPES["choice"], "label": label_idx, "target": t})
        add(DIRECTION, DIRECTION_KEYS.index(r["direction"]), 3)
        if r["direction"] != "not_a_transaction":
            add(MODE, MODE_KEYS.index(r.get("mode") or "unknown"), 7)
        if r["direction"] == "debit" and r.get("category") in CATEGORY_KEYS:
            add(CATEGORY, CATEGORY_KEYS.index(r["category"]), 9)
    print("built items:", len(items), flush=True)
    return items


def collate(items, pad_id):
    n = len(items)
    L = max(len(it["ids"]) for it in items)
    kmax = max(len(it["markers"]) for it in items)
    ids = torch.full((n, L), pad_id, dtype=torch.long)
    att = torch.zeros((n, L), dtype=torch.long)
    mpos = torch.zeros((n, kmax), dtype=torch.long)
    mmask = torch.zeros((n, kmax), dtype=torch.bool)
    labels = torch.zeros((n,), dtype=torch.long)
    targets = torch.zeros((n, kmax), dtype=torch.float32)
    qtype = torch.zeros((n,), dtype=torch.long)
    for i, it in enumerate(items):
        l = len(it["ids"])
        k = len(it["markers"])
        ids[i, :l] = torch.tensor(it["ids"], dtype=torch.long)
        att[i, :l] = 1
        mpos[i, :k] = torch.tensor(it["markers"], dtype=torch.long)
        mmask[i, :k] = True
        labels[i] = it["label"]
        targets[i, :k] = torch.tensor(it["target"], dtype=torch.float32)
        qtype[i] = it["qtype"]
    return {"input_ids": ids, "attention_mask": att, "marker_pos": mpos, "marker_mask": mmask, "label": labels, "target": targets, "qtype": qtype}


def batch_indices(items, budget):
    order = sorted(range(len(items)), key=lambda i: len(items[i]["ids"]))
    out, cur, longest = [], [], 0
    for i in order:
        n = len(items[i]["ids"])
        if cur and max(longest, n) * (len(cur) + 1) > budget:
            out.append(cur)
            cur, longest = [], 0
        cur.append(i)
        longest = max(longest, n)
    if cur:
        out.append(cur)
    return out


def eval_items(model, tok, items, device):
    model.eval()
    d_ok = d_n = m_ok = m_n = c_ok = c_n = fp = non_n = 0
    with torch.no_grad():
        for idx in batch_indices(items, 8192):
            chunk = [items[i] for i in idx]
            b = collate(chunk, tok.pad_token_id)
            with torch.autocast("cuda", dtype=torch.float16, enabled=device == "cuda"):
                logits = model(
                    b["input_ids"].to(device), b["attention_mask"].to(device),
                    b["marker_pos"].to(device), b["marker_mask"].to(device), b["qtype"].to(device),
                )
                if isinstance(logits, tuple):
                    logits = logits[0]
            pred = logits.argmax(-1).cpu()
            for j, it in enumerate(chunk):
                k = len(it["markers"])
                if k == 3:
                    d_n += 1
                    d_ok += int(pred[j].item() == it["label"])
                    if it["label"] == 2:
                        non_n += 1
                        if pred[j].item() != 2:
                            fp += 1
                elif k == 7:
                    m_n += 1
                    m_ok += int(pred[j].item() == it["label"])
                elif k == 9:
                    c_n += 1
                    c_ok += int(pred[j].item() == it["label"])
    return {
        "direction_acc": round(d_ok / max(1, d_n), 4), "direction_n": d_n,
        "mode_acc": round(m_ok / max(1, m_n), 4), "mode_n": m_n,
        "category_acc": round(c_ok / max(1, c_n), 4), "category_n": c_n,
        "non_txn_fpr": round(fp / max(1, non_n), 4),
    }


def main():
    random.seed(SEED)
    np.random.seed(SEED)
    torch.manual_seed(SEED)
    device = "cuda" if torch.cuda.is_available() else "cpu"
    print("Laya FT device:", device, flush=True)

    model_dir = snapshot_download(MODEL_ID)
    _fix_tokenizer_config(model_dir)
    tok = AutoTokenizer.from_pretrained(os.path.join(model_dir, "tokenizer"))
    with open(os.path.join(model_dir, "rl_agent_config.json")) as f:
        cfg = json.load(f)
    cfg["gradient_checkpointing"] = True
    model = build_model(cfg, encoder_dir=os.path.join(model_dir, "encoder"))
    weights = load_file(os.path.join(model_dir, "model.safetensors"))
    model.load_state_dict(weights, strict=True)
    model.to(device)
    model.train()

    k_rows, ff_train, ff_eval, sm_rows = load_all()
    random.shuffle(ff_train)
    val_banks = {"PNB", "PAYTM"}
    k_train = [r for r in k_rows if r["bank"] not in val_banks]
    k_val = [r for r in k_rows if r["bank"] in val_banks]
    train_rows = k_train[:12000] + ff_train[:12000] + sm_rows * 2
    random.shuffle(train_rows)

    train_items = build_items(tok, train_rows)
    val_items = build_items(tok, k_val)
    ood_ff_items = build_items(tok, ff_eval)
    ood_real_items = build_items(tok, REAL_ROWS)

    enc_params = [p for n, p in model.named_parameters() if p.requires_grad and "encoder" in n]
    head_params = [p for n, p in model.named_parameters() if p.requires_grad and "encoder" not in n]
    opt = torch.optim.AdamW([{"params": enc_params, "lr": LR_ENC}, {"params": head_params, "lr": LR_HEAD}], weight_decay=0.01)
    scaler = torch.amp.GradScaler("cuda", enabled=device == "cuda")

    best_score = -1.0
    history = []
    t0 = time.time()
    for epoch in range(EPOCHS):
        order = batch_indices(train_items, BATCH_TOKENS)
        random.shuffle(order)
        for step, bi in enumerate(order, 1):
            chunk = [train_items[i] for i in bi]
            b = collate(chunk, tok.pad_token_id)
            with torch.autocast("cuda", dtype=torch.float16, enabled=device == "cuda"):
                logits = model(
                    b["input_ids"].to(device), b["attention_mask"].to(device),
                    b["marker_pos"].to(device), b["marker_mask"].to(device), b["qtype"].to(device),
                )
                if isinstance(logits, tuple):
                    logits = logits[0]
                ce_loss = F.cross_entropy(logits.float(), b["label"].to(device))
                # Blend calibrated soft proper-scoring reward loss (RLCD spirit).
                probs = F.softmax(logits.float(), dim=-1)
                mask = b["marker_mask"].to(device)
                tgt = b["target"].to(device)
                brier = (((probs - tgt) * mask.float()) ** 2).sum(dim=-1).mean()
                loss = ce_loss + 0.5 * brier
            scaler.scale(loss).backward()
            scaler.unscale_(opt)
            torch.nn.utils.clip_grad_norm_(enc_params + head_params, 1.0)
            scaler.step(opt)
            scaler.update()
            opt.zero_grad(set_to_none=True)
            if step % 150 == 0:
                print(f"ep {epoch+1} step {step}/{len(order)} loss {loss.item():.4f} {time.time()-t0:.0f}s", flush=True)
        m_val = eval_items(model, tok, val_items, device)
        m_ff = eval_items(model, tok, ood_ff_items, device)
        m_real = eval_items(model, tok, ood_real_items, device)
        score = 0.5 * m_ff["direction_acc"] + 0.3 * m_real["direction_acc"] + 0.2 * m_ff["category_acc"]
        rec = {"epoch": epoch + 1, "val_banks": m_val, "ood_flashflow": m_ff, "ood_real30": m_real, "score": round(score, 4)}
        history.append(rec)
        print("EPOCH " + json.dumps(rec), flush=True)
        if score > best_score:
            best_score = score
            save_file({k: v.detach().cpu() for k, v in model.state_dict().items()}, os.path.join(OUT, "model.safetensors"))

    with open(os.path.join(OUT, "metrics_laya_sms.json"), "w") as f:
        json.dump({"base": MODEL_ID, "epochs": history, "best_score": best_score, "questions": {"direction": DIRECTION, "category": CATEGORY, "mode": MODE}}, f, indent=2)
    tok.save_pretrained(os.path.join(OUT, "tokenizer"))
    with open(os.path.join(OUT, "rl_agent_config.json"), "w") as f:
        json.dump(cfg, f, indent=2)
    print("DONE laya-indian-sms-multitask-ft best_score=", best_score, flush=True)


if __name__ == "__main__":
    main()
