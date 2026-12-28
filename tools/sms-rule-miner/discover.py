#!/usr/bin/env python3
"""
Iteratively DISCOVER SMS rules: patterns + debit/credit direction + rejection.

This is the learning loop. It has no labels and no gradient -- the training
signal is SELF-CONSISTENCY:

    a template is valid only when every message matching it AGREES on direction
    (debit vs credit vs not-a-transaction). Disagreement means the template is
    under-generalised, so it is SPLIT on the token that best separates the
    disagreeing messages, and the split is re-tested.

Repeat until every surviving template is consistent or too rare to matter. The
objective it maximises is (messages covered) x (templates consistent), and it
prints that curve every round so progress is measurable rather than asserted.

Three things fall out of the loop for free:

  * DIRECTION -- "debited"/"spent" vs "credited"/"received", read from the
    template's constant tokens, so the pattern itself encodes direction.
  * REJECTION -- messages with no direction verb settle as NOT_A_TXN (OTPs,
    promos, balance enquiries). This is the class the off-the-shelf classifier
    lacked entirely and force-labelled as spends.
  * TOKEN-LEVEL verbs -- matching whole tokens rather than substrings makes the
    "charged" inside "recharged" bug structurally impossible.

PRIVACY: identical to mine.py. Alphabetic runs become literals ONLY when they are
known format words; everything else becomes a capture group even when constant,
so no merchant name can reach the output. `--selftest` asserts this.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from mine import FORMAT_WORDS, Tok, tokenize, family_key  # noqa: E402

# ---------------------------------------------------------------------------
# Direction vocabulary (whole tokens, never substrings)
# ---------------------------------------------------------------------------

# Verb forms only. Bare "DEBIT"/"CREDIT" and "DR"/"CR" are deliberately ABSENT:
# they are nouns as often as verbs ("Credit Card", "Debit Card", "Bal Rs 3303 CR"),
# so including them made a minimum-due notice read as BOTH debit and credit and
# collapse into AMBIGUOUS. Direction must come from an unambiguous verb.
DEBIT_TOKENS = {
    "DEBITED", "SPENT", "PAID", "WITHDRAWN", "CHARGED", "PURCHASED",
    "SENT", "TRANSFERRED", "DEDUCTED", "DEBITS", "AUTOPAY", "MANDATE",
    "NACH", "ECS",
}
CREDIT_TOKENS = {
    "CREDITED", "RECEIVED", "REFUNDED", "DEPOSITED", "REVERSAL", "REFUND",
    "CASHBACK", "SALARY",
}
# Future/conditional/notice markers: the message DESCRIBES a transaction rather
# than confirming one. "will be debited" is not a debit.
NOTICE_TOKENS = {
    "WILL", "SHALL", "DUE", "EXPIRES", "EXPIRE", "EXPIRING", "IGNORE",
    "ABOUT", "REMINDER", "UPCOMING", "SCHEDULED", "AVOID", "PAY", "RECHARGE",
    "OFFER", "GET", "CLAIM", "CASHBACK", "WIN", "CONGRATULATIONS",
}

DEBIT, CREDIT, NOT_A_TXN, AMBIGUOUS = "DEBIT", "CREDIT", "NOT_A_TXN", "AMBIGUOUS"


def direction_of(toks: list[Tok]) -> str:
    """Direction from a single message's whole-token evidence."""
    words = {t.text.strip(".'-&").upper() for t in toks if t.kind == "ALPHA"}
    d = len(words & DEBIT_TOKENS) > 0
    c = len(words & CREDIT_TOKENS) > 0
    notice = len(words & NOTICE_TOKENS) > 0
    if d and c:
        return AMBIGUOUS
    if d:
        # A debit verb inside notice language ("will be debited", "Rs X due")
        # describes a future event; it is not a completed transaction.
        return NOT_A_TXN if notice else DEBIT
    if c:
        return NOT_A_TXN if notice else CREDIT
    return NOT_A_TXN


