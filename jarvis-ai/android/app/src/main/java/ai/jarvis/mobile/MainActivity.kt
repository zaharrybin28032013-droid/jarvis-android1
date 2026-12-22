package ai.jarvis.mobile

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { JarvisScreen(this) }
    }
}

private data class ChatLine(val fromUser: Boolean, val text: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JarvisScreen(activity: Activity) {
    val lines = remember { mutableStateListOf(ChatLine(false, "С возвращением, сэр. JARVIS AI на связи.")) }
    var input by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("https://jarvis-android1-1.onrender.com") }
    var busy by remember { mutableStateOf(false) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val tts = remember { TextToSpeech(activity) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ttsLanguageReady = true
        }
    } }
    var ttsLanguageReady by remember { mutableStateOf(false) }
    LaunchedEffect(tts, ttsLanguageReady) {
        if (ttsLanguageReady) tts.language = Locale("ru", "RU")
    }
    DisposableEffect(tts) { onDispose { tts.stop(); tts.shutdown(); worker.shutdown() } }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) input = spoken
        }
    }

    fun openTarget(command: String): Boolean {
        val q = command.lowercase(Locale.ROOT)
        val packageNames = when {
            listOf("камер", "camera").any { q.contains(it) } -> listOf("com.android.camera2", "com.sec.android.app.camera")
            listOf("яндекс карты", "карты", "maps").any { q.contains(it) } -> listOf("ru.yandex.yandexmaps", "com.google.android.apps.maps")
            listOf("вк музыка", "вконтакте", "vk").any { q.contains(it) } -> listOf("com.vkontakte.android")
            listOf("youtube", "ютуб").any { q.contains(it) } -> listOf("com.google.android.youtube")
            listOf("telegram", "телеграм").any { q.contains(it) } -> listOf("org.telegram.messenger")
            listOf("whatsapp", "ватсап").any { q.contains(it) } -> listOf("com.whatsapp")
            listOf("браузер", "интернет", "яндекс", "chrome").any { q.contains(it) } -> listOf("com.yandex.browser", "com.android.chrome")
            listOf("настройки", "settings").any(q::contains) -> emptyList()
            else -> return false
        }
        return try {
            if (listOf("настройки", "settings").any(q::contains)) {
                activity.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                lines.add(ChatLine(false, "Открываю настройки, сэр."))
                true
            } else if (packageNames.any { pkg ->
                val intent = activity.packageManager.getLaunchIntentForPackage(pkg)
                if (intent != null) { activity.startActivity(intent); true } else false
            }) {
                lines.add(ChatLine(false, "Открываю приложение, сэр."))
                true
            } else {
                lines.add(ChatLine(false, "Не нашёл подходящее приложение. Проверьте, установлено ли оно."))
                true
            }
        } catch (_: Exception) {
            lines.add(ChatLine(false, "Не удалось открыть приложение."))
            true
        }
    }

    fun sendMessage() {
        val text = input.trim()
        if (text.isEmpty() || busy) return
        input = ""
        lines.add(ChatLine(true, text))
        if (openTarget(text)) return
        busy = true
        worker.execute {
            val responseText = try {
                val endpoint = server.trim().trimEnd('/') + "/chat"
                val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5000
                    readTimeout = 12000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val payload = JSONObject().put("message", text).put("sessionId", "android-local").toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                val raw = stream.bufferedReader().use { it.readText() }
                connection.disconnect()
                JSONObject(raw).optString("reply", "Сэр, сервер вернул пустой ответ.")
            } catch (_: Exception) {
                "Сэр, не удалось связаться с сервером. Команды открытия приложений работают локально; для чата проверьте адрес сервера и подключение."
            }
        activity.runOnUiThread {
                lines.add(ChatLine(false, responseText))
                if (ttsLanguageReady) tts.speak(responseText, TextToSpeech.QUEUE_FLUSH, null, "jarvis-reply")
                busy = false
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF35D9FF), background = Color(0xFF07111D),
        surface = Color(0xFF101F30), onSurface = Color(0xFFE7F7FF)
    )) {
        Scaffold(containerColor = Color(0xFF07111D)) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(54.dp).background(Color(0xFF103A55), CircleShape), contentAlignment = Alignment.Center) {
                        Text("◉", color = Color(0xFF35D9FF), fontSize = 34.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("JARVIS AI", color = Color(0xFF35D9FF), fontSize = 22.sp)
                        Text("PERSONAL ASSISTANT • ALPHA", color = Color.LightGray, fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = server, onValueChange = { server = it },
                    label = { Text("Адрес сервера") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(lines) { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                            Surface(color = if (line.fromUser) Color(0xFF124968) else Color(0xFF142638), shape = RoundedCornerShape(14.dp)) {
                                Text(line.text, Modifier.padding(12.dp), color = Color(0xFFE7F7FF))
                            }
                        }
                    }
                    if (busy) item { Text("JARVIS обрабатывает запрос…", color = Color(0xFF35D9FF)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input, onValueChange = { input = it },
                        modifier = Modifier.weight(1f), placeholder = { Text("Команда или вопрос…") },
                        maxLines = 3
                    )
                    IconButton(onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Говорите, сэр")
                        }
                        try { speech.launch(intent) } catch (_: Exception) {
                            lines.add(ChatLine(false, "На устройстве нет доступного сервиса распознавания речи."))
                        }
                    }) { Icon(Icons.Default.Mic, "Голосовой ввод", tint = Color(0xFF35D9FF)) }
                    IconButton(onClick = { sendMessage() }, enabled = !busy) {
                        Icon(Icons.Default.Send, "Отправить", tint = Color(0xFF35D9FF))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Команды: «открой камеру», «открой карты», «открой VK», «открой настройки».", color = Color.Gray, fontSize = 11.sp)
            }
        }
    }
}
