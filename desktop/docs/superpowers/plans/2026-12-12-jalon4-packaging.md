# Jalon 4 — Packaging + CI Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (inline).

**Goal:** Produire des installateurs signables (dmg x64+arm64, NSIS, AppImage, deb), une CI qui teste à chaque push et publie les installateurs à chaque tag, et des mises à jour auto (prêtes mais inactives tant que le dépôt est privé).

**Architecture:** electron-builder empaquette le build `out/` + le Chromium dédié et rclone en `extraResources` (téléchargés et vérifiés au build, jamais committés). Le processus principal résout les binaires depuis `process.resourcesPath` une fois empaqueté, sinon depuis le dépôt. GitHub Actions : un job de test (toutes plateformes) et un job de release par OS déclenché par tag.

**Tech Stack:** electron-builder 26, electron-updater, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-11-takeout-exporter-design.md`

## Global Constraints

- Aucun binaire Chromium/rclone ni secret dans le dépôt (règle n°4) : `extraResources` les prend depuis `chromium/`/`rclone/` (git-ignorés) remplis par `fetch-chromium`/`fetch-rclone` au build.
- Signature/notarisation **optionnelles** : le build réussit sans certificat (non signé), prêtes si des secrets de signature sont fournis.
- Mises à jour auto codées mais inactives tant que le dépôt (ou un dépôt de releases) n'est pas public — décision de Liam.
- TDD pour la logique (résolution de chemin). Le reste (config, CI) est vérifié par `electron-vite build` + validité des YAML. Commits anglais, `LiamJ74 <104723680+LiamJ74@users.noreply.github.com>` + `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`.

## Review Focus

- **Binaire introuvable une fois empaqueté** : la résolution doit viser `process.resourcesPath` en prod, le dépôt en dev. → Task 1 teste les deux cas.
- **extraResources manquants** : le dmg doit contenir Chromium + rclone de la plateforme courante. → Task 2 : config + vérification du contenu de `out`/ressources.

---

### Task 1 : Résolution des ressources (dev vs empaqueté)

**Files:**
- Create: `src/main/resources.ts`
- Test: `test/main/resources.test.ts`
- Modify: `src/main/wiring.ts` (utiliser le résolveur)

**Interfaces:**
- Produces: `resourceRoot(opts: { packaged: boolean; resourcesPath: string; cwd: string }): string` → `resourcesPath` si empaqueté, sinon `cwd`. `chromiumRoot()`/`rcloneRoot()` l'appliquent avec `app.isPackaged`.

- [ ] **Step 1: Test** — `resourceRoot({packaged:true, resourcesPath:"/A", cwd:"/B"})` === "/A" ; `packaged:false` === "/B".
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** `resources.ts` ; `wiring.ts` passe `chromiumExecutable(plat, chromiumRoot())` et `rcloneExecutable(plat, rcloneRoot())`.
- [ ] **Step 4: Succès** + `npx tsc`.
- [ ] **Step 5: Commit** — `fix(packaging): resolve bundled binaries from resourcesPath when packaged`.

---

### Task 2 : Config electron-builder + scripts de build

**Files:**
- Create: `electron-builder.yml`, `build/entitlements.mac.plist`
- Modify: `package.json` (scripts `dist`, `dist:dir`, champ `build` si besoin, `author`, `description`)

**Interfaces:** cibles dmg (x64+arm64), nsis, AppImage, deb ; `extraResources` : `chromium/${platform}` et `rclone/${platform}` ; `appId` `fr.takeout-exporter.app`, `productName` `Takeout Exporter` ; `files` = `out/**`.

- [ ] **Step 1** — écrire `electron-builder.yml` (cibles, extraResources, mac/win/linux, publish GitHub).
- [ ] **Step 2** — `entitlements.mac.plist` minimal (JIT/réseau) ; signature conditionnée à la présence d'un certificat.
- [ ] **Step 3** — scripts : `dist` = `electron-vite build && electron-builder`, `dist:dir` = build non empaqueté (répertoire) pour vérif rapide.
- [ ] **Step 4** — vérifier : `electron-vite build` OK ; `npx electron-builder --dir` (empaquetage répertoire, sans installateur) produit l'app avec `resources/chromium` et `resources/rclone` présents (après `fetch-chromium`/`fetch-rclone`).
- [ ] **Step 5: Commit** — `feat(packaging): electron-builder config for dmg/nsis/appimage/deb with bundled binaries`.

---

### Task 3 : Mises à jour auto (electron-updater)

**Files:**
- Create: `src/main/updater.ts`
- Test: `test/main/updater.test.ts`
- Modify: `src/main/app.ts` (appel au démarrage, en production uniquement)

**Interfaces:** `setupUpdater(opts: { enabled: boolean; check: () => void }): void` — n'appelle `check()` que si `enabled` (faux tant que le dépôt est privé / en dev). La vraie vérification (`autoUpdater.checkForUpdatesAndNotify`) est injectée.

- [ ] **Step 1: Test** — `setupUpdater({enabled:false, check})` n'appelle pas `check` ; `enabled:true` l'appelle.
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** `updater.ts` ; `app.ts` : `setupUpdater({ enabled: app.isPackaged && UPDATES_ENABLED, check: () => autoUpdater.checkForUpdatesAndNotify() })`. `UPDATES_ENABLED=false` (constante documentée).
- [ ] **Step 4: Succès** + `npx tsc`.
- [ ] **Step 5: Commit** — `feat(packaging): auto-update scaffolding (inactive until repo public)`.

---

### Task 4 : GitHub Actions (CI + release)

**Files:**
- Create: `.github/workflows/ci.yml`, `.github/workflows/release.yml`

**Interfaces:**
- `ci.yml` : sur push/PR, matrice ubuntu/macos/windows → `npm ci`, `npm run typecheck`, `npm test`.
- `release.yml` : sur tag `v*`, par OS → `npm ci`, `npm run fetch-chromium`/`fetch-rclone` (plateforme de l'OS), `npm run dist`, upload des installateurs en GitHub Release (brouillon).

- [ ] **Step 1** — écrire `ci.yml` (matrice, cache npm).
- [ ] **Step 2** — écrire `release.yml` (tags, `GH_TOKEN`, artefacts).
- [ ] **Step 3** — vérifier la validité YAML (parse) et la cohérence des commandes avec `package.json`.
- [ ] **Step 4: Commit** — `ci: test on push, build installers on tag`.

---

### Task 5 : README utilisateur + captures + STATUS/CLAUDE

**Files:**
- Modify: `README.md` (installation par OS, premier lancement, emplacements de captures), `STATUS.md`, `CLAUDE.md`
- Create: `docs/captures/README.md` (où Liam dépose les captures)

- [ ] **Step 1** — README : section grand public (installer le bon fichier par OS, premier lancement, « refaire tous les 2 mois »), emplacements `docs/captures/*` à remplir par Liam (je ne peux pas produire de vraies captures).
- [ ] **Step 2** — STATUS : jalon 4 fait ; limites (captures à ajouter, signature à configurer, mises à jour auto inactives). CLAUDE : commandes `dist`.
- [ ] **Step 3: Commit** — `docs: user install guide, screenshots placeholders, status`.

## Notes d'exécution

- Je ne peux ni produire de vrais installateurs signés ni prendre de captures d'écran ici : la production des `.dmg/.exe/...` se fait en CI (sur tag) ou par Liam en local (`npm run dist`), et les captures sont déposées par Liam. Je vérifie la config, le build `out/`, un empaquetage `--dir`, et la validité des workflows.
- La signature macOS/Windows s'active en fournissant les secrets de certificat à la CI ; sans eux, les installateurs ne sont pas signés (l'utilisateur devra autoriser l'app au 1er lancement).
