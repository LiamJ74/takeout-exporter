// Contrôleur de campagne : machine à états qui traduit le déroulé (préparation → téléchargement → envoi →
// terminé) en un état poussé au rendu, et test de destination. Le « runner » (vrai moteur) est injecté,
// ce qui garde cette logique testable sans Google ni rclone.
import type { Rcd } from "./engine/rclone.js";
import type { Destination } from "./config.js";

export type Phase = "préparation" | "prêt" | "téléchargement" | "traitement" | "envoi" | "terminé" | "erreur";

export interface PerDest {
  name: string;
  sent: number;
  pending: number;
  state: "envoi" | "en attente" | "action requise" | "terminé";
}

export interface CampaignState {
  phase: Phase;
  sent: number;
  total?: number;
  perDest: PerDest[];
}

export interface CampaignControl {
  setPhase(phase: Phase): void;
  setProgress(p: { sent: number; total?: number; perDest: PerDest[] }): void;
  readonly isPaused: boolean;
  readonly isCancelled: boolean;
}

export class Campaign {
  state: CampaignState = { phase: "préparation", sent: 0, perDest: [] };
  private paused = false;
  private cancelled = false;
  private readonly listeners = new Set<(s: CampaignState) => void>();

  onState(cb: (s: CampaignState) => void): () => void {
    this.listeners.add(cb);
    cb(this.state);
    return () => this.listeners.delete(cb);
  }

  private emit(): void {
    for (const cb of this.listeners) cb(this.state);
  }

  pause(): void { this.paused = true; }
  resume(): void { this.paused = false; }
  cancel(): void { this.cancelled = true; }

  async run(runner: (ctl: CampaignControl) => Promise<void>): Promise<void> {
    const self = this;
    const ctl: CampaignControl = {
      setPhase(phase) { self.state = { ...self.state, phase }; self.emit(); },
      setProgress(p) { self.state = { ...self.state, sent: p.sent, total: p.total, perDest: p.perDest }; self.emit(); },
      get isPaused() { return self.paused; },
      get isCancelled() { return self.cancelled; },
    };
    try {
      await runner(ctl);
    } catch (e) {
      this.state = { ...this.state, phase: "erreur" };
      this.emit();
      throw e;
    }
  }
}

/** Teste qu'une destination répond (via rclone `operations/about`). Échec traduit en message lisible. */
export async function testDestination(rcd: Rcd, dest: Destination): Promise<{ ok: boolean; message: string }> {
  try {
    await rcd.call("operations/about", { fs: dest.fs });
    return { ok: true, message: "Destination accessible" };
  } catch (e) {
    return { ok: false, message: (e as Error).message };
  }
}
