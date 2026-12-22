import { describe, it, expect } from "vitest";
import { destRelPath } from "../../src/main/engine/organize.js";

const src = "Takeout/Google Photos/Photos from 2016/a.jpg";
const date = Date.UTC(2016, 0, 15, 10, 0, 0) / 1000;

describe("destRelPath", () => {
  it("range par année", () => {
    expect(destRelPath({ srcPath: src, date, layout: "year" })).toBe("2016/a.jpg");
  });
  it("range par année/mois", () => {
    expect(destRelPath({ srcPath: src, date, layout: "year-month" })).toBe("2016/01/a.jpg");
  });
  it("garde la structure d'origine (album), sans le préfixe Takeout", () => {
    expect(destRelPath({ srcPath: src, layout: "original" })).toBe("Photos from 2016/a.jpg");
  });
  it("sans date : dossier sans-date", () => {
    expect(destRelPath({ srcPath: src, layout: "year" })).toBe("sans-date/a.jpg");
    expect(destRelPath({ srcPath: src, layout: "year-month" })).toBe("sans-date/a.jpg");
  });
});
