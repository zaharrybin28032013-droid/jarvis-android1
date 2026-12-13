package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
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
    private val history = mutableListOf<Pair<String, String>>()
    private val cyan = Color.rgb(0, 220, 255)
    private val prefs by lazy { getSharedPreferences("jarvis_v2", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(2, 12, 24)
        window.navigationBarColor = Color.BLACK
        tts = TextToSpeech(this, this)
        buildScreen()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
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

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(6), dp(14), dp(10))
            setBackgroundColor(Color.rgb(1, 8, 17))
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "J.A.R.V.I.S."
            textSize = 27f
            letterSpacing = 0.12f
            setTextColor(cyan)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        val settings = iconButton("⚙", "Настройки Gemini")
        settings.setOnClickListener { connectionSettings() }
        header.addView(settings, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(header)

        val content = ScrollView(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        status = TextView(this).apply {
            text = "SYSTEM ONLINE  •  AI STANDBY"
            textSize = 11f
            letterSpacing = 0.13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(2))
        }
        column.addView(status)
        column.addView(ReactorView(), LinearLayout.LayoutParams(-1, dp(205)))
        column.addView(TextView(this).apply {
            text = "Я слушаю. Спроси меня о чём угодно."
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(12))
        })
        val shortcuts = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val actions = listOf(
            Triple("⌖", "Карты", { launchMaps() }),
            Triple("♫", "Музыка", { launchMusic() }),
            Triple("▣", "Камера", { launchCamera() }),
            Triple("◷", "Время", { sayTime() })
        )
        actions.forEach { a ->
            val b = iconButton(a.first, a.second)
            b.setOnClickListener { a.third.invoke() }
            shortcuts.addView(b, LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                setMargins(dp(3), 0, dp(3), dp(8))
            })
        }
        column.addView(shortcuts)
        column.addView(TextView(this).apply {
            text = "ДИАЛОГ С ИИ"
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(cyan)
            gravity = Gravity.START
            setPadding(dp(4), dp(8), dp(4), dp(6))
        })
        chatScroll = ScrollView(this).apply {
            background = panel(Color.rgb(3, 18, 31))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chatScroll.addView(chat)
        column.addView(chatScroll, LinearLayout.LayoutParams(-1, dp(250)))
        content.addView(column)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        addBubble("assistant", "Привет! Я JARVIS 2.0. Подключи Gemini через ⚙, чтобы начать свободный разговор.")

        val composer = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        messageInput = EditText(this).apply {
            hint = "Спроси что-нибудь..."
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
        val mic = iconButton("🎙", "Голосовой ввод")
        mic.setOnClickListener { listenOnce() }
        composer.addView(mic, LinearLayout.LayoutParams(dp(48), dp(50)).apply { setMargins(dp(5), 0, 0, 0) })
        root.addView(composer)
        setContentView(root)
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
        val endpoint = prefs.getString("endpoint", "").orEmpty().trim()
        val token = prefs.getString("token", "").orEmpty().trim()
        addBubble("user", text)
        history.add("user" to text)
        while (history.size > 16) history.removeAt(0)
        if (endpoint.isBlank()) {
            addBubble("assistant", "Google Gemini ещё не подключён. Нажми ⚙ и укажи адрес защищённого сервера. API-ключ нельзя хранить в APK.")
            status.text = "GEMINI NOT CONNECTED"
            return
        }
        status.text = "GEMINI THINKING..."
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
                history.forEach { pair ->
                    msgs.put(JSONObject().put("role", pair.first).put("content", pair.second))
                }
                conn.outputStream.use { it.write(JSONObject().put("messages", msgs).toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) throw Exception("HTTP " + code + ": " + raw)
                val reply = JSONObject(raw).optString("reply").trim()
                if (reply.isBlank()) throw Exception("Сервер вернул пустой ответ")
                runOnUiThread {
                    history.add("assistant" to reply)
                    while (history.size > 16) history.removeAt(0)
                    addBubble("assistant", reply)
                    status.text = "SYSTEM ONLINE  •  GEMINI CONNECTED"
                    tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addBubble("assistant", "Не удалось связаться с Gemini. Проверь сервер и интернет. " + (e.message ?: ""))
                    status.text = "CONNECTION ERROR"
                }
            } finally {
                conn?.disconnect()
                runOnUiThread { send.isEnabled = true }
            }
        }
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
        box.addView(url)
        box.addView(token)
        AlertDialog.Builder(this)
            .setTitle("Подключение Google Gemini")
            .setMessage("Вставь HTTPS-адрес своего сервера. Секретный Gemini API-ключ должен храниться только на сервере.")
            .setView(box)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit().putString("endpoint", url.text.toString().trim())
                    .putString("token", token.text.toString().trim()).apply()
                status.text = if (url.text.toString().isBlank()) "GEMINI NOT CONNECTED" else "SERVER SAVED"
                addBubble("assistant", "Настройки подключения сохранены.")
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun listenOnce() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            addBubble("assistant", "Распознавание речи недоступно на устройстве.")
            return
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { status.text = "LISTENING..." }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { status.text = "PROCESSING..." }
            override fun onError(error: Int) { status.text = "SYSTEM ONLINE"; addBubble("assistant", "Не удалось распознать речь. Попробуй ещё раз.") ; recognizer.destroy() }
            override fun onResults(results: Bundle?) {
                status.text = "SYSTEM ONLINE"
                val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                recognizer.destroy()
                if (phrase.isNotBlank()) {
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
            recognizer.destroy()
            addBubble("assistant", "Не удалось включить микрофон.")
        }
    }

    private fun speak(text: String) {
        addBubble("assistant", text)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }

    private fun sayTime() {
        speak("Сейчас " + SimpleDateFormat("HH:mm, d MMMM yyyy", Locale("ru")).format(Date()))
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
        if (code == TextToSpeech.SUCCESS) tts.language = Locale("ru", "RU")
    }

    override fun onDestroy() {
        worker.shutdownNow()
        if (::tts.isInitialized) tts.shutdown()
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
