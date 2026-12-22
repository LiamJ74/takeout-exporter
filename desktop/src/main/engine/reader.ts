// Lecture en flux d'un export Takeout : chaque part est un gzip indépendant dont la sortie décompressée
// est un morceau du tar global. On décompresse les parts dans l'ordre et on concatène les sorties dans
// un seul flux tar, lu par tar-stream. Le consommateur DOIT drainer `entry.stream` avant l'entrée suivante.
import { createReadStream } from "node:fs";
import { createGunzip } from "node:zlib";
import { PassThrough, Transform, type Readable } from "node:stream";
import { pipeline } from "node:stream/promises";
import { extract } from "tar-stream";

export interface TarEntry {
  path: string;
  size: number;
  stream: Readable;
}

/** Taille d'une entrée dans le flux tar : en-tête (512) + données arrondies au bloc de 512. */
function tarBlockSize(size: number): number {
  return 512 + Math.ceil(size / 512) * 512;
}

/**
 * Lit un export Takeout en flux. `parts` fournit les chemins des parts **dans l'ordre**, à la demande
 * (liste, ou générateur asynchrone qui télécharge au fur et à mesure) ; `onConsumed` est appelé quand une
 * part a été entièrement **lue par le consommateur** (l'appelant peut l'effacer → pic disque borné, pas
 * l'export entier). Le déclenchement est déterministe : on compte les octets décompressés par part et on
 * signale une part dès que la position de lecture dans le tar a dépassé sa fin.
 */
export async function* readParts(
  parts: Iterable<string> | AsyncIterable<string>,
  onConsumed?: (path: string) => void | Promise<void>,
): AsyncGenerator<TarEntry> {
  const tarInput = new PassThrough();
  const ex = extract();

  const queue: TarEntry[] = [];
  let notify: (() => void) | null = null;
  let finished = false;
  let failed: Error | null = null;
  const wake = () => { const n = notify; notify = null; n?.(); };
  let releaseEntry: (() => void) | null = null;

  // Frontières des parts (fin cumulée en octets décompressés) et position de lecture du consommateur.
  const partEnds: Array<{ path: string; end: number }> = [];
  let fedBytes = 0;
  let consumed = 0;
  let releasedUpTo = 0;
  const releasePartsUpTo = async (pos: number): Promise<void> => {
    while (releasedUpTo < partEnds.length && partEnds[releasedUpTo].end <= pos) {
      await onConsumed?.(partEnds[releasedUpTo].path);
      releasedUpTo++;
    }
  };

  ex.on("entry", (header, stream, next) => {
    stream.on("end", () => { releaseEntry = next; wake(); });
    queue.push({ path: header.name, size: header.size ?? 0, stream: stream as unknown as Readable });
    wake();
  });
  ex.on("finish", () => { finished = true; wake(); });
  ex.on("error", (e) => { failed = e as Error; wake(); });

  // Alimente le flux tar : décompresse chaque part à la suite, en comptant ses octets, sans fermer le PassThrough.
  (async () => {
    try {
      for await (const p of parts as AsyncIterable<string>) {
        let len = 0;
        const counter = new Transform({ transform(chunk, _enc, cb) { len += chunk.length; cb(null, chunk); } });
        await pipeline(createReadStream(p), createGunzip(), counter, tarInput, { end: false });
        fedBytes += len;
        partEnds.push({ path: p, end: fedBytes });
      }
      tarInput.end();
    } catch (e) {
      tarInput.destroy(e as Error);
    }
  })();
  tarInput.pipe(ex);

  while (true) {
    while (queue.length === 0 && !finished && !failed) {
      await new Promise<void>((r) => { notify = r; });
    }
    if (failed) throw failed;
    if (queue.length === 0 && finished) {
      await releasePartsUpTo(Infinity); // parts restantes (blocs nuls de fin non comptés)
      return;
    }
    const entry = queue.shift()!;
    const size = entry.size;
    yield entry;
    while (!releaseEntry && !failed) {
      await new Promise<void>((r) => { notify = r; });
    }
    if (failed) throw failed;
    const rel = releaseEntry!;
    releaseEntry = null;
    consumed += tarBlockSize(size); // cette entrée a été entièrement drainée par le consommateur
    await releasePartsUpTo(consumed);
    rel();
  }
}
