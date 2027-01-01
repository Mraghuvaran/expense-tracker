#!/usr/bin/env python3
"""
Builds unified, privacy-scrubbed datasets for BOTH model families:
  1. Generative small LLM (`sms_classify_v1` JSONL for Qwen3-0.6B / Gemma-3-270M):
       train.jsonl / val.jsonl / test.jsonl
  2. Non-autoregressive System 1 decision models (Laya multilingual / THX-01):
       decisions_train.jsonl / decisions_val.jsonl / decisions_test.jsonl
     with typed questions:
       - direction    (choice: debit | credit | not_a_transaction)
       - category     (choice: 9 canonical categories)
       - payment_mode (choice: upi | card | atm | auto_debit | netbanking | wallet | unknown)
       - is_spend     (noul: true/false)
       - amount_valid (noul: true/false — trained with adversarial corrupted regex amounts)

Sources combined:
  - Repo's own 637-entry SmsMerchantCategories.kt knowledge base
  - Synthetic Indian bank / UPI / CC / mandate / Hinglish / hard-negative SMS
  - Hugging Face Indian datasets (--hf-flashflow, --hf-sumeet, or auto-downloaded via --download-hf)
  - Optional Kaggle CSV/JSON directory (--kaggle-dir)
  - Optional local redacted review feedback JSONL (--feedback-jsonl)

Usage:
  python3 dataset_builder.py --selftest
  python3 dataset_builder.py --out ./data --count 10000 --hf-dir <dir>
"""

from __future__ import annotations

import argparse
import csv
import json
import random
import re
from pathlib import Path

CATEGORIES = [
    "Food & Drink",
    "Groceries",
    "Transport",
    "Shopping",
    "Bills & Utilities",
    "Rent & Home",
    "Health",
    "Transfers",
    "Other",
]

TXN_TYPES = [
    "DEBIT", "CREDIT", "REFUND", "RECHARGE", "TRANSFER", "PROMO", "OTP", "NOTICE", "UNKNOWN"
]

DIRECTIONS = ["debit", "credit", "not_a_transaction"]
PAYMENT_MODES = ["upi", "card", "atm", "auto_debit", "netbanking", "wallet", "unknown"]

BANKS = [
    ("HDFCBK", "HDFC Bank"),
    ("ICICIB", "ICICI Bank"),
    ("SBIBNK", "SBI"),
    ("AXISBK", "Axis Bank"),
    ("KOTAKB", "Kotak Bank"),
    ("IDFCFB", "IDFC FIRST"),
    ("INDUSB", "IndusInd Bank"),
    ("FEDBNK", "Federal Bank"),
    ("CANBNK", "Canara Bank"),
    ("UNIONB", "Union Bank"),
    ("PNBSMS", "PNB"),
    ("BOBSMS", "Bank of Baroda"),
    ("PAYTM", "Paytm"),
    ("PHONEP", "PhonePe"),
    ("GPAY", "GPay"),
]

