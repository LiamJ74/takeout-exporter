// Pont rendu↔principal exposé par le preload (via contextBridge). Liste fermée de canaux :
// le rendu ne peut appeler que des canaux autorisés et n'écouter que des évènements autorisés.
// Pur (aucune dépendance Electron) pour être testable ; preload.ts l'alimente avec le vrai ipcRenderer.

export interface MinimalIpc {
  invoke(channel: string, payload: unknown): Promise<unknown>;
  on(channel: string, cb: (event: unknown, data: unknown) => void): void;
}

export interface Allowed {
  invoke: string[];
  events: string[];
}

export interface TakeoutApi {
  invoke(channel: string, payload?: unknown): Promise<unknown>;
  on(event: string, cb: (data: unknown) => void): void;
}

export function exposeApi(ipc: MinimalIpc, allowed: Allowed): TakeoutApi {
  const invokeSet = new Set(allowed.invoke);
  const eventSet = new Set(allowed.events);
  return Object.freeze({
    invoke(channel: string, payload?: unknown): Promise<unknown> {
      if (!invokeSet.has(channel)) return Promise.reject(new Error(`canal non autorisé : ${channel}`));
      return ipc.invoke(channel, payload);
    },
    on(event: string, cb: (data: unknown) => void): void {
      if (!eventSet.has(event)) throw new Error(`évènement non autorisé : ${event}`);
      ipc.on(event, (_e, data) => cb(data));
    },
  });
}

/** Canaux ouverts au rendu (doit rester synchrone avec le routeur côté principal). */
export const ALLOWED: Allowed = {
  invoke: [
    "account/status", "account/signin",
    "destinations/list", "destinations/save", "destinations/test",
    "campaign/start", "campaign/pause", "campaign/cancel",
    "settings/get", "settings/set",
  ],
  events: ["campaign/state", "account/state"],
};
