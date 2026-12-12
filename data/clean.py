"""Scrub personal data from collected messages before they are saved.

Replaces phone numbers, OTPs, account/card numbers, emails and UPI IDs with
placeholder tokens. Keeps links and money amounts, because they are scam signals.
Names are NOT detected: replace them by hand with <NAME>.

Usage:
    python data/clean.py IN.csv OUT.csv      # cleans the `text` column
    echo "some text" | python data/clean.py -   # cleans stdin, prints result
"""
from __future__ import annotations

import csv
import re
import sys

URL_RE = re.compile(r"(?:https?://|www\.)\S+|\b[a-z0-9-]+\.(?:com|in|co|net|org|xyz|top|link|ly|me|info|online|site)(?:/\S*)?\b", re.I)
AMOUNT_RE = re.compile(r"(?:rs\.?|inr|₹)\s?[\d,]+(?:\.\d+)?", re.I)

EMAIL_RE = re.compile(r"\b[\w.+-]+@[\w-]+\.[\w.-]+\b")
UPI_RE = re.compile(r"\b[\w.-]{2,}@[a-z]{2,}\b", re.I)  # no dot after @ -> UPI handle
CARD_RE = re.compile(r"\b(?:\d{4}[ -]){3}\d{1,7}\b")
PHONE_RE = re.compile(r"(?<![\w])(?:\+?91[ -]?|0)?[6-9]\d{4}[ -]?\d{5}(?!\d)")
MASKED_ACCT_RE = re.compile(r"\b(?:a/?c|acct|account|card)\s*(?:no\.?|number|ending(?:\s*(?:in|with))?)?\s*[:#]?\s*[xX*]*\d{3,6}\b", re.I)
MASKED_RE = re.compile(r"\b[xX*]{2,}\d{3,6}\b")
LONG_DIGITS_RE = re.compile(r"(?<![\w])\d{9,18}(?!\d)")
OTP_CONTEXT_RE = re.compile(
    r"(?:otp|one[- ]time|code|pin|verification|passcode)\D{0,25}?(?<!\d)(\d{4,8})(?!\d)"
    r"|(?<!\d)(\d{4,8})(?!\d)(?=\D{0,25}(?:is your|is the|otp|code|pin))",
    re.I,
)


def _protect(text: str, pattern: re.Pattern[str], vault: list[str]) -> str:
    def stash(m: re.Match[str]) -> str:
        vault.append(m.group(0))
        return f"\x00{len(vault) - 1}\x00"

    return pattern.sub(stash, text)


def _restore(text: str, vault: list[str]) -> str:
    return re.sub(r"\x00(\d+)\x00", lambda m: vault[int(m.group(1))], text)


def clean_text(text: str) -> str:
    vault: list[str] = []
    out = EMAIL_RE.sub("<EMAIL>", text)  # before URLs, so the domain is not kept as a link
    out = UPI_RE.sub("<UPI>", out)
    out = _protect(out, URL_RE, vault)
    out = _protect(out, AMOUNT_RE, vault)
    out = CARD_RE.sub("<ACCOUNT>", out)
    out = OTP_CONTEXT_RE.sub(lambda m: m.group(0).replace(m.group(1) or m.group(2), "<OTP>"), out)
    out = PHONE_RE.sub("<PHONE>", out)
    out = MASKED_ACCT_RE.sub(lambda m: re.sub(r"[xX*]*\d{3,6}$", "<ACCOUNT>", m.group(0)), out)
    out = MASKED_RE.sub("<ACCOUNT>", out)
    out = LONG_DIGITS_RE.sub("<ACCOUNT>", out)
    return _restore(out, vault)


def clean_csv(src: str, dst: str) -> int:
    with open(src, newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    if not rows:
        raise SystemExit(f"{src}: no rows")
    seen: set[str] = set()
    kept = []
    for row in rows:
        row["text"] = clean_text(row["text"]).strip()
        key = re.sub(r"\s+", " ", row["text"].lower())
        if key in seen:
            continue  # exact duplicate after cleaning
        seen.add(key)
        kept.append(row)
    with open(dst, "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(kept)
    return len(rows) - len(kept)


if __name__ == "__main__":
    if len(sys.argv) == 2 and sys.argv[1] == "-":
        print(clean_text(sys.stdin.read()), end="")
    elif len(sys.argv) == 3:
        dropped = clean_csv(sys.argv[1], sys.argv[2])
        print(f"cleaned -> {sys.argv[2]} ({dropped} duplicates dropped). Now replace names by hand with <NAME>.")
    else:
        raise SystemExit(__doc__)