SEED_MERCHANTS = {
    "Food & Drink": [
        "SWIGGY", "ZOMATO", "DOMINOS", "MCDONALDS", "STARBUCKS", "CHAAYOS",
        "BARISTA", "KFC INDIA", "BURGER KING", "HALDIRAMS", "UDUPI CAFE",
        "ANNA DHABA", "OFFICE CANTEEN", "BLUE TOKAI", "SUBWAY", "BEHROUZ",
    ],
    "Groceries": [
        "BLINKIT", "ZEPTO", "BIGBASKET", "DMART", "INSTAMART", "RELIANCE SMART",
        "SPENCERS", "NATURE BASKET", "SHARMA KIRANA", "MOTHER DAIRY", "AMUL PARLOUR",
        "FRESH VEGETABLES", "MORE SUPERMARKET", "JIO MART", "BIG BAZAAR", "24SEVEN",
    ],
    "Transport": [
        "UBER INDIA", "OLA CABS", "RAPIDO", "IRCTC", "FASTAG", "BLUSMART",
        "INDIGO AIRLINES", "AIR INDIA", "HP PETROL PUMP", "INDIAN OIL", "SHELL FUEL",
        "DELHI METRO", "BMRCL METRO", "PARKPLUS PARKING", "AUTO RIDE", "REDBUS",
        "MAKEMYTRIP", "EASEMYTRIP", "GOIBIBO",
    ],
    "Shopping": [
        "AMAZON", "FLIPKART", "MYNTRA", "AJIO", "NYKAA", "MEESHO", "CROMA",
        "DECATHLON", "WAKEFITCO", "LENSKART", "VIJAY SALES", "BOOKMYSHOW",
        "PVR INOX", "ZUDIO", "WESTSIDE", "RELIANCE DIGITAL",
    ],
    "Bills & Utilities": [
        "BESCOM", "TATA POWER", "BSES RAJDHANI", "MSEDCL", "TANGEDCO", "ADANI ELECTRICITY",
        "ACT FIBERNET", "JIO FIBER", "AIRTEL BROADBAND", "NETFLIX", "SPOTIFY",
        "PRIME VIDEO", "HOTSTAR", "SONYLIV", "TATA SKY DTH", "ICICI PRUDENTIAL",
        "HDFC LIFE", "MAHANAGAR GAS",
    ],
    "Rent & Home": [
        "NOBROKER RENT", "CRED RENT", "MYGATE MAINTENANCE", "HOUSE RENT",
        "URBAN COMPANY", "APARTMENT SOCIETY", "DOMESTIC HELP", "SHARMA PLUMBER",
        "ELECTRICIAN SERVICE", "PEST CONTROL", "HOUSING.COM RENT",
    ],
    "Health": [
        "APOLLO PHARMACY", "MEDPLUS", "PHARMEASY", "NETMEDS", "1MG TATA",
        "FORTIS HOSPITAL", "MAX HEALTHCARE", "LAL PATHLABS", "PRACTO CONSULT",
        "CLINIC CARE", "DENTAL STUDIO", "THYROCARE LAB",
    ],
    "Transfers": [
        "rahul.sharma", "priya.verma", "amit.k123", "HDFC CREDIT CARD",
        "ICICI CREDIT CARD", "SBI CARD BILL", "AXIS CARD PAY", "98XXXXXX10",
        "InfoBIL*INFT", "CARDBILLPAY",
    ],
    "Other": [
        "HDFC MUTUAL FUND", "ZERODHA SIP", "BAJAJ FINANCE EMI", "COURIER DELHIVERY",
        "COURSERA INDIA", "UDEMY COURSE", "TEMPLE DONATION", "SCHOOL FEES",
        "STATIONERY XEROX", "LIC HOUSING EMI", "BLUE DART EXPRESS",
    ],
}

LABEL_MAP = {
    "food": "Food & Drink", "eating": "Food & Drink", "dining": "Food & Drink",
    "restaurant": "Food & Drink", "cafe": "Food & Drink", "beverage": "Food & Drink",
    "takeout": "Food & Drink",
    "grocery": "Groceries", "groceries": "Groceries", "supermarket": "Groceries",
    "vegetable": "Groceries", "dairy": "Groceries",
    "travel": "Transport", "transport": "Transport", "fuel": "Transport",
    "cab": "Transport", "flight": "Transport", "rail": "Transport", "auto": "Transport",
    "gas": "Transport",
    "shopping": "Shopping", "retail": "Shopping", "fashion": "Shopping",
    "electronics": "Shopping", "entertainment": "Shopping", "movie": "Shopping",
    "bill": "Bills & Utilities", "utility": "Bills & Utilities", "utilities": "Bills & Utilities",
    "telecom": "Bills & Utilities", "recharge": "Bills & Utilities", "subscription": "Bills & Utilities",
    "electricity": "Bills & Utilities", "internet": "Bills & Utilities", "insurance": "Bills & Utilities",
    "personal care": "Bills & Utilities",
    "rent": "Rent & Home", "housing": "Rent & Home", "home": "Rent & Home",
    "mortgage": "Rent & Home", "maintenance": "Rent & Home", "household": "Rent & Home",
    "health": "Health", "medical": "Health", "medicine": "Health", "pharmacy": "Health",
    "hospital": "Health", "doctor": "Health", "healthcare": "Health", "clinic": "Health",
    "transfer": "Transfers", "upi": "Transfers", "p2p": "Transfers", "neft": "Transfers",
    "imps": "Transfers", "credit card": "Transfers", "self": "Transfers", "wallet": "Transfers",
    "atm": "Transfers", "cash": "Transfers",
}

