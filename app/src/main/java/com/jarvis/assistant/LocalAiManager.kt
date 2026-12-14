package com.jarvis.assistant

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * On-device Qwen3 runtime backed by the official llama.cpp Android binding.
 * The model is downloaded only after the user explicitly requests installation.
 */
object LocalAiManager {
    private data class ModelConfig(val fileName: String, val url: String, val sha256: String, val bytes: Long, val label: String)
    private val SMALL_MODEL = ModelConfig("Qwen3-0.6B-Q4_K_M.gguf", "https://huggingface.co/lmstudio-community/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q4_K_M.gguf", "cd47557a67d7e8f2891d98b5e1dbf2988544569fdf4f1bdb30e92b71aa61b548", 484219808L, "Qwen3 0.6B")
    private val LARGE_MODEL = ModelConfig("Qwen3-1.7B-Q4_K_M.gguf", "https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf", "d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5", 1282439264L, "Qwen3 1.7B")
    private fun selectModel(context: Context): ModelConfig {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        return if (info.totalMem >= 6L * 1024L * 1024L * 1024L && info.availMem >= 1800L * 1024L * 1024L) LARGE_MODEL else SMALL_MODEL
    }
    private const val SYSTEM_PROMPT =
        "/no_think\nТы JARVIS — русскоязычный персональный голосовой ИИ-помощник. Всегда отвечай ТОЛЬКО на русском языке. " +
        "Не переключайся на английский из-за английских названий, терминов, игр или модов. Сначала отвечай на последний вопрос. " +
        "Не переноси тему предыдущего запроса на новый самостоятельный вопрос; учитывай прошлый контекст только при явном продолжении темы. " +
        "Не выводи ход рассуждений, скрытые заметки, английские служебные фразы или черновики. Отвечай естественно и кратко, " +
        "обычно 1–3 предложениями. Если запрос неясен, попроси повторить. Не выдумывай факты и не утверждай, что выполнил действие на телефоне, если оно не было выполнено."

    @Volatile private var engine: InferenceEngine? = null
    @Volatile private var loadedPath: String? = null

    fun hasModel(context: Context): Boolean {
        val directory = File(context.filesDir, "models")
        return listOf(SMALL_MODEL, LARGE_MODEL).any { config ->
            val file = File(directory, config.fileName)
            file.isFile && file.length() == config.bytes
        }
    }

    @Synchronized
    fun installAndLoad(context: Context, onProgress: (String) -> Unit) {
        val app = context.applicationContext
        val directory = File(app.filesDir, "models")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Не удалось создать папку модели.")
        }
        // Keep the already loaded model fixed. Available RAM drops after loading
        // a large GGUF, so re-selecting by free RAM on every question can switch
        // from 1.7B to 0.6B and try to load a second model into a busy native engine.
        val pinnedName = loadedPath?.let { File(it).name }
        val installed = listOf(LARGE_MODEL, SMALL_MODEL).firstOrNull { config ->
            val file = File(directory, config.fileName)
            file.isFile && file.length() == config.bytes
        }
        val selected = listOf(LARGE_MODEL, SMALL_MODEL)
            .firstOrNull { it.fileName == pinnedName }
            ?: installed
            ?: selectModel(app)
        val model = File(directory, selected.fileName)
        onProgress("Выбрана модель: ${selected.label}.")
        val currentEngine = engine
        if (loadedPath == model.absolutePath &&
            currentEngine?.state?.value is InferenceEngine.State.ModelReady
        ) return
        if (!model.exists() || model.length() != selected.bytes) {
            val available = StatFs(app.filesDir.absolutePath).availableBytes
            val requiredStorage = selected.bytes + 350_000_000L
            if (available < requiredStorage) throw IllegalStateException("Нужно освободить примерно ${requiredStorage / 1_000_000L} МБ памяти телефона.")
            downloadModel(model, selected, onProgress)
        } else {
            onProgress("Файл модели найден. Проверяю...")
            if (model.length() != selected.bytes || sha256(model) != selected.sha256) {
                model.delete()
                throw IllegalStateException("Файл модели повреждён. Запусти установку ещё раз.")
            }
        }

