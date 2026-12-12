# ml: training, evaluation, export (starts week 3)

Nothing here yet on purpose: models need data first (`data/`, target 500 clean messages by week 2).

## Week 3–4 plan
1. **Split** `data/messages.csv` by `campaign_id` (whole campaign in train or test). Synthetic rows train only. Lock the test set; never tune on it.
2. **Text baseline:** char n-grams (2–5) → TF-IDF → Logistic Regression (scikit-learn). Report false-alarm rate on legit, recall on unseen scam campaigns, per language.
3. **URL baseline:** length, subdomain count, digits, punycode, raw IP, shortener, edit distance to bank domains → LR or small tree. Shortened links = unknown, never safe.
4. **Export** vocabulary + weights to JSON so `core/` can score in Kotlin without a runtime.
5. Week 7–8: char-CNN in PyTorch → LiteRT INT8. Ships only if it clearly beats the baseline on unseen campaigns.

Targets to test: false alarms < 1%, recall > 85% on unseen campaigns, models ≤ 3 MB, p95 ≤ 50 ms.

## Does it meet 95% / 1%? (`ml/real_eval.py`)

`python -I ml/real_eval.py TEST.csv` scores a real labelled test set with and without the trusted-sender
layer and reports scam recall and false-alarm rate with 95% Wilson intervals. The target (scam recall >= 95%,
false alarms <= 1%) is "PROVEN" only when the intervals' bad ends meet it; otherwise it says how many more
rows would settle it. Refuses synthetic rows. Needs real Indian rows (Telugu included) to mean anything.

## AAGU dataset pack (independent real-data evaluation)

Campaign-grouped, non-synthetic splits from Mishra & Soni, IMC25 and an Indian SMS set, with a
train-only TF-IDF + logistic-regression baseline and an aagu1.o check on unseen rows. Commands,
metrics and limits: [`AAGU_dataset/INTEGRATION.md`](../AAGU_dataset/INTEGRATION.md).

## aagu1.o (first baseline, 2026-12-11)
Public data only (see `data/SOURCES.md`); real Indian test data does not exist yet.

```powershell
python -m venv .venv; .\.venv\Scripts\python.exe -m pip install numpy scipy pytest
.\.venv\Scripts\python.exe -I ml\build_corpus.py data\raw\downloads data\raw\public_corpus.csv
.\.venv\Scripts\python.exe -I ml\train.py data\raw\public_corpus.csv ml\models\aagu1.o
```

- `features.py`: normalisation + char 2–5-gram spec that Kotlin must match (tests in `ml/tests`).
- `build_corpus.py`: merges 7 sources (incl. 30k OCR-cleaned Reddit scam screenshots), dedups on a digit-masked key, drops templated slices.
- `train.py`: TF-IDF + logistic regression in numpy/scipy (scikit-learn DLLs are blocked here),
  threshold set for ≤1% false alarms on validation, leave-one-source-out evaluation.
- Output: `ml/models/aagu1.o/model.json` (weights) and `report.json` (metrics).
- Reddit experiment (2026-12-11): keeping only screenshots ≤320 chars raised false alarms on unseen
  real chat (UCI held out: 12.5% → 21.9%), because short screenshots are mostly chat openers. Kept
  long screenshots cut at 500 chars, plus removal of lone OCR symbols (`&`, `@`, `)`).
