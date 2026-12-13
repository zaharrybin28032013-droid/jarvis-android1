package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
    private lateinit var listenButton: Button
    private val handler = Handler(Looper.getMainLooper())
    private var wakeMode = false
    private var waitingForCommand = false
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
            gravity = Gravity.CENTER; setPadding(0, 12, 0, 18)
        }
        val reactor = TextView(this).apply {
            text = "◎"; textSize = 112f; setTextColor(cyan); gravity = Gravity.CENTER
        }
        listenButton = Button(this).apply {
            text = "АКТИВИРОВАТЬ «ПРИВЕТ, ДЖАРВИС»"
            textSize = 13f
            setOnClickListener {
                if (wakeMode) stopWakeMode() else startWakeMode()
            }
        }
        log = TextView(this).apply {
            text = "Скажите: «Привет, Джарвис»"; textSize = 16f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER; setPadding(8, 20, 8, 12)
        }
        val help = TextView(this).apply {
            text = "Команды: время • дата • Яндекс.Карты • поиск • погода • YouTube • музыка • звонок • SMS • калькулятор • настройки • помощь"
            textSize = 12f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
            setPadding(8, 18, 8, 0)
        }
        root.addView(title, LinearLayout.LayoutParams(-1, -2))
        root.addView(status, LinearLayout.LayoutParams(-1, -2))
        root.addView(reactor, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(listenButton, LinearLayout.LayoutParams(-1, -2))
        root.addView(log, LinearLayout.LayoutParams(-1, -2))
        root.addView(help, LinearLayout.LayoutParams(-1, -2))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun actionRow(left: String, right: String, a: () -> Unit, b: () -> Unit) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun makeButton(label: String, run: () -> Unit) = Button(this).apply {
                text = label; textSize = 12f; isAllCaps = false
                setTextColor(Color.WHITE)
                setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(4, 45, 68)))
                setOnClickListener { run() }
            }
            row.addView(makeButton(left, a), LinearLayout.LayoutParams(0, 54, 1f))
            row.addView(makeButton(right, b), LinearLayout.LayoutParams(0, 54, 1f))
            actions.addView(row)
        }
        actionRow("Яндекс.Карты", "VK Музыка", { launchMaps() }, { launchVkMusic() })
        actionRow("Камера", "YouTube", { launchCamera() }, { open("https://m.youtube.com") })
        actionRow("Найти в интернете", "Настройки", { open("https://yandex.ru/search/") }, { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) })
        root.addView(actions, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun startWakeMode() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Распознавание речи недоступно на этом устройстве."); return
        }
        wakeMode = true
        waitingForCommand = false
        listenButton.text = "ОТКЛЮЧИТЬ ГОЛОСОВОЕ ОЖИДАНИЕ"
        log.text = "Скажите: «Привет, Джарвис»"
        listenCycle()
    }

    private fun stopWakeMode() {
        wakeMode = false
        waitingForCommand = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        status.text = "SYSTEM ONLINE"
        listenButton.text = "АКТИВИРОВАТЬ «ПРИВЕТ, ДЖАРВИС»"
        log.text = "Голосовое ожидание выключено."
    }

    private fun listenCycle() {
        if (!wakeMode || isFinishing) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { status.text = if (waitingForCommand) "СЛУШАЮ КОМАНДУ..." else "ОЖИДАЮ «ПРИВЕТ, ДЖАРВИС»" }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { status.text = "ОБРАБОТКА..." }
            override fun onError(error: Int) { scheduleListen(700) }
            override fun onResults(results: Bundle?) {
                val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                processSpeech(phrase)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try { recognizer?.startListening(intent) } catch (_: Exception) { scheduleListen(1200) }
    }

    private fun scheduleListen(delay: Long) {
        if (wakeMode) handler.postDelayed({ listenCycle() }, delay)
    }

    private fun processSpeech(raw: String) {
        val q = raw.lowercase(Locale("ru")).replace("ё", "е")
        if (!waitingForCommand) {
            if ("привет" in q && ("джарвис" in q || "жарвис" in q || "jarvis" in q)) {
                waitingForCommand = true
                speak("Слушаю вас.")
                scheduleListen(1100)
            } else scheduleListen(350)
            return
        }
        waitingForCommand = false
        handleCommand(raw)
        scheduleListen(1700)
    }

    private fun startOneShot() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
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
                handleCommand(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
        }
        recognizer?.startListening(intent)
    }

    private fun handleCommand(raw: String) {
        val q = raw.lowercase(Locale("ru")).replace("ё", "е")
        log.text = "Вы: $raw"
        when {
            "время" in q -> speak("Сейчас " + SimpleDateFormat("HH:mm", Locale("ru")).format(Date()))
            "дата" in q || "число" in q -> speak("Сегодня " + SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date()))
            "яндекс" in q && ("карт" in q || "навигатор" in q) || "карты" in q || "маршрут" in q || "навигатор" in q -> {
                launchMaps()
            }
            "youtube" in q || "ютуб" in q -> { speak("Открываю YouTube"); open("https://m.youtube.com") }
            "google" in q || "гугл" in q || "браузер" in q -> { speak("Открываю поиск"); open("https://google.com") }
            "найди" in q || "поиск" in q || "загугли" in q -> {
                val term = raw.replace(Regex("(?i)найди|поиск|загугли|в интернете"), "").trim()
                if (term.isBlank()) { speak("Что именно найти?"); if (wakeMode) { waitingForCommand = true; scheduleListen(900) } }
                else { speak("Ищу $term"); open("https://yandex.ru/search/?text=" + android.net.Uri.encode(term)) }
            }
            "погод" in q -> { speak("Открываю прогноз погоды"); open("https://yandex.ru/pogoda/") }
            "вк" in q || "вэ ка" in q || "vk" in q || "музык" in q || "песн" in q -> launchVkMusic()
            "камер" in q || "фото" in q || "сфотограф" in q -> launchCamera()
            "звон" in q || "позвони" in q -> {
                val number = raw.filter { it.isDigit() || it == '+' }
                speak("Открываю приложение телефона")
                val i = if (number.isNotBlank()) Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$number")) else Intent(Intent.ACTION_DIAL)
                startActivity(i)
            }
            "сообщен" in q || "смс" in q -> { speak("Открываю сообщения"); startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("smsto:"))) }
            "калькулятор" in q -> {
                speak("Открываю калькулятор")
                val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
                try { startActivity(i) } catch (_: Exception) { open("https://www.google.com/search?q=calculator") }
            }
            "настройки" in q -> { speak("Открываю настройки"); startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
            "помощь" in q || "команды" in q -> speak("Я умею открывать Яндекс Карты, искать в интернете, показывать погоду, открывать YouTube и музыку, телефон, сообщения, калькулятор, настройки, а также сообщать время и дату.")
            else -> speak("Пока я не знаю эту команду. Скажите помощь.")
        }
    }

    private fun launchMaps() {
        speak("Открываю Яндекс Карты")
        try {
            val i = packageManager.getLaunchIntentForPackage("ru.yandex.yandexmaps")
                ?: Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://yandex.ru/maps"))
            startActivity(i)
        } catch (_: Exception) { open("https://yandex.ru/maps") }
    }

    private fun launchVkMusic() {
        speak("Открываю VK Музыку")
        try {
            val i = packageManager.getLaunchIntentForPackage("ru.vk.music")
                ?: packageManager.getLaunchIntentForPackage("com.vkontakte.android")
            if (i != null) startActivity(i) else open("https://vk.com/music")
        } catch (_: Exception) { open("https://vk.com/music") }
    }

    private fun launchCamera() {
        speak("Открываю камеру")
        try { startActivity(Intent("android.media.action.IMAGE_CAPTURE")) }
        catch (_: Exception) { speak("Не удалось открыть камеру") }
    }

    private fun open(url: String) { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
    private fun speak(message: String) {
        log.text = message
        if (::tts.isInitialized) tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }
    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) tts.language = Locale("ru", "RU")
    }
    override fun onDestroy() {
        wakeMode = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        if (::tts.isInitialized) tts.shutdown()
        super.onDestroy()
    }
}