        onProgress("Запускаю локальный движок...")
        val activeEngine = engine ?: AiChat.getInferenceEngine(app).also { engine = it }
        // A previous failed model load leaves the native engine in Error state.
        // Reset it before retrying instead of reporting the old (often empty) exception.
        if (activeEngine.state.value is InferenceEngine.State.Error) {
            onProgress("Восстанавливаю локальный движок после предыдущей ошибки...")
            activeEngine.cleanUp()
            loadedPath = null
        }
        waitForNativeEngine(activeEngine)
        if (loadedPath != model.absolutePath ||
            activeEngine.state.value !is InferenceEngine.State.ModelReady
        ) {
            onProgress("Загружаю Qwen3 в память телефона...")
            runBlocking {
                activeEngine.loadModel(model.absolutePath)
                activeEngine.setSystemPrompt(SYSTEM_PROMPT)
            }
            loadedPath = model.absolutePath
        }
        onProgress("Локальный ИИ готов.")
    }

    fun answer(context: Context, prompt: String, onProgress: (String) -> Unit = {}): String {
        installAndLoad(context, onProgress)
        val activeEngine = engine ?: throw IllegalStateException("Локальный движок не запущен.")
        return runBlocking {
            val answer = StringBuilder()
            activeEngine.sendUserPrompt(prompt, 768).collect { token -> answer.append(token) }
            SpeechText.clean(answer.toString()).ifBlank {
                throw IllegalStateException("Локальная модель не вернула ответ.")
            }
        }
    }

    private fun waitForNativeEngine(activeEngine: InferenceEngine) {
        val deadline = System.currentTimeMillis() + 120_000L
        while (System.currentTimeMillis() < deadline) {
            when (val state = activeEngine.state.value) {
                is InferenceEngine.State.Initialized -> return
                is InferenceEngine.State.Error -> {
                    val cause = state.exception
                    val details = cause.message?.takeIf { it.isNotBlank() }
                        ?: cause.cause?.message?.takeIf { it.isNotBlank() }
                        ?: cause.javaClass.simpleName
                    throw IllegalStateException(
                        "Локальный движок завершился с ошибкой ($details). Закрой и снова открой JARVIS; если ошибка повторится, пришли этот текст.",
                        cause
                    )
                }
                else -> Thread.sleep(150)
            }
        }
        throw IllegalStateException("Локальный движок слишком долго запускается.")
    }

    private fun downloadModel(destination: File, selected: ModelConfig, onProgress: (String) -> Unit) {
        val partial = File(destination.parentFile, destination.name + ".part")
        partial.delete()
        var connection: HttpURLConnection? = null
        try {
            onProgress("Скачиваю ${selected.label} — около ${selected.bytes / 1_000_000L} МБ. Лучше использовать Wi-Fi.")
            connection = (URL(selected.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "JARVIS-Android/4.0")
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("Сервер модели ответил HTTP $code.")
            val total = connection.contentLengthLong.takeIf { it > 0L } ?: selected.bytes
            BufferedInputStream(connection.inputStream, 128 * 1024).use { input ->
                BufferedOutputStream(FileOutputStream(partial), 128 * 1024).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var downloaded = 0L
                    var lastPercent = -1
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        val percent = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress("Скачивание локального ИИ: $percent%")
                        }
                    }
                }
            }
            onProgress("Проверяю целостность модели...")
            if (partial.length() != selected.bytes || sha256(partial) != selected.sha256) {
                throw IllegalStateException("Контрольная сумма не совпала. Повтори загрузку.")
            }
            if (destination.exists()) destination.delete()
            if (!partial.renameTo(destination)) {
                partial.copyTo(destination, overwrite = true)
                partial.delete()
            }
        } finally {
            connection?.disconnect()
            if (partial.exists()) partial.delete()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(128 * 1024).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
