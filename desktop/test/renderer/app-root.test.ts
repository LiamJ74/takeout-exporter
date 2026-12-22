// @vitest-environment happy-dom
import { describe, it, expect, beforeEach } from "vitest";
import "../../src/renderer/app-root.js";
import type { TakeoutAppRoot } from "../../src/renderer/app-root.js";
import { createI18n } from "../../src/renderer/i18n.js";
import { fr } from "../../src/renderer/locales/fr.js";
import { en } from "../../src/renderer/locales/en.js";

function api() {
  const handlers = new Map<string, Array<(d: unknown) => void>>();
  return {
    invoke: async () => null,
    on: (e: string, f: (d: unknown) => void) => { const l = handlers.get(e) ?? []; l.push(f); handlers.set(e, l); },
    push: (s: unknown) => { for (const f of handlers.get("campaign/state") ?? []) f(s); },
  };
}

async function mount(a: ReturnType<typeof api>): Promise<TakeoutAppRoot> {
  const el = document.createElement("takeout-app-root") as TakeoutAppRoot;
  el.api = a; el.t = createI18n({ fr, en }, "fr").t;
  document.body.appendChild(el);
  await el.updateComplete;
  return el;
}

describe("takeout-app-root", () => {
  beforeEach(() => { document.body.innerHTML = ""; });

  it("montre l'assistant au premier lancement", async () => {
    const el = await mount(api());
    expect(el.shadowRoot!.querySelector("takeout-wizard")).not.toBeNull();
    expect(el.shadowRoot!.querySelector("takeout-dashboard")).toBeNull();
  });

  it("bascule sur le dashboard quand une campagne démarre", async () => {
    const a = api();
    const el = await mount(a);
    a.push({ phase: "préparation", sent: 0, perDest: [] });
    await el.updateComplete;
    expect(el.shadowRoot!.querySelector("takeout-dashboard")).not.toBeNull();
  });
});
