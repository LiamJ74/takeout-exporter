import { describe, it, expect, afterAll } from "vitest";
import { mkdtempSync, writeFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { readDateGps, applyMetadata, closeExif } from "../../src/main/engine/exif.js";
import { jpegWithoutExif } from "./fixtures.js";

afterAll(async () => { await closeExif(); });

function tmpJpeg(): string {
  const dir = mkdtempSync(join(tmpdir(), "takeout-exif-"));
  const f = join(dir, "photo.jpg");
  writeFileSync(f, jpegWithoutExif());
  return f;
}

describe("exif", () => {
  it("écrit date et GPS sur un JPEG qui n'en a pas, relus par exiftool", async () => {
    const f = tmpJpeg();
    expect(await readDateGps(f)).toEqual({ hasDate: false, hasGps: false });
    await applyMetadata(f, { takenTimestamp: 1451606400, lat: 48.8584, lon: 2.2945 });
    expect(await readDateGps(f)).toEqual({ hasDate: true, hasGps: true });
    rmSync(f.replace(/photo\.jpg$/, ""), { recursive: true, force: true });
  }, 30_000);

  it("pose seulement la date quand le sidecar n'a pas de GPS", async () => {
    const f = tmpJpeg();
    await applyMetadata(f, { takenTimestamp: 1451606400 });
    expect(await readDateGps(f)).toEqual({ hasDate: true, hasGps: false });
    rmSync(f.replace(/photo\.jpg$/, ""), { recursive: true, force: true });
  }, 30_000);
});
