# Aagu AI: privacy policy and data handling

Draft, written from the code on 2026-12-12. Not reviewed by a lawyer. For device makers and their users.

## The short version

- Aagu checks messages and callers **on the phone**. The app has no internet permission, so it cannot upload them.
- No account, no sign-in, no ads, no analytics, no crash reporting.
- Aagu does not save your message text or callers' numbers to storage.
- Auto-check and caller check are off until you turn them on in Android's own settings. You can turn them off there.
- To delete everything Aagu keeps: Settings › Apps › Aagu AI › Storage › Clear storage, or uninstall.

Contact: [add contact email before sending this to anyone]

## What Aagu reads, and why

| You turn on | Aagu receives | Why |
|---|---|---|
| Nothing (share, select, paste) | The text you give it | To check it |
| Auto-check (notification access) | Android gives it **every** notification. It reads the text and sender name only for the messaging apps you left switched on; for others it notes only that a notification arrived | To warn about scam messages |
| Caller check (caller ID & spam role) | Numbers calling or called that are not in your contacts, as Android supplies them. Never audio | To warn about risky incoming callers. It never blocks a call; it can silence one if you turn that on |

## What is kept

### On storage (private to the app; each value is overwritten, so there is no history)

| File | Values |
|---|---|
| `auto_check` preferences | paused on/off; which apps are switched off; whether the alert permission was asked; times of the last notification, last message, last check, last hidden and last readable text; the last messaging app's package name; the last risk band |
| `call_check` preferences | silence on/off; time and risk band of the last screened call |

`allowBackup="false"` turns off cloud backup. Not verified: whether a phone-to-phone transfer on Android 12+ still
copies these preferences on some phones. They hold no message text or numbers.

### In memory only (gone when Android ends the app's process)

| What | How long |
|---|---|
| Risk timeline: event type, time, score, reasons, links found in a message | 30 minutes; dropped when the next event arrives |
| Duplicate filter: hashes of message text | Up to 256 entries |
| Alert cooldown: app name plus sender name | Up to 256 entries |
| Text you pasted or shared, while the check screen is open | Until the screen is closed |

### Held by Android, not by Aagu

- A High-risk alert carries the message text inside the notification, so tapping it can show the check. Android
  holds it while the alert exists. The alert itself shows the sender and app name, and hides them on the lock screen.
- If you turn on Android's notification history, Android keeps Aagu's alerts there.
- On Android 13 and later Aagu asks Android not to put its main screen's picture in the Recents list. On older
  versions the picture may show a message you were checking.

Release builds write no logs about checks. Debug builds log app package names, risk bands, sender type and error
names, never message text or numbers.

## For device makers

### Permissions and system roles

| Item | Why |
|---|---|
| `POST_NOTIFICATIONS` | Show scam alerts |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Ask the user once to let auto-check keep running |
| Notification listener service | Auto-check |
| Call screening service | Caller check |

No `INTERNET`, contacts, SMS, call log, location, storage, microphone or camera permission.

### Check it yourself

```
aapt2 dump permissions app-debug.apk
```

lists exactly the two `uses-permission` lines above. CI fails the build if `INTERNET` appears. If a later version
needs the network (model updates, link checking), this policy changes first and the feature is opt-in.

### If Aagu is built into the phone

A preinstalled system app could be granted notification access and background running by the maker, and could be
exempted from Android 15's hiding of sensitive notification text. That changes what the user is asked, so the
maker's own privacy notice and consent flow would need to cover it. Not verified on any maker's build.

### Where the model's training data came from

The bundled model `aagu1.o` was trained on public datasets. **It is not yet cleared for commercial use.** Licence
terms are as stated on each dataset's page; see `data/SOURCES.md`.

| Source | Stated licence | Open question |
|---|---|---|
| UCI SMS Spam Collection | CC BY 4.0 | None known; attribution needed |
| bolewara/hinglish-scam-text-dataset | CC BY 4.0 | None known; attribution needed |
| mobile-scam-analysis/mms-characterization | CC BY 4.0 (repo) | Text comes from Reddit posts; Reddit's terms not verified |
| Ridham115/indian-scam-sms-synthetic-audited | CC BY 4.0 | LLM-written; model providers' output terms apply |
| ArnabSaha1996/indiascam-9 | CC BY 4.0 | LLM-written; model providers' output terms apply |
| anmolshrivastav/scam-ham-india | Apache-2.0 (card) | Upstream sources not named or verified |
| anmolshrivastav/scam_ham_india_14_languages | MIT (card) | Generated data; how it was made is not stated |

A commercially clean model means retraining on cleared sources only, and measuring again.
