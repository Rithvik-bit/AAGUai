"""Train aagu1.o: char n-gram TF-IDF -> logistic regression, exported to JSON for core/.

Usage: python -I ml/train.py data/raw/public_corpus.csv ml/models/aagu1.o

numpy + scipy only (scikit-learn's compiled modules are blocked on this machine's
Application Control policy; this also keeps the maths identical to what Kotlin will run).

Evaluation:
- Random 70/10/20 split, stratified by (source, label). Threshold picked on the 10% so that
  at most 1% of legit messages are flagged; metrics reported on the 20%.
- Leave-one-source-out: train on every other source, test on the held-out one. This is the
  closest thing to "unseen campaigns" available, because no public real Indian test set exists.
Synthetic rows dominate the Indian part, so none of these numbers estimate real-world accuracy.
"""
from __future__ import annotations

import csv
import json
import math
import sys
from collections import Counter, defaultdict
from datetime import date
from pathlib import Path

import numpy as np
from scipy import sparse
from scipy.optimize import minimize

sys.path.insert(0, str(Path(__file__).resolve().parent))
from features import FEATURES_VERSION, MAX_TOKEN, N_MAX, N_MIN, char_ngrams  # noqa: E402

MODEL_NAME = "aagu1.o"
MIN_DF = 3
MAX_FEATURES = 40_000
L2 = 1.0
TARGET_FPR = 0.01
SEED = 13


# ---------- vectoriser ----------
class Vectoriser:
    def __init__(self, vocab: dict[str, int], idf: np.ndarray):
        self.vocab, self.idf = vocab, idf

    @classmethod
    def fit(cls, texts: list[str]) -> "Vectoriser":
        df = Counter()
        for t in texts:
            df.update(set(char_ngrams(t)))
        kept = [g for g, c in df.most_common() if c >= MIN_DF][:MAX_FEATURES]
        kept.sort()
        vocab = {g: i for i, g in enumerate(kept)}
        n = len(texts)
        idf = np.array([math.log((1 + n) / (1 + df[g])) + 1.0 for g in kept])
        return cls(vocab, idf)

    def transform(self, texts: list[str]) -> sparse.csr_matrix:
        rows, cols, vals = [], [], []
        for r, t in enumerate(texts):
            tf = Counter(g for g in char_ngrams(t) if g in self.vocab)
            if not tf:
                continue
            idx = [self.vocab[g] for g in tf]
            v = np.array([(1 + math.log(c)) for c in tf.values()]) * self.idf[idx]
            v /= np.linalg.norm(v) or 1.0
            rows += [r] * len(idx); cols += idx; vals += v.tolist()
        return sparse.csr_matrix((vals, (rows, cols)), shape=(len(texts), len(self.vocab)))


# ---------- logistic regression ----------
def balanced_weights(y: np.ndarray, src: list[str]) -> np.ndarray:
    """Each (source, label) cell gets equal total weight, so no one source (e.g. UCI chat) defines a class."""
    cells = Counter(zip(src, y.tolist()))
    w = np.array([1.0 / cells[(s, int(l))] for s, l in zip(src, y)])
    return w * len(y) / w.sum()


def fit_lr(X: sparse.csr_matrix, y: np.ndarray, sw: np.ndarray) -> tuple[np.ndarray, float]:
    n, d = X.shape

    def loss(p):
        w, b = p[:d], p[d]
        z = X @ w + b
        l = np.logaddexp(0, z) - y * z
        g = sw * (1 / (1 + np.exp(-z)) - y)
        f = (sw * l).sum() / n + 0.5 * L2 / n * w @ w
        grad_w = X.T @ g / n + L2 / n * w
        return f, np.append(grad_w, g.sum() / n)

    res = minimize(loss, np.zeros(d + 1), jac=True, method="L-BFGS-B", options={"maxiter": 2000})
    return res.x[:d], float(res.x[d])


def scores(X, w, b) -> np.ndarray:
    return 1 / (1 + np.exp(-(X @ w + b)))


def threshold_for_fpr(s: np.ndarray, y: np.ndarray, fpr: float) -> float:
    legit = np.sort(s[y == 0])
    k = int(math.floor(len(legit) * (1 - fpr)))
    return float(legit[min(k, len(legit) - 1)]) + 1e-9


def metrics(s, y, thr) -> dict:
    p = s >= thr
    tp = int((p & (y == 1)).sum()); fp = int((p & (y == 0)).sum())
    fn = int((~p & (y == 1)).sum()); tn = int((~p & (y == 0)).sum())
    return {
        "n": int(len(y)), "scam": int(y.sum()), "legit": int((y == 0).sum()),
        "recall": round(tp / (tp + fn), 4) if tp + fn else None,
        "false_alarm_rate": round(fp / (fp + tn), 4) if fp + tn else None,
        "precision": round(tp / (tp + fp), 4) if tp + fp else None,
    }


