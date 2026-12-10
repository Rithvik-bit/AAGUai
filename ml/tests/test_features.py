"""Pin the feature spec that core/ must re-implement in Kotlin."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from build_corpus import group_key  # noqa: E402
from features import char_ngrams, normalise  # noqa: E402


def test_normalise_refangs_and_masks_digits():
    assert normalise("Visit HXXP://bad[.]in  NOW 123") == "visit http://bad.in now 000"


def test_zero_width_removed():
    assert normalise("O​T‍P") == "otp"


def test_non_ascii_digits_masked():
    assert normalise("౧౨") == "00"  # Telugu digits 1 2


def test_ngrams_padded_per_token_by_code_point():
    grams = char_ngrams("ab")
    assert grams == [" a", "ab", "b ", " ab", "ab ", " ab "]


def test_telugu_counts_code_points():
    # 3 code points; padded length 5 -> 4 bigrams + 3 + 2 + 1
    assert len(char_ngrams("సుచ")) == 10


def test_group_key_ignores_digits_and_punctuation():
    assert group_key("OTP 1234!") == group_key("otp 9876")
