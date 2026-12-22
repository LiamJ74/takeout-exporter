// Construit la table des handlers IPC (+ validateurs) à partir des dépendances du processus principal.
// Pousse l'état de campagne au rendu via l'évènement "campaign/state". Les secrets ne traversent jamais l'IPC :
// les destinations renvoyées au rendu passent par `publicDestination`.
import type { Config, DestinationKind } from "./config.js";
import type { Campaign, CampaignControl } from "./controller.js";
import type { Handlers, Validators } from "./ipc.js";

export interface HandlerDeps {
  config: Config;
  campaign: Campaign;
  emit: (event: string, data: unknown) => void;
  accountStatus: () => Promise<{ signedIn: boolean }>;
  signIn: () => Promise<{ signedIn: boolean }>;
  testDest: (name: string) => Promise<{ ok: boolean; message: string }>;
  startRunner: (ctl: CampaignControl) => Promise<void>;
  /** Ouvre le sélecteur de dossier natif ; { path: undefined } si annulé. Absent en headless/tests. */
  pickFolder?: () => Promise<{ path?: string }>;
}

const isObj = (p: unknown): p is Record<string, unknown> => typeof p === "object" && p !== null;
const isStr = (v: unknown): v is string => typeof v === "string";

export function buildHandlers(deps: HandlerDeps): { handlers: Handlers; validators: Validators } {
  const publicList = () => deps.config.listDestinations().map((d) => deps.config.publicDestination(d));

  const handlers: Handlers = {
    "account/status": () => deps.accountStatus(),
    "account/signin": () => deps.signIn(),
    "destinations/list": async () => publicList(),
    "destinations/save": async (p) => {
      const d = p as { name: string; kind: DestinationKind; fs: string; secret?: string };
      deps.config.saveDestination(d);
      return publicList();
    },
    "destinations/test": async (p) => deps.testDest((p as { name: string }).name),
    "dialog/folder": async () => (deps.pickFolder ? deps.pickFolder() : { path: undefined }),
    "settings/get": async () => deps.config.getSettings(),
    "settings/set": async (p) => { deps.config.setSettings(p as Record<string, never>); return deps.config.getSettings(); },
    "campaign/start": async () => {
      const off = deps.campaign.onState((s) => deps.emit("campaign/state", s));
      try { await deps.campaign.run(deps.startRunner); } finally { off(); }
      return { started: true };
    },
    "campaign/pause": async () => { deps.campaign.pause(); return { paused: true }; },
    "campaign/cancel": async () => { deps.campaign.cancel(); return { cancelled: true }; },
  };

  const KINDS = new Set(["local", "external", "sftp", "ftp", "webdav", "s3", "b2", "dropbox", "kdrive", "onedrive", "pcloud"]);
  const LAYOUTS = new Set(["year", "year-month", "original"]);
  const LANGS = new Set(["fr","en","es","pt","pt-BR","it","ro","de","nl","sv","da","nb","fi","ru","uk","pl","cs","el","hu","tr","ar","he","hi","th","vi","id","ja","ko","zh-CN","zh-TW"]);
  const validators: Validators = {
    "destinations/save": (p) => isObj(p) && isStr(p.name) && isStr(p.fs) && isStr(p.kind) && KINDS.has(p.kind)
      && (p.secret === undefined || isStr(p.secret)),
    "destinations/test": (p) => isObj(p) && isStr(p.name),
    "settings/set": (p) => isObj(p)
      && (p.layout === undefined || (isStr(p.layout) && LAYOUTS.has(p.layout)))
      && (p.lang === undefined || (isStr(p.lang) && LANGS.has(p.lang)))
      && (p.everyTwoMonths === undefined || typeof p.everyTwoMonths === "boolean"),
  };

  return { handlers, validators };
}
