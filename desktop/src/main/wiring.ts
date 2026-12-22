// Assemble les vraies dépendances du processus principal : secrets au trousseau (safeStorage), connexion,
// test de destination, et le « runner » de campagne qui enchaîne téléchargement Chromium → moteur → rclone.
// Non couvert par les tests unitaires (intègre Google + rclone + Electron) ; vérifié manuellement.
import { app, safeStorage } from "electron";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { Config, type Secrets } from "./config.js";
import { Campaign, testDestination, type CampaignControl } from "./controller.js";
import type { HandlerDeps } from "./handlers.js";
import { SIGNIN_URL, modalGeometry } from "./google/browser.js";
import { hasSessionCookie, openSignInWindow } from "./google/signin.js";
import { listExports, fetchArchiveInfo, downloadPart, runCampaign } from "./google/download.js";
import { Store } from "./engine/store.js";
import { startRcd, rcloneSender } from "./engine/rclone.js";
import { kdriveSender, testKDrive } from "./engine/kdrive.js";
import type { Destination, Sender } from "./engine/pipeline.js";
import { chromiumPath, rclonePath } from "./resources.js";

/** Secrets chiffrés par safeStorage (vrai trousseau de l'OS), stockés en fichier 0600 dans userData. */
function safeSecrets(dir: string): Secrets {
  const file = join(dir, "secrets.json");
  const read = (): Record<string, string> => { try { return JSON.parse(readFileSync(file, "utf8")); } catch { return {}; } };
  return {
    set(ref, plaintext) {
      // Règle 7 : on refuse d'enregistrer un secret si l'OS n'offre pas un vrai chiffrement de trousseau
      // (sinon safeStorage retombe sur un backend « basic » à clé codée en dur = secret récupérable).
      if (!safeStorage.isEncryptionAvailable()) {
        throw new Error("Trousseau de l'OS indisponible : impossible d'enregistrer un secret en sécurité.");
      }
      const all = read();
      all[ref] = safeStorage.encryptString(plaintext).toString("base64");
      writeFileSync(file, JSON.stringify(all), { mode: 0o600 });
    },
    get(ref) {
      const enc = read()[ref];
      return enc ? safeStorage.decryptString(Buffer.from(enc, "base64")) : undefined;
    },
  };
}

/** Route chaque destination vers le bon envoyeur : kDrive natif pour `kind === "kdrive"`, rclone pour le reste. */
function dispatchSender(rclone: Sender, kdrive: Sender): Sender {
  const pick = (dest: Destination) => (dest.kind === "kdrive" ? kdrive : rclone);
  return {
    sendFile: (dest, rel, local) => pick(dest).sendFile(dest, rel, local),
    exists: (dest, rel) => pick(dest).exists?.(dest, rel) ?? Promise.resolve(false),
  };
}

