import { describe, it, expect } from "vitest";
import { writeFileSync, mkdtempSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { verifySha256, chromiumExecutable } from "../scripts/fetch-chromium.mjs";

describe("fetch-chromium", () => {
  const f = join(mkdtempSync(join(tmpdir(), "takeout-")), "abc");
  writeFileSync(f, "abc");

  it("accepte le bon SHA-256", async () => {
    await expect(verifySha256(f, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")).resolves.toBeUndefined();
  });

  it("refuse un SHA-256 différent (archive modifiée)", async () => {
    await expect(verifySha256(f, "0".repeat(64))).rejects.toThrow(/sha256 mismatch/);
  });

  it("donne le chemin de l'exécutable par plateforme", () => {
    expect(chromiumExecutable("Mac_Arm")).toMatch(/Chromium\.app\/Contents\/MacOS\/Chromium$/);
    expect(chromiumExecutable("Win_x64")).toMatch(/chrome-win[\\/]chrome\.exe$/);
    expect(chromiumExecutable("Linux_x64")).toMatch(/chrome-linux[\\/]chrome$/);
  });
});
