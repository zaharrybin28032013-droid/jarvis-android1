# J.A.R.V.I.S. 2.1 — Groq setup

The Android app sends chat messages to this private server. The Groq API key stays in the server's environment variables and is never placed in the APK or repository.

## Account and API key
Groq Console accounts and API access are subject to Groq's current age and account requirements. If you are under 18, do not create an account by entering a false date of birth; ask a parent or guardian to review and administer the service where permitted.

1. Open https://console.groq.com/ and sign in only if eligible.
2. Create an API key in the Groq Console.
3. Keep the key private. Never paste it into this chat, the Android app, or a GitHub file.

## Deploy on Render
1. Open Render and create a new Blueprint from this GitHub repository.
2. Render reads `render.yaml` and creates the JARVIS Groq bridge.
3. In the service Environment settings, add `GROQ_API_KEY` with the key created in Groq Console.
4. Keep the generated `JARVIS_APP_TOKEN` secret; copy it privately for the app.
5. After deploy, check `https://YOUR-SERVICE.onrender.com/health`. It should return JSON with `ok: true` and the model name.

## Connect the Android app
1. Open JARVIS and tap ⚙.
2. Endpoint: `https://YOUR-SERVICE.onrender.com/chat`.
3. Token: paste the generated `JARVIS_APP_TOKEN`.
4. Save, then ask JARVIS a test question.

Groq's Free Plan has model-specific rate limits and is not unlimited. For example, the published table currently lists `openai/gpt-oss-20b` with 30 requests per minute, 1,000 per day, 8K tokens per minute and 200K per day; your exact limits may vary by account and can change. See https://console.groq.com/docs/rate-limits.

## API contract
Android sends `POST /chat` with `{"messages":[{"role":"user","content":"Hello"}]}`.
The bridge responds with `{"reply":"..."}`.
