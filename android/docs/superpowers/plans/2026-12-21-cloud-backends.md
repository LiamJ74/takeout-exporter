# Module `cloud/` (backends de destination) — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Porter les backends de destination (S3/B2, WebDAV, FTP/FTPS, SFTP/SCP) depuis **Rafale Android** (`CloudCore.kt`, pur-JVM, déjà testé) et **kDrive** depuis galet (`kdrive.ts`) vers un module Kotlin/JVM `:cloud`, et les exposer au moteur via un adaptateur `engine.Destination`.

**Architecture :** `:cloud` est un `java-library` pur (comme `:engine`/`:google`), package `com.liam.takeout.cloud`, dépendant de `:engine` (pour l'interface `Destination`). Les backends sont un **port fidèle** de Rafale `CloudCore.kt` (tested en prod), élagué de ce qui est propre au gestionnaire de téléchargements Rafale (modes auto, catégories). Un adaptateur `CloudDestination` relie un `Backend` à l'interface `engine.Destination` du pipeline. **Hors de ce module (→ `:app`)** : la destination **locale** (SAF/`DocumentFile`, Android), la persistance **Room** du `SentStore`, et la validation **réseau réelle** (serveurs/identifiants).

**Tech Stack :** Kotlin 2.2.0 (JVM), Gradle 8.13, JDK 21, JUnit 5.11.3 + `kotlin.test`. Deps runtime : `commons-net:commons-net:3.11.1` (FTP/FTPS), `com.github.mwiede:jsch:0.2.20` (SFTP/SCP, **via dépôt JitPack**). S3 signé maison (HMAC/SHA-256, pas de SDK AWS). kDrive via `HttpURLConnection`. Pas d'AGP.

**Spec :** `docs/superpowers/specs/2026-12-16-takeout-exporter-android-design.md` (§ Modules `cloud/`, § Détails techniques fixés : kDrive). Références de portage : `~/src/rafale-android/app/src/main/java/com/liam/rafale/CloudCore.kt` + son test `CloudTest.kt` ; `~/src/galet/src/main/engine/kdrive.ts`.

## Global Constraints

- **Module pur `:cloud`**, package `com.liam.takeout.cloud`, `java-library`. **Aucun import Android** (`android.*`/`androidx.*`). Dépend de `:engine` uniquement pour `com.liam.takeout.engine.Destination`.
- **Port fidèle** de Rafale `CloudCore.kt` : conserver la logique de signature, d'URL, d'upload, de reprise (`Resume`) et la taxonomie d'erreurs (`Reason`/`CloudException`) **telles quelles**. Élaguer uniquement ce qui est propre à Rafale (champs `Storage.mode`, `autoCategories`, `deleteLocal`, `accepts()`, dépendance à `Category`) — Takeout envoie toujours toutes les photos.
- **Interface moteur** : `engine.Destination { val name; fun exists(relPath): Boolean; fun send(relPath, source: InputStream, size: Long) }`. L'adaptateur `CloudDestination` l'implémente ; `send` **déverse le flux dans un fichier temporaire** puis appelle `Backend.upload(File,…)` (les backends Rafale sont File-based), et **supprime le temp en `finally`**.
- **Règle 5 (rien supprimé sur échec)** : gérée par le moteur (`runPipeline`), pas ici. Un `send` qui échoue lève, le moteur met la destination « en attente ». Ne jamais supprimer le fichier temporaire de l'adaptateur avant la fin de l'upload, mais le supprimer après (succès **ou** échec de CE send — c'est le temp de l'adaptateur, distinct des temps de parts du moteur).
- **Secrets** : jamais journalisés (jeton kDrive, mot de passe, clé secrète S3). Repris de Rafale/galet qui respectent déjà ça.
- **Tests d'intégration réseau** : portés mais **gated** (`assumeTrue(System.getenv("TE_IT") == "1")`), donc **skippés** dans cet environnement (pas de serveurs). La validation réelle se fait via les serveurs locaux (comme Rafale) et au bring-up `:app`. Seuls les tests **unitaires sans serveur** (vecteurs SigV4, `key()`, forme d'URL, kDrive contre un faux `HttpServer` JDK) doivent passer ici.
- Commits : identité `LiamJ74 <104723680+...>`, trailer `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`.

## Review Focus

