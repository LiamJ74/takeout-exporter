import { describe, it, expect } from "vitest";
import { isAllowedUrl } from "../../src/main/google/allowlist.js";

const allowed = [
  "https://accounts.google.com/v3/signin",
  "https://takeout.google.com/",
  "https://myaccount.google.com/",
  "https://ssl.gstatic.com/x.js",
  "https://www.gstatic.com/x",
  "https://fonts.gstatic.com/x",
  "https://lh3.googleusercontent.com/a",
  "https://takeout-download.usercontent.google.com/download/x",
  "https://apis.google.com/js",
  "https://play.google.com/log",
  "https://www.google.com/recaptcha/api2/anchor",
  "https://accounts.youtube.com/accounts/SetSID",
  "data:text/plain,x",
  "blob:https://takeout.google.com/x",
  "about:blank",
  "wss://takeout.google.com/socket",
];
const refused = [
  "https://evil.io/?u=accounts.google.com",
  "https://accounts.google.com.evil.io/",
  "http://accounts.google.com/",
  "https://www.youtube.com/",
  "https://example.com/",
  "https://www.google.com/search?q=x",
  "chrome://settings",
  "file:///etc/passwd",
  "pas une url",
  "https://script.googleusercontent.com/macros/echo",
  "https://evil-site.googleusercontent.com/",
  "ws://takeout.google.com/socket",
];

describe("isAllowedUrl", () => {
  it.each(allowed)("autorise %s", (u) => expect(isAllowedUrl(u)).toBe(true));
  it.each(refused)("refuse %s", (u) => expect(isAllowedUrl(u)).toBe(false));
});
