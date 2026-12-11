"""Turn a donor's own SMS export into cleaned rows for data/messages.csv (labels left `unsure`).

This is the fastest source of REAL legit Indian bank / UPI / OTP / delivery messages, and of
real scams that reached the donor. Only run it on an export the donor made themselves and
agreed to share (see data/COLLECTION_PLAYBOOK.md).

Input: an "SMS Backup & Restore" XML export (<smses><sms address=".." body=".." date=".." type="1"/>),
or a CSV with columns address,body,date (date in ms since epoch or YYYY-MM-DD).

Privacy defaults:
- Only messages from business senders (TRAI headers like "JD-HDFCBK-S" or "VM-SBIUPI") and short
  codes are kept. Messages from personal phone numbers are dropped unless --include-personal,
  because they are the donor's friends' private words. Use that flag only for forwarded scams
  the donor has picked out by hand.
- Only received messages (type 1). Text goes through clean.py (phones, OTPs, accounts,
  emails, UPI IDs). Names still need a manual pass.

Usage:
    python -I data/import_sms.py EXPORT.xml OUT.csv --donor d07 [--include-personal]
"""
from __future__ import annotations

import argparse
import csv
import re
import sys
import xml.etree.ElementTree as ET
from datetime import date, datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from clean import clean_text  # noqa: E402
from validate import COLUMNS  # noqa: E402

# TRAI header: 2-letter operator/circle prefix, 3-11 char sender, optional -P/-S/-T/-G suffix
HEADER_RE = re.compile(r"^[A-Z]{2}-([A-Z0-9]{3,11})(?:-([PSTG]))?$", re.I)
SHORTCODE_RE = re.compile(r"^\d{3,6}$")
PERSON_RE = re.compile(r"^\+?\d{10,13}$")

TELUGU_SCRIPT = re.compile(r"[ఀ-౿]")
DEVANAGARI = re.compile(r"[ऀ-ॿ]")
# common Romanised Telugu words; two hits = te-Latn
TE_LATN_WORDS = re.compile(
    r"\b(mee|meeru|mi|meeku|cheyandi|cheyyandi|cheyali|undi|ledu|avtundi|avuthundi|ki|lo|nundi|"
    r"kosam|ivvandi|chesukondi|vachindi|pampandi|telusu|enti|emi|cheppandi|kaavali)\b",
    re.I,
)
CATEGORY_RULES = [
    ("otp", re.compile(r"\botp\b|one[- ]time|verification code|<OTP>", re.I)),
    ("transaction_alert", re.compile(r"debited|credited|a/c|avl\.? bal|txn|upi ref|spent|withdrawn", re.I)),
    ("delivery", re.compile(r"deliver|shipped|courier|parcel|out for delivery|awb|tracking", re.I)),
    ("utility_bill", re.compile(r"electricity|bill (?:of|for|due)|power|recharge|due date|postpaid", re.I)),
    ("bank_kyc", re.compile(r"\bkyc\b|pan (?:card|update)|aadhaa?r", re.I)),
    ("loan", re.compile(r"\bloan\b|emi\b|pre-?approved", re.I)),
    ("lottery_prize", re.compile(r"won|winner|lottery|prize|reward", re.I)),
    ("job_offer", re.compile(r"\bjob\b|hiring|work from home|part[- ]time", re.I)),
    ("marketing", re.compile(r"\boff\b|offer|sale|discount|cashback|% ?off", re.I)),
]


def sender_kind(address: str) -> tuple[str, str]:
    """Return (kind, tag) where kind is business|shortcode|person|unknown."""
    a = address.strip().replace(" ", "")
    m = HEADER_RE.match(a)
    if m:
        name, suffix = m.group(1).upper(), (m.group(2) or "").upper()
        return "business", f"hdr-{name}" + (f"-{suffix}" if suffix else "")
    if SHORTCODE_RE.match(a):
        return "shortcode", f"short-{a}"
    if PERSON_RE.match(a):
        return "person", "person"
    return "unknown", "unknown"


def guess_language(text: str) -> str:
    if TELUGU_SCRIPT.search(text):
        return "mixed" if re.search(r"[A-Za-z]{3,}", text) else "te"
    if DEVANAGARI.search(text):
        return "hi"
    if len(TE_LATN_WORDS.findall(text)) >= 2:
        return "te-Latn"
    return "en"


def guess_category(text: str) -> str:
    for name, rx in CATEGORY_RULES:
        if rx.search(text):
            return name
    return "other"


def _day(raw: str) -> str:
    if raw.isdigit():
        return datetime.fromtimestamp(int(raw) / 1000, tz=timezone.utc).date().isoformat()
    return raw[:10] if re.match(r"\d{4}-\d{2}-\d{2}", raw) else date.today().isoformat()


def read_export(path: Path):
    """Yield (address, body, received_day) for received messages."""
    if path.suffix.lower() == ".xml":
        for _, el in ET.iterparse(path, events=("end",)):
            if el.tag == "sms":
                if el.get("type", "1") == "1":
                    yield el.get("address", ""), el.get("body", ""), _day(el.get("date", ""))
                el.clear()
    else:
        with open(path, newline="", encoding="utf-8") as f:
            for r in csv.DictReader(f):
                yield r["address"], r["body"], _day(r.get("date", ""))


def convert(path: Path, donor: str, include_personal: bool = False) -> tuple[list[dict], dict]:
    rows, stats, seen = [], {"read": 0, "kept": 0, "personal_dropped": 0, "dupes": 0}, set()
    for address, body, day in read_export(path):
        stats["read"] += 1
        kind, tag = sender_kind(address)
        if kind in ("person", "unknown") and not include_personal:
            stats["personal_dropped"] += 1
            continue
        text = clean_text(body).strip()
        key = re.sub(r"\s+", " ", text.lower())
        if not text or key in seen:
            stats["dupes"] += 1
            continue
        seen.add(key)
        rows.append({
            "id": f"{donor}-{len(rows) + 1:05d}",
            "text": text,
            "label": "unsure",  # a human labels every row; header suffix is a hint, not proof
            "category": guess_category(text),
            "language": guess_language(text),
            "source": "friend_share",
            "campaign_id": tag if kind != "person" else "",
            "synthetic": "false",
            "collected_on": day,
        })
    stats["kept"] = len(rows)
    return rows, stats


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("export", type=Path)
    ap.add_argument("out", type=Path)
    ap.add_argument("--donor", required=True, help="donation ID, e.g. d07 (no names)")
    ap.add_argument("--include-personal", action="store_true")
    a = ap.parse_args()
    if not re.fullmatch(r"[a-z0-9]{2,12}", a.donor):
        raise SystemExit("--donor must be a short code like d07, never a name or number")
    rows, stats = convert(a.export, a.donor, a.include_personal)
    with open(a.out, "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=COLUMNS)
        w.writeheader()
        w.writerows(rows)
    print(f"{stats} -> {a.out}. Next: replace names with <NAME>, then label each row.")


if __name__ == "__main__":
    main()
