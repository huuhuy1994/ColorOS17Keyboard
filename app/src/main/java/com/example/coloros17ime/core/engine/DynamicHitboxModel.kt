package com.example.coloros17ime.core.engine

object DynamicHitboxModel {
    private val vowels = setOf("a", "e", "i", "o", "u", "y")
    private val telexMods = setOf("s", "f", "r", "x", "j", "w", "a", "e", "o", "d")
    private val codas = setOf("n", "g", "m", "p", "t", "c", "h", "i", "u", "o", "y")

    fun predictedNextKeys(composingWord: String, isVietnamese: Boolean): Set<String> {
        if (composingWord.isEmpty()) return emptySet()
        val lower = composingWord.lowercase()
        val last = lower.last()

        val trieNext = DictionaryManager.getValidNextLetters(lower, isVietnamese)
        // Use pure Trie narrowing once prefix has >= 3 chars (high specificity);
        // for short 1-2 char prefixes, merge with phonotactic onset rules so sparse dictionaries never drop valid vowels.
        if (trieNext.isNotEmpty() && lower.length >= 3) {
            return if (isVietnamese && VietnameseInputEngine.getBaseVowel(last) != null) {
                trieNext + telexMods
            } else {
                trieNext
            }
        }

        if (!isVietnamese) {
            return when (last) {
                'q' -> setOf("u")
                't' -> setOf("h", "e", "o", "a", "i", "r")
                's' -> setOf("h", "t", "e", "a", "o", "i", "u", "c", "p")
                'c' -> setOf("h", "o", "a", "e", "i", "r", "l")
                else -> emptySet()
            }
        }

        if (lower.endsWith("ng") || lower.endsWith("nh") || lower.endsWith("ch") ||
            lower.endsWith("th") || lower.endsWith("tr") || lower.endsWith("kh") ||
            lower.endsWith("ph") || lower.endsWith("gh")
        ) {
            return if (lower.length <= 3) vowels + telexMods + trieNext else telexMods + trieNext
        }

        if (VietnameseInputEngine.getBaseVowel(last) != null) {
            return codas + telexMods
        }

        return when (last) {
            'q' -> setOf("u")
            'g' -> setOf("i", "h", "a", "o", "u", "e")
            'n' -> setOf("g", "h") + vowels
            'c' -> setOf("h") + vowels
            't' -> setOf("h", "r") + vowels
            'k' -> setOf("h", "e", "i", "y")
            'p' -> setOf("h") + vowels
            'd', 'đ' -> setOf("d") + vowels
            else -> vowels
        }
    }
}
