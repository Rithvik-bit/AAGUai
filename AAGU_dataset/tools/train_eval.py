#!/usr/bin/env python3
"""Baseline training and evaluation for the pack, following CLAUDE_CODE.md step 4.

- TF-IDF (word 1-2 + char 3-5, sublinear tf) + balanced L2 logistic regression.
- Features: message text only. Vocabulary and idf fitted on train.csv only.
- C and the decision threshold are chosen on validation.csv only, then frozen.
- test.csv is scored once with the frozen choice. external_test.csv is a source-confounded
  stress test (scam and legit rows come from different sources), never a headline number.
- Reports precision / recall / F1, false-positive rate and confusion matrices by class,
  language and category, with support counts; slices under 30 rows are flagged.
- Optional --aagu1o MODEL_JSON [--aagu1o-train CSV]: also score the shipped aagu1.o model on
  test and external_test rows that are not near-duplicates (cosine < 0.6) of its training data.

No model file is written: the pack is not yet fit for export (CLAUDE_CODE.md step 6).

Usage: python AAGU_dataset/tools/train_eval.py DATA_DIR [--out JSON] [--aagu1o ml/models/aagu1.o/model.json --aagu1o-train data/raw/public_corpus.csv]
"""
from __future__ import annotations

import argparse
import csv
import json
import re
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from textvec import LogReg, Tfidf, Union  # noqa: E402

C_GRID = (0.25, 1.0, 4.0)
SMALL = 30

# The IMC source ships its own masks; train rows use the pack's. Harmonised scoring maps both to
# one set so a model cannot tell sources apart by mask spelling alone.
HARMONISE = [
    (re.compile(r"<PHONE_NUMBER>"), "<PHONE>"),
    (re.compile(r"<(?:DATE_TIME|NAMED_ENTITY|LOCATION|PERSON|NRP|ORGANIZATION|[A-Z]+(?:_[A-Z]+)+)>"), "<NUM>"),
]


def harmonise(t: str) -> str:
    for p, r in HARMONISE:
        t = p.sub(r, t)
    return t


def read(path: Path) -> list[dict]:
    if not path.exists():
        return []
    with path.open(encoding="utf-8", newline="") as f:
        return [r for r in csv.DictReader(f) if r["label"] in {"scam", "legit"}]


def metrics(y: np.ndarray, p: np.ndarray) -> dict:
    tp = int(((y == 1) & (p == 1)).sum())
    fn = int(((y == 1) & (p == 0)).sum())
    fp = int(((y == 0) & (p == 1)).sum())
    tn = int(((y == 0) & (p == 0)).sum())

    def prf(t, f_p, f_n):
        pr = t / (t + f_p) if t + f_p else 0.0
        rc = t / (t + f_n) if t + f_n else 0.0
        f1 = 2 * pr * rc / (pr + rc) if pr + rc else 0.0
        return {"precision": round(pr, 4), "recall": round(rc, 4), "f1": round(f1, 4)}

    return {
        "n": len(y),
        "support": {"scam": tp + fn, "legit": tn + fp},
        "confusion_matrix": {"labels": ["legit", "scam"], "rows_true_cols_pred": [[tn, fp], [fn, tp]]},
        "scam": prf(tp, fp, fn),
        "legit": prf(tn, fn, fp),
        "false_positive_rate": round(fp / (fp + tn), 4) if fp + tn else None,
        "accuracy": round((tp + tn) / len(y), 4) if len(y) else None,
        "low_sample": len(y) < SMALL or min(tp + fn, tn + fp) < SMALL,
    }


def report(rows: list[dict], y: np.ndarray, p: np.ndarray) -> dict:
    out = {"overall": metrics(y, p)}
    for key in ("language", "category"):
        groups = defaultdict(list)
        for i, r in enumerate(rows):
            groups[r[key]].append(i)
        out[f"by_{key}"] = {g: metrics(y[ix], p[ix]) for g, ix in sorted(groups.items())}
    return out


def best_threshold(y: np.ndarray, s: np.ndarray) -> tuple[float, float]:
    """Threshold maximising scam F1 on validation; ties go to the lower false-positive rate."""
    best = (-1.0, 0.0, 0.5)
    for t in np.unique(np.round(s, 6)):
        p = (s >= t).astype(int)
        m = metrics(y, p)
        key = (m["scam"]["f1"], -(m["false_positive_rate"] or 0.0))
        if key > best[:2]:
            best = (key[0], key[1], float(t))
    return best[2], best[0]


