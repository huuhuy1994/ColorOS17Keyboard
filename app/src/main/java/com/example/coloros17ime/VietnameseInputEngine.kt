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

        // 1. Stroke 'đ' (Telex: d -> đ on previous d/đ; VNI: 9 -> đ on previous d/đ)
        val isStrokeTrigger = (mode == Mode.TELEX && lowerChar == 'd') || (mode == Mode.VNI && lowerChar == '9')
        if (isStrokeTrigger) {
            if (lastLower == 'd') {
                chars[lastIdx] = applyToneToBase('đ', 0, lastChar.isUpperCase())
                return chars.joinToString("")
            }
            if (lastLower == 'đ') {
                chars[lastIdx] = applyToneToBase('d', 0, lastChar.isUpperCase())
                return chars.joinToString("") + inputChar
            }
        }

        // 2. Adjacent vowel modifier (aa->â, aw->ă, ee->ê, oo->ô, ow->ơ, uw->ư in Telex; 6/7/8 in VNI)
        val modifier = applyAdjacentVowelModifier(lastLower, lowerChar, mode)
        if (modifier != null) {
            val toneIdx = getToneIndex(lastLower)
            chars[lastIdx] = applyToneToBase(modifier, toneIdx, lastChar.isUpperCase())
            return chars.joinToString("")
        }

        val revertedBase = revertAdjacentVowelModifier(lastLower, lowerChar, mode)
        if (revertedBase != null) {
            val toneIdx = getToneIndex(lastLower)
            chars[lastIdx] = applyToneToBase(revertedBase, toneIdx, lastChar.isUpperCase())
            return chars.joinToString("") + inputChar
        }

        // 3. Compound 'w' (Telex) / '7' (VNI) for 'ươ', 'ư', 'ơ', 'ă'
        val isCompoundHorn = (mode == Mode.TELEX && lowerChar == 'w') || (mode == Mode.VNI && lowerChar == '7')
        if (isCompoundHorn) {
            val vowelIndices = findAllVowelIndices(chars)
            if (vowelIndices.isNotEmpty()) {
                for (i in 0 until vowelIndices.size - 1) {
                    val i1 = vowelIndices[i]
                    val i2 = vowelIndices[i + 1]
                    val b1 = getBaseVowel(chars[i1].lowercaseChar())
                    val b2 = getBaseVowel(chars[i2].lowercaseChar())
                    if ((b1 == 'u' || b1 == 'ư') && (b2 == 'o' || b2 == 'ơ')) {
                        val t1 = getToneIndex(chars[i1].lowercaseChar())
                        val t2 = getToneIndex(chars[i2].lowercaseChar())
                        val tone = if (t2 != 0) t2 else t1
                        chars[i1] = applyToneToBase('ư', 0, chars[i1].isUpperCase())
                        chars[i2] = applyToneToBase('ơ', tone, chars[i2].isUpperCase())
                        return chars.joinToString("")
                    }
                }
                val targetIdx = vowelIndices.last()
                val b = getBaseVowel(chars[targetIdx].lowercaseChar())
                val tone = getToneIndex(chars[targetIdx].lowercaseChar())
                when (b) {
                    'u' -> {
                        chars[targetIdx] = applyToneToBase('ư', tone, chars[targetIdx].isUpperCase())
                        return chars.joinToString("")
                    }
                    'o' -> {
                        chars[targetIdx] = applyToneToBase('ơ', tone, chars[targetIdx].isUpperCase())
                        return chars.joinToString("")
                    }
                    'a' -> {
                        chars[targetIdx] = applyToneToBase('ă', tone, chars[targetIdx].isUpperCase())
                        return chars.joinToString("")
                    }
                }
            }
        }

        // 4. Tone marks (s, f, r, x, j in Telex; 1..5 in VNI)
        val toneIndex = if (mode == Mode.TELEX) telexTones[lowerChar] else vniTones[lowerChar]
        if (toneIndex != null) {
            val targetIdx = findToneTargetIndex(chars)
            if (targetIdx != -1) {
                val targetChar = chars[targetIdx]
                val targetLower = targetChar.lowercaseChar()
                val base = getBaseVowel(targetLower)
                val existingTone = getToneIndex(targetLower)
                if (base != null && vowels.containsKey(base)) {
                    if (existingTone == toneIndex) {
                        chars[targetIdx] = applyToneToBase(base, 0, targetChar.isUpperCase())
                        return chars.joinToString("") + inputChar
                    } else {
                        for (idx in chars.indices) {
                            if (idx != targetIdx) {
                                val otherBase = getBaseVowel(chars[idx].lowercaseChar())
                                val otherTone = getToneIndex(chars[idx].lowercaseChar())
                                if (otherBase != null && otherTone != 0) {
                                    chars[idx] = applyToneToBase(otherBase, 0, chars[idx].isUpperCase())
                                }
                            }
                        }
                        chars[targetIdx] = applyToneToBase(base, toneIndex, targetChar.isUpperCase())
                        return chars.joinToString("")
                    }
                }
            }
        }

        // 5. Clear tone (z in Telex, 0 in VNI)
        val isClearTone = (mode == Mode.TELEX && lowerChar == 'z') || (mode == Mode.VNI && lowerChar == '0')
        if (isClearTone) {
            var changed = false
            for (i in chars.indices) {
                val base = getBaseVowel(chars[i].lowercaseChar())
                if (base != null && getToneIndex(chars[i].lowercaseChar()) != 0) {
                    chars[i] = applyToneToBase(base, 0, chars[i].isUpperCase())
                    changed = true
                }
            }
            if (changed) return chars.joinToString("")
        }

        return currentWord + inputChar
    }

    private fun applyToneToBase(base: Char, toneIndex: Int, isUpper: Boolean): Char {
        val c = vowels[base]?.get(toneIndex.coerceIn(0, 5)) ?: base
        return if (isUpper) c.uppercaseChar() else c
    }

    private fun applyAdjacentVowelModifier(prev: Char, curr: Char, mode: Mode): Char? {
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

    private fun revertAdjacentVowelModifier(prev: Char, curr: Char, mode: Mode): Char? {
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

    private fun findAllVowelIndices(chars: List<Char>): List<Int> {
        val list = mutableListOf<Int>()
        for (i in chars.indices) {
            if (getBaseVowel(chars[i].lowercaseChar()) != null) {
                list.add(i)
            }
        }
        return list
    }

    private fun findToneTargetIndex(chars: List<Char>): Int {
        val vIdx = findAllVowelIndices(chars)
        if (vIdx.isEmpty()) return -1

        for (i in vIdx.reversed()) {
            val b = getBaseVowel(chars[i].lowercaseChar())
            if (b in listOf('â', 'ă', 'ê', 'ô', 'ơ', 'ư')) return i
        }

        if (vIdx.size >= 2) {
            val i1 = vIdx[vIdx.size - 2]
            val i2 = vIdx[vIdx.size - 1]
            val b1 = getBaseVowel(chars[i1].lowercaseChar())
            val b2 = getBaseVowel(chars[i2].lowercaseChar())
            val hasTrailingConsonant = (i2 < chars.lastIndex)
            if (b1 in listOf('o', 'u') && b2 in listOf('a', 'e', 'y')) {
                return if (hasTrailingConsonant) i2 else i1
            }
        }

        return vIdx.last()
    }
}
