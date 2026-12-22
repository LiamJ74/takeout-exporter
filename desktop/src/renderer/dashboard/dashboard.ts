// Dashboard : une carte par export avec frise d'état, progression et une ligne par destination.
// S'abonne à l'évènement "campaign/state" poussé par le processus principal.
import { LitElement, html, css } from "lit";
import { customElement, property, state } from "lit/decorators.js";

interface Api { invoke(channel: string, payload?: unknown): Promise<unknown>; on(event: string, cb: (data: unknown) => void): void; }
type T = (key: string, vars?: Record<string, string | number>) => string;
type Phase = "préparation" | "prêt" | "téléchargement" | "traitement" | "envoi" | "terminé" | "erreur";
interface PerDest { name: string; sent: number; pending: number; state: string }
interface CampaignState { phase: Phase; sent: number; total?: number; perDest: PerDest[] }

const PHASES: Phase[] = ["préparation", "prêt", "téléchargement", "traitement", "envoi", "terminé"];

@customElement("takeout-dashboard")
export class TakeoutDashboard extends LitElement {
  @property({ attribute: false }) api!: Api;
  @property({ attribute: false }) t!: T;
  @state() private s: CampaignState | null = null;

  static styles = css`
    :host { display: block; font-family: system-ui, sans-serif; color: #1b1b1f; }
    .wrap { max-width: 720px; margin: 0 auto; padding: 32px 24px; }
    .card { border: 1px solid #c4c6d0; border-radius: 20px; padding: 24px; }
    .timeline { display: flex; gap: 6px; margin: 16px 0; }
    .seg { flex: 1; height: 6px; border-radius: 3px; background: #e3e3e8; }
    .seg.on { background: #4355b9; }
    .phase { font-size: 1.1rem; font-weight: 500; }
    .count { color: #45464f; margin: 8px 0 16px; }
    .dest { display: flex; justify-content: space-between; padding: 10px 0; border-top: 1px solid #ececf0; }
    .waiting { color: #8a5a00; } .action { color: #ba1a1a; }
    .actions { display: flex; gap: 8px; margin-top: 20px; }
    button { font: inherit; border-radius: 20px; padding: 8px 20px; border: none; cursor: pointer; }
    .tonal { background: #e0e2f5; color: #121735; } .text { background: transparent; color: #4355b9; }
  `;

  connectedCallback(): void {
    super.connectedCallback();
    this.api?.on("campaign/state", (d) => { this.s = d as CampaignState; });
  }

  render() {
    const t = this.t;
    if (!this.s) return html`<div class="wrap"><p class="count">—</p></div>`;
    const idx = PHASES.indexOf(this.s.phase);
    return html`
      <div class="wrap"><div class="card">
        <div class="phase">${t(`dash.phase.${this.s.phase}`)}</div>
        <div class="timeline">${PHASES.map((_, i) => html`<span class="seg ${i <= idx ? "on" : ""}"></span>`)}</div>
        <div class="count">${t("dash.sent", { sent: this.s.sent, total: this.s.total ?? "—" })}</div>
        ${this.s.perDest.map((d) => html`
          <div class="dest">
            <span>${d.name}</span>
            <span class=${d.state === "en attente" ? "waiting" : d.state === "action requise" ? "action" : ""}>
              ${d.state === "en attente" ? t("dash.state.waiting") : d.state === "action requise" ? t("dash.state.action") : `${d.sent}`}
            </span>
          </div>`)}
        <div class="actions">
          <button class="tonal" data-pause @click=${() => this.api.invoke("campaign/pause")}>${t("dash.pause")}</button>
          <button class="text" data-cancel @click=${() => this.api.invoke("campaign/cancel")}>${t("dash.cancel")}</button>
        </div>
      </div></div>`;
  }
}

declare global { interface HTMLElementTagNameMap { "takeout-dashboard": TakeoutDashboard } }
