// Branche le routeur IPC sur ipcMain : chaque canal connu est relayé au routeur (qui valide puis exécute).
// Un canal inconnu n'est pas enregistré du tout.
import type { IpcMain } from "electron";
import type { Router, Channel } from "./ipc.js";

const CHANNELS: Channel[] = [
  "account/status", "account/signin",
  "destinations/list", "destinations/save", "destinations/test",
  "campaign/start", "campaign/pause", "campaign/cancel",
  "settings/get", "settings/set",
];

export function registerIpc(ipcMain: IpcMain, router: Router): void {
  for (const channel of CHANNELS) {
    ipcMain.handle(channel, (_event, payload) => router.handle(channel, payload));
  }
}
