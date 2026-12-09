package com.example.coloros17ime.core.engine

/**
 * Pure-Kotlin T9 3x4 Keypad Engine for compact 1-hand Vietnamese & English typing.
 * Maps digit sequences (e.g. "226" -> "cảm", "bạn", "cầm"; "54664" -> "không")
 * against DictionaryManager's accent-free index.
 */
object T9InputEngine {

    val padLetters = mapOf(
        '2' to "abc",
        '3' to "def",
        '4' to "ghi",
        '5' to "jkl",
        '6' to "mno",
        '7' to "pqrs",
        '8' to "tuv",
        '9' to "wxyz"
    )

    private val charToDigit = HashMap<Char, Char>(32).apply {
        padLetters.forEach { (digit, chars) ->
            chars.forEach { ch -> this[ch] = digit }
        }
    }

    fun wordToDigits(plainWord: String): String {
        val sb = StringBuilder(plainWord.length)
        for (ch in plainWord.lowercase()) {
            val d = charToDigit[ch] ?: return ""
            sb.append(d)
        }
        return sb.toString()
    }

    fun predictFromDigits(
        digits: String,
        candidatesPlainToWords: Map<String, List<String>>,
        limit: Int = 5
    ): List<String> {
        if (digits.isEmpty() || digits.any { it !in '2'..'9' }) return emptyList()

        val exact = LinkedHashSet<String>()
        val prefix = LinkedHashSet<String>()

        for ((plain, words) in candidatesPlainToWords) {
            if (plain.length < digits.length) continue
            val mapped = wordToDigits(plain)
            if (mapped == digits) {
                words.forEach { exact.add(it) }
            } else if (mapped.startsWith(digits) && prefix.size < limit * 2) {
                words.firstOrNull()?.let { prefix.add(it) }
            }
        }

        val combined = LinkedHashSet<String>()
        combined.addAll(exact)
        combined.addAll(prefix)

        if (combined.isEmpty()) {
            // Multi-tap fallback: produce first letter of each pressed pad
            val fallback = digits.mapNotNull { padLetters[it]?.firstOrNull() }.joinToString("")
            if (fallback.isNotEmpty()) combined.add(fallback)
        }
        return combined.take(limit)
    }
}