- **Signature SigV4 exacte** : une signature fausse = tout envoi S3/B2 refusé. → test des **vecteurs officiels AWS** (port de `CloudTest.sigV4OfficialVectors`), `sign` ET `presign`. (Task 3)
- **Construction de clé/chemin** : S3/WebDAV relatifs vs FTP/SSH gardant un dossier absolu ; encodage d'URL (`a b/été+.zip`). → port de `CloudTest.keys` + `s3VirtualHostLinkShape`. (Task 2, 4)
- **`exists()` par backend** (nouveau, requis par le moteur, absent de Rafale) : doit distinguer « existe » / « n'existe pas » / « erreur » sans confondre un 404 attendu avec une panne. → tests unitaires (kDrive contre faux serveur : lookup 404 → false) + gated pour les autres. (Task 4-7)
- **kDrive : petit upload vs session par morceaux** au seuil, `conflict=version`, cache de dossiers, 401→auth, session expirée→retry une fois. → tests contre un faux `HttpServer` JDK (port de la logique de test galet `GALET_KDRIVE_API`). (Task 7)
- **Adaptateur `send` : fuite de fichier temporaire** : le temp doit être supprimé en `finally` (succès comme échec), et le flux entièrement déversé avant l'upload. → test avec un `Backend` factice (succès ET exception) asserte qu'aucun temp ne subsiste. (Task 8)
- **Pas d'import Android** dans tout `:cloud`. → vérifié en revue.

---

### Task 1: Scaffold `:cloud` + dépôt JitPack

**Files:** Modify `settings.gradle.kts` (`include(":cloud")`) et le `dependencyResolutionManagement`/repositories racine (ajouter `maven("https://jitpack.io")` à côté de `mavenCentral()` — requis par `com.github.mwiede:jsch`). Create `cloud/build.gradle.kts`, `cloud/src/main/kotlin/com/liam/takeout/cloud/.gitkeep`. Test `cloud/src/test/kotlin/com/liam/takeout/cloud/SmokeTest.kt`.

**Interfaces:** Produces : module `:cloud` compilable (`./gradlew :cloud:test`), dépend de `project(":engine")`, `commons-net:commons-net:3.11.1`, `com.github.mwiede:jsch:0.2.20`.

- [ ] Step 1 — `cloud/build.gradle.kts` : `java-library` + Kotlin JVM (copier `:engine`), ajouter `implementation(project(":engine"))`, les deux deps réseau, `testImplementation(kotlin("test"))` + JUnit 5.11.3, JDK 21.
- [ ] Step 2 — ajouter le dépôt JitPack là où les repositories sont déclarés (settings `dependencyResolutionManagement` ou build racine) sans retirer `mavenCentral()`.
- [ ] Step 3 — SmokeTest trivial.
- [ ] Step 4 — `./gradlew :cloud:test` → PASS (prouve que jsch/commons-net se résolvent). Commit.

Ruling attendu (ledger) : JitPack ajouté pour `com.github.mwiede:jsch` ; `:cloud` pur-JVM ; local (SAF) + Room + validation réseau réelle reportés à `:app`. Coût si faux : résolution de dép échoue → visible immédiatement.

### Task 2: `Storage` (élagué) + `Kind` + `Reason`/`CloudException` + `Resume`

**Files:** Create `cloud/src/main/kotlin/com/liam/takeout/cloud/Model.kt`. Test `cloud/src/test/kotlin/com/liam/takeout/cloud/KeyTest.kt`.

**Interfaces (portés de CloudCore.kt, élagués):**
- `enum class Kind(val title: String, val defaultPort: Int) { ... val usesHost: Boolean ... }` (garder S3/WEBDAV/FTP/SFTP/SCP).
- `data class Storage(...)` SANS `mode`/`autoCategories`/`deleteLocal` ni `accepts()`/`Category`. Garder `id,name,kind,endpoint,region,bucket,accessKey,pathStyle,url,host,port,tls,user,folder,hostKey` + `displayName` + `fun key(fileName): String`.
- `enum class Reason`, `class CloudException(reason, code, detail)`, `class Resume(...)` — portés verbatim.

