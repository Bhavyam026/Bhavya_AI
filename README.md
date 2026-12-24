# Bhavya AI

Bhavya AI is an Android starter project for a personal voice assistant.

## Current features
- Change and save a personal assistant display name (for example, Jarvis or Friday).
- Change and save a preferred wake phrase independently.
- Live preview of the selected assistant name and wake phrase.
- Speech input through Android's system speech-recognition activity.
- Spoken responses through Android Text-to-Speech using the saved assistant name.
- Microphone permission handling.
- GitHub Actions workflow to build a debug APK and upload it as a workflow artifact.

## Important limitations
- The saved wake phrase is currently a preference and preview only. Always-on hotword detection is **not implemented**.
- Changing the phrase in settings does not yet make the phone listen for that phrase in the background.
- Speech recognition depends on recognition services available on the Android device.
- No AI backend, calls, SMS, contacts, app-control commands, or background listening is implemented yet.
- A foreground microphone service and a real wake-word engine must be added and tested before claiming screen-off activation.
- The debug APK is not a signed Play Store release. Production signing needs a securely managed key.
- Android requires user approval for APK installation and updates.

## Build
Pushes to `main` trigger the GitHub Actions workflow. Download the `BhavyaAI-debug-apk` artifact from a successful run in the **Actions** tab.

- Application ID: `com.bhavya.ai`
- Minimum Android: Android 8.0 (API 26)
- Status: early starter implementation; test on a physical device before relying on it.