# ---------------------------------------------------------------------------
# Template emission (same privacy rule as mine.py, reusing its allowlist)
# ---------------------------------------------------------------------------

def build_pattern(rows: list[list[Tok]]) -> tuple[str, list[str], list[str]] | None:
    if not rows:
        return None
    width = len(rows[0])
    if any(len(r) != width for r in rows):
        return None

    parts, names, consts = [], [], []
    for i in range(width):
        col = [r[i] for r in rows]
        kinds = {c.kind for c in col}
        if kinds == {"LIT"}:
            parts.append(re.escape(col[0].text))
            continue
        kind = next(iter(kinds)) if len(kinds) == 1 else "ALPHA"
        if kind == "ALPHA":
            upper = col[0].text.strip(".'-&").upper()
            if len({c.text for c in col}) == 1 and upper in FORMAT_WORDS:
                parts.append(re.escape(col[0].text))
                consts.append(upper)
            else:
                parts.append(r"(.+?)")
                names.append("TEXT")
            continue
        rx = next((r for k, _, r in _TYPED_RX if k == kind), r".+?")
        parts.append(f"({rx})")
        names.append(kind)

    pattern = "".join(parts)
    pattern = re.sub(r"(?:\\ ){2,}", r"\\s+", pattern)
    pattern = pattern.replace("\\ ", "\\s+")
    pattern = re.sub(r"(?:\\s\+){2,}", r"\\s+", pattern)
    return pattern, names, consts


from mine import TYPED as _TYPED_RX  # noqa: E402


# ---------------------------------------------------------------------------
# The discovery loop
# ---------------------------------------------------------------------------

class Family:
    __slots__ = ("sender", "rows")

    def __init__(self, sender: str, rows: list[list[Tok]]):
        self.sender, self.rows = sender, rows

    def directions(self) -> Counter:
        return Counter(direction_of(r) for r in self.rows)

    def split_index(self) -> int | None:
        """
        Position of the alphabetic token that best separates the disagreeing
        directions: pick the varying position whose values are most predictive
        of direction. Returns None when no split helps.
        """
        if len(self.rows) < 2:
            return None
        width = len(self.rows[0])
        best, best_score = None, 0.0
        for i in range(width):
            col = [r[i] for r in self.rows]
            if len({c.text for c in col}) < 2:
                continue
            if not all(c.kind == "ALPHA" for c in col):
                continue
            # purity gain: how well this position's value predicts direction
            buckets: dict[str, Counter] = defaultdict(Counter)
            for c, r in zip(col, self.rows):
                buckets[c.text.upper()][direction_of(r)] += 1
            score = sum(
                max(b.values()) for b in buckets.values()) / len(self.rows)
            if score > best_score + 1e-9:
                best, best_score = i, score
        return best if best_score >= 0.90 else None

    def split_on(self, idx: int) -> list["Family"]:
        groups: dict[str, list[list[Tok]]] = defaultdict(list)
        for r in self.rows:
            groups[r[idx].text.upper()].append(r)
        return [Family(self.sender, v) for v in groups.values()]


