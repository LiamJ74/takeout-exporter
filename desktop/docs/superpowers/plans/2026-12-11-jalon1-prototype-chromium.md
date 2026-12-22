# Jalon 1 — Socle du dépôt + prototype Chromium — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Lancer un Chromium dédié (hors Electron) dans lequel Liam se connecte lui-même à son compte, avec détection automatique de la connexion, navigation bloquée hors domaines Google nécessaires, et s'arrêter pour son test.

**Architecture:** Un script Node télécharge et vérifie un build Chromium officiel fixé. Le module `src/main/google/` (seul endroit qui connaît Google) lance ce Chromium en processus séparé (`--app`, profil dédié, port CDP aléatoire), s'y branche avec `playwright-core` `connectOverCDP`, bloque les requêtes hors liste via `context.route` (qui passe par le domaine CDP `Fetch`) et détecte la connexion par les cookies de session. Un script de prototype enchaîne le tout ; Electron arrive au jalon 3.

**Tech Stack:** Node 24, TypeScript, `playwright-core`, `vitest`, `tsx`.

**Spec:** `docs/superpowers/specs/2026-12-11-takeout-exporter-design.md`

## Global Constraints

- Ne jamais saisir ni stocker un mot de passe Google ; l'utilisateur se connecte lui-même.
- Aucun nom ni logo Google dans l'app (les URLs Google dans le code du module `google/` sont permises).
- Tout le code dépendant des pages Google dans `src/main/google/` uniquement.
- Aucun secret ni binaire Chromium dans le dépôt (`chromium/` dans `.gitignore`).
- Chromium : builds officiels `chromium-browser-snapshots` (licence BSD, pas de marque Google), **révision 1769402** pour `Mac`, `Mac_Arm`, `Win_x64`, `Linux_x64`. Chrome for Testing écarté : son binaire `chrome` relève des CGU de Chrome, pas de BSD.
- Flags obligatoires : `--user-data-dir=<profil>`, `--remote-debugging-port=<aléatoire>`, `--remote-debugging-address=127.0.0.1`, `--no-first-run`, `--no-default-browser-check`, `--disable-sync`, `--disable-extensions`, `--app=<url>`. Jamais `--enable-automation`.
- Gestionnaire de mots de passe coupé par les préférences du profil (`credentials_enable_service: false`, `profile.password_manager_enabled: false`).
- Commits : auteur `LiamJ74 <104723680+LiamJ74@users.noreply.github.com>`, messages en anglais, ligne `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

- Port CDP déjà pris ou Chromium qui meurt au lancement → erreur claire, pas d'attente infinie (`launchBrowser` rejette après 20 s).
- Profil verrouillé par une instance précédente (`SingletonLock`) → réutiliser n'est pas possible : on tue l'ancienne instance avant de relancer ; test via `closeBrowser` idempotent.
- Sous-domaines piégés (`accounts.google.com.evil.io`, `evil.io/?accounts.google.com`) → bloqués ; test dans Task 2.
- Archive Chromium corrompue ou modifiée → hash différent → le script échoue sans extraire ; test dans Task 1.
- L'utilisateur ferme la fenêtre avant de se connecter → le prototype s'arrête proprement avec un message, sans rester bloqué.

---

### Task 1: Socle du dépôt + récupération vérifiée de Chromium

**Files:**
- Create: `package.json`, `tsconfig.json`, `.gitignore`, `CLAUDE.md`, `STATUS.md`, `README.md`
- Create: `scripts/fetch-chromium.mjs`, `scripts/chromium.lock.json`
- Test: `test/fetch-chromium.test.ts`

**Interfaces:**
- Produces: `npm run fetch-chromium [-- --platform <Mac|Mac_Arm|Win_x64|Linux_x64>] [-- --update-lock]` → extrait dans `chromium/<platform>/` ; exporte `verifySha256(file: string, expected: string): Promise<void>` (rejette `Error("sha256 mismatch")`) et `chromiumExecutable(platform: string, root = "chromium"): string`.
- Chemins exécutables : `Mac*` → `chrome-mac/Chromium.app/Contents/MacOS/Chromium` ; `Win_x64` → `chrome-win/chrome.exe` ; `Linux_x64` → `chrome-linux/chrome`.

- [ ] **Step 1:** `package.json` (`"name": "takeout-exporter"`, `"private": true`, `"type": "module"`, scripts `test: vitest run`, `fetch-chromium: node scripts/fetch-chromium.mjs`, `proto: tsx scripts/proto-login.ts`), devDeps `typescript vitest tsx @types/node`, dep `playwright-core`. `.gitignore` : `node_modules/ chromium/ proto-out/ dist/`. `npm install`.
- [ ] **Step 2: test qui échoue** — `test/fetch-chromium.test.ts` : `verifySha256` d'un fichier temporaire « abc » avec `ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad` résout ; avec un hash faux rejette `/sha256 mismatch/` ; `chromiumExecutable("Mac_Arm")` se termine par `Chromium.app/Contents/MacOS/Chromium`.
- [ ] **Step 3:** `npm test` → FAIL (module absent).
- [ ] **Step 4:** Implémenter `scripts/fetch-chromium.mjs` : URL `https://storage.googleapis.com/chromium-browser-snapshots/<platform>/<rev>/chrome-<mac|win|linux>.zip` ; téléchargement dans un fichier temporaire, `verifySha256` contre `chromium.lock.json` (`{ "revision": 1769402, "sha256": { "<platform>": "<hex>" } }`), puis extraction (`unzip` sur macOS/Linux — `ditto -x -k` sur macOS pour garder les liens symboliques du bundle — `tar -xf` sur Windows). `--update-lock` écrit le hash au lieu de vérifier. Plateforme par défaut = machine courante.
- [ ] **Step 5:** `npm run fetch-chromium -- --update-lock` pour chacune des 4 plateformes (remplit le lock), puis `npm run fetch-chromium` → vérifie et extrait `Mac_Arm` ; `npm test` → PASS.
- [ ] **Step 6:** `CLAUDE.md` (contexte, architecture prévue, commandes, conventions, règles absolues de Global Constraints), `STATUS.md` (fait / en cours / à faire / problèmes / décisions, dont choix Chromium BSD et dépôt privé), `README.md` (FR, utilisateur non technique en premier — « en construction » pour l'instant — puis section développeur).
- [ ] **Step 7:** `gh repo create LiamJ74/takeout-exporter --private --source . --push` après le commit `chore: bootstrap repo, pinned Chromium fetch`.

### Task 2: Liste des domaines autorisés

**Files:**
- Create: `src/main/google/allowlist.ts`
- Test: `test/google/allowlist.test.ts`

**Interfaces:**
- Produces: `isAllowedUrl(url: string): boolean`.

- [ ] **Step 1: test qui échoue** — autorisés : `https://accounts.google.com/v3/signin`, `https://takeout.google.com/`, `https://myaccount.google.com/`, `https://ssl.gstatic.com/x.js`, `https://www.gstatic.com/x`, `https://fonts.gstatic.com/x`, `https://lh3.googleusercontent.com/a`, `https://takeout-download.usercontent.google.com/download/x`, `https://apis.google.com/js`, `https://play.google.com/log`, `https://www.google.com/recaptcha/api2/anchor`, `https://accounts.youtube.com/accounts/SetSID`, `data:text/plain,x`, `blob:https://takeout.google.com/x`, `about:blank`. Refusés : `https://evil.io/?u=accounts.google.com`, `https://accounts.google.com.evil.io/`, `http://accounts.google.com/` (pas https), `https://www.youtube.com/`, `https://example.com/`, `chrome://settings`, `file:///etc/passwd`.
- [ ] **Step 2:** `npx vitest run test/google/allowlist.test.ts` → FAIL.
- [ ] **Step 3:** Implémenter avec `new URL()` et comparaison exacte d'hôte ou suffixe `.<domaine>` sur la liste : hôtes exacts `accounts.google.com`, `takeout.google.com`, `myaccount.google.com`, `apis.google.com`, `play.google.com`, `www.google.com` (chemins `/recaptcha/` et `/accounts/` seulement), `accounts.youtube.com` ; suffixes `gstatic.com`, `googleusercontent.com`, `usercontent.google.com`. URL invalide → `false`.
- [ ] **Step 4:** → PASS. Commit `feat: navigation allowlist for the sign-in browser`.

### Task 3: Lancement du Chromium dédié + garde + détection de connexion

**Files:**
- Create: `src/main/google/browser.ts`
- Test: `test/google/browser.test.ts`

**Interfaces:**
- Consumes: `isAllowedUrl` (Task 2), `chromiumExecutable` (Task 1).
- Produces:
  - `chromiumArgs(opts: { userDataDir: string; port: number; url: string }): string[]`
  - `launchBrowser(opts: { executable: string; userDataDir: string; url: string }): Promise<TakeoutBrowser>` où `TakeoutBrowser = { port: number; browser: import("playwright-core").Browser; context: BrowserContext; blocked: string[]; close(): Promise<void> }` — écrit les préférences anti-mots de passe dans `<userDataDir>/Default/Preferences` si absent, choisit un port libre (serveur `net` sur port 0 puis fermé), attend `http://127.0.0.1:<port>/json/version` (rejette après 20 s ou si le processus sort), `chromium.connectOverCDP`, installe `context.route("**/*")` : `isAllowedUrl` → `continue`, sinon `abort("blockedbyclient")` et push dans `blocked`. `close()` idempotent (ferme la connexion puis tue le processus).
  - `isSignedIn(context: BrowserContext): Promise<boolean>` — vrai si un cookie `SID` ou `__Secure-1PSID` existe pour `https://accounts.google.com`.
  - `waitForSignIn(gb: TakeoutBrowser, { timeoutMs }): Promise<"signed-in" | "closed" | "timeout">` — sondage toutes les 2 s ; `"closed"` si le navigateur se déconnecte.
  - `TAKEOUT_URL = "https://takeout.google.com/"`, `SIGNIN_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Ftakeout.google.com%2F"`.

- [ ] **Step 1: tests qui échouent** — `chromiumArgs` contient exactement les flags de Global Constraints, contient `--app=<url>`, ne contient jamais `--enable-automation`. Test d'intégration (sauté si `chromium/` absent) : `launchBrowser` sur `data:text/html,ok` (profil temporaire) puis `page.goto("https://example.com/")` rejette et `blocked` contient `https://example.com/` ; `navigator.webdriver` vaut `false` ; `close()` deux fois ne lève pas.
- [ ] **Step 2:** `npx vitest run test/google/browser.test.ts` → FAIL.
- [ ] **Step 3:** Implémenter `browser.ts` comme décrit dans Interfaces.
- [ ] **Step 4:** → PASS. Commit `feat: dedicated sign-in browser over CDP with navigation guard`.

### Task 4: Prototype de connexion + arrêt pour test par Liam

**Files:**
- Create: `scripts/proto-login.ts`
- Modify: `STATUS.md`

**Interfaces:**
- Consumes: `launchBrowser`, `waitForSignIn`, `SIGNIN_URL`, `TAKEOUT_URL` (Task 3), `chromiumExecutable` (Task 1).

- [ ] **Step 1:** `scripts/proto-login.ts` : profil `~/Library/Application Support/Takeout Exporter-proto/profile` (`app.getPath` n'existe pas encore : `os.homedir()` + chemin par OS), lance sur `SIGNIN_URL`, affiche « Connectez-vous dans la fenêtre qui vient de s'ouvrir… », `waitForSignIn` (10 min). `"signed-in"` → va sur `TAKEOUT_URL`, attend `networkidle`, enregistre `proto-out/takeout.png` + `proto-out/takeout.html`, affiche « Connecté ✔ » et la liste `blocked`. `"closed"`/`"timeout"` → message clair + capture de la dernière page si possible. Toujours `close()`.
- [ ] **Step 2:** `npm run proto` lancé par Claude ; vérifier que la fenêtre s'ouvre sans barre d'adresse sur la page de connexion. **Arrêt : Liam se connecte.** Relever le résultat (connexion OK, ou message de blocage de Google + capture).
- [ ] **Step 3:** Si blocage : documenter le message exact dans `STATUS.md` et proposer une alternative à Liam avant de continuer. Sinon : `STATUS.md` → jalon 1 fait. Commit `feat: sign-in prototype` + push.
