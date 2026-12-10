"""Pin the feature spec that core/ must re-implement in Kotlin."""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from build_corpus import group_key  # noqa: E402
from features import char_ngrams, classify_host, extract, normalise  # noqa: E402


def test_links_cut_and_tagged_digits_collapsed():
    body, tags = extract("Visit HXXP://bad-kyc[.]xyz/a NOW 12345")
    assert body == "visit now 0"
    assert tags == ["#url_lookalike", "#tld_cheap"]


def test_zero_width_removed():
    assert normalise("O​T‍P") == "otp"


def test_non_ascii_digits_masked():
    assert normalise("౧౨") == "0"  # Telugu digits 1 2


@pytest.mark.parametrize("url,cls", [
    ("https://sbi.bank.in/x", "bank_in"),
    ("www.hdfcbank.com", "official"),
    ("https://netbanking.hdfcbank.com/login", "official"),
    ("hdfc-secure-login.com", "lookalike"),
    ("bit.ly/3abc", "short"),
    ("http://192.168.1.20/pay", "ip"),
    ("https://incometax.gov.in", "gov"),
    ("uidai.gov.in", "official"),
    ("app-update.site/sbi.apk", "apk"),
    ("quick-bill742.in", "other"),
])
def test_classify_host(url, cls):
    assert classify_host(url) == cls


def test_number_tags():
    _, tags = extract("Rs.6,075 debited from A/c XX1234. Call 1800 123 4567 or 9876543210")
    assert set(tags) == {"#amount", "#masked_acct", "#tollfree", "#phone"}


def test_long_number_tag_and_no_phone_inside_it():
    _, tags = extract("Txn id 743362977122")
    assert tags == ["#longnum"]


def test_decimal_and_comma_runs_collapse_to_one_zero():
    assert normalise("rs 1,500.00 paid") == "rs 0 paid"


def test_ngrams_padded_per_token_by_code_point():
    assert char_ngrams("ab") == [" a", "ab", "b ", " ab", "ab ", " ab "]


def test_telugu_counts_code_points():
    # 3 code points; padded length 5 -> 4 bigrams + 3 + 2 + 1
    assert len(char_ngrams("సుచ")) == 10


def test_tags_appended_whole():
    assert char_ngrams("bit.ly/x")[-1] == "#url_short"


def test_group_key_ignores_digits_and_punctuation():
    assert group_key("OTP 1234!") == group_key("otp 9876")
