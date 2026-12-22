// Pilote de téléchargement : lit la liste des exports et des parts (cookies), puis télécharge chaque part
// via la fenêtre Chromium dédiée CONNECTÉE (sans pilotage : Google refuse une session pilotée). Un seul mot
// de passe par session, puis toutes les parts passent tant que la fenêtre vit. Les parts sont lues en flux
// par le moteur et effacées au fil de l'eau. Tous les sélecteurs/URL Google sont isolés ici (règle n°3).
import { spawn } from "node:child_process";
import { readdirSync, readFileSync, writeFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import { chromium } from "playwright-core";
import { chromiumArgs, CHROMIUM_ENV, closeOrphan, seedPreferences, waitDead } from "./browser.js";
import { runPipeline, type Destination, type Sender } from "../engine/pipeline.js";
import type { Store } from "../engine/store.js";
import type { Layout } from "../engine/organize.js";

const UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36";
const MANAGE_URL = "https://takeout.google.com/manage?hl=en";
const archiveUrl = (jobId: string) => `https://takeout.google.com/manage/archive/${jobId}?hl=en`;

export interface ArchiveInfo {
  jobId: string;
  userId: string;
  partCount: number;
}

/** Page « manage/archive/<id> » → identifiants et nombre de parts, depuis les liens de téléchargement. */
export function parseArchive(html: string): ArchiveInfo | null {
  const re = /takeout\/download\?j=([0-9a-f-]+)&i=(\d+)&user=(\d+)/g;
  let jobId: string | undefined;
  let userId: string | undefined;
  let maxIndex = -1;
  for (const m of html.matchAll(re)) {
    jobId = m[1];
    userId = m[3];
    maxIndex = Math.max(maxIndex, Number(m[2]));
  }
  if (jobId === undefined || userId === undefined || maxIndex < 0) return null;
  return { jobId, userId, partCount: maxIndex + 1 };
}

export interface ExportInfo {
  jobId: string;
  product: string;
  completed: boolean;
}

/** Page « manage » → liste des exports (produit, état). */
export function parseManage(html: string): ExportInfo[] {
  const out: ExportInfo[] = [];
  const re = /manage\/archive\/([0-9a-f-]+)[^>]*>([\s\S]*?)<\/a>/g;
  for (const m of html.matchAll(re)) {
    const block = m[2];
    const product = /class="mMsbvc"[^>]*>([^<]+)</.exec(block)?.[1]?.trim() ?? "";
    out.push({ jobId: m[1], product, completed: /Completed/i.test(block) });
  }
  return out;
}

/** URL de téléchargement d'une part. */
export function downloadUrl(info: ArchiveInfo, index: number): string {
  return `https://takeout.google.com/takeout/download?j=${info.jobId}&user=${info.userId}&i=${index}`;
}

/**
 * Lit les cookies du profil (contexte éphémère, réseau coupé : aucune requête vers Google par le navigateur,
 * donc pas de risque de déconnexion). Les valeurs servent seulement aux requêtes HTTP de lecture de compte.
 */
export async function readProfileCookies(executable: string, profileDir: string): Promise<Array<{ name: string; value: string; domain: string }>> {
  const ctx = await chromium.launchPersistentContext(profileDir, {
    executablePath: executable, headless: true, ignoreDefaultArgs: true,
    args: [...chromiumArgs({ userDataDir: profileDir, url: "about:blank" }), "--headless=new"], env: CHROMIUM_ENV,
  });
  await ctx.route("**/*", (r) => r.abort());
  const cookies = await ctx.cookies();
  await ctx.close();
  return cookies.map((c) => ({ name: c.name, value: c.value, domain: c.domain }));
}

function cookieHeader(cookies: Array<{ name: string; value: string; domain: string }>, host: string): string {
  return cookies
    .filter((c) => { const d = c.domain.replace(/^\./, ""); return host === d || (c.domain.startsWith(".") && host.endsWith(d)); })
    .map((c) => `${c.name}=${c.value}`).join("; ");
}

async function getHtml(url: string, cookies: Parameters<typeof cookieHeader>[0]): Promise<string> {
  const res = await fetch(url, { headers: { cookie: cookieHeader(cookies, new URL(url).host), "user-agent": UA, "accept-language": "en" } });
  return res.text();
}

/** Liste les exports du compte (lecture par cookies ; pas de pilotage de Google). */
export async function listExports(executable: string, profileDir: string): Promise<ExportInfo[]> {
  return parseManage(await getHtml(MANAGE_URL, await readProfileCookies(executable, profileDir)));
}

/** Détail d'un export (identifiants + nombre de parts). */
export async function fetchArchiveInfo(executable: string, profileDir: string, jobId: string): Promise<ArchiveInfo | null> {
  return parseArchive(await getHtml(archiveUrl(jobId), await readProfileCookies(executable, profileDir)));
}

/**
 * Attend qu'un **nouveau** fichier final (`.tgz`, plus `.crdownload`) apparaisse dans `dir`.
 * `ignore` : noms déjà présents (part précédente pas encore effacée) à ne pas confondre avec la nouvelle part.
 */
export async function waitForCompletePart(dir: string, opts: { timeoutMs: number; pollMs?: number; ignore?: Set<string> }): Promise<string> {
  const poll = opts.pollMs ?? 500;
  const ignore = opts.ignore ?? new Set<string>();
  const deadline = Date.now() + opts.timeoutMs;
  while (Date.now() < deadline) {
    const done = readdirSync(dir).find((f) => f.endsWith(".tgz") && !f.endsWith(".crdownload") && !ignore.has(f));
    if (done) return join(dir, done);
    await new Promise((r) => setTimeout(r, poll));
  }
  throw new Error(`délai dépassé : aucune part complète dans ${dir}`);
}

/** Règle le dossier de téléchargement du profil (Chromium y dépose les parts sans boîte de dialogue). */
function setDownloadDir(profileDir: string, spoolDir: string): void {
  const pf = join(profileDir, "Default", "Preferences");
  let prefs: Record<string, unknown> = {};
  try { prefs = JSON.parse(readFileSync(pf, "utf8")); } catch { /* profil neuf */ }
  prefs.download = { ...(prefs.download as object ?? {}), default_directory: spoolDir, prompt_for_download: false, directory_upgrade: true };
  writeFileSync(pf, JSON.stringify(prefs));
}

/**
 * Télécharge une part dans `spoolDir` via une fenêtre Chromium connectée (sans pilotage), puis la ferme.
 * ponytail: une fenêtre par part (spawn court) ; pas de chevauchement téléchargement/lecture → pic disque = une part.
 * Intégration (vérifiée manuellement avec un vrai compte) ; non couverte par les tests unitaires.
 */
export async function downloadPart(opts: { executable: string; profileDir: string; spoolDir: string; info: ArchiveInfo; index: number; timeoutMs?: number }): Promise<string> {
  seedPreferences(opts.profileDir);
  setDownloadDir(opts.profileDir, opts.spoolDir);
  await closeOrphan(opts.profileDir);
  // Instantané des parts déjà présentes (la précédente peut ne pas être encore effacée) : on n'accepte qu'un nouveau fichier.
  const before = new Set(readdirSync(opts.spoolDir).filter((f) => f.endsWith(".tgz")));
  const child = spawn(opts.executable, chromiumArgs({ userDataDir: opts.profileDir, url: downloadUrl(opts.info, opts.index), control: false }), { stdio: "ignore", env: CHROMIUM_ENV });
  try {
    return await waitForCompletePart(opts.spoolDir, { timeoutMs: opts.timeoutMs ?? 2 * 3600_000, ignore: before });
  } finally {
    if (child.pid !== undefined) { child.kill("SIGTERM"); await waitDead(child.pid, 5_000); }
  }
}

/**
 * Campagne complète : télécharge les parts dans l'ordre, les lit en flux (tar continu) et les efface au fur
 * et à mesure, envoie les photos aux destinations. `fetchPart(index)` fournit le chemin d'une part complète.
 */
export async function runCampaign(opts: {
  info: ArchiveInfo;
  fetchPart: (index: number) => Promise<string>;
  destinations: Destination[];
  layout: Layout;
  store: Store;
  sender: Sender;
  tmpDir?: string;
  onProgress?: (p: { sent: number }) => void;
}) {
  async function* source(): AsyncGenerator<string> {
    for (let i = 0; i < opts.info.partCount; i++) yield await opts.fetchPart(i);
  }
  return runPipeline({
    partPaths: source(),
    destinations: opts.destinations,
    layout: opts.layout,
    store: opts.store,
    sender: opts.sender,
    tmpDir: opts.tmpDir,
    onProgress: opts.onProgress,
    // Une part est effacée dès qu'elle a été entièrement lue : ses photos sont désormais dans des fichiers
    // temporaires (si en attente) ou déjà envoyées. La donnée non encore livrée est protégée par la rétention
    // des fichiers temporaires tant qu'une destination a échoué (voir runPipeline). La part reste
    // re-téléchargeable depuis Takeout pour une reprise. Pic disque = une part + temporaires des photos en attente.
    onPartConsumed: (p) => { rmSync(p, { force: true }); },
  });
}
