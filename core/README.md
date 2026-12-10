# core: aagu-core Kotlin library

Pure Kotlin (no Android dependency), so it tests on any JVM and can ship later as an SDK.

- `ScamEvent`: the one record every sensor emits. Adds `subject` and `links` to the plan's record so chain steps link by content, not just timing.
- `RiskEngine`: rolling 30-minute timeline; Caution / High / Critical chain rules; score = max event score + 0.2 per linked step, capped at 1.0.
- `Assessment.actions`: what the app may offer. The engine never deletes, uninstalls or reports on its own.

```bash
gradle :core:test   # unit tests + replays every bench/scenarios file
```

Next: text and URL analyzers that load the exported baseline weights from `ml/`.
