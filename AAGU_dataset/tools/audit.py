#!/usr/bin/env python3
"""Leakage and privacy audit for the pack's splits.

- Near-duplicate overlap: for each test-side row, the highest char 3-5 TF-IDF cosine to any
  train row (vectoriser fitted on train only), counted at several thresholds.
- Optional: the same against another corpus (e.g. aagu1.o's training CSV), to know which test
  rows that model has effectively seen.
- Privacy: counts of mask tokens and of patterns the masks may have missed.

Usage: python AAGU_dataset/tools/audit.py DATA_DIR [--other CSV] [--out JSON]
"""
from __future__ import annotations

import argparse
import csv
import json
import re
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from textvec import Tfidf  # noqa: E402

THRESHOLDS = (0.6, 0.75, 0.9, 0.99)
PRIVACY = {
    "mask_url": re.compile(r"<URL>"),
    "mask_phone": re.compile(r"<PHONE>"),
    "mask_num": re.compile(r"<NUM>"),
    "mask_email": re.compile(r"<EMAIL>"),
    "left_digits_3plus": re.compile(r"\d{3,}"),
    "left_bare_domain": re.compile(r"\b[\w-]+\.(?:co\.uk|de|fr|es|nl|au|ca|ru|cn|top|vip|cc|tk|ml|xyz)\b", re.I),
    "left_at_handle": re.compile(r"(?<!\w)@\w{3,}"),
    "greeting_name": re.compile(r"\b(?:Dear|Hi|Hello|Hey)\s+[A-Z][a-z]{2,}\b"),
}


def norm(t: str) -> str:
    return re.sub(r"[^\w]+", " ", re.sub(r"\d+", "0", t.lower())).strip()


def read(path: Path, labelled_only: bool = True) -> list[dict]:
    with path.open(encoding="utf-8", newline="") as f:
        rows = list(csv.DictReader(f))
    return [r for r in rows if r.get("label") in {"scam", "legit"}] if labelled_only else rows


def max_sim(ref: list[str], probe: list[str]) -> np.ndarray:
    vec = Tfidf("char", (3, 5))
    R = vec.fit_transform([norm(t) for t in ref])
    P = vec.transform([norm(t) for t in probe])
    RT = R.T.tocsc()
    out = np.zeros(len(probe))
    for s in range(0, len(probe), 512):
        S = P[s : s + 512] @ RT
        out[s : s + 512] = S.max(axis=1).toarray().ravel()
    return out


def overlap(ref, probe) -> dict:
    if not probe:
        return {}
    m = max_sim([r["text"] for r in ref], [r["text"] for r in probe])
    return {"n": len(probe), **{f"cos>={t}": int((m >= t - 1e-9).sum()) for t in THRESHOLDS}}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("data_dir", type=Path)
    ap.add_argument("--other", type=Path, help="another training CSV (needs a text column)")
    ap.add_argument("--out", type=Path)
    a = ap.parse_args()
    splits = {s: read(a.data_dir / f"{s}.csv") for s in ("train", "validation", "test", "external_test")}
    report: dict = {"near_duplicates_vs_train": {s: overlap(splits["train"], splits[s]) for s in ("validation", "test", "external_test")}}
    report["near_duplicates_test_vs_validation"] = overlap(splits["validation"], splits["test"])
    if a.other:
        with a.other.open(encoding="utf-8", newline="") as f:
            other = list(csv.DictReader(f))
        report["near_duplicates_vs_other"] = {"other": str(a.other.name), **{s: overlap(other, splits[s]) for s in ("validation", "test", "external_test")}}
    priv = {}
    for s, rows in splits.items():
        priv[s] = {k: sum(1 for r in rows if p.search(r["text"])) for k, p in PRIVACY.items()}
        priv[s]["rows"] = len(rows)
    report["privacy_pattern_rows"] = priv
    text = json.dumps(report, indent=2)
    print(text)
    if a.out:
        a.out.write_text(text + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
