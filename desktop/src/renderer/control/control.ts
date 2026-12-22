// Centre de contrôle : une seule page en glassmorphism où l'on gère tout — compte, destinations, rangement, export.
// Remplace l'ancien assistant « 5 étapes puis dashboard caché ». S'appuie sur les tokens CSS globaux (index.html).
import { LitElement, html, css } from "lit";
import { customElement, property, state } from "lit/decorators.js";
import { DEST_TYPES } from "../dest-types.js";

interface Api { invoke(channel: string, payload?: unknown): Promise<unknown>; on(event: string, cb: (data: unknown) => void): void; }
type T = (key: string, vars?: Record<string, string | number>) => string;
type Layout = "year" | "year-month" | "original";
interface PublicDest { name: string; kind: string; fs: string }
type Phase = "préparation" | "prêt" | "téléchargement" | "traitement" | "envoi" | "terminé" | "erreur";
interface PerDest { name: string; sent: number; pending: number; state: string }
interface CampaignState { phase: Phase; sent: number; total?: number; perDest: PerDest[] }

const PHASES: Phase[] = ["préparation", "prêt", "téléchargement", "traitement", "envoi", "terminé"];

@customElement("takeout-control")
export class TakeoutControl extends LitElement {
  @property({ attribute: false }) api!: Api;
  @property({ attribute: false }) t!: T;

  @state() private signedIn = false;
  @state() private signinOpen = false;
  @state() private destinations: PublicDest[] = [];
  @state() private testResults: Record<string, string> = {};
  @state() private layout: Layout = "year";
  @state() private destType = "local";
  @state() private draft = { name: "", kind: "local", fs: "", secret: "" };
  @state() private campaign: CampaignState | null = null;

