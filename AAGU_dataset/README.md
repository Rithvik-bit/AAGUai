# AAGU AI — real SMS seed dataset and corpus importer

Prepared 2026-12-11 for https://github.com/Rithvik-bit/AAGUai. No repository files were modified. The ZIP contains real source-derived, redacted records (not synthetic), already split for an integration smoke test, and a full corpus downloader for an internet-enabled environment.

## What is included

| File | Rows | Scam | Legit |
|---|---:|---:|---:|
| data/train.csv | 46 | 17 | 29 |
| data/validation.csv | 10 | 4 | 6 |
| data/test.csv | 10 | 4 | 6 |
| data/external_test.csv | 21 | 16 | 5 |
| Total | 87 | 41 | 46 |

The 66 Mishra/Soni rows are from the 2022 collected SMS dataset; 16 external positive examples are from the 2025 social-media-derived IMC smishing dataset; 5 external ham examples come from the Indian Telecom SMS Spam Collection. Original dataset label is retained separately. These are a selected, small, mostly English seed, **not a representative Telugu or India-wide benchmark**. There are no generated samples, no voice/audio, no WhatsApp conversation corpus, and no independently adjudicated fraud ground truth. `legit` means source-labelled ham, not verified sender. `scam` means source-labelled smishing or selected reported phishing text, not independently verified crime. Categories and languages are provisional. External test classes come from different sources, creating source confounding: do not use it as a headline accuracy benchmark. Source data was manually transferred in redacted form from connector retrievals; direct full downloads were blocked in the ZIP-building environment.

## Start now

```bash
python -m pip install -r requirements.txt
python tools/train_baseline.py
```

`data/report.json` contains split counts and overlap checks. The starter baseline is a smoke test, not a production model or reliable accuracy estimate. It does not tune on test rows or save a deployable model.

## Full-scale expansion (internet required)

```bash
python tools/build.py --full
python tools/train_baseline.py --data-dir full_data_review_required
```

The full builder fetches three upstream CSVs, verifies their Git blob hashes against the observed versions, maps Mishra/Soni smishing/ham to scam/legit, keeps ordinary spam as unsure, reserves selected IMC English/Telugu/Hindi reports and India ham for external evaluation, cleans and groups near duplicates, and writes the same split files. It does not silently substitute generated data if a download fails. It does not visit links within the messages. The full-download path could not be executed here due to blocked outbound DNS; the seed builder and baseline were executed. Review the licences, names, addresses, other PII, language and class labels before using or publishing expanded data. In particular, do not assume ham = verified sender or spam = scam. The full build uses coarse script detection; Romanised Telugu and mixed-language text need human annotation. The output directory name intentionally signals review is required. The source hashes may change; investigate rather than bypass the check.

## Integration with AAGUai

All four modelling CSVs use the exact current nine-column header from `data/messages_template.csv`. `campaign_id` values are estimated template clusters, not proven campaign identities. Near duplicates are grouped at cosine similarity >= 0.75 using character n-grams, plus four hand-selected seed pairs; residual template overlap is possible. Exact normalised-message overlap and estimated-group overlap were checked across all four modelling splits. `data/metadata.csv` records original source labels, row references, source URLs and blob hashes. `data/review_queue.csv` is not training input. Use all metadata only for analysis, not as predictive features. Never use source, campaign ID, label or split as a model feature. `collected_on` is the packaging date, not the original event date. URLs, phone numbers and digit sequences were masked in this package; do the same during inference or retrain with privacy-reviewed URL features. No active malicious URL is supplied as a clickable training feature.

From the project root, after extracting this ZIP into `AAGU_dataset/`, optionally run your existing validator:

```bash
python data/validate.py AAGU_dataset/data/train.csv
python data/validate.py AAGU_dataset/data/validation.csv
python data/validate.py AAGU_dataset/data/test.csv
python data/validate.py AAGU_dataset/data/external_test.csv
```

See `CLAUDE_CODE.md` for the integration instructions and `provenance/SOURCES.md` for original authors, licences and links. The seed is insufficient for production evaluation. Collect consented genuine Indian OTPs, transaction notifications, delivery updates and Telugu/Romanised Telugu scam messages with verified labels; keep unseen campaigns and newer dates as held-out tests.
