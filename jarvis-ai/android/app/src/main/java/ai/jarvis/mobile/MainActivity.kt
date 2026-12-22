package ai.jarvis.mobile

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.graphicsLayer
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
    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this) && JarvisVoiceService.running) {
            startService(Intent(this, JarvisVoiceService::class.java).setAction(JarvisVoiceService.ACTION_SHOW_OVERLAY))
        }
    }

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
    LaunchedEffect(tts, ttsLanguageReady) {
        if (ttsLanguageReady) {
            tts.language = Locale("ru", "RU")
            tts.setPitch(0.88f)
            tts.setSpeechRate(0.94f)
            val maleVoice = tts.voices?.firstOrNull { voice ->
                voice.locale.language == "ru" &&
                    (voice.name.contains("male", ignoreCase = true) ||
                     voice.features.any { it.contains("gender=male", ignoreCase = true) })
            }
            if (maleVoice != null) tts.voice = maleVoice
        }
    }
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
        val normalized = command.trim().lowercase(Locale.ROOT)
        if (listOf("настройки", "settings").any(normalized::contains)) {
            return try {
                activity.startActivity(Intent(Settings.ACTION_SETTINGS))
                lines.add(ChatLine(false, "Открываю настройки, сэр."))
                true
            } catch (_: Exception) {
                lines.add(ChatLine(false, "Не удалось открыть настройки."))
                true
            }
        }

        val match = Regex("^(?:джарвис[, ]*)?(?:пожалуйста\\s+)?(?:открой|открыть|запусти|запустить|включи|открывай)\\s+(.+)$")
            .find(command.trim())
        if (match == null) return false

        val appName = match.groupValues[1].trim().trimEnd('.', '!', '?')
        val launchIntent = AppLauncher.findLaunchIntent(activity, appName)
        if (launchIntent == null) {
            lines.add(ChatLine(false, "Сэр, не нашёл приложение «$appName». Возможно, оно не установлено."))
            return true
        }
        return try {
            activity.startActivity(launchIntent)
            lines.add(ChatLine(false, "Открываю $appName, сэр."))
            true
        } catch (_: Exception) {
            lines.add(ChatLine(false, "Сэр, Android не разрешил открыть приложение «$appName»."))
            true
        }
    }

    fun sendMessage() {
        val text = input.trim()
        if (text.isEmpty() || busy) return
        input = ""
        lines.add(ChatLine(true, text))
        if (openTarget(text)) return
        val localReply = OfflineBrain.replyOrNull(text)
        if (localReply != null) {
            lines.add(ChatLine(false, localReply))
            if (ttsLanguageReady) tts.speak(localReply, TextToSpeech.QUEUE_FLUSH, null, "jarvis-local")
            return
        }
        val offlineMode = activity.getSharedPreferences(JarvisOfflineTileService.PREFS, android.content.Context.MODE_PRIVATE)
            .getBoolean(JarvisOfflineTileService.KEY_OFFLINE, false)
        busy = true
        worker.execute {
            val responseText = if (offlineMode) {
                OfflineBrain.reply(text)
            } else try {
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
                Column(
                    Modifier.fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0xFF071523), Deep, Color(0xFF02070D))))
                        .verticalScroll(rememberScrollState())
                        .padding(padding)
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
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
                    OutlinedButton(
                        onClick = {
                            if (Settings.canDrawOverlays(activity)) {
                                activity.startService(Intent(activity, JarvisVoiceService::class.java).setAction(JarvisVoiceService.ACTION_SHOW_OVERLAY))
                                lines.add(ChatLine(false, "Плавающая кнопка JARVIS активирована, сэр."))
                            } else {
                                val overlaySettings = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName))
                                try { activity.startActivity(overlaySettings) } catch (_: Exception) { lines.add(ChatLine(false, "Не удалось открыть настройки плавающего окна.")) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
                    ) {
                        Text(if (Settings.canDrawOverlays(activity)) "ВКЛЮЧИТЬ ПЛАВАЮЩУЮ КНОПКУ J" else "РАЗРЕШИТЬ ПЛАВАЮЩЕЕ ОКНО", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Плавающая кнопка остаётся поверх других приложений. При активном окне Android разрешает JARVIS запускать приложения по команде.", color = Color(0xFF6F8799), fontSize = 10.sp, lineHeight = 15.sp)
                    Spacer(Modifier.height(10.dp))
                    Text("После активации JARVIS слушает ключевую фразу «Джарвис» даже при свёрнутом приложении. Для работы нужен микрофон и интернет.", color = Color(0xFF6F8799), fontSize = 10.sp, lineHeight = 15.sp)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(0xFF0A1B2A),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1D536B))
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("JARVIS 2.0  /  SYSTEM STATUS", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(6.dp))
                            Text("Локальные навыки: время • дата • вычисления", color = Color(0xFFB7CAD6), fontSize = 11.sp)
                            Text("Голосовой режим и запуск приложений доступны отдельно.", color = Color(0xFF718B9D), fontSize = 10.sp)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("CORE 2.0  •  ANDROID", color = Color(0xFF496276), fontSize = 9.sp, letterSpacing = 2.sp)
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
    val transition = rememberInfiniteTransition(label = "reactor")
    val rotation by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart),
        label = "reactorRotation"
    )
    Box(Modifier.size(224.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(218.dp).graphicsLayer { rotationZ = -rotation }.border(1.dp, Cyan.copy(alpha = 0.22f), CircleShape).background(Brush.radialGradient(listOf(Color(0xFF164D69), Color(0xFF071421), Deep)), CircleShape))
        Box(Modifier.size(190.dp).graphicsLayer { rotationZ = rotation }.border(2.dp, Color(0xFF49CFFF), CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(174.dp).border(1.dp, Color(0xFF237B9A), CircleShape)) {
            Box(Modifier.size(132.dp).border(1.dp, Color(0xFF7CEBFF), CircleShape).background(Color(0xFF0A2D43), CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(82.dp).background(Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0xFF43DFFF), Color(0xFF08749F))), CircleShape))
            }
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