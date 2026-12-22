// Fenêtre de connexion SANS pilotage : Google refuse la connexion dans un Chromium commandé
// (canal privé => navigator.webdriver = true => « navigateur pas sécurisé »), et on ne masque pas ce signal.
// Ici Chromium n'a aucun canal de commande : rien (pas même Takeout) ne peut le piloter.
// La connexion est détectée en lisant les NOMS des cookies du profil ; les valeurs (chiffrées) ne sont jamais lues.
// Takeout est ensuite ouvert avec launchBrowser (canal privé) sur le même profil.
// ponytail: pas de garde de navigation pendant la connexion (impossible sans canal) ; fenêtre --app sans barre d'adresse,
// mot de passe saisi par l'utilisateur chez Google uniquement
import { spawn } from "node:child_process";
import { copyFileSync, existsSync, mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { CHROMIUM_ENV, chromiumArgs, closeOrphan, seedPreferences, waitDead } from "./browser.js";

const SESSION_COOKIES = ["SID", "__Secure-1PSID"];

/** Le profil contient-il un cookie de session des comptes ? (Chromium écrit ses cookies sur disque toutes les ~30 s) */
export function hasSessionCookie(userDataDir: string): boolean {
  const file = [join(userDataDir, "Default", "Network", "Cookies"), join(userDataDir, "Default", "Cookies")].find(existsSync);
  if (!file) return false;
  // Chromium verrouille sa base pendant qu'il tourne : on lit une copie, effacée aussitôt
  const tmp = mkdtempSync(join(tmpdir(), "takeout-ck-"));
  try {
    const copy = join(tmp, "Cookies");
    copyFileSync(file, copy);
    const db = new DatabaseSync(copy, { readOnly: true });
    try {
      const row = db.prepare(
        `SELECT 1 FROM cookies WHERE (host_key = '.google.com' OR host_key = 'accounts.google.com')
         AND name IN (${SESSION_COOKIES.map(() => "?").join(",")}) LIMIT 1`,
      ).get(...SESSION_COOKIES);
      return row !== undefined;
    } finally { db.close(); }
  } catch {
    return false; // base en cours d'écriture : on réessaiera au tour suivant
  } finally {
    rmSync(tmp, { recursive: true, force: true });
  }
}

export interface SignInWindow {
  pid: number | undefined;
  /** Attend la connexion ; ferme la fenêtre quand elle est détectée. */
  waitForSignIn(opts: { timeoutMs: number }): Promise<"signed-in" | "closed" | "timeout">;
  close(): Promise<void>;
}

export async function openSignInWindow(opts: { executable: string; userDataDir: string; url: string }): Promise<SignInWindow> {
  if (!existsSync(opts.executable)) throw new Error(`Chromium introuvable : ${opts.executable}`);
  seedPreferences(opts.userDataDir);
  await closeOrphan(opts.userDataDir);
  const child = spawn(opts.executable, chromiumArgs({ userDataDir: opts.userDataDir, url: opts.url, control: false }), { stdio: "ignore", env: CHROMIUM_ENV });
  await new Promise<void>((resolve, reject) => { child.once("spawn", resolve); child.once("error", reject); });
  let exited = false;
  child.once("exit", () => { exited = true; });
  let closing: Promise<void> | null = null;
  const close = () => {
    closing ??= (async () => {
      if (exited || child.pid === undefined) return;
      child.kill("SIGTERM"); // arrêt propre : Chromium enregistre ses cookies
      if (!(await waitDead(child.pid, 5_000))) {
        child.kill("SIGKILL");
        await waitDead(child.pid, 5_000);
      }
    })();
    return closing;
  };
  return {
    pid: child.pid,
    close,
    async waitForSignIn({ timeoutMs }) {
      const deadline = Date.now() + timeoutMs;
      while (Date.now() < deadline) {
        if (hasSessionCookie(opts.userDataDir)) { await close(); return "signed-in"; }
        if (exited) return "closed";
        await new Promise((r) => setTimeout(r, Math.min(2_000, Math.max(0, deadline - Date.now()))));
      }
      await close(); // délai dépassé : ne jamais laisser un Chromium connecté orphelin
      return "timeout";
    },
  };
}
