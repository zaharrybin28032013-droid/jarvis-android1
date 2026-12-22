package ai.jarvis.mobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class JarvisVoiceService : Service(), TextToSpeech.OnInitListener {
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var waitingForCommand = false
    private var ready = false
    private var restarting = false
    private var wakeDetectedInCurrentRecognition = false
    private var pendingSpeech: String? = null
    private var restartRunnable: Runnable? = null
    private var commandTimeout: Runnable? = null
    private var speechPauseUntil = 0L
    private var overlayView: TextView? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        createChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_jarvis_tile)
            .setContentTitle("JARVIS активен")
            .setContentText("Ожидаю команду «Джарвис»")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        startForeground(NOTIFICATION_ID, notification)
        tts = TextToSpeech(this, this)
        showBubbleIfAllowed()
        startRecognition()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            ACTION_SHOW_OVERLAY -> showBubbleIfAllowed()
            ACTION_HIDE_OVERLAY -> hideBubble()
        }
        return START_STICKY
    }

    private fun showBubbleIfAllowed() {
        if (!Settings.canDrawOverlays(this) || overlayView != null) return
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val bubble = TextView(this).apply {
            text = "J"
            textSize = 21f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            elevation = dp(10).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(5, 37, 58))
                setStroke(dp(2), Color.rgb(53, 217, 255))
            }
            contentDescription = "Открыть JARVIS"
            setOnClickListener {
                val launch = Intent(this@JarvisVoiceService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                try { startActivity(launch) } catch (_: Exception) { }
            }
        }
        val params = WindowManager.LayoutParams(
            dp(56), dp(56),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(10)
        }
        try {
            windowManager.addView(bubble, params)
            overlayView = bubble
        } catch (_: Exception) { overlayView = null }
    }

    private fun hideBubble() {
        val bubble = overlayView ?: return
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(bubble) } catch (_: Exception) { }
        overlayView = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("ru", "RU")
            tts?.setPitch(0.88f)
            tts?.setSpeechRate(0.94f)
            val maleVoice = tts?.voices?.firstOrNull { voice ->
                voice.locale.language == "ru" &&
                    (voice.name.contains("male", ignoreCase = true) ||
                     voice.features.any { it.contains("gender=male", ignoreCase = true) })
            }
            if (maleVoice != null) tts?.voice = maleVoice
            ready = true
            pendingSpeech?.let {
                pendingSpeech = null
                speakNow(it)
            }
        }
    }

    private fun startRecognition() {
        if (restarting) return
        val pauseRemaining = speechPauseUntil - SystemClock.elapsedRealtime()
        if (pauseRemaining > 0) {
            scheduleRestart(pauseRemaining + 180)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            scheduleRestart(5000)
            return
        }
        restarting = true
        handler.postDelayed({
            restarting = false
            try {
                recognizer?.destroy()
                recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
                    sr.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: android.os.Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}
                        override fun onError(error: Int) {
                            wakeDetectedInCurrentRecognition = false
                            scheduleRestart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1800 else 1000)
                        }
                        override fun onResults(results: android.os.Bundle?) {
                            val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                            if (wakeDetectedInCurrentRecognition) {
                                wakeDetectedInCurrentRecognition = false
                                val remainder = removeWakeWord(phrase)
                                if (remainder.isNotBlank() && waitingForCommand) {
                                    waitingForCommand = false
                                    commandTimeout?.let(handler::removeCallbacks)
                                    handleCommand(remainder)
                                }
                            } else {
                                handlePhrase(phrase)
                            }
                            scheduleRestart(if (waitingForCommand) 350 else 650)
                        }
                        override fun onPartialResults(partialResults: android.os.Bundle?) {
                            val partial = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull().orEmpty()
                            if (!waitingForCommand && containsWakeWord(partial)) {
                                wakeDetectedInCurrentRecognition = true
                                activateWake()
                                try { recognizer?.stopListening() } catch (_: Exception) {}
                            }
                        }
                        override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                    })
                    val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    }
                    sr.startListening(request)
                }
            } catch (_: Exception) {
                scheduleRestart(1800)
            }
        }, 200)
    }

    private fun scheduleRestart(delay: Long) {
        restartRunnable?.let(handler::removeCallbacks)
        restartRunnable = Runnable {
            restartRunnable = null
            startRecognition()
        }
        handler.postDelayed(restartRunnable!!, delay)
    }

    private fun containsWakeWord(value: String): Boolean {
        val normalized = value.lowercase(Locale.ROOT)
        return normalized.contains("джарвис") || normalized.contains("джарвес") || normalized.contains("jarvis")
    }

    private fun removeWakeWord(value: String): String =
        value.replace(Regex("(?i).*?(джарвис|джарвес|jarvis)[, ]*"), "").trim()

    private fun activateWake() {
        waitingForCommand = true
        say("Да, сэр.")
        commandTimeout?.let(handler::removeCallbacks)
        commandTimeout = Runnable { waitingForCommand = false }
        handler.postDelayed(commandTimeout!!, 12000)
    }

    private fun handlePhrase(raw: String) {
        val phrase = raw.trim()
        if (phrase.isBlank()) return
        if (!waitingForCommand) {
            if (containsWakeWord(phrase)) {
                activateWake()
                val remainder = removeWakeWord(phrase)
                if (remainder.isNotBlank()) {
                    waitingForCommand = false
                    commandTimeout?.let(handler::removeCallbacks)
                    handleCommand(remainder)
                }
            }
            return
        }
        waitingForCommand = false
        commandTimeout?.let(handler::removeCallbacks)
        handleCommand(phrase)
    }

    private fun handleCommand(phrase: String) {
        val normalized = phrase.lowercase(Locale.ROOT)
        val commandMatch = Regex("^(?:джарвис[, ]*)?(?:пожалуйста\\s+)?(?:открой|открыть|запусти|запустить|включи|открывай)\\s+(.+)$")
            .find(phrase)
        val appName = commandMatch?.groupValues?.get(1)?.trim()?.trimEnd('.', '!', '?')
        val launchIntent = when {
            normalized.contains("настройки") || normalized.contains("settings") ->
                Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appName != null -> AppLauncher.findLaunchIntent(this, appName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            else -> AppLauncher.findLaunchIntent(this, phrase)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (launchIntent != null) {
            try {
                startActivity(launchIntent)
                say("Открываю приложение, сэр.")
            } catch (_: Exception) {
                say("Сэр, Android не разрешил открыть приложение из фона. Повторите команду при открытом JARVIS.")
            }
        } else if (commandMatch != null) {
            say("Сэр, не нашёл приложение «$appName». Возможно, оно не установлено.")
        } else {
            askCore(phrase)
        }
    }

    private fun askCore(message: String) {
        val localReply = OfflineBrain.replyOrNull(message)
        if (localReply != null) {
            say(localReply)
            return
        }
        worker.execute {
            val offline = getSharedPreferences(JarvisOfflineTileService.PREFS, MODE_PRIVATE)
                .getBoolean(JarvisOfflineTileService.KEY_OFFLINE, false)
            val answer = if (offline) {
                OfflineBrain.reply(message)
            } else try {
                val connection = (URL("https://jarvis-android1-1.onrender.com/chat").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 7000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val payload = JSONObject().put("message", message).put("sessionId", "android-background").toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val raw = (if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream).bufferedReader().use { it.readText() }
                connection.disconnect()
                JSONObject(raw).optString("reply", "Сэр, ответа пока нет.")
            } catch (_: Exception) {
                "Сэр, сейчас не удалось связаться с ядром JARVIS. Проверьте сеть или включите офлайн-режим."
            }
            handler.post { say(answer) }
        }
    }

    private fun say(text: String) {
        speechPauseUntil = maxOf(speechPauseUntil, SystemClock.elapsedRealtime() + maxOf(850L, text.length * 55L))
        if (ready) speakNow(text) else pendingSpeech = text
    }

    private fun speakNow(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-background")
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "JARVIS фоновый режим", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        running = false
        hideBubble()
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile var running: Boolean = false
            private set
        const val ACTION_STOP = "ai.jarvis.mobile.STOP_VOICE"
        const val ACTION_SHOW_OVERLAY = "ai.jarvis.mobile.SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "ai.jarvis.mobile.HIDE_OVERLAY"
        private const val CHANNEL = "jarvis_voice"
        private const val NOTIFICATION_ID = 4201
    }
}
