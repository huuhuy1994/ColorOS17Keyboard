package com.example.coloros17ime.core.engine

import java.util.Locale

/**
 * Cycles highlighted text through: lowercase -> Title Case -> UPPERCASE -> lowercase.
 * Works cleanly with Vietnamese diacritics (đ/Đ, ư/Ư, ă/Ă, etc.).
 */
object SmartTextTransformer {
    private val viLocale = Locale.forLanguageTag("vi-VN")

    fun cycleCase(selected: String): String {
        if (selected.isBlank()) return selected
        val lower = selected.lowercase(viLocale)
        val upper = selected.uppercase(viLocale)
        val title = toTitleCase(lower)

        return when (selected) {
            lower -> if (title != lower) title else upper
            title -> if (upper != title) upper else lower
            upper -> lower
            else -> title
        }
    }

    private fun toTitleCase(input: String): String {
        val sb = StringBuilder(input.length)
        var capNext = true
        for (ch in input) {
            if (capNext && ch.isLetter()) {
                sb.append(ch.toString().uppercase(viLocale))
                capNext = false
            } else {
                sb.append(ch)
                if (ch.isWhitespace() || ch in setOf('-', '/', '(', '[')) {
                    capNext = true
                }
            }
        }
        return sb.toString()
    }
}
