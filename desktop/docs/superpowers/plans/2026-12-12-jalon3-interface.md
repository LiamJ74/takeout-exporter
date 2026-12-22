# Jalon 3 — Interface Electron Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (inline) to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Une app Electron où l'utilisateur pilote tout depuis le front (assistant 5 écrans + dashboard Material 3) ; seule la fenêtre Google apparaît, pour la connexion et la saisie du mot de passe.

**Architecture:** Processus principal Electron = seul à parler à `src/main/google/` et `src/main/engine/`. Le rendu (Lit + `@material/web`, `sandbox`, `contextIsolation`, sans `nodeIntegration`) ne communique que par une **liste fermée** de commandes IPC validées, exposées via un `preload` par `contextBridge`. État (destinations, rangement, planning) en SQLite ; secrets rclone dans le trousseau via `safeStorage`. Le contrôleur de campagne traduit les évènements du moteur en état de progression poussé au rendu.

**Tech Stack:** Electron 45, TypeScript 7 ESM, Lit 3.3, `@material/web` 2.5, vitest + happy-dom pour les composants, `node:sqlite`, `safeStorage` (Electron).

**Spec:** `docs/superpowers/specs/2026-12-11-takeout-exporter-design.md`

## Global Constraints

- **IPC = liste fermée** de commandes validées (noms + schémas) ; tout message hors liste est rejeté. `contextIsolation: true`, `sandbox: true`, `nodeIntegration: false`. Le rendu n'accède jamais à Node ni à `src/main/google|engine` directement.
- Aucun nom ni logo Google dans l'app (règle n°2). La fenêtre Google reste le Chromium dédié séparé (règle n°6), amenée devant quand une action est requise.
- Jamais de mot de passe Google saisi dans le rendu (règle n°1).
- Secrets uniquement via `safeStorage`/trousseau, jamais dans SQLite, journaux ou état envoyé au rendu (règle n°7).
- FR + EN, accessible (rôles ARIA, focus visible, contraste), textes via i18n (pas de chaîne en dur dans les composants).
- TypeScript strict ESM. TDD pour la logique (IPC, état, i18n, contrôleur) ; les composants Lit testés en happy-dom. Commits anglais, `LiamJ74 <104723680+LiamJ74@users.noreply.github.com>` + `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`.

## Review Focus

- **Message IPC hors liste ou mal formé** : rejet propre, pas de crash ni d'exécution. → Task 2 teste un canal inconnu et des arguments invalides.
- **Fuite de secret vers le rendu** : l'état envoyé au rendu ne contient jamais d'identifiant/mot de passe de destination. → Task 3 teste que la sérialisation d'une destination masque le secret.
- **Destination injoignable au test** : le bouton « tester » renvoie un échec lisible sans bloquer l'UI. → Task 4 teste un `test` de destination en échec.
- **Progression incohérente** : photos envoyées ≤ total, états de la frise dans l'ordre, une ligne par destination. → Task 5 teste les transitions du contrôleur.
- **Langue** : une clé i18n manquante est visible (pas de `undefined` affiché). → Task 6 teste le repli de langue.

---

### Task 1 : Coquille Electron + preload sécurisé

**Files:**
- Create: `src/main/app.ts` (création fenêtre, chargement rendu), `src/preload/preload.ts` (`contextBridge`), `src/renderer/index.html`, `src/renderer/main.ts` (montage Lit), `electron.vite.config.ts` ou build tsx simple
- Test: `test/preload/bridge.test.ts`
- Modify: `package.json` (scripts `dev:app`, `main` pointant la coquille)

**Interfaces:**
- Produces: `window.takeout-exporter` (côté rendu) = objet figé exposant `invoke(channel, payload)` et `on(event, cb)`, et rien d'autre (pas de `require`, pas d'`ipcRenderer` brut).

- [ ] **Step 1: Test** — `bridge.test.ts` : l'API exposée par le preload n'expose que `invoke`/`on` (clés attendues), et `invoke` refuse un canal absent de la liste blanche (fonction `exposeApi(allowed)` testable sans Electron, en injectant un faux `ipcRenderer`).
- [ ] **Step 2: Lancer, vérifier l'échec.**
- [ ] **Step 3: Implémenter** `exposeApi` (liste blanche de canaux) et le câblage `app.ts` (`BrowserWindow` avec `sandbox`, `contextIsolation`, `preload`), `main.ts` monte un composant racine « Bonjour ».
- [ ] **Step 4: Vérifier le succès** (`npx vitest run test/preload`).
- [ ] **Step 5: Commit** — `feat(ui): secure Electron shell with contextBridge preload`.

---

