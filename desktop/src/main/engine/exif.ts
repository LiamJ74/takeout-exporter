// Restauration date/GPS avec exiftool (process partagé). On ne pose un champ que s'il manque déjà
// dans la photo : on ne réécrit jamais une date ou un GPS présents.
import { exiftool } from "exiftool-vendored";
import type { Sidecar } from "./metadata.js";

export async function readDateGps(file: string): Promise<{ hasDate: boolean; hasGps: boolean }> {
  const t = await exiftool.read(file);
  return {
    hasDate: t.DateTimeOriginal != null || t.CreateDate != null,
    hasGps: t.GPSLatitude != null && t.GPSLongitude != null,
  };
}

/** Timestamp Unix (s) → « YYYY:MM:DD HH:MM:SS » UTC, format EXIF. */
function exifDate(ts: number): string {
  const d = new Date(ts * 1000);
  const p = (n: number) => String(n).padStart(2, "0");
  return `${d.getUTCFullYear()}:${p(d.getUTCMonth() + 1)}:${p(d.getUTCDate())} ${p(d.getUTCHours())}:${p(d.getUTCMinutes())}:${p(d.getUTCSeconds())}`;
}

export async function applyMetadata(file: string, meta: Sidecar): Promise<void> {
  const have = await exiftool.read(file);
  const tags: Record<string, string | number> = {};
  if (meta.takenTimestamp !== undefined && have.DateTimeOriginal == null && have.CreateDate == null) {
    const s = exifDate(meta.takenTimestamp);
    tags.DateTimeOriginal = s;
    tags.CreateDate = s;
  }
  if (meta.lat !== undefined && meta.lon !== undefined && have.GPSLatitude == null) {
    tags.GPSLatitude = Math.abs(meta.lat);
    tags.GPSLatitudeRef = meta.lat >= 0 ? "N" : "S";
    tags.GPSLongitude = Math.abs(meta.lon);
    tags.GPSLongitudeRef = meta.lon >= 0 ? "E" : "W";
  }
  if (Object.keys(tags).length === 0) return;
  await exiftool.write(file, tags, { writeArgs: ["-overwrite_original"] });
}

export async function closeExif(): Promise<void> {
  await exiftool.end();
}
