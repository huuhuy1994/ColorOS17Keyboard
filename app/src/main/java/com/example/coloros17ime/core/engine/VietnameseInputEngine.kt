package com.example.coloros17ime.core.engine

/**
 * Pure-Kotlin Vietnamese typing engine v18.0:
 * - "ua" + w -> "ưa" and "uu" + w -> "ưu" (chuaw -> chưa, nuawx -> nữa, luuw -> lưu).
 * - "ưo" is completed to "ươ" as soon as a coda or i/u follows (dduwocj -> được).
 * - Nucleus whitelist, so English words typed in Telex ("area", "using") are recognised as non-Vietnamese.
 *
 * Kept from v12.0:
 * - Strict phonotactic structure guard BEFORE applying Telex/VNI modifiers:
 *   prevents mangling non-Vietnamese tokens like "coloros17", "screen", "windows", "android", "kotlin".
 * - Clean ASCII guard in Auto-Restore: never inflates manual double-tap undos (fixes "coloorrooss17").
 * - Full Telex / Telex Extended / VNI, free tone & modifier placement, gi-/qu-/uơ->ươ rules,
 *   toggleable New-style (hoà/khoẻ/thuý) & Old-style (hòa/khỏe/thúy) tone rules.
 */
object VietnameseInputEngine {
    enum class Mode { TELEX, VNI }

    data class Config(
        val mode: Mode = Mode.TELEX,
        val newStyleTone: Boolean = true,
        val telexExtended: Boolean = false,
        val autoRestoreEnglish: Boolean = true
    )

