// Appariement photo ↔ JSON annexe et extraction date/GPS.
// Takeout nomme le JSON de plusieurs façons (`.json`, `.supplemental-metadata.json`, tronqué, cas `(1)`),
// et le JSON peut arriver avant ou après sa photo, parfois dans une autre part.

export interface Sidecar {
  takenTimestamp?: number;
  lat?: number;
  lon?: number;
}

export function parseSidecar(bytes: Buffer): Sidecar | null {
  let obj: Record<string, unknown>;
  try { obj = JSON.parse(bytes.toString("utf8")); } catch { return null; }
  const out: Sidecar = {};
  const ts = (obj.photoTakenTime as { timestamp?: string } | undefined)?.timestamp;
  if (ts !== undefined && /^\d+$/.test(ts)) out.takenTimestamp = Number(ts);
  const geo = obj.geoData as { latitude?: number; longitude?: number } | undefined;
  if (geo && (geo.latitude || geo.longitude)) { // GPS 0,0 (ou absent) ignoré
    out.lat = geo.latitude;
    out.lon = geo.longitude;
  }
  return out;
}

/** Noms de JSON candidats pour une photo (sens photo → JSON). */
export function sidecarNameFor(photoPath: string): string[] {
  const names = [`${photoPath}.json`, `${photoPath}.supplemental-metadata.json`];
  // cas (1) : « photo(1).jpg » → « photo.jpg(1).json »
  const m = /^(.*)\((\d+)\)(\.[^.]+)$/.exec(photoPath);
  if (m) names.push(`${m[1]}${m[3]}(${m[2]}).json`);
  return names;
}

/** Sens inverse JSON → photo : nom de photo probable pour un JSON annexe. */
function photoNameFor(jsonPath: string): string {
  let s = jsonPath.replace(/\.supplemental-metadata\.json$/, "").replace(/\.json$/, "");
  // « photo.jpg(1) » → « photo(1).jpg »
  const m = /^(.*)(\.[^.]+)\((\d+)\)$/.exec(s);
  if (m) s = `${m[1]}(${m[3]})${m[2]}`;
  return s;
}

/** Timestamp (s) déduit d'un nom de fichier type IMG_YYYYMMDD_HHMMSS ou YYYY-MM-DD. */
export function dateFromFilename(path: string): number | undefined {
  const base = path.split("/").pop() ?? path;
  let m = /(\d{4})(\d{2})(\d{2})[_-]?(\d{2})(\d{2})(\d{2})/.exec(base);
  if (m) return Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +m[6]) / 1000;
  m = /(\d{4})-(\d{2})-(\d{2})/.exec(base);
  if (m) return Date.UTC(+m[1], +m[2] - 1, +m[3]) / 1000;
  return undefined;
}

export interface PhotoMatch {
  matched: boolean;
  sidecar: Sidecar | null;
}

/**
 * Apparie photos et JSON reçus dans un ordre quelconque.
 * - `pushJson` renvoie le chemin d'une photo déjà en attente que ce JSON débloque, sinon `undefined`.
 * - `pushPhoto` renvoie le sidecar si son JSON est déjà là (`matched: true`), sinon met la photo en attente.
 * - `flush` renvoie les photos restées sans JSON (date à déduire du nom par l'appelant).
 */
export class Pairer {
  private readonly pendingPhotos = new Set<string>();
  private readonly sidecars = new Map<string, Sidecar>();

  pushJson(jsonPath: string, sidecar: Sidecar): string | undefined {
    const photo = photoNameFor(jsonPath);
    this.sidecars.set(photo, sidecar); // récupérable par take()
    if (this.pendingPhotos.has(photo)) { this.pendingPhotos.delete(photo); return photo; }
    return undefined;
  }

  pushPhoto(photoPath: string): PhotoMatch {
    const s = this.sidecars.get(photoPath);
    if (s !== undefined) { this.sidecars.delete(photoPath); return { matched: true, sidecar: s }; }
    this.pendingPhotos.add(photoPath);
    return { matched: false, sidecar: null };
  }

  /** Sidecar d'une photo débloquée par `pushJson`. */
  take(photoPath: string): Sidecar | undefined {
    const s = this.sidecars.get(photoPath);
    if (s !== undefined) this.sidecars.delete(photoPath);
    return s;
  }

  flush(): string[] {
    return [...this.pendingPhotos];
  }
}
