// Point d'entrée du rendu : construit i18n, récupère le pont IPC (window.takeout) et les injecte dans la racine.
import "./app-root.js";
import type { TakeoutAppRoot } from "./app-root.js";
import { createI18n, detectLang } from "./i18n.js";
import { fr } from "./locales/fr.js";
import { en } from "./locales/en.js";

declare global {
  interface Window {
    takeout: { invoke(channel: string, payload?: unknown): Promise<unknown>; on(event: string, cb: (data: unknown) => void): void };
  }
}

const i18n = createI18n({ fr, en }, detectLang());
const root = document.querySelector<TakeoutAppRoot>("takeout-app-root");
if (root) { root.api = window.takeout; root.t = i18n.t; }
