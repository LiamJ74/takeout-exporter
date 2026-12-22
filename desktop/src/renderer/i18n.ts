// i18n minimal : langue système par défaut, repli EN, clé renvoyée telle quelle si absente (jamais `undefined`).
export type Dict = Record<string, string>;

/** Les 30 langues prises en charge (alignées sur l'app Android). */
export const LANGS = [
  "fr", "en", "es", "pt", "pt-BR", "it", "ro", "de", "nl", "sv", "da", "nb", "fi",
  "ru", "uk", "pl", "cs", "el", "hu", "tr", "ar", "he", "hi", "th", "vi", "id",
  "ja", "ko", "zh-CN", "zh-TW",
] as const;
export type Lang = (typeof LANGS)[number];

/** Endonyme (nom de la langue dans la langue elle-même), pour le sélecteur. */
export const LANG_NAMES: Record<Lang, string> = {
  fr: "Français", en: "English", es: "Español", pt: "Português", "pt-BR": "Português (Brasil)",
  it: "Italiano", ro: "Română", de: "Deutsch", nl: "Nederlands", sv: "Svenska", da: "Dansk",
  nb: "Norsk", fi: "Suomi", ru: "Русский", uk: "Українська", pl: "Polski", cs: "Čeština",
  el: "Ελληνικά", hu: "Magyar", tr: "Türkçe", ar: "العربية", he: "עברית", hi: "हिन्दी",
  th: "ไทย", vi: "Tiếng Việt", id: "Bahasa Indonesia", ja: "日本語", ko: "한국어",
  "zh-CN": "简体中文", "zh-TW": "繁體中文",
};

/** Langues à écriture de droite à gauche (pour `dir="rtl"`). */
export const RTL_LANGS: ReadonlySet<Lang> = new Set<Lang>(["ar", "he"]);

export interface I18n {
  lang: Lang;
  t(key: string, vars?: Record<string, string | number>): string;
}

const SET = new Set<string>(LANGS);

/** Associe une balise BCP47 à une de nos langues : exact, variante régionale connue, préfixe, sinon EN. */
export function matchLang(tag: string): Lang {
  if (!tag) return "en";
  if (SET.has(tag)) return tag as Lang;
  const lower = tag.toLowerCase();
  for (const l of LANGS) if (l.toLowerCase() === lower) return l;
  const base = lower.split("-")[0];
  if (base === "zh") return /tw|hant|hk|mo/.test(lower) ? "zh-TW" : "zh-CN";
  if (base === "pt") return lower.includes("br") ? "pt-BR" : "pt";
  if (SET.has(base)) return base as Lang;
  return "en";
}

export function detectLang(): Lang {
  try {
    return matchLang(typeof navigator !== "undefined" ? navigator.language ?? "" : "");
  } catch {
    return "en";
  }
}

export function createI18n(dicts: Partial<Record<Lang, Dict>>, lang: Lang): I18n {
  const t = (key: string, vars?: Record<string, string | number>): string => {
    const raw = dicts[lang]?.[key] ?? dicts.en?.[key] ?? key;
    if (!vars) return raw;
    return raw.replace(/\{(\w+)\}/g, (_m, k: string) => (k in vars ? String(vars[k]) : `{${k}}`));
  };
  return { lang, t };
}