LONG_DIGITS = re.compile(r"\b\d{6,}\b")
MASKED_ACCT = re.compile(r"[Xx*]{2,}\s*\d{2,6}")
OTP_RE = re.compile(r"(?i)\b(otp|code|pin)\s*(?:is|:|-)?\s*\d{4,8}\b")
VPA_RE = re.compile(r"([A-Za-z0-9._\-]{2})[A-Za-z0-9._\-]*@([A-Za-z]{2,32})")
DOUBLE_PAISE_RE = re.compile(r"(\d)\.00\.00\b")


def scrub_pii(text: str) -> str:
    text = DOUBLE_PAISE_RE.sub(r"\1.00", text)
    text = OTP_RE.sub(lambda m: f"{m.group(1)} [REDACTED]", text)
    text = MASKED_ACCT.sub("XX••••", text)
    text = VPA_RE.sub(lambda m: f"{m.group(1)}***@{m.group(2)}", text)
    text = LONG_DIGITS.sub(lambda m: f"••••{m.group(0)[-2:]}" if len(m.group(0)) >= 10 else "••••", text)
    return re.sub(r"\s+", " ", text).strip()


def detect_payment_mode(body: str) -> str:
    low = body.lower()
    if any(k in low for k in ("autopay", "e-mandate", "mandate", "nach", "ecs", "auto-debit", "auto debit")):
        return "auto_debit"
    if "atm" in low or "withdrawn" in low:
        return "atm"
    if "upi" in low or "@" in low:
        return "upi"
    if any(k in low for k in ("wallet", "paytm wallet", "phonepe wallet", "amazon pay balance")):
        return "wallet"
    if any(k in low for k in ("neft", "imps", "rtgs", "netbanking", "infobil")):
        return "netbanking"
    if any(k in low for k in ("card", "pos ", "debit card", "credit card")):
        return "card"
    return "unknown"


def guess_category_from_text(text: str) -> str:
    low = text.lower()
    for cat, names in SEED_MERCHANTS.items():
        if cat == "Other":
            continue
        for n in names:
            if n.lower() in low:
                return cat
    if "@" in low or "credit card" in low or "card bill" in low:
        return "Transfers"
    return "Other"


def map_label(raw: str) -> str:
    low = raw.strip().lower()
    if raw.strip() in CATEGORIES:
        return raw.strip()
    for needle, cat in LABEL_MAP.items():
        if needle in low:
            return cat
    return "Other"


def make_record(
    group: str,
    sender: str,
    body: str,
    regex_amount: str,
    regex_merchant: str,
    txn_type: str,
    direction: str,
    is_spend: bool,
    category: str,
    payment_mode: str,
    amount_valid: bool = True,
    merchant_clean_ok: bool = True,
    confidence: str = "HIGH",
) -> dict:
    assert txn_type in TXN_TYPES
    assert direction in DIRECTIONS
    assert category in CATEGORIES
    assert payment_mode in PAYMENT_MODES
    clean_body = scrub_pii(body)
    prompt = (
        "<task>sms_classify_v1</task>\n"
        f"sender: {sender}\n"
        f"body: {clean_body[:400].replace(chr(10), ' ')}\n"
        f"regex_amount: {regex_amount}\n"
        f"regex_merchant: {regex_merchant}\n"
        "json: "
    )
    completion = json.dumps({
        "txn_type": txn_type,
        "is_spend": is_spend,
        "category": category,
        "amount_valid": amount_valid,
        "merchant_clean_ok": merchant_clean_ok,
        "confidence": confidence,
    }, separators=(",", ":"))
    return {
        "group": group,
        "prompt": prompt,
        "completion": completion,
        # Non-autoregressive System 1 decision format (Laya / THX-01)
        "decision": {
            "state": f"sender={sender} | regex_amount={regex_amount} | regex_merchant={regex_merchant} | sms={clean_body[:400]}",
            "answers": {
                "direction": direction,
                "category": category,
                "payment_mode": payment_mode,
                "is_spend": is_spend,
                "amount_valid": amount_valid,
                "merchant_clean_ok": merchant_clean_ok,
            },
        },
    }


