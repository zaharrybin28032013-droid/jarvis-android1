package com.jarvis.assistant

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
    private const val MODEL_FILE = "Qwen3-1.7B-Q4_K_M.gguf"
    private const val MODEL_URL =
        "https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf"
    private const val MODEL_SHA256 =
        "d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5"
    private const val MODEL_BYTES = 1_280_000_000L
    private const val SYSTEM_PROMPT =
        "Ты JARVIS — персональный голосовой ИИ-помощник. Отвечай на русском языке, естественно, " +
        "доброжелательно и по делу. Учитывай контекст беседы. Не выдумывай факты и прямо говори, " +
        "если чего-то не знаешь. Не утверждай, что выполнил действие на телефоне, если оно не было выполнено."

    @Volatile private var engine: InferenceEngine? = null
    @Volatile private var loadedPath: String? = null

    fun hasModel(context: Context): Boolean {
        val file = File(File(context.filesDir, "models"), MODEL_FILE)
        return file.isFile && file.length() > 0L
    }

    @Synchronized
    fun installAndLoad(context: Context, onProgress: (String) -> Unit) {
        val app = context.applicationContext
        val directory = File(app.filesDir, "models")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Не удалось создать папку модели.")
        }
        val model = File(directory, MODEL_FILE)
        val currentEngine = engine
        if (loadedPath == model.absolutePath &&
            currentEngine?.state?.value is InferenceEngine.State.ModelReady
        ) return
        if (!model.exists() || model.length() < MODEL_BYTES * 95 / 100) {
            val available = StatFs(app.filesDir.absolutePath).availableBytes
            if (available < 1_500_000_000L) {
                throw IllegalStateException("Нужно освободить минимум 1,5 ГБ памяти телефона.")
            }
            downloadModel(model, onProgress)
        } else {
            onProgress("Файл модели найден. Проверяю...")
            if (sha256(model) != MODEL_SHA256) {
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
            activeEngine.sendUserPrompt(prompt, 320).collect { token -> answer.append(token) }
            answer.toString().trim().ifBlank {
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

    private fun downloadModel(destination: File, onProgress: (String) -> Unit) {
        val partial = File(destination.parentFile, destination.name + ".part")
        partial.delete()
        var connection: HttpURLConnection? = null
        try {
            onProgress("Скачиваю модель Qwen3 — около 1,28 ГБ. Лучше использовать Wi-Fi.")
            connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "JARVIS-Android/4.0")
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("Сервер модели ответил HTTP $code.")
            val total = connection.contentLengthLong.takeIf { it > 0L } ?: MODEL_BYTES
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
            if (sha256(partial) != MODEL_SHA256) {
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
