"""Score messages with an exported aagu1.o model.json (reference for the Kotlin port).

Usage:
    python -I ml/score.py ml/models/aagu1.o/model.json "message one" "message two"
    python -I ml/score.py ml/models/aagu1.o/model.json --csv ml/probes/handwritten_probes.csv
The CSV needs columns text,label (label scam|legit); a summary is printed.
"""
from __future__ import annotations

import csv
import json
import math
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from features import char_ngrams  # noqa: E402


class Model:
    def __init__(self, path: Path):
        m = json.loads(path.read_text(encoding="utf-8"))
        self.ngrams: dict[str, list[float]] = m["ngrams"]
        self.bias, self.threshold, self.name = m["bias"], m["threshold"], m["name"]

    def score(self, text: str) -> float:
        tf = Counter(g for g in char_ngrams(text) if g in self.ngrams)
        if not tf:
            return 1 / (1 + math.exp(-self.bias))
        vals = {g: (1 + math.log(c)) * self.ngrams[g][0] for g, c in tf.items()}
        norm = math.sqrt(sum(v * v for v in vals.values())) or 1.0
        z = self.bias + sum(v / norm * self.ngrams[g][1] for g, v in vals.items())
        return 1 / (1 + math.exp(-z))

    def is_scam(self, text: str) -> bool:
        return self.score(text) >= self.threshold


def main() -> None:
    model = Model(Path(sys.argv[1]))
    sys.stdout.reconfigure(encoding="utf-8")
    if len(sys.argv) >= 4 and sys.argv[2] == "--csv":
        with open(sys.argv[3], encoding="utf-8") as f:
            rows = [r for r in csv.DictReader(f)]
        hits = Counter()
        for r in rows:
            s = model.score(r["text"])
            pred = "scam" if s >= model.threshold else "legit"
            ok = pred == r["label"]
            hits[(r["label"], ok)] += 1
            tag = r.get("group", "")
            print(f"{'OK ' if ok else 'XX '} {s:.2f} {r['label']:5s}->{pred:5s} {tag:10s} {r['text'][:90]}")
        n_s = hits[("scam", True)] + hits[("scam", False)]
        n_l = hits[("legit", True)] + hits[("legit", False)]
        print(f"\nthreshold {model.threshold:.3f} | scams caught {hits[('scam', True)]}/{n_s} | "
              f"legit wrongly flagged {hits[('legit', False)]}/{n_l} | "
              f"accuracy {(hits[('scam', True)] + hits[('legit', True)]) / len(rows):.0%}")
    else:
        for t in sys.argv[2:]:
            s = model.score(t)
            print(f"{s:.3f} {'SCAM' if s >= model.threshold else 'ok  '} {t}")


if __name__ == "__main__":
    main()