export function buildRealDeps(
  emit: (event: string, data: unknown) => void,
  opts: {
    getBounds?: () => { x: number; y: number; width: number; height: number } | undefined;
    // Connexion embarquée dans la fenêtre (app-dans-l'app) : fournie par app.ts, qui tient la BrowserWindow.
    embedSignIn?: () => Promise<boolean>;
    // État « connecté » lu sur la session embarquée (cookies Electron) plutôt que sur le profil Chromium externe.
    isSignedIn?: () => Promise<boolean>;
    // Sélecteur de dossier natif (fourni par app.ts, qui tient la BrowserWindow).
    pickFolder?: () => Promise<{ path?: string }>;
  } = {},
): HandlerDeps {
  const { getBounds, embedSignIn, isSignedIn, pickFolder } = opts;
  const signedInNow = async (): Promise<boolean> => (isSignedIn ? isSignedIn() : hasSessionCookie(profileDir));
  const userData = app.getPath("userData");
  const profileDir = join(userData, "profile");
  const spoolDir = join(userData, "spool");
  mkdirSync(spoolDir, { recursive: true });
  const chromiumExe = chromiumPath();
  const rcloneExe = rclonePath();
  const config = new Config(join(userData, "config.db"), safeSecrets(userData));
  const campaign = new Campaign();

  // Lance la connexion : vue embarquée (app-dans-l'app) par défaut, Chromium externe en repli headless.
  // L'app est assombrie derrière la vue (event signin/state) pour l'effet modale.
  const signInThrough = async (): Promise<boolean> => {
    emit("signin/state", { open: true });
    try {
      // Chemin principal : vue embarquée (app-dans-l'app), détection instantanée.
      if (embedSignIn) return await embedSignIn();
      // Repli sans fenêtre Electron (tests/headless) : Chromium externe posé en modale.
      const bounds = getBounds?.();
      const geom = bounds ? modalGeometry(bounds) : undefined;
      const win = await openSignInWindow({ executable: chromiumExe, userDataDir: profileDir, url: SIGNIN_URL, position: geom?.position, size: geom?.size });
      const r = await win.waitForSignIn({ timeoutMs: 10 * 60_000 });
      return r === "signed-in";
    } finally {
      emit("signin/state", { open: false });
    }
  };

  const runner = async (ctl: CampaignControl): Promise<void> => {
    ctl.setPhase("préparation");
    if (!(await signedInNow())) {
      emit("account/state", { signedIn: false });
      if (!(await signInThrough())) { ctl.setPhase("erreur"); return; }
    }
    emit("account/state", { signedIn: true });
    // TODO(migration app-dans-l'app) : listExports/downloadPart tournent encore sur le Chromium externe (profileDir),
    // qui n'a pas les cookies de la session embarquée. Étape suivante : lire/télécharger dans la session 'persist:google'.
    const exp = (await listExports(chromiumExe, profileDir)).find((e) => /Photos/.test(e.product) && e.completed);
    if (!exp) { ctl.setPhase("erreur"); return; }
    const info = await fetchArchiveInfo(chromiumExe, profileDir, exp.jobId);
    if (!info) { ctl.setPhase("erreur"); return; }
    ctl.setPhase("prêt");

    const settings = config.getSettings();
    // Secret inclus (jeton kDrive) : il reste en mémoire du processus principal, jamais journalisé ni renvoyé au rendu.
    const destinations: Destination[] = config.listDestinations().map((d) => ({ name: d.name, fs: d.fs, kind: d.kind, secret: config.secretOf(d.name) }));
    const rcd = await startRcd(rcloneExe);
    const store = new Store(join(userData, "state.db"));
    try {
      ctl.setPhase("téléchargement");
      await runCampaign({
        info,
        fetchPart: (index) => { ctl.setPhase("téléchargement"); return downloadPart({ executable: chromiumExe, profileDir, spoolDir, info, index }); },
        destinations,
        layout: settings.layout,
        store,
        sender: dispatchSender(rcloneSender(rcd), kdriveSender()),
        onProgress: ({ sent }) => ctl.setProgress({ sent, total: undefined, perDest: destinations.map((d) => ({ name: d.name, sent, pending: 0, state: "envoi" })) }),
      });
      ctl.setPhase("terminé");
    } finally {
      await rcd.stop();
      store.close();
    }
  };

  return {
    config,
    campaign,
    emit,
    accountStatus: async () => ({ signedIn: await signedInNow() }),
    signIn: async () => {
      if (await signedInNow()) return { signedIn: true };
      return { signedIn: await signInThrough() };
    },
    testDest: async (name) => {
      const dest = config.listDestinations().find((d) => d.name === name);
      if (!dest) return { ok: false, message: "destination inconnue" };
      if (dest.kind === "kdrive") return testKDrive(dest.fs, config.secretOf(name) ?? "");
      const rcd = await startRcd(rcloneExe);
      try { return await testDestination(rcd, dest); } finally { await rcd.stop(); }
    },
    pickFolder,
    startRunner: runner,
  };
}

export const CHROMIUM_EXISTS = (): boolean => existsSync(chromiumPath());
