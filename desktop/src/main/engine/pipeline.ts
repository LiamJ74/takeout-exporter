// Pipeline moteur : lit les parts en flux, apparie photo↔JSON, restaure date/GPS, range, dédoublonne,
// envoie CHAQUE photo (jamais le .tgz) à chaque destination. Une destination en échec passe « en attente »
// (ses photos de côté) sans bloquer les autres ; rien n'est supprimé tant qu'une destination a échoué.
import { createHash } from "node:crypto";
import { createReadStream, createWriteStream, mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { pipeline as streamPipeline } from "node:stream/promises";
import { readParts } from "./reader.js";
import { Pairer, parseSidecar, dateFromFilename, type Sidecar } from "./metadata.js";
import { destRelPath, type Layout } from "./organize.js";
import { applyMetadata, readDateGps } from "./exif.js";
import { withSuffix, type Store } from "./store.js";

export interface Destination {
  name: string;
  /** Cible rclone (dossier local/remote), ou ID du drive pour kDrive ; non utilisé par l'envoyeur factice. */
  fs?: string;
  /** Type de destination ; sert à router vers le bon envoyeur (rclone vs kDrive natif). */
  kind?: string;
  /** Secret en clair (jeton kDrive) : fourni par le câblage depuis le trousseau, jamais journalisé. */
  secret?: string;
}

export interface Sender {
  sendFile(dest: Destination, relPath: string, localFile: string): Promise<void>;
  /** Un fichier existe-t-il déjà à cet emplacement de la destination ? (pour ne jamais écraser un fichier tiers) */
  exists?(dest: Destination, relPath: string): Promise<boolean>;
}

export interface PipelineResult {
  sent: number;
  pending: Map<string, string[]>;
  canDeleteParts: boolean;
}

const MEDIA = /\.(jpe?g|png|gif|heic|heif|webp|tiff?|mp4|mov|m4v|3gp|avi|mkv|dng|raw|cr2|nef|arw)$/i;

async function toBuffer(s: NodeJS.ReadableStream): Promise<Buffer> {
  const chunks: Buffer[] = [];
  for await (const c of s) chunks.push(c as Buffer);
  return Buffer.concat(chunks);
}

async function sha256File(file: string): Promise<string> {
  const h = createHash("sha256");
  await streamPipeline(createReadStream(file), h);
  return h.digest("hex");
}

export async function runPipeline(opts: {
  partPaths: Iterable<string> | AsyncIterable<string>;
  destinations: Destination[];
  layout: Layout;
  store: Store;
  sender: Sender;
  tmpDir?: string;
  onProgress?: (p: { sent: number }) => void;
  /** Appelé quand une part a été entièrement lue ; l'appelant l'efface seulement si la suppression est permise. */
  onPartConsumed?: (path: string) => void | Promise<void>;
  /** Appelé la première fois qu'une destination échoue (pour arrêter d'effacer les parts). */
  onDestFailed?: (destName: string) => void;
}): Promise<PipelineResult> {
  const tmp = opts.tmpDir ?? mkdtempSync(join(tmpdir(), "takeout-engine-"));
  const pairer = new Pairer();
  const failed = new Set<string>();
  const pending = new Map<string, string[]>();
  const buffered = new Map<string, string>(); // chemin photo → fichier temporaire en attente de JSON
  let sent = 0;
  let counter = 0;

  const pushPending = (name: string, relPath: string) => {
    const l = pending.get(name) ?? []; l.push(relPath); pending.set(name, l);
  };

  // Nom à destination sans jamais écraser : on consulte notre base (anti-doublon) ET la destination
  // (fichier tiers déjà présent). Même contenu déjà envoyé par nous → `already`. Sinon premier nom libre.
  const resolveDestName = async (dest: Destination, relBase: string, sha: string): Promise<{ relPath: string; already: boolean }> => {
    for (let n = 0; ; n++) {
      const candidate = n === 0 ? relBase : withSuffix(relBase, n);
      const ours = opts.store.sentHash(dest.name, candidate);
      if (ours === sha) return { relPath: candidate, already: true };
      if (ours === undefined) {
        if (await opts.sender.exists?.(dest, candidate)) continue; // occupé par un fichier tiers → suffixe
        return { relPath: candidate, already: false };
      }
      // ours !== sha : nous avons déjà mis un contenu différent ici → suffixe
    }
  };

  const emit = async (photoPath: string, localFile: string, sidecar?: Sidecar): Promise<void> => {
    if (sidecar) await applyMetadata(localFile, sidecar);
    const date = sidecar?.takenTimestamp ?? dateFromFilename(photoPath);
    const relBase = destRelPath({ srcPath: photoPath, date, layout: opts.layout });
    const sha = await sha256File(localFile);
    let anySent = false;
    for (const dest of opts.destinations) {
      if (failed.has(dest.name)) { pushPending(dest.name, relBase); continue; }
      const { relPath, already } = await resolveDestName(dest, relBase, sha);
      if (already) continue;
      try {
        await opts.sender.sendFile(dest, relPath, localFile);
        opts.store.recordSent(dest.name, relPath, sha);
        anySent = true;
      } catch {
        if (!failed.has(dest.name)) { failed.add(dest.name); opts.onDestFailed?.(dest.name); }
        pushPending(dest.name, relBase);
      }
    }
    if (anySent) { sent++; opts.onProgress?.({ sent }); }
    if (failed.size === 0) rmSync(localFile, { force: true }); // on ne supprime rien tant qu'une destination a échoué
  };

  for await (const entry of readParts(opts.partPaths, opts.onPartConsumed)) {
    if (entry.path.endsWith(".json")) {
      const sc = parseSidecar(await toBuffer(entry.stream));
      if (sc) {
        const photoPath = pairer.pushJson(entry.path, sc);
        const file = photoPath ? buffered.get(photoPath) : undefined;
        if (photoPath && file) { buffered.delete(photoPath); await emit(photoPath, file, sc); }
      }
      continue;
    }
    if (!MEDIA.test(entry.path)) { entry.stream.resume(); continue; } // fichier non photo : on draine et on ignore

    const file = join(tmp, `p${counter++}`);
    await streamPipeline(entry.stream, createWriteStream(file));
    const m = pairer.pushPhoto(entry.path);
    if (m.matched) { await emit(entry.path, file, m.sidecar ?? undefined); continue; }
    const { hasDate, hasGps } = await readDateGps(file);
    if (hasDate && hasGps) await emit(entry.path, file); // l'EXIF suffit, envoi immédiat
    else buffered.set(entry.path, file);
  }

  // Fin d'export : photos jamais appariées → date déduite du nom de fichier.
  for (const [photoPath, file] of buffered) await emit(photoPath, file);

  const canDeleteParts = failed.size === 0;
  if (canDeleteParts && !opts.tmpDir) rmSync(tmp, { recursive: true, force: true });
  return { sent, pending, canDeleteParts };
}
