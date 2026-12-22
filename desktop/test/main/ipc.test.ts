import { describe, it, expect } from "vitest";
import { createRouter } from "../../src/main/ipc.js";

describe("createRouter", () => {
  it("appelle le bon handler et renvoie sa valeur", async () => {
    const r = createRouter(
      { "settings/get": async (p) => ({ echo: p }) },
      { "settings/get": (p) => typeof p === "object" },
    );
    expect(await r.handle("settings/get", { k: 1 })).toEqual({ echo: { k: 1 } });
  });

  it("rejette un canal inconnu", async () => {
    const r = createRouter({ "settings/get": async () => 1 }, {});
    await expect(r.handle("evil/exec" as never, {})).rejects.toThrow(/canal inconnu/);
  });

  it("rejette un payload invalide avant d'appeler le handler", async () => {
    let called = false;
    const r = createRouter(
      { "destinations/save": async () => { called = true; return 1; } },
      { "destinations/save": (p) => typeof p === "object" && p !== null && typeof (p as { name?: unknown }).name === "string" },
    );
    await expect(r.handle("destinations/save", { name: 123 })).rejects.toThrow(/arguments invalides/);
    expect(called).toBe(false);
  });

  it("sans validateur, accepte n'importe quel payload pour un canal connu", async () => {
    const r = createRouter({ "campaign/pause": async () => "ok" }, {});
    expect(await r.handle("campaign/pause", undefined)).toBe("ok");
  });
});
