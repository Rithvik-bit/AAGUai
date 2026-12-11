# Integration of the AAGU dataset pack (2026-12-11)

The pack (`README.md`, `CLAUDE_CODE.md`, `provenance/SOURCES.md`) is kept as delivered. This file
records what was run, what was added and what the numbers mean.

## What was added

| File | Why |
|---|---|
| `tools/textvec.py` | numpy/scipy stand-ins for the scikit-learn pieces (TF-IDF, GroupShuffleSplit, logistic regression). scikit-learn's compiled modules are blocked by Application Control on the dev PC. |
| `tools/build_numpy.py` | Port of `build.py`: same labels, cleaning, grouping and split search. Adds `--source-dir` to read already-downloaded sources; blob hashes are still checked. |
| `tools/train_eval.py` | CLAUDE_CODE.md step 4: train-only fitting, C and threshold chosen on validation, test scored once, metrics by class / language / category, mask-harmonised external test, optional aagu1.o check on unseen rows. Writes no model file. |
| `tools/audit.py` | Near-duplicate overlap between splits (and against aagu1.o's training corpus) plus privacy pattern counts. |
| `tests/test_pack.py` | 7 tests. The key one: seed-mode `build_numpy.py` reproduces the shipped `data/*.csv` byte for byte, which shows the port matches `build.py`. |

The original `build.py` and `train_baseline.py` are unchanged; they were **not run here** because
scikit-learn is blocked. The port was checked against the pack's own output only on the 87-row seed
(byte-identical); full-mode grouping of ~22k rows was not cross-checked against scikit-learn.
`full_data_review_required/` is git-ignored: it holds downloaded, review-required text.

## Commands run

```
# sources (raw, git-ignored) -> data/raw/downloads/aagu_pack/{mishra_soni,imc25,india_sms}.csv
#   all three Git blob hashes match the pack's expected values
python -I AAGU_dataset/tools/build_numpy.py --full --source-dir data/raw/downloads/aagu_pack
python -I data/validate.py AAGU_dataset/full_data_review_required/{train,validation,test,external_test}.csv   # all pass
python -I AAGU_dataset/tools/audit.py AAGU_dataset/full_data_review_required --other data/raw/public_corpus.csv --out AAGU_dataset/full_data_review_required/audit.json
python -I AAGU_dataset/tools/train_eval.py AAGU_dataset/data                      # seed smoke test
python -I AAGU_dataset/tools/train_eval.py AAGU_dataset/full_data_review_required --out AAGU_dataset/full_data_review_required/eval.json --aagu1o ml/models/aagu1.o/model.json --aagu1o-train data/raw/public_corpus.csv
pytest -q AAGU_dataset/tests ml/tests data/tests                                    # 47 passed
```

## Dataset statistics (full build)

30,492 input rows; 7,842 dropped as exact duplicates after normalisation or as label conflicts.
No synthetic rows anywhere.

| Split | Rows | Scam | Legit | Source | Languages |
|---|---:|---:|---:|---|---|
| train | 3,671 | 292 | 3,379 | Mishra & Soni | en 3,671 |
| validation | 789 | 65 | 724 | Mishra & Soni | en 789 |
| test | 775 | 60 | 715 | Mishra & Soni | en 775 |
| external_test | 11,381 | 10,109 | 1,272 | scam: IMC25; legit: Indian SMS (JuniorAlive) | en 11,306, mixed 62, hi 13 |
| review_queue (not used) | 6,034 | 30 | 3 (+6,001 unsure) | all three | en 6,008, mixed 20, hi 4, **te 2** |

**Telugu: 0 rows in any modelling split.** The only two Telugu-script source rows (IMC `others`)
are in the review queue as `unsure`.

## Leakage audit

- Campaign groups: no estimated group and no normalised text appears in two splits (asserted by the builder).
- Near-duplicates vs train (char 3–5 TF-IDF cosine, train-fitted): test 4/775 rows ≥ 0.75, 0 ≥ 0.9;
  validation 8/789 ≥ 0.75; external 2/11,381 ≥ 0.75. Small residual template overlap, as the pack warns.
- **Against aagu1.o's training corpus:** 723/775 test rows and 1,356/11,381 external rows are near-copies
  (≥ 0.75), because Mishra & Soni reuse the UCI SMS messages and the JuniorAlive ham overlaps the
  Indian set aagu1.o already uses. aagu1.o is therefore scored only on rows below 0.6.

## Privacy review

Phone numbers, links, e-mails and 4–8 digit runs are masked; the repo validator finds no leaked
mobile or account numbers. Greetings are generic ("Dear Customer" 1,097, "User" 146). Remaining
3+ digit runs are amounts ("500", "1000"). Not reviewed row by row: free-text names, addresses and
the `<NAMED_ENTITY>` spans the IMC authors left. The builder's regex is not enough for public release.

## Label review

- Mishra & Soni `smishing` → scam, `ham` → legit, `spam` → unsure (kept out). Many training "scams"
  are 2000s UK premium-rate texts (ringtones, prize lines), not Indian fraud.
- IMC25 banking / delivery / government / telecom / hey-mum → scam; `others`, `spam`,
  `wrong number` → unsure. A wording check for victim narratives ("I got this text…", "this message", "is this a scam")
  found none in train and 86 hits in external. 4 sampled hits were scam texts themselves
  (e.g. "If this was you, ignore this message"); the other 82 are **not verified**.
- JuniorAlive `ham` → legit; its spam stays unsure. These legit rows are mostly stock-trading and
  office chat: **not** bank, OTP or courier hard negatives.

## Results

Baseline: TF-IDF word 1–2 + char 3–5 (sublinear) + balanced logistic regression. Validation picked
C = 1.0 (C 0.25 → F1 0.955, 1.0 → 0.977, 4.0 → 0.977) and threshold 0.392.

| Split | n | Scam P | Scam R | Scam F1 | Legit P | Legit R | FPR | Confusion [[TN,FP],[FN,TP]] |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| validation (used for choices) | 789 | 0.956 | 1.000 | 0.977 | 1.000 | 0.996 | 0.41% | [[721,3],[0,65]] |
| **test** | 775 | 0.923 | 1.000 | 0.960 | 1.000 | 0.993 | **0.70%** | [[710,5],[0,60]] |
| external, masks as shipped | 11,381 | 0.998 | 0.876 | 0.933 | 0.501 | 0.989 | 1.10% | [[1258,14],[1255,8854]] |
| external, masks harmonised | 11,381 | 0.999 | 0.940 | 0.968 | 0.673 | 0.989 | 1.10% | [[1258,14],[612,9497]] |

Seed smoke test (46/10/10/21 rows): validation and test 10/10 each; external 17/21 with 4 of 5 legit
flagged. All slices are tiny.

By slice (test, chosen threshold): only `en`. Categories: `other` n=737 (36 scam), recall 1.0,
FPR 0.71%; `lottery_prize` n=25, `bank_kyc` n=5, `job_offer` n=5, `loan` n=2, `delivery` n=1 — all
**low sample**.

By slice (external, harmonised): `bank_kyc` 6,122 scams, recall 0.960; `delivery` 1,212, recall
0.879; `other` 2,721 scams + 1,171 legit, recall 0.934, FPR 1.11%; **`personal` (hey-mum) 54 scams,
recall 0.241**; `hi` 13 and `mixed` 62 scam-only rows (low sample, no legit to measure FPR).

**aagu1.o on rows it has not seen** (cosine < 0.6 to its training data; pack text is masked, so
link features are lost and this understates it): test n = 27 (6 scam), recall 0.833, 0 false
positives; external n = 9,826 (9,817 scam), recall 0.695. Only 9 unseen legit rows remain, so its
false-positive rate cannot be measured here.

## What these numbers do and do not show

- Test is the only clean held-out number, and it is old English SMS with 60 scams: it says the
  baseline separates UCI-style ham from UK smishing, not that it works on Indian phones.
- External test is source-confounded: every scam is from one source and every legit row from
  another, and IMC's own mask spelling alone shifts scam recall from 0.876 to 0.940.
- Nothing here measures Telugu, Romanised Telugu, Hinglish, or false alarms on genuine bank / OTP /
  courier SMS: those rows do not exist in the pack.
- Hey-mum / family-impersonation scams are largely missed (recall 0.24).

## Not done, by design

- No model exported and the Android model and risk-engine behaviour are unchanged (CLAUDE_CODE.md
  step 6). Export needs a privacy-reviewed corpus with real Telugu and real Indian hard negatives.
- No categories added to the taxonomy.
- No translations presented as real data. The consented Telugu / Romanised-Telugu and hard-negative
  collection workflow is `data/COLLECTION_PLAYBOOK.md` with `data/import_sms.py`.
