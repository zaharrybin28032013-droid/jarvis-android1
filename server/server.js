import http from "node:http";

const PORT = Number(process.env.PORT || 3000);
const GEMINI_API_KEY = process.env.GEMINI_API_KEY;
const JARVIS_APP_TOKEN = process.env.JARVIS_APP_TOKEN || "";
const MODEL = process.env.GEMINI_MODEL || "gemini-2.5-flash";
const MAX_BODY = 64 * 1024;

function send(res, status, body) {
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff"
  });
  res.end(JSON.stringify(body));
}

const server = http.createServer(async (req, res) => {
  if (req.method === "GET" && req.url === "/health") {
    return send(res, 200, { ok: true, service: "JARVIS Gemini bridge", model: MODEL });
  }
  if (req.method !== "POST" || req.url !== "/chat") return send(res, 404, { error: "Not found" });
  if (JARVIS_APP_TOKEN && req.headers["x-jarvis-token"] !== JARVIS_APP_TOKEN) {
    return send(res, 401, { error: "Unauthorized" });
  }
  if (!GEMINI_API_KEY) return send(res, 503, { error: "Server is missing GEMINI_API_KEY" });

  try {
    let raw = "";
    for await (const chunk of req) {
      raw += chunk;
      if (Buffer.byteLength(raw, "utf8") > MAX_BODY) return send(res, 413, { error: "Request too large" });
    }
    const body = JSON.parse(raw || "{}");
    if (!Array.isArray(body.messages) || body.messages.length === 0 || body.messages.length > 20) {
      return send(res, 400, { error: "messages must be an array of 1 to 20 items" });
    }
    const contents = body.messages.map((m) => {
      if (!["user", "assistant"].includes(m.role) || typeof m.content !== "string") {
        throw new Error("Invalid message format");
      }
      return {
        role: m.role === "assistant" ? "model" : "user",
        parts: [{ text: m.content.slice(0, 12000) }]
      };
    });

    const upstream = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(MODEL)}:generateContent`,
      {
        method: "POST",
        headers: {
          "x-goog-api-key": GEMINI_API_KEY,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          system_instruction: {
            parts: [{ text: "Ты J.A.R.V.I.S. — дружелюбный, умный и лаконичный голосовой помощник. Отвечай на русском, если пользователь пишет по-русски. Помогай с обычными вопросами. Не утверждай, что выполнил действие на телефоне, если приложение явно не сообщило об этом." }]
          },
          contents,
          generationConfig: { maxOutputTokens: 1200, temperature: 0.7 }
        }),
        signal: AbortSignal.timeout(85000)
      }
    );

    const result = await upstream.json();
    if (!upstream.ok) {
      console.error("Gemini API error:", upstream.status, result?.error?.message || "unknown");
      return send(res, upstream.status === 429 ? 429 : 502, {
        error: result?.error?.message || "Gemini request failed"
      });
    }
    const reply = (result.candidates?.[0]?.content?.parts || [])
      .map((part) => part.text || "")
      .join("\\n").trim();
    if (!reply) return send(res, 502, { error: "Gemini returned no text" });
    return send(res, 200, { reply });
  } catch (error) {
    console.error("JARVIS bridge error:", error?.message || error);
    return send(res, 400, { error: "Invalid request or upstream connection failed" });
  }
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`JARVIS Gemini bridge listening on port ${PORT}`);
});
