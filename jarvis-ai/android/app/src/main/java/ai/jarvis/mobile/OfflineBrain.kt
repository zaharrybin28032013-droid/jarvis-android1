package ai.jarvis.mobile

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Small deterministic offline fallback. This is intentionally not presented
 * as a full language model: unknown questions explain that local AI is not installed.
 */
object OfflineBrain {
    fun reply(raw: String): String {
        val q = raw.trim().lowercase(Locale.ROOT)
        return when {
            q.isBlank() -> "Сэр, я готов."
            q.contains("привет") || q == "здравствуй" || q == "здравствуйте" ->
                "Здравствуйте, сэр. Офлайн-режим активен."
            q.contains("как дела") || q.contains("как ты") ->
                "Все системы работают в пределах доступных офлайн-функций, сэр."
            q.contains("который час") || q == "время" ->
                "Сейчас ${SimpleDateFormat("HH:mm", Locale("ru", "RU")).format(Date())}, сэр."
            q.contains("какое сегодня число") || q.contains("какая сегодня дата") || q == "дата" ->
                "Сегодня ${SimpleDateFormat("d MMMM yyyy", Locale("ru", "RU")).format(Date())}, сэр."
            q.contains("почему небо голуб") ->
                "Сэр, молекулы воздуха сильнее рассеивают короткие синие волны солнечного света. Поэтому голубой свет приходит к нам со всех сторон неба."
            q.contains("что ты умеешь") || q.contains("твои функции") ->
                "В офлайн-режиме я могу отвечать на несколько встроенных вопросов и выполнять локальные команды, например открывать установленные приложения. Для свободного диалога нужна отдельная локальная языковая модель."
            else ->
                "Сэр, офлайн-режим включён. Для ответа на этот вопрос нужна локальная языковая модель, которой пока нет на устройстве. Локальные команды открытия приложений доступны."
        }
    }
}
