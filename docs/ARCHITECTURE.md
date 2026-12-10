# Aagu AI architecture (v0.2, 2026-12-11)

On-device scam detection for Android in India. **Messages are checked on the phone; nothing leaves it**
unless the user donates a message on purpose. Everything below is sized for budget phones (Android 8+,
4 GB RAM) and for millions of installs without a per-check server cost.

```
 ┌──────────────────────────── Android app (app/) ────────────────────────────┐
 │  Sensors (each opt-in)            Checker (one worker thread)   UI         │
 │  • Share / "Check with Aagu"  ─┐                                            │
 │  • Notification listener*      ├─► TextAnalyzer ─┐                          │
 │  • Link-open intercept*        ├─► UrlAnalyzer  ─┼─► ScamEvent ─► RiskEngine ─► Assessment ─► verdict,
 │  • Call state / installs*     ─┘   (CallAnalyzer*)┘   (30-min timeline,          reasons,
 │                                                        chain rules)              actions
 │            ▲ model file (assets or verified update)                         │
 └────────────┼────────────────────────────────────────────────────────────────┘
              │                       aagu-core (core/): pure Kotlin JVM library, no Android deps
 ┌────────────┴───────────┐           TextFeatures · TextModel · Analyzers · RiskEngine
 │ Model pipeline (ml/)   │
 │ data → build_corpus →  │  export_mobile.py → aagu1o.model.tsv + parity fixtures
 │ train → eval gates     │
 └────────────────────────┘           * = planned, not built yet
```

## 1. Modules

| Module | Language | Role | Status |
|---|---|---|---|
| `core/` (aagu-core) | Kotlin, JVM 17, no dependencies | Features, model loader, analyzers, risk engine. Ships inside the app and later as an SDK for banking/UPI apps | **Built, tested** |
| `app/` | Kotlin, Android (minSdk 26, no INTERNET permission) | Sensors, `Checker` worker, UI | Share-to-check **built** (debug APK 1.18 MB); not yet run on a device |
| `ml/` | Python (numpy/scipy) | Corpus, training, evaluation, export | Built |
| `data/` | Python | Cleaning, validation, donor import, labelling rules | Built |
| `bench/` | CSV scenarios | Chain-level regression tests replayed by `core` tests | Built |

## 2. On-device pipeline

1. **Sensor** gets text (share sheet, text-selection menu; later notification listener) or a URL.
2. **`Checker`** (one background thread) passes it to the analyzer. The UI thread never scores.
3. **`TextAnalyzer`**: `TextFeatures.extract` (NFKC, lowercase, de-obfuscate links, link-class and
   number tags, digit collapse) → char 2–5-grams + tags → `TextModel` (TF-IDF + logistic regression)
   → probability → `engineScore` (training threshold mapped to 0.5) → `ScamEvent(TEXT, links=…)`.
4. **`UrlAnalyzer`**: link class (official, `.bank.in`, gov, short, IP, APK, lookalike, other) plus a
   cheap-TLD check → `ScamEvent(URL)`. Rules for now; a URL model replaces it later.
5. **`RiskEngine`**: 30-minute timeline. One suspicious message → CAUTION; message then its link
   opened → HIGH; caller then remote-access install → HIGH; any HIGH then a payment app → CRITICAL.
6. **UI** shows the verdict, reasons (stable `Reason` codes mapped to localized strings) and the
   allowed actions. The engine never deletes, uninstalls or reports by itself.

**Budgets** (plan targets): model ≤ 3 MB (now 0.88 MB), p95 ≤ 50 ms per message on a budget phone
(desktop JVM p95 is under 5 ms in `TextModelTest`; phone timing still to be measured), cold model load
off the main thread (`Checker.preload`).

## 3. Model contract (Python ⇄ Kotlin)

- **One spec, two implementations.** `ml/features.py` is the reference; `TextFeatures.kt` mirrors it.
  `FEATURES_VERSION` (now 2) is stamped into `model.json` by `train.py`; `export_mobile.py` refuses a
  model trained with another version, and `TextModel` refuses a model file whose version differs from
  the app's `TextFeatures`. (aagu1.o predates the stamp; the exporter warns until it is retrained.)
