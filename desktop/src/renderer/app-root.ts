// Composant racine : montre l'assistant au premier lancement, le dashboard dès qu'une campagne est lancée.
import { LitElement, html } from "lit";
import { customElement, property, state } from "lit/decorators.js";
import "./wizard/wizard.js";
import "./dashboard/dashboard.js";

interface Api { invoke(channel: string, payload?: unknown): Promise<unknown>; on(event: string, cb: (data: unknown) => void): void; }
type T = (key: string, vars?: Record<string, string | number>) => string;

@customElement("takeout-app-root")
export class TakeoutAppRoot extends LitElement {
  @property({ attribute: false }) api!: Api;
  @property({ attribute: false }) t!: T;
  @state() private hasCampaign = false;

  connectedCallback(): void {
    super.connectedCallback();
    this.api?.on("campaign/state", () => { this.hasCampaign = true; });
  }

  render() {
    return this.hasCampaign
      ? html`<takeout-dashboard .api=${this.api} .t=${this.t}></takeout-dashboard>`
      : html`<takeout-wizard .api=${this.api} .t=${this.t}></takeout-wizard>`;
  }
}

declare global { interface HTMLElementTagNameMap { "takeout-app-root": TakeoutAppRoot } }
