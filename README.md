# Bhavya AI

Bhavya AI is an Android starter project for a personal voice assistant.

## Current features
- Editable assistant name and preferred wake phrase.
- Speech input through Android's system speech-recognition activity.
- Spoken responses through Android Text-to-Speech.
- Microphone permission handling.
- GitHub Actions workflow to build a debug APK and upload it as a workflow artifact.

## Limitations
- The saved wake phrase is a preference only; always-on hotword detection is not implemented.
- Speech recognition depends on services available on the Android device.
- No AI backend, calls, SMS, contacts, or background listening is implemented yet.
- The debug APK is not a signed Play Store release. Production signing needs a securely managed key.
- Android requires user approval for APK installation and updates.

## Build
Pushes to `main` trigger the GitHub Actions workflow. Download the `BhavyaAI-debug-apk` artifact from a successful run in the **Actions** tab.

- Application ID: `com.bhavya.ai`
- Minimum Android: Android 8.0 (API 26)
- Status: starter implementation; test on a physical device before relying on it.
