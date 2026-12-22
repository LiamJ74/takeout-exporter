import { describe, it, expect } from "vitest";
import { parseSidecar, sidecarNameFor, dateFromFilename, Pairer } from "../../src/main/engine/metadata.js";
import { sidecarJson } from "./fixtures.js";

describe("parseSidecar", () => {
  it("extrait date et coordonnées", () => {
    const s = parseSidecar(sidecarJson({ title: "a.jpg", takenTimestamp: 1451606400, lat: 48.8584, lon: 2.2945 }));
    expect(s).toEqual({ takenTimestamp: 1451606400, lat: 48.8584, lon: 2.2945 });
  });
  it("ignore un GPS 0,0", () => {
    const s = parseSidecar(sidecarJson({ title: "a.jpg", takenTimestamp: 1451606400, lat: 0, lon: 0 }));
    expect(s).toEqual({ takenTimestamp: 1451606400 });
  });
  it("renvoie null sur un JSON invalide", () => {
    expect(parseSidecar(Buffer.from("pas du json"))).toBeNull();
  });
});

describe("sidecarNameFor", () => {
  it("couvre les variantes de nom Takeout", () => {
    const names = sidecarNameFor("Takeout/Google Photos/Album/photo.jpg");
    expect(names).toContain("Takeout/Google Photos/Album/photo.jpg.json");
    expect(names).toContain("Takeout/Google Photos/Album/photo.jpg.supplemental-metadata.json");
  });
  it("gère le cas (1) : photo(1).jpg → photo.jpg(1).json", () => {
    expect(sidecarNameFor("Album/photo(1).jpg")).toContain("Album/photo.jpg(1).json");
  });
});

describe("dateFromFilename", () => {
  it("lit une date dans un nom de fichier", () => {
    expect(dateFromFilename("Album/IMG_20160101_120000.jpg")).toBe(Date.UTC(2016, 0, 1, 12, 0, 0) / 1000);
    expect(dateFromFilename("Album/2016-01-01.jpg")).toBe(Date.UTC(2016, 0, 1) / 1000);
  });
  it("renvoie undefined si aucune date", () => {
    expect(dateFromFilename("Album/sans-date.jpg")).toBeUndefined();
  });
});

describe("Pairer", () => {
  it("JSON reçu avant la photo : la photo sort appariée", () => {
    const p = new Pairer();
    expect(p.pushJson("Album/a.jpg.json", { takenTimestamp: 42 })).toBeUndefined(); // photo pas encore là
    expect(p.pushPhoto("Album/a.jpg")).toEqual({ matched: true, sidecar: { takenTimestamp: 42 } });
  });
  it("photo reçue avant son JSON : le JSON débloque la photo en attente", () => {
    const p = new Pairer();
    expect(p.pushPhoto("Album/b.jpg")).toEqual({ matched: false, sidecar: null });
    expect(p.pushJson("Album/b.jpg.supplemental-metadata.json", { takenTimestamp: 7 })).toBe("Album/b.jpg");
  });
  it("flush renvoie les photos restées orphelines", () => {
    const p = new Pairer();
    p.pushPhoto("Album/c.jpg");
    p.pushPhoto("Album/d.jpg");
    p.pushJson("Album/d.jpg.json", { takenTimestamp: 1 });
    expect(p.flush()).toEqual(["Album/c.jpg"]);
  });
});
