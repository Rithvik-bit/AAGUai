"""Text features for aagu1.o. Kept tiny and explicit so core/ can re-implement them in Kotlin.

Spec (Kotlin must match exactly):
1. NFKC-normalise, lowercase.
2. Delete zero-width characters U+200B, U+200C, U+200D, U+2060, U+FEFF.
3. Re-fang obfuscated links: "hxxp" -> "http", "[.]" / "(.)" -> ".".
4. Replace every decimal digit (any script, str.isdigit) with "0".
5. Collapse runs of whitespace to one space; trim.
6. Split on spaces. For each token t, pad as " " + t + " " and emit every substring of
   N_MIN..N_MAX Unicode code points (not UTF-16 units). Tokens longer than MAX_TOKEN are cut.
"""
from __future__ import annotations

import re
import unicodedata

N_MIN, N_MAX = 2, 5
MAX_TOKEN = 40

_ZW = re.compile("[​‌‍⁠﻿]")
_WS = re.compile(r"\s+")


def normalise(text: str) -> str:
    t = unicodedata.normalize("NFKC", text).lower()
    t = _ZW.sub("", t)
    t = t.replace("hxxp", "http").replace("[.]", ".").replace("(.)", ".")
    t = "".join("0" if ch.isdigit() else ch for ch in t)
    return _WS.sub(" ", t).strip()


def char_ngrams(text: str) -> list[str]:
    grams: list[str] = []
    for tok in normalise(text).split(" "):
        if not tok:
            continue
        p = " " + tok[:MAX_TOKEN] + " "
        for n in range(N_MIN, N_MAX + 1):
            for i in range(len(p) - n + 1):
                grams.append(p[i:i + n])
    return grams
