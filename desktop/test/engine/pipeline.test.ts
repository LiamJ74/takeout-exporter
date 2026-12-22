import { describe, it, expect } from "vitest";
import { mkdtempSync, writeFileSync, rmSync, existsSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { makeTakeoutParts, jpegWithoutExif, sidecarJson } from "./fixtures.js";
import { Store } from "../../src/main/engine/store.js";
import { runPipeline, type Sender } from "../../src/main/engine/pipeline.js";
import { closeExif } from "../../src/main/engine/exif.js";
import { afterAll } from "vitest";

afterAll(async () => { await closeExif(); });

function writeParts(parts: Buffer[]): { files: string[]; dir: string } {
  const dir = mkdtempSync(join(tmpdir(), "takeout-pl-"));
  const files = parts.map((p, i) => { const f = join(dir, `part-${i}.tgz`); writeFileSync(f, p); return f; });
  return { files, dir };
}

/** Envoyeur factice : écrit un marqueur par (dest, relPath) ; certaines destinations échouent. */
function fakeSender(failing: Set<string>): { sender: Sender; got: Map<string, string[]> } {
  const got = new Map<string, string[]>();
  const sender: Sender = {
    async sendFile(dest, relPath) {
      if (failing.has(dest.name)) throw new Error(`destination ${dest.name} indisponible`);
      const list = got.get(dest.name) ?? []; list.push(relPath); got.set(dest.name, list);
    },
  };
  return { sender, got };
}

const sample = () => [
  { path: "Takeout/Google Photos/Photos from 2016/a.jpg", bytes: jpegWithoutExif() },
  { path: "Takeout/Google Photos/Photos from 2016/a.jpg.json", bytes: sidecarJson({ title: "a.jpg", takenTimestamp: Date.UTC(2016, 0, 1) / 1000, lat: 48.8, lon: 2.3 }) },
];

describe("runPipeline", () => {
  it("envoie les photos (pas le .tgz) rangées par année, à chaque destination active", async () => {
    const { files, dir } = writeParts(makeTakeoutParts(sample(), { partSize: 600 }));
    const { sender, got } = fakeSender(new Set());
    const res = await runPipeline({ partPaths: files, destinations: [{ name: "disque" }, { name: "nas" }], layout: "year", store: new Store(":memory:"), sender, onProgress: () => {} });
    rmSync(dir, { recursive: true, force: true });
    expect(got.get("disque")).toEqual(["2016/a.jpg"]);
    expect(got.get("nas")).toEqual(["2016/a.jpg"]);
    expect(res.canDeleteParts).toBe(true);
    expect(res.sent).toBe(1);
  });

  it("une destination en échec met ses photos en attente sans bloquer l'autre, et interdit la suppression", async () => {
    const { files, dir } = writeParts(makeTakeoutParts(sample(), { partSize: 600 }));
    const { sender, got } = fakeSender(new Set(["ko"]));
    const res = await runPipeline({ partPaths: files, destinations: [{ name: "ok" }, { name: "ko" }], layout: "year", store: new Store(":memory:"), sender, onProgress: () => {} });
    rmSync(dir, { recursive: true, force: true });
    expect(got.get("ok")).toEqual(["2016/a.jpg"]);
    expect(res.pending.get("ko")?.length).toBeGreaterThan(0);
    expect(res.canDeleteParts).toBe(false);
  });

  it("anti-doublon entre deux sauvegardes : la deuxième passe ne renvoie rien", async () => {
    const store = new Store(":memory:");
    const run = async () => {
      const { files, dir } = writeParts(makeTakeoutParts(sample(), { partSize: 600 }));
      const { sender, got } = fakeSender(new Set());
      const res = await runPipeline({ partPaths: files, destinations: [{ name: "disque" }], layout: "year", store, sender, onProgress: () => {} });
      rmSync(dir, { recursive: true, force: true });
      return { got, res };
    };
    const first = await run();
    expect(first.got.get("disque")).toEqual(["2016/a.jpg"]);
    const second = await run();
    expect(second.got.get("disque") ?? []).toEqual([]); // déjà envoyé
    expect(second.res.sent).toBe(0);
  });

  it("ne remplace jamais un fichier déjà présent à destination (suffixe)", async () => {
    const { files, dir } = writeParts(makeTakeoutParts(sample(), { partSize: 600 }));
    const got = new Map<string, string[]>();
    const present = new Set(["2016/a.jpg"]); // fichier déjà là, inconnu de notre base
    const sender: Sender = {
      async exists(_d, rel) { return present.has(rel); },
      async sendFile(d, rel) { const l = got.get(d.name) ?? []; l.push(rel); got.set(d.name, l); },
    };
    await runPipeline({ partPaths: files, destinations: [{ name: "disque" }], layout: "year", store: new Store(":memory:"), sender, onProgress: () => {} });
    rmSync(dir, { recursive: true, force: true });
    expect(got.get("disque")).toEqual(["2016/a-1.jpg"]); // suffixé, l'existant n'est pas écrasé
  });

  it("photo sans sidecar : date déduite du nom de fichier en fin d'export", async () => {
    const entries = [{ path: "Takeout/Google Photos/Photos from 2018/IMG_20180704_101500.jpg", bytes: jpegWithoutExif() }];
    const { files, dir } = writeParts(makeTakeoutParts(entries, { partSize: 600 }));
    const { sender, got } = fakeSender(new Set());
    await runPipeline({ partPaths: files, destinations: [{ name: "disque" }], layout: "year", store: new Store(":memory:"), sender, onProgress: () => {} });
    rmSync(dir, { recursive: true, force: true });
    expect(got.get("disque")).toEqual(["2018/IMG_20180704_101500.jpg"]);
  });
});
