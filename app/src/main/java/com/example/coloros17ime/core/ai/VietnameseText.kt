package com.example.coloros17ime.core.ai

import java.text.Normalizer

/** Accent helpers shared by the offline AI. */
object VietnameseText {
    private val marks = Regex("\\p{M}+")

    fun plain(text: String): String =
        Normalizer.normalize(text.lowercase().replace('đ', 'd'), Normalizer.Form.NFD).replace(marks, "")

    fun nfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

    fun hasAccent(text: String): Boolean = text.any { it == 'đ' || it == 'Đ' || (it.isLetter() && it.code in 0xC0..0x1EF9) }

    private const val VOWELS = "aeoy"
    private val tones = arrayOf("àáảãạ", "èéẻẽẹ", "", "ỳýỷỹỵ")
    private const val O_TONES = "òóỏõọ"
    private const val U_TONES = "ùúủũụ"

    /** hoà -> hòa, khoẻ -> khỏe, thuý -> thúy (the spelling the model was built with). */
    fun oldTone(word: String): String {
        if (word.length < 2) return word
        val last = word.last()
        val head = word[word.length - 2]
        for (i in tones.indices) {
            val t = tones[i].indexOf(last)
            if (t < 0) continue
            val base = VOWELS[i]
            return when {
                head == 'o' && (base == 'a' || base == 'e') -> word.dropLast(2) + O_TONES[t] + base
                head == 'u' && base == 'y' && !(word.length >= 3 && word[word.length - 3] == 'q') ->
                    word.dropLast(2) + U_TONES[t] + base
                else -> word
            }
        }
        return word
    }
}
