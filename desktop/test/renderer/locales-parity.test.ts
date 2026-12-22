import { describe, it, expect } from "vitest";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { LANGS } from "../../src/renderer/i18n.js";

const DIR = join(__dirname, "../../src/renderer/locales");

/** Clés et placeholders ({x}) de chaque valeur d'un fichier de locale, lu comme texte. */
function parse(file: string): Map<string, string[]> {
  const src = readFileSync(join(DIR, file), "utf8");
  const out = new Map<string, string[]>();
  // "clé": "valeur" (valeur sur une seule ligne ; guillemets simples non échappés dans les valeurs)
  const re = /"([^"]+)"\s*:\s*"((?:[^"\\]|\\.)*)"/g;
  for (let m = re.exec(src); m; m = re.exec(src)) {
    const ph = (m[2].match(/\{\w+\}/g) ?? []).sort();
    out.set(m[1], ph);
  }
  return out;
}

const base = parse("en.ts");

describe("parité des locales", () => {
  const files = readdirSync(DIR).filter((f) => f.endsWith(".ts"));

  it("un fichier par langue déclarée (et rien de plus)", () => {
    const expected = new Set(LANGS.map((l) => `${l.toLowerCase()}.ts`));
    expect(new Set(files)).toEqual(expected);
  });

  it("en.ts a bien des clés", () => expect(base.size).toBeGreaterThan(50));

  for (const f of ["en.ts"]) void f; // garde l'ordre lisible
  it.each(readdirSync(DIR).filter((f) => f.endsWith(".ts") && f !== "en.ts"))(
    "%s : mêmes clés et mêmes placeholders qu'en.ts",
    (file) => {
      const loc = parse(file);
      expect([...loc.keys()].sort()).toEqual([...base.keys()].sort());
      for (const [k, ph] of base) expect(loc.get(k)).toEqual(ph);
    },
  );
});
