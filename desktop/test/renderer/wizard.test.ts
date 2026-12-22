// @vitest-environment happy-dom
import { describe, it, expect, beforeEach } from "vitest";
import "../../src/renderer/wizard/wizard.js";
import type { TakeoutWizard } from "../../src/renderer/wizard/wizard.js";
import { createI18n } from "../../src/renderer/i18n.js";
import { fr } from "../../src/renderer/locales/fr.js";
import { en } from "../../src/renderer/locales/en.js";

function fakeApi(invoked: Array<[string, unknown]>, results: Record<string, unknown> = {}) {
  return {
    invoke: async (ch: string, p?: unknown) => { invoked.push([ch, p]); return results[ch] ?? null; },
    on: () => {},
  };
}

async function mount(api: ReturnType<typeof fakeApi>): Promise<TakeoutWizard> {
  const el = document.createElement("takeout-wizard") as TakeoutWizard;
  el.api = api;
  el.t = createI18n({ fr, en }, "fr").t;
  document.body.appendChild(el);
  await el.updateComplete;
  return el;
}

describe("takeout-wizard", () => {
  beforeEach(() => { document.body.innerHTML = ""; });

  it("montre l'étape de connexion en premier et avance avec Suivant", async () => {
    const invoked: Array<[string, unknown]> = [];
    const el = await mount(fakeApi(invoked));
    expect(el.shadowRoot!.textContent).toContain(fr["wizard.connect.title"]);
    el.next(); await el.updateComplete;
    expect(el.shadowRoot!.textContent).toContain(fr["wizard.what.title"]);
  });

  it("parcourt les 5 étapes jusqu'au récapitulatif", async () => {
    const el = await mount(fakeApi([], { "destinations/list": [{ name: "disque", kind: "local", fs: "/x" }] }));
    for (let i = 0; i < 4; i++) { el.next(); await el.updateComplete; }
    expect(el.step).toBe(4);
    expect(el.shadowRoot!.textContent).toContain(fr["wizard.recap.title"]);
  });

  it("l'étape destinations affiche une carte et le bouton Tester invoque destinations/test", async () => {
    const invoked: Array<[string, unknown]> = [];
    const el = await mount(fakeApi(invoked, { "destinations/list": [{ name: "disque", kind: "local", fs: "/x" }] }));
    el.step = 2; await el.updateComplete;
    expect(el.shadowRoot!.textContent).toContain("disque");
    const testBtn = el.shadowRoot!.querySelector<HTMLButtonElement>("[data-test-dest]");
    testBtn!.click(); await el.updateComplete;
    expect(invoked).toContainEqual(["destinations/test", { name: "disque" }]);
  });

  it("l'écran destinations permet d'ajouter une destination (destinations/save)", async () => {
    const invoked: Array<[string, unknown]> = [];
    const el = await mount(fakeApi(invoked, { "destinations/list": [] }));
    el.step = 2; await el.updateComplete;
    const name = el.shadowRoot!.querySelector<HTMLInputElement>("[data-new-name]")!;
    const fs = el.shadowRoot!.querySelector<HTMLInputElement>("[data-new-fs]")!;
    name.value = "mon-disque"; name.dispatchEvent(new Event("input"));
    fs.value = "/Volumes/Photos"; fs.dispatchEvent(new Event("input"));
    el.shadowRoot!.querySelector<HTMLButtonElement>("[data-add-dest]")!.click();
    await el.updateComplete; await Promise.resolve();
    expect(invoked.some(([ch, p]) => ch === "destinations/save" && (p as { name: string }).name === "mon-disque")).toBe(true);
  });

  it("Lancer enregistre le rangement choisi puis démarre la campagne", async () => {
    const invoked: Array<[string, unknown]> = [];
    const el = await mount(fakeApi(invoked, { "destinations/list": [{ name: "disque", kind: "local", fs: "/x" }] }));
    el.step = 4; el.layout = "year-month"; await el.updateComplete;
    const launch = el.shadowRoot!.querySelector<HTMLButtonElement>("[data-launch]");
    launch!.click(); await el.updateComplete; await Promise.resolve();
    // le réglage est persisté AVANT le démarrage (sinon le runner lirait le défaut)
    const iSet = invoked.findIndex(([ch, p]) => ch === "settings/set" && (p as { layout: string }).layout === "year-month");
    const iStart = invoked.findIndex(([ch]) => ch === "campaign/start");
    expect(iSet).toBeGreaterThanOrEqual(0);
    expect(iStart).toBeGreaterThan(iSet);
  });
});
