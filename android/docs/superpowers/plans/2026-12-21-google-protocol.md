# Module `google/` (protocole Google) — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Porter la connaissance des pages/URLs/payloads Google de galet (`src/main/google/download.ts`) vers un module Kotlin/JVM **pur et testable** `:google`, qui lit l'état d'un export Takeout, énumère ses parts, dérive leurs URLs et assemble la requête de création — sans exécuter aucun appel réseau ni WebView.

**Architecture :** `:google` est un `java-library` pur (aucune API Android), package `com.liam.takeout.google`. Il prend des **chaînes en entrée** (HTML de page, tête de réponse, jetons de session) et renvoie des **données** (exports, infos d'archive, URLs, `RequestSpec`). L'**adaptateur d'exécution Android** (WebView de connexion, lecture des cookies via `CookieManager`, `HttpURLConnection`, boucle de polling) n'est **pas** dans ce module : il arrive au jalon `:app`, où il appelle ces fonctions pures et où la validation on-device a lieu. Ce découpage garde toute la connaissance de Google (règle 3) dans un seul module et le rend unit-testable sans appareil ni compte.

**Tech Stack :** Kotlin 2.2.0 (JVM), Gradle 8.13, JDK 21, JUnit 5.11.3. Aucune dépendance runtime (regex + stdlib). Pas d'AGP (reporté à `:app`).

**Spec :** `docs/superpowers/specs/2026-12-16-takeout-exporter-android-design.md` (§ Modules `google/`, § Parcours, § Création de l'export par replay — VALIDÉE). Référence de portage : `~/src/galet/src/main/google/download.ts`.

## Global Constraints

- **Module pur `:google`**, package `com.liam.takeout.google`, `java-library`. **Aucun import Android** (`android.*`, `androidx.*`, WebView, CookieManager) — s'il en faut un, le code concerné n'appartient pas à ce module mais à l'adaptateur `:app`.
- **Règle 3 (isolation Google)** : ce module est le **seul** endroit du dépôt qui contient des URLs, regex, sélecteurs et payloads Google. Hors de `:google`, rien ne connaît le format des pages Google.
- **Règle 2 (branding)** : produit nommé « Takeout Exporter » ; aucun nom/logo Google dans l'app. Les mentions « google.com », « takeout », « photos », « Completed » ici sont des URLs/sélecteurs techniques, autorisés **dans ce module uniquement**.
- **Règle 6/7 (pas d'automatisation)** : ce module n'exécute rien. Il **assemble** la requête de création (replay) comme des données (`RequestSpec`) ; l'exécution (POST) et toute WebView vivent dans `:app`. Aucun pilotage de DOM, aucun masquage webdriver.
- **Langue des pages lues** : les pages `manage` / `manage/archive` sont demandées avec `hl=en` (texte d'état stable `Completed`). La création reste sur la recette validée (`hl=fr` dans l'URL, sans incidence sur le parsing).
- **Pas de dépendance à `:engine`** : `:google` est indépendant ; c'est `:app` qui câblera les URLs de parts de `:google` dans `runPipeline` de `:engine`.
- Commits sur la branche de travail, identité `LiamJ74 <104723680+LiamJ74@users.noreply.github.com>`, trailer `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`.

## Review Focus

- **Page `manage` en français au lieu d'anglais** (`Terminé` au lieu de `Completed`, produit `Google Photos`) : si `hl=en` ne « prend » pas, le parser d'état doit échouer de façon visible (export jamais « prêt ») plutôt que de boucler en silence. → test `parseManage` sur un bloc FR : l'export ne doit PAS être marqué `completed`. (Task 2)
- **Export expiré** (capture « Arrivée à expiration ») : un export Photos présent mais expiré doit mener à **recréer**, pas à « prêt » ni « en préparation ». → test `decideExportAction` avec un export expiré seul → `CreateNew`. (Task 4)
- **Plusieurs exports Photos** (un vieux complet + un récent en préparation) : la décision doit choisir le bon (récent), pas le premier venu. → test avec deux exports Photos d'états différents. (Task 4)
- **Archive à une seule part** (`i=0` uniquement) : `partCount` doit valoir 1, pas 0. → test `parseArchive` mono-part. (Task 3)
- **HTML tronqué / vide / inattendu** : `parseManage` → liste vide, `parseArchive` → `null`, jamais d'exception. → tests entrées dégradées. (Task 2, 3)
- **Produit non-Photos présent** (Agenda, Drive…) : ne jamais agir dessus ; `decideExportAction(product="photos")` l'ignore. → test avec un export Drive complet + aucun Photos → `CreateNew`. (Task 4)

---

### Task 1: Scaffold du module `:google`

**Files:**
- Modify: `settings.gradle.kts` (ajouter `include(":google")`)
- Create: `google/build.gradle.kts`
- Create: `google/src/main/kotlin/com/liam/takeout/google/.gitkeep`
- Test: `google/src/test/kotlin/com/liam/takeout/google/SmokeTest.kt`

**Interfaces:**
- Produces: le module `:google` compilable et testable (`./gradlew :google:test`).

- [ ] **Step 1 — build.gradle.kts** : copier `engine/build.gradle.kts` en retirant la dépendance `kotlinx-serialization-json` (non nécessaire) ; garder `java-library`, plugin Kotlin JVM, JUnit 5.11.3, JDK 21.
- [ ] **Step 2 — SmokeTest** : un test trivial `assertEquals(2, 1 + 1)` pour prouver que le module build et exécute ses tests.
- [ ] **Step 3** : `./gradlew :google:test` → PASS.
- [ ] **Step 4 — Commit.**

Ruling attendu (à consigner au ledger) : `:google` est pur-JVM, l'adaptateur Android (WebView/CookieManager/HttpURLConnection + polling) est reporté au jalon `:app` ; AGP reste reporté. Coût si faux : si un besoin Android surgit dans ce module, le refactorer vers `:app`, local.

### Task 2: `parseManage` — liste des exports et état

**Files:**
- Create: `google/src/main/kotlin/com/liam/takeout/google/Manage.kt`
- Test: `google/src/test/kotlin/com/liam/takeout/google/ManageTest.kt`

**Interfaces:**
- Produces:
  - `data class ExportInfo(val jobId: String, val product: String, val completed: Boolean, val expired: Boolean)`
  - `fun parseManage(html: String): List<ExportInfo>`

Portage de galet `parseManage` (regex `manage/archive/([0-9a-f-]+)[^>]*>([\s\S]*?)</a>` ; produit via `class="mMsbvc"` ; `completed` via `/Completed/i`). Ajout : `expired` via le marqueur d'expiration présent dans le bloc (ex. texte « expire » / « expired » / classe d'état). Si le marqueur exact n'est pas connu, l'implémenteur pose un `ponytail:` documentant l'hypothèse et la confirmation on-device au jalon `:app`.

- [ ] **Step 1 — tests (RED)** : 
  - un bloc HTML avec un export Photos `Completed` → `[ExportInfo(jobId=…, product contient "Photos", completed=true, expired=false)]` ;
  - un export Photos en préparation (pas de `Completed`) → `completed=false` ;
  - un bloc **français** (`Terminé`) → `completed=false` (on ne lit que `hl=en`) ;
  - un export expiré → `expired=true` ;
  - HTML tronqué/vide → `emptyList()`.
- [ ] **Step 2** : lancer → FAIL (fonction absente).
- [ ] **Step 3 — implémenter** `parseManage` + `ExportInfo`.
- [ ] **Step 4** : `./gradlew :google:test` → PASS.
- [ ] **Step 5 — Commit.**

### Task 3: `parseArchive` + URL de part

**Files:**
- Create: `google/src/main/kotlin/com/liam/takeout/google/Archive.kt`
- Test: `google/src/test/kotlin/com/liam/takeout/google/ArchiveTest.kt`

**Interfaces:**
- Produces:
  - `data class ArchiveInfo(val jobId: String, val userId: String, val partCount: Int)`
  - `fun parseArchive(html: String): ArchiveInfo?`
  - `fun partDownloadUrl(info: ArchiveInfo, index: Int): String`

Portage de galet : regex `takeout/download\?j=([0-9a-f-]+)&i=(\d+)&user=(\d+)` ; `partCount = maxIndex + 1` ; `partDownloadUrl = https://takeout.google.com/takeout/download?j=<jobId>&user=<userId>&i=<index>`.

- [ ] **Step 1 — tests (RED)** :
  - archive multi-parts (liens `i=0..3`) → `partCount=4`, `jobId`/`userId` extraits ;
  - archive mono-part (`i=0` seul) → `partCount=1` ;
  - aucun lien → `null` ;
  - `partDownloadUrl(info, 2)` → l'URL exacte attendue.
- [ ] **Step 2** : lancer → FAIL.
- [ ] **Step 3 — implémenter.**
- [ ] **Step 4** : PASS.
- [ ] **Step 5 — Commit.**

### Task 4: `decideExportAction` — machine à états

**Files:**
- Create: `google/src/main/kotlin/com/liam/takeout/google/Decide.kt`
- Test: `google/src/test/kotlin/com/liam/takeout/google/DecideTest.kt`

**Interfaces:**
- Consumes: `ExportInfo` (Task 2).
- Produces:
  - `sealed interface ExportAction { object CreateNew; object Preparing; data class Ready(val jobId: String) }`
  - `fun decideExportAction(exports: List<ExportInfo>, product: String = "photos"): ExportAction`

Logique : ne considérer que les exports dont le `product` correspond (comparaison insensible à la casse, « photos »/« Google Photos » acceptés). Parmi eux : s'il existe un complet non expiré → `Ready(jobId)` (le plus récent = premier rendu par `parseManage`, comme galet) ; sinon s'il en existe un en préparation (ni complet ni expiré) → `Preparing` ; sinon (aucun, ou seulement expirés) → `CreateNew`.

- [ ] **Step 1 — tests (RED)** : aucun export → `CreateNew` ; un complet → `Ready` ; un en préparation → `Preparing` ; un expiré seul → `CreateNew` ; un complet + un en préparation → `Ready` (priorité au prêt) ; un export Drive complet, aucun Photos → `CreateNew`.
- [ ] **Step 2** : FAIL.
- [ ] **Step 3 — implémenter.**
- [ ] **Step 4** : PASS.
- [ ] **Step 5 — Commit.**

### Task 5: Assemblage de la requête de création (replay)

**Files:**
- Create: `google/src/main/kotlin/com/liam/takeout/google/Create.kt`
- Test: `google/src/test/kotlin/com/liam/takeout/google/CreateTest.kt`

**Interfaces:**
- Produces:
  - `data class CreateTokens(val at: String, val fsid: String, val bl: String)`
  - `data class RequestSpec(val url: String, val headers: Map<String, String>, val body: String)`
  - `fun buildCreateRequest(tokens: CreateTokens, splitBytes: Long = 2_147_483_648L, reqId: Int = 1): RequestSpec`

Assemble la recette **validée** (design doc § Création — VALIDÉE) :
- URL : `https://takeout.google.com/_/TakeoutUi/data/batchexecute?rpcids=U5lrKc&source-path=/&f.sid=<fsid>&bl=<bl>&hl=fr&_reqid=<reqId>&rt=c`.
- `f.req` : constante template `CREATE_FREQ` de forme `[[["U5lrKc","[\"ac.t.st\",[[[\"photos\"]],\"TGZ\",null,5,null,<splitBytes>, …]]",null,"generic"]]]` avec `<splitBytes>` injecté.
- Corps : `f.req=<urlencodé>&at=<urlencodé(at)>` (form-urlencoded, UTF-8).
- Headers : `X-Same-Domain: 1`, `Origin: https://takeout.google.com`, `Referer: https://takeout.google.com/`, `Content-Type: application/x-www-form-urlencoded;charset=UTF-8`. (UA et `Cookie` sont ajoutés par l'adaptateur `:app`, pas ici.)

⚠️ **Limite assumée** : la **queue exacte** du tableau interne de `f.req` (après `<splitBytes>`) n'est pas persistée depuis le spike (le spike a prouvé que la forme fonctionne on-device, mais la chaîne byte-exacte n'est dans aucun fichier). Les tests **n'épinglent donc pas** une chaîne complète inventée : ils vérifient les propriétés **vérifiables** (params d'URL, headers, encodage `f.req=…&at=…`, présence de `U5lrKc`/`photos`/`TGZ`/`splitBytes` correctement encodés). La queue exacte est marquée `ponytail:` dans `CREATE_FREQ` et **re-capturée puis épinglée au jalon `:app`** (bring-up on-device). Ne pas simuler un `assertEquals` sur une valeur non vérifiée.

- [ ] **Step 1 — tests (RED)** : `buildCreateRequest(tokens, splitBytes=2147483648)` →
  - `url` contient `rpcids=U5lrKc`, `f.sid=<fsid>`, `bl=<bl>`, `rt=c` ;
  - `headers["X-Same-Domain"]=="1"`, Origin/Referer corrects ;
  - `body` commence par `f.req=` et contient `&at=` ; décodé, `f.req` contient `U5lrKc`, `photos`, `TGZ`, `2147483648` ;
  - `at` spécial (ex. `a/b+c`) est correctement url-encodé dans le corps.
- [ ] **Step 2** : FAIL.
- [ ] **Step 3 — implémenter.**
- [ ] **Step 4** : PASS.
- [ ] **Step 5 — Commit.**

### Task 6: Acceptation de la réponse de création

**Files:**
- Create: `google/src/main/kotlin/com/liam/takeout/google/CreateResponse.kt`
- Test: `google/src/test/kotlin/com/liam/takeout/google/CreateResponseTest.kt`

**Interfaces:**
- Produces: `fun isCreateAccepted(responseHead: String): Boolean`

Vrai si la réponse commence par `)]}'` **et** ne ressemble pas à une page HTML/login (`<html` ou `accounts.google` absents), comme le spike l'a vérifié. Sert à l'adaptateur `:app` pour décider reprise/erreur.

- [ ] **Step 1 — tests (RED)** : `)]}'\n[[...]]` → true ; `<html>…accounts.google…` → false ; chaîne vide → false.
- [ ] **Step 2** : FAIL.
- [ ] **Step 3 — implémenter.**
- [ ] **Step 4** : PASS.
- [ ] **Step 5 — Commit.**

### Task 7: Chemin de lecture bout-en-bout + contrat d'adaptateur

**Files:**
- Create: `google/src/main/kotlin/com/liam/takeout/google/ReadFlow.kt` (petite fonction d'orchestration pure)
- Test: `google/src/test/kotlin/com/liam/takeout/google/ReadFlowTest.kt`
- Create: `google/README.md` (contrat de l'adaptateur Android attendu par `:app`)

**Interfaces:**
- Consumes: Tasks 2–4.
- Produces:
  - `fun planDownload(manageHtml: String, archiveHtml: (jobId: String) -> String?): List<String>` — applique `parseManage` → `decideExportAction` ; si `Ready(jobId)`, lit l'archive via le lambda, `parseArchive`, et renvoie la **liste ordonnée des URLs de parts** ; sinon liste vide.

- [ ] **Step 1 — test (RED)** : à partir d'un fixture `manage` (un Photos complet) + un fixture `archive` (3 parts), `planDownload` renvoie 3 URLs dans l'ordre `i=0,1,2`. Cas `Preparing` → liste vide.
- [ ] **Step 2** : FAIL.
- [ ] **Step 3 — implémenter `planDownload`.**
- [ ] **Step 4** : PASS.
- [ ] **Step 5 — README** : documenter le **contrat de l'adaptateur `:app`** : (a) WebView de connexion Google, détection « connecté » via `CookieManager` (cookies `SID`/`__Secure-1PSID`) ; (b) lecture des jetons `at`/`f.sid`/`bl` depuis `WIZ_global_data` (page Takeout brève) ; (c) `HttpURLConnection` : GET `manage?hl=en` et `manage/archive/<jobId>?hl=en` avec header `Cookie = CookieManager.getCookie(url)` + UA WebView ; POST de `buildCreateRequest` (ajoute Cookie+UA) ; (d) téléchargement de chaque `partDownloadUrl` en flux vers un fichier temp, passé à `runPipeline` de `:engine` ; (e) **re-capturer et épingler la queue exacte de `f.req`** lors du bring-up on-device. Aucune de ces étapes ne vit dans `:google`.
- [ ] **Step 6 — Commit.**

## Plans suivants

`cloud/` (backends de destination repris de Rafale : kDrive/SFTP/WebDAV/S3, local SAF, SentStore Room) → `app/` (Compose Material 3, 6 écrans des maquettes + vue dépliée, service de fond, adaptateur Android du protocole Google, re-pin `f.req`, bilingue FR/EN). Reporté depuis `:engine` et à traiter ici/`:app` : **Finding 2** (sous-comptage PAX/longs noms dans `consumed`) → fix basé offset réel du flux + fixture long-chemin, au moment où la suppression de parts à la demande est câblée (téléchargement on-demand dans `:app`).
