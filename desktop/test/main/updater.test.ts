import { describe, it, expect, vi } from "vitest";
import { setupUpdater } from "../../src/main/updater.js";

describe("setupUpdater", () => {
  it("ne vérifie rien si désactivé (dépôt privé / dev)", () => {
    const check = vi.fn();
    setupUpdater({ enabled: false, check });
    expect(check).not.toHaveBeenCalled();
  });
  it("vérifie les mises à jour si activé", () => {
    const check = vi.fn();
    setupUpdater({ enabled: true, check });
    expect(check).toHaveBeenCalledOnce();
  });
});