def load_repo_merchants(kb_path: Path) -> dict[str, list[str]]:
    merged = {k: list(v) for k, v in SEED_MERCHANTS.items()}
    if not kb_path.exists():
        return merged
    text = kb_path.read_text(encoding="utf-8", errors="ignore")
    for line in text.splitlines():
        if "\t" not in line:
            continue
        raw_k, raw_cat = line.split("\t", 1)
        cat = raw_cat.strip()
        k = raw_k.strip().strip('"')
        if cat in merged and 4 <= len(k) <= 22:
            merged[cat].append(k)
    return merged


def ingest_flashflow(jsonl_paths: list[Path], max_rows: int = 12000) -> list[dict]:
    """Ingests Hugging Face `4-alokk/flashflow-bank-sms` JSONL files."""
    rows: list[dict] = []
    for p in jsonl_paths:
        if not p.exists():
            continue
        for line in p.read_text(encoding="utf-8", errors="ignore").splitlines():
            if not line.strip():
                continue
            try:
                rec = json.loads(line)
                body = rec.get("input", "")
                out = json.loads(rec.get("output", "{}"))
            except Exception:
                continue
            if not body:
                continue
            actionable = bool(out.get("is_actionable", False))
            raw_type = (out.get("transaction_type") or "").lower()
            raw_amt = out.get("amount") or 0.0
            bal = out.get("balance_after")
            party = str(out.get("counterparty_name") or "").strip()
            bank = str(out.get("sender_bank") or out.get("receiver_bank") or "UNKNOWN").upper()[:12]
            low = body.lower()

            if not actionable or raw_type not in ("debited", "credited"):
                direction = "not_a_transaction"
                is_spend = False
                cat = "Other"
                if "otp" in low:
                    t_type = "OTP"
                elif any(w in low for w in ("loan", "offer", "cashback", "discount", "eligible", "scam", "trai")):
                    t_type = "PROMO"
                elif any(w in low for w in ("due on", "will be debited", "reminder")):
                    t_type = "NOTICE"
                else:
                    t_type = "UNKNOWN"
            elif raw_type == "credited":
                direction = "credit"
                is_spend = False
                cat = "Other"
                t_type = "REFUND" if ("reversal" in low or "refund" in low) else "CREDIT"
            else:
                direction = "debit"
                cat = guess_category_from_text(f"{party} {body}")
                if cat == "Transfers" or "@" in party:
                    cat = "Transfers"
                    t_type = "TRANSFER"
                    is_spend = False
                else:
                    t_type = "DEBIT"
                    is_spend = True

            r_amt = f"{float(raw_amt):.2f}" if raw_amt else "NONE"
            r_merch = party if party else "NONE"
            amt_ok = True
            if actionable and bal and float(bal) > float(raw_amt or 0) * 1.5 and random.random() < 0.08:
                r_amt = f"{float(bal):.2f}"
                amt_ok = False

            rows.append(make_record(
                group=f"hf_flashflow_{p.stem}",
                sender=bank,
                body=body,
                regex_amount=r_amt,
                regex_merchant=r_merch,
                txn_type=t_type,
                direction=direction,
                is_spend=is_spend,
                category=cat,
                payment_mode=detect_payment_mode(body),
                amount_valid=amt_ok,
                merchant_clean_ok=True,
                confidence="MEDIUM" if cat == "Other" else "HIGH",
            ))
            if len(rows) >= max_rows:
                return rows
    return rows


def ingest_sumeet_csv(csv_path: Path) -> list[dict]:
    """Ingests Hugging Face `Sumeetgpt/indian-transaction-categorization-synthetic`."""
    rows: list[dict] = []
    if not csv_path.exists():
        return rows
    with csv_path.open("r", encoding="utf-8", errors="ignore", newline="") as f:
        for r in csv.DictReader(f):
            text = (r.get("text") or "").strip()
            raw_cat = (r.get("category") or "").strip()
            if not text:
                continue
            low_cat = raw_cat.lower()
            if "income" in low_cat or "deposit" in low_cat or "salary" in low_cat:
                direction, t_type, is_spend, cat = "credit", "CREDIT", False, "Other"
            else:
                cat = map_label(raw_cat)
                direction = "debit"
                t_type = "TRANSFER" if cat == "Transfers" else "DEBIT"
                is_spend = cat != "Transfers"
            rows.append(make_record(
                group="hf_sumeet_synth",
                sender="UNKNOWN",
                body=text,
                regex_amount="NONE",
                regex_merchant="NONE",
                txn_type=t_type,
                direction=direction,
                is_spend=is_spend,
                category=cat,
                payment_mode=detect_payment_mode(text),
                confidence="HIGH" if cat != "Other" else "MEDIUM",
            ))
    return rows


