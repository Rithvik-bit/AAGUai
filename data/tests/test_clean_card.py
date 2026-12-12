import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from clean import clean_text  # noqa: E402


def test_card_and_account_endings_are_masked():
    for t in ("Card ending 4321 used", "A/c ending with 9876 debited", "credit card ending in 1111"):
        out = clean_text(t)
        assert "<ACCOUNT>" in out and not any(d in out for d in ("4321", "9876", "1111")), out
    assert "Rs 4,520" in clean_text("Card ending 4321: Rs 4,520 spent"), "amounts stay"
