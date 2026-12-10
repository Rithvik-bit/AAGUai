# bench: proof of what Aagu catches and what it wrongly flags

## Scenarios (`scenarios/*.csv`)

One file = one staged attack (or one normal day, for false-alarm checks).
`gradle :core:test` replays every file through `RiskEngine` and checks the final level.

```
# expect: HIGH
minute,type,source,score,subject,links,reasons
0,TEXT,shared,0.8,,http://sbi-kyc.co/x,Asks to update KYC urgently
3,URL,system,0.4,http://sbi-kyc.co/x,,Lookalike bank domain
```

- `expect`: final level after the last event: SAFE, CAUTION, HIGH or CRITICAL.
- `minute`: minutes from the start of the scenario.
- `type`: TEXT, URL, CALL, APP_INSTALL, APP_OPEN.
- `score`: what the analyzer would output (0–1). Until real models exist, write the score
  you expect; replace with model output from week 4.
- `links`, `reasons`: `|`-separated lists. No commas inside fields.

Target by week 10: 20 staged scenarios, at least 5 of them normal days (expect SAFE or CAUTION).

## Results

Record device tests (phone, Android version, latency p95, memory) in `results/` as they happen.
