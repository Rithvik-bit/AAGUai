"""Check data/messages.csv against the schema in LABELLING_GUIDE.md.

Usage: python data/validate.py data/messages.csv
Exits 1 and lists every problem if any row is invalid; prints counts if all pass.
"""
from __future__ import annotations

import csv
import re
import sys
from collections import Counter

COLUMNS = ["id", "text", "label", "category", "language", "source", "campaign_id", "synthetic", "collected_on"]
LABELS = {"scam", "legit", "unsure"}
CATEGORIES = {
    "bank_kyc", "lottery_prize", "job_offer", "investment", "digital_arrest", "delivery",
    "utility_bill", "loan", "otp", "transaction_alert", "personal", "marketing", "other",
}
LANGUAGES = {"te", "te-Latn", "en", "hi", "mixed"}
SOURCE_RE = re.compile(r"^(friend_share|advisory|synthetic|dataset:[\w.-]+)$")
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
# anything clean.py should have caught; a hit means the row was not cleaned
LEAK_RE = re.compile(r"(?<![\w\d])(?:\+?91[ -]?)?[6-9]\d{9}(?!\d)|(?<!\d)\d{11,18}(?!\d)")


def validate_rows(rows: list[dict[str, str]], header: list[str]) -> list[str]:
    errors: list[str] = []
    if header != COLUMNS:
        errors.append(f"header must be {','.join(COLUMNS)}")
        return errors
    ids = Counter(r["id"] for r in rows)
    for n, r in enumerate(rows, start=2):
        where = f"line {n} ({r['id']})"
        if ids[r["id"]] > 1:
            errors.append(f"{where}: duplicate id")
        if not r["text"].strip():
            errors.append(f"{where}: empty text")
        if r["label"] not in LABELS:
            errors.append(f"{where}: label '{r['label']}' not in {sorted(LABELS)}")
        if r["category"] not in CATEGORIES:
            errors.append(f"{where}: category '{r['category']}' unknown")
        if r["language"] not in LANGUAGES:
            errors.append(f"{where}: language '{r['language']}' not in {sorted(LANGUAGES)}")
        if not SOURCE_RE.match(r["source"]):
            errors.append(f"{where}: source '{r['source']}' invalid")
        if r["synthetic"] not in {"true", "false"}:
            errors.append(f"{where}: synthetic must be true or false")
        if (r["synthetic"] == "true") != (r["source"] == "synthetic"):
            errors.append(f"{where}: synthetic flag and source disagree")
        if r["label"] == "scam" and not r["campaign_id"].strip():
            errors.append(f"{where}: scam rows need a campaign_id")
        if not DATE_RE.match(r["collected_on"]):
            errors.append(f"{where}: collected_on must be YYYY-MM-DD")
        if LEAK_RE.search(r["text"]):
            errors.append(f"{where}: looks like an uncleaned phone/account number; run clean.py")
    return errors


def summary(rows: list[dict[str, str]]) -> str:
    labels = Counter(r["label"] for r in rows)
    langs = Counter(r["language"] for r in rows)
    telugu = langs["te"] + langs["te-Latn"]
    return (
        f"{len(rows)} rows | labels {dict(labels)} | languages {dict(langs)}\n"
        f"progress: {len(rows)}/2000 total, {telugu}/500 Telugu or Romanised Telugu"
    )


def main(path: str) -> int:
    with open(path, newline="", encoding="utf-8") as f:
        reader = csv.DictReader(f)
        rows = list(reader)
        header = reader.fieldnames or []
    errors = validate_rows(rows, header)
    if errors:
        print("\n".join(errors))
        print(f"{len(errors)} problem(s)")
        return 1
    print(summary(rows))
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    sys.exit(main(sys.argv[1]))
