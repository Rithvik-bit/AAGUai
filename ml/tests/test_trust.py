import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ml"))
from trust import load_table, parse_sender, sender_trust  # noqa: E402

CASES = ROOT / "core/src/test/resources/ai/aagu/core/sender/trust_cases.tsv"


def test_python_trust_matches_the_kotlin_fixture():
    table = load_table()
    n = 0
    for line in CASES.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        sender, expected, text = line.split("\t", 2)
        assert sender_trust(parse_sender(sender, table), text) == expected, line
        n += 1
    assert n >= 10


def test_unconfirmed_rows_are_inert_and_promotional_is_never_trusted():
    table = load_table()
    assert table["ICICIB"].status == "unconfirmed"
    assert not parse_sender("VM-ICICIB-S", table).trusted
    assert not parse_sender("VM-HDFCBK-P", table).trusted
    assert parse_sender("VM-HDFCBK-T", table).trusted


def test_phone_numbers_in_any_written_form_are_mobile():
    table = load_table()
    for n in ("(981) 234-5678", "+91 98123-45678", "9812345678"):
        assert parse_sender(n, table).kind == "mobile", n
    assert parse_sender("56767", table).kind == "short"
    assert parse_sender("VM-HDFCBK-S", table).kind == "header"