  static styles = css`
    :host { display: block; }
    .page { max-width: 1000px; margin: 0 auto; padding: 32px 24px calc(48px + env(safe-area-inset-bottom, 0px)); }

    header { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 28px; flex-wrap: wrap; }
    .brand h1 { margin: 0; font-size: 1.7rem; font-weight: 700; letter-spacing: -0.02em; }
    .brand p { margin: 4px 0 0; color: var(--text-dim); font-size: .95rem; }
    .chip { display: inline-flex; align-items: center; gap: 8px; padding: 8px 14px; border-radius: 999px;
      background: var(--glass-strong); border: 1px solid var(--glass-border); box-shadow: var(--glass-shadow);
      -webkit-backdrop-filter: blur(var(--blur)); backdrop-filter: blur(var(--blur)); font-weight: 600; font-size: .85rem; }
    .chip .led { width: 9px; height: 9px; border-radius: 50%; background: var(--text-faint); }
    .chip.on .led { background: var(--ok); box-shadow: 0 0 0 4px color-mix(in srgb, var(--ok) 22%, transparent); }

    .grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 20px; }
    .card { grid-column: span 2; background: var(--glass); border: 1px solid var(--glass-border); border-radius: var(--radius);
      box-shadow: var(--glass-shadow); padding: 24px 26px;
      -webkit-backdrop-filter: blur(var(--blur)) saturate(1.3); backdrop-filter: blur(var(--blur)) saturate(1.3); }
    .card.half { grid-column: span 1; }
    .card h2 { margin: 0 0 4px; font-size: 1.15rem; font-weight: 600; }
    .card .lead { margin: 0 0 18px; color: var(--text-dim); font-size: .92rem; }

    .row { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
    .grow { flex: 1; }
    .muted { color: var(--text-dim); } .faint { color: var(--text-faint); }
    .ok { color: var(--ok); } .warn { color: var(--warn); } .err { color: var(--err); }

    button { font: inherit; border: none; border-radius: var(--radius-sm); padding: 11px 22px; cursor: pointer; font-weight: 600;
      transition: transform .12s ease, box-shadow .2s ease, background .2s ease; }
    button:active { transform: scale(.97); }
    button:disabled { opacity: .5; cursor: not-allowed; }
    .filled { background: var(--accent); color: var(--accent-contrast); box-shadow: 0 6px 18px var(--accent-soft); }
    .filled:hover:not(:disabled) { background: var(--accent-strong); }
    .tonal { background: var(--accent-soft); color: var(--accent); }
    .ghost { background: transparent; color: var(--accent); }
    .big { padding: 15px 30px; font-size: 1.02rem; border-radius: 16px; }

    .grouplabel { font-size: .78rem; text-transform: uppercase; letter-spacing: .04em; color: var(--text-faint); font-weight: 700; margin: 16px 0 8px; }
    .types { display: grid; grid-template-columns: repeat(auto-fill, minmax(155px, 1fr)); gap: 9px; }
    .type { display: flex; gap: 10px; align-items: center; padding: 12px 14px; border-radius: var(--radius-sm);
      border: 1px solid var(--field-border); background: var(--field-bg); cursor: pointer; text-align: left; color: inherit; font-weight: 500; }
    .type[aria-pressed="true"] { border-color: var(--accent); background: var(--accent-soft); color: var(--accent); }
    .type .ic { font-size: 1.2rem; line-height: 1; }

    label.field { display: block; margin: 14px 0 0; }
    label.field > span { display: block; font-size: .82rem; color: var(--text-dim); margin-bottom: 6px; font-weight: 500; }
    input { width: 100%; box-sizing: border-box; font: inherit; padding: 12px 14px; border-radius: var(--radius-sm);
      border: 1px solid var(--field-border); background: var(--field-bg); color: inherit; }
    input::placeholder { color: var(--text-faint); }
    input:focus { outline: 2px solid var(--accent); outline-offset: -1px; border-color: var(--accent); }
    .help { font-size: .83rem; color: var(--text-dim); margin: 10px 0 0; }
    .soon { display: inline-block; font-size: .76rem; color: var(--warn); background: color-mix(in srgb, var(--warn) 14%, transparent);
      border-radius: 9px; padding: 5px 11px; margin-top: 10px; }

    .destlist { display: grid; gap: 10px; margin-bottom: 6px; }
    .destcard { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 13px 16px;
      border-radius: var(--radius-sm); border: 1px solid var(--field-border); background: var(--field-bg); }
    .destcard .nm { font-weight: 600; } .destcard .fs { font-size: .82rem; color: var(--text-dim); word-break: break-all; }
    .addbox { border: 1px dashed var(--field-border); border-radius: var(--radius-sm); padding: 18px; margin-top: 16px; }

    .opt { display: flex; align-items: center; gap: 12px; padding: 13px 16px; border-radius: var(--radius-sm);
      border: 1px solid var(--field-border); background: var(--field-bg); cursor: pointer; margin-bottom: 9px; font-weight: 500; }
    .opt[aria-checked="true"] { border-color: var(--accent); background: var(--accent-soft); color: var(--accent); }
    .opt .dotr { width: 16px; height: 16px; border-radius: 50%; border: 2px solid currentColor; flex: none; position: relative; }
    .opt[aria-checked="true"] .dotr::after { content: ""; position: absolute; inset: 3px; border-radius: 50%; background: currentColor; }

    .timeline { display: flex; gap: 6px; margin: 16px 0 10px; }
    .seg { flex: 1; height: 7px; border-radius: 4px; background: var(--divider); }
    .seg.on { background: var(--accent); }
    .phase { font-weight: 600; font-size: 1.05rem; } .count { color: var(--text-dim); margin: 6px 0 14px; font-variant-numeric: tabular-nums; }
    .dest { display: flex; justify-content: space-between; padding: 10px 0; border-top: 1px solid var(--divider); }

    @media (max-width: 720px) { .grid { grid-template-columns: 1fr; } .card, .card.half { grid-column: span 1; } }
  `;

  connectedCallback(): void {
    super.connectedCallback();
    this.api?.on("account/state", (d) => { this.signedIn = Boolean((d as { signedIn?: boolean })?.signedIn); });
    this.api?.on("signin/state", (d) => { this.signinOpen = Boolean((d as { open?: boolean })?.open); });
    this.api?.on("campaign/state", (d) => { this.campaign = d as CampaignState; });
    void this.refresh();
  }

  private async refresh(): Promise<void> {
    const acc = (await this.api.invoke("account/status")) as { signedIn?: boolean } | null;
    this.signedIn = Boolean(acc?.signedIn);
    this.destinations = ((await this.api.invoke("destinations/list")) as PublicDest[]) ?? [];
    const set = (await this.api.invoke("settings/get")) as { layout?: Layout } | null;
    if (set?.layout) this.layout = set.layout;
  }

