package com.jarvis.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import java.util.Locale

class JarvisWakeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var stopping = false
    private var wakeDetected = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, notification("Ожидаю фразу «Джарвис»"))
        listenAgain(400)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        stopping = false
        return START_STICKY
    }

    private fun listenAgain(delay: Long) {
        handler.postDelayed({
            if (stopping) return@postDelayed
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                updateNotification("Распознавание речи недоступно на телефоне")
                handler.postDelayed({ listenAgain(5000) }, 5000)
                return@postDelayed
            }
            try {
                if (recognizer == null) recognizer = SpeechRecognizer.createSpeechRecognizer(this)
                recognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: android.os.Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) { listenAgain(900) }
                    override fun onResults(results: android.os.Bundle?) {
                        val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                        val normalized = phrase.lowercase(Locale.ROOT).replace("ё", "е")
                        if (!wakeDetected && Regex("\\bджарвис\\b").containsMatchIn(normalized)) {
                            wakeDetected = true
                            updateNotification("Джарвис услышал вас. Откройте помощника.")
                            val open = Intent(this@JarvisWakeService, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                putExtra(EXTRA_WAKE_WORD, true)
                            }
                            try { startActivity(open) } catch (_: Exception) { }
                            handler.postDelayed({ wakeDetected = false; listenAgain(700) }, 2500)
                        } else {
                            listenAgain(700)
                        }
                    }
                    override fun onPartialResults(partialResults: android.os.Bundle?) {}
                    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                })
                val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                recognizer?.startListening(request)
            } catch (_: Exception) {
                releaseRecognizer()
                listenAgain(1800)
            }
        }, delay)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "JARVIS фоновый режим", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Показывает, когда JARVIS ожидает голосовую фразу"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, JarvisWakeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS активен")
            .setContentText(message)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Выключить", stopIntent)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    private fun releaseRecognizer() {
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
    }

    override fun onDestroy() {
        stopping = true
        getSharedPreferences("jarvis_v2", MODE_PRIVATE).edit()
            .putBoolean("wake_service_enabled", false).apply()
        handler.removeCallbacksAndMessages(null)
        releaseRecognizer()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.jarvis.assistant.STOP_WAKE_SERVICE"
        const val EXTRA_WAKE_WORD = "jarvis_wake_word"
        private const val CHANNEL_ID = "jarvis_wake"
        private const val NOTIFICATION_ID = 4102
    }
}
