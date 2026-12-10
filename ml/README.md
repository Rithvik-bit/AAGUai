# ml: training, evaluation, export (starts week 3)

Nothing here yet on purpose: models need data first (`data/`, target 500 clean messages by week 2).

## Week 3–4 plan
1. **Split** `data/messages.csv` by `campaign_id` (whole campaign in train or test). Synthetic rows train only. Lock the test set; never tune on it.
2. **Text baseline:** char n-grams (2–5) → TF-IDF → Logistic Regression (scikit-learn). Report false-alarm rate on legit, recall on unseen scam campaigns, per language.
3. **URL baseline:** length, subdomain count, digits, punycode, raw IP, shortener, edit distance to bank domains → LR or small tree. Shortened links = unknown, never safe.
4. **Export** vocabulary + weights to JSON so `core/` can score in Kotlin without a runtime.
5. Week 7–8: char-CNN in PyTorch → LiteRT INT8. Ships only if it clearly beats the baseline on unseen campaigns.

Targets to test: false alarms < 1%, recall > 85% on unseen campaigns, models ≤ 3 MB, p95 ≤ 50 ms.