- [ ] Step 1 — tests (RED) : port de `CloudTest.keys` (`Storage(folder="/a b/").key("f.zip")=="a b/f.zip"` ; SFTP absolu ; FTP `/` ; etc.). Lire `CloudCore.kt:33-100` pour les valeurs exactes.
- [ ] Step 2 — FAIL. Step 3 — implémenter. Step 4 — PASS. Step 5 — Commit.

### Task 3: `SigV4` (signature S3) + vecteurs AWS

**Files:** Create `cloud/src/main/kotlin/com/liam/takeout/cloud/SigV4.kt`. Test `SigV4Test.kt`.

**Interfaces:** `class SigV4(accessKey, secret, region, service="s3")` avec `sign(method,url,headers,payload,date): Map<String,String>`, `presign(url,method,expires,date): String`, et companion `encode`/`encodePath`/`hex`/`sha256Hex`. Port verbatim de `CloudCore.kt:121-200`.

- [ ] Step 1 — tests (RED) : port exact de `CloudTest.sigV4OfficialVectors` (vecteurs AWS officiels, `sign` → Authorization attendu, `presign` → suffixe `X-Amz-Signature=…` attendu) + un test d'encodage `encodePath("a b/été+.zip")=="a%20b/%C3%A9t%C3%A9%2B.zip"`.
- [ ] Step 2 — FAIL. Step 3 — implémenter. Step 4 — PASS (les vecteurs épinglent la correction). Step 5 — Commit.

### Task 4: `Http` + `S3Backend` (+ `exists`) 

**Files:** Create `cloud/src/main/kotlin/com/liam/takeout/cloud/Http.kt`, `S3.kt`. Test `S3Test.kt`.

**Interfaces:** `internal object Http { ... }` et `class S3Backend(storage, secret, threshold, partMin) : Backend` portés de `CloudCore.kt:202-360`. **Le `Backend` interface** (défini ici ou en Task 2) : porter celui de Rafale (`upload(file,key,resume,progress)`, `delete(key)`, `link(key)`, `abort(key,resume)`) **+ ajouter `fun exists(key: String): Boolean`**. `S3Backend.exists` = requête `HEAD` de l'objet (200 → true, 404 → false, autre → `CloudException`).

- [ ] Step 1 — tests : **unitaire** port de `CloudTest.s3VirtualHostLinkShape` (`S3Backend(...).url("a b.txt")` → `https://rafale.s3.eu-west-3.amazonaws.com/a%20b.txt`). **Gated** (`assumeTrue(TE_IT=="1")`) : port de `s3MinIO` + `s3MultipartWithResume` (skippés ici). Pas de test réseau non-gated.
- [ ] Step 2 — FAIL (test unitaire). Step 3 — implémenter `Http`, `Backend`, `S3Backend` + `exists`. Step 4 — `./gradlew :cloud:test` → le test unitaire PASS, les gated SKIPPED. Step 5 — Commit.

### Task 5: `WebDavBackend` + `FtpBackend` (+ `exists`)

**Files:** Create `WebDav.kt`, `Ftp.kt`. Test `WebDavFtpTest.kt`.

**Interfaces:** ports de `CloudCore.kt:365-458`. Ajouter `exists(key)` : WebDAV `HEAD` (200/404) ; FTP `mlistFile`/taille (présent → true). `copy(...)` helper porté.

- [ ] Step 1 — tests **gated** portés de `CloudTest.webdav`/`ftpPlain`/`ftpTls` (skippés ici) + éventuel unitaire sur la construction d'URL WebDAV si pur. Step 2-4 — implémenter, `./gradlew :cloud:test` vert (gated skippés). Step 5 — Commit.

### Task 6: `SshBackend` (SFTP/SCP, jsch) (+ `exists`)

**Files:** Create `Ssh.kt`. Test `SshTest.kt`.

**Interfaces:** port de `CloudCore.kt:460-612` (jsch, `HostKeyRepository` TOFU, `UserInfo`, `session`, `exec`, upload SFTP+SCP, reprise SFTP). Ajouter `exists(key)` : SFTP `stat` (existe → true ; absent → false). `SshBackend.fingerprint` companion porté.

- [ ] Step 1 — tests **gated** portés de `CloudTest.sftp`/`scp`/`sftpPassword` (host-key TOFU, reprise) (skippés ici) + unitaire sur `fingerprint(b64)` si calculable sans réseau. Step 2-4 — implémenter, `./gradlew :cloud:test` vert. Step 5 — Commit.

