// Backend kDrive (Infomaniak) natif, porté de l'app Rafale (macos/.../Cloud.swift, struct KDriveBackend).
// API REST documentée Infomaniak : https://developer.infomaniak.com (produit kDrive).
// Auth : en-tête `Authorization: Bearer <jeton d'API personnel>`, base https://api.infomaniak.com.
// Réponses de forme {"result":"success"|"error","data":…,"error":{"code","description"}} : erreur si HTTP
// hors 2xx OU result=="error". Les dossiers manquants sont créés par l'API via `directory_path` (pas de pré-création).
// Secret (jeton) jamais journalisé. Tests : variable TAKEOUT_KDRIVE_API (faux serveur) + TAKEOUT_KDRIVE_CHUNK (petits morceaux).
import { createReadStream, statSync, writeFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { Readable } from "node:stream";
import { basename, dirname } from "node:path/posix";
import type { Destination, Sender } from "./pipeline.js";

const DEFAULT_API = "https://api.infomaniak.com";
const DEFAULT_CHUNK = 256 << 20; // 256 Mo ; limite API : 1 Go/morceau
const ROOT = 1; // la racine du drive est le dossier n° 1

export interface KDriveOptions {
  api?: string;
  chunkSize?: number;
  /** Délais (ms) entre tentatives sur erreur réseau d'un morceau ; défaut [5 s, 20 s] (piège Rafale). [] = aucune. */
  retryDelaysMs?: number[];
  /** Un morceau de 256 Mo peut mettre >1 min à répondre : délai long par défaut (piège Rafale). */
  timeoutMs?: number;
}

export class KDriveError extends Error {
  constructor(message: string, readonly status: number, readonly notFound: boolean) { super(message); }
}

interface Backend {
  /** Envoie `localFile` (de taille `size`) vers `relPath` (relatif à la racine). Renvoie l'id du fichier créé. */
  upload(relPath: string, localFile: string, size: number): Promise<string | undefined>;
  /** Le chemin existe-t-il déjà (fichier ou dossier) ? */
  exists(relPath: string): Promise<boolean>;
  /** Met le fichier à la corbeille kDrive (no-op s'il n'existe pas). Pour le test de destination. */
  delete(relPath: string): Promise<void>;
  /** Lien web vers le fichier (aucun appel réseau). */
  link(fileId?: string): string;
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

export function kdriveBackend(driveId: string, token: string, opts: KDriveOptions = {}): Backend {
  const api = (opts.api ?? process.env.TAKEOUT_KDRIVE_API ?? DEFAULT_API).replace(/\/+$/, "");
  const chunkSize = opts.chunkSize ?? (Number(process.env.TAKEOUT_KDRIVE_CHUNK) || DEFAULT_CHUNK);
  const retryDelays = opts.retryDelaysMs ?? [5_000, 20_000];
  const timeoutMs = opts.timeoutMs ?? 10 * 60_000;
  const bearer = `Bearer ${token.trim()}`;

  const d = driveId.trim();
  if (!d || !/^\d+$/.test(d)) throw new KDriveError("ID du drive invalide (doit être numérique)", 0, false);

  // Cache chemin-dossier → id, pour ne pas re-descendre les mêmes dossiers à chaque photo.
  const dirIds = new Map<string, number>([["", ROOT]]);

  // Un appel HTTP ; `body` = JSON (objet) ou flux de fichier {stream, length}. Erreur → KDriveError.
  async function call(method: string, url: string, body?: object | { stream: Readable; length: number }): Promise<Record<string, unknown>> {
    const isStream = body != null && "stream" in body;
    const headers: Record<string, string> = { authorization: bearer };
    let payload: BodyInit | undefined;
    if (isStream) {
      headers["content-type"] = "application/octet-stream";
      headers["content-length"] = String(body.length);
      payload = Readable.toWeb(body.stream) as ReadableStream;
    } else if (body != null) {
      headers["content-type"] = "application/json";
      payload = JSON.stringify(body);
    } else if (method === "POST") {
      payload = "";
    }
    const init = { method, headers, body: payload, signal: AbortSignal.timeout(timeoutMs), duplex: "half" } as RequestInit;
    const res = await fetch(url, init);
    const o = (await res.json().catch(() => ({}))) as { result?: string; data?: unknown; error?: { code?: string; description?: string } };
    if (res.ok && o.result !== "error") return (o.data ?? {}) as Record<string, unknown>;
    const code = o.error?.code ?? "";
    const desc = [code, o.error?.description ?? ""].filter(Boolean).join(" : ");
    const notFound = res.status === 404 || code.includes("not_found") || code.includes("session");
    if (res.status === 401) throw new KDriveError("Identifiants refusés (401)", 401, false);
    if (res.status === 403) throw new KDriveError(desc ? `Accès refusé (403) : ${desc}` : "Accès refusé (403)", 403, notFound);
    throw new KDriveError(desc || `Le serveur a répondu ${res.status}`, res.status, notFound);
  }

  // Réessaie `fn` sur erreur réseau (pas sur une erreur HTTP définitive, qui est un KDriveError).
  async function withRetry<T>(fn: () => Promise<T>): Promise<T> {
    for (let i = 0; ; i++) {
      try { return await fn(); }
      catch (e) {
        if (e instanceof KDriveError || i >= retryDelays.length) throw e;
        await sleep(retryDelays[i]);
      }
    }
  }

  const enc = encodeURIComponent;
  const fileStream = (file: string, start?: number, count?: number) =>
    start === undefined ? createReadStream(file) : createReadStream(file, { start, end: start + count! - 1 });
  const fileId = (data: Record<string, unknown>): string | undefined => {
    const o = (data.file as Record<string, unknown>) ?? data;
    const id = typeof o.id === "number" ? o.id : 0;
    return id > 0 ? String(id) : undefined;
  };

  async function smallUpload(relPath: string, file: string, size: number): Promise<string | undefined> {
    const dir = dirname(relPath), name = basename(relPath);
    const q = [`directory_id=${ROOT}`];
    if (dir && dir !== ".") q.push(`directory_path=${enc(dir)}`);
    q.push(`file_name=${enc(name)}`, `total_size=${size}`, "conflict=version");
    const data = await withRetry(() => call("POST", `${api}/3/drive/${d}/upload?${q.join("&")}`, { stream: fileStream(file), length: size }));
    return fileId(data);
  }

  async function sessionUpload(relPath: string, file: string, size: number): Promise<string | undefined> {
    const dir = dirname(relPath), name = basename(relPath);
    const totalChunks = Math.max(1, Math.ceil(size / chunkSize));
    const start: Record<string, unknown> = { conflict: "version", directory_id: ROOT, file_name: name, total_size: size, total_chunks: totalChunks };
    if (dir && dir !== ".") start.directory_path = dir;
    const s = await call("POST", `${api}/3/drive/${d}/upload/session/start`, start);
    const token2 = String(s.token ?? "");
    if (!token2) throw new KDriveError("Réponse de session invalide", 0, false);
    const host = (typeof s.upload_url === "string" && s.upload_url ? s.upload_url : api).replace(/\/+$/, "");

    let offset = 0;
    for (let n = 1; offset < size; n++) {
      const count = Math.min(chunkSize, size - offset);
      const off = offset;
      await withRetry(() => call("POST", `${host}/3/drive/${d}/upload/session/${token2}/chunk?chunk_number=${n}&chunk_size=${count}`, { stream: fileStream(file, off, count), length: count }));
      offset += count;
    }
    const fin = await call("POST", `${api}/3/drive/${d}/upload/session/${token2}/finish`, {});
    return fileId(fin);
  }

  async function upload(relPath: string, file: string, size: number): Promise<string | undefined> {
    if (size <= chunkSize) return smallUpload(relPath, file, size);
    try { return await sessionUpload(relPath, file, size); }
    catch (e) {
      // Session expirée (~4 h max) : on recommence tout le fichier une seule fois avec une nouvelle session.
      if (e instanceof KDriveError && e.notFound) return sessionUpload(relPath, file, size);
      throw e;
    }
  }

  // Id d'un segment `name` dans le dossier `parentId`, ou null (404 → n'existe pas).
  async function lookup(parentId: number, name: string): Promise<number | null> {
    try {
      const o = await call("GET", `${api}/3/drive/${d}/files/${parentId}/name?name=${enc(name)}`);
      const id = typeof o.id === "number" ? o.id : 0;
      return id > 0 ? id : null;
    } catch (e) {
      if (e instanceof KDriveError && e.notFound) return null;
      throw e;
    }
  }

  // Id d'un dossier (chemin relatif à la racine), avec cache ; null si un segment manque.
  async function dirId(dir: string): Promise<number | null> {
    const key = dir === "." ? "" : dir;
    if (dirIds.has(key)) return dirIds.get(key)!;
    const segs = key.split("/").filter(Boolean);
    let id = ROOT, prefix = "";
    for (const seg of segs) {
      prefix = prefix ? `${prefix}/${seg}` : seg;
      const cached = dirIds.get(prefix);
      if (cached !== undefined) { id = cached; continue; }
      const next = await lookup(id, seg);
      if (next === null) return null;
      dirIds.set(prefix, next); id = next;
    }
    return id;
  }

  async function exists(relPath: string): Promise<boolean> {
    const parent = await dirId(dirname(relPath));
    if (parent === null) return false;
    return (await lookup(parent, basename(relPath))) !== null;
  }

  async function idOf(relPath: string): Promise<number | null> {
    const parent = await dirId(dirname(relPath));
    if (parent === null) return null;
    return lookup(parent, basename(relPath));
  }

  return {
    upload,
    exists,
    async delete(relPath) {
      const id = await idOf(relPath);
      if (id !== null) await call("DELETE", `${api}/2/drive/${d}/files/${id}`);
    },
    link: (fid) => `https://ksuite.infomaniak.com/kdrive/app/drive/${d}${fid ? `/redirect/${fid}` : ""}`,
  };
}

/** Teste une destination kDrive : envoie un petit fichier sonde puis le supprime (identifiants + droit d'écriture). */
export async function testKDrive(driveId: string, token: string, opts: KDriveOptions = {}): Promise<{ ok: boolean; message: string }> {
  const probe = `.takeout-exporter-test-${Date.now()}.txt`;
  const tmp = join(tmpdir(), probe);
  try {
    const b = kdriveBackend(driveId, token, opts);
    writeFileSync(tmp, "takeout-exporter\n");
    await b.upload(probe, tmp, statSync(tmp).size);
    await b.delete(probe);
    return { ok: true, message: "Destination accessible" };
  } catch (e) {
    return { ok: false, message: (e as Error).message };
  } finally {
    rmSync(tmp, { force: true });
  }
}

/** Envoyeur kDrive branché sur le pipeline : lit l'ID du drive (`fs`) et le jeton (`secret`) de la destination. */
export function kdriveSender(opts: KDriveOptions = {}): Sender {
  // Un backend par destination, gardé pour la durée de la campagne (le cache de dossiers survit entre photos).
  const cache = new Map<string, Backend>();
  const back = (dest: Destination) => {
    if (!dest.fs) throw new KDriveError(`destination ${dest.name} sans ID de drive`, 0, false);
    if (!dest.secret) throw new KDriveError(`destination ${dest.name} sans jeton kDrive`, 0, false);
    let b = cache.get(dest.name);
    if (!b) { b = kdriveBackend(dest.fs, dest.secret, opts); cache.set(dest.name, b); }
    return b;
  };
  return {
    async sendFile(dest, relPath, localFile) {
      await back(dest).upload(relPath, localFile, statSync(localFile).size);
    },
    exists: (dest, relPath) => back(dest).exists(relPath),
  };
}
