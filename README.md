# Aagu AI

**Stop before you pay.** Aagu (ఆగు) means "stop" in Telugu. On-phone scam defence that
spots a scam as it unfolds and helps the user stop before money or data is lost.
Telugu and code-mixed users first. No backend in v1: everything runs on the phone.

## Layout

| Folder  | What lives there | Status |
|---------|------------------|--------|
| `data/` | Labelling guide, dataset schema, PII cleaner, validator | Week 1 ready |
| `ml/`   | Training, evaluation, export (baseline TF-IDF + LR first) | Week 3 |
| `core/` | `aagu-core` Kotlin library: `ScamEvent`, risk engine | Skeleton + tested risk engine |
| `app/`  | Android app: share-to-check, warning screens | Share target skeleton |
| `bench/`| Staged scam scenarios and results | Scenario format + 4 seed scenarios |

## Architecture

```
Sensors -> Event bus -> Analyzers -> Risk engine -> Actions
(Android)  (ScamEvent)  (models +    (30-min        (user
                         rules)       timeline)      consents)
```

The engine never deletes, uninstalls or reports by itself. No accessibility service.

## Quick start

```bash
# data tools (Python 3.10+)
pip install pytest
python data/clean.py data/raw/inbox.csv data/messages.csv   # scrub PII
python data/validate.py data/messages.csv                   # check schema
pytest data/tests

# core library (JDK 17+, Gradle 8+)
gradle :core:test
```

The Android app needs the Android SDK; see `app/README.md`.

## Start-this-week checklist (plan v1.0)

- [x] Create the repository with the layout above
- [x] Write a one-page labelling guide (`data/LABELLING_GUIDE.md`)
- [ ] Collect the first 100 messages, half legitimate (`data/messages_template.csv`)
- [~] Empty Android app that receives shared text (`app/`, code written, not yet run on a phone)
