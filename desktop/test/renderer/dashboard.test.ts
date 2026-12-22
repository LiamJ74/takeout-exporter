// @vitest-environment happy-dom
import { describe, it, expect, beforeEach } from "vitest";
import "../../src/renderer/dashboard/dashboard.js";
import type { TakeoutDashboard } from "../../src/renderer/dashboard/dashboard.js";
import { createI18n } from "../../src/renderer/i18n.js";
import { fr } from "../../src/renderer/locales/fr.js";
import { en } from "../../src/renderer/locales/en.js";

function api(invoked: Array<[string, unknown]>) {
  let cb: ((d: unknown) => void) | null = null;
  return {
    invoke: async (ch: string, p?: unknown) => { invoked.push([ch, p]); return null; },
    on: (_e: string, f: (d: unknown) => void) => { cb = f; },
    push: (state: unknown) => cb?.(state),
  };
}

async function mount(a: ReturnType<typeof api>): Promise<TakeoutDashboard> {
  const el = document.createElement("takeout-dashboard") as TakeoutDashboard;
  el.api = a;
  el.t = createI18n({ fr, en }, "fr").t;
  document.body.appendChild(el);
  await el.updateComplete;
  return el;
}

describe("takeout-dashboard", () => {
  beforeEach(() => { document.body.innerHTML = ""; });

  it("affiche l'état poussé : phase et photos envoyées", async () => {
    const a = api([]);
    const el = await mount(a);
    a.push({ phase: "envoi", sent: 3, total: 10, perDest: [{ name: "disque", sent: 3, pending: 0, state: "envoi" }] });
    await el.updateComplete;
    expect(el.shadowRoot!.textContent).toContain(fr["dash.phase.envoi"]);
    expect(el.shadowRoot!.textContent).toContain("3");
    expect(el.shadowRoot!.textContent).toContain("disque");
  });

  it("montre une destination en attente", async () => {
    const a = api([]);
    const el = await mount(a);
    a.push({ phase: "envoi", sent: 1, total: 5, perDest: [{ name: "nas", sent: 0, pending: 4, state: "en attente" }] });
    await el.updateComplete;
    expect(el.shadowRoot!.textContent).toContain(fr["dash.state.waiting"]);
  });

  it("le bouton pause invoque campaign/pause", async () => {
    const invoked: Array<[string, unknown]> = [];
    const a = api(invoked);
    const el = await mount(a);
    a.push({ phase: "envoi", sent: 1, total: 5, perDest: [] });
    await el.updateComplete;
    el.shadowRoot!.querySelector<HTMLButtonElement>("[data-pause]")!.click();
    expect(invoked).toContainEqual(["campaign/pause", undefined]);
  });
});
