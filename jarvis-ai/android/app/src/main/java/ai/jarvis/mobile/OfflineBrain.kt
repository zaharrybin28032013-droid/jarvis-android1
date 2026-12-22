package ai.jarvis.mobile

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deterministic on-device skills. These run before any network request, so
 * time/date/calculation work even when the network or server is unavailable.
 */
object OfflineBrain {
    fun replyOrNull(raw: String): String? {
        val q = raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        if (q.isBlank()) return "Я готов, сэр."

        val now = Date()
        when {
            Regex("^(который час|сколько времени|скажи время|назови время|время сейчас|время|часы)[?.! ]*$").matches(q) ||
                q.contains("сколько сейчас времени") || q.contains("который сейчас час") ->
                return "Сейчас ${SimpleDateFormat("HH:mm", Locale("ru", "RU")).format(now)}, сэр."
            q in listOf("дата", "какое сегодня число", "какая сегодня дата", "назови дату") ||
                q.contains("какое сегодня число") || q.contains("какая сегодня дата") ->
                return "Сегодня ${SimpleDateFormat("d MMMM yyyy", Locale("ru", "RU")).format(now)}, сэр."
            q.contains("какой сегодня день недели") || q == "какой сегодня день" ->
                return "Сегодня ${SimpleDateFormat("EEEE", Locale("ru", "RU")).format(now)}, сэр."
            q.contains("почему небо голуб") ->
                return "Сэр, молекулы воздуха сильнее рассеивают короткие синие волны солнечного света. Поэтому голубой свет приходит к нам со всех сторон неба."
            q.contains("как дела") || q.contains("как ты") ->
                return "Все системы работают штатно, сэр. Готов к вашим командам."
            q.contains("привет") || q == "здравствуй" || q == "здравствуйте" ->
                return "Здравствуйте, сэр. JARVIS 2.0 на связи."
            q.contains("что ты умеешь") || q.contains("твои функции") ->
                return "Я умею сообщать время и дату, считать простые выражения, открывать установленные приложения и отвечать на вопросы через подключённое ядро. Часть функций работает офлайн."
        }

        calculate(q)?.let { return "Результат: $it, сэр." }
        return null
    }

    fun reply(raw: String): String = replyOrNull(raw)
        ?: "Сэр, офлайн-режим активен. Для ответа на этот вопрос требуется подключение к ядру или установленная локальная языковая модель."

    private fun calculate(query: String): String? {
        val cleaned = query
            .replace("сколько будет", "")
            .replace("посчитай", "")
            .replace("вычисли", "")
            .replace("сколько", "")
            .replace(",", ".")
            .trim()
        val match = Regex("^(-?\\d+(?:\\.\\d+)?)\\s*([+*/xх×]|-|умножить на|разделить на|плюс|минус)\\s*(-?\\d+(?:\\.\\d+)?)$").find(cleaned)
            ?: return null
        val a = match.groupValues[1].toDoubleOrNull() ?: return null
        val op = match.groupValues[2]
        val b = match.groupValues[3].toDoubleOrNull() ?: return null
        val result = when (op) {
            "+", "плюс" -> a + b
            "-", "минус" -> a - b
            "*", "x", "х", "×", "умножить на" -> a * b
            "/", "разделить на" -> if (b == 0.0) return "на ноль делить нельзя" else a / b
            else -> return null
        }
        val formatted = DecimalFormat("0.########").format(result)
        return formatted
    }
}
