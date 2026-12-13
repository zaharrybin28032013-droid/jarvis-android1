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
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            setBackgroundColor(Color.rgb(1, 9, 18))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        titleText(panel, "J.A.R.V.I.S.", 32f, cyan, 8)
        status = titleText(panel, "SYSTEM ONLINE", 14f, Color.WHITE, 2)
        val greeting = TextView(this).apply {
            text = "Привет!\nЧем могу помочь?"
            textSize = 19f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(3, 21, 36)); setStroke(2, cyan); cornerRadius = dp(20).toFloat()
            }
        }
        panel.addView(greeting, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(10), 0, dp(2)) })
        val reactor = titleText(panel, "◎", 104f, cyan, 0)
        reactor.text = "◉"\n        reactor.layoutParams = LinearLayout.LayoutParams(-1, dp(112))
        listenButton = Button(this).apply {
            text = "АКТИВИРОВАТЬ ГОЛОС"
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(0, 115, 155)))\n            minHeight = dp(52); minWidth = 0\n            setPadding(dp(8), dp(6), dp(8), dp(6))\n            isAllCaps = false
            setOnClickListener { if (wakeMode) stopWakeMode() else startWakeMode() }
        }
        panel.addView(listenButton, LinearLayout.LayoutParams(-1, dp(52)).apply { setMargins(0, dp(6), 0, dp(4)) })
        log = titleText(panel, "Скажите: «Привет, Джарвис»", 15f, Color.LTGRAY, 8)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun actionRow(left: String, right: String, a: () -> Unit, b: () -> Unit) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun button(label: String, run: () -> Unit) = Button(this).apply {
                text = label; textSize = 13f; isAllCaps = false\n                minHeight = dp(52); minWidth = 0\n                setPadding(dp(4), dp(6), dp(4), dp(6))
                setTextColor(Color.WHITE)
                setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(4, 39, 59)))
                setOnClickListener { run() }
            }
            row.addView(button(left, a), LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            row.addView(button(right, b), LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            actions.addView(row)
        }
        actionRow("Яндекс.Карты", "Найти в интернете", { launchMaps() }, { open("https://yandex.ru/search/") })
        actionRow("VK Музыка", "YouTube", { launchVkMusic() }, { open("https://m.youtube.com") })
        actionRow("Камера", "Время и дата", { launchCamera() }, { speak("Сейчас " + SimpleDateFormat("HH:mm, d MMMM yyyy", Locale("ru")).format(Date())) })
        actionRow("Настройки", "Помощь", { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }, { speak("Скажите: Привет, Джарвис, затем назовите команду. Я открываю карты, VK Музыку, камеру, YouTube и поиск.") })
        panel.addView(actions, LinearLayout.LayoutParams(-1, -2))
        val commands = titleText(panel, "КОМАНДЫ: «Привет, Джарвис» • «Открой VK Музыку» • «Открой камеру» • «Открой Яндекс Карты»", 12f, Color.LTGRAY, 12)
        scroll.addView(panel)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()\n\n    private fun titleText(parent: LinearLayout, value: String, size: Float, color: Int, pad: Int): TextView {
        val view = TextView(this).apply {
            text = value; textSize = size; setTextColor(color); includeFontPadding = true
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(pad), dp(6), dp(pad))
        }
        parent.addView(view, LinearLayout.LayoutParams(-1, -2))
        return view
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
