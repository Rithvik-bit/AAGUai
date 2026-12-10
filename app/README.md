# app: Aagu Android app (v0.1 share-to-check)

Receives text two ways and shows it on screen:
- **Share** a message or link to Aagu (`ACTION_SEND`, `text/plain`)
- **Select** text anywhere, then "Check with Aagu" (`ACTION_PROCESS_TEXT`)

No permissions, no internet. `Checker` scores the text on a background thread with aagu1.o from `core` and shows the verdict and reasons (placeholder UI until the branded interface).

## Build and install on a test phone

Needs Android Studio (or the Android SDK command-line tools) and a phone with USB debugging on.

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # repo root; enables the :app module
gradle :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Done when: share a WhatsApp/SMS message to Aagu in airplane mode and it shows the text.

Status: `assembleDebug` builds (debug APK 1.18 MB, model included). Not yet run on a phone or emulator.
