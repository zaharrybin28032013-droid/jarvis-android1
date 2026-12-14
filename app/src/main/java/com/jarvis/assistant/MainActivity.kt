package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import kotlin.math.min

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private lateinit var status: TextView
    private lateinit var chat: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var messageInput: EditText
    private lateinit var send: Button
    private val worker = Executors.newSingleThreadExecutor()
    private var speechRecognizer: SpeechRecognizer? = null
    private var activityDestroyed = false
    private val history = mutableListOf<Pair<String, String>>()
    private val cyan = Color.rgb(0, 220, 255)
    private val prefs by lazy { getSharedPreferences("jarvis_v2", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(2, 12, 24)
        window.navigationBarColor = Color.BLACK
        tts = TextToSpeech(this, this)
        restoreHistory()
        buildScreen()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
        } else {
            startWakeService()
        }
    }

    private fun startWakeService() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(this, JarvisWakeService::class.java).setAction(JarvisWakeService.ACTION_GREETING)
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
            prefs.edit().putBoolean("wake_service_enabled", true).apply()
        } catch (_: Exception) {
            status.text = "VOICE SERVICE UNAVAILABLE"
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val command = intent.getStringExtra(JarvisWakeService.EXTRA_COMMAND)
        if (!command.isNullOrBlank()) {
            messageInput.setText(command)
            sendMessage()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startWakeService()
        } else if (requestCode == 10) {
            status.text = "MICROPHONE PERMISSION REQUIRED"
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun panel(fill: Int, stroke: Int = Color.rgb(0, 130, 170)) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(fill)
            setStroke(dp(1), stroke)
            cornerRadius = dp(18).toFloat()
        }

    private fun iconButton(glyph: String, hint: String) = Button(this).apply {
        text = glyph
        contentDescription = hint
        textSize = 21f
        isAllCaps = false
        minWidth = 0
        minHeight = 0
        setPadding(dp(2), dp(2), dp(2), dp(2))
        setTextColor(cyan)
        background = panel(Color.rgb(4, 34, 54))
    }

    private lateinit var homePage: LinearLayout
    private lateinit var chatPage: LinearLayout
    private lateinit var homeTab: Button
    private lateinit var chatTab: Button

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(6), dp(14), dp(8))
            setBackgroundColor(Color.rgb(1, 8, 17))
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "J.A.R.V.I.S."
            textSize = 26f
            letterSpacing = 0.12f
            setTextColor(cyan)
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        val settings = iconButton("⚙", "Настройки ИИ")
        settings.setOnClickListener { connectionSettings() }
        header.addView(settings, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(header)

        val pages = FrameLayout(this)
        homePage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val homeScroll = ScrollView(this)
        val homeContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, dp(8))
        }
        status = TextView(this).apply {
            text = "SYSTEM ONLINE  •  AI STANDBY"
            textSize = 11f
            letterSpacing = 0.13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(6))
        }
        homeContent.addView(status)
        homeContent.addView(ReactorView(), LinearLayout.LayoutParams(-1, dp(250)))
        homeContent.addView(TextView(this).apply {
            text = "ДОБРО ПОЖАЛОВАТЬ, СЭР"
            textSize = 13f
            letterSpacing = 0.12f
            setTextColor(cyan)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(18))
        })
        homeContent.addView(TextView(this).apply {
            text = "БЫСТРЫЙ ДОСТУП"
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.START
            setPadding(dp(4), dp(6), dp(4), dp(10))
        })
        val shortcuts = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val actions = listOf(
            Triple("⌖", "Карты", { launchMaps() }),
            Triple("♫", "Музыка", { launchMusic() }),
            Triple("▣", "Камера", { launchCamera() }),
            Triple("◷", "Время", { sayTime() }),
            Triple("▦", "Приложения", { showInstalledApps() })
        )
        actions.forEach { a ->
            val b = iconButton(a.first, a.second).apply { textSize = 23f }
            b.setOnClickListener { a.third.invoke() }
            shortcuts.addView(b, LinearLayout.LayoutParams(0, dp(64), 1f).apply {
                setMargins(dp(3), 0, dp(3), dp(8))
            })
        }
        homeContent.addView(shortcuts)
        homeContent.addView(TextView(this).apply {
            text = "Перейди во вкладку «ИИ ЧАТ», чтобы поговорить с JARVIS."
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(18), dp(8), dp(12))
        })
        homeScroll.addView(homeContent)
        homePage.addView(homeScroll, LinearLayout.LayoutParams(-1, -1))
        pages.addView(homePage, FrameLayout.LayoutParams(-1, -1))

        chatPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        chatPage.addView(TextView(this).apply {
            text = "JARVIS AI  •  ЧАТ"
            textSize = 12f
            letterSpacing = 0.16f
            setTextColor(cyan)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        })
        chatScroll = ScrollView(this).apply {
            background = panel(Color.rgb(3, 18, 31))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            isFillViewport = true
        }
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chatScroll.addView(chat)
        chatPage.addView(chatScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val composer = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        messageInput = EditText(this).apply {
            hint = "Спросите JARVIS..."
            textSize = 14f
            maxLines = 3
            imeOptions = EditorInfo.IME_ACTION_SEND
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = panel(Color.rgb(4, 25, 41))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
            }
        }
        composer.addView(messageInput, LinearLayout.LayoutParams(0, dp(54), 1f))
        send = iconButton("➤", "Отправить")
        send.setOnClickListener { sendMessage() }
        composer.addView(send, LinearLayout.LayoutParams(dp(48), dp(50)).apply { setMargins(dp(5), 0, 0, 0) })
        chatPage.addView(composer)
        pages.addView(chatPage, FrameLayout.LayoutParams(-1, -1))
        root.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
            background = panel(Color.rgb(2, 17, 29))
        }
        homeTab = Button(this).apply {
            text = "⌂  ГЛАВНАЯ"
            isAllCaps = false
            textSize = 12f
            setTextColor(cyan)
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener { showPage(false) }
        }
        chatTab = Button(this).apply {
            text = "✧  ИИ ЧАТ"
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.LTGRAY)
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener { showPage(true) }
        }
        bottom.addView(homeTab, LinearLayout.LayoutParams(0, dp(52), 1f))
        bottom.addView(chatTab, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(bottom)
        setContentView(root)
        if (history.isEmpty()) {
            addBubble("assistant", "Приветствую. Я JARVIS. Чем могу помочь?")
        } else {
            history.forEach { (role, message) -> addBubble(role, message) }
        }
        showPage(false)
    }

    private fun showPage(showChat: Boolean) {
        homePage.visibility = if (showChat) View.GONE else View.VISIBLE
        chatPage.visibility = if (showChat) View.VISIBLE else View.GONE
        homeTab.setTextColor(if (showChat) Color.LTGRAY else cyan)
        chatTab.setTextColor(if (showChat) cyan else Color.LTGRAY)
    }

    private fun addBubble(role: String, text: String) {
        val bubble = TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(11), dp(9), dp(11), dp(9))
            background = panel(if (role == "user") Color.rgb(5, 65, 91) else Color.rgb(7, 29, 46))
        }
        val row = LinearLayout(this).apply {
            gravity = if (role == "user") Gravity.END else Gravity.START
            setPadding(dp(2), dp(3), dp(2), dp(3))
            addView(bubble, LinearLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.78f).toInt(), -2))
        }
        chat.addView(row)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun sendMessage() {
        val text = messageInput.text.toString().trim()
        if (text.isEmpty()) return
        messageInput.setText("")
        addBubble("user", text)
        history.add("user" to text)
        trimHistory()
        persistHistory()

        if (runOfflineCommand(text)) return
        val localReply = offlineConversation(text)
        if (localReply != null) {
            speak(localReply)
            status.text = "SYSTEM ONLINE  •  LOCAL COMMANDS"
            return
        }

        if (prefs.getBoolean("local_ai_enabled", false)) {
            status.text = "LOCAL AI THINKING..."
            send.isEnabled = false
            worker.execute {
                try {
                    val reply = LocalAiManager.answer(applicationContext, text) { progress ->
                        runOnUiThread { if (!activityDestroyed) status.text = progress.uppercase(Locale.ROOT) }
                    }
                    runOnUiThread {
                        if (!activityDestroyed) {
                            history.add("assistant" to reply)
                            trimHistory()
                            persistHistory()
                            addBubble("assistant", reply)
                            status.text = "SYSTEM ONLINE  •  LOCAL QWEN3"
                            try { tts.speak(SpeechText.clean(reply), TextToSpeech.QUEUE_FLUSH, null, "jarvis_local_reply") } catch (_: Exception) {}
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        if (!activityDestroyed) {
                            val message = "Ошибка локального ИИ: " + (e.message ?: "неизвестная ошибка")
                            history.add("assistant" to message)
                            trimHistory()
                            persistHistory()
                            addBubble("assistant", message)
                            status.text = "LOCAL AI ERROR"
                        }
                    }
                } finally {
                    runOnUiThread { if (!activityDestroyed) send.isEnabled = true }
                }
            }
            return
        }

        val endpoint = prefs.getString("endpoint", "").orEmpty().trim()
        val token = prefs.getString("token", "").orEmpty().trim()
        if (endpoint.isBlank()) {
            val fallback = "Для сложных вопросов включи локальный ИИ в настройках. Основные команды телефона работают офлайн."
            speak(fallback)
            status.text = "LOCAL COMMAND MODE"
            return
        }
        status.text = "GROQ THINKING..."
        send.isEnabled = false
        worker.execute {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 90000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    if (token.isNotBlank()) setRequestProperty("X-Jarvis-Token", token)
                }
                val msgs = JSONArray()
                msgs.put(JSONObject().put("role", "system").put(
                    "content",
                    "Ты JARVIS, русскоязычный голосовой помощник. Всегда отвечай ТОЛЬКО на русском языке. " +
                    "Не переключайся на английский, даже если встречаются английские названия, игры или моды. " +
                    "Сначала отвечай именно на последний вопрос пользователя. Не переноси тему старых сообщений " +
                    "на новый самостоятельный вопрос; используй историю только если пользователь явно продолжает " +
                    "предыдущую тему (например, говорит «это», «там», «а дальше»). Не показывай ход рассуждений, " +
                    "не произноси служебные фразы и не повторяй вопрос. Отвечай кратко и по существу, обычно 1–3 предложения. " +
                    "Если речь распознана неясно, попроси повторить, не угадывай."
                ))
                history.takeLast(6).forEach { pair ->
                    msgs.put(JSONObject().put("role", pair.first).put("content", pair.second))
                }
                conn.outputStream.use { it.write(JSONObject().put("messages", msgs).toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) throw Exception("HTTP " + code + ": " + raw)
                val reply = SpeechText.clean(JSONObject(raw).optString("reply"))
                if (reply.isBlank()) throw Exception("Сервер вернул пустой ответ")
                runOnUiThread {
                    if (!activityDestroyed) {
                        history.add("assistant" to reply)
                        trimHistory()
                        persistHistory()
                        addBubble("assistant", reply)
                        status.text = "SYSTEM ONLINE  •  GROQ CONNECTED"
                        tts.speak(SpeechText.clean(reply), TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!activityDestroyed) {
                        val errorReply = "Не удалось связаться с Groq. Проверь сервер и интернет. " + (e.message ?: "")
                        history.add("assistant" to errorReply)
                        trimHistory()
                        persistHistory()
                        addBubble("assistant", errorReply)
                        status.text = "CONNECTION ERROR"
                    }
                }
            } finally {
                conn?.disconnect()
                runOnUiThread { if (!activityDestroyed) send.isEnabled = true }
            }
        }
    }

    private fun installLocalAi() {
        if (send.isEnabled.not()) return
        send.isEnabled = false
        status.text = "PREPARING LOCAL AI..."
        worker.execute {
            try {
                LocalAiManager.installAndLoad(applicationContext) { progress ->
                    runOnUiThread { if (!activityDestroyed) status.text = progress.uppercase(Locale.ROOT) }
                }
                prefs.edit().putBoolean("local_ai_enabled", true).apply()
                runOnUiThread {
                    if (!activityDestroyed) {
                        status.text = "SYSTEM ONLINE  •  LOCAL QWEN3"
                        addBubble("assistant", "Локальный ИИ Qwen3 установлен и запущен. Теперь сложные вопросы обрабатываются прямо на телефоне без Groq.")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!activityDestroyed) {
                        status.text = "LOCAL AI INSTALL ERROR"
                        addBubble("assistant", "Не удалось установить локальный ИИ: " + (e.message ?: "неизвестная ошибка"))
                    }
                }
            } finally {
                runOnUiThread { if (!activityDestroyed) send.isEnabled = true }
            }
        }
    }

    private fun runOfflineCommand(input: String): Boolean = try {
        runOfflineCommandInternal(input)
    } catch (e: Exception) {
        speak("Не удалось выполнить команду. Проверь разрешения телефона.")
        status.text = "COMMAND ERROR"
        true
    }

    private fun runOfflineCommandInternal(input: String): Boolean {
        val command = input.lowercase(Locale.ROOT)
            .replace("ё", "е")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        when {
            command in listOf("привет", "привет джарвис", "здравствуй джарвис", "доброе утро джарвис") -> {
                speak("Здравствуйте. Я на связи. Системы готовы к работе.")
            }
            command.contains("открой карты") || command.contains("запусти карты") ||
                command.contains("открой яндекс карты") || command == "карты" -> {
                speak("Открываю карты.")
                launchMaps()
            }
            command.contains("открой музыку") || command.contains("запусти музыку") ||
                command.contains("открой вк музыку") || command == "музыка" -> {
                speak("Открываю музыку.")
                launchMusic()
            }
            command.contains("открой камеру") || command.contains("запусти камеру") ||
                command == "камера" -> {
                speak("Запускаю камеру.")
                launchCamera()
            }
            command.contains("который час") || command.contains("сколько времени") ||
                command == "время" -> sayTime()
            command.contains("включи фонарик") || command == "фонарик включи" -> setTorch(true)
            command.contains("выключи фонарик") -> setTorch(false)
            command.contains("прибавь громкость") || command.contains("увеличь громкость") -> changeVolume(1)
            command.contains("убавь громкость") || command.contains("уменьши громкость") -> changeVolume(-1)
            command.contains("без звука") || command.contains("выключи звук") -> setVolume(0)
            command.contains("максимальная громкость") -> setVolume(100)
            command.startsWith("таймер ") || command.startsWith("поставь таймер ") -> setTimer(command)
            command.contains("поставь будильник") || command.contains("создай будильник") -> setAlarm()
            command.contains("сколько зарядки") || command.contains("уровень батареи") -> sayBattery()
            command == "дата" || command.contains("какое сегодня число") -> sayDate()
            command.contains("открой настройки") || command == "настройки телефона" -> {
                speak("Открываю настройки телефона.")
                try { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
                catch (_: Exception) { speak("Не удалось открыть настройки.") }
            }
            command.contains("открой youtube") || command.contains("открой ютуб") -> {
                speak("Открываю YouTube.")
                try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://m.youtube.com"))) }
                catch (_: Exception) { speak("Не удалось открыть YouTube.") }
            }
            command.startsWith("открой приложение ") ||
                command.startsWith("запусти приложение ") ||
                command.startsWith("открой ") ||
                command.startsWith("запусти ") ||
                command.startsWith("включи ") -> {
                val appName = command
                    .removePrefix("открой приложение ")
                    .removePrefix("запусти приложение ")
                    .removePrefix("открой ")
                    .removePrefix("запусти ")
                    .removePrefix("включи ")
                    .trim()
                if (appName.isBlank()) {
                    speak("Назовите приложение.")
                } else {
                    launchApplication(appName)
                }
            }
            else -> return false
        }
        status.text = "SYSTEM ONLINE  •  OFFLINE COMMAND"
        return true
    }

    private fun connectionSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val url = EditText(this).apply {
            hint = "HTTPS-адрес сервера /chat"
            setSingleLine(true)
            setText(prefs.getString("endpoint", ""))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        val token = EditText(this).apply {
            hint = "Токен приложения (если настроен)"
            setSingleLine(true)
            setText(prefs.getString("token", ""))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        val localMode = CheckBox(this).apply {
            text = "Использовать локальный ИИ без интернета"
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("local_ai_enabled", false)
        }
        box.addView(url)
        box.addView(token)
        box.addView(localMode)
        AlertDialog.Builder(this)
            .setTitle("Настройки ИИ")
            .setMessage("Локальная модель Qwen3 занимает около 1,28 ГБ. Для первой загрузки нужен интернет и лучше Wi-Fi. После установки ответы будут генерироваться на телефоне. Серверный API-ключ хранится только на сервере.")
            .setView(box)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit().putString("endpoint", url.text.toString().trim())
                    .putString("token", token.text.toString().trim())
                    .putBoolean("local_ai_enabled", localMode.isChecked).apply()
                status.text = if (localMode.isChecked) "LOCAL AI SELECTED" else if (url.text.toString().isBlank()) "LOCAL COMMAND MODE" else "SERVER SAVED"
                addBubble("assistant", "Настройки ИИ сохранены.")
            }
            .setNeutralButton("Установить локальный ИИ") { _, _ -> installLocalAi() }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun listenOnce() {
        if (speechRecognizer != null) {
            try { speechRecognizer?.cancel(); speechRecognizer?.destroy() } catch (_: Exception) {}
            speechRecognizer = null
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            addBubble("assistant", "Распознавание речи недоступно на устройстве.")
            return
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { status.text = "LISTENING..." }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { status.text = "PROCESSING..." }
            override fun onError(error: Int) { if (!activityDestroyed) { status.text = "SYSTEM ONLINE"; addBubble("assistant", "Не удалось распознать речь. Попробуй ещё раз.") }; releaseRecognizer(recognizer) }
            override fun onResults(results: Bundle?) {
                status.text = "SYSTEM ONLINE"
                val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                releaseRecognizer(recognizer)
                if (!activityDestroyed && phrase.isNotBlank()) {
                    messageInput.setText(phrase)
                    sendMessage()
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
        }
        try { recognizer.startListening(intent) } catch (_: Exception) {
            releaseRecognizer(recognizer)
            addBubble("assistant", "Не удалось включить микрофон.")
        }
    }

    private fun releaseRecognizer(recognizer: SpeechRecognizer) {
        try { recognizer.cancel(); recognizer.destroy() } catch (_: Exception) {}
        if (speechRecognizer === recognizer) speechRecognizer = null
    }

    private fun speak(text: String) {
        if (activityDestroyed || isFinishing) return
        addBubble("assistant", text)
        history.add("assistant" to text)
        trimHistory()
        persistHistory()
        try { if (::tts.isInitialized) tts.speak(SpeechText.clean(text), TextToSpeech.QUEUE_FLUSH, null, "jarvis") } catch (_: Exception) {}
    }

    // История хранится локально на телефоне.
    private fun trimHistory() {
        while (history.size > 30) history.removeAt(0)
    }

    private fun persistHistory() {
        try {
            val data = JSONArray()
            history.forEach { (role, message) ->
                data.put(JSONObject().put("role", role).put("content", message))
            }
            prefs.edit().putString("chat_history", data.toString()).apply()
        } catch (_: Exception) { }
    }

    private fun restoreHistory() {
        try {
            val raw = prefs.getString("chat_history", null) ?: return
            val data = JSONArray(raw)
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val role = item.optString("role")
                val message = item.optString("content")
                if ((role == "user" || role == "assistant") && message.isNotBlank()) {
                    history.add(role to message)
                }
            }
            trimHistory()
        } catch (_: Exception) { history.clear() }
    }

    private fun offlineConversation(input: String): String? {
        val q = input.lowercase(Locale.ROOT).replace("ё", "е").trim().trimEnd('.', '!', '?')
        return when {
            q in listOf("привет", "здравствуй", "добрый день", "доброе утро", "добрый вечер") -> "Здравствуйте. Я на связи. Можем поговорить или выполнить команду."
            q.contains("как дела") || q == "как ты" -> "Все системы работают. Спасибо, что спросили. Чем займемся?"
            q.contains("кто ты") || q.contains("как тебя зовут") -> "Я JARVIS, ваш локальный голосовой помощник. Основные команды и этот диалог работают прямо на телефоне."
            q.contains("что ты умеешь") || q == "помощь" || q == "что умеешь" -> "Я умею открывать приложения, карты, музыку и камеру, управлять фонариком и громкостью, сообщать время и заряд, запускать таймеры и будильники, а также отвечать на простые разговорные вопросы."
            q in listOf("спасибо", "благодарю") -> "Всегда к вашим услугам."
            q.contains("ты работаешь без интернета") || q.contains("работаешь офлайн") -> "Да. Команды телефона, встроенные ответы и простые вычисления выполняются без интернета. Распознавание речи зависит от установленного на телефоне речевого сервиса."
            q.startsWith("посчитай ") || q.startsWith("сколько будет ") || q.startsWith("вычисли ") -> calculateOffline(q)
            else -> null
        }
    }

    private fun calculateOffline(q: String): String {
        val expr = q.removePrefix("посчитай ").removePrefix("сколько будет ").removePrefix("вычисли ").trim()
            .replace("умножить на", "*").replace("разделить на", "/").replace("плюс", "+").replace("минус", "-").replace(",", ".")
        val m = Regex("^(-?\\d+(?:\\.\\d+)?)\\s*([+*/-])\\s*(-?\\d+(?:\\.\\d+)?)$").find(expr)
            ?: return "Пока умею считать простые выражения с двумя числами. Например: посчитай 25 умножить на 4."
        val a = m.groupValues[1].toDoubleOrNull() ?: return "Не удалось разобрать первое число."
        val b = m.groupValues[3].toDoubleOrNull() ?: return "Не удалось разобрать второе число."
        val result = when (m.groupValues[2]) { "+" -> a + b; "-" -> a - b; "*" -> a * b; "/" -> if (b == 0.0) return "На ноль делить нельзя." else a / b; else -> return "Не понял знак операции." }
        return "Ответ: " + if (result % 1.0 == 0.0) result.toLong().toString() else String.format(Locale.US, "%.4f", result).trimEnd('0').trimEnd('.')
    }

    private fun sayTime() {
        speak("Сейчас " + SimpleDateFormat("HH:mm, d MMMM yyyy", Locale("ru")).format(Date()))
    }
    private fun setTorch(enabled: Boolean) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 11)
            speak("Разреши доступ к камере, чтобы управлять фонариком.")
            return
        }
        try {
            val manager = getSystemService(CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            val cameraId = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId == null) { speak("Фонарик не найден."); return }
            manager.setTorchMode(cameraId, enabled)
            speak(if (enabled) "Фонарик включён." else "Фонарик выключен.")
        } catch (_: Exception) { speak("Не удалось переключить фонарик.") }
    }

    private fun changeVolume(direction: Int) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (current + direction).coerceIn(0, max), 0)
        speak(if (direction > 0) "Громкость увеличена." else "Громкость уменьшена.")
    }

    private fun setVolume(percent: Int) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max * percent / 100, 0)
        speak(if (percent == 0) "Звук мультимедиа выключен." else "Громкость установлена на максимум.")
    }

    private fun setTimer(command: String) {
        val amount = Regex("\\d+").find(command)?.value?.toIntOrNull()
        if (amount == null || amount <= 0) { speak("Скажи, например: таймер 5 минут."); return }
        val seconds = when {
            command.contains("сек") -> amount
            command.contains("час") -> amount * 3600
            else -> amount * 60
        }
        try {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(android.provider.AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "JARVIS")
                putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)
            }
            startActivity(intent)
            speak("Открываю системный таймер.")
        } catch (_: Exception) { speak("Не удалось открыть таймер.") }
    }

    private fun setAlarm() {
        try {
            startActivity(Intent(android.provider.AlarmClock.ACTION_SET_ALARM))
            speak("Открываю создание будильника.")
        } catch (_: Exception) { speak("Не удалось открыть будильник.") }
    }

    private fun sayBattery() {
        val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
        if (level >= 0 && scale > 0) speak("Заряд батареи " + (level * 100 / scale) + " процентов.")
        else speak("Не удалось определить заряд батареи.")
    }

    private fun sayDate() {
        speak("Сегодня " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale("ru")).format(Date()))
    }


    // Список приложений, которые Android разрешает запускать из стороннего приложения.
    private fun launcherApps(): List<android.content.pm.ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase(Locale.ROOT) }
    }

    private fun showInstalledApps() {
        val apps = launcherApps()
        if (apps.isEmpty()) {
            speak("Не удалось получить список приложений.")
            return
        }
        val labels = apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("УСТАНОВЛЕННЫЕ ПРИЛОЖЕНИЯ")
            .setItems(labels) { _, which ->
                val selected = apps[which]
                val launch = packageManager.getLaunchIntentForPackage(selected.activityInfo.packageName)
                if (launch != null) {
                    speak("Запускаю " + labels[which])
                    startActivity(launch)
                } else {
                    speak("Это приложение нельзя запустить обычным способом.")
                }
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun launchApplication(requestedName: String) {
        val apps = launcherApps()
        val target = requestedName.lowercase(Locale.ROOT).replace("ё", "е")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (target.isBlank()) {
            speak("Назовите приложение.")
            return
        }

        // Сначала проверяем известные короткие названия, затем ищем по имени приложения.
        val aliases = mapOf(
            "вк музыка" to "com.uma.musicvk",
            "музыка вк" to "com.uma.musicvk",
            "яндекс карты" to "ru.yandex.yandexmaps"
        )
        val preferredPackage = aliases[target]
        val match = apps.firstOrNull { preferredPackage != null && it.activityInfo.packageName == preferredPackage }
            ?: apps.map { info ->
                val label = info.loadLabel(packageManager).toString().lowercase(Locale.ROOT)
                    .replace("ё", "е").replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
                    .replace(Regex("\\s+"), " ").trim()
                val packageName = info.activityInfo.packageName.lowercase(Locale.ROOT)
                val score = when {
                    label == target -> 100
                    label.startsWith(target) -> 85
                    label.contains(target) -> 75
                    target.contains(label) && label.length >= 3 -> 65
                    target.split(" ").filter { it.length >= 3 }.count { label.contains(it) } > 0 ->
                        40 + target.split(" ").count { it.length >= 3 && label.contains(it) }
                    packageName.contains(target.replace(" ", "")) -> 35
                    else -> 0
                }
                info to score
            }.filter { it.second > 0 }.maxByOrNull { it.second }?.first

        if (match == null) {
            speak("Не нашёл приложение " + requestedName + ". Проверь название или открой список приложений.")
            return
        }
        val label = match.loadLabel(packageManager).toString()
        val launch = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
        if (launch == null) {
            speak("У приложения " + label + " нет доступной кнопки запуска.")
            return
        }
        try {
            speak("Открываю " + label)
            startActivity(launch)
        } catch (_: Exception) {
            speak("Не получилось открыть " + label)
        }
    }

    private fun launchMaps() {
        try {
            val i = packageManager.getLaunchIntentForPackage("ru.yandex.yandexmaps")
                ?: Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://yandex.ru/maps"))
            startActivity(i)
        } catch (_: Exception) { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://yandex.ru/maps"))) }
    }

    private fun launchMusic() {
        try {
            val i = packageManager.getLaunchIntentForPackage("com.uma.musicvk")
            if (i != null) startActivity(i)
            else startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://vk.com/music")))
        } catch (_: Exception) { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://vk.com/music"))) }
    }

    private fun launchCamera() {
        try { startActivity(Intent("android.media.action.IMAGE_CAPTURE")) }
        catch (_: Exception) { speak("Не удалось открыть камеру") }
    }

    override fun onInit(code: Int) {
        if (!activityDestroyed && code == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale("ru", "RU"))
            if (result >= TextToSpeech.LANG_AVAILABLE) {
                val russianVoices = tts.voices?.filter {
                    it.locale.language == "ru" && (it.locale.country.isEmpty() || it.locale.country == "RU")
                }.orEmpty()
                // Сначала выбираем качественный голос, которому не нужен интернет.
                val bestVoice = russianVoices.maxByOrNull {
                    it.quality * 10 - if (it.isNetworkConnectionRequired) 100 else 0
                }
                if (bestVoice != null) tts.voice = bestVoice
                tts.setSpeechRate(0.92f)
                tts.setPitch(0.92f)
            }
        }
    }

    override fun onDestroy() {
        activityDestroyed = true
        try { speechRecognizer?.let { it.cancel(); it.destroy() } } catch (_: Exception) {}
        speechRecognizer = null
        worker.shutdownNow()
        if (::tts.isInitialized) { try { tts.stop(); tts.shutdown() } catch (_: Exception) {} }
        super.onDestroy()
    }

    private inner class ReactorView : View(this@MainActivity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = min(width * 0.32f, height * 0.40f)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(2).toFloat()
            p.color = Color.argb(65, 0, 210, 255)
            canvas.drawCircle(cx, cy, r * 1.28f, p)
            p.color = Color.rgb(0, 100, 145)
            p.strokeWidth = dp(4).toFloat()
            canvas.drawCircle(cx, cy, r * 1.12f, p)
            p.color = cyan
            p.strokeWidth = dp(2).toFloat()
            canvas.drawCircle(cx, cy, r, p)
            canvas.drawCircle(cx, cy, r * 0.76f, p)
            p.color = Color.rgb(0, 145, 190)
            p.strokeWidth = dp(5).toFloat()
            canvas.drawArc(cx-r*0.9f, cy-r*0.9f, cx+r*0.9f, cy+r*0.9f, -90f, 275f, false, p)
            p.style = Paint.Style.FILL
            p.color = Color.rgb(4, 45, 70)
            canvas.drawCircle(cx, cy, r * 0.60f, p)
            p.color = cyan
            p.textAlign = Paint.Align.CENTER
            p.textSize = r * 0.62f
            p.typeface = android.graphics.Typeface.create("sans-serif-light", 0)
            canvas.drawText("J", cx, cy + r * 0.20f, p)
            p.textSize = dp(8).toFloat()
            canvas.drawText("ARC REACTOR  •  ONLINE", cx, cy + r * 0.94f, p)
        }
    }
}
