// Assistant de premier lancement en 5 écrans. HTML + CSS Material 3 maison (pas de @material/web).
// `api` (pont IPC) et `t` (i18n) sont injectés en propriétés pour rester testables en happy-dom.
import { LitElement, html, css, type PropertyValues } from "lit";
import { customElement, property, state } from "lit/decorators.js";

interface Api { invoke(channel: string, payload?: unknown): Promise<unknown>; on(event: string, cb: (data: unknown) => void): void; }
type T = (key: string, vars?: Record<string, string | number>) => string;
interface PublicDest { name: string; kind: string; fs: string }
export type Layout = "year" | "year-month" | "original";

@customElement("takeout-wizard")
export class TakeoutWizard extends LitElement {
  @property({ attribute: false }) api!: Api;
  @property({ attribute: false }) t!: T;
  @property({ type: Number }) step = 0;
  @property() layout: Layout = "year";
  @state() private destinations: PublicDest[] = [];
  @state() private signedIn = false;
  @state() private testResults: Record<string, string> = {};
  @state() private draft: { name: string; kind: string; fs: string; secret: string } = { name: "", kind: "local", fs: "", secret: "" };

  static styles = css`
    :host { display: block; font-family: system-ui, sans-serif; color: #1b1b1f; }
    .screen { max-width: 640px; margin: 0 auto; padding: 32px 24px 96px; }
    h2 { font-size: 1.6rem; font-weight: 500; margin: 0 0 24px; }
    .cards { display: grid; gap: 12px; }
    .card { border: 1px solid #c4c6d0; border-radius: 16px; padding: 16px 20px; display: flex; justify-content: space-between; align-items: center; }
    .card .meta { font-size: .85rem; color: #45464f; }
    .opt { display: flex; align-items: center; gap: 12px; padding: 12px 16px; border: 1px solid #c4c6d0; border-radius: 12px; margin-bottom: 8px; cursor: pointer; }
    .opt[aria-checked="true"] { border-color: #4355b9; background: #eef0ff; }
    button { font: inherit; border-radius: 20px; padding: 10px 24px; border: none; cursor: pointer; }
    .filled { background: #4355b9; color: #fff; }
    .tonal { background: #e0e2f5; color: #121735; }
    .text { background: transparent; color: #4355b9; }
    .bar { position: fixed; left: 0; right: 0; bottom: 0; display: flex; justify-content: space-between; padding: 16px 24px calc(16px + env(safe-area-inset-bottom, 0px)); background: #fff; border-top: 1px solid #e3e3e8; }
    .steps { display: flex; gap: 6px; justify-content: center; margin-bottom: 24px; }
    .dot { width: 8px; height: 8px; border-radius: 50%; background: #c4c6d0; }
    .dot.on { background: #4355b9; }
    .ok { color: #2e6b35; } .ko { color: #ba1a1a; }
  `;

  protected firstUpdated(_c: PropertyValues): void {
    void this.loadDestinations();
    this.api.on("account/state", (d) => { this.signedIn = Boolean((d as { signedIn?: boolean })?.signedIn); });
  }

  private async loadDestinations(): Promise<void> {
    this.destinations = (await this.api.invoke("destinations/list")) as PublicDest[] ?? [];
  }

  next(): void { if (this.step < 4) this.step++; }
  back(): void { if (this.step > 0) this.step--; }

  private async signIn(): Promise<void> {
    const r = (await this.api.invoke("account/signin")) as { signedIn?: boolean } | null;
    this.signedIn = Boolean(r?.signedIn);
  }

  private async addDest(): Promise<void> {
    if (!this.draft.name || !this.draft.fs) return;
    await this.api.invoke("destinations/save", { ...this.draft });
    this.draft = { name: "", kind: "local", fs: "", secret: "" };
    await this.loadDestinations();
  }