    private val vowelTable = mapOf(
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
    private val uoUpgradeCodas = setOf('c', 'm', 'n', 'p', 't', 'i', 'u')
    private val stopCodas = setOf("c", "ch", "p", "t")

    private val baseVowelLookup: Map<Char, Char> = buildMap(72) {
        for ((base, variants) in vowelTable) {
            for (v in variants) put(v, base)
        }
    }
    private val toneIndexLookup: Map<Char, Int> = buildMap(72) {
        for ((_, variants) in vowelTable) {
            for (i in variants.indices) put(variants[i], i)
        }
    }

    private val validVietnameseOnsets = setOf(
        "", "b", "c", "ch", "d", "đ", "g", "gh", "gi", "h", "k", "kh",
        "l", "m", "n", "ng", "ngh", "nh", "p", "ph", "qu", "r", "s",
        "t", "th", "tr", "v", "x"
    )

    private val validVietnameseCodas = setOf(
        "", "c", "ch", "m", "n", "ng", "nh", "p", "t"
    )

    /** Every vowel cluster Vietnamese actually uses, written without tone marks. */
    private val validNuclei = setOf(
        "a", "ă", "â", "e", "ê", "i", "o", "ô", "ơ", "u", "ư", "y",
        "ai", "ao", "au", "ay", "âu", "ây", "eo", "êu", "ia", "iê", "iu",
        "oa", "oă", "oe", "oi", "oo", "ôi", "ơi",
        "ua", "uâ", "uê", "ui", "uô", "uơ", "uy", "ưa", "ưi", "ươ", "ưu", "yê",
        "iêu", "oai", "oao", "oay", "oeo", "uây", "uôi", "uya", "uyê", "uyu", "ươi", "ươu", "yêu"
    )

    /** Clusters that already end in a glide, so no consonant can follow. */
    private val openOnlyNuclei = setOf(
        "ai", "ao", "au", "ay", "âu", "ây", "eo", "êu", "ia", "iu", "oi", "ôi", "ơi", "ua", "ui", "uơ",
        "ưa", "ưi", "ưu", "iêu", "oai", "oao", "oay", "oeo", "uây", "uôi", "uya", "uyu", "ươi", "ươu", "yêu"
    )

    /** Clusters that are unfinished until a consonant follows. */
    private val closedOnlyNuclei = setOf("ă", "â", "iê", "yê", "oă", "uâ", "uô", "ươ", "uyê", "oo")

    /** The same clusters with ă/â/ê/ô/ơ/ư flattened: what may appear while a word is still being typed. */
    private val typingNuclei: Set<String> = validNuclei.mapTo(HashSet()) { flattenVowels(it) } +
        setOf("uou", "uu", "ie", "ye", "ieu", "yeu", "uoi", "uye", "uo", "eu", "uay")

    private fun flattenVowels(nucleus: String): String = buildString(nucleus.length) {
        for (c in nucleus) append(
            when (c) {
                'ă', 'â' -> 'a'
                'ê' -> 'e'
                'ô', 'ơ' -> 'o'
                'ư' -> 'u'
                else -> c
            }
        )
    }

    private val commonEnglishWords = setOf(
        "screen", "windows", "window", "server", "coffee", "software", "hardware", "password",
        "update", "upgrade", "android", "kotlin", "google", "github", "coloros", "liquid",
        "glass", "keyboard", "build", "debug", "release", "email", "gmail", "phone", "office",
        "browser", "driver", "design", "system", "version", "import", "export", "buffer",
        "render", "shader", "canvas", "layout", "thread", "stream", "string", "status",
        "config", "folder", "upload", "download", "network", "youtube", "facebook", "shopee",
        "tiktok", "chrome", "apple", "iphone", "samsung", "xiaomi", "oppo", "oneplus",
        "project", "feature", "search", "setting", "settings", "account", "message", "profile",
        "service", "support", "review", "scroll", "switch", "script", "source", "target",
        "cursor", "format", "backup", "restore", "delete", "select", "insert", "return",
        "public", "private", "object", "number", "letter", "symbol", "button", "dialog",
        "widget", "border", "shadow", "radius", "corner", "height", "opacity", "haptic",
        "slider", "toggle", "filter", "picker", "viewer", "editor", "reader", "writer",
        "worker", "helper", "runner", "tester", "master", "branch", "commit", "merged",
        "forest", "flower", "friend", "family", "school", "market", "street", "bridge",
        "doctor", "lawyer", "player", "singer", "winner", "dinner", "summer", "winter",
        "spring", "autumn", "monday", "friday", "sunday", "august", "please", "thanks",
        "better", "before", "after", "always", "never", "under", "water", "power", "paper",
        "music", "movie", "video", "photo", "image", "audio", "voice", "sound", "world",
        "hello", "sorry", "happy", "great", "super", "smart", "clear", "clean", "fresh",
        "sweet", "green", "white", "black", "light", "night", "right", "first", "third",
        "short", "start", "press", "enter", "space", "shift", "paste", "share", "store",
        "order", "check", "click", "touch", "swipe", "track", "style", "theme", "color",
        "model", "pixel", "frame", "speed", "error", "issue", "crash", "patch", "draft",
        "notes", "board", "panel", "strip", "frost", "frosted", "blur", "micro", "gemini"
    )

    fun processWord(currentWord: String, inputChar: Char, config: Config = Config()): String {
        val lower = inputChar.lowercaseChar()

        if (config.mode == Mode.TELEX && config.telexExtended) {
            if (inputChar == '[') return currentWord + "ơ"
            if (inputChar == ']') return currentWord + "ư"
            if (inputChar == '{') return currentWord + "Ơ"
            if (inputChar == '}') return currentWord + "Ư"
        }

        if (currentWord.isEmpty()) {
            if (config.mode == Mode.TELEX && config.telexExtended && lower == 'w') {
                return if (inputChar.isUpperCase()) "Ư" else "ư"
            }
            return inputChar.toString()
        }

        if (currentWord.length >= 12 || currentWord.any { !it.isLetter() }) {
            return currentWord + inputChar
        }

        // CRITICAL PHONOTACTIC GUARD:
        // Never apply Telex/VNI modifiers once the syllable already breaks Vietnamese structure
        // (e.g., "col" has illegal coda 'l', "scr" has illegal onset "scr", "colo" has 2 vowel groups).
        if (!isValidVietnameseStructureSoFar(currentWord)) {
            return currentWord + inputChar
        }

        val chars = currentWord.toMutableList()

        // Extended Telex: w right after an initial consonant types ư (tw -> tư, nhw -> như)
        if (config.mode == Mode.TELEX && config.telexExtended && lower == 'w' &&
            chars.none { getBaseVowel(it.lowercaseChar()) != null }
        ) {
            return currentWord + if (inputChar.isUpperCase()) 'Ư' else 'ư'
        }

        // 1. Stroke 'đ' (Telex: d -> đ at initial or adjacent d; VNI: 9)
        val isStrokeKey = (config.mode == Mode.TELEX && lower == 'd') ||
            (config.mode == Mode.VNI && lower == '9')
        if (isStrokeKey) {
            val dIdx = findInitialDIndex(chars)
            if (dIdx != -1) {
                val c = chars[dIdx]
                return if (c.lowercaseChar() == 'd') {
                    chars[dIdx] = if (c.isUpperCase()) 'Đ' else 'đ'
                    chars.joinToString("")
                } else {
                    chars[dIdx] = if (c.isUpperCase()) 'D' else 'd'
                    chars.joinToString("") + inputChar
                }
            }
        }

        // 2. Circumflex modifiers (aa->â, ee->ê, oo->ô; VNI 6)
        val circumflexResult = tryCircumflex(chars, inputChar, lower, config)
        if (circumflexResult != null) return circumflexResult

        // 3. Horn & Breve modifiers (w in Telex; 7/8 in VNI)
        val hornBreveResult = tryHornOrBreve(chars, inputChar, lower, config)
        if (hornBreveResult != null) return hornBreveResult

        // 4. Tone marks (s, f, r, x, j in Telex; 1..5 in VNI)
        val toneIndex = if (config.mode == Mode.TELEX) telexTones[lower] else vniTones[lower]
        if (toneIndex != null) {
            val toneResult = tryApplyTone(chars, inputChar, toneIndex, config.newStyleTone)
            if (toneResult != null) return toneResult
        }

        // 5. Clear tone (z in Telex, 0 in VNI)
        val isClearTone = (config.mode == Mode.TELEX && lower == 'z') ||
            (config.mode == Mode.VNI && lower == '0')
        if (isClearTone) {
            var cleared = false
            for (i in chars.indices) {
                val base = getBaseVowel(chars[i].lowercaseChar())
                if (base != null && getToneIndex(chars[i].lowercaseChar()) != 0) {
                    chars[i] = applyTone(base, 0, chars[i].isUpperCase())
                    cleared = true
                }
            }
            if (cleared) return chars.joinToString("")
        }

        // 6. Normal char append + smart uơ->ươ upgrade & tone rebalance
        chars.add(inputChar)
        upgradeUoIfCodaAdded(chars, lower)
        rebalanceExistingTone(chars, config.newStyleTone)
        return chars.joinToString("")
    }

    /**
     * Auto-restores clean English ASCII if Telex accidentally transformed an English word
     * (e.g. "google" -> "gôgle", "server" -> "sẻver", "coffee" -> "cofee", "password" -> "pasword").
     * NEVER overwrites an already-clean ASCII word with an inflated double-tap-undo raw sequence!
     */
    fun autoRestoreIfInvalidVietnamese(
        composedWord: String,
        rawSequence: String,
        config: Config
    ): String? {
        if (!config.autoRestoreEnglish || config.mode != Mode.TELEX) return null
        if (composedWord == rawSequence) return null
        if (rawSequence.length < 2) return null

        val rawLower = rawSequence.lowercase()
        val rawIsEnglish = rawLower in commonEnglishWords || DictionaryManager.isKnownEnglishWord(rawLower)
        val hasDiacritics = composedWord.any { it.code > 127 }
        if (!hasDiacritics) {
            // A double tap that only lost a letter ("less" -> "les", "different" -> "diferent").
            // A deliberate undo that already reads as a word ("off" -> "of", "carrd" -> "card") is kept.
            val composedLower = composedWord.lowercase()
            return if (rawLower in commonEnglishWords || (rawIsEnglish &&
                    !DictionaryManager.isKnownEnglishWord(composedLower) &&
                    !DictionaryManager.isKnownVietnameseSyllable(composedLower))
            ) rawSequence else null
        }

        if (!isValidVietnameseSyllable(composedWord)) {
            // "đuo" is not a syllable yet but may still become "được": leave it as typed
            val unfinished = isValidVietnameseStructureSoFar(composedWord)
            return if (unfinished && !rawIsEnglish) null else rawSequence
        }
        return if (rawIsEnglish && prefersEnglish(rawLower, composedWord)) rawSequence else null
    }

    /**
     * "theme" is English but is also how "thêm" is typed, so the two readings are compared by how
     * common they are. Vietnamese wins unless its reading is rare and the English word is far more frequent.
     */
    private fun prefersEnglish(rawLower: String, composedWord: String): Boolean {
        val vi = DictionaryManager.vietnameseFrequency(composedWord)
        if (vi <= 1f) return true
        val en = DictionaryManager.englishFrequency(rawLower).takeIf { it > 0f } ?: 4.5f
        val gap = en - vi
        return (vi <= 3.6f && gap >= 1.9f) || gap >= 3.2f
    }

    /**
     * Rewrites the tone position of a finished oa/oe/uy syllable to the chosen style
     * (hòa <-> hoà). Every other word is returned untouched.
     */
    fun applyToneStyle(word: String, newStyleTone: Boolean): String {
        if (word.length !in 2..5) return word
        val lower = word.lowercase()
        val b1 = getBaseVowel(lower[lower.length - 2])
        val b2 = getBaseVowel(lower[lower.length - 1])
        val isOpenPair = (b1 == 'o' && (b2 == 'a' || b2 == 'e')) || (b1 == 'u' && b2 == 'y')
        if (!isOpenPair || !isValidVietnameseSyllable(word)) return word
        val chars = word.toMutableList()
        rebalanceExistingTone(chars, newStyleTone)
        return chars.joinToString("")
    }

    /**
     * Checks whether a partial or complete syllable still obeys Vietnamese phonotactics
     * (allows consonant-only prefix like "d", "tr", "ng" before vowels are typed).
     */
    fun isValidVietnameseStructureSoFar(word: String): Boolean {
        if (word.isEmpty() || word.length > 8) return false
        val lower = word.lowercase()
        if (lower.any { it == 'f' || it == 'j' || it == 'w' || it == 'z' }) return false

        val firstVowel = lower.indexOfFirst { getBaseVowel(it) != null }
        if (firstVowel == -1) {
            return lower in validVietnameseOnsets
        }
        return checkSyllable(word, stillTyping = true)
    }

    fun isValidVietnameseSyllable(word: String): Boolean = checkSyllable(word, stillTyping = false)

    private fun checkSyllable(word: String, stillTyping: Boolean): Boolean {
        if (word.isEmpty() || word.length > 8) return false
        val lower = word.lowercase()

        if (lower.any { it == 'f' || it == 'j' || it == 'w' || it == 'z' }) return false

        val firstVowel = lower.indexOfFirst { getBaseVowel(it) != null }
        if (firstVowel == -1) return false

        var nucleusStart = firstVowel
        if (firstVowel == 1) {
            val c0 = lower[0]
            val b1 = getBaseVowel(lower[1])
            val hasNextVowel = lower.length > 2 && getBaseVowel(lower[2]) != null
            if (((c0 == 'q' && b1 == 'u') || (c0 == 'g' && b1 == 'i')) && hasNextVowel) {
                nucleusStart = 2
            }
        }

        var nucleusEnd = nucleusStart
        while (nucleusEnd < lower.length && getBaseVowel(lower[nucleusEnd]) != null) {
            nucleusEnd++
        }

        for (i in nucleusEnd until lower.length) {
            if (getBaseVowel(lower[i]) != null) return false
        }

        val onset = lower.substring(0, nucleusStart)
        val nucleusLen = nucleusEnd - nucleusStart
        val coda = lower.substring(nucleusEnd)

        if (onset !in validVietnameseOnsets) return false
        if (nucleusLen !in 1..3) return false
        val nucleus = buildString(nucleusLen) {
            for (i in nucleusStart until nucleusEnd) append(getBaseVowel(lower[i]) ?: lower[i])
        }
        val nucleusOk = if (stillTyping) flattenVowels(nucleus) in typingNuclei else nucleus in validNuclei
        if (!nucleusOk) return false
        if (!stillTyping) {
            if (coda.isNotEmpty() && nucleus in openOnlyNuclei) return false
            // A lone ă / â is still a letter people type on its own
            if (coda.isEmpty() && nucleus in closedOnlyNuclei && !(onset.isEmpty() && nucleusLen == 1)) return false
        }
        // "k" only closes place names such as Đắk Lắk.
        if (coda !in validVietnameseCodas) {
            val lakCoda = coda == "k" && (nucleus == "ă" || (stillTyping && nucleus == "a"))
            if (!lakCoda) return false
        }

        val firstNuclBase = getBaseVowel(lower[nucleusStart])
        if (onset == "c" && firstNuclBase in setOf('e', 'ê', 'i')) return false
        if ((onset == "gh" || onset == "ngh") && firstNuclBase !in setOf('e', 'ê', 'i')) return false

        if (coda in stopCodas) {
            for (i in nucleusStart until nucleusEnd) {
                val tone = getToneIndex(lower[i])
                if (tone in 2..4) return false
            }
        }

        return true
    }

    private fun findInitialDIndex(chars: List<Char>): Int {
        if (chars.isEmpty()) return -1
        val first = chars[0].lowercaseChar()
        if (first == 'd' || first == 'đ') return 0
        val last = chars.last().lowercaseChar()
        return if (last == 'd' || last == 'đ') chars.lastIndex else -1
    }

    private fun tryCircumflex(
        chars: MutableList<Char>,
        rawChar: Char,
        lower: Char,
        config: Config
    ): String? {
        val targetBases: Set<Char> = when {
            config.mode == Mode.TELEX && lower == 'a' -> setOf('a', 'â')
            config.mode == Mode.TELEX && lower == 'e' -> setOf('e', 'ê')
            config.mode == Mode.TELEX && lower == 'o' -> setOf('o', 'ô')
            config.mode == Mode.VNI && lower == '6' -> setOf('a', 'â', 'e', 'ê', 'o', 'ô')
            else -> return null
        }

        val vIndices = findEffectiveVowelIndices(chars)
        for (idx in vIndices.reversed()) {
            val base = getBaseVowel(chars[idx].lowercaseChar()) ?: continue
            if (base in targetBases) {
                val tone = getToneIndex(chars[idx].lowercaseChar())
                val upper = chars[idx].isUpperCase()
                val toggled = when (base) {
                    'a' -> 'â'
                    'e' -> 'ê'
                    'o' -> 'ô'
                    'â' -> 'a'
                    'ê' -> 'e'
                    'ô' -> 'o'
                    else -> continue
                }
                val isRevert = base in setOf('â', 'ê', 'ô')
                chars[idx] = applyTone(toggled, tone, upper)
                rebalanceExistingTone(chars, config.newStyleTone)
                return if (isRevert) chars.joinToString("") + rawChar else chars.joinToString("")
            }
        }
        return null
    }

    private fun tryHornOrBreve(
        chars: MutableList<Char>,
        rawChar: Char,
        lower: Char,
        config: Config
    ): String? {
        val isTelexW = config.mode == Mode.TELEX && lower == 'w'
        val isVniHorn = config.mode == Mode.VNI && lower == '7'
        val isVniBreve = config.mode == Mode.VNI && lower == '8'
        if (!isTelexW && !isVniHorn && !isVniBreve) return null

        val vIndices = findEffectiveVowelIndices(chars)
        if (vIndices.isEmpty()) return null

        if (isTelexW || isVniHorn) {
            for (k in 0 until vIndices.size - 1) {
                val i1 = vIndices[k]
                val i2 = vIndices[k + 1]
                if (i2 != i1 + 1) continue
                val b1 = getBaseVowel(chars[i1].lowercaseChar())
                val b2 = getBaseVowel(chars[i2].lowercaseChar())
                if (b1 in setOf('u', 'ư') && b2 in setOf('o', 'ơ')) {
                    val existingTone = extractAndClearAllTones(chars)
                    if (b1 == 'ư' && b2 == 'ơ') {
                        chars[i1] = applyTone('u', 0, chars[i1].isUpperCase())
                        chars[i2] = applyTone('o', 0, chars[i2].isUpperCase())
                        placeTone(chars, existingTone, config.newStyleTone)
                        return chars.joinToString("") + rawChar
                    }
                    val hasTrailingChar = i2 < chars.lastIndex
                    val keepUPlain = !hasTrailingChar && isPlainUoPrefix(chars, i1)
                    chars[i1] = applyTone(if (keepUPlain) 'u' else 'ư', 0, chars[i1].isUpperCase())
                    chars[i2] = applyTone('ơ', 0, chars[i2].isUpperCase())
                    placeTone(chars, existingTone, config.newStyleTone)
                    return chars.joinToString("")
                }
            }
        }

        // "ua" -> "ưa" (chuaw -> chưa) and "uu" -> "ưu" (luuw -> lưu): the horn belongs to the first u.
        // "qu" never gets here because its u is not part of the vowel list, so "quaw" still gives "quă".
        if ((isTelexW || isVniHorn) && vIndices.size == 2 && vIndices[1] == vIndices[0] + 1 && vIndices[1] == chars.lastIndex) {
            val i1 = vIndices[0]
            val b1 = getBaseVowel(chars[i1].lowercaseChar())
            val b2 = getBaseVowel(chars[vIndices[1]].lowercaseChar())
            if ((b1 == 'u' || b1 == 'ư') && (b2 == 'a' || b2 == 'u')) {
                val tone = extractAndClearAllTones(chars)
                val undo = b1 == 'ư'
                chars[i1] = applyTone(if (undo) 'u' else 'ư', 0, chars[i1].isUpperCase())
                placeTone(chars, tone, config.newStyleTone)
                return if (undo) chars.joinToString("") + rawChar else chars.joinToString("")
            }
        }

        for (idx in vIndices.reversed()) {
            val base = getBaseVowel(chars[idx].lowercaseChar()) ?: continue
            val tone = getToneIndex(chars[idx].lowercaseChar())
            val upper = chars[idx].isUpperCase()
            val mapped: Pair<Char, Boolean>? = when {
                (isTelexW || isVniHorn) && base == 'u' -> 'ư' to false
                (isTelexW || isVniHorn) && base == 'ư' -> 'u' to true
                (isTelexW || isVniHorn) && base == 'o' -> 'ơ' to false
                (isTelexW || isVniHorn) && base == 'ơ' -> 'o' to true
                (isTelexW || isVniBreve) && base == 'a' -> 'ă' to false
                (isTelexW || isVniBreve) && base == 'ă' -> 'a' to true
                else -> null
            }
            if (mapped != null) {
                chars[idx] = applyTone(mapped.first, tone, upper)
                rebalanceExistingTone(chars, config.newStyleTone)
                return if (mapped.second) chars.joinToString("") + rawChar else chars.joinToString("")
            }
        }
        return null
    }

    private fun tryApplyTone(
        chars: MutableList<Char>,
        rawChar: Char,
        toneIndex: Int,
        newStyleTone: Boolean
    ): String? {
        val targetIdx = findToneTargetIndex(chars, newStyleTone)
        if (targetIdx == -1) return null

        if (toneIndex in 2..4) {
            val lowerWord = chars.joinToString("").lowercase()
            val lastVowelIdx = lowerWord.indexOfLast { getBaseVowel(it) != null }
            if (lastVowelIdx in 0 until lowerWord.lastIndex) {
                val coda = lowerWord.substring(lastVowelIdx + 1)
                if (coda in stopCodas) return null
            }
        }

        val existingTone = findExistingTone(chars)
        val clearAll = extractAndClearAllTones(chars)
        if (existingTone == toneIndex && clearAll == toneIndex) {
            return chars.joinToString("") + rawChar
        }

        val targetBase = getBaseVowel(chars[targetIdx].lowercaseChar()) ?: return null
        chars[targetIdx] = applyTone(targetBase, toneIndex, chars[targetIdx].isUpperCase())
        return chars.joinToString("")
    }

    private fun isPlainUoPrefix(chars: List<Char>, uIdx: Int): Boolean {
        val prefix = chars.subList(0, uIdx).joinToString("") { it.lowercaseChar().toString() }
        return prefix in setOf("h", "q", "th")
    }

    private fun upgradeUoIfCodaAdded(chars: MutableList<Char>, addedLower: Char) {
        if (addedLower !in uoUpgradeCodas) return
        for (i in 0 until chars.size - 2) {
            val b1 = getBaseVowel(chars[i].lowercaseChar())
            val b2 = getBaseVowel(chars[i + 1].lowercaseChar())
            if (b1 == 'u' && b2 == 'ơ') {
                chars[i] = applyTone('ư', getToneIndex(chars[i].lowercaseChar()), chars[i].isUpperCase())
            } else if (b1 == 'ư' && b2 == 'o') {
                // "ưo" never ends a Vietnamese vowel cluster: dduwoc -> đươc, nguwoi -> ngươi
                chars[i + 1] = applyTone('ơ', getToneIndex(chars[i + 1].lowercaseChar()), chars[i + 1].isUpperCase())
            }
        }
    }

    private fun rebalanceExistingTone(chars: MutableList<Char>, newStyleTone: Boolean) {
        val tone = findExistingTone(chars)
        if (tone == 0) return
        extractAndClearAllTones(chars)
        placeTone(chars, tone, newStyleTone)
    }

    private fun placeTone(chars: MutableList<Char>, tone: Int, newStyleTone: Boolean) {
        if (tone == 0) return
        val targetIdx = findToneTargetIndex(chars, newStyleTone)
        if (targetIdx == -1) return
        val base = getBaseVowel(chars[targetIdx].lowercaseChar()) ?: return
        chars[targetIdx] = applyTone(base, tone, chars[targetIdx].isUpperCase())
    }

    private fun findExistingTone(chars: List<Char>): Int {
        for (c in chars) {
            val t = getToneIndex(c.lowercaseChar())
            if (t != 0) return t
        }
        return 0
    }

    private fun extractAndClearAllTones(chars: MutableList<Char>): Int {
        var found = 0
        for (i in chars.indices) {
            val lower = chars[i].lowercaseChar()
            val t = getToneIndex(lower)
            if (t != 0) {
                found = t
                val base = getBaseVowel(lower)
                if (base != null) {
                    chars[i] = applyTone(base, 0, chars[i].isUpperCase())
                }
            }
        }
        return found
    }

    private fun findEffectiveVowelIndices(chars: List<Char>): List<Int> {
        val all = mutableListOf<Int>()
        for (i in chars.indices) {
            if (getBaseVowel(chars[i].lowercaseChar()) != null) all.add(i)
        }
        if (all.size <= 1) return all

        val firstIdx = all[0]
        if (firstIdx == 1) {
            val prev = chars[0].lowercaseChar()
            val firstVowel = getBaseVowel(chars[1].lowercaseChar())
            if ((prev == 'q' && firstVowel == 'u') || (prev == 'g' && firstVowel == 'i')) {
                all.removeAt(0)
            }
        }
        return all
    }

    private fun findToneTargetIndex(chars: List<Char>, newStyleTone: Boolean): Int {
        val vIdx = findEffectiveVowelIndices(chars)
        if (vIdx.isEmpty()) return -1
        if (vIdx.size == 1) return vIdx[0]

        for (idx in vIdx.reversed()) {
            val b = getBaseVowel(chars[idx].lowercaseChar())
            if (b in setOf('â', 'ă', 'ê', 'ô', 'ơ', 'ư')) return idx
        }

        if (vIdx.size >= 3) return vIdx[1]

        val i1 = vIdx[0]
        val i2 = vIdx[1]
        val b1 = getBaseVowel(chars[i1].lowercaseChar())
        val b2 = getBaseVowel(chars[i2].lowercaseChar())
        val hasTrailingConsonant = i2 < chars.lastIndex

        if (hasTrailingConsonant) return i2

        val isOaOeUy = (b1 == 'o' && (b2 == 'a' || b2 == 'e')) || (b1 == 'u' && b2 == 'y')
        return if (isOaOeUy) {
            if (newStyleTone) i2 else i1
        } else {
            i1
        }
    }

    private fun applyTone(base: Char, toneIndex: Int, isUpper: Boolean): Char {
        val c = vowelTable[base]?.get(toneIndex.coerceIn(0, 5)) ?: base
        return if (isUpper) c.uppercaseChar() else c
    }

    fun getBaseVowel(c: Char): Char? = baseVowelLookup[c]

    private fun getToneIndex(c: Char): Int = toneIndexLookup[c] ?: 0
}
