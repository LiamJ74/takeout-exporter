import { describe, it, expect, afterAll } from "vitest";
import { existsSync, mkdtempSync, writeFileSync, readFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { startRcd, rcloneSender, rcdArgs } from "../../src/main/engine/rclone.js";
import { runPipeline } from "../../src/main/engine/pipeline.js";
import { Store } from "../../src/main/engine/store.js";
import { closeExif } from "../../src/main/engine/exif.js";
import { makeTakeoutParts, jpegWithoutExif, sidecarJson } from "./fixtures.js";
import { rcloneExecutable, currentRclonePlatform } from "../../scripts/fetch-rclone.mjs";

afterAll(async () => { await closeExif(); });

const exe = rcloneExecutable(currentRclonePlatform());

describe("rcdArgs", () => {
  it("ne met aucun secret dans la ligne de commande", () => {
    const args = rcdArgs(45678);
    expect(args).toContain("--rc-addr=127.0.0.1:45678");
    expect(args.some((a) => /--rc-pass|--rc-user/.test(a))).toBe(false); // identifiants passés par l'environnement
  });
});

describe.skipIf(!existsSync(exe))("rclone (binaire réel)", () => {
  it("rcd écoute sur 127.0.0.1 avec authentification et copie un fichier vers un dossier", async () => {
    const rcd = await startRcd(exe);
    try {
      expect(rcd.url).toMatch(/^http:\/\/127\.0\.0\.1:\d+$/);
      // sans auth → refus
      const noAuth = await fetch(`${rcd.url}/rc/noop`, { method: "POST" });
      expect(noAuth.status).toBe(401);

      const src = mkdtempSync(join(tmpdir(), "takeout-src-"));
      const dst = mkdtempSync(join(tmpdir(), "takeout-dst-"));
      writeFileSync(join(src, "photo.jpg"), "coucou");
      const sender = rcloneSender(rcd);
      await sender.sendFile({ name: "disque", fs: dst }, "2016/photo.jpg", join(src, "photo.jpg"));
      expect(readFileSync(join(dst, "2016", "photo.jpg"), "utf8")).toBe("coucou");

      const stats = await rcd.stats();
      expect(typeof stats.bytes).toBe("number");
      rmSync(src, { recursive: true, force: true });
      rmSync(dst, { recursive: true, force: true });
    } finally {
      await rcd.stop();
    }
  }, 30_000);

  it("pipeline réel : une photo rangée par année arrive dans le dossier (jamais le .tgz)", async () => {
    const rcd = await startRcd(exe);
    const dst = mkdtempSync(join(tmpdir(), "takeout-dst-"));
    const parts = mkdtempSync(join(tmpdir(), "takeout-parts-"));
    try {
      const data = makeTakeoutParts([
        { path: "Takeout/Google Photos/Photos from 2016/a.jpg", bytes: jpegWithoutExif() },
        { path: "Takeout/Google Photos/Photos from 2016/a.jpg.json", bytes: sidecarJson({ title: "a.jpg", takenTimestamp: Date.UTC(2016, 0, 1) / 1000, lat: 48.8, lon: 2.3 }) },
      ], { partSize: 700 });
      const files = data.map((p, i) => { const f = join(parts, `part-${i}.tgz`); writeFileSync(f, p); return f; });
      const res = await runPipeline({ partPaths: files, destinations: [{ name: "disque", fs: dst }], layout: "year", store: new Store(":memory:"), sender: rcloneSender(rcd), onProgress: () => {} });
      expect(res.sent).toBe(1);
      expect(existsSync(join(dst, "2016", "a.jpg"))).toBe(true);
      expect(existsSync(join(dst, "2016", "a.jpg.json"))).toBe(false); // le JSON n'est pas envoyé
    } finally {
      await rcd.stop();
      rmSync(dst, { recursive: true, force: true });
      rmSync(parts, { recursive: true, force: true });
    }
  }, 30_000);
});