def labels(rows) -> np.ndarray:
    return np.array([1 if r["label"] == "scam" else 0 for r in rows])


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("data_dir", type=Path)
    ap.add_argument("--out", type=Path)
    ap.add_argument("--aagu1o", type=Path)
    ap.add_argument("--aagu1o-train", type=Path)
    a = ap.parse_args()

    split = {s: read(a.data_dir / f"{s}.csv") for s in ("train", "validation", "test", "external_test")}
    tr, va = split["train"], split["validation"]
    y_tr, y_va = labels(tr), labels(va)

    # Model selection on validation only.
    selection = []
    for C in C_GRID:
        vec = Union(Tfidf("word", (1, 2), True), Tfidf("char", (3, 5), True))
        X_tr = vec.fit_transform([r["text"] for r in tr])
        clf = LogReg(C=C).fit(X_tr, y_tr)
        s_va = clf.predict_proba(vec.transform([r["text"] for r in va]))
        t, f1 = best_threshold(y_va, s_va)
        selection.append({"C": C, "threshold": round(t, 6), "validation_scam_f1": f1, "_vec": vec, "_clf": clf})
    chosen = max(selection, key=lambda d: (d["validation_scam_f1"], -abs(d["C"] - 1.0)))
    vec, clf, thr = chosen["_vec"], chosen["_clf"], chosen["threshold"]

    def score(rows, fix=False):
        texts = [harmonise(r["text"]) if fix else r["text"] for r in rows]
        return clf.predict_proba(vec.transform(texts)) if rows else np.array([])

    out = {
        "model": "TF-IDF word 1-2 + char 3-5 (sublinear) + balanced L2 logistic regression (numpy/scipy)",
        "fitted_on": "train.csv only",
        "selection": [{k: v for k, v in d.items() if not k.startswith("_")} for d in selection],
        "chosen": {"C": chosen["C"], "threshold": thr},
        "split_sizes": {s: {"rows": len(r), "scam": int(labels(r).sum()), "legit": int(len(r) - labels(r).sum())} for s, r in split.items()},
        "results": {},
    }
    for name in ("validation", "test", "external_test"):
        rows = split[name]
        if not rows:
            continue
        y = labels(rows)
        s = score(rows)
        res = {
            "chosen_threshold": report(rows, y, (s >= thr).astype(int)),
            "threshold_0.5": metrics(y, (s >= 0.5).astype(int)),
        }
        if name == "external_test":
            sh = score(rows, fix=True)
            res["harmonised_masks_chosen_threshold"] = report(rows, y, (sh >= thr).astype(int))
            res["note"] = "Source-confounded: scam rows are IMC25 social-media reports, legit rows are a different Indian SMS source. Stress test only."
        out["results"][name] = res

    if a.aagu1o:
        out["aagu1o"] = score_aagu1o(a.aagu1o, a.aagu1o_train, split)

    text = json.dumps(out, indent=2)
    if a.out:
        a.out.write_text(text + "\n", encoding="utf-8")
    print(summary(out))
    return 0


def score_aagu1o(model_path: Path, train_csv: Path | None, split: dict) -> dict:
    root = Path(__file__).resolve().parents[2]
    sys.path.insert(0, str(root / "ml"))
    from score import Model  # noqa: E402
    from audit import max_sim  # noqa: E402

    m = Model(model_path)
    seen = []
    if train_csv:
        with train_csv.open(encoding="utf-8", newline="") as f:
            seen = [r["text"] for r in csv.DictReader(f)]
    out = {"threshold": m.threshold, "note": "Pack text is masked (<URL>, <PHONE>); aagu1.o was trained on raw links and numbers, so these scores understate what it does on real messages. Indicative only."}
    for name in ("test", "external_test"):
        rows = split[name]
        if seen:
            keep = max_sim(seen, [r["text"] for r in rows]) < 0.6
            rows = [r for r, k in zip(rows, keep) if k]
        y = labels(rows)
        p = np.array([1 if m.score(harmonise(r["text"])) >= m.threshold else 0 for r in rows])
        out[name] = {"unseen_rows_only": bool(seen), **report(rows, y, p)}
    return out


def summary(out: dict) -> str:
    lines = [f"chosen C={out['chosen']['C']} threshold={out['chosen']['threshold']:.4f} (validation only)"]
    for name, res in out["results"].items():
        for k in ("chosen_threshold", "harmonised_masks_chosen_threshold"):
            if k in res:
                o = res[k]["overall"]
                lines.append(
                    f"{name:14s} {k:35s} n={o['n']:6d} scam P={o['scam']['precision']:.3f} R={o['scam']['recall']:.3f} "
                    f"F1={o['scam']['f1']:.3f} FPR={o['false_positive_rate']} cm={o['confusion_matrix']['rows_true_cols_pred']}"
                    + (" LOW-SAMPLE" if o["low_sample"] else "")
                )
    if "aagu1o" in out:
        for name in ("test", "external_test"):
            o = out["aagu1o"][name]["overall"]
            lines.append(
                f"aagu1.o {name:14s} unseen n={o['n']:6d} scam P={o['scam']['precision']:.3f} R={o['scam']['recall']:.3f} "
                f"F1={o['scam']['f1']:.3f} FPR={o['false_positive_rate']} cm={o['confusion_matrix']['rows_true_cols_pred']}"
                + (" LOW-SAMPLE" if o["low_sample"] else "")
            )
    return "\n".join(lines)


if __name__ == "__main__":
    raise SystemExit(main())
