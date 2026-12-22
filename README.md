# Takeout Exporter

**English** · [Français](README.fr.md)

Move your whole **Google Photos** library to **your** cloud, your NAS or your device — through Google Takeout exports, without ever filling up your phone or your computer.

One product, two apps:

| App | Platform | Where |
|-----|----------|-------|
| **Mobile** | Android | [`android/`](android/) |
| **Desktop** | macOS · Windows · Linux | [`desktop/`](desktop/) |

Independent project. Not affiliated with or endorsed by Google. "Google Photos" is a trademark of Google LLC.

<p align="center"><img src="android/docs/screenshots/onboarding.png" alt="Takeout Exporter onboarding (Android)" width="420"></p>

---

## No data is captured

The point of the project, and verifiable in the code of both apps:

- **No telemetry, no analytics, no tracker.** Nothing is sent to a project server — there is no project server.
- **Your password stays with Google.** The only Google page shown is the official sign-in screen. The app reads session cookies only; it never sees your password and does not automate the page.
- **Your photos pass through nobody.** The transfer goes straight from Google to the destination *you* configure. No full archive is kept: everything is streamed.
- **Nothing is deleted at Google.** The apps only read and copy. Your photos stay in Google Photos.
- **Your destination credentials** are stored encrypted, locally. Never in clear text, never in logs, never in this repo.

## Destinations

S3 · WebDAV · FTP · SFTP · SCP · kDrive (Infomaniak) · local folder.

## The two apps

### `android/` — mobile app
Jetpack Compose (Material 3), adaptive for phones and foldables, 30 languages. Four modules with the Google-dependent code isolated in one (`:google`); `:engine` and `:cloud` are pure JVM. See [`android/README.md`](android/README.md).

```bash
cd android && ./gradlew :app:assembleDebug && ./gradlew test
```

### `desktop/` — macOS / Windows / Linux app
Electron app. Sign-in runs in a dedicated, uncommandable Chromium window (your password never leaves Google); the app streams each Takeout part straight to your destinations. Packaged to DMG / EXE / AppImage / deb. See [`desktop/README.md`](desktop/README.md).

```bash
cd desktop && npm install && npm test
```

## Status

Both apps are under active development. Each sub-directory has its own `STATUS.md` / build notes.
