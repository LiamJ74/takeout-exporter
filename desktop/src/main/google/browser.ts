// Navigateur dédié à la connexion : Chromium lancé en processus séparé (jamais une BrowserWindow),
// profil dédié, piloté par playwright-core par un canal privé (--remote-debugging-pipe) : aucun port ouvert,
// seul Takeout peut le commander.
import { chmodSync, existsSync, mkdirSync, readlinkSync, writeFileSync } from "node:fs";
import { hostname } from "node:os";
import { join } from "node:path";
import { chromium, type BrowserContext } from "playwright-core";
import { isAllowedUrl } from "./allowlist.js";

export const TAKEOUT_URL = "https://takeout.google.com/";
export const SIGNIN_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Ftakeout.google.com%2F";

export interface TakeoutBrowser {
  /** PID du processus Chromium principal (lu dans SingletonLock ; absent sous Windows). */
  pid: number | undefined;
  context: BrowserContext;
  /** URLs refusées par la garde de navigation. */
  blocked: string[];
  /** Vrai dès que Chromium est fermé (par l'utilisateur ou par close()). */
  isClosed(): boolean;
  /** Ferme Chromium ; plusieurs appels partagent la même attente. */
  close(): Promise<void>;
}

/** control: false = aucun canal de commande (fenêtre de connexion, voir signin.ts). */
/** Masque le bandeau « clés API manquantes » de Chromium (on n'utilise aucun service lié à ces clés). */
export const CHROMIUM_ENV = { ...process.env, GOOGLE_API_KEY: "no", GOOGLE_DEFAULT_CLIENT_ID: "no", GOOGLE_DEFAULT_CLIENT_SECRET: "no" };

export function chromiumArgs(opts: { userDataDir: string; url: string; platform?: NodeJS.Platform; control?: boolean }): string[] {
  const platform = opts.platform ?? process.platform;
  // Le trousseau de l'OS déclenche une demande d'accès (« Chromium Safe Storage ») qui bloque le réseau au 1er lancement.
  // ponytail: cookies protégés par les droits 0700 du profil (comme Firefox), pas par le trousseau ; clé maison dans le trousseau si besoin plus tard
  const keychain = platform === "darwin" ? ["--use-mock-keychain"] : platform === "linux" ? ["--password-store=basic"] : [];
  return [
    ...keychain,
    `--user-data-dir=${opts.userDataDir}`,
    ...(opts.control === false ? [] : ["--remote-debugging-pipe"]),
    "--no-first-run",
    "--no-default-browser-check",
    "--disable-sync",
    "--disable-extensions",
    "--disable-component-extensions-with-background-pages",
    "--disable-features=Translate,MediaRouter,OptimizationHints",
    `--app=${opts.url}`,
  ];
}

/** Gestionnaire de mots de passe coupé : écrit seulement si le profil est neuf (Chromium réécrit ce fichier ensuite). */
export function seedPreferences(userDataDir: string): void {
  mkdirSync(userDataDir, { recursive: true });
  chmodSync(userDataDir, 0o700);
  const dir = join(userDataDir, "Default");
  const file = join(dir, "Preferences");
  if (existsSync(file)) return;
  mkdirSync(dir, { recursive: true });
  writeFileSync(file, JSON.stringify({
    credentials_enable_service: false,
    profile: { password_manager_enabled: false },
    autofill: { profile_enabled: false, credit_card_enabled: false },
  }));
}

/** Le processus `pid` tourne-t-il encore ? */
function alive(pid: number): boolean {
  try { process.kill(pid, 0); return true; } catch { return false; }
}

export async function waitDead(pid: number, timeoutMs: number): Promise<boolean> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (!alive(pid)) return true;
    await new Promise((r) => setTimeout(r, 100));
  }
  return !alive(pid);
}

export function lockPid(userDataDir: string): number | undefined {
  try {
    const m = /^(.*)-(\d+)$/.exec(readlinkSync(join(userDataDir, "SingletonLock")));
    return m && m[1] === hostname() ? Number(m[2]) : undefined;
  } catch { return undefined; }
}

