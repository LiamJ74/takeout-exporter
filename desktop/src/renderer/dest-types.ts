// Types de destination proposés à l'utilisateur. `kind` = valeur backend ; « external » stocke un kind local
// (même mécanique qu'un dossier). group : disk | nas | cloud. folder : vrai = dossier local (sélecteur natif).
export interface DestType { type: string; kind: string; group: "disk" | "nas" | "cloud"; icon: string; folder: boolean }

export const DEST_TYPES: ReadonlyArray<DestType> = [
  { type: "local", kind: "local", group: "disk", icon: "💻", folder: true },
  { type: "external", kind: "local", group: "disk", icon: "💾", folder: true },
  { type: "sftp", kind: "sftp", group: "nas", icon: "🗄️", folder: false },
  { type: "webdav", kind: "webdav", group: "nas", icon: "🌐", folder: false },
  { type: "s3", kind: "s3", group: "cloud", icon: "☁️", folder: false },
  { type: "b2", kind: "b2", group: "cloud", icon: "🪣", folder: false },
  { type: "dropbox", kind: "dropbox", group: "cloud", icon: "📦", folder: false },
  { type: "kdrive", kind: "kdrive", group: "cloud", icon: "🗂️", folder: false },
  { type: "onedrive", kind: "onedrive", group: "cloud", icon: "☁️", folder: false },
  { type: "pcloud", kind: "pcloud", group: "cloud", icon: "☁️", folder: false },
];