def discover(messages: list[dict], min_support: int = 3, max_rounds: int = 12,
             verbose: bool = True):
    """
    Iteratively refine families into direction-consistent templates.

    WIDTH LIMITATION (known, and the main source of lost coverage): a family is a
    group of messages with an identical token-KIND sequence, so a merchant that
    is one word in some messages and two in others ("SWIGGY" vs "ACME PAYROLL")
    puts them in different families. Each fragment then has to clear
    [min_support] on its own, and a fragment that cannot is dropped entirely --
    silently, which is the dangerous part. Lowering min_support recovers them at
    the cost of accepting rarer (less trustworthy) templates; the round log makes
    the trade visible. A proper fix is a wildcard span absorbing a variable
    number of ALPHA tokens, which is not implemented here.
    """
    fams: dict[tuple[str, str], list[list[Tok]]] = defaultdict(list)
    for m in messages:
        sender = (m.get("sender") or "").strip().upper()
        body = (m.get("body") or "").strip()
        if not sender or not body:
            continue
        toks = tokenize(body)
        if toks:
            fams[(sender, family_key(toks))].append(toks)

    queue = [Family(s, rows) for (s, _k), rows in fams.items()]
    accepted: list[dict] = []
    rounds_log: list[tuple[int, int, int, int]] = []

    for rnd in range(1, max_rounds + 1):
        nxt: list[Family] = []
        for fam in queue:
            if len(fam.rows) < min_support:
                continue
            dirs = fam.directions()
            # Drop AMBIGUOUS-only residue: a message with both a debit and a
            # credit verb ("refund credited") is genuinely mixed and is not a
            # template we can trust either way.
            decisive = {d for d in dirs if d != AMBIGUOUS}
            if len(decisive) == 1 and AMBIGUOUS not in dirs:
                built = build_pattern(fam.rows)
                if built is None:
                    continue
                pattern, names, consts = built
                accepted.append({
                    "sender": fam.sender,
                    "pattern": pattern,
                    "placeholders": names,
                    "direction": next(iter(decisive)),
                    "matches": len(fam.rows),
                    "_rows": fam.rows,
                })
                continue
            idx = fam.split_index()
            if idx is None:
                # Cannot separate -> emit per-direction residue so coverage is
                # not silently lost, tagged so it can be reviewed.
                built = build_pattern(fam.rows)
                if built is not None:
                    pattern, names, _ = built
                    accepted.append({
                        "sender": fam.sender,
                        "pattern": pattern,
                        "placeholders": names,
                        "direction": "MIXED",
                        "matches": len(fam.rows),
                        "_rows": fam.rows,
                    })
                continue
            nxt.extend(f for f in fam.split_on(idx) if len(f.rows) >= min_support)
        covered = sum(t["matches"] for t in accepted)
        rounds_log.append((rnd, len(queue), len(accepted), covered))
        if verbose:
            print(f"  round {rnd:>2}: families {len(queue):>5} -> "
                  f"templates {len(accepted):>4}  covered {covered:>6}")
        if not nxt:
            break
        queue = nxt

    totals = Counter()
    for m in messages:
        s = (m.get("sender") or "").strip().upper()
        if s:
            totals[s] += 1
    for t in accepted:
        t["coveragePctOfSender"] = round(
            100.0 * t["matches"] / max(totals[t["sender"]], 1), 2)
    accepted.sort(key=lambda t: (-t["matches"], t["sender"]))
    return accepted, totals, rounds_log


def shareable(templates: list[dict]) -> list[dict]:
    return [{k: v for k, v in t.items() if k != "_rows"} for t in templates]


# ---------------------------------------------------------------------------
# Self-test
# ---------------------------------------------------------------------------

SELFTEST = (
    # HDFC debit, consistent shape -> DEBIT
    [
        {"sender": "VM-HDFCBK",
         "body": f"Rs {a} debited from HDFC Bank A/c XX1234 towards {m} on {d}. Avl Bal Rs {b}"}
        for a, m, d, b in [("250.00", "SWIGGY", "12-Sep-26", "5000.00"),
                           ("120.00", "ZEPTO", "13-Sep-26", "4880.00"),
                           ("75.00", "UBER", "14-Sep-26", "4805.00")]
    ]
    # same SENDER, opposite direction -> must SPLIT, not merge
    # (payers are single tokens so the three form ONE family; a two-word payer
    # would widen the token sequence and form a smaller family -- see the
    # WIDTH LIMITATION note on discover())
    + [
        {"sender": "VM-HDFCBK",
         "body": f"Rs {a} credited to HDFC Bank A/c XX1234 from {m} on {d}. Avl Bal Rs {b}"}
        for a, m, d, b in [("45000.00", "ACME", "01-Sep-26", "50000.00"),
                           ("300.00", "RAHUL", "02-Sep-26", "50300.00"),
                           ("150.00", "PRIYA", "03-Sep-26", "50450.00")]
    ]
    # promos -> NOT_A_TXN even though they contain "Recharge"
    + [
        {"sender": "AX-650003-P",
         "body": f"Your Airtel pack on 98{a} is about to expire! Recharge now with Rs {b} to stay connected."}
        for a, b in [("111", "449"), ("222", "549"), ("333", "649")]
    ]
    # future-tense notice -> NOT_A_TXN even though it contains "debited"
    + [
        {"sender": "AD-ICICIT-S",
         "body": f"Minimum Amount of Rs {a} due on ICICI Bank Credit Card XX1000 will be debited on {d}. Ignore if paid"}
        for a, d in [("5000.00", "05-Oct-26"), ("6000.00", "05-Nov-26"),
                     ("7000.00", "05-Dec-26")]
    ]
)

