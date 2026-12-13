import http from "node:http";

const PORT = Number(process.env.PORT || 3000);
const OPENAI_API_KEY = process.env.OPENAI_API_KEY;
const JARVIS_APP_TOKEN = process.env.JARVIS_APP_TOKEN || "";
const MODEL = process.env.OPENAI_MODEL || "gpt-6.2-astra";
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
    return send(res, 200, { ok: true, service: "JARVIS ChatGPT bridge" });
  }
  if (req.method !== "POST" || req.url !== "/chat") {
    return send(res, 404, { error: "Not found" });
  }
  if (JARVIS_APP_TOKEN && req.headers["x-jarvis-token"] !== JARVIS_APP_TOKEN) {
    return send(res, 401, { error: "Unauthorized" });
  }
  if (!OPENAI_API_KEY) {
    return send(res, 503, { error: "Server is missing OPENAI_API_KEY" });
  }

  try {
    let raw = "";
    for await (const chunk of req) {
      raw += chunk;
      if (Buffer.byteLength(raw, "utf8") > MAX_BODY) {
        return send(res, 413, { error: "Request too large" });
      }
    }
    const body = JSON.parse(raw || "{}");
    if (!Array.isArray(body.messages) || body.messages.length === 0 || body.messages.length > 20) {
      return send(res, 400, { error: "messages must be an array of 1 to 20 items" });
    }
    const messages = body.messages.map((m) => {
      if (!["user", "assistant"].includes(m.role) || typeof m.content !== "string") {
        throw new Error("Invalid message format");
      }
      return { role: m.role, content: m.content.slice(0, 12000) };
    });

    const upstream = await fetch("https://api.openai.com/v1/responses", {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${OPENAI_API_KEY}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        model: MODEL,
        instructions: "Ты J.A.R.V.I.S. — дружелюбный, умный и лаконичный голосовой помощник. Отвечай на русском, если пользователь пишет по-русски. Помогай с любыми обычными вопросами. Не утверждай, что выполнил действие на телефоне, если приложение явно не сообщило об этом.",
        input: messages,
        store: false,
        max_output_tokens: 1200
      }),
      signal: AbortSignal.timeout(85000)
    });

    const result = await upstream.json();
    if (!upstream.ok) {
      console.error("OpenAI API error:", upstream.status, result?.error?.message || "unknown");
      return send(res, upstream.status === 429 ? 429 : 502, {
        error: result?.error?.message || "OpenAI request failed"
      });
    }

    let reply = typeof result.output_text === "string" ? result.output_text : "";
    if (!reply && Array.isArray(result.output)) {
      reply = result.output
        .filter((item) => item.type === "message")
        .flatMap((item) => item.content || [])
        .filter((part) => part.type === "output_text")
        .map((part) => part.text || "")
        .join("\n");
    }
    if (!reply.trim()) return send(res, 502, { error: "The model returned no text" });
    return send(res, 200, { reply: reply.trim() });
  } catch (error) {
    console.error("JARVIS bridge error:", error?.message || error);
    return send(res, 400, { error: "Invalid request or upstream connection failed" });
  }
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`JARVIS ChatGPT bridge listening on port ${PORT}`);
});