### Task 2 : Routeur IPC à liste fermée (côté principal)

**Files:**
- Create: `src/main/ipc.ts`
- Test: `test/main/ipc.test.ts`

**Interfaces:**
- Produces: `createRouter(handlers: Record<Channel, (payload) => Promise<unknown>>, validators)` → `handle(channel, payload)` : rejette un canal inconnu (`"canal inconnu"`) et un payload invalide (`"arguments invalides"`) avant d'appeler le handler. `Channel` = union fermée (`"account/status"`, `"account/signin"`, `"destinations/list"`, `"destinations/save"`, `"destinations/test"`, `"campaign/start"`, `"campaign/pause"`, `"campaign/cancel"`, `"settings/get"`, `"settings/set"`).

- [ ] **Step 1: Test** — canal inconnu rejeté ; payload invalide rejeté ; canal valide appelle le bon handler et renvoie sa valeur.
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** `ipc.ts` (validation par petit schéma maison, pas de dépendance).
- [ ] **Step 4: Succès.**
- [ ] **Step 5: Commit** — `feat(ui): closed-list IPC router with payload validation`.

---

### Task 3 : Magasin de configuration + secrets au trousseau

**Files:**
- Create: `src/main/config.ts`
- Test: `test/main/config.test.ts`

**Interfaces:**
- Produces: `class Config` (SQLite) : `listDestinations()`, `saveDestination(d)`, `getSettings()`, `setSettings(s)`. `Destination = { name; kind: "local"|"sftp"|"webdav"|"s3"|…; fs; secretRef? }`. Le **secret** (mot de passe/clé) n'est pas en SQLite : il est chiffré par un `Secrets` injecté (abstraction de `safeStorage`) et seul `secretRef` est stocké. `publicDestination(d)` → vue sans secret, envoyée au rendu.

- [ ] **Step 1: Test** — `publicDestination` ne contient aucun secret ; un secret enregistré est récupérable via `Secrets` mais absent de la ligne SQLite ; `settings` (layout, langue, planning « tous les 2 mois ») persistent.
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** `config.ts` avec un `Secrets` à base de `safeStorage` (faux en test).
- [ ] **Step 4: Succès.**
- [ ] **Step 5: Commit** — `feat(ui): config store with keychain-backed secrets`.

---

### Task 4 : Contrôleur de campagne + test de destination

**Files:**
- Create: `src/main/controller.ts`
- Test: `test/main/controller.test.ts`

**Interfaces:**
- Consumes: moteur (`runCampaign`, `startRcd`, `rcloneSender`), `download.ts` (`listExports`, `fetchArchiveInfo`, `downloadPart`), `Config`.
- Produces:
  - `testDestination(rcd, dest): Promise<{ ok: boolean; message: string }>` (via rclone `operations/about`/`mkdir` ; échec lisible).
  - `class Campaign` : `start(opts)`, `pause()`, `cancel()`, et un flux d'état `onState(cb)` : `{ phase: "préparation"|"prêt"|"téléchargement"|"traitement"|"envoi"|"terminé"; sent; total?; perDest: Array<{name; sent; pending; state}> }`.

