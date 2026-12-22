import http from "node:http";
import { answerMessage } from "./brain.js";

const PORT = Number(process.env.PORT || 3000);
const APP_TOKEN = process.env.JARVIS_APP_TOKEN || "";
const MAX_BODY_BYTES = 16 * 1024;
const WINDOW_MS = 60_000;
const MAX_REQUESTS_PER_WINDOW = 20;
const requests = new Map();

function send(res, status, data) {
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff"
  });
  res.end(JSON.stringify(data));
}

function allowedByRateLimit(key) {
  const now = Date.now();
  const record = requests.get(key);
  if (!record || now - record.start >= WINDOW_MS) {
    requests.set(key, { start: now, count: 1 });
    return true;
  }
  if (record.count >= MAX_REQUESTS_PER_WINDOW) return false;
  record.count += 1;
  return true;
}

async function readJson(req) {
  let raw = "";
  for await (const chunk of req) {
    raw += chunk;
    if (Buffer.byteLength(raw, "utf8") > MAX_BODY_BYTES) {
      const error = new Error("Request too large");
      error.status = 413;
      throw error;
    }
  }
  try { return JSON.parse(raw || "{}"); }
  catch {
    const error = new Error("Invalid JSON");
    error.status = 400;
    throw error;
  }
}

const server = http.createServer(async (req, res) => {
  const path = new URL(req.url || "/", "http://localhost").pathname;
  if (req.method === "GET" && path === "/health") {
    return send(res, 200, { ok: true, service: "JARVIS AI", engine: "jarvis-core-0.2" });
  }
  if (req.method !== "POST" || path !== "/chat") return send(res, 404, { error: "Not found" });
  if (APP_TOKEN && req.headers["x-jarvis-token"] !== APP_TOKEN) return send(res, 401, { error: "Unauthorized" });

  const ip = req.socket.remoteAddress || "unknown";
  if (!allowedByRateLimit(ip)) return send(res, 429, { error: "Rate limit reached. Try again in a minute." });

  try {
    const body = await readJson(req);
    if (typeof body.message !== "string" || !body.message.trim() || body.message.length > 4000) {
      return send(res, 400, { error: "message must be a non-empty string up to 4000 characters" });
    }
    if (body.sessionId !== undefined && (typeof body.sessionId !== "string" || !/^[a-zA-Z0-9_-]{1,64}$/u.test(body.sessionId))) {
      return send(res, 400, { error: "sessionId must contain 1-64 letters, numbers, underscores or hyphens" });
    }
    const result = await answerMessage(body.message, { sessionId: body.sessionId });
    return send(res, 200, result);
  } catch (error) {
    const status = error.status || 502;
    return send(res, status, { error: status === 502 ? "Search service is temporarily unavailable" : error.message });
  }
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`JARVIS AI core 0.2 listening on http://127.0.0.1:${PORT}`);
});
