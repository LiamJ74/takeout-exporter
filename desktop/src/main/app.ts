// Processus principal Electron : fenêtre du rendu (sandbox, isolation, sans Node), IPC à liste fermée,
// et options système (notifications, veille empêchée pendant les transferts, lancement au démarrage).
// Seul ce processus parle à src/main/google et src/main/engine.
import { app, BrowserWindow, ipcMain, Notification, powerSaveBlocker, nativeImage, Tray } from "electron";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";
import updater from "electron-updater";
import { createRouter } from "./ipc.js";
import { buildHandlers } from "./handlers.js";
import { registerIpc } from "./register-ipc.js";
import { buildRealDeps } from "./wiring.js";
import { setupUpdater, UPDATES_ENABLED } from "./updater.js";

const here = dirname(fileURLToPath(import.meta.url));
let win: BrowserWindow | null = null;
let tray: Tray | null = null;
let blockerId: number | null = null;

function emit(event: string, data: unknown): void {
  win?.webContents.send(event, data);
  // Veille empêchée pendant les transferts ; notification à la fin.
  const phase = (data as { phase?: string } | null)?.phase;
  if (event === "campaign/state" && phase) {
    if ((phase === "téléchargement" || phase === "envoi" || phase === "traitement") && blockerId === null) {
      blockerId = powerSaveBlocker.start("prevent-app-suspension");
    }
    if ((phase === "terminé" || phase === "erreur") && blockerId !== null) {
      powerSaveBlocker.stop(blockerId); blockerId = null;
    }
    if (phase === "terminé" && Notification.isSupported()) {
      new Notification({ title: "Takeout Exporter", body: "Sauvegarde terminée." }).show();
    }
  }
}

function createWindow(): void {
  win = new BrowserWindow({
    width: 1100, height: 760, show: false,
    webPreferences: {
      preload: join(here, "../preload/preload.js"),
      sandbox: true, contextIsolation: true, nodeIntegration: false,
    },
  });
  win.once("ready-to-show", () => win?.show());

  // Verrou de navigation : aucune ouverture de fenêtre externe, aucune navigation hors du rendu local.
  win.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
  win.webContents.on("will-navigate", (e, url) => {
    const dev = process.env.ELECTRON_RENDERER_URL;
    if (!(dev && url.startsWith(dev)) && !url.startsWith("file:")) e.preventDefault();
  });

  const devUrl = process.env.ELECTRON_RENDERER_URL;
  if (devUrl) void win.loadURL(devUrl);
  else {
    // CSP stricte en production (contenu 100 % local) ; en dev, vite/HMR nécessite une politique souple.
    win.webContents.session.webRequest.onHeadersReceived((details, cb) => {
      cb({ responseHeaders: { ...details.responseHeaders, "Content-Security-Policy": ["default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:"] } });
    });
    void win.loadFile(join(here, "../renderer/index.html"));
  }
}

function setupIpc(): void {
  const deps = buildRealDeps(emit);
  const { handlers, validators } = buildHandlers(deps);
  registerIpc(ipcMain, createRouter(handlers, validators));
}

function setupTray(): void {
  // ponytail: icône générée vide faute d'asset dédié ; remplacer par l'icône de l'app au jalon 4.
  const img = nativeImage.createEmpty();
  try { tray = new Tray(img); tray.setToolTip("Takeout Exporter"); } catch { /* certains environnements refusent un tray sans icône */ }
}

app.whenReady().then(() => {
  setupIpc();
  createWindow();
  setupTray();
  setupUpdater({ enabled: app.isPackaged && UPDATES_ENABLED, check: () => void updater.autoUpdater.checkForUpdatesAndNotify() });
  app.on("activate", () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});

app.on("window-all-closed", () => { if (process.platform !== "darwin") app.quit(); });
