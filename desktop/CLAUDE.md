# Takeout Exporter

App de bureau (macOS, Windows, Linux) qui récupère les photos d'un utilisateur via Takeout, sur son propre compte, et les envoie **en direct** vers ses destinations (disque, disque externe, NAS, WebDAV, cloud), sans stocker l'archive.

- Conception : `docs/superpowers/specs/2026-12-11-takeout-exporter-design.md`
- Plans : `docs/superpowers/plans/`
- État du projet : `STATUS.md` (à lire en premier en reprenant une session, à mettre à jour à la fin de chaque étape)

## Règles absolues

1. **Ne jamais saisir ni stocker un mot de passe Google.** L'utilisateur se connecte lui-même dans le Chromium dédié.
2. **Aucun nom ni logo Google dans l'app** (textes, icônes, nom de produit). Seuls les URLs/sélecteurs du module `src/main/google/` peuvent mentionner Google.
3. **Tout le code qui dépend des pages Google vit dans `src/main/google/`**, et nulle part ailleurs.
4. **Aucun secret ni binaire Chromium dans le dépôt.** `chromium/` est ignoré ; les secrets vont dans le trousseau de l'OS.
5. Rien n'est supprimé (même nos fichiers temporaires) tant qu'une destination a échoué. On ne supprime jamais rien chez Google.
6. Jamais `--enable-automation`, jamais de connexion dans une BrowserWindow Electron.
7. **Tout doit être sécurisé** (exigence de Liam) :
   - aucun port de pilotage : Chromium est commandé par canal privé (`--remote-debugging-pipe`) ;
   - la **connexion** se fait dans un Chromium **sans aucun canal** (`signin.ts`) : Google refuse un navigateur piloté, et on ne contourne pas ;
   - l'interface n'envoie jamais rien directement à Chromium : elle passe par l'IPC Electron vers le processus principal, seul à parler à `src/main/google/` ;
   - IPC : liste fermée de commandes validées, `contextIsolation`, `sandbox`, pas de `nodeIntegration` dans le rendu ;
   - services locaux (rclone rcd) liés à 127.0.0.1 avec authentification aléatoire par session ;
   - secrets uniquement dans le trousseau de l'OS ; jamais dans les journaux, captures ou SQLite ;
   - pas de contournement des protections de Google (pas de masquage de `navigator.webdriver`).

## Architecture (cible)

- `scripts/fetch-chromium.mjs` : télécharge le Chromium officiel (chromium-browser-snapshots, BSD) à la révision fixée dans `scripts/chromium.lock.json`, vérifie le SHA-256, extrait dans `chromium/<Mac|Mac_Arm|Win_x64|Linux_x64>/`.
- `src/main/google/` : seul module qui connaît Google.
  - `allowlist.ts` : domaines autorisés dans le navigateur dédié.
  - `browser.ts` : lance Chromium en processus séparé (profil dédié 0700, `--app`, canal privé `--remote-debugging-pipe` via `playwright-core` `launchPersistentContext` avec `ignoreDefaultArgs: true`), bloque la navigation hors liste (requêtes, WebSocket, service workers), referme les fenêtres ouvertes hors flux, ferme un Chromium orphelin avant relance, détecte la connexion par les cookies.
  - `signin.ts` : fenêtre de connexion sans aucun pilotage ; connexion détectée par les noms de cookies (copie de la base du profil) ; puis on relance avec `browser.ts` pour Takeout.
  - `download.ts` : lit la liste des exports et des parts (cookies), télécharge chaque part via la fenêtre connectée, enchaîne la campagne (`runCampaign`).
- `src/main/engine/` : moteur sans aucune dépendance Google (reçoit des chemins de `.tgz`).
  - `reader.ts` : lecture en flux (parts gzip indépendantes → tar continu), effacement d'une part dès qu'elle est lue.
  - `metadata.ts` : appariement photo↔JSON, date/GPS (GPS 0,0 ignoré), date déduite du nom en dernier recours.
  - `exif.ts` : restauration date/GPS (exiftool, uniquement si absents). `organize.ts` : rangement année / année-mois / origine.
  - `store.ts` : état SQLite + anti-doublon (SHA-256 par destination, jamais d'écrasement).
  - `rclone.ts` : envoi par rclone `rcd` sur 127.0.0.1 authentifié. `pipeline.ts` : chaîne complète, destinations « en attente » sur échec, rien supprimé tant qu'une destination a échoué.
- `src/preload/` : pont `contextBridge` à liste fermée (`bridge.ts`). `src/main/ipc.ts` + `handlers.ts` + `register-ipc.ts` : routeur IPC validé. `src/main/config.ts` : config SQLite + secrets safeStorage. `src/main/controller.ts` : contrôleur de campagne. `src/main/wiring.ts` : câblage réel (connexion, campagne). `src/main/app.ts` : fenêtre + options système.
- `src/renderer/` : UI Lit (HTML+CSS Material 3 maison), `i18n.ts` + `locales/`, `wizard/`, `dashboard/`, `app-root.ts`.
- À venir : packaging electron-builder (dmg/nsis/appimage/deb), CI, mises à jour auto — jalon 4.

## Commandes

```bash
npm install
npm run fetch-chromium            # Chromium de la machine courante (vérifié)
npm run fetch-chromium -- --platform Win_x64
npm run fetch-chromium -- --platform Mac --update-lock   # seulement en changeant de révision
npm run fetch-rclone              # binaire rclone vérifié (jalon 2)
npm test                          # vitest
npm run proto                     # prototype de connexion (jalon 1)
npm run engine -- [dossier]       # dev : connexion → export Photos → envoi en flux vers un dossier (jalon 2)
npm run dev:app                   # lance l'app Electron (jalon 3)
npm run build:app                 # build electron-vite
npm run dist                      # installateurs (electron-builder, jalon 4)
```

## Conventions

- TypeScript strict, ESM. Tests vitest dans `test/` (miroir de `src/`). TDD.
- Code et commentaires : commentaires en français, identifiants en anglais. Messages de commit en anglais.
- Commits : `LiamJ74 <104723680+LiamJ74@users.noreply.github.com>`, avec `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Push à chaque étape importante.
- Pas d'abstraction spéculative ; une simplification délibérée porte un commentaire `ponytail:` avec sa limite.
