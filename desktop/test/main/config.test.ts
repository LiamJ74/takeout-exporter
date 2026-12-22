import { describe, it, expect } from "vitest";
import { mkdtempSync, rmSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { Config, type Secrets } from "../../src/main/config.js";

function memSecrets(): Secrets & { store: Map<string, string> } {
  const store = new Map<string, string>();
  return { store, set: (ref, v) => void store.set(ref, v), get: (ref) => store.get(ref) };
}

describe("Config", () => {
  it("publicDestination ne contient aucun secret", () => {
    const c = new Config(":memory:", memSecrets());
    c.saveDestination({ name: "nas", kind: "sftp", fs: "sftp:nas:/photos", secret: "motdepasse" });
    const pub = c.listDestinations().map((d) => c.publicDestination(d));
    expect(pub).toEqual([{ name: "nas", kind: "sftp", fs: "sftp:nas:/photos" }]);
    expect(JSON.stringify(pub)).not.toContain("motdepasse");
  });

  it("le secret va au trousseau, jamais dans SQLite", () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-cfg-"));
    const f = join(dir, "config.db");
    const secrets = memSecrets();
    const c = new Config(f, secrets);
    c.saveDestination({ name: "nas", kind: "sftp", fs: "sftp:nas:/x", secret: "motdepasse" });
    c.close();
    expect([...secrets.store.values()]).toContain("motdepasse"); // dans le trousseau
    expect(readFileSync(f).toString("latin1")).not.toContain("motdepasse"); // absent du fichier SQLite
    rmSync(dir, { recursive: true, force: true });
  });

  it("récupère le secret d'une destination via le trousseau", () => {
    const secrets = memSecrets();
    const c = new Config(":memory:", secrets);
    c.saveDestination({ name: "nas", kind: "sftp", fs: "x", secret: "motdepasse" });
    expect(c.secretOf("nas")).toBe("motdepasse");
  });

  it("settings : rangement, langue et planning persistent", () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-cfg-"));
    const f = join(dir, "config.db");
    const c1 = new Config(f, memSecrets());
    c1.setSettings({ layout: "year-month", lang: "en", everyTwoMonths: true });
    c1.close();
    const c2 = new Config(f, memSecrets());
    expect(c2.getSettings()).toMatchObject({ layout: "year-month", lang: "en", everyTwoMonths: true });
    c2.close();
    rmSync(dir, { recursive: true, force: true });
  });
});
