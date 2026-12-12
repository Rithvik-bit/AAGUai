# Aagu AI architecture (v0.2, 2026-12-11)

On-device scam detection for Android in India. **Messages are checked on the phone; nothing leaves it**
unless the user donates a message on purpose. Everything below is sized for budget phones (Android 8+,
4 GB RAM) and for millions of installs without a per-check server cost.

```
 ┌──────────────────────────── Android app (app/) ────────────────────────────┐
 │  Sensors (each opt-in)            Checker (one worker thread)   UI         │
 │  • Share / "Check with Aagu"  ─┐                                            │
 │  • Notification listener       ├─► TextAnalyzer ─┐                          │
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
| `app/` | Kotlin, Android (minSdk 26, no INTERNET permission) | Sensors, `Checker` worker, UI | Branded UI, share-to-check and notification auto-check **built**; run on an Android 15 emulator, not yet on a phone |
| `ml/` | Python (numpy/scipy) | Corpus, training, evaluation, export | Built |
| `data/` | Python | Cleaning, validation, donor import, labelling rules | Built |
| `bench/` | CSV scenarios | Chain-level regression tests replayed by `core` tests | Built |

## 2. On-device pipeline

1. **Sensor** gets text (share sheet, text-selection menu, or the notification listener) or a URL.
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

### 2a. Auto-check (notification listener)

- `AaguNotificationListener` reads new notifications from messaging apps the user turned on
  (`AutoCheckSettings.SUPPORTED`: SMS apps, WhatsApp, Telegram, Truecaller, Gmail, Signal and others).
- `NotificationText.pick` (core) takes the newest MessagingStyle message, else big text, else text.
- `AlertPolicy` (core): each text scored once per 30 min (apps re-post the same notification),
  alerts only on the HIGH band, at most one alert per conversation per 30 min. Bounded memory, nothing saved.
- HIGH → `Alerts.postHigh`: heads-up notification, private on the lock screen; tapping opens the result screen.
- Setup screen: alerts permission, notification access (with the Android 13+ "restricted settings"
  hint for sideloaded installs), master pause switch, per-app switches.
- **Android 15 hidden text.** Google's notification assistant can mark message notifications as
  sensitive; third-party listeners then get the system placeholder instead of the text. Aagu
  recognises the placeholder (looked up from framework resources, so it matches the phone's language),
  never scores it, and switches the home card and setup screen to "Android is hiding message text".
  On the Android 15 emulator **every** SMS was hidden while the assistant was on; with it off, the full
  flow worked (scam SMS → HIGH alert → result screen). Behaviour on real phones (Pixel, Samsung,
  Xiaomi, Realme) is unverified.

### 2a-i. Guided setup ("Turn on protection")

- One button walks through every grant in order: alerts (runtime dialog) → notification access
  (Settings screen; Android allows no dialog for it) → battery exemption (one-tap system dialog,
  `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) → caller check (role dialog, optional). Done steps are skipped;
  each step is tried once per run, so a refusal moves on instead of looping.
- Home shows "On" only when alerts, access and battery are all granted; otherwise it names the gap.
- Samsung and Xiaomi cards open their own background-limit screens (not public APIs; untested on real phones).
- Play policy: the battery-exemption permission is allowed only for apps whose core function needs it;
  approval for Aagu is not certain. Fallback opens the battery settings list.
- Verified on the Android 15 emulator, including deny → next step → cancel → guide stops.

**Medium on wording alone.** Below the alert threshold, wording scoring 70% of it or more shows Medium with a
stated reason, but only for 8 or more words or when there is a link, number or amount; short chats such as "call
me urgently" score near the threshold and are shown as Low. Measured 2026-12-12: about 3.5% of genuine messages
in the held-out split still get this Medium (4.6% are warned in total, against 95.2% of scams). Raising the cut to
0.45 would remove most of that but miss 4-8 points more scams; training on real genuine messages is the better fix.

### 2a-ii. Trusted senders (certified messages)

- `core/sender/SenderCheck` reads the sender (notification title) as a TRAI header: optional two-letter
  prefix, 3-11 character header, suffix -P promotional / -S service / -T transactional / -G government
  (suffix rule in force since 6 May 2025, per the sources in `data/SOURCES.md`). Numbers written as
  "(981) 234-5678" or "+91 98123-45678" count as mobile numbers; saved contact names count as unknown.
- `core/.../trusted_senders.tsv` is the entity table: header, entity, status, official domains. **There is
  no official public list of sender IDs** (searched 2026-12-11), so rows carry a status: `confirmed`
  (checked on the sender's own page or tool), `listed` (community list only: Axis, SBI internet banking,
  HDFC), `unconfirmed` (loaded, grants nothing). Upgrade rows after confirming with each bank.
- A trusted sender (known entity, -T / -S / -G / no suffix; **never -P**) lowers a wording-only verdict to
  Low **only if** every link is its own domain (or .bank.in / government) and no mobile number or
  throwaway domain is involved. Otherwise the verdict stays and the reason says "sender looks official, but
  the link is not that sender's own site". Bank talk from a personal mobile number gets Medium.
- Python mirror `ml/trust.py` and a shared fixture (`trust_cases.tsv`) keep both sides identical;
  `ml/real_eval.py` measures accuracy with the sender layer included.
- Verified on the Android 15 emulator: overdue-payment SMS from `VM-HDFCBK-S` -> Low; same wording from a
  mobile number -> High; `VM-HDFCBK-T` with a phishing link -> High; `VM-HDFCBK-P` -> High.
- Not verified: whether each Messages app shows the raw header as the notification title on real phones.

### 2b. Caller check (call screening role, Android 10+)

- The user grants Android's caller-screening role (`RoleManager.ROLE_CALL_SCREENING`); no runtime permission.
  Android then calls `AaguCallScreeningService` only for numbers **not in contacts**. Aagu sees the number,
  never the audio (ordinary apps cannot record calls since Android 10).
- `core/call/CallerCheck` judges the number alone:
  foreign (+ code other than +91) or hidden → HIGH; unknown Indian mobile → MEDIUM;
  1600 series (TRAI's bank/finance service series), 140 series (telemarketing), 1800/1860, short codes → LOW.
- HIGH → heads-up warning on channel `alerts_calls` (number never shown on the lock screen). Optional switch
  silences the ringer for HIGH calls. Aagu never rejects or blocks a call; the call stays in the call log.
- Every screened call becomes a `CALL` event in the shared `RiskEngine` timeline, so
  "risky call → risky app install" can become a HIGH chain once install detection exists.
- Stored: last screened time and band only. Debug log: kind and band only, never the number.
- Verified on the Android 15 emulator: +92 call → HIGH alert, silenced when the switch is on;
  1600 number → LOW; unknown Indian mobile → MEDIUM, no alert.
- Limits: while the phone rings, the call's own heads-up covers Aagu's warning; the user sees it in the
  shade or after the call. Showing it over the call screen needs "display over other apps" (later).
  Spoofed numbers look local. Xiaomi and other OEM phones are untested.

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
- Auto-check may be blind on Android 15+ phones that hide sensitive notification text (seen on the
  emulator). Needs a real-phone test; share-to-check is the fallback.
- Notifications show only a preview of long messages, so auto-check sees partial text.
- Screen text is English only; Telugu strings need a native speaker. Fonts are system fonts.
