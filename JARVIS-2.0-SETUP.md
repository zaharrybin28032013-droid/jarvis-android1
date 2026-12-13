# J.A.R.V.I.S. 2.0 — Google Gemini setup

The Android app sends chat messages to this private server. The Gemini API key stays in the server's environment variables and is never placed in the APK or repository.

## Deploy on Render
1. Open Render and create a new Blueprint from this GitHub repository.
2. Render reads `render.yaml` and creates the JARVIS Gemini bridge.
3. In the service Environment settings, add `GEMINI_API_KEY` with the key created in Google AI Studio.
4. Keep the generated `JARVIS_APP_TOKEN` secret; copy it privately for the app.
5. After deploy, check `https://YOUR-SERVICE.onrender.com/health`. It should return JSON with `ok: true` and the model name.

## Create a Gemini API key
Open https://aistudio.google.com/apikey and create a key. Select a model available on your account's free tier. The default configured model is `gemini-2.5-flash`; availability and free quotas can vary by account, region and current Google policy.

## Connect the Android app
1. Open JARVIS and tap ⚙.
2. Endpoint: `https://YOUR-SERVICE.onrender.com/chat`.
3. Token: paste the generated `JARVIS_APP_TOKEN`.
4. Save, then ask JARVIS a test question.

The Gemini API has a free tier with model and usage limits; it is not unlimited. Review Google's current pricing and rate limits: https://ai.google.dev/gemini-api/docs/pricing. Google states that free-tier content may be used to improve its products, so avoid sending sensitive personal information.

## API contract
Android sends `POST /chat` with `{"messages":[{"role":"user","content":"Hello"}]}`.
The bridge responds with `{"reply":"..."}`.
