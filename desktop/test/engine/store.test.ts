import { describe, it, expect } from "vitest";
import { mkdtempSync, rmSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { Store } from "../../src/main/engine/store.js";

describe("Store — anti-doublon", () => {
  it("même chemin + même contenu = déjà envoyé (ne pas renvoyer)", () => {
    const s = new Store(":memory:");
    s.recordSent("disque", "2016/a.jpg", "hashA");
    expect(s.resolveName("disque", "2016/a.jpg", "hashA")).toEqual({ relPath: "2016/a.jpg", already: true });
  });
  it("même chemin + contenu différent = suffixe, jamais d'écrasement", () => {
    const s = new Store(":memory:");
    s.recordSent("disque", "2016/a.jpg", "hashA");
    expect(s.resolveName("disque", "2016/a.jpg", "hashB")).toEqual({ relPath: "2016/a-1.jpg", already: false });
    s.recordSent("disque", "2016/a-1.jpg", "hashB");
    expect(s.resolveName("disque", "2016/a.jpg", "hashC")).toEqual({ relPath: "2016/a-2.jpg", already: false });
  });
  it("nom neuf = tel quel", () => {
    const s = new Store(":memory:");
    expect(s.resolveName("disque", "2016/z.jpg", "h")).toEqual({ relPath: "2016/z.jpg", already: false });
  });
  it("chaque destination est indépendante", () => {
    const s = new Store(":memory:");
    s.recordSent("A", "x.jpg", "h1");
    expect(s.resolveName("B", "x.jpg", "h2")).toEqual({ relPath: "x.jpg", already: false });
  });
});

describe("Store — persistance et reprise", () => {
  it("l'état survit à la réouverture du fichier", () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-store-"));
    const f = join(dir, "state.db");
    const s1 = new Store(f);
    s1.recordSent("disque", "2016/a.jpg", "hashA");
    s1.close();
    const s2 = new Store(f);
    expect(s2.resolveName("disque", "2016/a.jpg", "hashA")).toEqual({ relPath: "2016/a.jpg", already: true });
    s2.close();
    rmSync(dir, { recursive: true, force: true });
  });
});
