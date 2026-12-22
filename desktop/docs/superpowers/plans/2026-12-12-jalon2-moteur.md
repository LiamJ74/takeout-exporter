# Jalon 2 — Moteur Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (inline, chosen by Liam) to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Transformer un export Takeout Photos en photos datées/géolocalisées envoyées vers les destinations de l'utilisateur, en flux, une archive à la fois, sans jamais envoyer le `.tgz`.

**Architecture:** Le Chromium dédié connecté télécharge chaque part (`.tgz`) dans un dossier tampon ; dès qu'une part est complète, le moteur la lit en flux (gzip indépendant par part → concaténation des sorties décompressées en ordre → un seul flux tar), apparie chaque photo à son JSON, restaure date+GPS avec exiftool, range par année (ou année/mois, ou structure d'origine), dédoublonne par SHA-256 et envoie chaque photo via rclone à chaque destination ; la part est effacée ensuite. Tout l'état (parts faites, photos envoyées par destination) est dans SQLite pour la reprise.

**Tech Stack:** TypeScript strict ESM, Node 24 (`node:sqlite`, `node:zlib`), `tar-stream`, `exiftool-vendored`, rclone (binaire vérifié, `rcd` sur 127.0.0.1), vitest.

**Spec:** `docs/superpowers/specs/2026-12-11-takeout-exporter-design.md`

## Global Constraints

- Tout le code qui dépend des pages/URLs Google reste dans `src/main/google/` (règle n°3). Le moteur (`src/main/engine/`) ne connaît pas Google : il reçoit des chemins de fichiers `.tgz` et une config.
- On n'envoie **jamais** le `.tgz` : les destinations reçoivent des photos.
- **Rien n'est supprimé tant qu'une destination a échoué** (règle n°5) : une part n'est effacée que lorsque toutes les destinations actives ont reçu toutes ses photos. On ne supprime jamais rien chez Google.
- Secrets (identifiants rclone, mot de passe du rcd) dans le trousseau de l'OS, jamais en clair, jamais dans SQLite/journaux (règle n°7).
- rclone `rcd` lié à `127.0.0.1` avec `--rc-user`/`--rc-pass` aléatoires par session (règle n°7).
- Jamais d'écrasement d'un fichier à destination : suffixe si le nom existe avec un contenu différent.
- GPS `0,0` ignoré. Versions `-edited`/`-modifié` traitées comme des photos à part entière. HEIC et vidéos inclus.
- TypeScript strict, ESM, `"types": ["node"]`. TDD. Commentaires français, identifiants anglais. Commits anglais, `LiamJ74 <104723680+LiamJ74@users.noreply.github.com>` + `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`.

## Review Focus

