# `:app` (Android) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the `:app` Android application module — the Compose/Material 3 front-end (6 validated screens + fold layout), the Google execution adapter, the foreground-service orchestration, Room persistence, SAF local destination and Keystore secrets — wiring the pure-JVM `:engine`, `:google` and `:cloud` modules into the shippable v1 app.

**Architecture:** `:app` depends on `:engine` (streaming tar pipeline, `Destination`/`SentStore`), `:google` (Takeout protocol: parse/decide/build — no I/O) and `:cloud` (`backend()`/`CloudDestination`/`Storage`/`Kind`). `:app` supplies all the Android-only pieces the pure modules deliberately omitted: HTTP/WebView execution for `:google`'s contract, `HttpURLConnection` downloads, a foreground service + `WorkManager` for Wi-Fi-only resumable transfers, Room-backed `SentStore` + campaign/resume state, a SAF `DocumentFile` local destination, `EncryptedSharedPreferences` secrets, and the Compose UI with `WindowSizeClass` responsiveness. Business logic is pushed into pure, JVM-unit-testable classes (state machines, mappers, request builders); Android-framework shells (Activity, WebView, Service, Room DAOs, Composables) stay thin and are verified by Robolectric or on-device bring-up checks, flagged per task.

**Tech Stack:** Kotlin 2.2.0, AGP (Android Gradle Plugin) 8.7.x, Gradle 8.13, JDK 21 toolchain, compileSdk 36 / minSdk 31 / targetSdk 36, Jetpack Compose (BOM) + Material 3 + material3-window-size-class, AndroidX Lifecycle/ViewModel, Room 2.6.x (KSP), WorkManager 2.9.x, security-crypto (EncryptedSharedPreferences), documentfile. Tests: `kotlin.test`/JUnit for pure logic; Robolectric for Android-shell logic where cheap. JUnit4 for instrumentation stubs (not run in CI).

**Spec:** `docs/superpowers/specs/2026-12-16-takeout-exporter-android-design.md`

## Global Constraints

- **7 security rules (spec §Contraintes), binding every task:** (1) never read/store the Google password — no reading the sign-in page DOM; (2) **no Google name/logo anywhere in the app chrome** (strings, icons, package visible name) — only the `:google` module may name Google; product name "Takeout Exporter"; (3) all Google-page-dependent code lives in `:google` (this app only calls its contract + does raw HTTP/WebView transport); (4) **no secret in the repo**, secrets in Android Keystore via `EncryptedSharedPreferences`, never logged, never in Room, never in a URL that gets logged; (5) **nothing deleted — including our temp files — while any destination is failing; never delete anything at Google**; (6) WebView carries no automation (no DOM piloting, no "select all", no webdriver masking) — sign-in is the only Google page shown; reading pages (GET+parse) and creating the export via request-replay are allowed; (7) HTTPS only (no cleartext traffic), minimal permissions, no bypass of Google protections.
- **Bilingual FR + EN from v1:** every user-facing string externalized in `res/values/strings.xml` (FR, default) + `res/values-en/strings.xml`; **no hard-coded user-facing string in code**. Language follows the system. v2 adds more `values-<lang>/`.
- **Fold / large-screen:** responsive via Compose `WindowSizeClass`; every screen usable folded AND unfolded; no width locked to phone.
- **Pure modules are not modified by this plan** except through their published APIs. If a change to `:engine`/`:google`/`:cloud` is genuinely required, it is its own step with its own test, and the reason is recorded.
- **`.tgz` only** export format; split 2 GB (`2_147_483_648`), product `"photos"`.
- Mockup is the visual authority: Inter + Space Grotesk, accent indigo `#5B5BD6`, white rounded cards, zero Google branding. Canvas artifact `25d05917-07de-4dfd-836d-100447a2640e`.

## Review Focus

- **A destination fails mid-transfer** (spec §Revue): the current part's temp bytes are NOT deleted, the part is not advanced past, and resume does not re-send to a destination that already succeeded. → Task 8 state-machine tests.
- **Google session expires during a background transfer**: the service pauses, posts a notification, deletes nothing, and resumes the in-flight part after re-login. → Task 7/8 tests on the pause/resume transition.
- **Wi-Fi drops / switches to cellular mid-transfer**: transfer pauses, consumes no mobile data, resumes when Wi-Fi returns. → Task 8 (WorkManager network constraint) test + documented on-device check.
- **Sidecar JSON missing or truncated (~51 chars)**: year falls back to filename-derived date, the photo is still delivered. → covered by `:engine` already; Task 8 wires it and a test asserts a part with a photo lacking a sidecar still routes to destinations.
- **Secret round-trip**: a stored destination secret is readable back for use but never appears in logs, Room, or a thrown exception's message. → Task 3 test (store→load equality + a log/exception-scan assertion).
- **Re-pinned `f.req`**: the on-device-captured create payload exactly drives `:google`'s `buildCreateRequest`; a reconstruction that Google rejects silently blocks the whole app. → Task 7 bring-up step + `isCreateAccepted` check.

