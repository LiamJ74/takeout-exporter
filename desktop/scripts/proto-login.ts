// Prototype jalon 1 : 1) fenêtre de connexion sans pilotage, l'utilisateur se connecte lui-même ;
// 2) relance en canal privé sur Takeout et capture dans proto-out/.
import { mkdirSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { launchBrowser, SIGNIN_URL, TAKEOUT_URL } from "../src/main/google/browser.js";
import { openSignInWindow } from "../src/main/google/signin.js";
import { chromiumExecutable, currentPlatform } from "./fetch-chromium.mjs";

function profileDir(): string {
  const base = process.platform === "darwin" ? join(homedir(), "Library", "Application Support")
    : process.platform === "win32" ? (process.env.APPDATA ?? join(homedir(), "AppData", "Roaming"))
    : (process.env.XDG_CONFIG_HOME ?? join(homedir(), ".config"));
  return join(base, "Takeout-proto", "profile");
}

const out = "proto-out";
mkdirSync(out, { recursive: true });
const exe = chromiumExecutable(currentPlatform());
const win = await openSignInWindow({ executable: exe, userDataDir: profileDir(), url: SIGNIN_URL });
process.once("SIGINT", () => { void win.close().then(() => process.exit(130)); });
console.log("Connectez-vous dans la fenêtre qui vient de s'ouvrir (10 min max)…");
const result = await win.waitForSignIn({ timeoutMs: 10 * 60_000 });
await win.close();
if (result !== "signed-in") {
  console.log(result === "closed" ? "Fenêtre fermée avant la connexion." : "Délai dépassé sans connexion.");
  process.exit(1);
}
console.log("Connexion détectée ✔  Ouverture de Takeout en canal privé…");

const gb = await launchBrowser({ executable: exe, userDataDir: profileDir(), url: TAKEOUT_URL });
try {
  const page = gb.context.pages()[0];
  await page.waitForLoadState("networkidle").catch(() => {});
  await page.screenshot({ path: join(out, "takeout.png") }).catch(() => {});
  writeFileSync(join(out, "takeout.html"), await page.content().catch(() => ""));
  console.log(`Page : ${page.url()}  (capture dans ${out}/takeout.png)`);
  console.log(`Requêtes bloquées (${gb.blocked.length}) :`, [...new Set(gb.blocked.map((u) => new URL(u).host))].join(", ") || "aucune");
  await new Promise((r) => setTimeout(r, 60_000)); // laisser regarder la page
} finally {
  await gb.close();
}