- **Part incomplète lue trop tôt** : le moteur ne doit lire une part que lorsque Chromium l'a finie (fichier `*.tgz`, plus `*.crdownload`). → Task 8 teste qu'un `.crdownload` est ignoré jusqu'au renommage.
- **Fichier tar à cheval sur deux parts** : le nom/les octets d'une photo traversent la frontière de part (vérifié sur le vrai export). → Task 2 teste une entrée dont les octets sont répartis sur deux parts.
- **JSON dans une autre part que sa photo** : photo en fin de part N, JSON en part N+1 (ou l'inverse). → Task 3 teste l'appariement différé entre deux parts, avec repli sur la date du nom de fichier en fin d'export.
- **Destination qui tombe en cours d'envoi** : une seule destination échoue → ses photos passent « en attente », les autres continuent, aucune part n'est effacée. → Task 7 teste qu'une destination en échec bloque la suppression mais pas les autres envois.
- **Nom identique, contenu différent** (deux photos `IMG_1234.jpg` dans des albums différents) : suffixe, pas d'écrasement ; même contenu = pas de renvoi. → Task 6 teste les deux cas via SHA-256.

---

### Task 1 : Fausses archives Takeout (fixtures de test)

**Files:**
- Create: `test/engine/fixtures.ts`
- Test: `test/engine/fixtures.test.ts`

**Interfaces:**
- Produces: `makeTakeoutParts(entries: FakeEntry[], opts: { partSize: number }): Buffer[]` où `FakeEntry = { path: string; bytes: Buffer }` ; chaque Buffer retourné est un gzip indépendant, et la concaténation des décompressions dans l'ordre reforme un flux tar contenant `entries` dans l'ordre. `jpegWithoutExif(): Buffer`, `jpegWithExif(opts: { date?: string; lat?: number; lon?: number }): Buffer`, `sidecarJson(opts: { title: string; takenTimestamp?: number; lat?: number; lon?: number }): Buffer`.

- [ ] **Step 1: Écrire le test qui échoue**

```ts
test("une entrée à cheval sur deux parts se recompose", async () => {
  const big = { path: "Takeout/Google Photos/Photos from 2016/a.jpg", bytes: Buffer.alloc(100_000, 7) };
  const parts = makeTakeoutParts([big, { path: "Takeout/Google Photos/Photos from 2016/a.jpg.json", bytes: sidecarJson({ title: "a.jpg", takenTimestamp: 1451606400 }) }], { partSize: 40_000 });
  expect(parts.length).toBeGreaterThan(1);
  const tar = Buffer.concat(parts.map((p) => gunzipSync(p)));
  const names = await listTarNames(tar); // helper local avec tar-stream
  expect(names).toContain("Takeout/Google Photos/Photos from 2016/a.jpg");
});
```

- [ ] **Step 2: Lancer, vérifier l'échec** — `npx vitest run test/engine/fixtures.test.ts` → FAIL (module absent).
- [ ] **Step 3: Installer `tar-stream` et implémenter `fixtures.ts`** — construire le tar en mémoire (tar-stream `pack`), le découper en tranches de `partSize` octets, gzip chaque tranche indépendamment (`zlib.gzipSync`). Les JPEG factices : en-tête JPEG minimal valide ; `jpegWithExif` via un bloc APP1/EXIF minimal ou en déléguant à exiftool en Task 4 (ici, suffixant un marqueur reconnaissable). `sidecarJson` : `{ title, photoTakenTime: { timestamp }, geoData: { latitude, longitude } }`.
- [ ] **Step 4: Lancer, vérifier le succès** — `npx vitest run test/engine/fixtures.test.ts` → PASS.
- [ ] **Step 5: Commit** — `feat(engine): fake Takeout archive fixtures split across parts`.

---

### Task 2 : Lecture en flux (parts → entrées tar)

**Files:**
- Create: `src/main/engine/reader.ts`
- Test: `test/engine/reader.test.ts`

**Interfaces:**
- Consumes: fixtures (Task 1).
- Produces: `async function* readParts(partPaths: string[]): AsyncGenerator<TarEntry>` où `TarEntry = { path: string; size: number; stream: Readable }`. Les parts sont lues dans l'ordre reçu ; chaque part est un gzip indépendant (`createGunzip()`), les sorties concaténées en un seul flux tar (`tar-stream` `extract`). Le consommateur **doit** drainer `entry.stream` avant l'entrée suivante (contrat tar-stream).

- [ ] **Step 1: Écrire le test qui échoue**

```ts
test("émet les entrées dans l'ordre, même à cheval sur deux parts", async () => {
  const parts = makeTakeoutParts([
    { path: "Takeout/Google Photos/Photos from 2016/a.jpg", bytes: Buffer.alloc(90_000, 1) },
    { path: "Takeout/Google Photos/Photos from 2016/b.jpg", bytes: Buffer.alloc(10, 2) },
  ], { partSize: 32_000 });
  const files = writeParts(parts); // écrit chaque Buffer dans un fichier temporaire
  const got: Array<{ path: string; size: number }> = [];
  for await (const e of readParts(files)) { const buf = await toBuffer(e.stream); got.push({ path: e.path, size: buf.length }); }
  expect(got).toEqual([
    { path: "Takeout/Google Photos/Photos from 2016/a.jpg", size: 90_000 },
    { path: "Takeout/Google Photos/Photos from 2016/b.jpg", size: 10 },
  ]);
});
```

- [ ] **Step 2: Lancer, vérifier l'échec.**
- [ ] **Step 3: Implémenter `readParts`** — un `PassThrough` nourrit `extract` de tar-stream ; pour chaque part, en séquence, `createReadStream(part).pipe(createGunzip())` et recopier ses chunks dans le PassThrough sans le fermer ; fermer le PassThrough après la dernière part. Exposer les entrées via un pont évènement→générateur (file d'attente + promesses), en respectant le drain obligatoire de chaque `entry`.
- [ ] **Step 4: Lancer, vérifier le succès.**
- [ ] **Step 5: Commit** — `feat(engine): streaming reader concatenating gunzipped parts into one tar stream`.

---

### Task 3 : Appariement JSON ↔ photo et extraction des métadonnées

**Files:**
- Create: `src/main/engine/metadata.ts`
- Test: `test/engine/metadata.test.ts`

**Interfaces:**
- Produces :
  - `parseSidecar(bytes: Buffer): Sidecar | null` → `Sidecar = { takenTimestamp?: number; lat?: number; lon?: number }` ; GPS `0,0` → `lat/lon` absents.
  - `sidecarNameFor(photoPath: string): string[]` → noms JSON candidats : `photo.jpg.json`, `photo.jpg.supplemental-metadata.json`, variante tronquée à 51 caractères, cas `photo(1).jpg` → `photo.jpg(1).json`.
  - `dateFromFilename(path: string): number | undefined` → timestamp déduit d'un nom type `IMG_20160101_120000`, `PXL_20210ύ…`, `2016-01-01`.
  - `class Pairer` : `push(entry: { path; kind: "photo" | "json"; value })`, émet des paires `{ photo, sidecar? }` ; une photo dont l'EXIF a déjà date+GPS peut sortir seule tout de suite (décidé par l'appelant Task 5) ; sinon mise en attente jusqu'à l'arrivée du JSON ; `flush()` en fin d'export renvoie les photos encore seules (date = `dateFromFilename`).

- [ ] **Step 1: Écrire les tests qui échouent** — un test par cas : `parseSidecar` ignore `0,0` ; `sidecarNameFor` couvre les 4 variantes de nom ; `Pairer` apparie JSON-avant-photo et photo-avant-JSON ; `flush` renvoie les orphelines avec la date du nom.
- [ ] **Step 2: Lancer, vérifier l'échec.**
- [ ] **Step 3: Implémenter `metadata.ts`** — parsing JSON tolérant ; table des variantes de nom ; `Pairer` avec deux `Map` (photos en attente, JSON en attente) appariées par nom normalisé.
- [ ] **Step 4: Lancer, vérifier le succès.**
- [ ] **Step 5: Commit** — `feat(engine): sidecar pairing and metadata extraction`.

---

### Task 4 : Application date/GPS avec exiftool

**Files:**
- Create: `src/main/engine/exif.ts`
- Test: `test/engine/exif.test.ts`

**Interfaces:**
- Consumes: `Sidecar` (Task 3).
- Produces :
  - `async function readDateGps(file: string): Promise<{ hasDate: boolean; hasGps: boolean }>`.
  - `async function applyMetadata(file: string, meta: Sidecar): Promise<void>` — écrit `DateTimeOriginal`/`CreateDate` depuis `takenTimestamp` et `GPSLatitude`/`GPSLongitude` depuis `lat/lon` **uniquement si absents** du fichier ; n'écrit rien pour un champ déjà présent ou un GPS absent du sidecar.
  - `closeExif(): Promise<void>` — ferme le process exiftool partagé.

- [ ] **Step 1: Écrire le test qui échoue**

```ts
test("écrit date et GPS sur un JPEG qui n'en a pas, relus par exiftool", async () => {
  const f = tmpJpeg(jpegWithoutExif());
  await applyMetadata(f, { takenTimestamp: 1451606400, lat: 48.8584, lon: 2.2945 });
  const got = await readDateGps(f);
  expect(got).toEqual({ hasDate: true, hasGps: true });
});
```

- [ ] **Step 2: Lancer, vérifier l'échec.**
- [ ] **Step 3: Installer `exiftool-vendored` et implémenter `exif.ts`** — un unique `ExifTool` partagé ; `applyMetadata` lit d'abord l'existant et ne pose que les champs manquants ; timestamp → chaîne `YYYY:MM:DD HH:MM:SS` UTC.
- [ ] **Step 4: Lancer, vérifier le succès.**
- [ ] **Step 5: Commit** — `feat(engine): restore date and GPS with exiftool`.

---

### Task 5 : Rangement (chemin de destination)

**Files:**
- Create: `src/main/engine/organize.ts`
- Test: `test/engine/organize.test.ts`

**Interfaces:**
- Produces: `destRelPath(opts: { srcPath: string; date?: number; layout: "year" | "year-month" | "original" }): string`.
  - `year` → `2016/a.jpg` ; `year-month` → `2016/01/a.jpg` ; `original` → chemin sous `Takeout/Google Photos/…` sans le préfixe `Takeout/Google Photos/`.
  - Sans date (layout year/year-month) → dossier `sans-date/`.

- [ ] **Step 1: Écrire les tests qui échouent** — un cas par layout + cas sans date.
- [ ] **Step 2: Lancer, vérifier l'échec.**
- [ ] **Step 3: Implémenter `organize.ts`** — pur, sans I/O.
- [ ] **Step 4: Lancer, vérifier le succès.**
- [ ] **Step 5: Commit** — `feat(engine): destination layout by year / year-month / original`.

---

### Task 6 : État SQLite et anti-doublon

**Files:**
- Create: `src/main/engine/store.ts`
- Test: `test/engine/store.test.ts`

**Interfaces:**
- Produces: `class Store` (ouvre un fichier SQLite via `node:sqlite`) :
  - `sentHash(dest: string, relPath: string): string | undefined`.
  - `recordSent(dest: string, relPath: string, sha256: string): void`.
  - `resolveName(dest: string, relPath: string, sha256: string): { relPath: string; already: boolean }` — même `relPath`+même hash → `already: true` (ne pas renvoyer) ; même `relPath`+hash différent → suffixe `-1`, `-2`… (jamais d'écrasement) ; nouveau → tel quel.
  - Schéma : table `sent(dest, rel_path, sha256, PRIMARY KEY(dest, rel_path))`, plus `parts(part_name, state)` et `photos_pending(...)` pour la reprise (Task 7).

- [ ] **Step 1: Écrire les tests qui échouent** — même contenu = `already` ; contenu différent = suffixe ; persistance après réouverture du fichier.
- [ ] **Step 2: Lancer, vérifier l'échec.**
- [ ] **Step 3: Implémenter `store.ts`.**
- [ ] **Step 4: Lancer, vérifier le succès.**
- [ ] **Step 5: Commit** — `feat(engine): SQLite state and per-destination dedupe`.

---

### Task 7 : Envoi rclone et pipeline

**Files:**
- Create: `src/main/engine/rclone.ts`, `src/main/engine/pipeline.ts`, `scripts/fetch-rclone.mjs`, `scripts/rclone.lock.json`
- Test: `test/engine/rclone.test.ts`, `test/engine/pipeline.test.ts`

**Interfaces:**
- Consumes: `readParts` (T2), `Pairer`/`parseSidecar` (T3), `applyMetadata`/`readDateGps` (T4), `destRelPath` (T5), `Store` (T6).
- Produces :
  - `fetch-rclone.mjs` : télécharge le binaire rclone officiel à la version figée dans `rclone.lock.json`, vérifie le SHA-256, extrait dans `rclone/<plateforme>/` (ignoré par git). Exporte `rcloneExecutable(platform)`.
  - `startRcd(exe): Promise<{ url: string; user: string; pass: string; stop(): Promise<void> }>` — `rclone rcd --rc-addr 127.0.0.1:0 --rc-user … --rc-pass …` (secrets aléatoires), lit le port réel.
  - `rcatFile(rcd, dest: Remote, relPath: string, stream: Readable): Promise<void>` via l'API `operations/…`/`rc` ; `stats(rcd)` via `core/stats`.
  - `runPipeline(opts: { partPaths; destinations: Destination[]; layout; store: Store; onProgress })` — pour chaque entrée : photo → fichier temporaire unique → exiftool si besoin → SHA-256 → pour chaque destination active : `resolveName` puis `rcat` ; JSON → `Pairer`. Une destination en échec → marquée « en attente », ses photos mises de côté (reprise), les autres continuent. Une part n'est effacée que si **toutes** les destinations actives ont reçu **toutes** ses photos ; si une destination est en attente, rien n'est supprimé.
- `Destination = { name: string; remote: Remote }` ; pour les tests, un remote « dossier local » (`:local:`) et un remote qu'on rend indisponible.

- [ ] **Step 1: Écrire les tests qui échouent**

```ts
test("une destination en échec met ses photos en attente sans bloquer l'autre, et empêche la suppression", async () => {
  const parts = writeParts(makeTakeoutParts(sampleEntries(), { partSize: 50_000 }));
  const ok = localDir(); const ko = localDir(); makeUnwritable(ko);
  const res = await runPipeline({ partPaths: parts, destinations: [dest("ok", ok), dest("ko", ko)], layout: "year", store: new Store(":memory:"), onProgress: () => {} });
  expect(filesIn(ok)).toContain("2016/a.jpg");
  expect(res.pending.get("ko")?.length).toBeGreaterThan(0);
  expect(res.deletedParts).toEqual([]); // rien supprimé tant que "ko" a échoué
});
```
  Plus : dédoublonnage inter-sauvegardes (relancer le pipeline → `already`, pas de renvoi) ; reprise (part marquée faite non retraitée).

- [ ] **Step 2: Lancer, vérifier l'échec.**
- [ ] **Step 3: Implémenter** `fetch-rclone.mjs` (calqué sur `fetch-chromium.mjs`), `rclone.ts`, puis `pipeline.ts`. rcd authentifié sur 127.0.0.1, secrets jamais journalisés.
- [ ] **Step 4: Lancer, vérifier le succès** — `npx vitest run test/engine/` (tout le moteur).
- [ ] **Step 5: Commit** — `feat(engine): rclone sender and streaming pipeline with pending destinations`.

---

### Task 8 : Pilote de téléchargement (Chromium → parts)

**Files:**
- Create: `src/main/google/download.ts`
- Test: `test/google/download.test.ts`
- Modify: `src/main/google/browser.ts` (export d'un helper d'ouverture de fenêtre connectée réutilisant `signin.ts`/`launchBrowser` si besoin)

**Interfaces:**
- Consumes: cookies du profil (via un contexte en canal privé, page vide, réseau coupé — comme la sonde), `runPipeline` (T7).
- Produces :
  - `parseArchive(html: string): { jobId: string; userId: string; partCount: number }` — depuis la page `manage/archive/<id>` (fixture HTML en test, pas de réseau).
  - `listExports(cookies): Promise<ExportInfo[]>` — `manage` : `{ jobId, product, state, availableUntil }`.
  - `downloadPart(win, { jobId, userId, index, spoolDir }): Promise<string>` — règle le dossier de téléchargement du profil, ouvre `…/takeout/download?j=&user=&i=`, attend que `*.crdownload` devienne `*.tgz`, renvoie le chemin. Ignore un `.crdownload` tant qu'il n'est pas renommé.
  - `runCampaign(win, exportInfo, engineOpts)` — enchaîne `downloadPart` i=0..N-1, passe chaque part à `runPipeline`, efface la part si le pipeline le permet, émet la progression.

- [ ] **Step 1: Écrire les tests qui échouent** — `parseArchive` sur une fixture HTML (job id, user id, nombre de parts) ; un test qui vérifie qu'un fichier `x.tgz.crdownload` seul dans le spool n'est pas renvoyé par la détection « part complète » tant qu'il n'est pas renommé en `x.tgz`.
- [ ] **Step 2: Lancer, vérifier l'échec.**
- [ ] **Step 3: Implémenter `download.ts`** — regex/sélecteurs isolés ici (règle n°3) ; attente par surveillance du dossier (fs.watch + repli polling).
- [ ] **Step 4: Lancer, vérifier le succès.**
- [ ] **Step 5: Commit** — `feat(google): download driver reading parts from the signed-in window`.

---

### Task 9 : Point d'entrée moteur + sonde d'intégration manuelle

**Files:**
- Create: `src/main/engine/index.ts` (ré-exports), `scripts/run-engine.ts` (dev, non testé : enchaîne connexion → campagne → dossier local, pour une vérification manuelle par Liam)
- Modify: `package.json` (scripts `fetch-rclone`, `engine`), `README.md`, `STATUS.md`, `CLAUDE.md`

**Interfaces:**
- Consumes: tout le moteur + `download.ts`.

- [ ] **Step 1** — `src/main/engine/index.ts` ré-exporte les API publiques. (Pas de test : simple ré-export.)
- [ ] **Step 2** — `scripts/run-engine.ts` : connexion (signin), `listExports`, choix du premier export Photos prêt, `runCampaign` vers un dossier local de test, affichage de la progression. Marqué dev, exclu du packaging.
- [ ] **Step 3** — `package.json` : `"fetch-rclone"`, `"engine": "tsx scripts/run-engine.ts"`. Mettre à jour `README.md` (section dev), `STATUS.md` (jalon 2 fait), `CLAUDE.md` (dossier `src/main/engine/`).
- [ ] **Step 4** — `npx tsc && npx vitest run` : tout vert.
- [ ] **Step 5: Commit** — `feat(engine): engine entry point and dev run script; docs`.

---

## Notes d'exécution

- Les Tasks 1–7 ne touchent **pas** Google : développement et tests entièrement hors ligne sur fixtures. Task 8 relie au Chromium connecté. La vérification sur le vrai export (837 Go / 21 parts) est une étape manuelle de Liam après Task 9, pas un test automatique.
- `ponytail:` la lecture se fait **part complète par part complète** (fichier renommé `.tgz`), pas pendant que le `.crdownload` grossit : pic disque = une part, code bien plus simple. Lecture « pendant l'écriture » = optimisation ultérieure si le pic d'une part gêne.
