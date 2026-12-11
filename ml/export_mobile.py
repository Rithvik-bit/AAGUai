"""Export model.json to the compact text format core/ loads on Android, plus parity fixtures.

Usage: python -I ml/export_mobile.py ml/models/aagu1.o/model.json

Writes:
  core/src/main/resources/ai/aagu/core/text/aagu1o.model.tsv     (bundled with the app)
  core/src/test/resources/parity/probes.tsv                      (committed parity fixture)
  data/raw/parity_corpus.tsv                                     (local only, git-ignored; the Kotlin
                                                                  test also checks it when present)

Model format (UTF-8, one record per line, tab-separated):
  #aagu-model<TAB>1
  key<TAB>value            name, features (spec version), n_min, n_max, max_token, bias, threshold, count
  <gram><TAB><idf><TAB><weight>   x count     (grams never contain tabs or newlines)

Parity fixture: escaped_text<TAB>escaped_body<TAB>tags (comma-joined)<TAB>score
Escapes: backslash -> \\\\, tab -> \\t, newline -> \\n, carriage return -> \\r.
"""
from __future__ import annotations

import csv
import json
import random
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "ml"))
from features import FEATURES_VERSION, MAX_TOKEN, N_MAX, N_MIN, extract  # noqa: E402
from score import Model  # noqa: E402

MODEL_OUT = ROOT / "core/src/main/resources/ai/aagu/core/text/aagu1o.model.tsv"
PROBES_OUT = ROOT / "core/src/test/resources/parity/probes.tsv"
CORPUS_OUT = ROOT / "data/raw/parity_corpus.tsv"

# Edge cases for the Kotlin port, written for this test (not real messages).
EDGE_CASES = [
    "", "   ", "OTP\u200b1234", "Visit HXXP://bad-kyc[.]xyz/a NOW", "call +91 98765 43210 or 1800-123-4567",
    "Rs.1,500.00 paid", "₹ 999 due", "\u0c67\u0c68\u0c69 ok", "\uff28\uff25\uff2c\uff2c\uff2f \u2460",
    "www.sbi.bank.in and https://netbanking.hdfcbank.com/x?y=1", "pay at 192.168.1.20/pay now",
    "get app-update.site/sbi.apk", "a" * 60 + " end", "tab\there\nnewline", "mixed ⚡️ emoji 😀 text",
    "A/c XX1234 debited", "txn 123456789012345", "e-mail me: ravi.k@gmail.com", "short bit.ly/abc",
    # Indic combining marks touching links and numbers, and unusual whitespace: \w and \s must match Python.
    "కిbit.ly/abc", "कीbit.ly/abc సెండ్ 9876543210",
    "a\x1cb\x1dc\x85d", "rs 500 a/c　xx4321", "మీ sbi-kyc.xyz/లింక్",
]


def esc(s: str) -> str:
    return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")


def write_model(model_json: Path) -> Model:
    m = json.loads(model_json.read_text(encoding="utf-8"))
    trained = m.get("features_version")
    if trained is None:
        # aagu1.o predates the stamp; it was trained with spec v2. Retrain to remove this warning.
        print(f"warning: {model_json} has no features_version; assuming {FEATURES_VERSION}", file=sys.stderr)
    elif trained != FEATURES_VERSION:
        sys.exit(f"{model_json} was trained with features v{trained}, ml/features.py is v{FEATURES_VERSION}: retrain")
    MODEL_OUT.parent.mkdir(parents=True, exist_ok=True)
    with open(MODEL_OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("#aagu-model\t1\n")
        for k, v in [("name", m["name"]), ("features", FEATURES_VERSION), ("n_min", N_MIN), ("n_max", N_MAX),
                     ("max_token", MAX_TOKEN), ("bias", repr(m["bias"])), ("threshold", repr(m["threshold"])),
                     ("count", len(m["ngrams"]))]:
            f.write(f"{k}\t{v}\n")
        for g, (idf, w) in m["ngrams"].items():
            assert "\t" not in g and "\n" not in g, repr(g)
            f.write(f"{g}\t{idf!r}\t{w!r}\n")
    print(f"model -> {MODEL_OUT.relative_to(ROOT)} ({MODEL_OUT.stat().st_size / 1e6:.2f} MB)")
    return Model(model_json)


def write_fixture(path: Path, texts: list[str], model: Model) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        for t in texts:
            body, tags = extract(t)
            f.write(f"{esc(t)}\t{esc(body)}\t{','.join(tags)}\t{model.score(t)!r}\n")
    print(f"fixture -> {path.relative_to(ROOT)} ({len(texts)} rows)")


def main() -> None:
    model = write_model(Path(sys.argv[1]))
    with open(ROOT / "ml/probes/handwritten_probes.csv", encoding="utf-8") as f:
        probes = [r["text"] for r in csv.DictReader(f)]
    write_fixture(PROBES_OUT, probes + EDGE_CASES, model)
    corpus = ROOT / "data/raw/public_corpus.csv"
    if corpus.exists():
        with open(corpus, encoding="utf-8") as f:
            rows = [r["text"] for r in csv.DictReader(f)]
        random.Random(1).shuffle(rows)
        write_fixture(CORPUS_OUT, rows[:3000], model)


if __name__ == "__main__":
    main()