  private async signIn(): Promise<void> {
    const r = (await this.api.invoke("account/signin")) as { signedIn?: boolean } | null;
    this.signedIn = Boolean(r?.signedIn);
  }
  private get currentType() { return DEST_TYPES.find((x) => x.type === this.destType) ?? DEST_TYPES[0]; }
  private selectType(x: { type: string; kind: string }): void {
    this.destType = x.type; this.draft = { ...this.draft, kind: x.kind, fs: "", secret: "" };
  }
  private async pickFolder(): Promise<void> {
    const r = (await this.api.invoke("dialog/folder")) as { path?: string } | null;
    if (r?.path) this.draft = { ...this.draft, fs: r.path };
  }
  private async addDest(): Promise<void> {
    if (!this.draft.name || !this.draft.fs) return;
    await this.api.invoke("destinations/save", { ...this.draft });
    this.draft = { name: "", kind: this.draft.kind, fs: "", secret: "" };
    this.destinations = ((await this.api.invoke("destinations/list")) as PublicDest[]) ?? [];
  }
  private async testDest(name: string): Promise<void> {
    const r = (await this.api.invoke("destinations/test", { name })) as { ok?: boolean; message?: string } | null;
    this.testResults = { ...this.testResults, [name]: r?.ok ? "ok" : `ko:${r?.message ?? "échec"}` };
  }
  private setLayout(l: Layout): void { this.layout = l; }
  private async start(): Promise<void> {
    await this.api.invoke("settings/set", { layout: this.layout });
    await this.api.invoke("campaign/start", { layout: this.layout });
  }
  private get running(): boolean { return this.campaign !== null && this.campaign.phase !== "terminé" && this.campaign.phase !== "erreur"; }
  private get canStart(): boolean { return this.signedIn && this.destinations.length > 0; }

  render() {
    const t = this.t;
    return html`
      <div class="page">
        <header>
          <div class="brand">
            <h1>${t("app.title")}</h1>
            <p>${t("app.tagline")}</p>
          </div>
          <span class="chip ${this.signedIn ? "on" : ""}"><span class="led"></span>${this.signedIn ? t("cc.status.connected") : t("cc.status.offline")}</span>
        </header>

        <div class="grid">
          ${this.renderAccount(t)}
          ${this.renderOrganize(t)}
          ${this.renderDestinations(t)}
          ${this.renderExport(t)}
        </div>
      </div>`;
  }

  private renderAccount(t: T) {
    return html`
      <section class="card half">
        <h2>${t("cc.account.title")}</h2>
        ${this.signedIn
          ? html`<p class="lead ok">✓ ${t("cc.account.connected")}</p>`
          : html`<p class="lead">${t("cc.account.disconnected")}</p>
              <button class="filled" data-signin @click=${() => this.signIn()}>${t("wizard.connect.cta")}</button>
              ${this.signinOpen ? html`<p class="help">${t("wizard.connect.detecting")}</p>` : ""}`}
      </section>`;
  }

  private renderOrganize(t: T) {
    const opt = (v: Layout, key: string) => html`
      <div class="opt" role="radio" aria-checked=${this.layout === v} @click=${() => this.setLayout(v)}>
        <span class="dotr"></span>${t(key)}</div>`;
    return html`
      <section class="card half">
        <h2>${t("cc.section.organize")}</h2>
        <p class="lead">${t("wizard.organize.title")}</p>
        ${opt("year", "wizard.organize.year")}
        ${opt("year-month", "wizard.organize.yearMonth")}
        ${opt("original", "wizard.organize.original")}
      </section>`;
  }

