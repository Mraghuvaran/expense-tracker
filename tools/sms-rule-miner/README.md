# SMS Rule Miner

Mines SMS parsing rules — **templates with regex and positional capture groups** —
from a message export, entirely on your machine.

The point: Moneyview's parser works because its rules are *server-supplied
templates*, one per `(sender, message shape)`. This derives those same templates
from your own messages, without anyone (including an AI assistant) reading them.

---

## Privacy model

A template is produced by **aligning messages of the same shape** and keeping only
the tokens that are **constant** across them. Constants are format; variables are
content.

```
Rs 1,999.00 spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO ...
Rs   250.00 spent using ICICI Bank Card XX1000 on 12-Sep-26 on SWIGGY ...
Rs   899.00 spent using ICICI Bank Card XX1000 on 01-Sep-26 on MYNTRA ...

emitted:
  ((?:Rs\.?|INR\.?)\s*[\d,]+(?:\.\d{1,2})?)\s+spent\s+using\s+(.+?)\s+Bank\s+Card\s+
  ([Xx*]{2,}\s*\d{3,6})\s+on\s+(\d{1,2}[-/][A-Za-z0-9]{2,9}[-/]?\d{0,4})\s+on\s+
  (.+?)\s+Call\s+(\d{6,})\s+for\s+(.+?)
```

Amounts, account digits, phone numbers and **merchant names** all land inside
capture groups. The pattern records *structure*; it does not record *content*.

**The conservative choice.** A repeated merchant can look "constant" within one
message family — so a naïve miner would emit `WAKEFITCO` as a literal and leak it.
This miner only keeps an alphabetic run as a literal when it appears in
`FORMAT_WORDS`, a small allowlist of bank/message boilerplate. Anything else
becomes a capture group **even when constant**. The cost is that genuine format
words also generalise (`HDFC Bank` → `(.+?) Bank`); the benefit is that **no
merchant name can appear in the output**, which the self-test asserts.

### Two outputs, two trust levels

| File | Contents | Trust |
|---|---|---|
| `templates.json` | regexes, placeholder names, per-sender coverage | **Safe to share** |
| `merchants.tsv` | the merchant tokens themselves | **Local only** |

`merchants.tsv` cannot be made content-free: categorising `WAKEFITCO` as Shopping
*inherently* requires the token. Keep it local, or share only what you choose.
Pass `--emit-safe-only` to skip writing it altogether.

This tool contains **no network code**. It sends nothing anywhere.

---

## Usage

```bash
# 1. verify the privacy claim first — synthetic data only, no real messages
python3 mine.py --selftest

# 2. export your inbox (your step, stays local)
adb shell content query --uri content://sms/inbox \
    --projection _id:address:date:body > raw.txt
python3 export_inbox.py raw.txt inbox.json --since 2025-01-01

# 3. mine
python3 mine.py --inbox inbox.json --out ./mined --emit-safe-only
python3 mine.py --inbox inbox.json --out ./mined        # also writes merchants.tsv
```

Output:

```
scanned   : 25915
templates : 137
covered   : 18304 (70.6%)

wrote ./mined/templates.json   <- SAFE TO SHARE (no content)
wrote ./mined/merchants.tsv    <- LOCAL ONLY (612 real merchant names)
```

`templates.json` is directly usable as the `SmsTemplate` seed set for the app's
sender-keyed template layer (`SmsTemplates.kt`): each entry maps to one template
with its `pos*` group indices already implied by `placeholders` order.

---

## What this does and does not do

**Does:** derive structural rules from real messages, ranked by coverage, with a
provable content-free output.

**Does not:** assign categories. Categories need merchant *identity*, which is the
one thing that cannot be generalised away. That stays in `merchants.tsv` for you
to map — or to hand to a model that runs locally.

A useful middle path: `--emit-safe-only` gives you shareable templates; the
merchant list lets you decide category coverage yourself, rule by rule, inside
the app's existing `MerchantRule` flow.
