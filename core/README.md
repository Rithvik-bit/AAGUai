# core: aagu-core Kotlin library

Pure Kotlin (no Android dependency), so it tests on any JVM and can ship later as an SDK.

- `ScamEvent`: the one record every sensor emits. Adds `subject` and `links` to the plan's record so chain steps link by content, not just timing.
- `RiskEngine`: rolling 30-minute timeline; Caution / High / Critical chain rules; score = max event score + 0.2 per linked step, capped at 1.0.
- `Assessment.actions`: what the app may offer. The engine never deletes, uninstalls or reports on its own.

```bash
gradle :core:test   # unit tests + replays every bench/scenarios file
```

- `text/TextFeatures`: Kotlin port of `ml/features.py` (feature spec v2).
- `text/TextModel`: loads `aagu1o.model.tsv` (bundled resource, 0.88 MB), refuses other feature versions.
- `text/Analyzers`: `TextAnalyzer` (message -> TEXT event with links and reason codes), `UrlAnalyzer` (rule-based URL event).
- `TextModelTest`: parity with Python (probes committed; 3,000 corpus rows when `data/raw/parity_corpus.tsv` exists), engine chain, latency.

Regenerate the model and fixtures after training: `python -I ml/export_mobile.py ml/models/aagu1.o/model.json`.
Architecture: `docs/ARCHITECTURE.md`.
