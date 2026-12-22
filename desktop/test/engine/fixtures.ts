// Fausses archives Takeout pour les tests du moteur (aucun accès à Google).
// Takeout découpe le tar en tranches d'octets, chaque tranche gzippée indépendamment
// (vérifié sur un vrai export : chaque part commence par la magie gzip et décompresse en un morceau
// du tar global). On reproduit ça : tar ustar en mémoire → découpe en `partSize` → gzip par tranche.
// ponytail: constructeur tar minimal (ustar, noms < 100 octets) suffisant pour des fixtures ; pas de PaxHeaders
import { gzipSync } from "node:zlib";

export interface FakeEntry {
  path: string;
  bytes: Buffer;
}

function octal(n: number, len: number): string {
  return n.toString(8).padStart(len - 1, "0") + "\0";
}

/** En-tête tar ustar (512 octets) avec somme de contrôle. */
function tarHeader(name: string, size: number): Buffer {
  const h = Buffer.alloc(512);
  h.write(name, 0, "utf8"); // name[100]
  h.write("0000644\0", 100); // mode
  h.write("0000000\0", 108); // uid
  h.write("0000000\0", 116); // gid
  h.write(octal(size, 12), 124); // size[12]
  h.write(octal(0, 12), 136); // mtime
  h.write("        ", 148); // chksum : espaces pendant le calcul
  h.write("0", 156); // typeflag : fichier normal
  h.write("ustar\0", 257); // magic
  h.write("00", 263); // version
  let sum = 0;
  for (const b of h) sum += b;
  h.write(sum.toString(8).padStart(6, "0") + "\0 ", 148); // chksum : 6 chiffres octaux, NUL, espace
  return h;
}

/** Tar ustar complet en mémoire. */
function buildTar(entries: FakeEntry[]): Buffer {
  const blocks: Buffer[] = [];
  for (const e of entries) {
    blocks.push(tarHeader(e.path, e.bytes.length));
    blocks.push(e.bytes);
    const pad = (512 - (e.bytes.length % 512)) % 512;
    if (pad > 0) blocks.push(Buffer.alloc(pad));
  }
  blocks.push(Buffer.alloc(1024)); // deux blocs nuls = fin d'archive
  return Buffer.concat(blocks);
}

/** Tar complet → parts : tranches de `partSize` octets, chacune gzippée séparément. */
export function makeTakeoutParts(entries: FakeEntry[], opts: { partSize: number }): Buffer[] {
  const tar = buildTar(entries);
  const parts: Buffer[] = [];
  for (let off = 0; off < tar.length; off += opts.partSize) {
    parts.push(gzipSync(tar.subarray(off, off + opts.partSize)));
  }
  return parts.length > 0 ? parts : [gzipSync(Buffer.alloc(0))];
}

/** Vrai JPEG 1×1 (baseline JFIF) sans EXIF : exiftool peut y écrire date/GPS. */
export function jpegWithoutExif(): Buffer {
  return Buffer.from(
    "/9j/4AAQSkZJRgABAQEAYABgAAD/2wBDAP//////////////////////////////////////" +
    "////////////////////////////////////////////////wAALCAABAAEBAREA/8QAFAAB" +
    "AAAAAAAAAAAAAAAAAAAAAv/EABQQAQAAAAAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AN//Z",
    "base64",
  );
}

/** JSON annexe Takeout : titre, date de prise, coordonnées (si fournies). */
export function sidecarJson(opts: { title: string; takenTimestamp?: number; lat?: number; lon?: number }): Buffer {
  const obj: Record<string, unknown> = { title: opts.title };
  if (opts.takenTimestamp !== undefined) obj.photoTakenTime = { timestamp: String(opts.takenTimestamp), formatted: "" };
  if (opts.lat !== undefined || opts.lon !== undefined) obj.geoData = { latitude: opts.lat ?? 0, longitude: opts.lon ?? 0 };
  return Buffer.from(JSON.stringify(obj));
}
