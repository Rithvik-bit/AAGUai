"""Tests for import_sms.py. The XML below is a made-up test fixture, not real messages."""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from import_sms import convert, guess_language, sender_kind  # noqa: E402
from validate import COLUMNS, validate_rows  # noqa: E402

FIXTURE = """<?xml version='1.0' encoding='UTF-8'?>
<smses count="5">
  <sms address="JD-TESTBK-S" body="Rs.500 debited from A/c XX1234 on 01-Dec. Avl bal Rs.900" date="1764547200000" type="1" />
  <sms address="AX-TESTBK-T" body="482913 is your OTP for login. Do not share." date="1764547200000" type="1" />
  <sms address="+919876543210" body="see you at 6" date="1764547200000" type="1" />
  <sms address="JD-TESTBK-S" body="Rs.500 debited from A/c XX1234 on 01-Dec. Avl bal Rs.900" date="1764547200000" type="1" />
  <sms address="VM-TESTSH" body="sent by me" date="1764547200000" type="2" />
</smses>
"""


@pytest.fixture
def export(tmp_path):
    p = tmp_path / "export.xml"
    p.write_text(FIXTURE, encoding="utf-8")
    return p


@pytest.mark.parametrize("addr,kind,tag", [
    ("JD-HDFCBK-S", "business", "hdr-HDFCBK-S"),
    ("VM-SBIUPI", "business", "hdr-SBIUPI"),
    ("56767", "shortcode", "short-56767"),
    ("+919876543210", "person", "person"),
    ("Mom", "unknown", "unknown"),
])
def test_sender_kind(addr, kind, tag):
    assert sender_kind(addr) == (kind, tag)


def test_personal_and_sent_dropped_dupes_removed_text_cleaned(export):
    rows, stats = convert(export, "d01")
    assert stats == {"read": 4, "kept": 2, "personal_dropped": 1, "dupes": 1}
    assert rows[0]["text"] == "Rs.500 debited from A/c <ACCOUNT> on 01-Dec. Avl bal Rs.900"
    assert rows[0]["category"] == "transaction_alert"
    assert rows[0]["campaign_id"] == "hdr-TESTBK-S"
    assert rows[1]["text"].startswith("<OTP> is your OTP")
    assert rows[1]["category"] == "otp"
    assert all(r["label"] == "unsure" for r in rows)


def test_include_personal(export):
    rows, _ = convert(export, "d01", include_personal=True)
    assert any(r["text"] == "see you at 6" and r["campaign_id"] == "" for r in rows)


def test_output_passes_validate(export):
    rows, _ = convert(export, "d01")
    assert validate_rows(rows, COLUMNS) == []


def test_language_guess():
    assert guess_language("మీ ఖాతా") == "te"
    assert guess_language("మీ ఖాతాలో Rs.500 credited") == "mixed"
    assert guess_language("mee account block avtundi, details pampandi") == "te-Latn"
    assert guess_language("Your parcel is out for delivery") == "en"
