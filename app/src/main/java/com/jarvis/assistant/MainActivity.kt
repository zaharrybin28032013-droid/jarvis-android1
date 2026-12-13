package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.*
import android.graphics.Color
import android.view.Gravity
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private var recognizer: SpeechRecognizer? = null
    private lateinit var status: TextView
    private lateinit var log: TextView
    private val cyan = Color.rgb(0, 220, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(2, 12, 24)
        window.navigationBarColor = Color.BLACK
        tts = TextToSpeech(this, this)
        buildUi()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(24, 28, 24, 24); setBackgroundColor(Color.rgb(2, 12, 24))
        }
        val title = TextView(this).apply {
            text = "J.A.R.V.I.S."; textSize = 30f; letterSpacing = .25f
            setTextColor(cyan); gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "SYSTEM ONLINE"; textSize = 13f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER; setPadding(0, 12, 0, 24)
        }
        val reactor = TextView(this).apply {
            text = "◎"; textSize = 112f; setTextColor(cyan); gravity = Gravity.CENTER
        }
        val listen = Button(this).apply {
            text = "АКТИВИРОВАТЬ ГОЛОС"; textSize = 15f
            setOnClickListener { startListening() }
        }
        log = TextView(this).apply {
            text = "Ожидаю команду, сэр."; textSize = 16f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER; setPadding(8, 24, 8, 12)
        }
        val help = TextView(this).apply {
            text = "Команды: время • дата • YouTube • Google • карты • настройки • помощь"
            textSize = 12f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
            setPadding(8, 18, 8, 0)
        }
        root.addView(title, LinearLayout.LayoutParams(-1, -2))
        root.addView(status, LinearLayout.LayoutParams(-1, -2))
        root.addView(reactor, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(listen, LinearLayout.LayoutParams(-1, -2))
        root.addView(log, LinearLayout.LayoutParams(-1, -2))
        root.addView(help, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Распознавание речи недоступно на этом устройстве."); return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { status.text = "СЛУШАЮ..." }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { status.text = "ОБРАБОТКА..." }
            override fun onError(error: Int) { status.text = "SYSTEM ONLINE"; log.text = "Не удалось распознать речь. Попробуйте ещё раз." }
            override fun onResults(results: Bundle?) {
                status.text = "SYSTEM ONLINE"
                val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                handleCommand(phrase)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Слушаю вас")
        }
        recognizer?.startListening(intent)
    }

    private fun handleCommand(raw: String) {
        val q = raw.lowercase(Locale("ru"))
        log.text = "Вы: $raw"
        when {
            "время" in q -> speak("Сейчас " + SimpleDateFormat("HH:mm", Locale("ru")).format(Date()))
            "дата" in q || "число" in q -> speak("Сегодня " + SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date()))
            "youtube" in q || "ютуб" in q -> { speak("Открываю YouTube"); open("https://m.youtube.com") }
            "google" in q || "гугл" in q -> { speak("Открываю Google"); open("https://google.com") }
            "карты" in q -> { speak("Открываю карты"); open("https://maps.google.com") }
            "настройки" in q -> { speak("Открываю настройки"); startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
            "помощь" in q || "команды" in q -> speak("Я умею сообщать время и дату, открывать YouTube, Google, карты и настройки.")
            else -> speak("Пока я не знаю эту команду. Скажите помощь, чтобы услышать список команд.")
        }
    }

    private fun open(url: String) { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
    private fun speak(message: String) { log.text = message; if (::tts.isInitialized) tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis") }
    override fun onInit(statusCode: Int) { if (statusCode == TextToSpeech.SUCCESS) tts.language = Locale("ru", "RU") }
    override fun onDestroy() { recognizer?.destroy(); if (::tts.isInitialized) tts.shutdown(); super.onDestroy() }
}
