// Mises à jour auto : prêtes mais inactives tant que le dépôt (ou un dépôt de releases) n'est pas public.
// La vraie vérification (electron-updater) est injectée pour rester testable.

/** Constante de pilotage : passera à true quand les releases seront publiques (décision de Liam). */
export const UPDATES_ENABLED = false;

export function setupUpdater(opts: { enabled: boolean; check: () => void }): void {
  if (opts.enabled) opts.check();
}