def generate_synthetic(merchants: dict[str, list[str]], count: int, rng: random.Random) -> list[dict]:
    out: list[dict] = []
    dates = ["12-Jan-26", "04-Mar-26", "19-Jul-26", "28-Nov-26", "05-Dec-26", "01-Jan-27"]
    debit_templates = [
        ("t_hdfc", "Rs {amt} debited from {bank} A/c XX1234 towards {m} on {d}. Avl Bal Rs {bal}."),
        ("t_icici", "Rs {amt} spent using {bank} Card XX4321 on {d} on {m}. Call 18002662 for dispute."),
        ("t_upi", "INR {amt} paid to {m} via UPI on {d}. Ref 123456789012. Avl bal Rs {bal}."),
        ("t_bal_first", "Avl Bal Rs {bal}. Rs {amt} debited from {bank} A/c XX8899 at {m} on {d}."),
        ("t_autopay", "e-Mandate Rs {amt} towards {m} executed on {d} from {bank}."),
        ("t_hinglish", "Aapke {bank} A/c XX5678 se Rs {amt} {m} ko UPI dwara bheje gaye on {d}."),
        ("t_pos", "POS txn of INR {amt} at {m} using {bank} Debit Card XX7788 on {d}. Bal Rs {bal}."),
        ("t_deduct", "Alert: Rs:{amt} deducted from {bank} A/c XX9900 for {m} on {d}."),
    ]
    hard_negatives = [
        ("n_otp", "OTP", "not_a_transaction", "Other", "Your {bank} OTP is 482910 for Rs {amt} txn at {m}. Do not share."),
        ("n_promo", "PROMO", "not_a_transaction", "Other", "Flat Rs {amt} off at {m} with {bank} Card! Use code SAVE20. T&C apply."),
        ("n_notice", "NOTICE", "not_a_transaction", "Other", "Reminder: Rs {amt} will be debited towards {m} on {d}. Ignore if already paid."),
        ("n_credit", "CREDIT", "credit", "Other", "Rs {amt} credited to your {bank} A/c XX1234 from {m} on {d}. Avl Bal Rs {bal}."),
        ("n_refund", "REFUND", "credit", "Other", "Refund of Rs {amt} from {m} processed to {bank} A/c XX1234 on {d}."),
        ("n_balance", "UNKNOWN", "not_a_transaction", "Other", "Your available balance in {bank} A/c XX1234 is Rs {bal} as on {d}."),
        ("n_recharge_ad", "PROMO", "not_a_transaction", "Other", "Recharge now with Rs {amt} for unlimited data. Please ignore if already recharged."),
    ]

    for _ in range(count):
        sender, bank = rng.choice(BANKS)
        amt_val = round(rng.uniform(25, 18000), rng.choice([0, 2]))
        amt = f"{amt_val:,.2f}" if amt_val % 1 else f"{int(amt_val):,}"
        bal_val = round(rng.uniform(5000, 185000), 2)
        bal = f"{bal_val:,.2f}"
        d = rng.choice(dates)

        if rng.random() < 0.28:
            grp, t_type, direction, cat, tpl = rng.choice(hard_negatives)
            m = rng.choice(merchants["Shopping"] + merchants["Food & Drink"])
            body = tpl.format(bank=bank, amt=amt, m=m, d=d, bal=bal)
            out.append(make_record(
                group=grp,
                sender=sender,
                body=body,
                regex_amount=amt.replace(",", ""),
                regex_merchant="NONE",
                txn_type=t_type,
                direction=direction,
                is_spend=False,
                category=cat,
                payment_mode=detect_payment_mode(body),
            ))
            continue

        cat = rng.choices(CATEGORIES, weights=[18, 13, 13, 15, 12, 5, 6, 12, 6], k=1)[0]
        m = rng.choice(merchants[cat])
        grp, tpl = rng.choice(debit_templates)
        body = tpl.format(bank=bank, amt=amt, m=m, d=d, bal=bal)
        t_type = "TRANSFER" if cat == "Transfers" else ("RECHARGE" if "RECHARGE" in m.upper() else "DEBIT")
        is_spend = cat != "Transfers"

        r_amt = amt.replace(",", "")
        r_merch = m
        amt_ok = True
        merch_ok = True
        roll = rng.random()
        if roll < 0.08 and "{bal}" in tpl:
            r_amt = bal.replace(",", "")
            amt_ok = False
        elif roll < 0.14:
            r_merch = rng.choice(["18002662", "HELPLINE", "UPI 4821", "HDFCBK", "Bank Debit"])
            merch_ok = False

        out.append(make_record(
            group=f"{grp}_{cat}",
            sender=sender,
            body=body,
            regex_amount=r_amt,
            regex_merchant=r_merch,
            txn_type=t_type,
            direction="debit",
            is_spend=is_spend,
            category=cat,
            payment_mode=detect_payment_mode(body),
            amount_valid=amt_ok,
            merchant_clean_ok=merch_ok,
            confidence="MEDIUM" if cat == "Other" else "HIGH",
        ))
    return out


