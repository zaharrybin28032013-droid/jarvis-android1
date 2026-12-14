package com.jarvis.assistant

/** Removes model-only reasoning markers and markup before text reaches Android TTS. */
object SpeechText {
    fun clean(input: String): String {
        var text = input
        // Qwen3 may return private reasoning inside a <think> block.
        text = Regex("(?is)<think>.*?(?:</think>|$)").replace(text, " ")
        // Remove model/control tokens such as <|im_start|> and <|im_end|>.
        text = Regex("(?s)<\\|[^>]*\\|>").replace(text, " ")
        // Remove remaining XML/HTML-like tags, including stray think markers.
        text = Regex("(?is)</?[a-z][a-z0-9:_-]*(?:\\s+[^<>]*?)?\\s*/?>").replace(text, " ")
        // Avoid speaking markdown/code decoration.
        text = text.replace(Regex("(?m)^\\s*```.*$"), " ")
            .replace("**", "")
            .replace("__", "")
            .replace("~~", "")
            .replace(Regex("\\[([^]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("[<>]"), " ")
            .replace(Regex("[ \\t\\r\\n]+"), " ")
            .trim()
        return text
    }
}
