import { describe, it, expect } from "vitest";
import { resourceRoot } from "../../src/main/resources.js";

describe("resourceRoot", () => {
  it("empaqueté : depuis resourcesPath", () => {
    expect(resourceRoot({ packaged: true, resourcesPath: "/App/Contents/Resources", cwd: "/repo" })).toBe("/App/Contents/Resources");
  });
  it("dev : depuis le dossier de travail (dépôt)", () => {
    expect(resourceRoot({ packaged: false, resourcesPath: "/App/Contents/Resources", cwd: "/repo" })).toBe("/repo");
  });
});
