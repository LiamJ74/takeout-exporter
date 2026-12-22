// Création d'un export Takeout (POST batchexecute). Porté de l'app Android (google/Create.kt, Decide.kt).
// Règle n°3 : toute la connaissance de Google vit dans src/main/google/.
import type { ExportInfo } from "./download.js";

export interface CreateTokens { at: string; fsid: string; bl: string }
export interface RequestSpec { url: string; headers: Record<string, string>; body: string }

export type ExportAction =
  | { kind: "create-new" }
  | { kind: "preparing" }
  | { kind: "ready"; jobId: string };

// ponytail: la queue exacte de f.req après <splitBytes> est une reconstruction (le spike a prouvé la forme
// on-device, la chaîne octet-exacte n'a pas été persistée). À RE-CAPTURER sur une vraie session et épingler
// lors de la validation avec le compte de Liam — même limite connue que l'app Android.
const CREATE_FREQ =
  `[[["U5lrKc","[\\"ac.t.st\\",[[[\\"photos\\"]],\\"TGZ\\",null,5,null,<splitBytes>]]",null,"generic"]]]`;

/** Jetons at / f.sid / bl lus sur une page Takeout (WIZ_global_data). */
export function parseCreateTokens(html: string): CreateTokens | null {
  const at = /"SNlM0e":"([^"]+)"/.exec(html)?.[1];
  const fsid = /"FdrFJe":"([^"]+)"/.exec(html)?.[1];
  const bl = /"cfb2h":"([^"]+)"/.exec(html)?.[1];
  return at && fsid && bl ? { at, fsid, bl } : null;
}

/** Requête de création (POST batchexecute). L'adaptateur ajoute les cookies de session. */
export function buildCreateRequest(tokens: CreateTokens, splitBytes = 2_147_483_648, reqId = 1): RequestSpec {
  const url = "https://takeout.google.com/_/TakeoutUi/data/batchexecute?rpcids=U5lrKc&source-path=/"
    + `&f.sid=${tokens.fsid}&bl=${tokens.bl}&hl=en&_reqid=${reqId}&rt=c`;
  const freq = CREATE_FREQ.replace("<splitBytes>", String(splitBytes));
  const body = `f.req=${encodeURIComponent(freq)}&at=${encodeURIComponent(tokens.at)}`;
  return {
    url,
    headers: {
      "X-Same-Domain": "1",
      "Origin": "https://takeout.google.com",
      "Referer": "https://takeout.google.com/",
      "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8",
    },
    body,
  };
}

/** Une création est acceptée si la réponse est un payload batchexecute, pas une page HTML/connexion. */
export function isCreateAccepted(responseHead: string): boolean {
  return responseHead.startsWith(")]}'")
    && !/<html/i.test(responseHead)
    && !/accounts\.google/i.test(responseHead);
}

/** Décide quoi faire selon les exports listés : prêt / en préparation / à créer. */
export function decideExportAction(exports: ExportInfo[], product = "photos"): ExportAction {
  const live = exports.filter((e) => e.product.toLowerCase().includes(product));
  const ready = live.find((e) => e.completed);
  if (ready) return { kind: "ready", jobId: ready.jobId };
  return live.length ? { kind: "preparing" } : { kind: "create-new" };
}
