// Domaines que le navigateur dédié a le droit de charger (connexion, Takeout, téléchargements).
// Tout le reste est bloqué : le navigateur est réservé à Takeout.

const EXACT_HOSTS = new Set([
  "accounts.google.com",
  "takeout.google.com",
  "myaccount.google.com",
  "apis.google.com",
  "play.google.com",
  "accounts.youtube.com",
]);
const SUFFIXES = ["gstatic.com", "usercontent.google.com"];
// googleusercontent.com héberge aussi du contenu de tiers (Apps Script…) : seulement les serveurs d'images lhN
const IMAGE_HOST = /^lh\d+\.googleusercontent\.com$/;
// www.google.com : seulement ce que la page de connexion utilise (captcha, redirections de compte)
const WWW_GOOGLE_PATHS = ["/recaptcha/", "/accounts/"];

export function isAllowedUrl(raw: string): boolean {
  let u: URL;
  try { u = new URL(raw); } catch { return false; }
  if (u.protocol === "data:" || raw === "about:blank") return true;
  if (u.protocol === "blob:") return isAllowedUrl(u.pathname);
  if (u.protocol !== "https:" && u.protocol !== "wss:") return false;
  const h = u.hostname;
  if (EXACT_HOSTS.has(h) || IMAGE_HOST.test(h)) return true;
  if (SUFFIXES.some((s) => h === s || h.endsWith("." + s))) return true;
  return h === "www.google.com" && WWW_GOOGLE_PATHS.some((p) => u.pathname.startsWith(p));
}
