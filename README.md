# Bhavya AI

Bhavya AI is an Android starter project for a personal voice assistant.

## Current features
- Change and save a personal assistant display name (for example, Jarvis or Friday).
- Change and save a preferred wake phrase independently.
- Live preview of the selected assistant name and wake phrase.
- Speech input through Android's system speech-recognition activity.
- Spoken responses through Android Text-to-Speech.
- Microphone permission handling.
- First-launch download of the Vosk small English offline speech model into private app storage.
- ZIP path validation and native Vosk model-open validation before the model is marked ready.
- GitHub Actions workflow to build a debug APK and upload it as a workflow artifact.

## Model setup
- The first app launch downloads `vosk-model-small-en-us-0.15` from the official Vosk model host.
- An internet connection is required for the initial download. After validation, the model remains in the app's private files directory and can be used offline.
- The model is downloaded at runtime rather than bundled into the APK.
- This initial model is English. A Hindi model and language-selection flow have not been added yet.

## Important limitations
- The saved wake phrase is currently a preference and preview only. Always-on hotword detection is **not implemented**.
- Downloading and validating the model does not start microphone monitoring.
- Speech recognition through the current Speak button still uses Android's system recognition activity.
- No AI backend, calls, SMS, contacts, app-control commands, or background listening is implemented yet.
- A foreground microphone service and tested streaming audio pipeline must be added before claiming screen-off activation.
- The debug APK is not a signed Play Store release. Production signing needs a securely managed key.
- Android requires user approval for APK installation and updates.

## Build
Pushes to `main` trigger the GitHub Actions workflow. Download the `BhavyaAI-debug-apk` artifact from a successful run in the **Actions** tab.

- Application ID: `com.bhavya.ai`
- Minimum Android: Android 8.0 (API 26)
- Status: early implementation; test on a physical device before relying on it.
