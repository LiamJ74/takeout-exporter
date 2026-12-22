// Où trouver les binaires embarqués (Chromium, rclone) : dans les ressources de l'app une fois empaquetée
// (extraResources → process.resourcesPath), sinon à la racine du dépôt (dev).
import { app } from "electron";
import { chromiumExecutable, currentPlatform } from "../../scripts/fetch-chromium.mjs";
import { rcloneExecutable, currentRclonePlatform } from "../../scripts/fetch-rclone.mjs";

export function resourceRoot(opts: { packaged: boolean; resourcesPath: string; cwd: string }): string {
  return opts.packaged ? opts.resourcesPath : opts.cwd;
}

function root(): string {
  return resourceRoot({ packaged: app.isPackaged, resourcesPath: process.resourcesPath, cwd: process.cwd() });
}

export function chromiumPath(): string {
  return chromiumExecutable(currentPlatform(), `${root()}/chromium`);
}

export function rclonePath(): string {
  return rcloneExecutable(currentRclonePlatform(), `${root()}/rclone`);
}
