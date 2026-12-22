package ai.jarvis.mobile

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

private val Cyan = Color(0xFF35D9FF)
private val Deep = Color(0xFF050D18)
private val Panel = Color(0xFF0D1D2D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { JarvisScreen(this) }
    }
}

private data class ChatLine(val fromUser: Boolean, val text: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JarvisScreen(activity: ComponentActivity) {
    var page by remember { mutableIntStateOf(0) }
    val lines = remember { mutableStateListOf(ChatLine(false, "С возвращением, сэр. JARVIS AI на связи.")) }
    var input by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("https://jarvis-android1-1.onrender.com") }
    var busy by remember { mutableStateOf(false) }
    var voiceActive by remember { mutableStateOf(JarvisVoiceService.running) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    var ttsLanguageReady by remember { mutableStateOf(false) }
    val tts = remember { TextToSpeech(activity) { status -> if (status == TextToSpeech.SUCCESS) ttsLanguageReady = true } }
    LaunchedEffect(tts, ttsLanguageReady) { if (ttsLanguageReady) tts.language = Locale("ru", "RU") }
    DisposableEffect(tts) { onDispose { tts.stop(); tts.shutdown(); worker.shutdown() } }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) input = spoken
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            activity.startForegroundService(Intent(activity, JarvisVoiceService::class.java))
            voiceActive = true
        } else lines.add(ChatLine(false, "Сэр, для фонового режима необходимо разрешить доступ к микрофону."))
    }

    fun toggleBackground() {
        if (voiceActive) {
            activity.stopService(Intent(activity, JarvisVoiceService::class.java))
            voiceActive = false
        } else if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            activity.startForegroundService(Intent(activity, JarvisVoiceService::class.java))
            voiceActive = true
        } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun openTarget(command: String): Boolean {
        val q = command.lowercase(Locale.ROOT)
        val packageNames = when {
            listOf("камер", "camera").any { q.contains(it) } -> listOf("com.sec.android.app.camera", "com.android.camera2")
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
                activity.startActivity(Intent(Settings.ACTION_SETTINGS))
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
                "Сэр, не удалось связаться с сервером. Команды открытия приложений работают локально; проверьте подключение."
            }
            activity.runOnUiThread {
                lines.add(ChatLine(false, responseText))
                if (ttsLanguageReady) tts.speak(responseText, TextToSpeech.QUEUE_FLUSH, null, "jarvis-reply")
                busy = false
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Deep, surface = Panel, onSurface = Color(0xFFE7F7FF))) {
        Scaffold(
            containerColor = Deep,
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF091522), contentColor = Cyan) {
                    NavigationBarItem(selected = page == 0, onClick = { page = 0 }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("JARVIS") })
                    NavigationBarItem(selected = page == 1, onClick = { page = 1 }, icon = { Icon(Icons.Default.Chat, null) }, label = { Text("Чат") })
                }
            }
        ) { padding ->
            if (page == 0) {
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("J.A.R.V.I.S.", color = Cyan, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                            Text("PERSONAL ASSISTANT SYSTEM", color = Color(0xFF7F9BAD), fontSize = 9.sp, letterSpacing = 2.sp)
                        }
                        Surface(color = if (voiceActive) Color(0xFF123D3D) else Panel, shape = RoundedCornerShape(20.dp)) {
                            Text(if (voiceActive) "● ONLINE" else "○ STANDBY", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = if (voiceActive) Color(0xFF65F2C2) else Color.LightGray, fontSize = 10.sp)
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                    ArcReactor()
                    Spacer(Modifier.height(18.dp))
                    Text(if (voiceActive) "СИСТЕМА АКТИВНА" else "СИСТЕМА ОЖИДАЕТ", color = Cyan, fontSize = 12.sp, letterSpacing = 2.sp)
                    Text(if (voiceActive) "Скажите «Джарвис»" else "Готов к работе, сэр", color = Color(0xFF91A9BA), fontSize = 13.sp)
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ShortcutCard("КАРТЫ", "Маршрут", Modifier.weight(1f)) { launchApp(activity, listOf("ru.yandex.yandexmaps", "com.google.android.apps.maps")) }
                        ShortcutCard("МУЗЫКА", "VK Music", Modifier.weight(1f)) { launchApp(activity, listOf("com.vkontakte.android")) }
                        ShortcutCard("КАМЕРА", "Фото", Modifier.weight(1f)) { launchApp(activity, listOf("com.sec.android.app.camera", "com.android.camera2")) }
                    }
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = { toggleBackground() }, modifier = Modifier.fillMaxWidth().height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = if (voiceActive) Color(0xFF7B2632) else Color(0xFF087CA5)), shape = RoundedCornerShape(16.dp)) {
                        Icon(Icons.Default.Mic, null)
                        Spacer(Modifier.width(10.dp))
                        Text(if (voiceActive) "ВЫКЛЮЧИТЬ ФОНОВОЙ РЕЖИМ" else "ВКЛЮЧИТЬ ФОНОВЫЙ РЕЖИМ", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("После активации JARVIS слушает ключевую фразу «Джарвис» даже при свёрнутом приложении. Для работы нужен микрофон и интернет.", color = Color(0xFF6F8799), fontSize = 10.sp, lineHeight = 15.sp)
                    Spacer(Modifier.weight(1f))
                    Text("CORE 0.3  •  ANDROID", color = Color(0xFF496276), fontSize = 9.sp, letterSpacing = 2.sp)
                    Spacer(Modifier.height(12.dp))
                }
            } else {
                Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("JARVIS AI", color = Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("SECURE COMMUNICATION CHANNEL", color = Color.LightGray, fontSize = 9.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = server, onValueChange = { server = it }, label = { Text("Адрес сервера") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(lines) { line ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                                Surface(color = if (line.fromUser) Color(0xFF124968) else Color(0xFF142638), shape = RoundedCornerShape(14.dp)) {
                                    Text(line.text, Modifier.padding(12.dp), color = Color(0xFFE7F7FF))
                                }
                            }
                        }
                        if (busy) item { Text("JARVIS обрабатывает запрос…", color = Cyan) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f), placeholder = { Text("Команда или вопрос…") }, maxLines = 3)
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Говорите, сэр")
                            }
                            try { speech.launch(intent) } catch (_: Exception) { lines.add(ChatLine(false, "На устройстве нет доступного сервиса распознавания речи.")) }
                        }) { Icon(Icons.Default.Mic, "Голосовой ввод", tint = Cyan) }
                        IconButton(onClick = { sendMessage() }, enabled = !busy) { Icon(Icons.Default.Send, "Отправить", tint = Cyan) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArcReactor() {
    Box(Modifier.size(204.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(200.dp).border(2.dp, Cyan.copy(alpha = 0.55f), CircleShape).background(Brush.radialGradient(listOf(Color(0xFF164D69), Color(0xFF071421), Deep)), CircleShape))
        Box(Modifier.size(164.dp).border(2.dp, Color(0xFF49CFFF), CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(132.dp).border(1.dp, Color(0xFF7CEBFF), CircleShape).background(Color(0xFF0A2D43), CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(82.dp).background(Brush.radialGradient(listOf(Color(0xFFE4FFFF), Color(0xFF43DFFF), Color(0xFF08749F))), CircleShape))
            }
        }
        Text("✦", color = Color.White.copy(alpha = 0.9f), fontSize = 24.sp)
    }
}

@Composable
private fun ShortcutCard(title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier.height(76.dp), color = Panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Cyan.copy(alpha = 0.25f)) ) {
        Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(title, color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color(0xFF91A9BA), fontSize = 9.sp)
        }
    }
}

private fun launchApp(activity: Activity, packages: List<String>) {
    packages.firstNotNullOfOrNull { activity.packageManager.getLaunchIntentForPackage(it) }?.let { activity.startActivity(it) }
}