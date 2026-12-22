#!/usr/bin/env node
// Télécharge le build Chromium officiel fixé (chromium-browser-snapshots, licence BSD),
// vérifie son SHA-256 contre scripts/chromium.lock.json, puis l'extrait dans chromium/<plateforme>/.
// Usage : node scripts/fetch-chromium.mjs [--platform Mac|Mac_Arm|Win_x64|Linux_x64] [--update-lock]
import { createHash } from "node:crypto";
import { createReadStream, createWriteStream, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync, mkdtempSync } from "node:fs";
import { join, dirname } from "node:path";
import { tmpdir } from "node:os";
import { pipeline } from "node:stream/promises";
import { Readable } from "node:stream";
import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const LOCK = join(here, "chromium.lock.json");
const ZIP = { Mac: "mac", Mac_Arm: "mac", Win_x64: "win", Linux_x64: "linux" };
const EXE = {
  mac: ["chrome-mac", "Chromium.app", "Contents", "MacOS", "Chromium"],
  win: ["chrome-win", "chrome.exe"],
  linux: ["chrome-linux", "chrome"],
};

export function chromiumExecutable(platform, root = "chromium") {
  const z = ZIP[platform];
  if (!z) throw new Error(`plateforme inconnue : ${platform}`);
  return join(root, platform, ...EXE[z]);
}

export async function sha256(file) {
  const h = createHash("sha256");
  await pipeline(createReadStream(file), h);
  return h.digest("hex");
}

export async function verifySha256(file, expected) {
  const got = await sha256(file);
  if (got !== expected) throw new Error(`sha256 mismatch: attendu ${expected}, obtenu ${got}`);
}

export function currentPlatform() {
  if (process.platform === "darwin") return process.arch === "arm64" ? "Mac_Arm" : "Mac";
  if (process.platform === "win32") return "Win_x64";
  return "Linux_x64";
}

async function main() {
  const args = process.argv.slice(2);
  const updateLock = args.includes("--update-lock");
  const i = args.indexOf("--platform");
  const platform = i >= 0 ? args[i + 1] : currentPlatform();
  if (!ZIP[platform]) throw new Error(`plateforme inconnue : ${platform}`);

  const lock = JSON.parse(readFileSync(LOCK, "utf8"));
  const url = `https://storage.googleapis.com/chromium-browser-snapshots/${platform}/${lock.revision}/chrome-${ZIP[platform]}.zip`;
  const tmp = mkdtempSync(join(tmpdir(), "takeout-chromium-"));
  const zip = join(tmp, "chromium.zip");
  try {
    console.log(`Téléchargement ${url}`);
    const res = await fetch(url);
    if (!res.ok) throw new Error(`HTTP ${res.status} pour ${url}`);
    await pipeline(Readable.fromWeb(res.body), createWriteStream(zip));

    if (updateLock) {
      lock.sha256[platform] = await sha256(zip);
      writeFileSync(LOCK, JSON.stringify(lock, null, 2) + "\n");
      console.log(`Lock mis à jour : ${platform} = ${lock.sha256[platform]}`);
      return;
    }
    const expected = lock.sha256[platform];
    if (!expected) throw new Error(`pas de SHA-256 pour ${platform} dans chromium.lock.json (lancer avec --update-lock)`);
    await verifySha256(zip, expected);

    const dest = join("chromium", platform);
    rmSync(dest, { recursive: true, force: true });
    mkdirSync(dest, { recursive: true });
    // ditto garde les liens symboliques du bundle macOS ; tar (bsdtar) sait lire les zip sous Windows
    if (process.platform === "darwin") execFileSync("ditto", ["-x", "-k", zip, dest]);
    else if (process.platform === "win32") execFileSync("tar", ["-xf", zip, "-C", dest]);
    else execFileSync("unzip", ["-q", zip, "-d", dest]);
    const exe = chromiumExecutable(platform);
    if (!existsSync(exe)) throw new Error(`exécutable introuvable après extraction : ${exe}`);
    console.log(`OK : ${exe}`);
  } finally {
    rmSync(tmp, { recursive: true, force: true });
  }
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  main().catch((e) => { console.error(e.message); process.exit(1); });
}
