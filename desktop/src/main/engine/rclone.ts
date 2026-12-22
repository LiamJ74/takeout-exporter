// Envoi par rclone via son serveur de commande local (rcd), lié à 127.0.0.1 avec authentification
// aléatoire par session (règle de sécurité). Chaque photo est copiée par `operations/copyfile` ;
// la progression globale vient de `core/stats`. Les identifiants ne sont jamais journalisés.
import { randomBytes } from "node:crypto";
import { spawn, type ChildProcess } from "node:child_process";
import { createServer } from "node:net";
import { dirname, basename } from "node:path";
import type { Destination, Sender } from "./pipeline.js";

export interface Rcd {
  url: string;
  call(method: string, params: Record<string, unknown>): Promise<Record<string, unknown>>;
  stats(): Promise<{ bytes: number; [k: string]: unknown }>;
  stop(): Promise<void>;
}

/** Un port libre sur la boucle locale. */
function freePort(): Promise<number> {
  return new Promise((resolve, reject) => {
    const srv = createServer();
    srv.once("error", reject);
    srv.listen(0, "127.0.0.1", () => {
      const port = (srv.address() as { port: number }).port;
      srv.close(() => resolve(port));
    });
  });
}

/** Arguments du rcd SANS secret (les identifiants passent par l'environnement, invisibles dans `ps`). */
export function rcdArgs(port: number): string[] {
  return ["rcd", `--rc-addr=127.0.0.1:${port}`, "--rc-no-auth=false"];
}

export async function startRcd(exe: string): Promise<Rcd> {
  const port = await freePort();
  const user = "takeout";
  const pass = randomBytes(24).toString("base64url"); // secret de session, jamais journalisé ni mis dans l'argv
  const url = `http://127.0.0.1:${port}`;
  // Identifiants par variable d'environnement (RCLONE_RC_USER/PASS) : pas dans la ligne de commande.
  const child: ChildProcess = spawn(exe, rcdArgs(port), {
    stdio: "ignore",
    env: { ...process.env, RCLONE_RC_USER: user, RCLONE_RC_PASS: pass },
  });

  const auth = "Basic " + Buffer.from(`${user}:${pass}`).toString("base64");
  const call = async (method: string, params: Record<string, unknown>): Promise<Record<string, unknown>> => {
    const res = await fetch(`${url}/${method}`, { method: "POST", headers: { authorization: auth, "content-type": "application/json" }, body: JSON.stringify(params) });
    const body = (await res.json().catch(() => ({}))) as Record<string, unknown>;
    if (!res.ok) throw new Error(`rclone ${method} → HTTP ${res.status}: ${JSON.stringify(body)}`);
    return body;
  };

  // Attendre que le serveur réponde (jusqu'à ~10 s).
  let ready = false;
  for (let i = 0; i < 100 && !ready; i++) {
    try { await call("rc/noop", {}); ready = true; } catch { await new Promise((r) => setTimeout(r, 100)); }
  }
  if (!ready) { child.kill("SIGKILL"); throw new Error("rclone rcd n'a pas démarré"); }

  return {
    url,
    call,
    async stats() { return (await call("core/stats", {})) as { bytes: number }; },
    async stop() {
      if (child.exitCode === null) {
        child.kill("SIGTERM");
        await new Promise<void>((r) => { child.once("exit", () => r()); setTimeout(r, 3_000); });
        if (child.exitCode === null) child.kill("SIGKILL");
      }
    },
  };
}

/** Envoyeur branché sur rclone : copie chaque fichier local vers la cible de la destination. */
export function rcloneSender(rcd: Rcd): Sender {
  return {
    async sendFile(dest: Destination, relPath: string, localFile: string): Promise<void> {
      if (!dest.fs) throw new Error(`destination ${dest.name} sans cible rclone`);
      await rcd.call("operations/copyfile", {
        srcFs: dirname(localFile),
        srcRemote: basename(localFile),
        dstFs: dest.fs,
        dstRemote: relPath,
      });
    },
    async exists(dest: Destination, relPath: string): Promise<boolean> {
      if (!dest.fs) return false;
      const res = await rcd.call("operations/stat", { fs: dest.fs, remote: relPath });
      return res.item != null; // `item` nul = absent
    },
  };
}
