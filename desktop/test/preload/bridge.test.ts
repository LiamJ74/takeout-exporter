import { describe, it, expect, vi } from "vitest";
import { exposeApi, type MinimalIpc } from "../../src/preload/bridge.js";

function fakeIpc(): MinimalIpc & { invoked: Array<[string, unknown]>; listeners: Map<string, (data: unknown) => void> } {
  const invoked: Array<[string, unknown]> = [];
  const listeners = new Map<string, (data: unknown) => void>();
  return {
    invoked, listeners,
    invoke: async (ch: string, payload: unknown) => { invoked.push([ch, payload]); return `ok:${ch}`; },
    on: (ch: string, cb: (e: unknown, data: unknown) => void) => { listeners.set(ch, (d) => cb({}, d)); },
  };
}

describe("exposeApi", () => {
  it("n'expose que invoke et on", () => {
    const api = exposeApi(fakeIpc(), { invoke: ["settings/get"], events: ["campaign/state"] });
    expect(Object.keys(api).sort()).toEqual(["invoke", "on"]);
  });

  it("invoke relaie un canal autorisé", async () => {
    const ipc = fakeIpc();
    const api = exposeApi(ipc, { invoke: ["settings/get"], events: [] });
    expect(await api.invoke("settings/get", { k: 1 })).toBe("ok:settings/get");
    expect(ipc.invoked).toEqual([["settings/get", { k: 1 }]]);
  });

  it("invoke refuse un canal hors liste", async () => {
    const api = exposeApi(fakeIpc(), { invoke: ["settings/get"], events: [] });
    await expect(api.invoke("evil/exec", {})).rejects.toThrow(/canal/);
  });

  it("on refuse un évènement hors liste", () => {
    const api = exposeApi(fakeIpc(), { invoke: [], events: ["campaign/state"] });
    expect(() => api.on("evil/event", () => {})).toThrow(/évènement|evenement/i);
  });

  it("on relaie seulement la donnée, pas l'évènement Electron", () => {
    const ipc = fakeIpc();
    const api = exposeApi(ipc, { invoke: [], events: ["campaign/state"] });
    const received: unknown[] = [];
    api.on("campaign/state", (d) => received.push(d));
    ipc.listeners.get("campaign/state")!({ phase: "envoi" });
    expect(received).toEqual([{ phase: "envoi" }]);
  });
});
