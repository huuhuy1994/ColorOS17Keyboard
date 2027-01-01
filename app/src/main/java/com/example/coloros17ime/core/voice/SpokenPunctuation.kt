package com.example.coloros17ime.core.voice

/** Đổi dấu câu đọc thành lời ("dấu phẩy", "chấm hỏi", "xuống dòng") thành dấu thật. */
object SpokenPunctuation {
    private val rules = listOf(
        "dấu chấm hỏi|chấm hỏi|dấu hỏi" to "?",
        "dấu chấm than|chấm than|dấu chấm cảm|chấm cảm" to "!",
        "dấu chấm phẩy|chấm phẩy" to ";",
        "dấu hai chấm" to ":",
        "dấu ba chấm|ba chấm" to "…",
        "dấu phẩy|phẩy" to ",",
        "dấu chấm" to "."
    ).map { (words, mark) -> Regex("(?<!\\p{L})(?:$words)(?!\\p{L})", RegexOption.IGNORE_CASE) to mark }

    private val newLine = Regex("\\s*(?<!\\p{L})xuống dòng(?!\\p{L})\\s*", RegexOption.IGNORE_CASE)
    private val lastStop = Regex("\\s+chấm$", RegexOption.IGNORE_CASE)
    private val spaceBefore = Regex("\\s+([,.;:?!…])")
    private val afterStop = Regex("([.?!…]\\s+|\\n)(\\p{Ll})")

    fun apply(text: String): String {
        var out = lastStop.replace(text.trim(), ".")
        for ((words, mark) in rules) out = words.replace(out, mark)
        out = newLine.replace(out, "\n")
        if (out == text.trim()) return text
        out = spaceBefore.replace(out, "$1")
        return afterStop.replace(out) { it.groupValues[1] + it.groupValues[2].uppercase() }
    }
}