- **Regex portability.** Kotlin spells out Python's `\w`/`\s` as explicit character classes instead of
  Unicode regex flags, so Telugu/Devanagari combining marks behave the same on the JVM and Android.
- **Format** `aagu1o.model.tsv`: header (`name`, `features`, n-gram settings, `bias`, `threshold`,
  `count`) + one `gram<TAB>idf<TAB>weight` line per feature. Plain text, diffable, no parser dependency.
- **Parity gate.** `export_mobile.py` writes Python's body, tags and score for every probe and edge case
  (`core/src/test/resources/parity/probes.tsv`, committed) and for 3,000 local corpus rows (git-ignored).
  `TextModelTest` requires identical body and tags and scores within 1e-9. Any drift fails the build.
  *Proven on the desktop JVM; on-device parity (Android's ICU regex) still needs an instrumented test.*

## 4. Model lifecycle (to scale)

```
collect (consented) → clean.py → label (2 annotators) → validate.py → build_corpus → train
  → eval gates → export_mobile → parity tests → sign → stage → rollout → monitor → rollback
```

- **Eval gates before shipping a model** (from `ml/README.md`): on the **real** held-out test set split by
  campaign, false alarms < 1% and scams caught > 85%, per language (`en`, `te`, `te-Latn`, `hi`);
  no regression on `ml/probes`, on `bench/` scenarios or on leave-one-source-out.
  *Today aagu1.o passes in-distribution only; a real Indian test set does not exist yet.*
- **Bundled model** ships in the APK (in `core` resources now; move to `app/src/main/assets` once there
  are several). The app works offline forever with it.
- **Model updates (planned):** a static CDN hosts `model.tsv` + manifest (`name`, `features`, SHA-256,
  min app version, rollout %). The manifest is signed with an offline Ed25519 key; the app checks
  signature, hash and `features` version, keeps the previous model and rolls back if loading fails.
  Rollout stages: 1% → 10% → 50% → 100%. This needs one opt-in network permission, and **only
  downloads**: no message content is ever uploaded.
- **Per-language models** later (shared feature spec, one file per language group) if a single model
  cannot meet per-language gates.
- **Bigger model** (char-CNN → LiteRT INT8, plan week 7–8) slots in behind the same `TextAnalyzer`
  interface, and ships only if it beats this baseline on the real test set.

## 5. Privacy and security

- No INTERNET permission in the checking path. The share/select flow needs no permissions at all.
- Donation is a separate, explicit flow (`data/COLLECTION_PLAYBOOK.md`): on-device scrubbing
  (`clean.py` rules ported to Kotlin), a preview, then a second tap. Data minimisation per India's DPDP Act.
- Signed models only (when updates exist); release builds with R8; `allowBackup=false` (already set).
- Sensitive sensors (notification listener, call state, accessibility) are opt-in, explained, and
  revocable. Accessibility is used only where Play policy allows it for this purpose.

## 6. Backend (minimal, scales without per-check cost)

| Piece | Purpose | Scale property |
|---|---|---|
| Static CDN | Signed model files + manifest | Cached, pennies per million downloads |
| Donation intake | Receives already-scrubbed, consented messages; stores to a labelling queue | Low volume, write-only, EU/India region as required |
| Labelling tool | Two-annotator labelling, agreement stats | Internal |
| Training job | Re-runs `ml/` on new data, gates, exports | Batch, on demand |
| Opt-in metrics | Aggregate counters only (checks, verdict levels, model version); no text | Batched, sampled |

## 7. Testing and CI

- `data/tests`, `ml/tests` (pytest): cleaning, validation, importer, feature spec.
- `core` (Gradle): risk engine rules, `bench/` scenario replay, model parity, analyzers, latency.
- `app`: `assembleDebug` in CI. **Next:** instrumented share-intent test and on-phone latency benchmark.
- Release checklist: eval gates, parity, bench, probes, size budget, manual test on a 4 GB phone in
  airplane mode.

## 8. Known gaps (honest status)

- Real Indian legit messages and real Telugu scams: none yet; collection tooling is ready.
- Cross-source false alarms are high (15–44% on unseen sources); single-message chat scams look like chat.
- Not yet run on a physical phone; phone latency and memory unmeasured.
- UI is a placeholder until the branded interface is built from the landing page.
