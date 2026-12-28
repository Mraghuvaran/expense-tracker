#!/usr/bin/env python3
"""
Extract merchants POSITIONALLY, from discovered template capture groups.

Replaces the blind token harvest in mine.py's mine_merchants(), which took every
alphabetic token >=4 chars from every message in the inbox. That pulled promos and
spam into the merchant list -- 3,730 "merchants" including THIS, BOOKED, PLAY,
UPTO, VALIDITY, HTTP, DON'T, LACS, ABOUT, plus URL fragments like
KOTAK.BANK.IN. Almost all of them then categorised as "Other", which is correct
behaviour for the wrong input.

Three filters do the work:

  1. DIRECTIONS -- only templates discovered as DEBIT or CREDIT are mined. A
     promo is NOT_A_TXN, so its vocabulary never enters the list at all. This
     alone removes the bulk of the junk.
  2. POSITION -- the merchant is read from the template's capture group that
     follows a merchant marker ("towards", "at", "to", "from", "for", "vpa"),
     not from wherever a capitalised word happens to appear.
  3. SHAPE -- the value must look like a name, not a sentence word: alphabetic
     (plus a few separators), 4-24 chars, not a stopword, not a URL fragment.

USAGE
    python3 merchants.py --inbox inbox.json --templates discovered/templates.json \
        --out discovered/merchants.tsv

Output stays LOCAL ONLY -- it contains real merchant names by definition.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from mine import MERCHANT_STOPWORDS  # noqa: E402

# Words that introduce a merchant in Indian bank/UPI SMS.
#
# "from" is deliberately ABSENT: it introduces the SOURCE account, not a
# merchant ("debited from AXIS Bank A/c XX1234"). Including it made the extractor
# return bank names as merchants -- against a real inbox, AXIS (651) and ICICI
# (252) were the two largest "merchants", accounting for ~90% of all output.
# "to" is kept (P2P payee: "sent to RAHUL") but ranks below the strong markers.
MERCHANT_MARKERS = ("towards", "toward", "at", "vpa", "to", "for", "info")
STRONG_MARKERS = ("towards", "toward", "at", "vpa")

# Banks, wallets and payment rails: these appear in merchant POSITION in many
# message shapes but are never the merchant, so a captured value matching one is
# rejected outright rather than trusted on position alone.
INSTITUTIONS = {
    "AXIS", "ICICI", "HDFC", "SBI", "KOTAK", "IDFC", "IDBI", "PNB", "BOB",
    "YES", "INDUSIND", "FEDERAL", "CANARA", "UNION", "CENTRAL", "UCO",
    "RBL", "DBS", "HSBC", "CITI", "SC", "PAYTM", "PHONEPE", "GPAY",
    "GOOGLEPAY", "AMAZONPAY", "MOBIKWIK", "AIRTEL", "JIO", "VI", "BSNL",
    "BANK", "BANKS", "CREDIT", "DEBIT", "WALLET", "ACCOUNT", "SAVINGS",
}

# Bank/regulatory boilerplate that appears in merchant position in service and
# OTP notifications. A real inbox produced REISSUE (265), RETRIEVAL (16),
# REGULATORY (12), MERCHANTMANDATE (4), BLOCK (4) -- none of them merchants.
BOILERPLATE = {
    "REISSUE", "RETRIEVAL", "REGULATORY", "MERCHANTMANDATE", "MANDATE",
    "BLOCK", "BLOCKED", "UNBLOCK", "REFERENCE", "NUMBER", "NUMBER.", "RRNO",
    "AUTOPAY", "EMANDATE", "UPIMANDATE", "SUSPENDED", "REACTIVATE",
    "ACTIVATION", "VERIFICATION", "AUTHENTICATION", "TRANSACTIONAL",
    "INSTRUCTION", "REVERSAL", "REVERSED", "REQUEST", "REQUESTED", "PROCESSED",
    "SUCCESSFULLY", "DECLINED", "FAILED", "PENDING", "EXPIRED", "ATTEMPT",
}

# Extra words that are never merchants, on top of mine.MERCHANT_STOPWORDS.
JUNK = {
    "THIS", "THAT", "THE", "TILL", "UPTO", "VALIDITY", "CONSUMED", "LIVE",
    "LAST", "MISSED", "MOBILE", "HTTP", "HTTPS", "WWW", "CURRENT", "MONTHS",
    "MONTH", "LIFETIME", "BOOKING", "BOOKED", "BENEFITS", "LACS", "LAKH",
    "ABOUT", "NUMBER", "FIRST", "BEFORE", "AFTER", "PLAY", "NOW", "GET",
    "AVAIL", "CLICK", "VISIT", "APPLY", "OFFER", "OFFERS", "FREE", "SAVE",
    "ONLY", "MORE", "LESS", "EACH", "EVERY", "OTHER", "SAME", "NEXT", "WEEK",
    "DAYS", "HOURS", "MINUTES", "SECONDS", "TERMS", "CONDITIONS", "TANDC",
    "DONT", "DON'T", "CANT", "CAN'T", "WONT", "WON'T", "YOURS", "YOURSELF",
    "THANKS", "THANK", "REGARDS", "TEAM", "SUPPORT", "HELP", "HELPING",
    "KNOW", "MORE", "DETAILS", "CHECK", "UPDATE", "UPDATED", "RECENTLY",
}

# A merchant looks like a name: letters plus a little punctuation, no digits.
NAME_RE = re.compile(r"^[A-Za-z][A-Za-z0-9&'.\- ]{2,23}$")
URLISH_RE = re.compile(r"\.(IN|COM|ORG|NET|CO)\b|^WWW|HTTP", re.IGNORECASE)


def merchant_group_index(pattern: str) -> int | None:
    """
    1-based index of the capture group that holds the merchant.

    Scans for EVERY capturing group -- not just the `(.+?)` slots -- because the
    amount, account mask and date are capture groups too, so counting only the
    `(.+?)` occurrences yields an index that is too low (a pattern with an amount
    group first puts the merchant at group 6, not group 4).

    Among the `(.+?)` slots, the LAST one preceded (within ~40 chars) by a
    merchant marker wins, because that is where a bank puts the name
    ("towards SWIGGY", "at DMART", "to bigbasket@okaxis").
    """
    groups = 0
    best = None
    i, n = 0, len(pattern)
    while i < n:
        c = pattern[i]
        if c == "\\":                       # escaped char, skip the pair
            i += 2
            continue
        if c == "(":
            if pattern.startswith("(?:", i):   # non-capturing, not numbered
                i += 3
                continue
            groups += 1
            if pattern.startswith("(.+?)", i):
                preceding = pattern[max(0, i - 40):i].lower()
                if any(mk in preceding for mk in MERCHANT_MARKERS):
                    # only upgrade to a STRONG marker; a weak one ("to"/"for")
                    # must not override a strong position already found
                    if any(mk in preceding for mk in STRONG_MARKERS) or best is None:
                        best = groups
            i += 1
            continue
        i += 1
    return best


def looks_like_merchant(value: str) -> bool:
    v = value.strip().strip(".,;:")
    if not (4 <= len(v) <= 24):
        return False
    if not NAME_RE.match(v):
        return False
    if URLISH_RE.search(v):
        return False
    up = v.upper()
    if up in MERCHANT_STOPWORDS or up in JUNK:
        return False
    if up in INSTITUTIONS or up in BOILERPLATE:
        return False
    # single institution word inside a longer phrase, e.g. "AXIS BANK"
    if all(w in INSTITUTIONS for w in up.replace("-", " ").split()):
        return False
    # must contain a real word, not just initials or punctuation
    return bool(re.search(r"[A-Za-z]{3,}", v))


def main() -> int:
    ap = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--inbox", type=Path, required=True)
    ap.add_argument("--templates", type=Path, required=True,
                    help="discovered/templates.json (has 'direction')")
    ap.add_argument("--out", type=Path, default=Path("merchants.tsv"))
    ap.add_argument("--min-count", type=int, default=2)
    ap.add_argument("--include-nontxn", action="store_true",
                    help="also mine NOT_A_TXN templates (not recommended)")
    a = ap.parse_args()

    templates = json.loads(a.templates.read_text(encoding="utf-8"))
    messages = json.loads(a.inbox.read_text(encoding="utf-8"))

    by_sender: dict[str, list[dict]] = {}
    for m in messages:
        by_sender.setdefault((m.get("sender") or "").strip().upper(), []).append(m)

    counts: Counter = Counter()
    used_templates = skipped_non_txn = 0

    for t in templates:
        direction = t.get("direction", "DEBIT")
        if direction == "NOT_A_TXN" and not a.include_nontxn:
            skipped_non_txn += 1
            continue
        if direction == "MIXED":
            continue                      # untrustworthy, by definition
        gi = merchant_group_index(t["pattern"])
        if gi is None:
            continue
        try:
            rx = re.compile(t["pattern"])
        except re.error:
            continue
        used_templates += 1
        for m in by_sender.get(t["sender"], []):
            body = (m.get("body") or "").strip()
            if not body:
                continue
            mm = rx.fullmatch(body)
            if not mm:
                continue
            try:
                val = mm.group(gi)
            except IndexError:
                continue
            if val and looks_like_merchant(val):
                counts[val.strip().upper()] += 1

    kept = Counter({k: v for k, v in counts.items() if v >= a.min_count})
    with a.out.open("w", encoding="utf-8") as fh:
        fh.write("merchant\tcount\n")
        for k, v in kept.most_common():
            fh.write(f"{k}\t{v}\n")

    print(f"templates used          : {used_templates}")
    print(f"NOT_A_TXN skipped       : {skipped_non_txn}  <- promo/OTP vocab excluded")
    print(f"raw candidates          : {len(counts)}")
    print(f"kept (>= {a.min_count} occurrences): {len(kept)}")
    print(f"\nwrote {a.out}   <- LOCAL ONLY")
    print("top 15:")
    for k, v in kept.most_common(15):
        print(f"  {v:>4}  {k}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
