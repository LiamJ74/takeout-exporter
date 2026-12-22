import { describe, it, expect } from "vitest";
import { mkdtempSync, writeFileSync, renameSync, rmSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { existsSync, readdirSync } from "node:fs";
import { parseArchive, parseManage, waitForCompletePart, runCampaign } from "../../src/main/google/download.js";
import { Store } from "../../src/main/engine/store.js";
import type { Sender } from "../../src/main/engine/pipeline.js";
import { closeExif } from "../../src/main/engine/exif.js";
import { makeTakeoutParts, jpegWithoutExif, sidecarJson } from "../engine/fixtures.js";
import { afterAll } from "vitest";

afterAll(async () => { await closeExif(); });

const ARCHIVE_HTML = `
<ul jsname="archivelist">
  <li><a href="takeout/download?j=78b69b2f-c836-40b8-aa6c-130320cb1243&i=0&user=102277972565703459895&hl=en">Part 1</a></li>
  <li><a href="takeout/download?j=78b69b2f-c836-40b8-aa6c-130320cb1243&i=1&user=102277972565703459895&hl=en">Part 2</a></li>
  <li><a href="takeout/download?j=78b69b2f-c836-40b8-aa6c-130320cb1243&i=2&user=102277972565703459895&hl=en">Part 3</a></li>
</ul>`;

const MANAGE_HTML = `
<ul jsname="archivelist">
  <li><a href=./manage/archive/78b69b2f-c836-40b8-aa6c-130320cb1243><div class="mMsbvc">Google Photos</div><div>Completed</div></a></li>
</ul>`;

describe("parseArchive", () => {
  it("extrait jobId, userId et le nombre de parts", () => {
    expect(parseArchive(ARCHIVE_HTML)).toEqual({
      jobId: "78b69b2f-c836-40b8-aa6c-130320cb1243",
      userId: "102277972565703459895",
      partCount: 3,
    });
  });
  it("renvoie null si aucune part", () => {
    expect(parseArchive("<html></html>")).toBeNull();
  });
});

describe("parseManage", () => {
  it("liste les exports avec leur produit et état", () => {
    const list = parseManage(MANAGE_HTML);
    expect(list).toEqual([{ jobId: "78b69b2f-c836-40b8-aa6c-130320cb1243", product: "Google Photos", completed: true }]);
  });
});

describe("waitForCompletePart", () => {
  it("ignore un .crdownload tant qu'il n'est pas renommé en fichier final", async () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-spool-"));
    const partial = join(dir, "takeout-006.tgz.crdownload");
    writeFileSync(partial, "en cours");
    const found = waitForCompletePart(dir, { timeoutMs: 3_000, pollMs: 50 });
    // au bout d'un moment, Chromium renomme le .crdownload en .tgz
    setTimeout(() => renameSync(partial, join(dir, "takeout-006.tgz")), 300);
    expect(await found).toBe(join(dir, "takeout-006.tgz"));
    rmSync(dir, { recursive: true, force: true });
  }, 10_000);

  it("expire si aucun fichier final n'apparaît", async () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-spool-"));
    writeFileSync(join(dir, "x.tgz.crdownload"), "en cours");
    await expect(waitForCompletePart(dir, { timeoutMs: 400, pollMs: 50 })).rejects.toThrow(/délai/);
    rmSync(dir, { recursive: true, force: true });
  }, 10_000);

  it("ignore une part déjà présente et n'accepte qu'un nouveau fichier (anti-course)", async () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-spool-"));
    writeFileSync(join(dir, "part-precedente.tgz"), "ancienne"); // part i encore là
    const found = waitForCompletePart(dir, { timeoutMs: 3_000, pollMs: 50, ignore: new Set(["part-precedente.tgz"]) });
    setTimeout(() => writeFileSync(join(dir, "part-nouvelle.tgz"), "nouvelle"), 300);
    expect(await found).toBe(join(dir, "part-nouvelle.tgz"));
    rmSync(dir, { recursive: true, force: true });
  }, 10_000);
});

/** Écrit les parts dans un dossier et renvoie une fonction fetchPart(i). */
function spooledParts(parts: Buffer[]): { dir: string; fetchPart: (i: number) => Promise<string> } {
  const dir = mkdtempSync(join(tmpdir(), "takeout-camp-"));
  const paths = parts.map((p, i) => { const f = join(dir, `part-${i}.tgz`); writeFileSync(f, p); return f; });
  return { dir, fetchPart: async (i) => paths[i] };
}

describe("runCampaign", () => {
  const entries = [
    { path: "Takeout/Google Photos/Photos from 2016/a.jpg", bytes: jpegWithoutExif() },
    { path: "Takeout/Google Photos/Photos from 2016/a.jpg.json", bytes: sidecarJson({ title: "a.jpg", takenTimestamp: Date.UTC(2016, 0, 1) / 1000 }) },
    { path: "Takeout/Google Photos/Photos from 2017/b.jpg", bytes: jpegWithoutExif() },
    { path: "Takeout/Google Photos/Photos from 2017/b.jpg.json", bytes: sidecarJson({ title: "b.jpg", takenTimestamp: Date.UTC(2017, 5, 1) / 1000 }) },
  ];
  const okSender = (got: string[]): Sender => ({ async sendFile(_d, rel) { got.push(rel); } });

  it("lit les parts en flux, envoie les photos, et efface chaque part lue", async () => {
    const parts = makeTakeoutParts(entries, { partSize: 700 });
    expect(parts.length).toBeGreaterThan(2);
    const { dir, fetchPart } = spooledParts(parts);
    const got: string[] = [];
    const res = await runCampaign({ info: { jobId: "j", userId: "u", partCount: parts.length }, fetchPart, destinations: [{ name: "disque" }], layout: "year", store: new Store(":memory:"), sender: okSender(got) });
    expect(got.sort()).toEqual(["2016/a.jpg", "2017/b.jpg"]);
    expect(res.canDeleteParts).toBe(true);
    // toutes les parts effacées au fil de l'eau
    for (let i = 0; i < parts.length; i++) expect(existsSync(join(dir, `part-${i}.tgz`))).toBe(false);
    rmSync(dir, { recursive: true, force: true });
  }, 20_000);

  it("garde les fichiers temporaires des photos non envoyées quand une destination échoue", async () => {
    const parts = makeTakeoutParts(entries, { partSize: 700 });
    const { dir, fetchPart } = spooledParts(parts);
    const tmp = mkdtempSync(join(tmpdir(), "takeout-tmp-"));
    const koSender: Sender = { async sendFile(d) { throw new Error(`${d.name} KO`); } };
    const res = await runCampaign({ info: { jobId: "j", userId: "u", partCount: parts.length }, fetchPart, destinations: [{ name: "ko" }], layout: "year", store: new Store(":memory:"), sender: koSender, tmpDir: tmp });
    expect(res.canDeleteParts).toBe(false);
    expect(res.pending.get("ko")?.length).toBeGreaterThan(0);
    // la donnée non livrée est conservée dans les fichiers temporaires (pas d'effacement tant qu'une destination a échoué)
    expect(readdirSync(tmp).length).toBeGreaterThan(0);
    rmSync(dir, { recursive: true, force: true });
    rmSync(tmp, { recursive: true, force: true });
  }, 20_000);
});
