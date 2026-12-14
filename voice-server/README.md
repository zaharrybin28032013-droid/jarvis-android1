# JARVIS Voice Service

Small HTTP text-to-speech service for the Android JARVIS app.

## Render configuration

- Root Directory: `voice-server`
- Runtime: Python 3
- Build Command: `pip install -r requirements.txt`
- Start Command: `uvicorn main:app --host 0.0.0.0 --port $PORT`

## Endpoints

- `GET /` service information
- `GET /health` health check
- `POST /speak` JSON body: `{"text":"Здравствуйте, сэр."}`; returns MP3 audio

Default voice: Microsoft Edge TTS `ru-RU-DmitryNeural`.
The service does not clone any actor's voice. Voice availability depends on the upstream TTS provider.
