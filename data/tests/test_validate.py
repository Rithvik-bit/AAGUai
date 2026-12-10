import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from validate import COLUMNS, validate_rows  # noqa: E402


def row(**kw):
    base = dict(id="m1", text="hello", label="legit", category="personal", language="en",
                source="friend_share", campaign_id="", synthetic="false", collected_on="2026-12-10")
    base.update(kw)
    return base


def test_valid_row_passes():
    assert validate_rows([row()], COLUMNS) == []


def test_bad_values_reported():
    errs = validate_rows([row(label="spam", language="tel", synthetic="yes")], COLUMNS)
    assert len(errs) == 3  # label, language, synthetic value


def test_scam_needs_campaign():
    assert any("campaign_id" in e for e in validate_rows([row(label="scam")], COLUMNS))


def test_leaked_phone_caught():
    assert any("uncleaned" in e for e in validate_rows([row(text="call 9876543210")], COLUMNS))


def test_template_file_is_valid():
    import csv
    path = Path(__file__).resolve().parents[1] / "messages_template.csv"
    with open(path, newline="", encoding="utf-8") as f:
        r = csv.DictReader(f)
        assert validate_rows(list(r), r.fieldnames) == []
