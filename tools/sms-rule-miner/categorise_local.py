#!/usr/bin/env python3
"""
Categorise the LOCAL-ONLY merchant list using a LOCAL LLM (Ollama).

This closes the loop without any data leaving the machine:

    inbox  ->  mine.py      -> templates.json (shareable) + merchants.tsv (local)
    inbox  ->  discover.py  -> templates.json with debit/credit/NOT_A_TXN
    merchants.tsv -> THIS -> merchant_categories.tsv   (still local)

The model runs on localhost. There is no outbound request in this file, and the
script refuses to talk to anything but a loopback address.

Why a local model is the right tool here: categorising "WAKEFITCO" needs world
knowledge no rule table has, which is exactly what an LLM brings -- but it needs
the merchant NAME, which is the one thing that cannot be generalised away. A
hosted model would mean shipping your spending history to a third party. A local
one does not.

Output is a plain (merchant, category) TSV. That mapping -- unlike the messages --
is a reasonable thing to share if you want it applied to the app, because a brand
name plus a category is far less revealing than the message that produced it.
Your call.

USAGE
    ollama serve                       # if not already running
    ollama list                        # confirm the model is pulled

    python3 categorise_local.py --merchants mined/merchants.tsv \
        --model ornith-1.5:9b --out mined/merchant_categories.tsv

    # dry run: show the first 10 decisions without writing
    python3 categorise_local.py --merchants mined/merchants.tsv --limit 10
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.parse
import urllib.request
from pathlib import Path

OLLAMA = "http://127.0.0.1:11434"

# The app's canonical taxonomy (AGENTS.md section 5). Anything the model returns
# outside this set is rejected rather than trusted -- a hallucinated category
# would silently create an off-taxonomy bucket the DAO and UI cannot handle.
CATEGORIES = [
    "Food & Drink", "Groceries", "Transport", "Shopping",
    "Bills & Utilities", "Rent & Home", "Health", "Transfers", "Other",
]

SYSTEM = (
    "You categorise Indian merchants into exactly one category. "
    "Reply with JSON only, no prose."
)

PROMPT = """Categorise this merchant from an Indian bank SMS into exactly one category.

Merchant: {merchant}

Categories: {cats}

Rules:
- Answer for the MERCHANT, not for a payment app. "SWIGGY" is Food & Drink.
- Banks, wallets, UPI handles and person-to-person names are "Transfers".
- Loans, EMI, SIP and mutual-fund payments are "Other".
- If genuinely unknown, answer "Other". Do not guess a specific category.

