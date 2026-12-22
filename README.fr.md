# Takeout Exporter

[English](README.md) · **Français**

Déplacez toute votre photothèque **Google Photos** vers **votre** cloud, votre NAS ou votre appareil — via l'export Google Takeout, sans jamais remplir votre téléphone ni votre ordinateur.

Un produit, deux apps :

| App | Plateforme | Où |
|-----|------------|-----|
| **Mobile** | Android | [`android/`](android/) |
| **Bureau** | macOS · Windows · Linux | [`desktop/`](desktop/) |

Projet indépendant. Non affilié à Google, ni approuvé par Google. « Google Photos » est une marque de Google LLC.

<p align="center"><img src="android/docs/screenshots/onboarding.png" alt="Écran d'accueil de Takeout Exporter (Android)" width="420"></p>

---

## On ne capture aucune donnée

Le cœur du projet, et c'est vérifiable dans le code des deux apps :

- **Aucune télémétrie, aucun analytics, aucun mouchard.** Rien n'est envoyé à un serveur du projet — il n'y a pas de serveur du projet.
- **Votre mot de passe reste chez Google.** La seule page Google affichée est l'écran de connexion officiel. L'app lit uniquement les cookies de session ; elle ne voit jamais votre mot de passe et n'automatise pas la page.
- **Vos photos ne transitent par personne.** Le transfert va directement de Google vers la destination que *vous* configurez. Aucune archive complète n'est conservée : tout est streamé.
- **Rien n'est supprimé chez Google.** Les apps ne font que lire et copier. Vos photos restent dans Google Photos.
- **Vos identifiants de destination** sont stockés chiffrés, en local. Jamais en clair, jamais dans les logs, jamais dans ce dépôt.

## Destinations

S3 · WebDAV · FTP · SFTP · SCP · kDrive (Infomaniak) · dossier local.

## Les deux apps

### `android/` — app mobile
Jetpack Compose (Material 3), adaptée téléphones et pliables, 30 langues. Quatre modules avec le code dépendant de Google isolé dans un seul (`:google`) ; `:engine` et `:cloud` sont du JVM pur. Voir [`android/README.fr.md`](android/README.fr.md).

```bash
cd android && ./gradlew :app:assembleDebug && ./gradlew test
```

### `desktop/` — app macOS / Windows / Linux
App Electron. La connexion se fait dans une fenêtre Chromium dédiée et non pilotable (votre mot de passe ne quitte jamais Google) ; l'app envoie chaque partie de l'export directement vers vos destinations. Packagée en DMG / EXE / AppImage / deb. Voir [`desktop/README.md`](desktop/README.md).

```bash
cd desktop && npm install && npm test
```

## Statut

Les deux apps sont en développement actif. Chaque sous-dossier a son propre `STATUS.md` / ses notes de build.
