// i18n minimal : langue système par défaut, repli EN, clé renvoyée telle quelle si absente (jamais `undefined`).
export type Dict = Record<string, string>;
export type Lang = "fr" | "en";

export interface I18n {
  lang: Lang;
  t(key: string, vars?: Record<string, string | number>): string;
}

export function detectLang(): Lang {
  try {
    return (typeof navigator !== "undefined" && navigator.language?.startsWith("fr")) ? "fr" : "en";
  } catch {
    return "en";
  }
}

export function createI18n(dicts: Record<Lang, Dict>, lang: Lang): I18n {
  const t = (key: string, vars?: Record<string, string | number>): string => {
    const raw = dicts[lang]?.[key] ?? dicts.en?.[key] ?? key;
    if (!vars) return raw;
    return raw.replace(/\{(\w+)\}/g, (_m, k: string) => (k in vars ? String(vars[k]) : `{${k}}`));
  };
  return { lang, t };
}
