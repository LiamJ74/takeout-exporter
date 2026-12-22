// Point d'entrée du rendu : construit i18n (langue persistée ou système), récupère le pont IPC (window.takeout) et les injecte dans la racine.
import "./app-root.js";
import type { TakeoutAppRoot } from "./app-root.js";
import { createI18n, detectLang, matchLang, RTL_LANGS, type Dict, type Lang } from "./i18n.js";
import { fr } from "./locales/fr.js";
import { en } from "./locales/en.js";
import { es } from "./locales/es.js";
import { pt } from "./locales/pt.js";
import { ptBR } from "./locales/pt-br.js";
import { it } from "./locales/it.js";
import { ro } from "./locales/ro.js";
import { de } from "./locales/de.js";
import { nl } from "./locales/nl.js";
import { sv } from "./locales/sv.js";
import { da } from "./locales/da.js";
import { nb } from "./locales/nb.js";
import { fi } from "./locales/fi.js";
import { ru } from "./locales/ru.js";
import { uk } from "./locales/uk.js";
import { pl } from "./locales/pl.js";
import { cs } from "./locales/cs.js";
import { el } from "./locales/el.js";
import { hu } from "./locales/hu.js";
import { tr } from "./locales/tr.js";
import { ar } from "./locales/ar.js";
import { he } from "./locales/he.js";
import { hi } from "./locales/hi.js";
import { th } from "./locales/th.js";
import { vi } from "./locales/vi.js";
import { id } from "./locales/id.js";
import { ja } from "./locales/ja.js";
import { ko } from "./locales/ko.js";
import { zhCN } from "./locales/zh-cn.js";
import { zhTW } from "./locales/zh-tw.js";

const DICTS: Record<Lang, Dict> = {
  fr, en, es, pt, "pt-BR": ptBR, it, ro, de, nl, sv, da, nb, fi,
  ru, uk, pl, cs, el, hu, tr, ar, he, hi, th, vi, id, ja, ko,
  "zh-CN": zhCN, "zh-TW": zhTW,
};

declare global {
  interface Window {
    takeout: { invoke(channel: string, payload?: unknown): Promise<unknown>; on(event: string, cb: (data: unknown) => void): void };
  }
}

async function start(): Promise<void> {
  // Langue : réglage persisté s'il existe, sinon langue du système.
  let lang = detectLang();
  try {
    const s = (await window.takeout.invoke("settings/get")) as { lang?: string } | null;
    if (s?.lang) lang = matchLang(s.lang);
  } catch { /* démarrage possible même sans réglages */ }

  document.documentElement.lang = lang;
  document.documentElement.dir = RTL_LANGS.has(lang) ? "rtl" : "ltr";

  const i18n = createI18n(DICTS, lang);
  const root = document.querySelector<TakeoutAppRoot>("takeout-app-root");
  if (root) { root.api = window.takeout; root.t = i18n.t; }
}

void start();