/**
 * Un Chromium resté ouvert (app plantée) garde le profil : une relance lui passerait la main et s'arrêterait.
 * On lit SingletonLock (lien « hôte-pid », macOS/Linux) et on ferme ce processus.
 * ponytail: sous Windows pas de lien SingletonLock ; le lancement échoue alors (canal privé : Chromium s'arrête avec la fin de Takeout, cas rare)
 */
export async function closeOrphan(userDataDir: string): Promise<void> {
  const pid = lockPid(userDataDir);
  if (pid === undefined || !alive(pid)) return;
  process.kill(pid, "SIGTERM");
  if (!(await waitDead(pid, 5_000))) {
    process.kill(pid, "SIGKILL");
    await waitDead(pid, 5_000);
  }
}

export async function launchBrowser(opts: { executable: string; userDataDir: string; url: string }): Promise<TakeoutBrowser> {
  if (!existsSync(opts.executable)) throw new Error(`Chromium introuvable : ${opts.executable}`);
  seedPreferences(opts.userDataDir);
  await closeOrphan(opts.userDataDir);
  // ignoreDefaultArgs: true = exactement nos flags (jamais --enable-automation) ;
  // viewport null = taille réelle de la fenêtre, pas d'émulation
  const context = await chromium.launchPersistentContext(opts.userDataDir, {
    executablePath: opts.executable,
    headless: false,
    ignoreDefaultArgs: true,
    args: chromiumArgs({ userDataDir: opts.userDataDir, url: opts.url }),
    env: CHROMIUM_ENV,
    viewport: null,
    serviceWorkers: "block",
    timeout: 20_000,
  });
  // la fenêtre --app peut arriver juste après le lancement
  if (context.pages().length === 0) await context.waitForEvent("page", { timeout: 20_000 });
  const pid = lockPid(opts.userDataDir);
  const blocked: string[] = [];
  const guard = (url: string) => {
    if (isAllowedUrl(url)) return true;
    blocked.push(url);
    return false;
  };
  // ponytail: la 1re page (--app) part avant l'installation de la garde ; c'est notre propre URL
  await context.route("**/*", (route) => guard(route.request().url()) ? route.continue() : route.abort("blockedbyclient"));
  await context.routeWebSocket(/.*/, (ws) => guard(ws.url()) ? ws.connectToServer() : ws.close());
  // Pas de navigation libre : une fenêtre ouverte par l'utilisateur (Cmd+N, nouvel onglet) a une barre d'adresse.
  // Les fenêtres légitimes (popups de connexion) ont un opener et une URL réseau.
  context.on("page", async (page) => {
    await page.waitForLoadState("domcontentloaded").catch(() => {});
    if (!(await page.opener()) && /^(chrome|about|chrome-search):/.test(page.url())) await page.close().catch(() => {});
  });
  let closed = false;
  context.once("close", () => { closed = true; });
  let closing: Promise<void> | null = null;
  return {
    pid, context, blocked,
    isClosed: () => closed,
    close() {
      closing ??= (async () => {
        await context.close().catch(() => {});
        if (pid !== undefined && !(await waitDead(pid, 5_000))) {
          process.kill(pid, "SIGKILL");
          await waitDead(pid, 5_000);
        }
      })();
      return closing;
    },
  };
}

/** Connecté = cookie de session présent pour le domaine des comptes. */
export async function isSignedIn(context: BrowserContext): Promise<boolean> {
  const cookies = await context.cookies("https://accounts.google.com");
  return cookies.some((c) => c.name === "SID" || c.name === "__Secure-1PSID");
}

export async function waitForSignIn(gb: TakeoutBrowser, opts: { timeoutMs: number }): Promise<"signed-in" | "closed" | "timeout"> {
  const deadline = Date.now() + opts.timeoutMs;
  while (Date.now() < deadline) {
    if (gb.isClosed() || gb.context.pages().length === 0) return "closed";
    try {
      if (await isSignedIn(gb.context)) return "signed-in";
    } catch {
      return "closed";
    }
    await new Promise((r) => setTimeout(r, 2_000));
  }
  return "timeout";
}
