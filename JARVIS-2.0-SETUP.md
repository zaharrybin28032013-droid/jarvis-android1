# J.A.R.V.I.S. 2.0 — ChatGPT connection

## What is included
- New Android home screen with a central arc-reactor graphic.
- Icon-only shortcuts for Maps, VK Music, Camera and Time.
- Text chat, Russian speech-to-text input and spoken assistant replies.
- A small Node.js bridge. The OpenAI API key stays on the server, never in the APK.

## Deploy the bridge
1. Create an OpenAI API key in the OpenAI API platform. API billing is separate from a ChatGPT subscription.
2. In Render, choose **New → Blueprint** and connect this repository. Render will read `render.yaml`.
3. In the new service's Environment settings, set `OPENAI_API_KEY` to your secret key. Keep it private.
4. Wait for deployment. Open `https://YOUR-SERVICE.onrender.com/health`; it should return `{"ok":true,...}`.
5. Copy the service's generated `JARVIS_APP_TOKEN` value from its Environment settings.

## Connect the Android app
1. Install the JARVIS 2.0 APK from the GitHub Actions artifact.
2. Open JARVIS and tap the ⚙ icon.
3. Set the endpoint to `https://YOUR-SERVICE.onrender.com/chat`.
4. Paste the `JARVIS_APP_TOKEN` value in the token field and save.
5. Send a test question.

The free Render service may sleep when idle and take a little time to wake up. OpenAI API usage may incur charges. Never put the OpenAI key in the Android app, a public repository, or a chat message.

## API contract
Android sends `POST /chat` with `{"messages":[{"role":"user","content":"Hello"}]}`.
The bridge responds with `{"reply":"..."}`.
The bridge calls the OpenAI Responses API and returns the model's text.
