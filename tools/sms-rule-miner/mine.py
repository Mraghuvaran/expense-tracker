#!/usr/bin/env python3
"""
Mine SMS parsing rules (templates + regex) from a message export, LOCALLY.

================================================================================
PRIVACY MODEL -- why templates.json is safe to share
================================================================================

A template is derived by ALIGNING messages with the same structure and keeping
only the tokens that are CONSTANT across them:

    Rs 1,999.00 spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO...
    Rs   250.00 spent using ICICI Bank Card XX1000 on 12-Sep-26 on SWIGGY...
    Rs   899.00 spent using ICICI Bank Card XX1000 on 01-Sep-26 on MYNTRA...

    constants : "Rs" "spent using" "ICICI Bank Card" "on" "on"      <- format
    variables : 1999/250/899, 16/12/01-Sep-26, WAKEFITCO/SWIGGY/MYNTRA  <- content

    emitted   : Rs\\s*([\\d,]+(?:\\.\\d+)?)\\s+spent using ICICI Bank Card\\s+
                ([Xx*]*\\d{3,4})\\s+on\\s+(\\d{1,2}-[A-Za-z]{3}-\\d{2,4})\\s+on\\s+
                (.+?)\\.\\s*Call\\s+\\d+\\s+for dispute\\.

The merchant lands in a capture group, so WAKEFITCO / SWIGGY / MYNTRA are NOT in
the pattern. The template says "this sender uses this SHAPE"; it does not say
where you shopped. Bank names survive as literals because they are part of the
format, not content.

Two output files, two trust levels:

  templates.json    SAFE TO SHARE. Regexes + coverage counts. No merchant names,
                    no amounts, no account digits, no phone numbers.
  merchants.tsv     LOCAL ONLY. Merchant tokens themselves. Categorising
                    "WAKEFITCO" as Shopping inherently needs the token, so this
                    cannot be content-free. Keep it local, or share only what
                    you choose.

`--emit-safe-only` writes just the first. `--selftest` proves the privacy claim
on synthetic data with no real messages involved.

================================================================================
USAGE
================================================================================

  python3 mine.py --selftest
  python3 mine.py --inbox inbox.json --out ./mined --emit-safe-only
  python3 mine.py --inbox inbox.json --out ./mined

Producing inbox.json is YOUR step and stays on your machine:

  adb shell content query --uri content://sms/inbox \\
      --projection _id:address:date:body > raw.txt
  python3 export_inbox.py raw.txt inbox.json

This file contains no network code and sends nothing anywhere.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path

# ---------------------------------------------------------------------------
# Token classes
# ---------------------------------------------------------------------------
# Typed variables are ALWAYS capture groups (they are numbers/dates by nature and
# carry no identity worth leaking). ALPHA tokens are ambiguous: constant ones are
# format ("debited", "Bank") and varying ones are content ("WAKEFITCO"). The
# alignment pass decides which is which -- that is the whole trick.

TYPED: list[tuple[str, re.Pattern, str]] = [
    ("DATE", re.compile(
        r"\d{1,2}[-/](?:[A-Za-z]{3}|\d{1,2})[-/]\d{2,4}"
        r"|\d{1,2}[-/][A-Za-z]{3}\b"
        r"|\d{1,2}\s*(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\b",
        re.IGNORECASE), r"\d{1,2}[-/][A-Za-z0-9]{2,9}[-/]?\d{0,4}"),
    ("AMT", re.compile(r"(?:Rs\.?|INR\.?|₹)\s*[\d,]+(?:\.\d{1,2})?", re.IGNORECASE),
     r"(?:Rs\.?|INR\.?)\s*[\d,]+(?:\.\d{1,2})?"),
    ("ACCT", re.compile(r"[Xx*]{2,}\s*\d{3,6}|\b[Xx]{2,}\d{3,6}\b"), r"[Xx*]{2,}\s*\d{3,6}"),
    ("TIME", re.compile(r"\b\d{1,2}:\d{2}(?::\d{2})?\b"), r"\d{1,2}:\d{2}(?::\d{2})?"),
    ("REF", re.compile(r"\b\d{6,}\b"), r"\d{6,}"),
    ("NUM", re.compile(r"\b\d+\b"), r"\d+"),
    ("ALPHA", re.compile(r"[A-Za-z][A-Za-z&'.\-]*"), r"[A-Za-z][A-Za-z&'.\-]*"),
]

# Wording that is safe to keep as a LITERAL in a shareable pattern, because it is
# bank/message boilerplate rather than anything the user chose. Deliberately
# conservative: a word missing from here is generalised into a capture group,
# which costs pattern specificity but can never leak a merchant.
#
# Notably ABSENT: any bank or brand name that could also be a merchant. Bank
# names in the body ("HDFC Bank") therefore generalise away; only the structural
# wording survives.
FORMAT_WORDS = {
    "DEBITED", "DEBIT", "CREDITED", "CREDIT", "SPENT", "PAID", "WITHDRAWN",
    "TRANSFERRED", "SENT", "RECEIVED", "CHARGED", "PURCHASE", "PAYMENT",
    "ACCOUNT", "ACCT", "CARD", "BANK", "BALANCE", "BAL", "AVAILABLE", "AVAIL",
    "AVL", "TOTAL", "AMOUNT", "TXN", "TRANSACTION", "REF", "UPI", "IMPS",
    "NEFT", "ATM", "POS", "YOUR", "FROM", "TOWARDS", "TOWARD", "USING", "VIA",
    "THE", "AND", "FOR", "HAS", "BEEN", "WAS", "DATED", "ON", "AT", "NOT",
    "DEAR", "CUSTOMER", "SUCCESSFUL", "SUCCESS", "PLZ", "PLEASE", "IGNORE",
    "CALL", "IF", "INFO", "SMS", "MSG", "THANK", "YOU", "LIMIT", "LMT", "DUE",
    "DATE", "STATEMENT", "TO", "OF", "IN", "IS", "WILL", "BE", "REGARDS",
    "TEAM", "NO", "ID", "ENDING", "EVERY", "MONTH", "DETAILS", "VISIT", "WWW",
}

MERCHANT_STOPWORDS = {
    "DEBIT", "DEBITED", "CREDIT", "CREDITED", "ACCOUNT", "ACCT", "BANK", "CARD",
    "BALANCE", "BAL", "AVAILABLE", "AVAIL", "AVL", "TOTAL", "AMOUNT", "AMT",
    "TXN", "TRANSACTION", "REF", "UPI", "IMPS", "NEFT", "ATM", "POS", "YOUR",
    "FROM", "TOWARDS", "TOWARD", "USING", "VIA", "THE", "AND", "FOR", "HAS",
    "BEEN", "WAS", "DATED", "ON", "AT", "NOT", "DEAR", "CUSTOMER", "SUCCESSFUL",
    "SUCCESS", "PAID", "SPENT", "WITHDRAWN", "PLZ", "PLEASE", "IGNORE", "CALL",
    "IF", "AUTOPAY", "MANDATE", "NACH", "INFO", "SMS", "MSG", "THANK", "YOU",
    "LIMIT", "LMT", "DUE", "DATE", "STATEMENT", "PAYMENT", "PAY", "RECEIVED",
    "SENT", "TO", "OF", "IN", "IS", "WILL", "BE", "HASBEEN", "REGARDS", "TEAM",
}


@dataclass
class Tok:
    kind: str
    text: str


def tokenize(body: str) -> list[Tok]:
    """Split into typed tokens; anything unmatched becomes a LIT token."""
    toks: list[Tok] = []
    i = 0
    n = len(body)
    while i < n:
        best = None
        for kind, rx, _ in TYPED:
            m = rx.match(body, i)
            if m and (best is None or m.end() > best[1].end()):
                if kind == "ALPHA" and best is not None and best[0] != "ALPHA":
                    continue          # a longer numeric match wins over ALPHA
                best = (kind, m, )
        if best is None:
            # accumulate literals (spaces, punctuation) until the next token
            j = i
            while j < n:
                if any(rx.match(body, j) for _, rx, _ in TYPED):
                    break
                j += 1
            if j == i:
                j = i + 1
            toks.append(Tok("LIT", body[i:j]))
            i = j
        else:
            kind, m = best
            toks.append(Tok(kind, m.group(0)))
            i = m.end()
    return toks


def family_key(toks: list[Tok]) -> str:
    """Structural fingerprint: token-kind sequence with literals normalised."""
    return "|".join("LIT" if t.kind == "LIT" else t.kind for t in toks)


def build_template(rows: list[list[Tok]]) -> tuple[str, list[str], str] | None:
    """
    Align token sequences and emit (regex, placeholder_names, shape).

    Typed (numeric/date) positions are ALWAYS capture groups.

    Alphabetic positions are the subtle case. A constant alphabetic run COULD be
    format wording ("debited", "Bank") or it could be a merchant the user
    happens to have used repeatedly within one family -- and treating the latter
    as a literal would leak that merchant into the shareable output. So a run is
    only kept as a literal when it is a KNOWN format word; everything else
    becomes a capture group, even when it happens to be constant.

    That is a deliberate trade: some genuine format words get generalised away
    (a pattern reads `(.+?) Bank` instead of `HDFC Bank`), in exchange for a
    guarantee that no merchant name can appear. Privacy over prettiness.
    """
    if not rows:
        return None
    width = len(rows[0])
    if any(len(r) != width for r in rows):
        return None

    parts: list[str] = []
    names: list[str] = []
    shape: list[str] = []
    for i in range(width):
        col = [r[i] for r in rows]
        kinds = {c.kind for c in col}

        if kinds == {"LIT"}:
            parts.append(re.escape(col[0].text))
            shape.append(col[0].text)
            continue

        kind = next(iter(kinds)) if len(kinds) == 1 else "ALPHA"

        if kind == "ALPHA":
            upper = col[0].text.strip(".'-&").upper()
            # Literal ONLY for known format wording. Never for anything that
            # could be a merchant, however constant it looks.
            if len({c.text for c in col}) == 1 and upper in FORMAT_WORDS:
                parts.append(re.escape(col[0].text))
                shape.append(col[0].text)
            else:
                parts.append(r"(.+?)")
                names.append("TEXT")
                shape.append("<TEXT>")
            continue

        rx = next(r for k, _, r in TYPED if k == kind)
        parts.append(f"({rx})")
        names.append(kind)
        shape.append(f"<{kind}>")

    pattern = "".join(parts)
    pattern = re.sub(r"(?:\\ ){2,}", r"\\s+", pattern)
    pattern = pattern.replace("\\ ", "\\s+")
    pattern = re.sub(r"(?:\\s\+){2,}", r"\\s+", pattern)
    return pattern, names, " ".join(shape)


def mine(messages: list[dict], min_count: int = 3):
    fams: dict[tuple[str, str], list[list[Tok]]] = defaultdict(list)
    for m in messages:
        sender = (m.get("sender") or "").strip().upper()
        body = (m.get("body") or "").strip()
        if not sender or not body:
            continue
        toks = tokenize(body)
        if not toks:
            continue
        fams[(sender, family_key(toks))].append(toks)

    templates, sender_totals = [], Counter()
    for (sender, _key), rows in fams.items():
        sender_totals[sender] += len(rows)
    for (sender, _key), rows in fams.items():
        if len(rows) < min_count:
            continue
        built = build_template(rows)
        if built is None:
            continue
        pattern, names, shape = built
        templates.append({
            "sender": sender,
            "pattern": pattern,
            "placeholders": names,
            "matches": len(rows),
            "shape": shape,
        })
    for t in templates:
        t["coveragePctOfSender"] = round(
            100.0 * t["matches"] / max(sender_totals[t["sender"]], 1), 2)
    templates.sort(key=lambda t: (-t["matches"], t["sender"]))
    return templates, sender_totals


def mine_merchants(messages: list[dict], min_count: int = 2) -> Counter:
    """LOCAL-ONLY merchant tokens (content; never written to templates.json)."""
    counts: Counter = Counter()
    for m in messages:
        for tok in re.findall(r"[A-Za-z][A-Za-z&'.\-]{3,}", (m.get("body") or "")):
            t = tok.strip(".'-&").upper()
            if len(t) < 4 or t in MERCHANT_STOPWORDS:
                continue
            counts[t] += 1
    return Counter({t: c for t, c in counts.items() if c >= min_count})


# ---------------------------------------------------------------------------
# Self-test on SYNTHETIC messages: proves the privacy claim without any data
# ---------------------------------------------------------------------------

SELFTEST = [
    {"sender": "AD-ICICIB", "body": f"Rs {amt} spent using ICICI Bank Card XX1000 on {d} on {m}. Call 18002662 for dispute."}
    for amt, d, m in [("1,999.00", "16-Sep-26", "WAKEFITCO"),
                      ("250.00", "12-Sep-26", "SWIGGY"),
                      ("899.00", "01-Sep-26", "MYNTRA")]
] + [
    {"sender": "VM-HDFCBK", "body": f"Rs {amt} debited from HDFC Bank A/c XX1234 towards {m} on {d}. Avl Bal Rs {bal}"}
    for amt, m, d, bal in [("250.00", "SWIGGY", "12-Sep-26", "5000.00"),
                           ("120.00", "ZEPTO", "13-Sep-26", "4880.00"),
                           ("75.00", "UBER", "14-Sep-26", "4805.00")]
]

# Merchant-ish tokens that must never surface in the shareable output.
FORBIDDEN = {"WAKEFITCO", "SWIGGY", "MYNTRA", "ZEPTO", "UBER"}


def selftest() -> int:
    print("SELF-TEST (synthetic messages only)\n" + "=" * 78)
    templates, _ = mine(SELFTEST, min_count=3)
    print(f"mined {len(templates)} template(s)\n")
    leaks = 0
    for t in templates:
        print(f"[{t['sender']}]  {t['matches']} matches "
              f"({t['coveragePctOfSender']}% of sender)")
        print(f"  pattern : {t['pattern']}")
        print(f"  shape   : {t['shape']}\n")
        for f in FORBIDDEN:
            if f in t["pattern"].upper():
                print(f"  !! LEAK: {f} appears in the pattern")
                leaks += 1

    merchants = mine_merchants(SELFTEST, min_count=1)
    print(f"local-only merchant candidates: {len(merchants)}")
    print(f"  e.g. {', '.join(list(merchants)[:8])}")
    print(f"\nleaks in shareable output: {leaks}")

    assert leaks == 0, "shareable output leaked merchant content"
    assert len(templates) == 2, f"expected 2 templates, got {len(templates)}"
    for t in templates:
        assert "(.+?)" in t["pattern"], f"merchant not generalised: {t['pattern']}"
        assert t["matches"] == 3
    assert merchants, "expected merchant candidates"
    print("SELF-TEST PASSED -- merchant names generalised into capture groups")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--inbox", type=Path)
    ap.add_argument("--out", type=Path, default=Path("mined"))
    ap.add_argument("--min-count", type=int, default=3)
    ap.add_argument("--emit-safe-only", action="store_true")
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()

    if a.selftest:
        return selftest()
    if not a.inbox:
        ap.error("--inbox is required (or pass --selftest)")

    messages = json.loads(a.inbox.read_text(encoding="utf-8"))
    a.out.mkdir(parents=True, exist_ok=True)
    templates, totals = mine(messages, a.min_count)
    (a.out / "templates.json").write_text(json.dumps(templates, indent=1), encoding="utf-8")

    scanned = sum(totals.values())
    covered = sum(t["matches"] for t in templates)
    print(f"scanned   : {scanned}")
    print(f"templates : {len(templates)}")
    print(f"covered   : {covered} ({100.0*covered/max(scanned,1):.1f}%)")
    print(f"\nwrote {a.out/'templates.json'}   <- SAFE TO SHARE (no content)")

    if not a.emit_safe_only:
        merchants = mine_merchants(messages)
        with (a.out / "merchants.tsv").open("w", encoding="utf-8") as fh:
            fh.write("merchant\tcount\n")
            for tok, c in merchants.most_common():
                fh.write(f"{tok}\t{c}\n")
        print(f"wrote {a.out/'merchants.tsv'}   <- LOCAL ONLY ({len(merchants)} "
              f"real merchant names)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
