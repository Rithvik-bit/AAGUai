"""Which sender headers appear in donated, labelled rows, and how trustworthy do they look?

Reads CSVs written by import_sms.py (the campaign_id column holds "hdr-NAME-SUFFIX") after humans have
labelled them. For every header it prints how many rows are labelled legit / scam / unsure, which TRAI
suffixes it used and which categories. Use it to

- pick headers worth confirming against the bank's own sender-ID page (then upgrade the row in
  core/src/main/resources/ai/aagu/core/sender/trusted_senders.tsv from "unconfirmed" to "confirmed"),
- spot a header that appears on scam rows (never trust it),
- count hard negatives: legit rows from registered headers (bank, OTP, courier, utility).

Usage: python data/header_report.py data/raw/d01.csv [more.csv ...]
"""
from __future__ import annotations

import csv
import re
import sys
from collections import Counter, defaultdict

HDR = re.compile(r"^hdr-([A-Z0-9]{3,11})(?:-([PSTG]))?$")


def summarise(rows: list[dict[str, str]]) -> dict[str, dict]:
    out: dict[str, dict] = defaultdict(lambda: {"labels": Counter(), "suffixes": Counter(), "categories": Counter()})
    for r in rows:
        m = HDR.match(r.get("campaign_id", ""))
        if not m:
            continue
        h = out[m.group(1)]
        h["labels"][r["label"]] += 1
        h["suffixes"][m.group(2) or "-"] += 1
        h["categories"][r["category"]] += 1
    return dict(out)


def verdict(h: dict) -> str:
    lab = h["labels"]
    if lab["scam"]:
        return "DO NOT TRUST (has scam rows)"
    if lab["legit"] >= 3 and set(h["suffixes"]) - {"P"}:
        return "candidate: confirm with the sender, then upgrade"
    return "need more rows"


def main(paths: list[str]) -> int:
    rows: list[dict[str, str]] = []
    for p in paths:
        with open(p, newline="", encoding="utf-8") as f:
            rows += list(csv.DictReader(f))
    s = summarise(rows)
    hard_neg = sum(h["labels"]["legit"] for h in s.values())
    print(f"{len(rows)} rows, {len(s)} headers, {hard_neg} legit rows from registered headers (hard negatives)")
    for name, h in sorted(s.items(), key=lambda kv: -sum(kv[1]["labels"].values())):
        lab = h["labels"]
        print(f"{name:12s} legit={lab['legit']:3d} scam={lab['scam']:3d} unsure={lab['unsure']:3d} "
              f"suffix={dict(h['suffixes'])} cats={dict(h['categories'])} -> {verdict(h)}")
    return 0


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    raise SystemExit(main(sys.argv[1:]))
