// État persistant du moteur (SQLite via node:sqlite) : empreinte des photos envoyées par destination
// (anti-doublon, jamais d'écrasement) et état des parts (reprise). Aucun secret n'est stocké ici.
import { DatabaseSync } from "node:sqlite";

/** Insère un suffixe « -N » avant l'extension : 2016/a.jpg → 2016/a-1.jpg. */
export function withSuffix(relPath: string, n: number): string {
  const slash = relPath.lastIndexOf("/");
  const dir = slash >= 0 ? relPath.slice(0, slash + 1) : "";
  const name = slash >= 0 ? relPath.slice(slash + 1) : relPath;
  const dot = name.lastIndexOf(".");
  return dot > 0 ? `${dir}${name.slice(0, dot)}-${n}${name.slice(dot)}` : `${dir}${name}-${n}`;
}

export class Store {
  private readonly db: DatabaseSync;

  constructor(path: string) {
    this.db = new DatabaseSync(path);
    // Anti-doublon par (destination, chemin). La reprise après interruption = re-téléchargement de l'export
    // (l'archive Takeout reste disponible ~1 semaine) ; cette table suffit alors à ne pas renvoyer ce qui l'a été.
    this.db.exec(`CREATE TABLE IF NOT EXISTS sent (dest TEXT, rel_path TEXT, sha256 TEXT, PRIMARY KEY (dest, rel_path));`);
  }

  sentHash(dest: string, relPath: string): string | undefined {
    const row = this.db.prepare("SELECT sha256 FROM sent WHERE dest = ? AND rel_path = ?").get(dest, relPath) as { sha256: string } | undefined;
    return row?.sha256;
  }

  recordSent(dest: string, relPath: string, sha256: string): void {
    this.db.prepare("INSERT OR REPLACE INTO sent (dest, rel_path, sha256) VALUES (?, ?, ?)").run(dest, relPath, sha256);
  }

  /**
   * Nom à utiliser à destination, sans jamais écraser un contenu différent :
   * - nom libre → tel quel ;
   * - déjà pris avec le même contenu → `already: true` (ne pas renvoyer) ;
   * - déjà pris avec un contenu différent → premier suffixe libre (ou réutilisation si même contenu).
   */
  resolveName(dest: string, relPath: string, sha256: string): { relPath: string; already: boolean } {
    let candidate = relPath;
    for (let n = 0; ; n++) {
      if (n > 0) candidate = withSuffix(relPath, n);
      const existing = this.sentHash(dest, candidate);
      if (existing === undefined) return { relPath: candidate, already: false };
      if (existing === sha256) return { relPath: candidate, already: true };
    }
  }

  close(): void {
    this.db.close();
  }
}
