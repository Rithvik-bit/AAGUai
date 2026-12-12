import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from features import extract  # noqa: E402
from real_eval import rows_needed, stats, unmask, verdict, wilson  # noqa: E402


def test_wilson_known_values():
    lo, hi = wilson(95, 100)
    assert abs(lo - 0.8882) < 1e-3 and abs(hi - 0.9784) < 1e-3
    assert wilson(0, 0) == (0.0, 1.0)
    assert wilson(0, 500)[1] < 0.01


def test_verdict_needs_the_interval_not_just_the_point():
    # 95/100 recall and 0/500 false alarms meet the targets as point estimates, but the interval is wide
    s = stats([1] * 100 + [0] * 500, [1] * 95 + [0] * 5 + [0] * 500)
    assert verdict(s).startswith("LIKELY")
    # 970/1000 recall (lower bound ~0.958) and 1/1500 false alarms: proven
    s = stats([1] * 1000 + [0] * 1500, [1] * 970 + [0] * 30 + [1] + [0] * 1499)
    assert verdict(s) == "PROVEN"
    assert verdict(stats([1] * 100 + [0] * 100, [1] * 80 + [0] * 20 + [0] * 100)) == "NOT MET"
    assert verdict(stats([1, 1], [1, 1])).startswith("CANNOT")


def test_rows_needed_shrinks_as_observed_rate_rises():
    a, b = rows_needed(0.97, 0.95, upper=False), rows_needed(0.99, 0.95, upper=False)
    assert a and b and b < a
    assert rows_needed(0.90, 0.95, upper=False) is None


def test_unmasked_rows_get_the_same_tags_as_the_live_message():
    live = "Debited from A/c XX1234. Call 9876543210 now"
    stored = "Debited from A/c <ACCOUNT>. Call <PHONE> now"
    assert extract(unmask(stored))[1] == extract(live)[1]
