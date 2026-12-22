# JARVIS AI 1.0 — prototype

A new AI-first track kept separate from the legacy Android implementation.

## Product rules
- No ChatGPT, Groq, Gemini, or hosted language-model API is used as the assistant's brain.
- Internet access is used for retrieval/search and source links.
- The first prototype is hand-written routing and retrieval logic. It is **not yet a trained neural network**.
- A later milestone will implement and train a small language model from scratch: tokenizer, architecture, weights, dataset pipeline, and evaluations.
- Never put server secrets in the Android APK.

## Structure
- `server/`: Node.js HTTP service with no external AI dependencies.
- `server/src/brain.js`: deterministic JARVIS core and request routing.
- `server/src/web-search.js`: Russian Wikipedia retrieval adapter with citations.
- `server/test/`: offline tests.
- `render.yaml`: optional free Render deployment blueprint.

## Run on Windows 10
Install Node.js 20 LTS. In PowerShell, open `jarvis-ai/server` and run:

```powershell
npm test
npm start
```

Check `http://localhost:3000/health`.

Chat test:

```powershell
$body = @{ message = "Что такое нейронная сеть?" } | ConvertTo-Json
Invoke-RestMethod -Uri http://localhost:3000/chat -Method Post -ContentType "application/json" -Body $body
```

If `JARVIS_APP_TOKEN` is set, send it in the `X-Jarvis-Token` header.

## First prototype
- Health check.
- Chat endpoint.
- Russian greeting handling.
- Encyclopedia search for factual questions.
- Answers include source titles, excerpts, and URLs.
- No conversation content is persisted by this service.

## Limits
This is a retrieval-and-routing prototype, not a general conversational neural model. Wikipedia coverage and freshness are limited. Internet is required for factual lookup. Free hosting may sleep, have quotas, or change terms; it is for testing, not guaranteed 24/7 service.

## Next milestones
1. Android API client integration.
2. User-controlled conversation memory stored on device.
3. Small Transformer implemented from scratch and trained on a curated dataset.
4. Evaluations for factuality, safety, Russian quality, latency, and resource use.
