package ai.jarvis.mobile

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Offline educational skills. This is a growing rule-and-knowledge module,
 * not a trained neural language model.
 */
object OfflineBrain {
    private val numberWords = mapOf(
        "ноль" to 0.0, "один" to 1.0, "одна" to 1.0, "два" to 2.0,
        "две" to 2.0, "три" to 3.0, "четыре" to 4.0, "пять" to 5.0,
        "шесть" to 6.0, "семь" to 7.0, "восемь" to 8.0, "девять" to 9.0,
        "десять" to 10.0, "одиннадцать" to 11.0, "двенадцать" to 12.0,
        "тринадцать" to 13.0, "четырнадцать" to 14.0, "пятнадцать" to 15.0,
        "шестнадцать" to 16.0, "семнадцать" to 17.0, "восемнадцать" to 18.0,
        "девятнадцать" to 19.0, "двадцать" to 20.0
    )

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
            q.contains("падеж") && (q.contains("русск") || q.contains("какие") || q.contains("сколько") || q.contains("назови")) ->
                return "В русском языке шесть падежей:\n1. Именительный — кто? что? Например: стол.\n2. Родительный — кого? чего? Нет стола.\n3. Дательный — кому? чему? Подошёл к столу.\n4. Винительный — кого? что? Вижу стол.\n5. Творительный — кем? чем? Любуюсь столом.\n6. Предложный — о ком? о чём? Думаю о столе.\n\nЧтобы запомнить порядок: И, Р, Д, В, Т, П."
            q.contains("почему небо голуб") ->
                return "Сэр, молекулы воздуха сильнее рассеивают короткие синие волны солнечного света. Поэтому голубой свет приходит к нам со всех сторон неба."
            q.contains("как дела") || q.contains("как ты") ->
                return "Все системы работают штатно, сэр. Готов к вашим командам."
            q.contains("привет") || q == "здравствуй" || q == "здравствуйте" ->
                return "Здравствуйте, сэр. JARVIS на связи."
            q.contains("что ты умеешь") || q.contains("твои функции") ->
                return "Я умею сообщать время и дату, считать простые выражения, объяснять некоторые школьные темы, открывать установленные приложения и отвечать на вопросы через подключённое ядро. Часть функций работает офлайн."
            q.contains("сколько падеж") || q.contains("назови падеж") ->
                return "В русском языке шесть падежей: именительный, родительный, дательный, винительный, творительный и предложный."
        }

        calculate(q)?.let { return "Результат: $it, сэр." }
        return null
    }

    fun reply(raw: String): String = replyOrNull(raw)
        ?: "Сэр, офлайн-режим активен. Встроенная база пока не знает ответа на этот вопрос. Подключите интернет для обращения к ядру."

    private fun calculate(query: String): String? {
        var cleaned = query
            .replace("сколько будет", "")
            .replace("посчитай", "")
            .replace("вычисли", "")
            .replace("сколько", "")
            .replace(" чему равно", "")
            .replace("равно", "")
            .replace(",", ".")
            .trim()
        numberWords.forEach { (word, value) ->
            cleaned = cleaned.replace(Regex("\\b$word\\b"), value.toInt().toString())
        }
        cleaned = cleaned
            .replace("умножить на", "*")
            .replace("умножить", "*")
            .replace("помножить на", "*")
            .replace("разделить на", "/")
            .replace("поделить на", "/")
            .replace("плюс", "+")
            .replace("минус", "-")
            .replace(" x ", " * ")
            .replace("х", "*")
            .replace("×", "*")
            .replace(" на ", " * ")
            .trim()
        val match = Regex("^(-?\\d+(?:\\.\\d+)?)\\s*([+*/-])\\s*(-?\\d+(?:\\.\\d+)?)$").find(cleaned)
            ?: return null
        val a = match.groupValues[1].toDoubleOrNull() ?: return null
        val op = match.groupValues[2]
        val b = match.groupValues[3].toDoubleOrNull() ?: return null
        val result = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> if (b == 0.0) return "на ноль делить нельзя" else a / b
            else -> return null
        }
        return DecimalFormat("0.########").format(result)
    }
}
