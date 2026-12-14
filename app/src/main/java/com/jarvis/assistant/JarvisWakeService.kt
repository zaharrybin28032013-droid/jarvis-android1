package com.jarvis.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.app.Service
import android.media.MediaPlayer
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class JarvisWakeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var stopping = false
    private var commandStage = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingCommandListening = false
    private var greetingPlayer: MediaPlayer? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        tts = TextToSpeech(applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                val engine = tts
                val languageResult = engine?.setLanguage(Locale("ru", "RU"))
                if (engine != null && languageResult != TextToSpeech.LANG_MISSING_DATA &&
                    languageResult != TextToSpeech.LANG_NOT_SUPPORTED) {
                    // Prefer the best installed Russian voice that works offline.
                    val russianVoices = engine.voices?.filter {
                        it.locale.language == "ru" &&
                            (it.locale.country.isEmpty() || it.locale.country == "RU")
                    }.orEmpty()
                    val offlineVoice = russianVoices
                        .filter { !it.isNetworkConnectionRequired }
                        .maxByOrNull { it.quality }
                    if (offlineVoice != null) engine.voice = offlineVoice
                    engine.setSpeechRate(0.92f)
                    engine.setPitch(0.92f)
                }
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == "jarvis_yes_sir" && pendingCommandListening) {
                            pendingCommandListening = false
                            handler.post { commandStage = true; listenAgain(250) }
                        }
                    }
                    override fun onError(id: String?) {
                        if (id == "jarvis_yes_sir" && pendingCommandListening) {
                            pendingCommandListening = false
                            handler.post { commandStage = true; listenAgain(250) }
                        }
                    }
                })
            }
        }
        startForeground(NOTIFICATION_ID, notification("Ожидаю слово «Джарвис»"))
        listenAgain(350)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        stopping = false
        if (intent?.action == ACTION_GREETING) playGreeting()
        return START_STICKY
    }

    private fun listenAgain(delay: Long) {
        handler.postDelayed({
            if (stopping) return@postDelayed
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                updateNotification("Распознавание речи недоступно")
                listenAgain(5000)
                return@postDelayed
            }
            try {
                if (recognizer == null) {
                    recognizer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                        SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
                    } else {
                        SpeechRecognizer.createSpeechRecognizer(this)
                    }
                }
                recognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: android.os.Bundle?) {
                        updateNotification(if (commandStage) "Слушаю вашу команду" else "Ожидаю слово «Джарвис»")
                    }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        // Ошибки тишины/короткой паузы не должны сбрасывать ожидание команды.
                        listenAgain(if (commandStage) 500 else 900)
                    }
                    override fun onResults(results: android.os.Bundle?) {
                        val alternatives = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        val confidence = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                        val bestIndex = if (confidence != null && confidence.size == alternatives.size)
                            confidence.indices.maxByOrNull { confidence[it] } ?: 0 else 0
                        val phrase = alternatives.getOrNull(bestIndex).orEmpty().trim()
                        val normalized = phrase.lowercase(Locale.ROOT).replace("ё", "е")
                        if (commandStage) {
                            commandStage = false
                            if (phrase.isNotBlank()) deliverCommand(phrase) else listenAgain(500)
                        } else {
                            val match = Regex("\\bджарвис\\b").find(normalized)
                            if (match != null) {
                                val command = normalized.substring(match.range.last + 1).trim()
                                if (command.isNotBlank()) deliverCommand(command)
                                else {
                                    // Не открываем Activity: JARVIS остаётся в фоне и отвечает голосом.
                                    updateNotification("Да, сэр. Слушаю команду.")
                                    pendingCommandListening = true
                                    speakReply("Да, сэр.", "jarvis_yes_sir")
                                }
                            } else listenAgain(450)
                        }
                    }
                    override fun onPartialResults(partialResults: android.os.Bundle?) {
                        // Частичные результаты намеренно не выполняем: ждём финальную фразу
                        // после установленной паузы тишины, чтобы не обрезать команду.
                    }
                    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                })
                val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    // Завершать фразу команды только после двух секунд тишины.
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 500L)
                }
                recognizer?.startListening(request)
            } catch (_: Exception) {
                releaseRecognizer()
                listenAgain(1500)
            }
        }, delay)
    }

    private fun deliverCommand(command: String) {
        commandStage = false
        updateNotification("Команда: $command")
        val appName = extractAppName(command)
        if (appName != null) {
            val launched = launchApplicationFromService(appName)
            val reply = if (launched) "Открываю $appName, сэр." else
                "Не удалось автоматически открыть $appName. Android может блокировать запуск приложений из фона."
            updateNotification(reply)
            speakReply(reply)
            listenAgain(900)
            return
        }
        Thread {
            val prefs = getSharedPreferences("jarvis_v2", MODE_PRIVATE)
            val reply = getLocalReply(command) ?: run {
                if (prefs.getBoolean("local_ai_enabled", false)) {
                    try {
                        // Голосовой режим использует тот же локальный Qwen3, что и чат.
                        LocalAiManager.answer(applicationContext, command)
                    } catch (e: Exception) {
                        getServerReply(command)
                            ?: "Не удалось получить ответ от локального ИИ. Откройте JARVIS и проверьте установку модели. Причина: ${e.message ?: "ошибка запуска"}"
                    }
                } else {
                    getServerReply(command)
                        ?: "Для ответа на вопросы нужен ИИ. Откройте JARVIS и установите локальный ИИ в настройках."
                }
            }
            handler.post {
                updateNotification(reply.take(100))
                speakReply(reply)
                listenAgain(900)
            }
        }.start()
    }

    private fun extractAppName(input: String): String? {
        val c = input.lowercase(Locale.ROOT).replace("ё", "е").trim()
        val prefixes = listOf("открой приложение ", "запусти приложение ", "открой ", "запусти ")
        val prefix = prefixes.firstOrNull { c.startsWith(it) } ?: return null
        return c.removePrefix(prefix).trim().takeIf { it.isNotBlank() }
    }

    private fun launchApplicationFromService(requestedName: String): Boolean {
        val target = requestedName.lowercase(Locale.ROOT).replace("ё", "е")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        val aliases = mapOf(
            "вк музыка" to "com.uma.musicvk",
            "музыка вк" to "com.uma.musicvk",
            "яндекс карты" to "ru.yandex.yandexmaps"
        )
        val aliasPackage = aliases[target]
        if (aliasPackage != null && JarvisAccessibilityService.active?.launchPackage(aliasPackage) == true) return true
        val matchInfo = packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
            ).firstOrNull { info ->
                val label = info.loadLabel(packageManager).toString().lowercase(Locale.ROOT).replace("ё", "е")
                label == target || label.startsWith(target) || label.contains(target)
            }
        if (matchInfo != null && JarvisAccessibilityService.active?.launchPackage(matchInfo.activityInfo.packageName) == true) return true
        val intent = packageManager.getLaunchIntentForPackage(aliasPackage ?: "")
            ?: packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
            ).firstOrNull { info ->
                val label = info.loadLabel(packageManager).toString().lowercase(Locale.ROOT)
                    .replace("ё", "е")
                label.contains(target) || target.contains(label)
            }?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
        if (intent == null) return false
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(intent)
            true
        } catch (_: Exception) {
            // Android 10+ may block launching an Activity from a background service.
            false
        }
    }

    private fun getLocalReply(input: String): String? {
        val c = input.lowercase(Locale.ROOT).replace("ё", "е").trim()
        return when {
            c in listOf("привет", "как дела", "ты здесь", "ты меня слышишь") ->
                "На связи. Слушаю вашу команду."
            c.contains("который час") || c == "время" ->
                "Сейчас " + java.text.SimpleDateFormat("HH:mm", Locale("ru", "RU")).format(java.util.Date())
            c.contains("сколько зарядки") || c.contains("уровень батареи") -> {
                val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
                if (level >= 0) "Заряд батареи $level процентов." else "Не удалось определить заряд батареи."
            }
            else -> null
        }
    }

    private fun getServerReply(command: String): String? {
        val prefs = getSharedPreferences("jarvis_v2", MODE_PRIVATE)
        val endpoint = prefs.getString("endpoint", "").orEmpty().trim()
        if (endpoint.isBlank()) return null
        val token = prefs.getString("token", "").orEmpty().trim()
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                if (token.isNotBlank()) setRequestProperty("X-Jarvis-Token", token)
            }
            val messages = JSONArray().put(JSONObject().put("role", "user").put("content", command))
            connection.outputStream.use {
                it.write(JSONObject().put("messages", messages).toString().toByteArray(Charsets.UTF_8))
            }
            if (connection.responseCode !in 200..299) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            JSONObject(body).optString("reply").trim().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun playGreeting() {
        try {
            greetingPlayer?.release()
            greetingPlayer = MediaPlayer.create(applicationContext, R.raw.jarvis_greeting)?.apply {
                setOnCompletionListener { player -> player.release(); if (greetingPlayer === player) greetingPlayer = null }
                setOnErrorListener { player, _, _ -> player.release(); if (greetingPlayer === player) greetingPlayer = null; true }
                start()
            }
        } catch (_: Exception) {
            greetingPlayer?.release()
            greetingPlayer = null
        }
    }

    private fun speakReply(reply: String, utteranceId: String = "jarvis_background_reply") {
        if (ttsReady) {
            tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } else if (utteranceId == "jarvis_yes_sir") {
            pendingCommandListening = false
            commandStage = true
            listenAgain(250)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "JARVIS фоновый режим", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Фоновое голосовое управление JARVIS"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification {
        val openIntent = PendingIntent.getActivity(this, 1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val stopIntent = PendingIntent.getService(this, 2,
            Intent(this, JarvisWakeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS активен").setContentText(message)
            .setContentIntent(openIntent).setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Выключить", stopIntent).build()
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
        getSharedPreferences("jarvis_v2", MODE_PRIVATE).edit().putBoolean("wake_service_enabled", false).apply()
        handler.removeCallbacksAndMessages(null)
        releaseRecognizer()
        try { greetingPlayer?.stop(); greetingPlayer?.release() } catch (_: Exception) {}
        greetingPlayer = null
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        tts = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.jarvis.assistant.STOP_WAKE_SERVICE"
        const val ACTION_GREETING = "com.jarvis.assistant.PLAY_GREETING"
        const val EXTRA_COMMAND = "jarvis_recognized_command"
        private const val CHANNEL_ID = "jarvis_wake"
        private const val NOTIFICATION_ID = 4102
    }
}