FORBIDDEN = {"SWIGGY", "ZEPTO", "UBER", "RAHUL", "PRIYA", "ACME", "PAYROLL",
             "NETFLIX", "AIRTEL", "MINIMUM", "WAKEFITCO"}


def selftest() -> int:
    print("SELF-TEST -- discovery loop on synthetic messages\n" + "=" * 84)
    templates, totals, _ = discover(SELFTEST, min_support=3)
    print("=" * 84)

    leaks = 0
    seen_dirs = Counter()
    for t in templates:
        seen_dirs[t["direction"]] += 1
        print(f"\n[{t['sender']}]  {t['direction']:<9} {t['matches']} matches "
              f"({t['coveragePctOfSender']}% of sender)")
        print(f"  {t['pattern'][:150]}")
        for f in FORBIDDEN:
            if f in t["pattern"].upper():
                print(f"  !! LEAK: {f}")
                leaks += 1

    print("\n" + "=" * 84)
    print(f"templates: {len(templates)}   directions: {dict(seen_dirs)}")
    print(f"leaks     : {leaks}")

    assert leaks == 0, "shareable output leaked message content"
    assert seen_dirs[DEBIT] >= 1, "failed to learn a DEBIT template"
    assert seen_dirs[CREDIT] >= 1, "failed to learn a CREDIT template"
    assert seen_dirs[NOT_A_TXN] >= 1, "failed to learn a NOT_A_TXN template"
    assert seen_dirs["MIXED"] == 0, "a mixed-direction template survived"
    for t in templates:
        if t["direction"] == DEBIT:
            assert "debited" in t["pattern"], t["pattern"]
        if t["direction"] == CREDIT:
            assert "credited" in t["pattern"], t["pattern"]
    print("SELF-TEST PASSED -- debit, credit and rejection all separated,")
    print("                   and no merchant name reached the output.")
    return 0


# ---------------------------------------------------------------------------

def main() -> int:
    ap = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--inbox", type=Path)
    ap.add_argument("--out", type=Path, default=Path("discovered"))
    ap.add_argument("--min-support", type=int, default=3)
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()

    if a.selftest:
        return selftest()
    if not a.inbox:
        ap.error("--inbox is required (or pass --selftest)")

    messages = json.loads(a.inbox.read_text(encoding="utf-8"))
    print("running discovery loop...")
    templates, totals, log = discover(messages, a.min_support)

    a.out.mkdir(parents=True, exist_ok=True)
    (a.out / "templates.json").write_text(
        json.dumps(shareable(templates), indent=1), encoding="utf-8")

    scanned = sum(totals.values())
    covered = sum(t["matches"] for t in templates)
    dirs = Counter(t["direction"] for t in templates)
    print(f"\nscanned   : {scanned}")
    print(f"templates : {len(templates)}  {dict(dirs)}")
    print(f"covered   : {covered} ({100.0*covered/max(scanned,1):.1f}%)")
    print(f"\nwrote {a.out/'templates.json'}   <- SAFE TO SHARE")
    return 0


if __name__ == "__main__":
    sys.exit(main())
