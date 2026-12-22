import { describe, it, expect } from "vitest";
import { existsSync, mkdirSync, mkdtempSync, rmSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { execFileSync } from "node:child_process";
import { DatabaseSync } from "node:sqlite";
import { chromiumArgs } from "../../src/main/google/browser.js";
import { hasSessionCookie, openSignInWindow } from "../../src/main/google/signin.js";
import { chromiumExecutable, currentPlatform } from "../../scripts/fetch-chromium.mjs";

/** Profil factice avec une base de cookies au format Chromium (table cookies : host_key, name, …). */
function fakeProfile(rows: Array<[string, string]>, sub = "Network"): string {
  const dir = mkdtempSync(join(tmpdir(), "takeout-cookies-"));
  mkdirSync(join(dir, "Default", sub), { recursive: true });
  const db = new DatabaseSync(join(dir, "Default", sub, "Cookies"));
  db.exec("CREATE TABLE cookies (host_key TEXT, name TEXT, encrypted_value BLOB)");
  const ins = db.prepare("INSERT INTO cookies VALUES (?, ?, x'00')");
  for (const [h, n] of rows) ins.run(h, n);
  db.close();
  return dir;
}

describe("hasSessionCookie", () => {
  it("vrai avec un cookie de session des comptes", () => {
    const dir = fakeProfile([[".google.com", "SID"]]);
    expect(hasSessionCookie(dir)).toBe(true);
    rmSync(dir, { recursive: true, force: true });
  });
  it("vrai avec __Secure-1PSID, emplacement ancien (Default/Cookies)", () => {
    const dir = fakeProfile([[".google.com", "__Secure-1PSID"]], ".");
    expect(hasSessionCookie(dir)).toBe(true);
    rmSync(dir, { recursive: true, force: true });
  });
  it("faux sans cookie de session, ou sur un autre domaine", () => {
    const dir = fakeProfile([[".google.com", "NID"], [".evil.com", "SID"]]);
    expect(hasSessionCookie(dir)).toBe(false);
    rmSync(dir, { recursive: true, force: true });
  });
  it("faux si le profil n'a pas encore de base de cookies", () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-cookies-"));
    expect(hasSessionCookie(dir)).toBe(false);
    rmSync(dir, { recursive: true, force: true });
  });
});

describe("chromiumArgs sans pilotage", () => {
  it("n'a aucun canal de commande", () => {
    const args = chromiumArgs({ userDataDir: "/p", url: "https://x/", control: false });
    expect(args.some((a) => a.startsWith("--remote-debugging"))).toBe(false);
    expect(args).toContain("--app=https://x/");
    expect(args).toContain("--no-first-run");
  });
});

const exe = chromiumExecutable(currentPlatform());

describe.skipIf(!existsSync(exe))("openSignInWindow (Chromium réel)", () => {
  it("lance Chromium sans canal ni port, et rend la main à la fermeture", async () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-profile-"));
    const win = await openSignInWindow({ executable: exe, userDataDir: dir, url: "data:text/html,ok" });
    try {
      expect(win.pid).toBeGreaterThan(0);
      const cmd = execFileSync("ps", ["-o", "command=", "-p", String(win.pid)], { encoding: "utf8" });
      expect(cmd).not.toMatch(/remote-debugging/);
      const result = win.waitForSignIn({ timeoutMs: 30_000 });
      await win.close();
      expect(await result).toBe("closed");
    } finally {
      await win.close();
      rmSync(dir, { recursive: true, force: true });
    }
  }, 60_000);

  it("délai dépassé sans connexion", async () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-profile-"));
    const win = await openSignInWindow({ executable: exe, userDataDir: dir, url: "data:text/html,ok" });
    try {
      expect(await win.waitForSignIn({ timeoutMs: 1_000 })).toBe("timeout");
    } finally {
      await win.close();
      rmSync(dir, { recursive: true, force: true });
    }
  }, 60_000);
});
