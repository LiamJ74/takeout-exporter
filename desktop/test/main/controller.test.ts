import { describe, it, expect } from "vitest";
import { Campaign, testDestination, type CampaignState } from "../../src/main/controller.js";

describe("Campaign — machine à états", () => {
  it("émet les phases dans l'ordre et agrège la progression", async () => {
    const c = new Campaign();
    const seen: string[] = [];
    c.onState((s: CampaignState) => seen.push(s.phase));
    await c.run(async (ctl) => {
      ctl.setPhase("préparation");
      ctl.setPhase("prêt");
      ctl.setPhase("téléchargement");
      ctl.setProgress({ sent: 2, total: 5, perDest: [{ name: "disque", sent: 2, pending: 0, state: "envoi" }] });
      ctl.setPhase("terminé");
    });
    expect(seen).toEqual(["préparation", "préparation", "prêt", "téléchargement", "téléchargement", "terminé"]);
    expect(c.state.sent).toBe(2);
    expect(c.state.perDest).toEqual([{ name: "disque", sent: 2, pending: 0, state: "envoi" }]);
  });

  it("pause est visible par le runner (il peut s'arrêter d'enchaîner)", async () => {
    const c = new Campaign();
    let iterations = 0;
    await c.run(async (ctl) => {
      for (let i = 0; i < 5; i++) {
        if (ctl.isPaused) break;
        iterations++;
        if (i === 1) c.pause();
      }
    });
    expect(iterations).toBe(2); // s'arrête après la mise en pause
  });

  it("cancel est visible par le runner", async () => {
    const c = new Campaign();
    c.cancel();
    let ran = false;
    await c.run(async (ctl) => { if (!ctl.isCancelled) ran = true; });
    expect(ran).toBe(false);
  });
});

describe("testDestination", () => {
  it("renvoie ok sur une destination joignable", async () => {
    const rcd = { call: async () => ({}) } as never;
    const res = await testDestination(rcd, { name: "disque", kind: "local", fs: "/tmp/x" });
    expect(res.ok).toBe(true);
  });
  it("renvoie un échec lisible sur une destination injoignable", async () => {
    const rcd = { call: async () => { throw new Error("connexion refusée"); } } as never;
    const res = await testDestination(rcd, { name: "nas", kind: "sftp", fs: "sftp:nas:/x" });
    expect(res.ok).toBe(false);
    expect(res.message).toMatch(/connexion refusée/);
  });
});
