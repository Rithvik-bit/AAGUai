"""Regression tests for the numpy port of the AAGU dataset pack tools."""
from __future__ import annotations

import filecmp
import subprocess
import sys
from pathlib import Path

import numpy as np
import pytest

PACK = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PACK / "tools"))
from textvec import LogReg, Tfidf, group_shuffle_split  # noqa: E402
from train_eval import harmonise, metrics  # noqa: E402

needs_seed = pytest.mark.skipif(not (PACK / "data" / "train.csv").exists(), reason="seed CSVs not in this checkout")


@needs_seed
def test_seed_build_reproduces_shipped_splits(tmp_path):
    """build_numpy.py in seed mode must write the pack's shipped CSVs byte for byte."""
    subprocess.run([sys.executable, str(PACK / "tools" / "build_numpy.py"), "--out", str(tmp_path)], check=True, capture_output=True)
    for name in ("train", "validation", "test", "external_test", "review_queue", "metadata"):
        assert filecmp.cmp(PACK / "data" / f"{name}.csv", tmp_path / f"{name}.csv", shallow=False), name


@needs_seed
def test_splits_never_share_a_campaign():
    import csv

    seen: dict[str, str] = {}
    for name in ("train", "validation", "test", "external_test"):
        with (PACK / "data" / f"{name}.csv").open(encoding="utf-8", newline="") as f:
            for r in csv.DictReader(f):
                assert seen.setdefault(r["campaign_id"], name) == name, r["campaign_id"]
                assert r["synthetic"] == "false"


def test_group_split_keeps_groups_whole():
    groups = ["a", "a", "b", "c", "c", "c", "d", "e"]
    tr, te = group_shuffle_split(groups, 0.3, 42)
    assert not {groups[i] for i in tr} & {groups[i] for i in te}
    assert len(tr) + len(te) == len(groups)


def test_tfidf_rows_are_unit_length_and_vocab_is_train_only():
    v = Tfidf("char", (3, 5), sublinear_tf=True)
    X = v.fit_transform(["your account is blocked", "see you at lunch"])
    assert np.allclose(np.sqrt(X.multiply(X).sum(axis=1)).A.ravel(), 1.0)
    n = len(v.vocab)
    v.transform(["completely new words zzzz"])
    assert len(v.vocab) == n


def test_logreg_separates_easy_data():
    v = Tfidf("word", (1, 1))
    X = v.fit_transform(["win prize now", "claim prize", "lunch today", "see you soon"])
    clf = LogReg(C=10).fit(X, np.array([1, 1, 0, 0]))
    p = clf.predict_proba(v.transform(["prize win", "lunch soon"]))
    assert p[0] > 0.5 > p[1]


def test_harmonise_maps_source_masks():
    assert harmonise("call <PHONE_NUMBER> by <DATE_TIME>") == "call <PHONE> by <NUM>"
    assert harmonise("visit <URL>") == "visit <URL>"


def test_metrics_confusion_and_fpr():
    m = metrics(np.array([1, 1, 0, 0]), np.array([1, 0, 1, 0]))
    assert m["confusion_matrix"]["rows_true_cols_pred"] == [[1, 1], [1, 1]]
    assert m["false_positive_rate"] == 0.5 and m["low_sample"]
