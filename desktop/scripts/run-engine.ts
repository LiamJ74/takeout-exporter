// Script de développement (non packagé) : connexion → choix de l'export Photos prêt → téléchargement en flux
// vers un dossier local de test, via le moteur. Sert à vérifier la chaîne complète sur un vrai compte.
// Usage : npm run engine -- [dossier-destination]
import { mkdirSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { SIGNIN_URL } from "../src/main/google/browser.js";
import { hasSessionCookie, openSignInWindow } from "../src/main/google/signin.js";
import { listExports, fetchArchiveInfo, downloadPart, runCampaign } from "../src/main/google/download.js";
import { Store } from "../src/main/engine/store.js";
import { startRcd, rcloneSender } from "../src/main/engine/rclone.js";
import { closeExif } from "../src/main/engine/exif.js";
import { chromiumExecutable, currentPlatform } from "./fetch-chromium.mjs";
import { rcloneExecutable, currentRclonePlatform } from "./fetch-rclone.mjs";

const exe = "/Users/liam/src/takeout/" + chromiumExecutable(currentPlatform());
const rcloneExe = rcloneExecutable(currentRclonePlatform());
const profile = join(homedir(), "Library/Application Support/Takeout-proto/profile");
const dest = process.argv[2] ?? join(process.cwd(), "proto-out", "sortie");
const spool = join(process.cwd(), "proto-out", "spool");
const dbFile = join(process.cwd(), "proto-out", "takeout-state.db");
mkdirSync(dest, { recursive: true });
mkdirSync(spool, { recursive: true });

if (!hasSessionCookie(profile)) {
  const win = await openSignInWindow({ executable: exe, userDataDir: profile, url: SIGNIN_URL });
  console.log("Connectez-vous dans la fenêtre…");
  if ((await win.waitForSignIn({ timeoutMs: 10 * 60_000 })) !== "signed-in") { console.log("Pas de connexion."); process.exit(1); }
}

const exports = await listExports(exe, profile);
console.log("Exports :", exports.map((e) => `${e.product} (${e.completed ? "prêt" : "en cours"})`).join(", ") || "aucun");
const photos = exports.find((e) => /Photos/.test(e.product) && e.completed);
if (!photos) { console.log("Aucun export Photos prêt. Créez-le d'abord dans Takeout."); process.exit(1); }

const info = await fetchArchiveInfo(exe, profile, photos.jobId);
if (!info) { console.log("Impossible de lire le détail de l'export."); process.exit(1); }
console.log(`Export ${info.jobId} : ${info.partCount} parts. Téléchargement vers ${dest}…`);

const rcd = await startRcd(rcloneExe);
const store = new Store(dbFile);
try {
  const res = await runCampaign({
    info,
    fetchPart: (index) => downloadPart({ executable: exe, profileDir: profile, spoolDir: spool, info, index }),
    destinations: [{ name: "local", fs: dest }],
    layout: "year",
    store,
    sender: rcloneSender(rcd),
    onProgress: ({ sent }) => process.stdout.write(`\rphotos envoyées : ${sent}`),
  });
  console.log(`\nTerminé. Envoyées : ${res.sent}. En attente :`, [...res.pending].map(([d, l]) => `${d}=${l.length}`).join(", ") || "aucune");
} finally {
  await rcd.stop();
  store.close();
  await closeExif();
}