  private async testDest(name: string): Promise<void> {
    const r = (await this.api.invoke("destinations/test", { name })) as { ok?: boolean; message?: string } | null;
    this.testResults = { ...this.testResults, [name]: r?.ok ? "ok" : `ko:${r?.message ?? "échec"}` };
  }

  private async launch(): Promise<void> {
    // Persiste le rangement choisi AVANT de démarrer : le runner lit les réglages (settings), pas le payload.
    await this.api.invoke("settings/set", { layout: this.layout });
    await this.api.invoke("campaign/start", { layout: this.layout });
  }

  render() {
    const t = this.t;
    return html`
      <div class="screen">
        <div class="steps">${[0, 1, 2, 3, 4].map((i) => html`<span class="dot ${i <= this.step ? "on" : ""}"></span>`)}</div>
        ${this.renderStep()}
      </div>
      <div class="bar">
        <button class="text" ?disabled=${this.step === 0} @click=${() => this.back()}>${t("wizard.back")}</button>
        ${this.step < 4
          ? html`<button class="filled" @click=${() => this.next()}>${t("wizard.next")}</button>`
          : html`<button class="filled" data-launch @click=${() => this.launch()}>${t("wizard.launch")}</button>`}
      </div>`;
  }

  private renderStep() {
    const t = this.t;
    switch (this.step) {
      case 0:
        return html`<h2>${t("wizard.connect.title")}</h2>
          <button class="filled" @click=${() => this.signIn()}>${t("wizard.connect.cta")}</button>
          ${this.signedIn ? html`<p class="ok">✓</p>` : html`<p class="meta">${t("wizard.connect.detecting")}</p>`}`;
      case 1:
        return html`<h2>${t("wizard.what.title")}</h2>
          <div class="opt" aria-checked="true"><span>📷</span> ${t("wizard.what.photos")}</div>`;
      case 2:
        return html`<h2>${t("wizard.dest.title")}</h2>
          <div class="cards">
            ${this.destinations.map((d) => html`
              <div class="card">
                <div><div>${d.name}</div><div class="meta">${d.fs}</div>
                  ${this.testResults[d.name]?.startsWith("ok") ? html`<span class="ok">✓</span>` : ""}
                  ${this.testResults[d.name]?.startsWith("ko") ? html`<span class="ko">✕ ${this.testResults[d.name].slice(3)}</span>` : ""}
                </div>
                <button class="tonal" data-test-dest @click=${() => this.testDest(d.name)}>${t("wizard.dest.test")}</button>
              </div>`)}
          </div>
          <div class="card" style="flex-direction: column; align-items: stretch; gap: 10px; margin-top: 12px;">
            <input data-new-name placeholder="Nom" .value=${this.draft.name} @input=${(e: Event) => { this.draft = { ...this.draft, name: (e.target as HTMLInputElement).value }; }} />
            <input data-new-fs placeholder="Chemin ou remote rclone" .value=${this.draft.fs} @input=${(e: Event) => { this.draft = { ...this.draft, fs: (e.target as HTMLInputElement).value }; }} />
            <button class="filled" data-add-dest @click=${() => this.addDest()}>${t("wizard.dest.add")}</button>
          </div>`;
      case 3: {
        const opt = (value: Layout, key: string) => html`
          <div class="opt" role="radio" aria-checked=${this.layout === value} @click=${() => { this.layout = value; }}>${t(key)}</div>`;
        return html`<h2>${t("wizard.organize.title")}</h2>
          ${opt("year", "wizard.organize.year")} ${opt("year-month", "wizard.organize.yearMonth")} ${opt("original", "wizard.organize.original")}`;
      }
      default:
        return html`<h2>${t("wizard.recap.title")}</h2>
          <p class="meta">${t(`wizard.organize.${this.layout === "year-month" ? "yearMonth" : this.layout}`)}</p>
          <ul>${this.destinations.map((d) => html`<li>${d.name}</li>`)}</ul>`;
    }
  }
}

declare global { interface HTMLElementTagNameMap { "takeout-wizard": TakeoutWizard } }
