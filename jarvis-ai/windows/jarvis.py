# -*- coding: utf-8 -*-
"""JARVIS Windows voice client. Local Windows actions + remote JARVIS CORE."""
import datetime
import json
import os
import queue
import subprocess
import threading
import tkinter as tk
import urllib.error
import urllib.parse
import urllib.request
import uuid
import webbrowser

import pyttsx3
import speech_recognition as sr

API_URL = os.environ.get(
    "JARVIS_API_URL",
    "https://jarvis-android1-1.onrender.com"
).rstrip("/") + "/chat"

APP_COMMANDS = {
    "блокнот": lambda: subprocess.Popen(["notepad.exe"]),
    "калькулятор": lambda: subprocess.Popen(["calc.exe"]),
    "проводник": lambda: os.startfile(os.path.expanduser("~")),
    "диспетчер задач": lambda: subprocess.Popen(["taskmgr.exe"]),
    "paint": lambda: subprocess.Popen(["mspaint.exe"]),
    "паинт": lambda: subprocess.Popen(["mspaint.exe"]),
}
WEBSITE_COMMANDS = {
    "youtube": "https://www.youtube.com",
    "ютуб": "https://www.youtube.com",
    "гугл": "https://www.google.com",
    "google": "https://www.google.com",
    "почта": "https://mail.google.com",
    "почту": "https://mail.google.com",
}

def ask_cloud(message, session_id):
    body = json.dumps({"message": message, "sessionId": session_id}).encode("utf-8")
    request = urllib.request.Request(
        API_URL, data=body,
        headers={"Content-Type": "application/json", "Accept": "application/json"},
        method="POST"
    )
    with urllib.request.urlopen(request, timeout=25) as response:
        payload = json.loads(response.read().decode("utf-8"))
    reply = payload.get("reply")
    if not isinstance(reply, str) or not reply.strip():
        raise ValueError("Облачное ядро вернуло пустой ответ")
    return reply.strip()

