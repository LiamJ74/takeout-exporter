// Magasin de configuration (SQLite) : destinations et réglages. Les SECRETS (mots de passe, clés) ne sont
// jamais en SQLite : ils sont confiés à `Secrets` (trousseau via safeStorage en prod), et seule une référence
// est stockée. La vue `publicDestination` (envoyée au rendu) n'expose ni secret ni référence.
import { DatabaseSync } from "node:sqlite";

export interface Secrets {
  set(ref: string, plaintext: string): void;
  get(ref: string): string | undefined;
}

export type DestinationKind = "local" | "sftp" | "webdav" | "s3" | "b2" | "dropbox" | "kdrive" | "onedrive" | "pcloud";

export interface Destination {
  name: string;
  kind: DestinationKind;
  fs: string;
  secretRef?: string;
}

export interface Settings {
  layout: "year" | "year-month" | "original";
  lang: "fr" | "en";
  everyTwoMonths: boolean;
}

const DEFAULT_SETTINGS: Settings = { layout: "year", lang: "fr", everyTwoMonths: false };

export class Config {
  private readonly db: DatabaseSync;

  constructor(path: string, private readonly secrets: Secrets) {
    this.db = new DatabaseSync(path);
    this.db.exec(`
      CREATE TABLE IF NOT EXISTS destinations (name TEXT PRIMARY KEY, kind TEXT, fs TEXT, secret_ref TEXT);
      CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT);
    `);
  }

  saveDestination(d: { name: string; kind: DestinationKind; fs: string; secret?: string }): void {
    let secretRef: string | null = null;
    if (d.secret !== undefined && d.secret !== "") {
      secretRef = `dest:${d.name}`;
      this.secrets.set(secretRef, d.secret);
    }
    this.db.prepare("INSERT OR REPLACE INTO destinations (name, kind, fs, secret_ref) VALUES (?, ?, ?, ?)")
      .run(d.name, d.kind, d.fs, secretRef);
  }

  listDestinations(): Destination[] {
    const rows = this.db.prepare("SELECT name, kind, fs, secret_ref FROM destinations ORDER BY name").all() as Array<{ name: string; kind: string; fs: string; secret_ref: string | null }>;
    return rows.map((r) => ({ name: r.name, kind: r.kind as DestinationKind, fs: r.fs, secretRef: r.secret_ref ?? undefined }));
  }

  /** Vue sans secret ni référence, pour le rendu. */
  publicDestination(d: Destination): { name: string; kind: DestinationKind; fs: string } {
    return { name: d.name, kind: d.kind, fs: d.fs };
  }

  /** Secret en clair d'une destination (pour configurer rclone côté principal uniquement). */
  secretOf(name: string): string | undefined {
    const row = this.db.prepare("SELECT secret_ref FROM destinations WHERE name = ?").get(name) as { secret_ref: string | null } | undefined;
    return row?.secret_ref ? this.secrets.get(row.secret_ref) : undefined;
  }

  getSettings(): Settings {
    const rows = this.db.prepare("SELECT key, value FROM settings").all() as Array<{ key: string; value: string }>;
    const map = new Map(rows.map((r) => [r.key, r.value]));
    return {
      layout: (map.get("layout") as Settings["layout"]) ?? DEFAULT_SETTINGS.layout,
      lang: (map.get("lang") as Settings["lang"]) ?? DEFAULT_SETTINGS.lang,
      everyTwoMonths: map.get("everyTwoMonths") === "1" ? true : DEFAULT_SETTINGS.everyTwoMonths,
    };
  }

  setSettings(s: Partial<Settings>): void {
    const stmt = this.db.prepare("INSERT OR REPLACE INTO settings (key, value) VALUES (?, ?)");
    if (s.layout !== undefined) stmt.run("layout", s.layout);
    if (s.lang !== undefined) stmt.run("lang", s.lang);
    if (s.everyTwoMonths !== undefined) stmt.run("everyTwoMonths", s.everyTwoMonths ? "1" : "0");
  }

  close(): void {
    this.db.close();
  }
}
