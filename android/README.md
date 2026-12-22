# Takeout Exporter

**English** · [Français](README.fr.md)

Move your whole **Google Photos** library to **your** cloud, your NAS or your device — through Google Takeout exports, without ever filling up your phone.

Independent Android app. Not affiliated with or endorsed by Google. "Google Photos" is a trademark of Google LLC.

<p align="center"><img src="docs/screenshots/onboarding.png" alt="Takeout Exporter onboarding screen" width="420"></p>

---

## No data is captured

This is the point of the project, and it is verifiable in the code:

- **No telemetry, no analytics, no tracker.** No Firebase, Crashlytics, Sentry or `google-services`. Nothing is sent to a project server — there is no project server.
- **Your password stays with Google.** The only Google page shown is the official sign-in screen, in a WebView. The app only reads the session cookies; it never sees your password and does not automate the page.
- **Your photos pass through nobody.** The transfer goes straight from Google to the destination *you* configure (your cloud, your NAS). No full archive is stored on the phone: everything is streamed.
- **Nothing is deleted at Google.** The app only reads and copies. Your photos stay in Google Photos.
- **Your destination credentials** are encrypted locally (Android Keystore / EncryptedSharedPreferences). Never in clear text, never in logs, never in the repo.
- **HTTPS only**, and the minimum of permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE(_DATA_SYNC)`, `POST_NOTIFICATIONS`.

## Destinations

S3 · WebDAV · FTP · SFTP · SCP · kDrive (Infomaniak) · device folder.

## How it works

1. Sign in to your Google account (official screen, cookies only).
2. The app asks Google to prepare a Takeout export of your photos.
3. As soon as it is ready, each part is downloaded and sent to your destinations, sorted by year.
4. Transfers run over Wi-Fi by default, in the background, and resume on their own after a drop or a restart.

## Architecture

Four modules, with the Google-dependent code isolated in a single one.

| Module | Role | Android? |
|--------|------|----------|
| `:google` | Takeout protocol (URLs, parsing, payloads). **All Google code lives here.** | No — pure JVM |
| `:engine` | Transfer pipeline (chunking, streaming, resume, sort by year). | No — pure JVM |
| `:cloud` | Destination backends (S3, WebDAV, FTP, SFTP, SCP, kDrive, local). | No — pure JVM |
| `:app` | Compose UI (Material 3), sign-in WebView, transfer service, encrypted storage. | Yes |

## Languages

30 languages, switchable in-app (⚙️ → Language): fr, en, es, pt, pt-BR, de, it, nl, ru, uk, pl, cs, ro, hu, el, tr, sv, da, nb, fi, ar, he, hi, th, vi, id, ja, ko, zh-CN, zh-TW.

## Build

```bash
./gradlew :app:assembleDebug   # debug APK
./gradlew test                 # JVM tests (engine, google, cloud, translation parity)
```

Compose BOM 2025.06.00 · minSdk 31 · targetSdk 36.

## Status

Under development (`versionName 0.1.0`). See [`app/BRINGUP.md`](app/BRINGUP.md) for on-device bring-up and the items to re-capture on device.
