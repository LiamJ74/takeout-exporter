# Moteur (streaming + rangement + destination locale) — Plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Le moteur pur (sans Google, sans UI) qui lit des parts Takeout `.tgz` en flux, apparie photo↔JSON, range par année, dédoublonne et écrit les photos vers une ou plusieurs destinations — ici la destination **locale** — sans jamais matérialiser l'archive entière.

**Architecture:** Module Gradle `:engine` en **Kotlin/JVM pur** (`java-library`), testé en JUnit sur la JVM (pas d'instrumentation Android). Port direct du moteur de galet (`src/main/engine/`) **moins l'EXIF** (non-objectif v1 : la date vient du JSON annexe, sinon du nom de fichier). Les parts sont fournies comme une liste ordonnée de fichiers déjà présents sur disque (le téléchargement à la demande est le milestone `google/`, pas celui-ci). Un seul flux tar continu alimenté par les parts gzip décompressées à la suite (une photo peut chevaucher une frontière de part).

**Tech Stack:** Kotlin 2.2.0, Gradle 8.13, JDK 21, Apache Commons Compress (gzip + tar), kotlinx-serialization-json (parsing sidecar), JUnit 5.

**Spec:** `docs/superpowers/specs/2026-12-16-takeout-exporter-android-design.md`

## Global Constraints

- **Rien n'est supprimé tant qu'une destination a échoué** : un fichier temporaire (photo extraite) n'est effacé qu'après envoi réussi à **toutes** les destinations non en échec, et jamais si une destination est en échec. Une part n'est « consommée » (effaçable par l'appelant) que lorsque ses octets décompressés sont entièrement lus **et** qu'aucune destination n'est en échec. (Règle 5 de la spec.)
- **Jamais d'écrasement** à destination : un nom déjà pris par un contenu différent (le nôtre ou un tiers) reçoit un suffixe `-N` ; même contenu déjà envoyé = on ne renvoie pas (anti-doublon).
- **Pas de réécriture EXIF** en v1 : aucune dépendance exiftool ; la date = `photoTakenTime` du JSON, sinon date déduite du nom, sinon `sans-date/`.
- **Pas de nom ni logo Google** dans le code produit de ce module (le module `:engine` ne connaît pas Google du tout ; il reçoit des chemins de `.tgz`).
- Module `:engine` sans aucune dépendance Android — testable `./gradlew :engine:test` sur la JVM.

## Review Focus

- **Photo à cheval sur une frontière de part** : l'octet de fin d'une photo est dans la part N+1 → le flux tar continu doit la livrer intacte. (Task 2.)
- **JSON dans une autre part que sa photo, avant ou après** : l'appariement doit fonctionner quel que soit l'ordre d'arrivée et à travers les parts. (Task 3 + Task 7.)
- **JSON absent ou tronqué** (Takeout tronque ~51 caractères) : `parseSidecar` renvoie `null` sans lever ; la photo est quand même livrée avec la date déduite du nom. (Task 3 + Task 7.)
- **Une destination échoue, une autre réussit** : la photo part vers celle qui marche, est mise « en attente » pour celle qui échoue, et **aucune** part/temp n'est effacée ; un re-run ne renvoie pas vers la destination déjà OK. (Task 5 + Task 7.)
- **Collision de nom à contenu différent** à destination : suffixe `-N`, jamais d'écrasement ; même contenu = `already`, pas de renvoi. (Task 5 + Task 7.)
- **Fichier non-photo dans le tar** (ex. `archive_browser.html`) : drainé et ignoré, pas livré. (Task 7.)

---

