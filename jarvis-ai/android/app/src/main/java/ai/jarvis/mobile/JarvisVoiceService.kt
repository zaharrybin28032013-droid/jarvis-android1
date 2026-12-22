package ai.jarvis.mobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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

    override fun onCreate() {
        super.onCreate()
        running = true
        createChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS активен")
            .setContentText("Ожидаю команду «Джарвис»")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        startForeground(NOTIFICATION_ID, notification)
        tts = TextToSpeech(this, this)
        startRecognition()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_STICKY
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("ru", "RU")
            ready = true
        }
    }

    private fun startRecognition() {
        if (restarting || !SpeechRecognizer.isRecognitionAvailable(this)) return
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
                        override fun onError(error: Int) { scheduleRestart(1100) }
                        override fun onResults(results: android.os.Bundle?) {
                            val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                            handlePhrase(phrase)
                            scheduleRestart(if (waitingForCommand) 1800 else 700)
                        }
                        override fun onPartialResults(partialResults: android.os.Bundle?) {}
                        override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                    })
                    val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    }
                    sr.startListening(request)
                }
            } catch (_: Exception) { scheduleRestart(1800) }
        }, 250)
    }

    private fun scheduleRestart(delay: Long) {
        handler.postDelayed({ startRecognition() }, delay)
    }

    private fun handlePhrase(raw: String) {
        val phrase = raw.trim()
        if (phrase.isBlank()) return
        val normalized = phrase.lowercase(Locale.ROOT)
        if (!waitingForCommand) {
            if (normalized.contains("джарвис") || normalized.contains("джарвес")) {
                waitingForCommand = true
                say("Да, сэр. Слушаю.")
                handler.postDelayed({ waitingForCommand = false }, 12000)
            }
            return
        }
        waitingForCommand = false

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
            say("Сэр, не нашёл приложение «\$appName». Возможно, оно не установлено.")
        } else {
            askCore(phrase)
        }
    }

    private fun askCore(message: String) {
        worker.execute {
            val answer = try {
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
            } catch (_: Exception) { "Сэр, сейчас не удалось связаться с ядром JARVIS." }
            handler.post { say(answer) }
        }
    }

    private fun say(text: String) {
        if (ready) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-background")
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "JARVIS фоновый режим", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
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
        private const val CHANNEL = "jarvis_voice"
        private const val NOTIFICATION_ID = 4201
    }
}