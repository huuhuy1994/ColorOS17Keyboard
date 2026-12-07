package com.example.coloros17ime

object VietnameseInputEngine {
    enum class Mode { TELEX, VNI }

    private val vowels = mapOf(
        'a' to charArrayOf('a', 'á', 'à', 'ả', 'ã', 'ạ'),
        'ă' to charArrayOf('ă', 'ắ', 'ằ', 'ẳ', 'ẵ', 'ặ'),
        'â' to charArrayOf('â', 'ấ', 'ầ', 'ẩ', 'ẫ', 'ậ'),
        'e' to charArrayOf('e', 'é', 'è', 'ẻ', 'ẽ', 'ẹ'),
        'ê' to charArrayOf('ê', 'ế', 'ề', 'ể', 'ễ', 'ệ'),
        'i' to charArrayOf('i', 'í', 'ì', 'ỉ', 'ĩ', 'ị'),
        'o' to charArrayOf('o', 'ó', 'ò', 'ỏ', 'õ', 'ọ'),
        'ô' to charArrayOf('ô', 'ố', 'ồ', 'ổ', 'ỗ', 'ộ'),
        'ơ' to charArrayOf('ơ', 'ớ', 'ờ', 'ở', 'ỡ', 'ợ'),
        'u' to charArrayOf('u', 'ú', 'ù', 'ủ', 'ũ', 'ụ'),
        'ư' to charArrayOf('ư', 'ứ', 'ừ', 'ử', 'ữ', 'ự'),
        'y' to charArrayOf('y', 'ý', 'ỳ', 'ỷ', 'ỹ', 'ỵ')
    )

    private val telexTones = mapOf('s' to 1, 'f' to 2, 'r' to 3, 'x' to 4, 'j' to 5)
    private val vniTones = mapOf('1' to 1, '2' to 2, '3' to 3, '4' to 4, '5' to 5)

    fun processWord(currentWord: String, inputChar: Char, mode: Mode): String {
        if (currentWord.isEmpty()) return inputChar.toString()
        val lowerChar = inputChar.lowercaseChar()
        val chars = currentWord.toMutableList()
        val lastIdx = chars.lastIndex
        val lastChar = chars[lastIdx]
        val lastLower = lastChar.lowercaseChar()

        val isStrokeTrigger = (mode == Mode.TELEX && lowerChar == 'd') || (mode == Mode.VNI && lowerChar == '9')
        if (isStrokeTrigger) {
            if (lastLower == 'd') {
                chars[lastIdx] = if (lastChar.isUpperCase()) 'Đ' else 'đ'
                return chars.joinToString("")
            }
            if (lastLower == 'đ') {
                chars[lastIdx] = if (lastChar.isUpperCase()) 'D' else 'd'
                return chars.joinToString("") + inputChar
            }
        }

        val modifier = applyVowelModifier(lastLower, lowerChar, mode)
        if (modifier != null) {
            val toneIdx = getToneIndex(lastLower)
            val newChar = vowels[modifier]?.get(toneIdx) ?: modifier
            chars[lastIdx] = if (lastChar.isUpperCase()) newChar.uppercaseChar() else newChar
            return chars.joinToString("")
        }

        val revertedBase = revertVowelModifier(lastLower, lowerChar, mode)
        if (revertedBase != null) {
            val toneIdx = getToneIndex(lastLower)
            val restored = vowels[revertedBase]?.get(toneIdx) ?: revertedBase
            chars[lastIdx] = if (lastChar.isUpperCase()) restored.uppercaseChar() else restored
            return chars.joinToString("") + inputChar
        }

        val toneIndex = if (mode == Mode.TELEX) telexTones[lowerChar] else vniTones[lowerChar]
        if (toneIndex != null) {
            val targetIdx = findVowelIndex(chars)
            if (targetIdx != -1) {
                val targetChar = chars[targetIdx]
                val targetLower = targetChar.lowercaseChar()
                val base = getBaseVowel(targetLower)
                val existingTone = getToneIndex(targetLower)
                if (base != null && vowels.containsKey(base)) {
                    if (existingTone == toneIndex) {
                        chars[targetIdx] = if (targetChar.isUpperCase()) base.uppercaseChar() else base
                        return chars.joinToString("") + inputChar
                    } else {
                        val newChar = vowels[base]!![toneIndex]
                        chars[targetIdx] = if (targetChar.isUpperCase()) newChar.uppercaseChar() else newChar
                        return chars.joinToString("")
                    }
                }
            }
        }

        val isRemoveTone = (mode == Mode.TELEX && lowerChar == 'z') || (mode == Mode.VNI && lowerChar == '0')
        if (isRemoveTone) {
            val targetIdx = findVowelIndex(chars)
            if (targetIdx != -1) {
                val targetChar = chars[targetIdx]
                val base = getBaseVowel(targetChar.lowercaseChar())
                if (base != null && targetChar.lowercaseChar() != base) {
                    chars[targetIdx] = if (targetChar.isUpperCase()) base.uppercaseChar() else base
                    return chars.joinToString("")
                }
            }
        }

        return currentWord + inputChar
    }

