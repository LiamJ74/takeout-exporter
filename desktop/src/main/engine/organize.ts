// Chemin de destination d'une photo selon le rangement choisi. Fonction pure, sans I/O.
export type Layout = "year" | "year-month" | "original";

const TAKEOUT_PREFIX = /^Takeout\/Google Photos\//;

export function destRelPath(opts: { srcPath: string; date?: number; layout: Layout }): string {
  const name = opts.srcPath.split("/").pop() ?? opts.srcPath;
  if (opts.layout === "original") {
    return opts.srcPath.replace(TAKEOUT_PREFIX, "");
  }
  if (opts.date === undefined) return `sans-date/${name}`;
  const d = new Date(opts.date * 1000);
  const year = String(d.getUTCFullYear());
  if (opts.layout === "year") return `${year}/${name}`;
  const month = String(d.getUTCMonth() + 1).padStart(2, "0");
  return `${year}/${month}/${name}`;
}
