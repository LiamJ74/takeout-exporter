// Routeur IPC à liste fermée (côté processus principal). Un canal absent de la table est rejeté ;
// un payload qui échoue à son validateur est rejeté AVANT d'atteindre le handler. Défense en profondeur :
// le preload filtre déjà les canaux, mais le principal ne fait jamais confiance au rendu.

export type Channel =
  | "account/status" | "account/signin"
  | "destinations/list" | "destinations/save" | "destinations/test"
  | "campaign/start" | "campaign/pause" | "campaign/cancel"
  | "settings/get" | "settings/set";

export type Handlers = Partial<Record<Channel, (payload: unknown) => Promise<unknown>>>;
export type Validators = Partial<Record<Channel, (payload: unknown) => boolean>>;

export interface Router {
  handle(channel: Channel, payload: unknown): Promise<unknown>;
}

export function createRouter(handlers: Handlers, validators: Validators): Router {
  return {
    async handle(channel: Channel, payload: unknown): Promise<unknown> {
      const handler = handlers[channel];
      if (!handler) throw new Error(`canal inconnu : ${channel}`);
      const validate = validators[channel];
      if (validate && !validate(payload)) throw new Error(`arguments invalides pour ${channel}`);
      return handler(payload);
    },
  };
}