- [ ] **Step 1: Test** — `testDestination` renvoie `ok:false` + message sur une cible injoignable ; `Campaign` passe les phases dans l'ordre et agrège `perDest` à partir d'évènements moteur simulés (injection d'un faux moteur) ; `pause` arrête d'enchaîner les parts.
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** `controller.ts` (le moteur est injecté pour les tests ; en prod, les vrais modules).
- [ ] **Step 4: Succès.**
- [ ] **Step 5: Commit** — `feat(ui): campaign controller and destination test`.

---

### Task 5 : Câblage IPC ↔ contrôleur/config (handlers)

**Files:**
- Create: `src/main/handlers.ts`
- Test: `test/main/handlers.test.ts`
- Modify: `src/main/app.ts` (enregistrer le routeur + handlers sur `ipcMain`)

**Interfaces:**
- Consumes: `Config`, `Campaign`, `controller`, routeur (T2).
- Produces: `buildHandlers(deps)` → la table `{ channel: handler }` passée au routeur, avec les validateurs. Pousse l'état de campagne au rendu via `event "campaign/state"`.

- [ ] **Step 1: Test** — `destinations/save` persiste et renvoie la vue publique ; `destinations/test` relaie le résultat ; `campaign/start` démarre et émet des évènements d'état ; les secrets ne traversent jamais l'IPC.
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** `handlers.ts`.
- [ ] **Step 4: Succès.**
- [ ] **Step 5: Commit** — `feat(ui): IPC handlers wiring config and campaign`.

---

### Task 6 : i18n FR/EN

**Files:**
- Create: `src/renderer/i18n.ts`, `src/renderer/locales/fr.ts`, `src/renderer/locales/en.ts`
- Test: `test/renderer/i18n.test.ts`

**Interfaces:**
- Produces: `t(key, vars?)` ; langue par défaut = langue système, repli EN ; une clé absente renvoie la clé (jamais `undefined`) et est signalée en dev.

- [ ] **Step 1: Test** — `t` rend FR et EN ; interpolation `{n}` ; clé absente → la clé elle-même ; parité des clés entre `fr` et `en`.
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** `i18n.ts` + dictionnaires (clés de l'assistant et du dashboard).
- [ ] **Step 4: Succès.**
- [ ] **Step 5: Commit** — `feat(ui): FR/EN i18n with key fallback`.

---

### Task 7 : Assistant 5 écrans (composants Lit)

**Files:**
- Create: `src/renderer/wizard/` (`wizard.ts` + un composant par écran : `step-connect`, `step-what`, `step-destinations`, `step-organize`, `step-recap`)
- Test: `test/renderer/wizard.test.ts` (happy-dom)

**Interfaces:**
- Consumes: `window.takeout-exporter.invoke`, `t` (i18n).
- Produces: `<takeout-exporter-wizard>` : 5 écrans (connexion avec détection auto, quoi récupérer = Photos par défaut, destinations en grandes cartes + bouton tester, rangement année/année-mois/origine, récap + « Lancer »). Navigation suivant/précédent ; « Lancer » appelle `campaign/start`.

- [ ] **Step 1: Test** — le composant rend les 5 étapes ; « suivant » avance ; l'étape destinations affiche une carte par destination et déclenche `destinations/test` ; « Lancer » invoque `campaign/start` avec la config choisie (IPC simulé).
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** les composants (Lit + `@material/web`), textes via `t`.
- [ ] **Step 4: Succès.**
- [ ] **Step 5: Commit** — `feat(ui): 5-step setup wizard`.

---

### Task 8 : Dashboard Material 3

**Files:**
- Create: `src/renderer/dashboard/` (`dashboard.ts`, `export-card.ts`, `timeline.ts`)
- Test: `test/renderer/dashboard.test.ts`

**Interfaces:**
- Consumes: évènement `campaign/state` via `window.takeout-exporter.on`, `t`.
- Produces: `<takeout-exporter-dashboard>` : une carte par export avec frise d'état (préparation→terminé), %, vitesse, ETA, photos envoyées/total, une ligne par destination (dont « action requise » et « envoi en attente »), actions pause/reprendre/annuler/réessayer.

- [ ] **Step 1: Test** — rend une carte depuis un état poussé ; affiche l'étape courante de la frise ; une destination « en attente » est visible ; les boutons invoquent `campaign/pause|cancel`.
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** les composants.
- [ ] **Step 4: Succès.**
- [ ] **Step 5: Commit** — `feat(ui): Material 3 dashboard with live progress`.

---

### Task 9 : Intégration de l'app + options système + docs

**Files:**
- Create: `src/renderer/app-root.ts` (bascule assistant↔dashboard)
- Modify: `src/main/app.ts` (icône de zone de notification, notifications natives, empêcher la veille pendant les transferts, lancement au démarrage optionnel), `package.json`, `README.md`, `STATUS.md`, `CLAUDE.md`
- Test: `test/renderer/app-root.test.ts`

**Interfaces:**
- Produces: `<takeout-exporter-app-root>` : montre l'assistant au 1er lancement, le dashboard ensuite ; réagit à l'état de connexion.

- [ ] **Step 1: Test** — app-root montre l'assistant sans config, le dashboard quand une campagne existe.
- [ ] **Step 2: Échec.**
- [ ] **Step 3: Implémenter** app-root + options système côté principal (tray `Tray`, `Notification`, `powerSaveBlocker`, `app.setLoginItemSettings`).
- [ ] **Step 4: Succès** (`npx tsc && npx vitest run`).
- [ ] **Step 5: Commit** — `feat(ui): app root, tray, notifications, sleep blocker; docs`.

## Notes d'exécution

- Les composants Lit sont testés en happy-dom (rendu + évènements), pas dans une vraie fenêtre Electron ; la vérification visuelle est une étape manuelle de Liam (`npm run dev:app`).
- `@material/web` est en maintenance mais fonctionnel (décision de conception) ; si un composant manque, le remplacer par du HTML/CSS Material 3 maison plutôt qu'ajouter une dépendance.
- Packaging (dmg/nsis/appimage/deb), CI et mises à jour auto = jalon 4.
