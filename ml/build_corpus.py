"""Merge public datasets into one training corpus for aagu1.o.

Usage: python -I ml/build_corpus.py data/raw/downloads data/raw/public_corpus.csv

Inputs (downloaded by hand, see data/SOURCES.md; data/raw is git-ignored):
  uci/SMSSpamCollection   UCI SMS Spam Collection, CC BY 4.0, real, English
  scam_ham_india.csv      anmolshrivastav/scam-ham-india, Apache-2.0 (card), real + synthetic mix
  ridham115.csv           Ridham115/indian-scam-sms-synthetic-audited, CC BY 4.0, LLM-written
  indiascam9_train.jsonl  ArnabSaha1996/indiascam-9 train split, CC BY 4.0, LLM-written
  bolewara.json           bolewara/hinglish-scam-text-dataset, CC BY 4.0, UCI + hand-written
  lang14.csv              anmolshrivastav/scam_ham_india_14_languages, MIT (card), generated

Output columns: text, label (scam|legit), source, language, origin (real|synthetic|mixed), group.
`group` is the near-duplicate key; the trainer splits on it so copies never straddle train and test.
"""
from __future__ import annotations

import csv
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from features import normalise  # noqa: E402

# A language slice of lang14 whose rows collapse to few templates once digits are masked
# is dropped: e.g. its Telugu rows end in "సమాచారం సంఖ్య N" (ham) or "సూచన N" (scam),
# a suffix that gives the label away.
MIN_TEMPLATE_DIVERSITY = 0.5

REGISTER_TO_LANG = {
    "english_india": "en", "devanagari_hindi": "hi",
    "romanized_hinglish": "hi-Latn", "regional_romanized": "mixed-Latn",
}
RIDHAM_LANG = {
    "en": "en", "hi": "hi", "hinglish": "hi-Latn", "te_en": "te-Latn",
    "ta_en": "ta-Latn", "bn_en": "bn-Latn", "mr_en": "mr-Latn",
}
LANG14 = {
    "English": "en", "Hindi": "hi", "Hinglish": "hi-Latn", "Telugu": "te", "Tamil": "ta",
    "Kannada": "kn", "Malayalam": "ml", "Marathi": "mr", "Bengali": "bn", "Gujarati": "gu",
    "Punjabi": "pa", "Odia": "or", "Assamese": "as", "Kashmiri": "ks",
}


def group_key(text: str) -> str:
    """Near-duplicate key: normalised text with digits masked and non-letters dropped."""
    t = re.sub(r"\d+", "0", normalise(text))
    return re.sub(r"[\W_]+", "", t)[:200]


def load_uci(d: Path):
    with open(d / "uci" / "SMSSpamCollection", encoding="utf-8", errors="replace") as f:
        for line in f:
            lab, _, text = line.rstrip("\n").partition("\t")
            yield text, "scam" if lab == "spam" else "legit", "uci_sms_spam", "en", "real"


def load_scam_ham_india(d: Path):
    with open(d / "scam_ham_india.csv", encoding="utf-8") as f:
        for r in csv.DictReader(f):
            yield r["text"], "legit" if r["label"] == "ham" else "scam", "scam_ham_india", "en", "mixed"


def load_ridham(d: Path):
    with open(d / "ridham115.csv", encoding="utf-8") as f:
        for r in csv.DictReader(f):
            yield (r["text"], "scam" if r["label"] == "scam" else "legit", "ridham115",
                   RIDHAM_LANG.get(r["language"], "mixed"), "synthetic")


def load_indiascam9(d: Path):
    with open(d / "indiascam9_train.jsonl", encoding="utf-8") as f:
        for line in f:
            row = json.loads(line)
            if row.get("channel") == "email":  # Aagu checks SMS and chat, not email
                continue
            fraud = json.loads(row["completion"])["fraud"]
            yield (row["prompt"], "scam" if fraud else "legit", "indiascam9",
                   REGISTER_TO_LANG.get(row["register"], "mixed"), "synthetic")


def load_bolewara(d: Path):
    rows = json.loads((d / "bolewara.json").read_text(encoding="utf-8"))["rows"]
    for r in rows:
        # English part is UCI (removed by dedup); the rest is hand-written
        yield r["text"], "scam" if r["label"] == 1 else "legit", "bolewara", "en", "mixed"


def load_lang14(d: Path):
    with open(d / "lang14.csv", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    by_lang = defaultdict(list)
    for r in rows:
        by_lang[r["language"]].append(r)
    for lang, rs in sorted(by_lang.items()):
        diversity = len({group_key(r["text"]) for r in rs}) / len(rs)
        if diversity < MIN_TEMPLATE_DIVERSITY:
            print(f"  lang14/{lang}: dropped, only {diversity:.0%} distinct after masking digits")
            continue
        for r in rs:
            yield (r["text"], "scam" if r["label"] == "scam" else "legit", "lang14",
                   LANG14.get(lang, "mixed"), "synthetic")


LOADERS = [load_uci, load_scam_ham_india, load_ridham, load_indiascam9, load_bolewara, load_lang14]


def build(d: Path) -> list[dict[str, str]]:
    seen: dict[str, dict[str, str]] = {}
    conflicts: set[str] = set()
    raw = Counter()
    for loader in LOADERS:
        for text, label, source, lang, origin in loader(d):
            text = text.strip()
            if len(text) < 2:
                continue
            raw[source] += 1
            k = group_key(text)
            if not k:
                continue
            if k in seen:
                if seen[k]["label"] != label:
                    conflicts.add(k)
                continue  # first source wins (loader order puts real data first)
            seen[k] = {"text": text, "label": label, "source": source,
                       "language": lang, "origin": origin, "group": k}
    out = [r for k, r in seen.items() if k not in conflicts]
    print(f"  raw rows: {dict(raw)}")
    print(f"  after dedup: {len(seen)}, dropped {len(conflicts)} label conflicts, kept {len(out)}")
    return out


def main() -> None:
    src, dst = Path(sys.argv[1]), Path(sys.argv[2])
    rows = build(src)
    with open(dst, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["text", "label", "source", "language", "origin", "group"])
        w.writeheader()
        w.writerows(rows)
    c = Counter((r["source"], r["label"]) for r in rows)
    for (s, l), n in sorted(c.items()):
        print(f"  {s:16s} {l:6s} {n}")


if __name__ == "__main__":
    main()
