#!/usr/bin/env node
// Télécharge le binaire rclone officiel fixé, vérifie son SHA-256 contre scripts/rclone.lock.json,
// puis l'extrait dans rclone/<plateforme>/. Usage : node scripts/fetch-rclone.mjs [--platform osx-arm64|…]
import { createHash } from "node:crypto";
import { createReadStream, createWriteStream, existsSync, chmodSync, mkdirSync, readFileSync, rmSync, mkdtempSync, readdirSync, renameSync } from "node:fs";
import { join, dirname } from "node:path";
import { tmpdir } from "node:os";
import { pipeline } from "node:stream/promises";
import { Readable } from "node:stream";
import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const LOCK = join(here, "rclone.lock.json");

export function currentRclonePlatform() {
  if (process.platform === "darwin") return process.arch === "arm64" ? "osx-arm64" : "osx-amd64";
  if (process.platform === "win32") return "windows-amd64";
  return "linux-amd64";
}

export function rcloneExecutable(platform, root = "rclone") {
  return join(root, platform, platform === "windows-amd64" ? "rclone.exe" : "rclone");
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

async function main() {
  const args = process.argv.slice(2);
  const i = args.indexOf("--platform");
  const platform = i >= 0 ? args[i + 1] : currentRclonePlatform();
  const lock = JSON.parse(readFileSync(LOCK, "utf8"));
  const entry = lock.archives[platform];
  if (!entry) throw new Error(`plateforme inconnue : ${platform}`);
  const url = `${lock.baseUrl}/${lock.version}/${entry.file}`;
  const tmp = mkdtempSync(join(tmpdir(), "takeout-rclone-"));
  const zip = join(tmp, "rclone.zip");
  try {
    console.log(`Téléchargement ${url}`);
    const res = await fetch(url);
    if (!res.ok) throw new Error(`HTTP ${res.status} pour ${url}`);
    await pipeline(Readable.fromWeb(res.body), createWriteStream(zip));
    await verifySha256(zip, entry.sha256);

    const dest = join("rclone", platform);
    rmSync(dest, { recursive: true, force: true });
    mkdirSync(dest, { recursive: true });
    // l'archive contient un dossier rclone-vX-… ; on remonte le binaire à la racine de dest
    execFileSync(process.platform === "win32" ? "tar" : "unzip", process.platform === "win32" ? ["-xf", zip, "-C", tmp] : ["-q", zip, "-d", tmp]);
    const sub = readdirSync(tmp).find((d) => d.startsWith("rclone-"));
    if (!sub) throw new Error("dossier rclone-… introuvable dans l'archive");
    const bin = platform === "windows-amd64" ? "rclone.exe" : "rclone";
    renameSync(join(tmp, sub, bin), rcloneExecutable(platform));
    if (platform !== "windows-amd64") chmodSync(rcloneExecutable(platform), 0o755);
    if (!existsSync(rcloneExecutable(platform))) throw new Error("binaire rclone introuvable après extraction");
    console.log(`OK : ${rcloneExecutable(platform)}`);
  } finally {
    rmSync(tmp, { recursive: true, force: true });
  }
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  main().catch((e) => { console.error(e.message); process.exit(1); });
}
