"""Does aagu1.o meet the target on a real, labelled Indian test set?  (95% scam recall, <=1% false alarms)

Usage: python -I ml/real_eval.py TEST.csv [--model ml/models/aagu1.o/model.json] [--out report.json]

TEST.csv uses the repo schema (data/messages_template.csv). Optional sender: a `sender` column, or a
`campaign_id` like hdr-HDFCBK-S written by data/import_sms.py. Only labelled rows (scam / legit) count;
`unsure` rows are skipped; synthetic rows are refused, because a test set must be real.

It scores every message twice: wording only, and with the trusted-sender layer the app uses.
Each rate gets a 95% Wilson interval. The target counts as PROVEN only when the interval's bad end
meets it (recall's lower bound >= 0.95 AND false-alarm rate's upper bound <= 0.01); if only the
point estimates meet it the verdict is "LIKELY, NOT PROVEN" and the report says how many more rows
would settle it.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from score import Model  # noqa: E402
from trust import load_table, parse_sender, sender_trust  # noqa: E402

TARGET_RECALL = 0.95
TARGET_FPR = 0.01
Z = 1.959964


def wilson(k: int, n: int) -> tuple[float, float]:
    if n == 0:
        return (0.0, 1.0)
    p = k / n
    d = 1 + Z * Z / n
    c = (p + Z * Z / (2 * n)) / d
    h = Z * math.sqrt(p * (1 - p) / n + Z * Z / (4 * n * n)) / d
    return (max(0.0, c - h), min(1.0, c + h))


def rows_needed(rate: float, target: float, upper: bool, cap: int = 100000) -> int | None:
    """Smallest n whose Wilson interval at this observed rate clears the target (None if it never does)."""
    for n in range(10, cap, 10):
        k = round(rate * n)
        lo, hi = wilson(k, n)
        if (hi <= target) if upper else (lo >= target):
            return n
    return None


# data/clean.py masks numbers before storage, but the phone sees real digits and tags them (#phone,
# #masked_acct). Put stand-ins back so a masked row is scored the way the live message would be.
# shortcut: <ACCOUNT> always comes back as a masked account, even if it was a full account number.
STAND_INS = {"<PHONE>": "9000000000", "<OTP>": "000000", "<ACCOUNT>": "xx0000", "<UPI>": "name@bank", "<EMAIL>": "a@b.com"}


def unmask(text: str) -> str:
    for token, value in STAND_INS.items():
        text = text.replace(token, value)
    return text


def sender_of(r: dict) -> str | None:
    if r.get("sender"):
        return r["sender"]
    cid = r.get("campaign_id", "")
    if cid.startswith("hdr-"):
        return "ZZ-" + cid[4:]  # prefix is irrelevant to trust
    return None


def stats(y: list[int], p: list[int]) -> dict:
    tp = sum(1 for a, b in zip(y, p) if a and b)
    fn = sum(1 for a, b in zip(y, p) if a and not b)
    fp = sum(1 for a, b in zip(y, p) if not a and b)
    tn = sum(1 for a, b in zip(y, p) if not a and not b)
    ns, nl = tp + fn, tn + fp
    rec, fpr = (tp / ns if ns else None), (fp / nl if nl else None)
    return {
        "n_scam": ns, "n_legit": nl, "scam_recall": rec, "recall_ci95": wilson(tp, ns) if ns else None,
        "false_alarm_rate": fpr, "false_alarm_ci95": wilson(fp, nl) if nl else None,
        "confusion": {"tp": tp, "fn": fn, "fp": fp, "tn": tn},
    }


def verdict(s: dict) -> str:
    if not s["n_scam"] or not s["n_legit"]:
        return "CANNOT JUDGE (need both scams and legit rows)"
    rec_ok, fpr_ok = s["scam_recall"] >= TARGET_RECALL, s["false_alarm_rate"] <= TARGET_FPR
    if rec_ok and fpr_ok and s["recall_ci95"][0] >= TARGET_RECALL and s["false_alarm_ci95"][1] <= TARGET_FPR:
        return "PROVEN"
    if rec_ok and fpr_ok:
        return "LIKELY, NOT PROVEN (intervals still cross the target)"
    return "NOT MET"


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("test_csv", type=Path)
    ap.add_argument("--model", type=Path, default=Path(__file__).resolve().parent / "models/aagu1.o/model.json")
    ap.add_argument("--out", type=Path)
    a = ap.parse_args()
    with a.test_csv.open(encoding="utf-8", newline="") as f:
        raw = list(csv.DictReader(f))
    if any(r.get("synthetic") == "true" or r.get("source") == "synthetic" for r in raw):
        raise SystemExit("refusing: the test set contains synthetic rows")
    rows = [r for r in raw if r["label"] in {"scam", "legit"}]
    model, table = Model(a.model), load_table()
    y = [1 if r["label"] == "scam" else 0 for r in rows]
    words, withs, excused = [], [], 0
    for r in rows:
        text = unmask(r["text"])
        flagged = model.score(text) >= model.threshold
        s = parse_sender(sender_of(r), table)
        t = sender_trust(s, text)
        words.append(int(flagged))
        ex = flagged and t == "EXCUSED"
        excused += ex
        withs.append(int(flagged and not ex))

    def band(rows_idx, p):
        return stats([y[i] for i in rows_idx], [p[i] for i in rows_idx])

    allidx = list(range(len(rows)))
    out = {
        "file": a.test_csv.name, "rows": len(rows), "skipped_unsure": len(raw) - len(rows),
        "with_sender_known": sum(1 for r in rows if sender_of(r)),
        "excused_by_trusted_sender": excused,
        "targets": {"scam_recall": TARGET_RECALL, "false_alarm_rate": TARGET_FPR},
        "wording_only": band(allidx, words), "with_sender_layer": band(allidx, withs),
    }
    for key in ("wording_only", "with_sender_layer"):
        s = out[key]
        s["verdict"] = verdict(s)
        if s["scam_recall"] is not None and s["recall_ci95"][0] < TARGET_RECALL:
            s["scam_rows_needed_to_prove_recall"] = rows_needed(s["scam_recall"], TARGET_RECALL, upper=False)
        if s["false_alarm_rate"] is not None and s["false_alarm_ci95"][1] > TARGET_FPR:
            s["legit_rows_needed_to_prove_false_alarms"] = rows_needed(max(s["false_alarm_rate"], 0.001), TARGET_FPR, upper=True)
    for col in ("language", "category"):
        groups = defaultdict(list)
        for i, r in enumerate(rows):
            groups[r[col]].append(i)
        out[f"by_{col}"] = {g: {**band(ix, withs), "low_sample": len(ix) < 30} for g, ix in sorted(groups.items())}

    text = json.dumps(out, indent=2)
    if a.out:
        a.out.write_text(text + "\n", encoding="utf-8")
    w, s = out["wording_only"], out["with_sender_layer"]
    fmt = lambda v, ci: "n/a" if v is None else f"{v:.1%} [{ci[0]:.1%}-{ci[1]:.1%}]"  # noqa: E731
    print(f"{a.test_csv.name}: {len(rows)} labelled rows ({w['n_scam']} scam, {w['n_legit']} legit); sender known for {out['with_sender_known']}")
    for name, x in (("wording only", w), ("with sender layer", s)):
        print(f"  {name:18s} scam recall {fmt(x['scam_recall'], x['recall_ci95'] or (0, 0))} | false alarms {fmt(x['false_alarm_rate'], x['false_alarm_ci95'] or (0, 0))} -> {x['verdict']}")
    print(f"  target: recall >= {TARGET_RECALL:.0%} and false alarms <= {TARGET_FPR:.0%}; {excused} flagged messages excused by a trusted sender")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
