import { describe, it, expect } from "vitest";
import { buildHandlers } from "../../src/main/handlers.js";
import { createRouter } from "../../src/main/ipc.js";
import { Config } from "../../src/main/config.js";
import { Campaign } from "../../src/main/controller.js";

function deps(overrides: Partial<Parameters<typeof buildHandlers>[0]> = {}) {
  const config = new Config(":memory:", { set() {}, get: () => undefined });
  const campaign = new Campaign();
  const emitted: Array<[string, unknown]> = [];
  const base = {
    config,
    campaign,
    emit: (event: string, data: unknown) => emitted.push([event, data]),
    accountStatus: async () => ({ signedIn: true }),
    signIn: async () => ({ signedIn: true }),
    testDest: async () => ({ ok: true, message: "ok" }),
    startRunner: async () => {},
  };
  return { deps: { ...base, ...overrides }, emitted, config, campaign };
}

describe("buildHandlers", () => {
  it("destinations/save persiste et renvoie la vue publique sans secret", async () => {
    const { deps: d } = deps();
    const { handlers, validators } = buildHandlers(d);
    const r = createRouter(handlers, validators);
    const list = await r.handle("destinations/save", { name: "nas", kind: "sftp", fs: "sftp:nas:/x", secret: "motdepasse" });
    expect(list).toEqual([{ name: "nas", kind: "sftp", fs: "sftp:nas:/x" }]);
    expect(JSON.stringify(list)).not.toContain("motdepasse");
  });

  it("destinations/save refuse un payload mal formé (validateur)", async () => {
    const { deps: d } = deps();
    const { handlers, validators } = buildHandlers(d);
    const r = createRouter(handlers, validators);
    await expect(r.handle("destinations/save", { name: 123 })).rejects.toThrow(/arguments invalides/);
  });

  it("destinations/test relaie le résultat", async () => {
    const { deps: d } = deps({ testDest: async () => ({ ok: false, message: "injoignable" }) });
    const { handlers, validators } = buildHandlers(d);
    const r = createRouter(handlers, validators);
    d.config.saveDestination({ name: "nas", kind: "sftp", fs: "x" });
    expect(await r.handle("destinations/test", { name: "nas" })).toEqual({ ok: false, message: "injoignable" });
  });

  it("campaign/start émet l'état de campagne au rendu", async () => {
    const { deps: d, emitted } = deps({ startRunner: async (ctl) => { ctl.setPhase("prêt"); ctl.setPhase("terminé"); } });
    const { handlers, validators } = buildHandlers(d);
    const r = createRouter(handlers, validators);
    await r.handle("campaign/start", {});
    const phases = emitted.filter(([e]) => e === "campaign/state").map(([, s]) => (s as { phase: string }).phase);
    expect(phases).toContain("terminé");
  });

  it("settings/get renvoie les réglages", async () => {
    const { deps: d } = deps();
    const { handlers, validators } = buildHandlers(d);
    const r = createRouter(handlers, validators);
    expect(await r.handle("settings/get", undefined)).toMatchObject({ layout: "year", lang: "fr" });
  });
});