Reply as JSON: {{"category": "<one of the categories>"}}"""


def _assert_loopback(url: str) -> None:
    host = urllib.parse.urlparse(url).hostname
    if host not in ("127.0.0.1", "localhost", "::1"):
        raise SystemExit(f"refusing non-loopback host: {host}")


def ollama_generate(model: str, prompt: str, timeout: int = 120) -> str:
    _assert_loopback(OLLAMA)
    body = json.dumps({
        "model": model,
        "prompt": prompt,
        "system": SYSTEM,
        "stream": False,
        "format": "json",          # constrain to JSON
        "options": {"temperature": 0},   # deterministic: same merchant, same answer
    }).encode()
    req = urllib.request.Request(
        f"{OLLAMA}/api/generate", data=body,
        headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.loads(r.read().decode())["response"]


def categorise(model: str, merchant: str) -> tuple[str, bool]:
    """Returns (category, was_valid). Invalid answers fall back to Other."""
    prompt = PROMPT.format(merchant=merchant, cats=", ".join(CATEGORIES))
    try:
        raw = ollama_generate(model, prompt)
        obj = json.loads(raw)
        cat = str(obj.get("category", "")).strip()
    except Exception as e:
        print(f"    ! {merchant}: {type(e).__name__}: {e}", file=sys.stderr)
        return "Other", False
    if cat in CATEGORIES:
        return cat, True
    # tolerate case/spacing drift, then reject anything off-taxonomy
    for c in CATEGORIES:
        if c.lower().replace(" ", "") == cat.lower().replace(" ", ""):
            return c, True
    return "Other", False


def load_merchants(path: Path) -> list[tuple[str, int]]:
    """
    Accept either merchant-list format.

    1. TSV from merchants.py / mine.py:
           merchant<TAB>count
    2. The app's own LOCAL-ONLY review file, written by AccuracyAudit:
           Top uncategorised merchants (LOCAL REVIEW ONLY)
           distinct=299  rows=1586

                12  SOMEMERCHANT

    Prefer (2) when you have it. It is derived from the app's OWN parse results,
    so it is already de-noised by the gates that correctly reject ~72% of
    messages, and it is the authoritative set of merchants the app failed to
    categorise. Re-deriving that list from raw SMS is strictly worse: mining
    pulls in bank names, "Retrieval Reference Number" boilerplate and promo copy.
    """
    rows: list[tuple[str, int]] = []
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.rstrip()
        if not line or line.startswith("Top uncategorised") or line.startswith("distinct="):
            continue
        if line.startswith("merchant\t"):
            continue
        if "\t" in line:
            parts = line.split("\t")
            if len(parts) >= 2 and parts[1].strip().isdigit():
                rows.append((parts[0].strip(), int(parts[1])))
                continue
        # app format: "<count>  MERCHANT"
        m = re.match(r"^\s*(\d+)\s+(.+?)\s*$", line)
        if m:
            rows.append((m.group(2), int(m.group(1))))
    return rows


def main() -> int:
    ap = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--merchants", type=Path, required=True,
                    help="merchants.tsv from mine.py (LOCAL ONLY file)")
    ap.add_argument("--model", default="ornith-1.5:9b")
    ap.add_argument("--out", type=Path, default=Path("merchant_categories.tsv"))
    ap.add_argument("--limit", type=int, default=0, help="0 = all")
    ap.add_argument("--cache", type=Path, default=Path(".categorise_cache.json"))
    a = ap.parse_args()

    rows = load_merchants(a.merchants)
    if not rows:
        print("no merchants found", file=sys.stderr)
        return 1
    if a.limit:
        rows = rows[:a.limit]

    cache: dict[str, str] = {}
    if a.cache.exists():
        try:
            cache = json.loads(a.cache.read_text(encoding="utf-8"))
        except Exception:
            cache = {}

    print(f"model      : {a.model}")
    print(f"merchants  : {len(rows)}")
    print(f"cache hits : {sum(1 for m, _ in rows if m in cache)}\n")

    results, invalid = [], 0
    for i, (merchant, count) in enumerate(rows, 1):
        if merchant in cache:
            cat = cache[merchant]
        else:
            cat, ok = categorise(a.model, merchant)
            if not ok:
                invalid += 1
            cache[merchant] = cat
            if i % 10 == 0:
                a.cache.write_text(json.dumps(cache, indent=1), encoding="utf-8")
        results.append((merchant, cat, count))
        print(f"  [{i:>4}/{len(rows)}] {merchant:<24} -> {cat}")

    a.cache.write_text(json.dumps(cache, indent=1), encoding="utf-8")

    if a.limit:
        print("\n(dry run -- --limit set, nothing written)")
        return 0

    with a.out.open("w", encoding="utf-8") as fh:
        fh.write("merchant\tcategory\tcount\n")
        for m, c, n in sorted(results, key=lambda r: (r[1], -r[2])):
            fh.write(f"{m}\t{c}\t{n}\n")

    from collections import Counter
    dist = Counter(c for _, c, _ in results)
    print(f"\nwrote {a.out}")
    print(f"off-taxonomy answers rejected: {invalid}")
    print("category distribution:")
    for c, n in dist.most_common():
        print(f"  {n:>4}  {c}")
    print(f"\n'Other' remaining: {dist.get('Other', 0)}/{len(results)} "
          f"({100.0*dist.get('Other',0)/len(results):.1f}%)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
