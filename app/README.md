# app: Aagu Android app (v0.1 share-to-check)

Receives text two ways and shows it on screen:
- **Share** a message or link to Aagu (`ACTION_SEND`, `text/plain`)
- **Select** text anywhere, then "Check with Aagu" (`ACTION_PROCESS_TEXT`)

No permissions, no internet. The scam check plugs in once the baseline model exists (week 3–4).

## Build and install on a test phone

Needs Android Studio (or the Android SDK command-line tools) and a phone with USB debugging on.

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # repo root; enables the :app module
gradle :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Done when: share a WhatsApp/SMS message to Aagu in airplane mode and it shows the text.

Status: code written, not yet built or run (the cloud machine that wrote it had no Android SDK).
