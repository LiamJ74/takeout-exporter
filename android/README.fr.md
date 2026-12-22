# Takeout Exporter

[English](README.md) · **Français**

Déplacez toute votre photothèque **Google Photos** vers **votre** cloud, votre NAS ou votre appareil — via l'export Google Takeout, sans jamais remplir votre téléphone.

Application Android indépendante. Non affiliée à Google, ni approuvée par Google. « Google Photos » est une marque de Google LLC.

<p align="center"><img src="docs/screenshots/onboarding.png" alt="Écran d'accueil de Takeout Exporter" width="420"></p>

---

## On ne capture aucune donnée

C'est le cœur du projet, et c'est vérifiable dans le code :

- **Aucune télémétrie, aucun analytics, aucun mouchard.** Pas de Firebase, Crashlytics, Sentry ni `google-services`. Rien n'est envoyé à un serveur du projet — il n'y a pas de serveur du projet.
- **Votre mot de passe reste chez Google.** La seule page Google affichée est l'écran de connexion officiel, dans une WebView. L'app lit uniquement les cookies de session ; elle ne voit jamais votre mot de passe et n'automatise pas la page.
- **Vos photos ne transitent par personne.** Le transfert va directement de Google vers la destination que *vous* configurez (votre cloud, votre NAS). Aucune archive complète n'est stockée sur le téléphone : tout est streamé.
- **Rien n'est supprimé chez Google.** L'app ne fait que lire et copier. Vos photos restent dans Google Photos.
- **Vos identifiants de destination** sont chiffrés localement (Android Keystore / EncryptedSharedPreferences). Jamais en clair, jamais dans les logs, jamais dans le dépôt.
- **HTTPS uniquement**, et le minimum de permissions : `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE(_DATA_SYNC)`, `POST_NOTIFICATIONS`.

## Destinations

S3 · WebDAV · FTP · SFTP · SCP · kDrive (Infomaniak) · dossier de l'appareil.

## Fonctionnement

1. Connexion à votre compte Google (écran officiel, cookies seulement).
2. L'app demande à Google de préparer un export Takeout de vos photos.
3. Dès qu'il est prêt, chaque partie est téléchargée et renvoyée vers vos destinations, rangée par année.
4. Transfert en Wi-Fi par défaut, en arrière-plan, qui reprend seul après une coupure ou un redémarrage.

## Architecture

Quatre modules, le code dépendant de Google isolé dans un seul.

| Module | Rôle | Android ? |
|--------|------|-----------|
| `:google` | Protocole Takeout (URLs, parsing, payloads). **Tout le code Google vit ici.** | Non — JVM pure |
| `:engine` | Pipeline de transfert (découpe, flux, reprise, tri par année). | Non — JVM pure |
| `:cloud` | Backends de destination (S3, WebDAV, FTP, SFTP, SCP, kDrive, local). | Non — JVM pure |
| `:app` | UI Compose (Material 3), WebView de connexion, service de transfert, stockage chiffré. | Oui |

## Langues

30 langues, réglables dans l'app (⚙️ → Langue) : fr, en, es, pt, pt-BR, de, it, nl, ru, uk, pl, cs, ro, hu, el, tr, sv, da, nb, fi, ar, he, hi, th, vi, id, ja, ko, zh-CN, zh-TW.

## Build

```bash
./gradlew :app:assembleDebug   # APK de debug
./gradlew test                 # tests JVM (engine, google, cloud, parité des traductions)
```

Compose BOM 2025.06.00 · minSdk 31 · targetSdk 36.

## Statut

En cours de développement (`versionName 0.1.0`). Voir [`app/BRINGUP.md`](app/BRINGUP.md) pour la mise en route sur appareil et les points à recapturer on-device.