### Task 1 : Scaffold projet + module `:engine` + test fumée

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties` (racine du projet standalone `~/src/takeout-exporter-android/`)
- Create: `engine/build.gradle.kts`
- Create: `engine/src/main/kotlin/com/liam/takeout/engine/.gitkeep`
- Test: `engine/src/test/kotlin/com/liam/takeout/engine/SmokeTest.kt`

**Interfaces:**
- Produces: un module `:engine` Kotlin/JVM (`java-library` + `org.jetbrains.kotlin.jvm`), namespace de package `com.liam.takeout.engine`, avec JUnit 5, Commons Compress et kotlinx-serialization-json au classpath. Le module `:app` (milestones suivants) en dépendra.

- [ ] **Step 1 : Écrire le test fumée**

```kotlin
class SmokeTest {
    @Test fun harness_runs() { assertEquals(4, 2 + 2) }
}
```

- [ ] **Step 2 : Lancer, vérifier l'échec**

Run: `./gradlew :engine:test` (le module n'existe pas encore)
Expected: FAIL (projet/tâche introuvable)

- [ ] **Step 3 : Créer le scaffold**

- Racine : `settings.gradle.kts` avec `rootProject.name = "takeout-exporter-android"` et `include(":engine")` (ajouter `:app` plus tard). Reprendre le wrapper Gradle 8.13 et les versions de plugins AGP 8.13.0 / Kotlin 2.2.0 du spike `~/src/takeout-webview-spike` / de `~/src/rafale-android`.
- `engine/build.gradle.kts` : plugins `java-library`, `org.jetbrains.kotlin.jvm`, `org.jetbrains.kotlin.plugin.serialization` ; `java { sourceCompatibility = JavaVersion.VERSION_21 ; targetCompatibility = JavaVersion.VERSION_21 }` ; deps : `org.apache.commons:commons-compress:1.27.1`, `org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3`, test `org.junit.jupiter:junit-jupiter:5.11.3` ; `tasks.test { useJUnitPlatform() }`.

- [ ] **Step 4 : Lancer, vérifier le succès**

Run: `./gradlew :engine:test`
Expected: PASS

- [ ] **Step 5 : Commit**

```bash
git init && git add -A && git commit -m "chore: scaffold engine module with JVM test harness"
```

---

### Task 2 : Lecture en flux des parts (tar continu)

**Files:**
- Create: `engine/src/main/kotlin/com/liam/takeout/engine/PartReader.kt`
- Test: `engine/src/test/kotlin/com/liam/takeout/engine/PartReaderTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  fun interface TarEntryHandler {
      /** Appelé pour chaque entrée, dans l'ordre. DOIT lire [stream] entièrement avant de rendre la main. */
      fun handle(path: String, size: Long, stream: InputStream)
  }
  /**
   * Lit [parts] (dans l'ordre) comme UN tar continu : chaque part est un gzip indépendant dont la sortie
   * décompressée est un morceau du tar global. Appelle [handler] par entrée ; appelle [onPartConsumed] dès
   * qu'une part a été entièrement lue (l'appelant pourra l'effacer).
   */
  fun readParts(parts: List<File>, onPartConsumed: (File) -> Unit = {}, handler: TarEntryHandler)
  ```
- Consumes: rien (premier composant).

**Approche (déterminée — porter `reader.ts`) :** un `InputStream` concaténant lit les parts à la suite, chacune enveloppée dans un `GzipCompressorInputStream`, en comptant les octets décompressés par part et en enregistrant la fin cumulée de chaque part (`partEnds`). Ce flux alimente **un seul** `TarArchiveInputStream`. Après chaque entrée drainée, `consumed += tarBlockSize(size)` où `tarBlockSize(n) = 512 + ceil(n/512)*512` ; on appelle `onPartConsumed` pour toute part dont la fin cumulée ≤ `consumed`. Le déclenchement est ainsi déterministe malgré le tampon de lecture du tar.

- [ ] **Step 1 : Écrire les tests (fixtures générées dans le test)**

Helper de test : écrire un tar en mémoire (plusieurs fichiers), puis le **découper arbitrairement en octets** et gzip-er chaque tranche séparément en N fichiers `.tgz` — de sorte qu'un fichier du tar chevauche la frontière entre deux parts.

```kotlin
class PartReaderTest {
    @Test fun reads_entries_in_order_across_parts() {
        // tar = [a.txt "AAA...", b.txt "BBB..."], coupé en 2 parts gzip dont la frontière
        // tombe AU MILIEU de b.txt. On lit tout et on vérifie contenu + ordre intacts.
        val got = mutableListOf<Pair<String, String>>()
        readParts(parts) { path, _, s -> got += path to s.readBytes().decodeToString() }
        assertEquals(listOf("a.txt" to "AAA...", "b.txt" to "BBB..."), got)
    }
    @Test fun signals_part_consumed_in_order() {
        val consumed = mutableListOf<String>()
        readParts(parts, onPartConsumed = { consumed += it.name }) { _, _, s -> s.readBytes() }
        assertEquals(listOf("part0.tgz", "part1.tgz"), consumed) // toutes signalées, dans l'ordre
    }
}
```

- [ ] **Step 2 : Lancer, vérifier l'échec** — Run: `./gradlew :engine:test --tests '*PartReaderTest*'` — Expected: FAIL (`readParts` non défini)
- [ ] **Step 3 : Implémenter `readParts` + `TarEntryHandler` + le flux concaténant comptant les octets** dans `PartReader.kt` (algorithme ci-dessus).
- [ ] **Step 4 : Lancer, vérifier le succès** — Expected: PASS
- [ ] **Step 5 : Commit** — `feat: streaming continuous-tar part reader`

---

### Task 3 : Métadonnées (appariement photo↔JSON, date)

**Files:**
- Create: `engine/src/main/kotlin/com/liam/takeout/engine/Metadata.kt`
- Test: `engine/src/test/kotlin/com/liam/takeout/engine/MetadataTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class Sidecar(val takenTimestamp: Long? = null, val lat: Double? = null, val lon: Double? = null)
  fun parseSidecar(bytes: ByteArray): Sidecar?       // null si JSON illisible/tronqué
  fun sidecarNamesFor(photoPath: String): List<String>
  fun photoNameFor(jsonPath: String): String
  fun dateFromFilename(path: String): Long?          // secondes epoch UTC, ou null
  class Pairer {
      fun pushJson(jsonPath: String, sidecar: Sidecar): String?  // chemin photo débloquée, ou null
      fun pushPhoto(photoPath: String): Sidecar?                 // sidecar si JSON déjà là, sinon null (photo mise en attente)
      fun take(photoPath: String): Sidecar?
      fun flush(): List<String>                                  // photos jamais appariées
  }
  ```
- Consumes: rien.

**Valeurs à porter verbatim de `metadata.ts` :** `photoTakenTime.timestamp` (chaîne de chiffres) → `takenTimestamp` ; `geoData.latitude/longitude`, **GPS 0,0 ou absent ignoré** ; noms sidecar : `<photo>.json`, `<photo>.supplemental-metadata.json`, et cas `(1)` : `photo(1).jpg` → `photo.jpg(1).json` ; sens inverse `photo.jpg(1)` → `photo(1).jpg` ; regex nom→date : `(\d{4})(\d{2})(\d{2})[_-]?(\d{2})(\d{2})(\d{2})` puis `(\d{4})-(\d{2})-(\d{2})`. Parsing JSON via kotlinx-serialization (`Json { ignoreUnknownKeys = true }`), `try/catch` → `null`.

- [ ] **Step 1 : Écrire les tests**

```kotlin
class MetadataTest {
    @Test fun parses_timestamp_and_gps() {
        val s = parseSidecar("""{"photoTakenTime":{"timestamp":"1609459200"},"geoData":{"latitude":48.8,"longitude":2.3}}""".toByteArray())!!
        assertEquals(1609459200L, s.takenTimestamp); assertEquals(48.8, s.lat)
    }
    @Test fun ignores_zero_gps() {
        val s = parseSidecar("""{"geoData":{"latitude":0,"longitude":0}}""".toByteArray())!!
        assertNull(s.lat); assertNull(s.lon)
    }
    @Test fun truncated_json_returns_null() { assertNull(parseSidecar("""{"photoTakenTi""".toByteArray())) }
    @Test fun date_from_filename() { assertEquals(1463747400L /* 2016-05-20T12:30:00Z */, dateFromFilename("IMG_20160520_123000.jpg")) }
    @Test fun pairs_json_then_photo() {
        val p = Pairer(); assertNull(p.pushJson("a.jpg.json", Sidecar(takenTimestamp = 1))); 
        assertEquals(1L, p.pushPhoto("a.jpg")?.takenTimestamp)
    }
    @Test fun pairs_photo_then_json() {
        val p = Pairer(); assertNull(p.pushPhoto("a.jpg")); assertEquals("a.jpg", p.pushJson("a.jpg.json", Sidecar()))
    }
    @Test fun flush_returns_unpaired() { val p = Pairer(); p.pushPhoto("x.jpg"); assertEquals(listOf("x.jpg"), p.flush()) }
}
```

- [ ] **Step 2 : Lancer, vérifier l'échec** — `./gradlew :engine:test --tests '*MetadataTest*'` — Expected: FAIL
- [ ] **Step 3 : Implémenter `Metadata.kt`** (port de `metadata.ts`, valeurs ci-dessus).
- [ ] **Step 4 : Lancer, vérifier le succès** — Expected: PASS
- [ ] **Step 5 : Commit** — `feat: sidecar parsing and photo/JSON pairing`

---

### Task 4 : Rangement (chemin de destination)

**Files:**
- Create: `engine/src/main/kotlin/com/liam/takeout/engine/Organize.kt`
- Test: `engine/src/test/kotlin/com/liam/takeout/engine/OrganizeTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class Layout { YEAR, YEAR_MONTH, ORIGINAL }
  fun destRelPath(srcPath: String, date: Long?, layout: Layout): String
  ```
- Consumes: rien.

**Valeurs (port de `organize.ts`) :** `ORIGINAL` → `srcPath` moins le préfixe `Takeout/Google Photos/` ; `date == null` → `sans-date/<nom>` ; `YEAR` → `<année UTC>/<nom>` ; `YEAR_MONTH` → `<année>/<mois 2 chiffres>/<nom>`. Défaut applicatif = `YEAR`.

- [ ] **Step 1 : Écrire les tests**

```kotlin
class OrganizeTest {
    @Test fun year() { assertEquals("2021/a.jpg", destRelPath("Takeout/Google Photos/Album/a.jpg", 1609459200L, Layout.YEAR)) }
    @Test fun year_month() { assertEquals("2021/01/a.jpg", destRelPath("x/a.jpg", 1609459200L, Layout.YEAR_MONTH)) }
    @Test fun no_date() { assertEquals("sans-date/a.jpg", destRelPath("x/a.jpg", null, Layout.YEAR)) }
    @Test fun original_strips_prefix() { assertEquals("Album/a.jpg", destRelPath("Takeout/Google Photos/Album/a.jpg", null, Layout.ORIGINAL)) }
}
```

- [ ] **Step 2 : Lancer, vérifier l'échec** — Expected: FAIL
- [ ] **Step 3 : Implémenter `Organize.kt`**
- [ ] **Step 4 : Lancer, vérifier le succès** — Expected: PASS
- [ ] **Step 5 : Commit** — `feat: destination path layout`

---

### Task 5 : Destination + locale + anti-doublon + résolution de nom

**Files:**
- Create: `engine/src/main/kotlin/com/liam/takeout/engine/Destination.kt`
- Create: `engine/src/main/kotlin/com/liam/takeout/engine/SentStore.kt`
- Test: `engine/src/test/kotlin/com/liam/takeout/engine/DestinationTest.kt`
- Test: `engine/src/test/kotlin/com/liam/takeout/engine/SentStoreTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  interface Destination {
      val name: String
      fun exists(relPath: String): Boolean
      fun send(relPath: String, source: InputStream, size: Long)   // crée les dossiers parents
  }
  class LocalDestination(private val root: File, override val name: String = "local") : Destination

  fun withSuffix(relPath: String, n: Int): String      // 2016/a.jpg + 1 → 2016/a-1.jpg
  interface SentStore {
      fun sentHash(dest: String, relPath: String): String?
      fun recordSent(dest: String, relPath: String, sha256: String)
  }
  class InMemorySentStore : SentStore
  ```
- Consumes: rien.
- Produces pour Task 7 : `Destination`, `LocalDestination`, `SentStore`, `InMemorySentStore`, `withSuffix`.

Note : l'impl **Room** de `SentStore` (persistance réelle sur Android) et la destination **SAF/`DocumentFile`** (dossier choisi par l'utilisateur) sont du ressort du milestone `:app` ; ici `InMemorySentStore` et `LocalDestination(File)` suffisent et sont testables sur JVM. (`withSuffix` et la règle « jamais d'écrasement » portés de `store.ts`.)

- [ ] **Step 1 : Écrire les tests**

```kotlin
class SentStoreTest {
    @Test fun with_suffix() { assertEquals("2016/a-1.jpg", withSuffix("2016/a.jpg", 1)) }
    @Test fun with_suffix_no_ext() { assertEquals("dir/name-2", withSuffix("dir/name", 2)) }
    @Test fun records_and_reads_hash() { val s = InMemorySentStore(); s.recordSent("local","a.jpg","H"); assertEquals("H", s.sentHash("local","a.jpg")) }
}
class DestinationTest {
    @Test fun writes_file_and_creates_dirs(@TempDir dir: File) {
        LocalDestination(dir).send("2021/a.jpg", "DATA".byteInputStream(), 4)
        assertEquals("DATA", File(dir, "2021/a.jpg").readText())
    }
    @Test fun exists_reports_presence(@TempDir dir: File) {
        val d = LocalDestination(dir); assertFalse(d.exists("a.jpg"))
        d.send("a.jpg", "x".byteInputStream(), 1); assertTrue(d.exists("a.jpg"))
    }
}
```

- [ ] **Step 2 : Lancer, vérifier l'échec** — Expected: FAIL
- [ ] **Step 3 : Implémenter `Destination.kt` et `SentStore.kt`**
- [ ] **Step 4 : Lancer, vérifier le succès** — Expected: PASS
- [ ] **Step 5 : Commit** — `feat: local destination and dedup store`

---

### Task 6 : Pipeline moteur (assemblage, anti-doublon, échec partiel)

**Files:**
- Create: `engine/src/main/kotlin/com/liam/takeout/engine/Pipeline.kt`
- Test: `engine/src/test/kotlin/com/liam/takeout/engine/PipelineTest.kt`

**Interfaces:**
- Consumes: `readParts`/`TarEntryHandler` (Task 2) ; `Pairer`, `parseSidecar`, `dateFromFilename` (Task 3) ; `destRelPath`, `Layout` (Task 4) ; `Destination`, `SentStore`, `withSuffix` (Task 5).
- Produces:
  ```kotlin
  data class PipelineResult(val sent: Int, val pending: Map<String, List<String>>, val canDeleteParts: Boolean)
  fun runPipeline(
      parts: List<File>,
      destinations: List<Destination>,
      layout: Layout,
      store: SentStore,
      tmpDir: File,
      onProgress: (Int) -> Unit = {},
      onPartConsumed: (File) -> Unit = {},
      onDestFailed: (String) -> Unit = {},
  ): PipelineResult
  ```

**Approche (port de `pipeline.ts`, sans EXIF) :** parcourir les entrées via `readParts`. Entrée `.json` → `parseSidecar` ; si ok `pairer.pushJson` ; si une photo tamponnée est débloquée, l'émettre. Entrée média (regex `MEDIA` de `pipeline.ts`) → écrire dans un fichier temp, `pairer.pushPhoto` ; si apparié, émettre avec sidecar ; **sinon tamponner** (pas de voie EXIF en v1). Entrée non-média → drainer (lire et jeter) et ignorer. En fin de parcours, émettre les photos tamponnées restantes avec date = `dateFromFilename`. `onPartConsumed` n'est propagé à l'appelant **que si** aucune destination n'est en échec (sinon on ne laisse rien effacer). **Émettre** = date (`sidecar.takenTimestamp ?? dateFromFilename`), `destRelPath`, SHA-256 du fichier (`MessageDigest`), puis pour chaque destination non en échec : `resolveDestName` (notre `sentHash` + `dest.exists`, suffixe `-N`, `already` si même SHA) → `send` → `recordSent` ; en cas d'exception, marquer la destination en échec (`onDestFailed` une fois) et empiler dans `pending`. Effacer le temp seulement si **aucune** destination en échec.

- [ ] **Step 1 : Écrire les tests** (fixtures `.tgz` générées comme en Task 2 ; `LocalDestination(@TempDir)` + un `FailingDestination` de test qui lève dans `send`)

```kotlin
class PipelineTest {
    @Test fun delivers_photo_with_json_date_organized_by_year(@TempDir d: File) { /* 1 part : a.jpg + a.jpg.json(ts 2021) → d/2021/a.jpg existe */ }
    @Test fun json_in_next_part_still_pairs(@TempDir d: File) { /* part0: a.jpg ; part1: a.jpg.json → apparié */ }
    @Test fun missing_json_falls_back_to_filename_date(@TempDir d: File) { /* IMG_20200101_000000.jpg sans json → 2020/ */ }
    @Test fun non_photo_ignored(@TempDir d: File) { /* archive_browser.html → non livré */ }
    @Test fun rerun_does_not_resend_same_content(@TempDir d: File) { /* 2e runPipeline, store partagé → sent == 0 */ }
    @Test fun name_collision_different_content_gets_suffix(@TempDir d: File) { /* même relPath, SHA différent → a-1.jpg */ }
    @Test fun failing_dest_keeps_parts_and_pending() {
        val r = runPipeline(parts, listOf(LocalDestination(okDir), FailingDestination()), Layout.YEAR, store, tmp)
        assertFalse(r.canDeleteParts); assertTrue(r.pending.containsKey("failing"))
        // la destination OK a bien reçu la photo
    }
    @Test fun rerun_after_partial_failure_skips_ok_dest(@TempDir ok: File) { /* 1er run : failing échoue, ok reçoit ; 2e run : ok n'est pas renvoyé */ }
}
```

- [ ] **Step 2 : Lancer, vérifier l'échec** — `./gradlew :engine:test --tests '*PipelineTest*'` — Expected: FAIL
- [ ] **Step 3 : Implémenter `runPipeline`** (approche ci-dessus).
- [ ] **Step 4 : Lancer tout le module** — Run: `./gradlew :engine:test` — Expected: PASS (toutes classes)
- [ ] **Step 5 : Commit** — `feat: engine pipeline streaming parts to destinations`

---

### Task 7 : Point d'entrée dev (démo runnable)

**Files:**
- Create: `engine/src/main/kotlin/com/liam/takeout/engine/Main.kt`
- Modify: `engine/build.gradle.kts` (bloc `application` ou tâche `JavaExec`)

**Interfaces:**
- Consumes: `runPipeline` (Task 6).
- Produces: `fun main(args: Array<String>)` — `args[0]` = dossier contenant des parts `.tgz` (triées par nom), `args[1]` = dossier de sortie local. Lance `runPipeline` avec `LocalDestination(out)`, `InMemorySentStore`, `Layout.YEAR`, affiche le nombre de photos écrites et `canDeleteParts`.

Équivalent Android de `npm run engine` de galet : prouve le moteur de bout en bout sur de vraies parts Takeout `.tgz`, sans Google ni UI.

- [ ] **Step 1 : Écrire un test d'intégration** `MainIntegrationTest` : génère 2 parts `.tgz` dans un `@TempDir`, appelle `runPipeline` (le cœur de `main`) et vérifie l'arborescence de sortie (`2021/...`). (On teste la fonction, pas le `println`.)
- [ ] **Step 2 : Lancer, vérifier l'échec** — Expected: FAIL
- [ ] **Step 3 : Implémenter `Main.kt` + le câblage Gradle `JavaExec`** (`./gradlew :engine:run --args="<parts> <out>"`).
- [ ] **Step 4 : Lancer, vérifier le succès** — Expected: PASS
- [ ] **Step 5 : Commit** — `feat: engine dev entry point`

---

## Plans suivants (hors de ce plan)

1. **`:engine` (CE PLAN)** — moteur + destination locale.
2. **`google/`** — WebView login, lecture `WIZ_global_data` (`at`/`f.sid`/`bl`), **création d'export** (batchexecute `U5lrKc`, produit `"photos"`, `.tgz`, 2 Go — recette validée au spike), suivi d'état, énumération + téléchargement des parts (à la demande, replay cookies validé). Fournit la liste des parts au moteur.
3. **`cloud/`** — portage des backends Rafale (kDrive REST, SFTP/jsch, WebDAV, S3/B2) + destination SAF/`DocumentFile` ; impl Room de `SentStore`.
4. **`app/`** — UI Compose/Material 3 (6 écrans des maquettes, **responsive fold** via `WindowSizeClass`), ViewModels, foreground service (Wi-Fi only, reprise, notifications), câblage, logo/identité neutres.
