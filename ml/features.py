"""Text features for aagu1.o. Kept explicit so core/ can re-implement them in Kotlin.

Spec (Kotlin must match exactly):
1. NFKC-normalise, lowercase.
2. Delete zero-width characters U+200B, U+200C, U+200D, U+2060, U+FEFF.
3. Re-fang obfuscated links: "hxxp" -> "http", "[.]" / "(.)" -> ".".
4. Links (URL_RE) are cut out of the text. Each becomes one tag "#url_<class>" (classify_host),
   plus "#tld_cheap" when its top-level domain is in CHEAP_TLDS. The link's characters never
   reach the n-grams, so "has a link" alone is not a feature; only what kind of link.
5. Number tags from the remaining text: "#phone" (Indian mobile), "#tollfree" (1800/1860),
   "#longnum" (11+ digits), "#masked_acct" (x/X/* then 3-6 digits), "#amount" (rs/inr/₹ + number).
6. Each run of digits (with inner , or .) becomes a single "0": length no longer leaks.
7. Collapse whitespace; split on spaces; pad each token " t " (cut to MAX_TOKEN code points) and
   emit every substring of N_MIN..N_MAX Unicode code points.
Final features = n-grams + tags (tags are whole features, never split into n-grams).
"""
from __future__ import annotations

import re
import unicodedata

FEATURES_VERSION = 2  # bump on any change below; core/ refuses a model built for another version
N_MIN, N_MAX = 2, 5
MAX_TOKEN = 40

SHORTENERS = {
    "bit.ly", "rb.gy", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "shorturl.at",
    "tiny.cc", "ow.ly", "t.ly", "rebrand.ly", "s.id", "v.gd", "bitly.com", "short.gy",
}
# Known official domains (host equal to or ending in "." + entry). Maintain by hand.
OFFICIAL = {
    "sbi.co.in", "onlinesbi.sbi", "onlinesbi.com", "hdfcbank.com", "icicibank.com", "axisbank.com",
    "kotak.com", "pnbindia.in", "bankofbaroda.in", "paytm.com", "phonepe.com", "npci.org.in",
    "amazon.in", "flipkart.com", "myntra.com", "swiggy.com", "zomato.com", "irctc.co.in",
    "jio.com", "airtel.in", "myvi.in", "bsnl.co.in", "indiapost.gov.in", "uidai.gov.in",
}
BRAND_WORDS = (
    "sbi", "hdfc", "icici", "axis", "kotak", "pnb", "baroda", "paytm", "phonepe", "gpay",
    "amazon", "flipkart", "uidai", "aadhaar", "aadhar", "npci", "upi", "indiapost", "irctc",
    "incometax", "epfo", "jio", "airtel", "kyc", "bank", "rbi", "trai",
)
CHEAP_TLDS = {"xyz", "top", "tk", "ml", "ga", "cf", "gq", "click", "link", "site", "online",
              "club", "buzz", "icu", "rest", "shop", "live", "info", "cc", "ru", "cn"}

_TLD = (r"com|in|net|org|xyz|top|info|co|ly|gy|me|io|link|site|online|club|app|biz|cc|tk|ml|ga|cf|gq"
        r"|ru|cn|click|buzz|icu|rest|shop|live|at|id|sbi|bank")
URL_RE = re.compile(
    r"(?:https?://|www\.)[^\s<>\"']+"
    rf"|(?<![\w@.])[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:{_TLD})(?![\w-])(?:/[^\s<>\"']*)?"
)
_ZW = re.compile("[​‌‍⁠﻿]")
_WS = re.compile(r"\s+")
_IP = re.compile(r"^\d{1,3}(?:\.\d{1,3}){3}$")

NUMBER_TAGS = [
    ("#phone", re.compile(r"(?<!\d)(?:\+?91[\s-]?)?[6-9]\d{9}(?!\d)")),
    ("#tollfree", re.compile(r"(?<!\d)18[06]0[\s-]?\d{3}[\s-]?\d{3,4}(?!\d)")),
    ("#longnum", re.compile(r"(?<!\d)\d{11,}(?!\d)")),
    ("#masked_acct", re.compile(r"(?:x{2,}|\*{2,}|a/c\s*x*)\d{3,6}(?!\d)")),
    ("#amount", re.compile(r"(?:rs\.?|inr|₹)\s?\d[\d,]*(?:\.\d+)?")),
]
_DIGITS = re.compile(r"\d(?:[\d,.]*\d)?")


def _prepare(text: str) -> str:
    t = unicodedata.normalize("NFKC", text).lower()
    t = _ZW.sub("", t)
    t = t.replace("hxxp", "http").replace("[.]", ".").replace("(.)", ".")
    # any-script digits -> ASCII so the number regexes see them
    return "".join(str(unicodedata.digit(ch)) if ch.isdigit() and not ch.isascii() else ch for ch in t)


def host_of(url: str) -> str:
    u = re.sub(r"^https?://", "", url)
    host = re.split(r"[/?#]", u, maxsplit=1)[0].split("@")[-1].split(":")[0]
    return host.strip(".,;!)(").removeprefix("www.")


def classify_host(url: str) -> str:
    host = host_of(url)
    if _IP.match(host):
        return "ip"
    if url.rstrip("/.,").endswith(".apk") or host.endswith(".apk"):
        return "apk"
    if host.endswith((".gov.in", ".nic.in")) and not host.endswith("uidai.gov.in"):
        return "gov"
    if host.endswith((".bank.in", ".fin.in")):
        return "bank_in"
    if host in SHORTENERS:
        return "short"
    if any(host == d or host.endswith("." + d) for d in OFFICIAL | {"uidai.gov.in"}):
        return "official"
    if any(w in host for w in BRAND_WORDS):
        return "lookalike"
    return "other"


def extract(text: str) -> tuple[str, list[str]]:
    """Return (text with links cut and digit runs collapsed, list of tags)."""
    t = _prepare(text)
    tags: list[str] = []
    for m in URL_RE.finditer(t):
        url = m.group(0)
        tags.append("#url_" + classify_host(url))
        host = host_of(url)
        if "." in host and host.rsplit(".", 1)[1] in CHEAP_TLDS:
            tags.append("#tld_cheap")
    t = URL_RE.sub(" ", t)
    for name, rx in NUMBER_TAGS:
        if rx.search(t):
            tags.append(name)
    t = _DIGITS.sub("0", t)
    return _WS.sub(" ", t).strip(), tags


def normalise(text: str) -> str:
    return extract(text)[0]


def char_ngrams(text: str) -> list[str]:
    body, tags = extract(text)
    grams: list[str] = []
    for tok in body.split(" "):
        if not tok:
            continue
        p = " " + tok[:MAX_TOKEN] + " "
        for n in range(N_MIN, N_MAX + 1):
            for i in range(len(p) - n + 1):
                grams.append(p[i:i + n])
    return grams + tags