  private renderDestinations(t: T) {
    const ct = this.currentType;
    const isKdrive = ct.type === "kdrive";
    const helpKey = ct.folder ? `wizard.dest.folder.help.${ct.type}`
      : isKdrive ? "wizard.dest.remote.help.kdrive"
      : ct.group === "nas" ? `wizard.dest.remote.help.${ct.type}` : "wizard.dest.remote.help.cloud";
    const fsInput = (ph: string) => html`<input data-new-fs placeholder=${ph} .value=${this.draft.fs}
      @input=${(e: Event) => { this.draft = { ...this.draft, fs: (e.target as HTMLInputElement).value }; }} />`;
    const group = (g: "disk" | "nas" | "cloud") => html`
      <div class="grouplabel">${t(`wizard.dest.group.${g}`)}</div>
      <div class="types">${DEST_TYPES.filter((x) => x.group === g).map((x) => html`
        <button class="type" aria-pressed=${this.destType === x.type} @click=${() => this.selectType(x)}>
          <span class="ic">${x.icon}</span><span>${t(`wizard.dest.kind.${x.type}`)}</span></button>`)}</div>`;

    return html`
      <section class="card">
        <h2>${t("cc.section.destinations")}</h2>
        <p class="lead">${t("wizard.dest.subtitle")}</p>

        ${this.destinations.length
          ? html`<div class="destlist">${this.destinations.map((d) => html`
              <div class="destcard">
                <div><div class="nm">${d.name}</div><div class="fs">${d.fs}</div>
                  ${this.testResults[d.name]?.startsWith("ok") ? html`<span class="ok">✓ OK</span>` : ""}
                  ${this.testResults[d.name]?.startsWith("ko") ? html`<span class="err">✕ ${this.testResults[d.name].slice(3)}</span>` : ""}
                </div>
                <button class="tonal" data-test-dest @click=${() => this.testDest(d.name)}>${t("wizard.dest.test")}</button>
              </div>`)}</div>`
          : html`<p class="help">${t("wizard.dest.none")}</p>`}

        <div class="addbox">
          ${group("disk")} ${group("nas")} ${group("cloud")}
          <label class="field"><span>${t("wizard.dest.name.label")}</span>
            <input data-new-name placeholder=${t("wizard.dest.name.ph")} .value=${this.draft.name}
              @input=${(e: Event) => { this.draft = { ...this.draft, name: (e.target as HTMLInputElement).value }; }} /></label>
          ${ct.folder
            ? html`<label class="field"><span>${t("wizard.dest.folder.label")}</span>
                <div class="row">${fsInput(t("wizard.dest.folder.label"))}
                  <button class="tonal" data-pick-folder @click=${() => this.pickFolder()}>${t("wizard.dest.folder.pick")}</button></div></label>`
            : html`<label class="field"><span>${t(isKdrive ? "wizard.dest.kdrive.drive.label" : "wizard.dest.remote.label")}</span>
                  ${fsInput(t(isKdrive ? "wizard.dest.kdrive.drive.ph" : "wizard.dest.remote.ph"))}</label>
                <label class="field"><span>${t(isKdrive ? "wizard.dest.kdrive.token.label" : "wizard.dest.remote.secret.label")}</span>
                  <input type="password" data-new-secret .value=${this.draft.secret}
                    @input=${(e: Event) => { this.draft = { ...this.draft, secret: (e.target as HTMLInputElement).value }; }} /></label>`}
          <p class="help">${t(helpKey)}</p>
          ${ct.folder || isKdrive ? "" : html`<div class="soon">${t("wizard.dest.remote.soon")}</div>`}
          <div style="margin-top:16px"><button class="filled" data-add-dest @click=${() => this.addDest()}>${t("wizard.dest.add")}</button></div>
        </div>
      </section>`;
  }

  private renderExport(t: T) {
    if (this.campaign) {
      const s = this.campaign;
      const idx = PHASES.indexOf(s.phase);
      return html`
        <section class="card">
          <h2>${t("cc.export.title")}</h2>
          <div class="phase">${t(`dash.phase.${s.phase}`)}</div>
          <div class="timeline">${PHASES.map((_, i) => html`<span class="seg ${i <= idx ? "on" : ""}"></span>`)}</div>
          <div class="count">${t("dash.sent", { sent: s.sent, total: s.total ?? "—" })}</div>
          ${s.perDest.map((d) => html`<div class="dest"><span>${d.name}</span>
            <span class=${d.state === "en attente" ? "warn" : d.state === "action requise" ? "err" : ""}>
              ${d.state === "en attente" ? t("dash.state.waiting") : d.state === "action requise" ? t("dash.state.action") : `${d.sent}`}</span></div>`)}
          ${this.running
            ? html`<div class="row" style="margin-top:18px">
                <button class="tonal" data-pause @click=${() => this.api.invoke("campaign/pause")}>${t("dash.pause")}</button>
                <button class="ghost" data-cancel @click=${() => this.api.invoke("campaign/cancel")}>${t("dash.cancel")}</button></div>`
            : ""}
        </section>`;
    }
    const blocker = !this.signedIn ? t("cc.export.needAccount") : this.destinations.length === 0 ? t("cc.export.needDest") : "";
    return html`
      <section class="card">
        <h2>${t("cc.export.title")}</h2>
        <p class="lead">${t("cc.export.hint")}</p>
        <div class="row">
          <button class="filled big" data-launch ?disabled=${!this.canStart} @click=${() => this.start()}>${t("wizard.launch")}</button>
          ${blocker ? html`<span class="muted">${blocker}</span>` : ""}
        </div>
      </section>`;
  }
}

declare global { interface HTMLElementTagNameMap { "takeout-control": TakeoutControl } }
