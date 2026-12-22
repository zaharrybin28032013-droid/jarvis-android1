# Android integration contract

Base URL is configured per build/environment; do not hardcode a secret token in the APK.

## POST /chat
Request:
```json
{ "message": "Джарвис, что такое нейронная сеть?" }
```

Response:
```json
{
  "reply": "Сэр, вот что удалось найти: ...",
  "sources": [
    { "title": "Нейронная сеть", "url": "https://ru.wikipedia.org/?curid=..." }
  ],
  "engine": "jarvis-rule-core-0.1"
}
```

Errors: 400 invalid input, 401 optional server token mismatch, 404 unknown route, 429 rate limit, 502 retrieval service unavailable.

## GET /health
Returns `{ "ok": true, "service": "JARVIS AI prototype", "engine": "jarvis-rule-core-0.1" }`.

## Android behavior
- Send requests over HTTPS only once deployed publicly.
- Show a clear offline/search-unavailable message.
- Render source links as clickable links; never hide that content came from external sources.
- Keep chat history locally and let the user clear it.
- Do not upload microphone audio in this first milestone; Android speech-to-text supplies text to this endpoint.
- Never ship a shared secret in the APK. A public app token can be extracted; before public release add abuse protection, per-install authentication strategy, quotas, and monitoring.
