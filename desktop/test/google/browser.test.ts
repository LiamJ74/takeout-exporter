import { describe, it, expect } from "vitest";
import { existsSync, mkdtempSync, rmSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { execFileSync } from "node:child_process";
import { chromiumArgs, launchBrowser, type TakeoutBrowser } from "../../src/main/google/browser.js";
import { chromiumExecutable, currentPlatform } from "../../scripts/fetch-chromium.mjs";

describe("launchBrowser (erreurs)", () => {
  it("rejette proprement si l'exécutable est introuvable", async () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-profile-"));
    await expect(launchBrowser({ executable: "/nope/chrome", userDataDir: dir, url: "data:text/html,ok" })).rejects.toThrow(/introuvable/);
    rmSync(dir, { recursive: true, force: true });
  });
});

describe("chromiumArgs", () => {
  const args = chromiumArgs({ userDataDir: "/p", url: "https://x/" });
  it("contient les flags imposés", () => {
    for (const f of ["--user-data-dir=/p", "--remote-debugging-pipe", "--no-first-run", "--no-default-browser-check",
      "--disable-sync", "--disable-extensions", "--app=https://x/"]) {
      expect(args).toContain(f);
    }
  });
  it("n'ouvre aucun port de pilotage (canal privé seulement)", () => {
    expect(args.some((a) => a.startsWith("--remote-debugging-port") || a.startsWith("--remote-debugging-address"))).toBe(false);
  });
  it("évite la demande de trousseau de l'OS (bloque le réseau au 1er lancement sur macOS)", () => {
    expect(chromiumArgs({ userDataDir: "/p", url: "x", platform: "darwin" })).toContain("--use-mock-keychain");
    expect(chromiumArgs({ userDataDir: "/p", url: "x", platform: "linux" })).toContain("--password-store=basic");
    expect(chromiumArgs({ userDataDir: "/p", url: "x", platform: "win32" }).some((a) => a.includes("keychain") || a.includes("password-store"))).toBe(false);
  });
  it("n'active jamais le mode automatisation", () => {
    expect(args.some((a) => a.includes("enable-automation"))).toBe(false);
  });
});

const exe = chromiumExecutable(currentPlatform());

async function withBrowser(url: string, fn: (gb: TakeoutBrowser) => Promise<void>): Promise<void> {
  const dir = mkdtempSync(join(tmpdir(), "takeout-profile-"));
  const gb = await launchBrowser({ executable: exe, userDataDir: dir, url });
  try { await fn(gb); } finally {
    await gb.close();
    rmSync(dir, { recursive: true, force: true });
  }
}

describe.skipIf(!existsSync(exe))("launchBrowser (Chromium réel)", () => {
  it("bloque la navigation hors liste", async () => {
    await withBrowser("data:text/html,ok", async (gb) => {
      await expect(gb.context.pages()[0].goto("https://example.com/")).rejects.toThrow(/ERR_BLOCKED_BY_CLIENT/);
      expect(gb.blocked).toContain("https://example.com/");
    });
  }, 60_000);

  it.skipIf(process.platform === "win32")("n'écoute sur aucun port TCP", async () => {
    await withBrowser("data:text/html,ok", async (gb) => {
      const out = execFileSync("lsof", ["-a", "-p", String(gb.pid), "-iTCP", "-sTCP:LISTEN"], { encoding: "utf8" }).toString();
      expect(out.trim()).toBe("");
    }).catch((e) => {
      // lsof sort en code 1 quand il ne trouve rien : c'est le résultat attendu
      if ((e as { status?: number }).status !== 1) throw e;
    });
  }, 60_000);

  it("bloque un WebSocket vers un hôte hors liste", async () => {
    await withBrowser("data:text/html,ok", async (gb) => {
      const opened = await gb.context.pages()[0].evaluate(() => new Promise<boolean>((resolve) => {
        const ws = new WebSocket("wss://ws.postman-echo.com/raw");
        ws.onopen = () => resolve(true);
        ws.onerror = ws.onclose = () => resolve(false);
        setTimeout(() => resolve(false), 8_000);
      }));
      expect(opened).toBe(false);
      expect(gb.blocked).toContain("wss://ws.postman-echo.com/raw");
    });
  }, 60_000);

  it("bloque l'ouverture d'un fichier local (file://)", async () => {
    await withBrowser("data:text/html,ok", async (gb) => {
      const page = gb.context.pages()[0];
      await page.goto("file:///etc/hosts").catch(() => {});
      await expect.poll(() => page.url(), { timeout: 5_000 }).not.toMatch(/^file:/);
      expect(gb.blocked).toContain("file:///etc/hosts");
    });
  }, 60_000);

  it("referme une fenêtre ouverte par l'utilisateur (Cmd+N, nouvel onglet)", async () => {
    await withBrowser("data:text/html,ok", async (gb) => {
      const extra = await gb.context.newPage();
      await expect.poll(() => extra.isClosed(), { timeout: 10_000 }).toBe(true);
      expect(gb.context.pages().length).toBeGreaterThan(0);
    });
  }, 60_000);

  it("relance sur un profil encore tenu par un Chromium orphelin (ferme l'ancien)", async () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-profile-"));
    const old = await launchBrowser({ executable: exe, userDataDir: dir, url: "data:text/html,old" });
    const gb = await launchBrowser({ executable: exe, userDataDir: dir, url: "data:text/html,new" });
    try {
      expect(() => process.kill(old.pid!, 0)).toThrow();
      expect(gb.context.pages()[0].url()).toBe("data:text/html,new");
    } finally {
      await gb.close();
      await old.close();
      rmSync(dir, { recursive: true, force: true });
    }
  }, 60_000);

  it("deux close() simultanés attendent tous deux la fin de Chromium", async () => {
    const dir = mkdtempSync(join(tmpdir(), "takeout-profile-"));
    const gb = await launchBrowser({ executable: exe, userDataDir: dir, url: "data:text/html,ok" });
    expect(gb.pid).toBeGreaterThan(0);
    const first = gb.close();
    await gb.close();
    expect(() => process.kill(gb.pid!, 0)).toThrow();
    await first;
    rmSync(dir, { recursive: true, force: true });
  }, 60_000);
});