# ---------- data ----------
def load(path: Path) -> list[dict]:
    with open(path, encoding="utf-8") as f:
        return list(csv.DictReader(f))


def split(rows, rng) -> tuple[list[int], list[int], list[int]]:
    strata = defaultdict(list)
    for i, r in enumerate(rows):
        strata[(r["source"], r["label"])].append(i)
    tr, va, te = [], [], []
    for idx in strata.values():
        idx = list(rng.permutation(idx))
        n = len(idx); a, b = int(n * 0.7), int(n * 0.8)
        tr += idx[:a]; va += idx[a:b]; te += idx[b:]
    return tr, va, te


def train_eval(rows, tr, va, te):
    texts = [r["text"] for r in rows]
    y = np.array([1 if r["label"] == "scam" else 0 for r in rows])
    vec = Vectoriser.fit([texts[i] for i in tr])
    X = lambda ids: vec.transform([texts[i] for i in ids])
    w, b = fit_lr(X(tr), y[tr], balanced_weights(y[tr], [rows[i]["source"] for i in tr]))
    thr = threshold_for_fpr(scores(X(va), w, b), y[va], TARGET_FPR)
    s_te = scores(X(te), w, b)
    return vec, w, b, thr, s_te, y[te]


def main() -> None:
    corpus, out = Path(sys.argv[1]), Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    rows = load(corpus)
    rng = np.random.default_rng(SEED)
    report: dict = {"model": MODEL_NAME, "trained_on": str(date.today()), "rows": len(rows)}

    # 1. main split
    tr, va, te = split(rows, rng)
    vec, w, b, thr, s_te, y_te = train_eval(rows, tr, va, te)
    report["threshold"] = round(thr, 6)
    report["test_overall"] = metrics(s_te, y_te, thr)
    for key in ("source", "language", "origin"):
        groups = defaultdict(list)
        for j, i in enumerate(te):
            groups[rows[i][key]].append(j)
        report[f"test_by_{key}"] = {g: metrics(s_te[ix], y_te[ix], thr) for g, ix in sorted(groups.items())}
    print("test overall:", report["test_overall"])

    # 2. leave-one-source-out
    loso = {}
    for src in sorted({r["source"] for r in rows}):
        held = [i for i, r in enumerate(rows) if r["source"] == src]
        rest = [i for i, r in enumerate(rows) if r["source"] != src]
        perm = list(rng.permutation(rest)); cut = int(len(perm) * 0.875)
        _, _, _, t2, s2, y2 = train_eval(rows, perm[:cut], perm[cut:], held)
        loso[src] = metrics(s2, y2, t2)
        print(f"LOSO {src}:", loso[src])
    report["leave_one_source_out"] = loso

    # 3. export the main-split model (threshold calibrated on its own validation fold)
    inv = sorted(vec.vocab.items(), key=lambda kv: kv[1])
    keep = [(g, i) for g, i in inv if abs(w[i]) > 1e-6]
    model = {
        "name": MODEL_NAME,
        "kind": "char-ngram-tfidf-logreg",
        "features_version": FEATURES_VERSION,
        "created": str(date.today()),
        "features": {"n_min": N_MIN, "n_max": N_MAX, "max_token": MAX_TOKEN,
                     "tf": "1+ln(count)", "norm": "l2", "spec": "ml/features.py docstring"},
        "bias": b,
        "threshold": thr,
        "target_false_alarm_rate": TARGET_FPR,
        "ngrams": {g: [round(float(vec.idf[i]), 5), round(float(w[i]), 5)] for g, i in keep},
        "training_sources": sorted({r["source"] for r in rows}),
        "warning": "Trained mostly on synthetic Indian data and real non-Indian SMS. "
                   "Not validated on real Indian traffic.",
    }
    (out / "model.json").write_text(json.dumps(model, ensure_ascii=False), encoding="utf-8")
    report["model_bytes"] = (out / "model.json").stat().st_size
    report["features_kept"] = len(keep)
    top = np.argsort(w)
    report["top_scam_ngrams"] = [inv[i][0] for i in top[::-1][:25]]
    report["top_legit_ngrams"] = [inv[i][0] for i in top[:25]]
    (out / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"model.json {report['model_bytes']/1e6:.2f} MB, {len(keep)} n-grams, threshold {thr:.4f}")


if __name__ == "__main__":
    main()
