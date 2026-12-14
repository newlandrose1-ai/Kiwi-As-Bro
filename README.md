# Kiwi Voice Pad

A compact native Android voice dictation utility built for New Zealand English (`Kotlin`, `Jetpack Compose`, `Material 3`, `Min SDK 26`, `Target SDK 35`), paired with a lightweight Express + Gemini transcription proxy so API keys stay strictly on the server.

## Architecture Overview

- **Android App (`/android`)**:
  - **Widget (`ChurWidget`)**: Jetpack Glance 1×1 / 2×1 home-screen widget labeled **Chur** that launches directly into the compact dictation card.
  - **Audio Pipeline (`audio/`)**: Mono 16 kHz PCM capture (`PcmAudioRecorder`) with a 5-minute cap, 80 Hz rumble high-pass filtering, adaptive background-noise/silence/short-clip rejection, silence trimming, and `-1 dBFS` gain normalisation (`AudioPreprocessor`).
  - **Transcription & Offline Queue (`transcription/`)**: `TranscriptionEngine` interface implemented by `GeminiTranscriptionEngine`, backed by a persistent local retry queue (`PendingTranscriptionQueue`) and `ConnectivityManager` monitor (`NetworkConnectivityObserver`) that automatically transcribes queued recordings when connectivity returns.
  - **NZ Language Layer (`glossary/`, `assets/nz_glossary.json`)**: Two-stage `CorrectionEngine` applying the built-in New Zealand glossary (towns, regions, iwi/hapū, Māori loanwords with macrons, government terms, brands) followed by the user's personal dictionary (`DataStore`), with Southland/Otago postvocalic `/r/` preservation.
  - **History & Drafts (`data/local/`, `data/LanguagePreferencesStore.kt`)**: Room database keeping the last 50 transcripts locally and DataStore preserving the active draft across closes.
  - **Debug-only Accuracy Lab (`evaluation/`)**: Gated behind `BuildConfig.ENABLE_ACCURACY_LAB` (disabled in `release`) for side-by-side raw vs corrected comparison, independent per-subgroup WER (`General NZ`, `Southland/Otago`, `Māori Content`, `Noisy Audio`, `Older Speakers`), worst words, substitution patterns, and CSV export.

- **Transcription Server (`/server.ts`, `/server/transcribe.ts`)**:
  - `POST /api/transcribe` (12 MB upload limit, 45s timeout) reads `GEMINI_API_KEY` from the server environment and calls `gemini-3.5-transcribe` with strict New Zealand English transcription instructions.
  - `GET /api/health` reports server availability and whether `GEMINI_API_KEY` is configured.

## Privacy & Security

- **API keys exist only on the server**: No Gemini API key or secret is embedded in `/android`.
- **Ephemeral server audio**: Audio is sent only while dictating, processed in memory for transcription, and never stored on the server. Local WAV files are deleted immediately after successful transcription (or kept locally in app-private storage only while queued for retry).
- **No accounts, no cloud sync, no analytics**: Transcripts, history, glossary overrides, and personal dictionary entries remain on the device.

## Environment Variables

Configure these on the server host (see `.env.example`):

| Variable | Required | Default | Description |
| --- | --- | --- | --- |
| `GEMINI_API_KEY` | Yes | — | Server-side Gemini API key (never shipped in Android APK) |
| `PORT` | No | `3000` | Port the Express transcription server listens on |
| `APP_URL` | No | — | Public server URL if hosted remotely |

Optional Gradle property for Android (`/android/gradle.properties` or `-P`):

| Property | Default | Description |
| --- | --- | --- |
| `KIWI_TRANSCRIPTION_BASE_URL` | `http://10.0.2.2:3000` | Server base URL reachable from the Android emulator or physical device (e.g., `http://192.168.1.50:3000` or your HTTPS URL) |

## Setup & Running Locally

### 1. Start the Transcription Server

```bash
npm install
export GEMINI_API_KEY="your_server_api_key"
npm run dev
```

Verify the server is running:

```bash
curl http://localhost:3000/api/health
```

### 2. Build & Run the Android App

1. Open `/android` in **Android Studio** (JDK 17, Android SDK 35).
2. If testing on a physical device on the same LAN, pass your computer's local IP:
   ```bash
   cd android
   ./gradlew assembleDebug -PKIWI_TRANSCRIPTION_BASE_URL="http://<YOUR_LAN_IP>:3000"
   ```
   On the Android Emulator, the default `http://10.0.2.2:3000` connects directly to your host machine's port `3000`.
3. Install and run the `debug` build on an emulator or device running Android 8.0+ (API 26+).

### Release Build Flags

In `android/app/build.gradle.kts`:
- `debug` sets `ENABLE_ACCURACY_LAB = true` and `ENABLE_DEBUG_PLAYBACK = true`.
- `release` sets `ENABLE_ACCURACY_LAB = false` and `ENABLE_DEBUG_PLAYBACK = false` with R8 minification enabled, stripping debug playback, low-confidence simulation, correction debug logs, and Accuracy Lab from release builds.

Build a release APK/AAB:

```bash
cd android
./gradlew assembleRelease
```

## Test Instructions

### Unit Tests (JVM)

```bash
cd android
./gradlew testDebugUnitTest
```

Covers:
- `CorrectionEngineTest` — NZ glossary + personal dictionary ordering, word boundaries, macrons, and Southland/Otago NURSE `/r/` preservation.
- `WerCalculatorTest` — DP word alignment, macron sensitivity, independent subgroup WER, worst words, substitution patterns, and CSV escaping.
- `AudioPreprocessorTest` — empty audio, `<0.5s` clips, pure silence, stationary background noise rejection, and speech trimming/normalisation.

### End-to-End Manual Verification

1. Place the **Chur** widget on the Android home screen and tap it — confirm the dictation card opens ready to record.
2. Tap the mic button for the first time — confirm the **first-run microphone & privacy explanation** appears before the OS permission prompt.
3. Grant permission, record a New Zealand sentence (e.g. mentioning *Ōtautahi*, *Ngāi Tahu*, or *whānau*), and stop — confirm preprocessing/transcribing progress states appear, the transcript populates, and the local audio clip is deleted.
4. Disable Wi-Fi/mobile data, record another sentence, confirm it queues locally for retry, then re-enable connectivity and confirm the retry queue automatically transcribes the clip when the network returns.
5. Tap an uncertain/underlined word (or double-tap any word), apply a replacement with **Always replace this**, copy the transcript (confirm toast + haptic), clear it (confirm 5s Undo works), and reopen an older entry from **History**.
6. Open **Settings** and verify the **Privacy** statement, toggle dark theme and large system font size (`200%`) to verify layout wrapping and contrast, and verify TalkBack announces all interactive controls.
