import io
import os

import edge_tts
from fastapi import FastAPI, HTTPException
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field

app = FastAPI(title="JARVIS Voice Service", version="1.0.0")

VOICE = os.getenv("JARVIS_VOICE", "ru-RU-DmitryNeural")
RATE = os.getenv("JARVIS_RATE", "-5%")
PITCH = os.getenv("JARVIS_PITCH", "-8Hz")


class SpeechRequest(BaseModel):
    text: str = Field(min_length=1, max_length=1000)


@app.get("/")
async def home():
    return {
        "service": "JARVIS Voice Service",
        "status": "online",
        "voice": VOICE,
        "usage": "POST /speak with JSON {\\"text\\":\\"Здравствуйте, сэр.\\"}",
    }


@app.get("/health")
async def health():
    return {"ok": True, "voice": VOICE}


@app.post("/speak")
async def speak(request: SpeechRequest):
    text = request.text.strip()
    if not text:
        raise HTTPException(status_code=400, detail="Text is empty")

    try:
        audio = io.BytesIO()
        communicator = edge_tts.Communicate(
            text=text,
            voice=VOICE,
            rate=RATE,
            pitch=PITCH,
        )
        async for chunk in communicator.stream():
            if chunk["type"] == "audio":
                audio.write(chunk["data"])
        audio.seek(0)
        return StreamingResponse(
            audio,
            media_type="audio/mpeg",
            headers={"Content-Disposition": 'inline; filename="jarvis.mp3"'},
        )
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"TTS provider error: {type(exc).__name__}")
