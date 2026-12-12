import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from header_report import summarise, verdict  # noqa: E402


def row(cid, label, cat="other"):
    return {"campaign_id": cid, "label": label, "category": cat}


def test_counts_labels_suffixes_and_ignores_non_headers():
    s = summarise([row("hdr-HDFCBK-S", "legit", "transaction_alert"), row("hdr-HDFCBK-T", "legit", "otp"), row("approx-1", "scam"), row("person", "legit"), row("", "legit")])
    assert list(s) == ["HDFCBK"]
    assert s["HDFCBK"]["labels"]["legit"] == 2
    assert dict(s["HDFCBK"]["suffixes"]) == {"S": 1, "T": 1}


def test_scam_rows_block_trust_and_candidates_need_three_legit():
    rows = [row("hdr-AAAAAA-S", "legit")] * 3 + [row("hdr-BBBBBB-S", "legit"), row("hdr-BBBBBB-S", "scam")] + [row("hdr-CCCCCC-P", "legit")] * 3
    s = summarise(rows)
    assert verdict(s["AAAAAA"]).startswith("candidate")
    assert verdict(s["BBBBBB"]).startswith("DO NOT TRUST")
    assert verdict(s["CCCCCC"]) == "need more rows", "promotional-only is never a candidate"