    private fun applyVowelModifier(prev: Char, curr: Char, mode: Mode): Char? {
        val base = getBaseVowel(prev) ?: prev
        return if (mode == Mode.TELEX) {
            when {
                base == 'a' && curr == 'a' -> 'â'
                base == 'a' && curr == 'w' -> 'ă'
                base == 'e' && curr == 'e' -> 'ê'
                base == 'o' && curr == 'o' -> 'ô'
                base == 'o' && curr == 'w' -> 'ơ'
                base == 'u' && curr == 'w' -> 'ư'
                else -> null
            }
        } else {
            when {
                base == 'a' && curr == '6' -> 'â'
                base == 'a' && curr == '8' -> 'ă'
                base == 'e' && curr == '6' -> 'ê'
                base == 'o' && curr == '6' -> 'ô'
                base == 'o' && curr == '7' -> 'ơ'
                base == 'u' && curr == '7' -> 'ư'
                else -> null
            }
        }
    }

    private fun revertVowelModifier(prev: Char, curr: Char, mode: Mode): Char? {
        val base = getBaseVowel(prev) ?: prev
        return if (mode == Mode.TELEX) {
            when {
                base == 'â' && curr == 'a' -> 'a'
                base == 'ă' && curr == 'w' -> 'a'
                base == 'ê' && curr == 'e' -> 'e'
                base == 'ô' && curr == 'o' -> 'o'
                base == 'ơ' && curr == 'w' -> 'o'
                base == 'ư' && curr == 'w' -> 'u'
                else -> null
            }
        } else {
            when {
                base == 'â' && curr == '6' -> 'a'
                base == 'ă' && curr == '8' -> 'a'
                base == 'ê' && curr == '6' -> 'e'
                base == 'ô' && curr == '6' -> 'o'
                base == 'ơ' && curr == '7' -> 'o'
                base == 'ư' && curr == '7' -> 'u'
                else -> null
            }
        }
    }

    private fun getBaseVowel(c: Char): Char? {
        for ((base, variants) in vowels) {
            if (c in variants) return base
        }
        return null
    }

    private fun getToneIndex(c: Char): Int {
        for ((_, variants) in vowels) {
            val idx = variants.indexOf(c)
            if (idx != -1) return idx
        }
        return 0
    }

    private fun findVowelIndex(chars: List<Char>): Int {
        for (i in chars.indices.reversed()) {
            val base = getBaseVowel(chars[i].lowercaseChar())
            if (base != null && base !in listOf('a', 'e', 'i', 'o', 'u', 'y')) return i
        }
        for (i in chars.indices.reversed()) {
            if (getBaseVowel(chars[i].lowercaseChar()) != null) return i
        }
        return -1
    }
}