### Task 7: `KDriveBackend` (port galet) + faux serveur

**Files:** Create `KDrive.kt`. Test `KDriveTest.kt`.

**Interfaces:** `class KDriveBackend(driveId: String, token: String, opts: KDriveOptions) : Backend` portant la logique de `~/src/galet/src/main/engine/kdrive.ts` : `upload(file,key,resume,progress)` (petit upload si `size<=chunk`, sinon session par morceaux `start`/`chunk`/`finish`, retry réseau, re-session une fois si expirée), `exists(relPath)` (cache de dossiers `dirId` + `lookup` 404→null), `delete`, `link`. `KDriveOptions(api, chunkSize, retryDelaysMs, timeoutMs)`. Base API `https://api.infomaniak.com`, auth `Bearer <token>`, forme de réponse `{result,data,error}`, `conflict=version`, racine dossier n°1. Jeton jamais journalisé.

- [ ] Step 1 — tests (RED) contre un **faux serveur HTTP JDK** (`com.sun.net.httpserver.HttpServer` sur `127.0.0.1:0`, pur JVM) via `opts.api = "http://127.0.0.1:<port>"` : petit upload (taille ≤ chunk → 1 POST `/upload`, renvoie l'id) ; session (taille > chunk → `start`+N×`chunk`+`finish`) ; `exists` vrai/faux (lookup 200/404) ; 401 → erreur auth ; `conflict=version` présent dans la query. Réduire `chunkSize` pour forcer la session sur un petit fichier.
- [ ] Step 2 — FAIL. Step 3 — implémenter. Step 4 — `./gradlew :cloud:test` → PASS (faux serveur, aucun réseau réel). Step 5 — Commit.

### Task 8: `CloudDestination` adaptateur + factory `backend(...)`

**Files:** Create `cloud/src/main/kotlin/com/liam/takeout/cloud/CloudDestination.kt`. Test `CloudDestinationTest.kt`.

**Interfaces:**
- `fun backend(storage: Storage, secret: String, onHostKey: (String) -> Unit = {}): Backend` — factory par `storage.kind` (S3/WebDAV/FTP/SFTP/SCP) + un cas kDrive (si on ajoute `Kind.KDRIVE` : voir ruling) → le bon backend. Port de `CloudCore.backend(...)`.
- `class CloudDestination(override val name: String, private val backend: Backend, private val storage: Storage, private val tmpDir: File) : engine.Destination` :
  - `exists(relPath)` → `backend.exists(storage.key(relPath))`.
  - `send(relPath, source, size)` → créer un fichier temp sous `tmpDir`, y **déverser `source` entièrement**, puis `backend.upload(temp, storage.key(relPath), Resume()) { }` ; **supprimer le temp en `finally`** (succès ou exception). Pas de reprise intra-photo (photos petites) — ruling.

- [ ] Step 1 — tests (RED) avec un `Backend` **factice** en mémoire : (a) `send` d'un flux → le backend reçoit un fichier au bon `key` avec le bon contenu, et **aucun fichier temp ne subsiste** dans `tmpDir` après ; (b) `send` où le backend **lève** → l'exception remonte ET le temp est quand même supprimé ; (c) `exists` délègue à `backend.exists(storage.key(relPath))`.
- [ ] Step 2 — FAIL. Step 3 — implémenter. Step 4 — PASS. Step 5 — Commit.

Ruling attendu (ledger) : kDrive intégré soit via un `Kind.KDRIVE` ajouté à l'enum (driveId dans `Storage` — réutiliser `bucket` ou ajouter un champ), soit via une factory kDrive séparée ; l'implémenteur tranche au plus simple et le note. Pas de reprise intra-photo dans l'adaptateur (photos petites ; une photo échouée est renvoyée entière au rerun via le `pending` du moteur).

## Plans suivants

`app/` : Compose Material 3 (les 6 écrans de la maquette + vue dépliée), service de fond, **destination locale (SAF/`DocumentFile`)**, **`SentStore` Room**, adaptateur d'exécution Google (WebView/HTTP, cf. `google/README.md`), **re-pin `f.req`**, bilingue FR/EN (`values/` + `values-en/`), logo neutre. Reporté : **Finding 2 moteur** (sous-comptage PAX/longs noms) à traiter quand le téléchargement de parts à la demande est câblé.