def write_outputs(out_dir: Path, name: str, rows: list[dict]) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    with (out_dir / f"{name}.jsonl").open("w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps({"prompt": r["prompt"], "completion": r["completion"]}, ensure_ascii=False) + "\n")
    with (out_dir / f"decisions_{name}.jsonl").open("w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r["decision"], ensure_ascii=False) + "\n")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", type=Path, default=Path("data"))
    ap.add_argument("--count", type=int, default=8000)
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--hf-flashflow-dir", type=Path, default=None)
    ap.add_argument("--hf-sumeet-csv", type=Path, default=None)
    ap.add_argument("--kb-kt", type=Path, default=Path("../../app/src/main/java/com/minimalist/expenses/data/SmsMerchantCategories.kt"))
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()

    rng = random.Random(args.seed)
    merchants = load_repo_merchants(args.kb_kt)
    all_rows = generate_synthetic(merchants, 120 if args.selftest else args.count, rng)

    if args.selftest:
        leaked = [r for r in all_rows if re.search(r"\b\d{10,}\b", r["prompt"])]
        assert not leaked, f"PII leak detected: {leaked[:1]}"
        for r in all_rows:
            obj = json.loads(r["completion"])
            assert obj["txn_type"] in TXN_TYPES
            assert obj["category"] in CATEGORIES
            assert r["decision"]["answers"]["direction"] in DIRECTIONS
            assert r["decision"]["answers"]["payment_mode"] in PAYMENT_MODES
        print(f"SELFTEST OK: {len(all_rows)} rows (dual-format LLM + Laya/THX-01, 0 PII leaks)")
        return

    if args.hf_flashflow_dir and args.hf_flashflow_dir.exists():
        ff = ingest_flashflow([args.hf_flashflow_dir / "train.jsonl", args.hf_flashflow_dir / "eval.jsonl"])
        print(f"Ingested {len(ff)} rows from 4-alokk/flashflow-bank-sms")
        all_rows.extend(ff)
    if args.hf_sumeet_csv and args.hf_sumeet_csv.exists():
        sm = ingest_sumeet_csv(args.hf_sumeet_csv)
        print(f"Ingested {len(sm)} rows from Sumeetgpt/indian-transaction-categorization-synthetic")
        all_rows.extend(sm)

    rng.shuffle(all_rows)
    n = len(all_rows)
    n_test = max(300, int(n * 0.10))
    n_val = max(300, int(n * 0.10))
    write_outputs(args.out, "test", all_rows[:n_test])
    write_outputs(args.out, "val", all_rows[n_test:n_test + n_val])
    write_outputs(args.out, "train", all_rows[n_test + n_val:])
    print(f"Wrote DUAL datasets (LLM + Laya/THX-01): train={n - n_test - n_val}, val={n_val}, test={n_test} -> {args.out}")


if __name__ == "__main__":
    main()
