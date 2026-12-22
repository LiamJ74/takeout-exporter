import { describe, it, expect } from "vitest";
import { mkdtempSync, writeFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import type { Readable } from "node:stream";
import { makeTakeoutParts, jpegWithoutExif, sidecarJson } from "./fixtures.js";
import { readParts } from "../../src/main/engine/reader.js";

function writeParts(parts: Buffer[]): string[] {
  const dir = mkdtempSync(join(tmpdir(), "takeout-parts-"));
  return parts.map((p, i) => { const f = join(dir, `part-${i}.tgz`); writeFileSync(f, p); return f; });
}
async function toBuffer(s: Readable): Promise<Buffer> {
  const chunks: Buffer[] = [];
  for await (const c of s) chunks.push(c as Buffer);
  return Buffer.concat(chunks);
}

describe("readParts", () => {
  it("émet les entrées dans l'ordre, même à cheval sur deux parts", async () => {
    const parts = makeTakeoutParts([
      { path: "Takeout/Google Photos/Photos from 2016/a.jpg", bytes: Buffer.alloc(90_000, 1) },
      { path: "Takeout/Google Photos/Photos from 2016/b.jpg", bytes: Buffer.alloc(10, 2) },
    ], { partSize: 32_000 });
    expect(parts.length).toBeGreaterThan(1);
    const files = writeParts(parts);
    const got: Array<{ path: string; size: number }> = [];
    for await (const e of readParts(files)) { const buf = await toBuffer(e.stream); got.push({ path: e.path, size: buf.length }); }
    rmSync(files[0].replace(/part-0\.tgz$/, ""), { recursive: true, force: true });
    expect(got).toEqual([
      { path: "Takeout/Google Photos/Photos from 2016/a.jpg", size: 90_000 },
      { path: "Takeout/Google Photos/Photos from 2016/b.jpg", size: 10 },
    ]);
  });

  it("restitue le contenu exact d'une photo et de son JSON", async () => {
    const jpeg = jpegWithoutExif();
    const json = sidecarJson({ title: "a.jpg", takenTimestamp: 1451606400 });
    const files = writeParts(makeTakeoutParts([
      { path: "Takeout/Google Photos/Photos from 2016/a.jpg", bytes: jpeg },
      { path: "Takeout/Google Photos/Photos from 2016/a.jpg.json", bytes: json },
    ], { partSize: 512 }));
    const out = new Map<string, Buffer>();
    for await (const e of readParts(files)) out.set(e.path, await toBuffer(e.stream));
    rmSync(files[0].replace(/part-0\.tgz$/, ""), { recursive: true, force: true });
    expect(out.get("Takeout/Google Photos/Photos from 2016/a.jpg")).toEqual(jpeg);
    expect(out.get("Takeout/Google Photos/Photos from 2016/a.jpg.json")).toEqual(json);
  });
});
