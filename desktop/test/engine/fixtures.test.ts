import { describe, it, expect } from "vitest";
import { gunzipSync } from "node:zlib";
import { extract } from "tar-stream";
import { makeTakeoutParts, sidecarJson, jpegWithoutExif } from "./fixtures.js";

/** Noms des entrées d'un flux tar en mémoire. */
async function listTarNames(tar: Buffer): Promise<string[]> {
  const names: string[] = [];
  const ex = extract();
  const done = new Promise<void>((resolve, reject) => {
    ex.on("entry", (header, stream, next) => { names.push(header.name); stream.on("end", next); stream.resume(); });
    ex.on("finish", resolve);
    ex.on("error", reject);
  });
  ex.end(tar);
  await done;
  return names;
}

describe("makeTakeoutParts", () => {
  it("chaque part est un gzip indépendant ; la concaténation des décompressions reforme le tar", async () => {
    const parts = makeTakeoutParts([
      { path: "Takeout/Google Photos/Photos from 2016/a.jpg", bytes: jpegWithoutExif() },
      { path: "Takeout/Google Photos/Photos from 2016/a.jpg.json", bytes: sidecarJson({ title: "a.jpg", takenTimestamp: 1451606400 }) },
    ], { partSize: 1024 });
    expect(parts.length).toBeGreaterThan(1);
    for (const p of parts) expect(p.subarray(0, 2)).toEqual(Buffer.from([0x1f, 0x8b])); // magie gzip
    const tar = Buffer.concat(parts.map((p) => gunzipSync(p)));
    const names = await listTarNames(tar);
    expect(names).toContain("Takeout/Google Photos/Photos from 2016/a.jpg");
    expect(names).toContain("Takeout/Google Photos/Photos from 2016/a.jpg.json");
  });

  it("une entrée à cheval sur deux parts se recompose", async () => {
    const big = { path: "Takeout/Google Photos/Photos from 2016/big.jpg", bytes: Buffer.alloc(100_000, 7) };
    const parts = makeTakeoutParts([big], { partSize: 40_000 });
    expect(parts.length).toBeGreaterThan(1);
    const tar = Buffer.concat(parts.map((p) => gunzipSync(p)));
    const names = await listTarNames(tar);
    expect(names).toContain("Takeout/Google Photos/Photos from 2016/big.jpg");
  });
});

describe("sidecarJson", () => {
  it("contient le timestamp et les coordonnées", () => {
    const j = JSON.parse(sidecarJson({ title: "a.jpg", takenTimestamp: 1451606400, lat: 48.8, lon: 2.3 }).toString());
    expect(j.title).toBe("a.jpg");
    expect(j.photoTakenTime.timestamp).toBe("1451606400");
    expect(j.geoData.latitude).toBeCloseTo(48.8);
  });
});