---

### Task 1: `:app` module scaffold (AGP + Compose, buildable)

**Files:**
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/kotlin/com/liam/takeout/app/MainActivity.kt`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values/themes.xml`
- Modify: `settings.gradle.kts` (add `include(":app")`), root `build.gradle.kts` (add AGP + KSP plugin aliases, `apply false`) — create root build file if absent
- Test: `app/src/test/kotlin/com/liam/takeout/app/ScaffoldSmokeTest.kt`

**Interfaces:**
- Produces: the `com.liam.takeout.app` application module, `applicationId = "com.liam.takeout"`, depending on `project(":engine")`, `project(":google")`, `project(":cloud")`. Compose enabled. `MainActivity` sets an empty `setContent {}` placeholder.

- [ ] **Step 1: Write the failing test** — `ScaffoldSmokeTest` asserts a trivial pure fact reachable only if the module compiles (e.g. `BuildConfig.APPLICATION_ID == "com.liam.takeout"` via a small pure constant `AppInfo.ID` you define in `MainActivity.kt`'s file). Keep it a pure JVM unit test (no Robolectric).
- [ ] **Step 2: Run `./gradlew :app:testDebugUnitTest`** — Expected: FAIL (module/classes don't exist).
- [ ] **Step 3:** Add AGP + KSP to the build. `app/build.gradle.kts`: `com.android.application` + `org.jetbrains.kotlin.android`, compileSdk 36, minSdk 31, targetSdk 36, JDK 21 toolchain, `buildFeatures { compose = true }`, Compose BOM + `androidx.activity:activity-compose` + `material3` + `material3-window-size-class`, the three `project(":…")` deps. Manifest: `<application android:name>` default, `MainActivity` as launcher, `android:usesCleartextTraffic="false"`, permissions `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`. `strings.xml` has `app_name` = "Takeout Exporter". Define `object AppInfo { const val ID = "com.liam.takeout" }`.
- [ ] **Step 4: Run `./gradlew :app:assembleDebug` and `:app:testDebugUnitTest`** — Expected: assemble BUILD SUCCESSFUL; unit test PASS.
- [ ] **Step 5: Commit** (`feat(app): module scaffold`).

**Ruling note (ledger):** if the repo has no Android SDK `local.properties`, create it pointing at the detected SDK; if AGP 8.7.x is incompatible with the installed Gradle/JDK, pick the nearest compatible AGP and record the version.

### Task 2: Bilingual string infrastructure + neutral theme

**Files:**
- Create: `app/src/main/res/values-en/strings.xml`
- Modify: `app/src/main/res/values/strings.xml` (FR default), `themes.xml` (indigo accent `#5B5BD6`, Material 3)
- Test: `app/src/test/kotlin/com/liam/takeout/app/StringsParityTest.kt`

**Interfaces:**
- Produces: FR (`values/`) and EN (`values-en/`) string resources, same keys in both. A test guarantee that neither file contains the words "Google"/"Gmail"/"YouTube" (rule 2) and that the two files have identical key sets.

- [ ] **Step 1: Write the failing test** — `StringsParityTest` reads both `strings.xml` files from `app/src/main/res/...` as XML, asserts (a) identical `name` key sets, (b) no value or key contains a banned Google brand token (case-insensitive: "google", "gmail", "youtube"). Pure JVM (parse the files with `javax.xml`).
- [ ] **Step 2: Run** — Expected: FAIL (no `values-en`, or key mismatch).
- [ ] **Step 3:** Seed both files with the mockup's copy keys (screen titles, the single CTA "Tout transférer"/"Transfer everything", state labels "Création de l'export…", "Prêt", "Expiré", etc.), FR in `values/`, EN in `values-en/`. Set the Material 3 theme colors.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** (`feat(app): FR+EN strings + theme`).

### Task 3: `SecretStore` — Keystore-backed secrets

**Files:** Create `app/src/main/kotlin/com/liam/takeout/app/data/SecretStore.kt`. Test `app/src/test/kotlin/com/liam/takeout/app/data/SecretStoreTest.kt` (Robolectric).

**Interfaces:**
- Produces: `class SecretStore(context: Context)` with `fun put(id: String, secret: String)`, `fun get(id: String): String?`, `fun remove(id: String)`, backed by `EncryptedSharedPreferences` (MasterKey AES256-GCM). Consumed by Task 6 (destination secrets) and Task 7 (kDrive token).

- [ ] **Step 1: Write the failing test** — Robolectric test: `put("s3-key","SECRET")` then `get("s3-key") == "SECRET"`; `get("missing") == null`; after `remove`, `get` is null. Plus a scan assertion: the raw backing prefs file/content does not contain the plaintext `"SECRET"` (encrypted at rest).
- [ ] **Step 2: Run `./gradlew :app:testDebugUnitTest`** — Expected: FAIL.
- [ ] **Step 3:** Implement with `androidx.security:security-crypto`. Never log values.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** (`feat(app): EncryptedSharedPreferences SecretStore`).

**Ruling note:** if `security-crypto` on the test JVM/Robolectric can't init a MasterKey, gate the at-rest-encryption assertion behind an instrumentation stub and keep the store/load test on Robolectric; record the split.

### Task 4: Room — `RoomSentStore` + campaign/resume state

**Files:** Create `app/src/main/kotlin/com/liam/takeout/app/data/Db.kt` (`AppDatabase`, entities, DAOs), `app/src/main/kotlin/com/liam/takeout/app/data/RoomSentStore.kt`. Test `app/src/test/kotlin/com/liam/takeout/app/data/DbTest.kt` (Robolectric in-memory Room).

**Interfaces:**
- Consumes: `engine.SentStore` — exact signature: `interface SentStore { fun sentHash(dest: String, relPath: String): String?; fun recordSent(dest: String, relPath: String, sha256: String) }`. Dedup is hash-based: the engine computes the content sha256 and compares against the stored one; a non-null `sentHash` for a `(dest, relPath)` means already-sent.
- Produces:
  - `class RoomSentStore(dao) : engine.SentStore` — a table keyed by `(dest, relPath)` storing the `sha256` string; `sentHash` returns it or null, `recordSent` upserts it. (Spec §Anti-doublon mentioned size+name as a cheaper option, but `:engine` already fixed the contract on a sha256 string — implement that; no new dedup scheme.)
  - `CampaignDao`/entities for resume state: current part index, per-destination pending photo list, export `jobId`/`userId`/`partCount`. Methods to load/save a `CampaignState` (the resume snapshot Task 8 reads/writes).

- [ ] **Step 1: Write the failing test** — Robolectric + `Room.inMemoryDatabaseBuilder`: `RoomSentStore.sentHash(dest, rel)` is null before `recordSent`, returns the stored sha256 after; two different `dest` for the same `relPath` are independent; a second `recordSent` upserts (no duplicate row). Campaign DAO: save a `CampaignState{jobId, userId, partCount, currentPart, pending}` and read it back equal; updating `currentPart` persists.
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3:** Implement entities, DAOs (KSP), `RoomSentStore`. No secret fields in any entity (rule 4).
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** (`feat(app): Room SentStore + campaign state`).

### Task 5: `SafDestination` — local DocumentFile destination

**Files:** Create `app/src/main/kotlin/com/liam/takeout/app/dest/SafDestination.kt`. Test `app/src/test/kotlin/com/liam/takeout/app/dest/SafDestinationTest.kt` (Robolectric).

**Interfaces:**
- Consumes: `engine.Destination` (`val name; fun exists(relPath): Boolean; fun send(relPath, source: InputStream, size: Long)`).
- Produces: `class SafDestination(context: Context, treeUri: Uri, override val name: String = "local") : Destination` writing extracted photos under the user-picked SAF tree, creating year subfolders; `exists` = the target `DocumentFile` already exists; writes the **extracted photo**, never the `.tgz`.

- [ ] **Step 1: Write the failing test** — Robolectric with a `file://`-backed tree (or shadow `DocumentsContract`): `send("2019/a.jpg", bytes, len)` creates the file with exact bytes under `2019/`; `exists("2019/a.jpg")` true afterward, false before; a second `send` of the same path is handled per rule 5 (overwrite-or-skip — ruling, record which).
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3:** Implement with `androidx.documentfile`. Stream `source` to the target (reuse a stream pump; do not buffer whole file in memory).
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** (`feat(app): SAF local destination`).

**Ruling note:** if `DocumentFile` tree writes can't be exercised under Robolectric, fall back to a thin `Destination` seam over an abstracted `FileSystemWriter` interface, unit-test the writer with a real temp dir, and keep the `DocumentFile` wiring as a trivial adapter verified on-device. Record the seam.

### Task 6: Destination config → `cloud` wiring + "Tester"

**Files:** Create `app/src/main/kotlin/com/liam/takeout/app/dest/DestinationFactory.kt`. Test `app/src/test/kotlin/com/liam/takeout/app/dest/DestinationFactoryTest.kt`.

**Interfaces:**
- Consumes: `cloud.Storage`, `cloud.Kind`, `cloud.backend(storage, secret, onHostKey)`, `cloud.CloudDestination`, `engine.Destination`; Task 3 `SecretStore`; Task 5 `SafDestination`.
- Produces:
  - `data class DestConfig(id, kind: DestKind, label, …fields)` — a UI-facing, secret-free destination description; `DestKind` includes the cloud kinds + `LOCAL`.
  - `fun buildDestination(ctx, cfg: DestConfig, secrets: SecretStore, tmpDir: File): Destination` — maps a `DestConfig` to either a `CloudDestination(backend(storage, secret, onHostKey), …)` or a `SafDestination`. Secret fetched from `SecretStore` at build time, never stored in `DestConfig`.
  - `suspend fun test(dest: Destination): TestResult` — calls `exists` on a harmless probe path to validate credentials/reachability (maps `CloudException.reason` to a localized message key).

- [ ] **Step 1: Write the failing test** — pure JVM with a fake `SecretStore` + a fake `Backend`: a `DestConfig(kind=S3,…)` builds a `CloudDestination` whose backend got the secret from the store (assert the secret never appears in `DestConfig.toString()`); `kind=LOCAL` builds a `SafDestination`; `test()` on a backend whose `exists` throws `CloudException(AUTH)` returns a result carrying the AUTH reason (not the raw exception/secret).
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3:** Implement the mapping. `Kind.KDRIVE` carries driveId in `Storage.bucket` (per `:cloud` ruling).
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** (`feat(app): destination factory + test probe`).

### Task 7: Google execution adapter (`TakeoutClient`) + WebView sign-in

**Files:** Create `app/src/main/kotlin/com/liam/takeout/app/google/TakeoutClient.kt` (HTTP transport over `:google`), `app/src/main/kotlin/com/liam/takeout/app/google/SignInActivity.kt` (WebView), `app/src/main/kotlin/com/liam/takeout/app/google/Tokens.kt` (WIZ scrape). Test `app/src/test/kotlin/com/liam/takeout/app/google/TakeoutClientTest.kt` (fake HTTP).

**Interfaces:**
- Consumes `:google`: `parseManage`, `decideExportAction`, `parseArchive`, `partDownloadUrl`, `buildCreateRequest(tokens, splitBytes, reqId): RequestSpec`, `isCreateAccepted`, `planDownload(manageHtml) { jobId -> archiveHtml? }`, `CreateTokens`, `ExportAction`, `ArchiveInfo`.
- Produces:
  - `interface HttpTransport { fun get(url, headers): String; fun post(url, headers, body): String; fun download(url, headers, dest: File, onBytes: (Long)->Unit, range: Long?) }` — the one seam; the real impl wraps `HttpURLConnection` with `Cookie = CookieManager.getCookie(url)` (per host) + WebView UA, following redirects manually (spike).
  - `class TakeoutClient(http: HttpTransport, tokens: () -> CreateTokens)` with: `fun currentAction(): ExportAction` (GET manage → `parseManage` → `decideExportAction`); `fun create(): Boolean` (POST `buildCreateRequest` → `isCreateAccepted`); `fun partUrls(): List<String>` (`planDownload` driving archive GETs); `fun downloadPart(url, dest, onBytes, range)`.
  - `SignInActivity`: WebView to the Google sign-in; "signed in" when `CookieManager.getCookie("https://takeout.google.com")` contains `SID`/`__Secure-1PSID`; returns to caller; **never reads the password fields** (rule 1/6).
  - `Tokens.read(webView): CreateTokens` via a single `evaluateJavascript` reading `WIZ_global_data.SNlM0e`/`FdrFJe`/`cfb2h` (reading page globals, not piloting the DOM).

- [ ] **Step 1: Write the failing test** — pure JVM with a fake `HttpTransport` returning canned `manage`/`archive` HTML and create responses: `currentAction()` on HTML with a completed Photos export returns the Download action with the right `jobId`; on none returns the Create action; `create()` maps the fake accepted response via `isCreateAccepted` to true, a rejected one to false; `partUrls()` returns the ordered deterministic URLs; `downloadPart` writes the streamed bytes to the temp file and reports progress. Assert the adapter sets `X-Same-Domain`/`Origin`/`Referer` headers on create and a `Cookie` header on every call.
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3:** Implement `TakeoutClient` + the `HttpURLConnection` transport + `SignInActivity` + `Tokens`. The transport/WebView classes stay thin over the tested `TakeoutClient`.
- [ ] **Step 4: Run `:app:testDebugUnitTest`** — Expected: PASS. Then `:app:assembleDebug` compiles the WebView/Activity shells.
- [ ] **Step 5: Commit** (`feat(app): Takeout execution adapter + WebView sign-in`).

**BRING-UP (MUST, on-device — documented, not CI):** re-capture the exact `f.req` inner-array tail on a real device/account and pin it into `:google`'s `buildCreateRequest` (currently a reconstruction, per `google/README.md`). Add a `app/BRINGUP.md` step: load Takeout in the WebView, POST `create()`, confirm `isCreateAccepted` true and a new export appears in `manage`. If Google rejects the reconstruction, adjust the `:google` payload (its own fix, its own test) and record it. Ledger this as a known-unverified-until-device item.

### Task 8: Transfer orchestration — foreground service + WorkManager

**Files:** Create `app/src/main/kotlin/com/liam/takeout/app/transfer/TransferEngine.kt` (pure state machine), `app/src/main/kotlin/com/liam/takeout/app/transfer/TransferService.kt` (foreground service shell), `app/src/main/kotlin/com/liam/takeout/app/transfer/TransferWorker.kt` (WorkManager). Test `app/src/test/kotlin/com/liam/takeout/app/transfer/TransferEngineTest.kt`.

**Interfaces:**
- Consumes: `engine.runPipeline`/`readParts` (confirm signatures), `TakeoutClient` (Task 7), the destinations (Task 6), `RoomSentStore` + `CampaignState` (Task 4). Note **engine Finding #1 carry-forward**: an `exists()` that throws must be handled like a `send()` failure (mark destination pending, continue) — the orchestration must NOT let a probe exception abort the campaign; if `:engine`'s `runPipeline` doesn't yet guard the probe, that guard + its engine test is part of this task (its own step, recorded).
- Produces:
  - `class TransferEngine(client, destinations, sentStore, state: CampaignStore, clock)` — a pure, testable driver: downloads parts in order to temp, feeds one continuous tar stream to `runPipeline`, routes photos to destinations with anti-dup, marks a part **deletable only when fully consumed AND no destination failing** (rule 5), persists resume state after each part, and exposes transitions: `Running`, `PausedWifi`, `PausedAuth` (Google session expired), `Done`, `Failed`. All I/O injected (transport, filesystem, clock) so it runs in a JVM test.
  - `TransferService`: foreground service (type `dataSync`) that runs `TransferEngine`, posts a progress notification, and surfaces the pause states. `TransferWorker`: `WorkManager` with `NetworkType.UNMETERED` (Wi-Fi only) + `setRequiresBatteryNotLow` optional, for resume-after-reboot scheduling.

- [ ] **Step 1: Write the failing tests** (pure JVM, fakes for transport/destinations/fs):
  - happy path: 3 fake parts → all photos routed to the one destination, parts become deletable in order, `Done`.
  - **destination fails:** one of two destinations throws on `send` for a photo → that part's temp is NOT deleted, state records the destination pending, the other destination still got its photos, and a resume run does NOT re-send to the succeeded destination (anti-dup) and does NOT re-send the pending photo to the OK one.
  - **auth expiry:** transport raises an auth-expired signal mid-part → engine transitions to `PausedAuth`, deletes nothing, and a resume (after re-login) restarts the in-flight part.
  - **wifi loss:** a network-unavailable signal → `PausedWifi`, no further downloads, resume on return.
  - **missing sidecar:** a part whose photo has no JSON → photo still routed (year from filename), no crash.
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3:** Implement `TransferEngine` (and, if needed, the `:engine` probe-guard with its test). Service/Worker are thin shells over it.
- [ ] **Step 4: Run `:app:testDebugUnitTest`** — Expected: PASS; `:app:assembleDebug` compiles the service/worker.
- [ ] **Step 5: Commit** (`feat(app): transfer orchestration + resume`).

**Ruling (ledger):** WorkManager vs home-grown service — per spec recommendation, **foreground service for the active transfer + WorkManager (UNMETERED) for scheduled resume**. Record if observed reliability forces a change.

### Task 9: Compose UI — 6 screens + ViewModels + fold layout

**Files:** Create `app/src/main/kotlin/com/liam/takeout/app/ui/` — `AppNav.kt`, `screens/` (`ConnexionScreen`, `DestinationsScreen`, `PreparationScreen`, `PretScreen`, `TransfertScreen`, `TermineScreen`), `AppViewModel.kt` (+ per-screen state). Modify `MainActivity.kt` to host the nav. Test `app/src/test/kotlin/com/liam/takeout/app/ui/AppViewModelTest.kt`.

**Interfaces:**
- Consumes: `TakeoutClient` action states (Task 7), `TransferEngine` transitions (Task 8), `DestinationFactory` (Task 6), strings (Task 2).
- Produces: a single-Activity Compose nav across the 6 validated screens, driven by a `AppViewModel` exposing a `UiState` sealed hierarchy mapped from the Takeout `ExportAction` and `TransferEngine` state. Layout uses `WindowSizeClass`: compact = phone column; expanded = two-pane/wider per the fold mockup. All text from string resources.

- [ ] **Step 1: Write the failing test** — pure JVM `AppViewModelTest` on the state logic (no Composable rendering): given a `TakeoutClient` fake returning Create action → `UiState.Preparing`; Download action → `UiState.Ready`; expired → `UiState.Expired` with a recreate action; `TransferEngine` `Running(progress)` → `UiState.Transferring(progress)`; `Done` → `UiState.Finished`. Assert the ViewModel never emits a raw Google string (reads from a string-key enum, not literals).
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3:** Implement the ViewModel state mapping, then the Composables (thin, bind `UiState` → the mockup layout, `WindowSizeClass` branches). The single CTA "Tout transférer" triggers the service.
- [ ] **Step 4: Run `:app:testDebugUnitTest`** (PASS) and `:app:assembleDebug` (compiles all screens).
- [ ] **Step 5: Commit** (`feat(app): Compose UI 6 screens + fold`).

**BRING-UP (on-device, documented):** visual parity pass against the mockup on a folded + unfolded device; add to `BRINGUP.md`.

### Task 10: Neutral launcher icon + final manifest polish

**Files:** Create `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` (+ adaptive foreground/background drawables or a monochrome vector), `app/src/main/res/values/ic_launcher_background.xml`. Modify manifest to reference the icon. Test: `app/src/test/kotlin/com/liam/takeout/app/IconNeutralTest.kt`.

**Interfaces:** Produces a neutral adaptive launcher icon (the mockup's indigo mark), app label "Takeout Exporter". No Google iconography (rule 2).

- [ ] **Step 1: Write the failing test** — `IconNeutralTest` asserts the manifest references `@mipmap/ic_launcher` and `@string/app_name`, and that no drawable/vector resource file under `res/` contains a Google-brand marker string. (Pure file scan.)
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3:** Add the adaptive icon (vector foreground + solid/indigo background), wire the manifest.
- [ ] **Step 4: Run** `:app:assembleDebug` + the test — Expected: PASS.
- [ ] **Step 5: Commit** (`feat(app): neutral launcher icon`).

---

## Notes carried in from earlier milestones (address during these tasks)

- **engine Finding #1** (probe-throw aborts campaign): Task 8 owns the fix + engine test.
- **engine Finding 2** (PAX/long-name `consumed` undercount): surfaces when on-demand part deletion is wired — verify part-deletable accounting in Task 8; if the undercount makes a part never become deletable, fix in `:engine` with a test (own step), else record as still-deferred.
- **google `\bExpired\b` marker, `&` vs `&amp;` in hrefs, URL-encode fsid/bl**: validate in Task 7 against real `manage`/`archive` HTML captured at bring-up; adjust `:google` (own fix+test) if the real HTML diverges from the current regexes.
- **`Kind.KDRIVE` displayName** (`:cloud` minor #2): add `Kind.KDRIVE -> bucket` if the destinations UI shows it (Task 6/9).

## Post-v1 (explicitly out of scope)

EXIF rewrite (v2), more languages (v2, add `values-<lang>/`), Play Store publication, iOS, shared albums, non-Photos products.
