#!/usr/bin/env python3
"""
Turn `adb shell content query` output into the inbox.json that mine.py reads.

YOU run this. It stays on your machine; nothing is uploaded.

    adb shell content query --uri content://sms/inbox \
        --projection _id:address:date:body > raw.txt
    python3 export_inbox.py raw.txt inbox.json

`content query` prints one record per row, but SMS bodies contain real newlines,
so a record continues until the next "Row: " line. Body is projected LAST so an
embedded comma cannot be mistaken for a field separator.

Optional --since YYYY-MM-DD trims to recent messages (smaller file, same rules).
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import re
import sys
from pathlib import Path

RECORD_START = re.compile(r"^Row: \d+ ")
FIELD_RE = re.compile(
    r"^Row: \d+ _id=(\d+), address=(.*?), date=(\d+), body=(.*)$", re.DOTALL)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("raw", type=Path)
    ap.add_argument("out", type=Path)
    ap.add_argument("--since", help="YYYY-MM-DD; keep messages on/after this date")
    a = ap.parse_args()

    cutoff = None
    if a.since:
        cutoff = dt.datetime.strptime(a.since, "%Y-%m-%d").timestamp() * 1000

    records: list[str] = []
    for line in a.raw.read_text(encoding="utf-8", errors="replace").splitlines():
        if RECORD_START.match(line):
            records.append(line)
        elif records:
            records[-1] += "\n" + line          # multi-line SMS body

    out, skipped = [], 0
    for raw in records:
        m = FIELD_RE.match(raw)
        if not m:
            skipped += 1
            continue
        _id, address, date_ms, body = m.groups()
        ts = int(date_ms)
        if cutoff is not None and ts < cutoff:
            continue
        out.append({"id": int(_id), "sender": address, "date": ts, "body": body})

    out.sort(key=lambda r: r["date"])
    a.out.write_text(json.dumps(out, indent=1, ensure_ascii=False), encoding="utf-8")
    print(f"wrote {len(out)} messages -> {a.out}   (unparsed lines: {skipped})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
