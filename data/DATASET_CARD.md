# Dataset card: aagu-messages

- **Status:** 0 / 2,000 messages (target: ≥500 Telugu or Romanised Telugu).
- **File:** `data/messages.csv`, schema checked by `data/validate.py`.
- **Columns:** `id, text, label, category, language, source, campaign_id, synthetic, collected_on`.
- **Sources allowed:** `friend_share` (with consent), `advisory` (public scam advisories),
  `dataset:<name>` (licence checked, name it), `synthetic`.
- **PII:** scrubbed by `data/clean.py`; names by hand. Raw files stay in `data/raw/`,
  which git ignores.
- **Splits:** by `campaign_id`. Synthetic rows never in test.
- **Importer:** `data/import_sms.py` (donor SMS export → cleaned rows). How to collect: `COLLECTION_PLAYBOOK.md`.
- **Known gaps:** fill in as collection runs (language balance, categories with < 20 rows).