class JarvisApp:
    def __init__(self, root):
        self.root = root
        self.root.title("J.A.R.V.I.S. // CLOUD VOICE INTERFACE")
        self.root.geometry("850x600")
        self.root.minsize(720, 520)
        self.root.configure(bg="#06111d")
        self.listening = False
        self.worker = None
        self.events = queue.Queue()
        self.session_id = uuid.uuid4().hex

        self.recognizer = sr.Recognizer()
        self.recognizer.pause_threshold = 0.7
        self.recognizer.dynamic_energy_threshold = True

        self.engine = pyttsx3.init()
        self.engine.setProperty("rate", 178)
        self.engine.setProperty("volume", 0.95)
        self._choose_russian_voice()

        self._build_ui()
        self.root.after(120, self._process_events)
        self.log("Система загружена. Ядро: " + API_URL)
        self.set_status("ОЖИДАНИЕ", "#6ca9c9")
        threading.Thread(target=self._check_cloud, daemon=True).start()

    def _choose_russian_voice(self):
        try:
            for voice in self.engine.getProperty("voices"):
                desc = (voice.name + " " + voice.id).lower()
                if "russian" in desc or "ru-" in desc or "рус" in desc:
                    self.engine.setProperty("voice", voice.id)
                    break
        except Exception:
            pass

    def _build_ui(self):
        header = tk.Frame(self.root, bg="#06111d")
        header.pack(fill="x", padx=28, pady=(22, 8))
        tk.Label(header, text="J.A.R.V.I.S.", fg="#70e7ff", bg="#06111d",
                 font=("Segoe UI", 28, "bold")).pack(anchor="w")
        tk.Label(header, text="CLOUD BRAIN  /  WINDOWS VOICE INTERFACE",
                 fg="#54869b", bg="#06111d", font=("Consolas", 9)).pack(anchor="w")
        self.canvas = tk.Canvas(self.root, height=145, bg="#06111d", highlightthickness=0)
        self.canvas.pack(fill="x", padx=25, pady=4)
        self._draw_reactor()
        self.status = tk.Label(self.root, text="", fg="#6ca9c9", bg="#06111d",
                               font=("Consolas", 13, "bold"))
        self.status.pack(pady=(0, 12))
        controls = tk.Frame(self.root, bg="#06111d")
        controls.pack(pady=4)
        self.start_btn = tk.Button(controls, text="АКТИВИРОВАТЬ МИКРОФОН",
            command=self.start_listening, bg="#0b5268", fg="white",
            activebackground="#137b91", activeforeground="white", relief="flat",
            padx=20, pady=12, font=("Segoe UI", 10, "bold"), cursor="hand2")
        self.start_btn.grid(row=0, column=0, padx=7)
        self.stop_btn = tk.Button(controls, text="ОСТАНОВИТЬ",
            command=self.stop_listening, bg="#263746", fg="#d4e8ef",
            activebackground="#3a5265", activeforeground="white", relief="flat",
            padx=20, pady=12, font=("Segoe UI", 10, "bold"), cursor="hand2", state="disabled")
        self.stop_btn.grid(row=0, column=1, padx=7)
        tk.Label(self.root, text="ЖУРНАЛ СИСТЕМЫ", fg="#70e7ff", bg="#06111d",
                 font=("Consolas", 10, "bold")).pack(anchor="w", padx=30, pady=(18, 5))
        self.output = tk.Text(self.root, height=10, bg="#0a1c2a", fg="#b8dce8",
            insertbackground="white", relief="flat", font=("Consolas", 9),
            padx=12, pady=10, wrap="word", state="disabled")
        self.output.pack(fill="both", expand=True, padx=28, pady=(0, 12))
        tk.Label(self.root,
            text='«Джарвис, открой блокнот»  •  «Джарвис, который час»  •  «Джарвис, объясни физику»',
            fg="#52788a", bg="#06111d", font=("Segoe UI", 8)).pack(pady=(0, 14))

    def _draw_reactor(self):
        self.canvas.delete("all")
        cx, cy = 425, 72
        for radius, color, width in [(58, "#123c52", 2), (45, "#16718a", 2),
                                     (30, "#21b6d0", 2), (15, "#70e7ff", 2)]:
            self.canvas.create_oval(cx-radius, cy-radius, cx+radius, cy+radius,
                                    outline=color, width=width)
        self.canvas.create_oval(cx-6, cy-6, cx+6, cy+6, fill="#b5f7ff", outline="")
        self.canvas.create_text(cx, 137, text="CLOUD CORE // CONNECTING",
                                fill="#4d8499", font=("Consolas", 8))

    def log(self, text):
        stamp = datetime.datetime.now().strftime("%H:%M:%S")
        self.output.configure(state="normal")
        self.output.insert("end", f"[{stamp}] {text}\n")
        self.output.see("end")
        self.output.configure(state="disabled")

    def set_status(self, text, color):
        self.status.config(text=f"●  {text}", fg=color)

    def speak(self, text):
        self.events.put(("log", f"JARVIS: {text}"))
        try:
            self.engine.say(text)
            self.engine.runAndWait()
        except Exception:
            pass

    def _check_cloud(self):
        try:
            url = API_URL.rsplit("/chat", 1)[0].replace("/chat", "") + "/health"
            with urllib.request.urlopen(url, timeout=12) as response:
                data = json.loads(response.read().decode("utf-8"))
            self.events.put(("log", "Облачное ядро доступно: " + str(data.get("engine", "JARVIS"))))
            self.events.put(("status", ("ОБЛАЧНОЕ ЯДРО НА СВЯЗИ", "#70e7ff")))
        except Exception as exc:
            self.events.put(("log", "Пока нет связи с облаком: " + str(exc)))
            self.events.put(("status", ("ОЖИДАЮ СВЯЗЬ С ОБЛАКОМ", "#ffb36b")))

    def start_listening(self):
        if self.listening:
            return
        self.listening = True
        self.start_btn.config(state="disabled")
        self.stop_btn.config(state="normal")
        self.set_status("МИКРОФОН АКТИВЕН — СЛУШАЮ", "#70e7ff")
        self.log("Микрофон активирован. Обращайтесь по имени «Джарвис».")
        self.worker = threading.Thread(target=self._listen_loop, daemon=True)
        self.worker.start()

    def stop_listening(self):
        self.listening = False
        self.start_btn.config(state="normal")
        self.stop_btn.config(state="disabled")
        self.set_status("ОСТАНОВЛЕНО", "#6ca9c9")
        self.log("Прослушивание остановлено.")

    def _listen_loop(self):
        try:
            with sr.Microphone() as source:
                self.recognizer.adjust_for_ambient_noise(source, duration=0.8)
                while self.listening:
                    try:
                        audio = self.recognizer.listen(source, timeout=1, phrase_time_limit=7)
                    except sr.WaitTimeoutError:
                        continue
                    try:
                        phrase = self.recognizer.recognize_google(audio, language="ru-RU")
                        self.events.put(("heard", phrase))
                        self.handle_phrase(phrase)
                    except sr.UnknownValueError:
                        pass
                    except sr.RequestError:
                        self.events.put(("log", "Сервис распознавания речи недоступен. Проверьте интернет."))
                        self.events.put(("status", ("НЕТ СВЯЗИ", "#ffb36b")))
                        break
        except Exception as exc:
            self.events.put(("log", f"Ошибка микрофона: {exc}"))
            self.events.put(("status", ("ПРОВЕРЬТЕ МИКРОФОН", "#ff8c8c")))
        self.events.put(("finished", None))

    def handle_phrase(self, phrase):
        clean = phrase.lower().strip()
        self.events.put(("log", f"Распознано: {phrase}"))
        if "джарвис" not in clean and "jarvis" not in clean:
            return
        command = clean.replace("джарвис", "").replace("jarvis", "").strip(" ,.!?")
        if not command:
            self.speak("Я слушаю, сэр.")
            return
        if any(x in command for x in ["останови прослушивание", "выключи микрофон", "спасибо, джарвис"]):
            self.speak("Отключаю микрофон.")
            self.events.put(("stop", None))
            return
        if "который час" in command or "сколько времени" in command:
            self.speak("Сейчас " + datetime.datetime.now().strftime("%H:%M"))
            return
        if "какое сегодня число" in command or "какая сегодня дата" in command:
            self.speak("Сегодня " + datetime.datetime.now().strftime("%d.%m.%Y"))
            return
        if command.startswith(("найди ", "поищи ", "загугли ")):
            query = command.split(" ", 1)[1].strip()
            if query:
                webbrowser.open("https://www.google.com/search?q=" + urllib.parse.quote(query))
                self.speak("Открываю поиск.")
            return
        if command.startswith("открой "):
            target = command[6:].strip()
            for name, action in APP_COMMANDS.items():
                if target == name or name in target:
                    try:
                        action()
                        self.speak("Открываю " + name + ".")
                    except Exception as exc:
                        self.speak("Не удалось открыть приложение: " + str(exc))
                    return
            for name, url in WEBSITE_COMMANDS.items():
                if name in target:
                    webbrowser.open(url)
                    self.speak("Открываю " + name + ".")
                    return
            if "браузер" in target or "интернет" in target:
                webbrowser.open("https://www.google.com")
                self.speak("Открываю браузер.")
                return
        self.events.put(("status", ("СПРАШИВАЮ ОБЛАЧНОЕ ЯДРО", "#70e7ff")))
        try:
            answer = ask_cloud(command, self.session_id)
            self.speak(answer)
            self.events.put(("status", ("ОБЛАЧНОЕ ЯДРО НА СВЯЗИ", "#70e7ff")))
        except urllib.error.HTTPError as exc:
            self.speak("Сэр, облачный сервер вернул ошибку " + str(exc.code))
            self.events.put(("status", ("ОШИБКА ОБЛАЧНОГО ЯДРА", "#ff8c8c")))
        except Exception as exc:
            self.speak("Сэр, сейчас не удалось связаться с облачным ядром.")
            self.events.put(("log", "Ошибка запроса: " + str(exc)))
            self.events.put(("status", ("НЕТ СВЯЗИ С ОБЛАКОМ", "#ffb36b")))

    def _process_events(self):
        try:
            while True:
                kind, payload = self.events.get_nowait()
                if kind == "log":
                    self.log(payload)
                elif kind == "heard":
                    self.set_status("КОМАНДА ПОЛУЧЕНА", "#70e7ff")
                elif kind == "status":
                    self.set_status(*payload)
                elif kind == "stop":
                    self.stop_listening()
                elif kind == "finished" and self.listening:
                    self.listening = False
                    self.start_btn.config(state="normal")
                    self.stop_btn.config(state="disabled")
        except queue.Empty:
            pass
        self.root.after(120, self._process_events)

if __name__ == "__main__":
    root = tk.Tk()
    app = JarvisApp(root)
    root.mainloop()
