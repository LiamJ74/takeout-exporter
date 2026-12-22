import { describe, it, expect, beforeEach, afterEach } from "vitest";
import { createServer, type Server } from "node:http";
import { mkdtempSync, writeFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { AddressInfo } from "node:net";
import { kdriveBackend, kdriveSender, testKDrive, KDriveError } from "../../src/main/engine/kdrive.js";

// Faux serveur Infomaniak : enregistre les requêtes et renvoie des réponses programmables,
// comme RAFALE_KDRIVE_API dans Rafale (aucun vrai jeton ni vrai compte).
interface Hit { method: string; path: string; query: URLSearchParams; auth?: string; body: Buffer; json?: unknown }
type Body = unknown | ((h: Hit) => unknown);
interface Fake { url: string; hits: Hit[]; reply: (match: (h: Hit) => boolean, status: number, body: Body) => void; close: () => Promise<void> }

async function fakeKDrive(): Promise<Fake> {
  const hits: Hit[] = [];
  const rules: Array<{ match: (h: Hit) => boolean; status: number; body: Body }> = [];
  const srv: Server = createServer((req, res) => {
    const chunks: Buffer[] = [];
    req.on("data", (c) => chunks.push(c as Buffer));
    req.on("end", () => {
      const u = new URL(req.url ?? "/", "http://x");
      const body = Buffer.concat(chunks);
      let json: unknown; try { json = body.length ? JSON.parse(body.toString()) : undefined; } catch { /* corps brut */ }
      const hit: Hit = { method: req.method ?? "", path: u.pathname, query: u.searchParams, auth: req.headers.authorization, body, json };
      hits.push(hit);
      const rule = rules.find((r) => r.match(hit));
      const status = rule?.status ?? 200;
      const payload = rule ? (typeof rule.body === "function" ? (rule.body as (h: Hit) => unknown)(hit) : rule.body) : { result: "success", data: { id: 999 } };
      res.writeHead(status, { "content-type": "application/json" });
      res.end(JSON.stringify(payload));
    });
  });
  await new Promise<void>((r) => srv.listen(0, "127.0.0.1", r));
  const port = (srv.address() as AddressInfo).port;
  return {
    url: `http://127.0.0.1:${port}`,
    hits,
    reply: (match, status, body) => rules.unshift({ match, status, body }),
    close: () => new Promise((r) => srv.close(() => r())),
  };
}

let fake: Fake;
let dir: string;
beforeEach(async () => { fake = await fakeKDrive(); dir = mkdtempSync(join(tmpdir(), "kdrive-")); });
afterEach(async () => { await fake.close(); rmSync(dir, { recursive: true, force: true }); });

const noRetry = { retryDelaysMs: [] as number[] };

describe("kdriveBackend — petit fichier", () => {
  it("envoie en une requête vers upload avec directory_path, file_name, conflict=version", async () => {
    const f = join(dir, "a.jpg"); writeFileSync(f, "coucou");
    fake.reply((h) => h.path.endsWith("/upload"), 200, { result: "success", data: { id: 111 } });
    const b = kdriveBackend("42", "TOK", { api: fake.url, ...noRetry });
    const id = await b.upload("2016/a.jpg", f, 6);
    const up = fake.hits.find((h) => h.path === "/3/drive/42/upload")!;
    expect(up.method).toBe("POST");
    expect(up.auth).toBe("Bearer TOK");
    expect(up.query.get("directory_id")).toBe("1");
    expect(up.query.get("directory_path")).toBe("2016");
    expect(up.query.get("file_name")).toBe("a.jpg");
    expect(up.query.get("total_size")).toBe("6");
    expect(up.query.get("conflict")).toBe("version");
    expect(up.body.toString()).toBe("coucou"); // corps = fichier brut
    expect(id).toBe("111");
  });

  it("fichier à la racine : pas de directory_path", async () => {
    const f = join(dir, "r.jpg"); writeFileSync(f, "x");
    const b = kdriveBackend("42", "TOK", { api: fake.url, ...noRetry });
    await b.upload("r.jpg", f, 1);
    const up = fake.hits.find((h) => h.path === "/3/drive/42/upload")!;
    expect(up.query.get("directory_path")).toBe(null);
  });
});

describe("kdriveBackend — gros fichier (session)", () => {
  it("découpe en morceaux numérotés depuis 1, dans l'ordre, et termine", async () => {
    const data = Buffer.from("0123456789ABCDEF"); // 16 octets
    const f = join(dir, "big.bin"); writeFileSync(f, data);
    fake.reply((h) => h.path.endsWith("/session/start"), 200, { result: "success", data: { token: "T", upload_url: "" } });
    fake.reply((h) => h.path.endsWith("/finish"), 200, { result: "success", data: { file: { id: 222 } } });
    const b = kdriveBackend("42", "TOK", { api: fake.url, chunkSize: 5, ...noRetry });
    const id = await b.upload("v.bin", f, data.length);

    const start = fake.hits.find((h) => h.path.endsWith("/session/start"))!;
    expect(start.json).toMatchObject({ conflict: "version", directory_id: 1, file_name: "v.bin", total_size: 16, total_chunks: 4 });
    const chunks = fake.hits.filter((h) => h.path.includes("/chunk"));
    expect(chunks.map((c) => c.query.get("chunk_number"))).toEqual(["1", "2", "3", "4"]);
    expect(chunks.map((c) => Number(c.query.get("chunk_size")))).toEqual([5, 5, 5, 1]);
    expect(Buffer.concat(chunks.map((c) => c.body)).toString()).toBe(data.toString()); // octets reconstruits
    expect(id).toBe("222");
  });

  it("session expirée (not_found) : recommence une fois depuis une nouvelle session", async () => {
    const f = join(dir, "big.bin"); writeFileSync(f, Buffer.alloc(12, 1));
    let starts = 0;
    fake.reply((h) => h.path.endsWith("/session/start"), 200, () => { starts++; return { result: "success", data: { token: `T${starts}`, upload_url: "" } }; });
    // La 1re session (T1) renvoie une erreur de session sur son chunk ; la 2e (T2) passe.
    fake.reply((h) => h.path.includes("/session/T1/chunk"), 404, { result: "error", error: { code: "upload_session_not_found" } });
    fake.reply((h) => h.path.endsWith("/finish"), 200, { result: "success", data: { file: { id: 333 } } });
    const b = kdriveBackend("42", "TOK", { api: fake.url, chunkSize: 5, ...noRetry });
    const id = await b.upload("v.bin", f, 12);
    expect(id).toBe("333");
    expect(fake.hits.filter((h) => h.path.endsWith("/session/start")).length).toBe(2);
  });
});

describe("kdriveBackend — exists / erreurs", () => {
  it("exists descend le chemin segment par segment", async () => {
    fake.reply((h) => h.method === "GET" && h.query.get("name") === "2016", 200, { result: "success", data: { id: 5 } });
    fake.reply((h) => h.method === "GET" && h.query.get("name") === "a.jpg", 200, { result: "success", data: { id: 9 } });
    const b = kdriveBackend("42", "TOK", { api: fake.url, ...noRetry });
    expect(await b.exists("2016/a.jpg")).toBe(true);
    const looks = fake.hits.filter((h) => h.method === "GET");
    expect(looks[0].path).toBe("/3/drive/42/files/1/name");
    expect(looks[1].path).toBe("/3/drive/42/files/5/name");
  });

  it("exists = false quand un segment est 404", async () => {
    fake.reply((h) => h.method === "GET", 404, { result: "error", error: { code: "not_found" } });
    const b = kdriveBackend("42", "TOK", { api: fake.url, ...noRetry });
    expect(await b.exists("2016/absent.jpg")).toBe(false);
  });

  it("401 → erreur identifiants ; code 'not_found' → notFound", async () => {
    fake.reply((h) => h.path.endsWith("/upload"), 401, { result: "error", error: { code: "unauthorized" } });
    const f = join(dir, "a.jpg"); writeFileSync(f, "x");
    const b = kdriveBackend("42", "BAD", { api: fake.url, ...noRetry });
    await expect(b.upload("a.jpg", f, 1)).rejects.toThrow(/401/);
    try { await b.upload("a.jpg", f, 1); } catch (e) { expect((e as KDriveError).notFound).toBe(false); }
  });

  it("ID de drive non numérique refusé", () => {
    expect(() => kdriveBackend("4a2", "TOK", { api: fake.url })).toThrow();
  });
});

describe("testKDrive", () => {
  it("ok : envoie une sonde puis la supprime", async () => {
    fake.reply((h) => h.method === "GET", 200, { result: "success", data: { id: 7 } }); // le fichier sonde existe → supprimable
    const r = await testKDrive("42", "TOK", { api: fake.url, ...noRetry });
    expect(r.ok).toBe(true);
    expect(fake.hits.some((h) => h.method === "POST" && h.path === "/3/drive/42/upload")).toBe(true);
    expect(fake.hits.some((h) => h.method === "DELETE" && h.path === "/2/drive/42/files/7")).toBe(true);
  });

  it("ko : jeton refusé → message, pas d'exception", async () => {
    fake.reply((h) => h.path.endsWith("/upload"), 401, { result: "error", error: { code: "unauthorized" } });
    const r = await testKDrive("42", "BAD", { api: fake.url, ...noRetry });
    expect(r.ok).toBe(false);
    expect(r.message).toMatch(/401/);
  });
});

describe("kdriveSender (interface Sender)", () => {
  it("route driveId=fs et jeton=secret de la destination", async () => {
    const f = join(dir, "a.jpg"); writeFileSync(f, "hi");
    const sender = kdriveSender({ api: fake.url, ...noRetry });
    await sender.sendFile({ name: "kdrive", kind: "kdrive", fs: "77", secret: "ZZ" }, "2020/a.jpg", f);
    const up = fake.hits.find((h) => h.path === "/3/drive/77/upload")!;
    expect(up.auth).toBe("Bearer ZZ");
    expect(up.query.get("file_name")).toBe("a.jpg");
  });
});
