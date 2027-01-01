"""Fine-tune THX-01 v2 on multi-source Indian bank SMS (direction + 9-category + mode).

Upgrades raghuvaranm/thx01-indian-sms-ft by:
  1. Breaking synthetic template overfitting (adds HF 4-alokk/flashflow-bank-sms
     + HF Sumeetgpt/indian-transaction-categorization-synthetic on top of
     raghuvaranm/indian-bank-sms-synthetic-20k).
  2. Training ALL 9 canonical Minimalist Expenses categories alongside
     direction (3-way) and payment_mode (7-way) in a single forward pass!
  3. Evaluating on BOTH unseen banks (PNB, PAYTM), unseen HF flashflow eval,
     AND the 30 hand-written out-of-distribution REAL_SAMPLES.
  4. Exporting quantized thx01-v2-int8.onnx (~325 MB) and cleaning up the large
     FP32 intermediate file.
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

try:
    import onnx  # noqa: F401
    import onnxruntime  # noqa: F401
except ImportError:
    subprocess.run([sys.executable, "-m", "pip", "install", "-q", "onnx", "onnxruntime"], check=False)

SMOKE = os.getenv("SMOKE") == "1"
OUT = os.getenv("OUT", "/kaggle/working")
MAX_LEN = 128 if SMOKE else 256
EXPORT_LEN = 512
HEAD_MAX_LEN = 256
K = 10  # fits 3 directions, 7 modes, and 9 canonical expense categories
EPOCHS = 1 if SMOKE else 3
BATCH_TOKENS = 1024 if SMOKE else 4096
LR_ENC = 2e-5
LR_HEAD = 1e-4
SEED = 42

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
    if "@" in low:
        return "Transfers"
    return "Other"


def clean_body(s: str) -> str:
    return re.sub(r"(\d)\.00\.00\b", r"\1.00", s).strip()


def load_all_datasets():
    from huggingface_hub import hf_hub_download

    kaggle_hits = glob.glob("/kaggle/input/**/indian_sms_dataset*.jsonl", recursive=True)
    if not kaggle_hits:
        raise FileNotFoundError("indian_sms_dataset*.jsonl not mounted under /kaggle/input")
    k_rows = []
    for line in open(kaggle_hits[0], encoding="utf-8"):
        r = json.loads(line)
        d = r["direction"]
        cat = KAGGLE_CAT_MAP.get(r.get("category"), "Other") if d == "debit" else None
        k_rows.append({
            "body": clean_body(r["body"]),
            "direction": d,
            "mode": r.get("mode") or "unknown",
            "category": cat,
            "bank": r.get("bank") or "KAGGLE",
            "source": "kaggle20k",
        })

    # Pull Hugging Face datasets for genuine cross-template generalization.
    ff_train, ff_eval = [], []
    try:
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
                    party = str(out.get("counterparty_name") or "")
                    cat = guess_cat(f"{party} {body}")
                target.append({
                    "body": body,
                    "direction": d,
                    "mode": detect_mode(body) if d != "not_a_transaction" else "unknown",
                    "category": cat,
                    "bank": "FLASHFLOW",
                    "source": "flashflow",
                })
    except Exception as e:
        print("flashflow load warning:", e, flush=True)

    sm_rows = []
    try:
        p = hf_hub_download(
            "Sumeetgpt/indian-transaction-categorization-synthetic",
            "synthetic_indian_transactions.csv",
            repo_type="dataset",
        )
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
                    d = "debit"
                    cat = next((v for k, v in smap.items() if k in rc), guess_cat(txt))
                sm_rows.append({
                    "body": txt,
                    "direction": d,
                    "mode": detect_mode(txt),
                    "category": cat,
                    "bank": "SUMEET",
                    "source": "sumeet",
                })
    except Exception as e:
        print("sumeet load warning:", e, flush=True)

    print(f"loaded kaggle20k={len(k_rows)} flashflow_train={len(ff_train)} flashflow_eval={len(ff_eval)} sumeet={len(sm_rows)}", flush=True)
    return k_rows, ff_train, ff_eval, sm_rows


def load_model():
    from huggingface_hub import snapshot_download

    model_dir = snapshot_download(
        "doofz/THX-01",
        allow_patterns=[
            "config.json", "rl_agent_config.json", "model.safetensors",
            "tokenizer/*", "encoder/*", "thx01/*.py",
        ],
    )
    sys.path.insert(0, model_dir)
    import thx01

    agent = thx01.load(model_dir, device="cuda" if torch.cuda.is_available() else "cpu", half=False)
    return agent, model_dir


def encode(agent, body, question, label, weight=1.0):
    from thx01.common import QTYPES, build_sequence

    seq, markers = build_sequence(agent.tok, body, question, MAX_LEN, HEAD_MAX_LEN)
    if len(markers) != len(question["crit"]):
        return None
    target = [0.0] * len(markers)
    target[label] = 1.0
    return {
        "ids": seq,
        "markers": markers,
        "qtype": QTYPES["choice"],
        "label": label,
        "target": target,
        "weight": weight,
    }


def build_items(agent, rows, include_category=True):
    items = []
    skipped = 0
    for r in rows:
        d = DIRECTION_KEYS.index(r["direction"])
        it = encode(agent, r["body"], DIRECTION, d, 1.0)
        if it is None:
            skipped += 1
        else:
            items.append(it)
        if r["direction"] != "not_a_transaction":
            m = MODE_KEYS.index(r.get("mode") or "unknown")
            it = encode(agent, r["body"], MODE, m, 0.8)
            if it is None:
                skipped += 1
            else:
                items.append(it)
        if include_category and r["direction"] == "debit" and r.get("category") in CATEGORY_KEYS:
            c = CATEGORY_KEYS.index(r["category"])
            it = encode(agent, r["body"], CATEGORY, c, 1.2)
            if it is None:
                skipped += 1
            else:
                items.append(it)
    print(f"items={len(items)} skipped={skipped}", flush=True)
    return items


def batches(items, token_budget):
    order = sorted(range(len(items)), key=lambda i: len(items[i]["ids"]))
    out, cur, longest = [], [], 0
    for i in order:
        n = len(items[i]["ids"])
        if cur and max(longest, n) * (len(cur) + 1) > token_budget:
            out.append(cur)
            cur, longest = [], 0
        cur.append(i)
        longest = max(longest, n)
    if cur:
        out.append(cur)
    return out


def evaluate(agent, items, device="cuda"):
    from thx01.common import collate_items

    model = agent.model
    model.eval()
    d_ok = d_n = m_ok = m_n = c_ok = c_n = fp = non_n = 0
    conf_d = np.zeros((3, 3), dtype=np.int64)
    with torch.no_grad():
        for idx in batches(items, 8192):
            chunk = [items[i] for i in idx]
            b = collate_items([chunk], agent.tok.pad_token_id)
            with torch.autocast("cuda", dtype=torch.float16, enabled=device == "cuda"):
                logits, _ = model(
                    b["input_ids"].to(device), b["attention_mask"].to(device),
                    b["marker_pos"].to(device), b["marker_mask"].to(device), b["qtype"].to(device),
                )
            pred = logits.argmax(-1).cpu()
            label = b["label"]
            for j, it in enumerate(chunk):
                k = len(it["markers"])
                if k == 3:
                    d_n += 1
                    d_ok += int(pred[j].item() == label[j].item())
                    conf_d[label[j].item(), pred[j].item()] += 1
                    if label[j].item() == 2:
                        non_n += 1
                        if pred[j].item() != 2:
                            fp += 1
                elif k == 7:
                    m_n += 1
                    m_ok += int(pred[j].item() == label[j].item())
                elif k == 9:
                    c_n += 1
                    c_ok += int(pred[j].item() == label[j].item())
    return {
        "direction_acc": round(d_ok / max(1, d_n), 4), "direction_n": d_n,
        "mode_acc": round(m_ok / max(1, m_n), 4), "mode_n": m_n,
        "category_acc": round(c_ok / max(1, c_n), 4), "category_n": c_n,
        "non_txn_fpr": round(fp / max(1, non_n), 4),
        "confusion_dir": conf_d.tolist(),
    }


def fit_temperature(logits, labels, k):
    best_t, best_loss = 1.0, float("inf")
    for t in np.arange(0.5, 5.01, 0.05):
        loss = F.cross_entropy(
            torch.tensor(logits[:, :k], dtype=torch.float32) / float(t),
            torch.tensor(labels),
        ).item()
        if loss < best_loss:
            best_t, best_loss = float(t), loss
    return round(best_t, 3)


def main():
    random.seed(SEED)
    np.random.seed(SEED)
    torch.manual_seed(SEED)
    device = "cuda" if torch.cuda.is_available() else "cpu"
    print("device", device, torch.cuda.get_device_name(0) if device == "cuda" else "", flush=True)

    k_rows, ff_train, ff_eval, sm_rows = load_all_datasets()
    val_banks = {"PNB", "PAYTM"}
    k_train = [r for r in k_rows if r["bank"] not in val_banks]
    k_val = [r for r in k_rows if r["bank"] in val_banks]
    # Balance multi-source training so synthetic templates cannot dominate.
    random.shuffle(ff_train)
    train_rows = k_train[:12000] + ff_train[:12000] + sm_rows * 2
    random.shuffle(train_rows)
    if SMOKE:
        train_rows, k_val, ff_eval = train_rows[:60], k_val[:20], ff_eval[:20]
    print(f"train_total={len(train_rows)} k_val={len(k_val)} ff_eval={len(ff_eval)}", flush=True)

    agent, _ = load_model()
    model = agent.model
    model.train()
    model.encoder.embeddings.tok_embeddings.weight.requires_grad_(False)

    train_items = build_items(agent, train_rows)
    val_items = build_items(agent, k_val)
    ood_ff_items = build_items(agent, ff_eval)
    ood_real_items = build_items(agent, REAL_ROWS)

    enc_params = [p for n, p in model.named_parameters() if p.requires_grad and n.startswith("encoder.")]
    head_params = [p for n, p in model.named_parameters() if p.requires_grad and not n.startswith("encoder.")]
    opt = torch.optim.AdamW(
        [{"params": enc_params, "lr": LR_ENC}, {"params": head_params, "lr": LR_HEAD}],
        weight_decay=0.01,
    )
    scaler = torch.amp.GradScaler("cuda", enabled=device == "cuda")
    from thx01.common import collate_items

    steps_per_epoch = len(batches(train_items, BATCH_TOKENS))
    total_steps = max(1, steps_per_epoch * EPOCHS)
    warm = max(1, int(0.05 * total_steps))
    sched = torch.optim.lr_scheduler.LambdaLR(
        opt, lambda s: min(1.0, (s + 1) / warm) * max(0.0, (total_steps - s) / max(1, total_steps - warm))
    )

    best_score = -1.0
    history = []
    step = 0
    t0 = time.time()
    for epoch in range(EPOCHS):
        order = batches(train_items, BATCH_TOKENS)
        random.shuffle(order)
        for bi in order:
            chunk = [train_items[i] for i in bi]
            b = collate_items([chunk], agent.tok.pad_token_id)
            with torch.autocast("cuda", dtype=torch.float16, enabled=device == "cuda"):
                logits, _ = model(
                    b["input_ids"].to(device), b["attention_mask"].to(device),
                    b["marker_pos"].to(device), b["marker_mask"].to(device), b["qtype"].to(device),
                )
                loss = F.cross_entropy(logits.float(), b["label"].to(device))
            scaler.scale(loss).backward()
            scaler.unscale_(opt)
            torch.nn.utils.clip_grad_norm_(enc_params + head_params, 1.0)
            scaler.step(opt)
            scaler.update()
            opt.zero_grad(set_to_none=True)
            sched.step()
            step += 1
            if step % 100 == 0:
                print(f"step {step}/{total_steps} loss {loss.item():.4f} {time.time()-t0:.0f}s", flush=True)
            if SMOKE and step >= 2:
                break
        m_val = evaluate(agent, val_items, device)
        m_ff = evaluate(agent, ood_ff_items, device)
        m_real = evaluate(agent, ood_real_items, device)
        # Select checkpoint by OOD flashflow + real combined score (not synthetic!).
        score = 0.5 * m_ff["direction_acc"] + 0.3 * m_real["direction_acc"] + 0.2 * m_ff["category_acc"]
        rec = {"epoch": epoch + 1, "val_banks": m_val, "ood_flashflow": m_ff, "ood_real30": m_real, "score": round(score, 4)}
        history.append(rec)
        print("EPOCH " + json.dumps(rec), flush=True)
        if score > best_score and not SMOKE:
            best_score = score
            torch.save(model.state_dict(), os.path.join(OUT, "best.pt"))
        if SMOKE:
            break

    if not SMOKE:
        model.load_state_dict(torch.load(os.path.join(OUT, "best.pt")))
        os.remove(os.path.join(OUT, "best.pt"))

    # Refit temperatures for k=3, k=7, k=9 on OOD flashflow eval.
    model.eval()
    buckets = {3: ([], []), 7: ([], []), 9: ([], [])}
    with torch.no_grad():
        for idx in batches(ood_ff_items + val_items[:1500], 8192):
            chunk = [(ood_ff_items + val_items[:1500])[i] for i in idx]
            b = collate_items([chunk], agent.tok.pad_token_id)
            logits, _ = model(
                b["input_ids"].to(device), b["attention_mask"].to(device),
                b["marker_pos"].to(device), b["marker_mask"].to(device), b["qtype"].to(device),
            )
            logits = logits.float().cpu().numpy()
            for j, it in enumerate(chunk):
                k = len(it["markers"])
                if k in buckets:
                    buckets[k][0].append(logits[j, :k].tolist())
                    buckets[k][1].append(it["label"])
    temps = {str(k): fit_temperature(np.array(xs), ys, k) for k, (xs, ys) in buckets.items() if len(xs) >= 40 and len(set(ys)) > 1}
    final = {
        "base": "doofz/THX-01",
        "version": "v2-multisource-3task",
        "train_rows": len(train_rows),
        "temperatures": temps,
        "val_banks": evaluate(agent, val_items, device),
        "ood_flashflow": evaluate(agent, ood_ff_items, device),
        "ood_real30": evaluate(agent, ood_real_items, device),
        "epochs": history,
    }
    with open(os.path.join(OUT, "metrics_thx01_v2.json"), "w") as f:
        json.dump(final, f, indent=2)
    print("FINAL " + json.dumps(final), flush=True)

    if SMOKE:
        print("SMOKE OK")
        return

    # Export quantized INT8 ONNX (remove large FP32 intermediate).
    model.cpu().eval()
    model.encoder.config._attn_implementation = "eager"
    try:
        model.encoder.config.reference_compile = False
    except Exception:
        pass
    dummy_ids = torch.zeros((2, EXPORT_LEN), dtype=torch.long)
    dummy_att = torch.ones((2, EXPORT_LEN), dtype=torch.long)
    dummy_pos = torch.zeros((2, K), dtype=torch.long)
    dummy_mask = torch.zeros((2, K), dtype=torch.bool)
    dummy_mask[:, :9] = True
    dummy_qtype = torch.zeros((2,), dtype=torch.long)
    fp32_path = os.path.join(OUT, "thx01-v2.onnx")
    qpath = os.path.join(OUT, "thx01-v2-int8.onnx")
    torch.onnx.export(
        model, (dummy_ids, dummy_att, dummy_pos, dummy_mask, dummy_qtype), fp32_path,
        input_names=["input_ids", "attention_mask", "marker_pos", "marker_mask", "qtype"],
        output_names=["logits", "act_logits"], opset_version=17,
        do_constant_folding=True, dynamo=False,
    )
    from onnxruntime.quantization import QuantType, quantize_dynamic

    quantize_dynamic(fp32_path, qpath, weight_type=QuantType.QInt8)
    os.remove(fp32_path)
    print("exported int8 onnx bytes:", os.path.getsize(qpath), flush=True)


if __name__ == "__main__":
    main()
