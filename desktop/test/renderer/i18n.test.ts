import { describe, it, expect } from "vitest";
import { createI18n } from "../../src/renderer/i18n.js";
import { fr } from "../../src/renderer/locales/fr.js";
import { en } from "../../src/renderer/locales/en.js";

describe("i18n", () => {
  it("rend FR et EN", () => {
    expect(createI18n({ fr, en }, "fr").t("wizard.launch")).toBe(fr["wizard.launch"]);
    expect(createI18n({ fr, en }, "en").t("wizard.launch")).toBe(en["wizard.launch"]);
  });
  it("interpole les variables", () => {
    const t = createI18n({ fr: { "p": "{n} photos" }, en: { "p": "{n} photos" } }, "fr").t;
    expect(t("p", { n: 5 })).toBe("5 photos");
  });
  it("repli EN si la clé manque dans la langue, puis la clé elle-même", () => {
    const i = createI18n({ fr: {}, en: { "only.en": "English" } }, "fr");
    expect(i.t("only.en")).toBe("English");
    expect(i.t("absente")).toBe("absente"); // jamais undefined
  });
  it("les dictionnaires fr et en ont les mêmes clés", () => {
    expect(Object.keys(fr).sort()).toEqual(Object.keys(en).sort());
  });
});
