# Android TTS Reader (v1.1.0)

Android app for reading long-form text (novels/articles) aloud with the device Text-to-Speech engine.

## What It Does

- Imports text via `Share` / `Process Text` from Android apps (and Chrome fallback capture).
- Splits content into sentences and reads sentence-by-sentence.
- Reader Mode with centered context and highlighted active sentence.
- Floating reader controls: play, pause, stop, previous, next, settings.
- Persistent glossaries:
  - Global glossary (stable across books)
  - Local glossary (book/session-specific, easy to clear)
- Smart glossary replacement (isolated words only, case-insensitive).
- Sleep timer (15m / 30m / clear).
- Resume points by URL.
- Persistent settings:
  - Dark/light mode
  - Speech rate
  - Pitch

## Project Structure

- `app/src/main/java/com/terum/ttsreader/MainActivity.kt` - Main menu, reader mode UI, glossary UI, theme persistence.
- `app/src/main/java/com/terum/ttsreader/reader/ReaderSessionManager.kt` - Playback/session state and persistence for reader settings + resume points.
- `app/src/main/java/com/terum/ttsreader/tts/TtsEngine.kt` - Android TTS wrapper.
- `app/src/main/java/com/terum/ttsreader/accessibility/` - Accessibility capture pipeline.
- `app/src/main/java/com/terum/ttsreader/overlay/` - Overlay foreground service controls.

## Build

Prereqs:

- JDK 17
- Android SDK (compileSdk 34)
- Gradle (or add a wrapper)

Build debug APK:

```powershell
gradle :app:assembleDebug
```

Build and copy a share-ready APK name:

```powershell
gradle :app:presentableDebugApk
```

APK output:

`app/build/outputs/apk/debug/app-debug.apk`

Presentable APK output:

`app/build/outputs/apk/presentable/TTS-Reader-v1.1.0.apk`

## Install on Phone

1. Enable developer options + USB debugging.
2. Transfer/install `app-debug.apk` (or use `adb install -r`).
3. Open app and complete setup prompts if shown.

## Reader Workflow

1. In Chrome (or another app), highlight text and use `Share` / `Process Text` to this app.
2. Tap `Prepare` then `Enter Reader Mode`.
3. Use floating controls to read through sentences.
4. Adjust speech rate/pitch in Reader Mode `Settings`.

## Glossary Workflow

- Select text inside `Reader Text` box.
- Tap the floating `+` quick action.
- Choose `Local` or `Global` and provide replacement.
- Use `Glossary` menu to apply Global, Local, or both.

## Notes

- Setup card auto-hides when required setup is complete.
- Battery optimization is recommended, but no longer blocks setup completion.

## Version

Current launch version: **v1.1.0** (`versionCode = 3`).
