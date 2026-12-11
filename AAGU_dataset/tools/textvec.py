"""numpy/scipy stand-ins for the scikit-learn pieces the pack's tools use.

scikit-learn's compiled modules are blocked by Application Control on the development PC, so
build_numpy.py and train_eval.py use these instead. They follow scikit-learn's documented
behaviour for the settings the pack uses:

- TfidfVectorizer: lowercase, word tokens r"(?u)\\b\\w\\w+\\b" or char n-grams over the
  whitespace-collapsed text, smooth idf = ln((1+n)/(1+df)) + 1, optional sublinear tf,
  l2-normalised rows, vocabulary fitted on the fit() rows only.
- GroupShuffleSplit: same permutation of unique (sorted) groups with RandomState(seed),
  ceil(test_size * n_groups) test groups.
- LogisticRegression: L2 penalty, C, intercept not penalised, class_weight="balanced",
  L-BFGS.
"""
from __future__ import annotations

import math
import re
from collections import Counter

import numpy as np
import scipy.sparse as sp
from scipy.optimize import minimize

_WS = re.compile(r"\s\s+")
_TOKEN = re.compile(r"(?u)\b\w\w+\b")


class Tfidf:
    def __init__(self, analyzer: str = "word", ngram_range=(1, 1), sublinear_tf: bool = False):
        self.analyzer = analyzer
        self.ngram_range = ngram_range
        self.sublinear_tf = sublinear_tf
        self.vocab: dict[str, int] = {}
        self.idf: np.ndarray | None = None

    def _grams(self, text: str) -> list[str]:
        lo, hi = self.ngram_range
        text = text.lower()
        if self.analyzer == "char":
            text = _WS.sub(" ", text)
            out = []
            for n in range(lo, min(hi + 1, len(text) + 1)):
                out.extend(text[i : i + n] for i in range(len(text) - n + 1))
            return out
        toks = _TOKEN.findall(text)
        out = []
        for n in range(lo, hi + 1):
            out.extend(" ".join(toks[i : i + n]) for i in range(len(toks) - n + 1))
        return out

    def _counts(self, texts, grow: bool):
        rows, cols, vals = [], [], []
        for r, t in enumerate(texts):
            c = Counter(self._grams(t))
            for g, v in c.items():
                j = self.vocab.get(g)
                if j is None:
                    if not grow:
                        continue
                    j = self.vocab[g] = len(self.vocab)
                rows.append(r)
                cols.append(j)
                vals.append(v)
        return sp.csr_matrix((np.asarray(vals, float), (rows, cols)), shape=(len(texts), len(self.vocab)))

    def fit_transform(self, texts):
        self.vocab = {}
        X = self._counts(texts, grow=True)
        n = X.shape[0]
        df = np.bincount(X.indices, minlength=X.shape[1])
        self.idf = np.log((1 + n) / (1 + df)) + 1.0
        return self._weight(X)

    def transform(self, texts):
        return self._weight(self._counts(texts, grow=False))

    def _weight(self, X):
        X = X.tocsr(copy=True)
        if self.sublinear_tf:
            X.data = 1.0 + np.log(X.data)
        X = X @ sp.diags(self.idf)
        norms = np.sqrt(np.asarray(X.multiply(X).sum(axis=1)).ravel())
        norms[norms == 0] = 1.0
        return sp.diags(1.0 / norms) @ X


class Union:
    """FeatureUnion of several Tfidf blocks, stacked side by side."""

    def __init__(self, *parts: Tfidf):
        self.parts = parts

    def fit_transform(self, texts):
        return sp.hstack([p.fit_transform(texts) for p in self.parts]).tocsr()

    def transform(self, texts):
        return sp.hstack([p.transform(texts) for p in self.parts]).tocsr()


def group_shuffle_split(groups, test_size: float, seed: int):
    classes, inverse = np.unique(np.asarray(groups), return_inverse=True)
    n_groups = len(classes)
    n_test = math.ceil(test_size * n_groups)
    perm = np.random.RandomState(seed).permutation(n_groups)
    test_g, train_g = perm[:n_test], perm[n_test:]
    return np.flatnonzero(np.isin(inverse, train_g)), np.flatnonzero(np.isin(inverse, test_g))


class LogReg:
    """Binary L2 logistic regression; y is 0/1 (1 = scam)."""

    def __init__(self, C: float = 1.0, balanced: bool = True, max_iter: int = 1000):
        self.C, self.balanced, self.max_iter = C, balanced, max_iter

    def fit(self, X, y):
        y = np.asarray(y, float)
        n, d = X.shape
        if self.balanced:
            pos = y.sum()
            sw = np.where(y == 1, n / (2 * pos), n / (2 * (n - pos)))
        else:
            sw = np.ones(n)

        def f(theta):
            w, b = theta[:d], theta[d]
            z = X @ w + b
            # log(1+exp(-z)) for y=1, log(1+exp(z)) for y=0, computed stably
            s = np.where(y == 1, -z, z)
            loss = np.sum(sw * np.logaddexp(0, s)) + 0.5 * w @ w / self.C
            p = 1 / (1 + np.exp(-z))
            g = sw * (p - y)
            return loss, np.concatenate([X.T @ g + w / self.C, [g.sum()]])

        res = minimize(f, np.zeros(d + 1), jac=True, method="L-BFGS-B", options={"maxiter": self.max_iter})
        self.coef_, self.intercept_ = res.x[:d], res.x[d]
        return self

    def predict_proba(self, X):
        return 1 / (1 + np.exp(-(X @ self.coef_ + self.intercept_)))
