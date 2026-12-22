import { describe, it, expect } from "vitest";
import { parseCreateTokens, buildCreateRequest, isCreateAccepted, decideExportAction } from "../../src/main/google/create.js";
import type { ExportInfo } from "../../src/main/google/download.js";

describe("parseCreateTokens", () => {
  it("extrait at/f.sid/bl de WIZ_global_data", () => {
    const html = `window.WIZ_global_data = {"SNlM0e":"AT_TOKEN","FdrFJe":"-99","cfb2h":"BL_7"};`;
    expect(parseCreateTokens(html)).toEqual({ at: "AT_TOKEN", fsid: "-99", bl: "BL_7" });
  });
  it("retourne null si un jeton manque", () => {
    expect(parseCreateTokens(`{"SNlM0e":"x","FdrFJe":"y"}`)).toBeNull();
  });
});

describe("buildCreateRequest", () => {
  const r = buildCreateRequest({ at: "A/B+c", fsid: "-42", bl: "BL1" }, 1073741824, 3);
  it("vise batchexecute avec rpcids + f.sid + bl + reqid", () => {
    expect(r.url).toContain("rpcids=U5lrKc");
    expect(r.url).toContain("f.sid=-42");
    expect(r.url).toContain("bl=BL1");
    expect(r.url).toContain("_reqid=3");
  });
  it("corps url-encodé avec f.req et at, splitBytes injecté", () => {
    expect(r.body.startsWith("f.req=")).toBe(true);
    expect(r.body).toContain("1073741824");
    expect(r.body).toContain("at=A%2FB%2Bc"); // '/' et '+' encodés
    expect(r.body).not.toContain("<splitBytes>");
  });
  it("en-têtes same-domain Takeout", () => {
    expect(r.headers["X-Same-Domain"]).toBe("1");
    expect(r.headers["Origin"]).toBe("https://takeout.google.com");
  });
});

describe("isCreateAccepted", () => {
  it("accepte un payload batchexecute", () => expect(isCreateAccepted(")]}'\n\n[[\"wrb.fr\"]]")).toBe(true));
  it("refuse une page HTML", () => expect(isCreateAccepted("<!doctype html><html>")).toBe(false));
  it("refuse une redirection connexion", () => expect(isCreateAccepted(")]}'accounts.google.com/signin")).toBe(false));
});

describe("decideExportAction", () => {
  const e = (jobId: string, product: string, completed: boolean): ExportInfo => ({ jobId, product, completed });
  it("aucun export → à créer", () => expect(decideExportAction([])).toEqual({ kind: "create-new" }));
  it("export photos en cours → en préparation", () =>
    expect(decideExportAction([e("j1", "Google Photos", false)])).toEqual({ kind: "preparing" }));
  it("export photos terminé → prêt (jobId)", () =>
    expect(decideExportAction([e("j9", "Google Photos", true)])).toEqual({ kind: "ready", jobId: "j9" }));
  it("ignore les autres produits", () =>
    expect(decideExportAction([e("j1", "Google Drive", true)])).toEqual({ kind: "create-new" }));
});
