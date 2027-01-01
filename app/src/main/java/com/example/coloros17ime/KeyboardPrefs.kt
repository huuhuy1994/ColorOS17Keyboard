package com.example.coloros17ime

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.roundToInt

class KeyboardPrefs(context: Context) {
    private val safeContext: Context = context.createDeviceProtectedStorageContext()
    private val prefs: SharedPreferences =
        safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrateLegacyPrefsIfNeeded(context)
    }

    /**
     * Automatically migrates user preferences from older v10-v13 pref files into the
     * permanent `coloros17_ime_prefs_stable` file so future in-place updates NEVER reset settings.
     */
    private fun migrateLegacyPrefsIfNeeded(originalContext: Context) {
        if (prefs.getBoolean("_migrated_to_stable", false)) return
        val legacyNames = listOf(
            "coloros17_ime_prefs_v13",
            "coloros17_ime_prefs_v12",
            "coloros17_ime_prefs_v11",
            "coloros17_ime_prefs"
        )
        val editor = prefs.edit()
        for (name in legacyNames) {
            val src = try {
                safeContext.getSharedPreferences(name, Context.MODE_PRIVATE)
            } catch (_: Exception) {
                null
            }
            val map = src?.all.orEmpty()
            if (map.isNotEmpty()) {
                copyMapToEditor(map, editor)
                break
            }
            val origSrc = try {
                originalContext.getSharedPreferences(name, Context.MODE_PRIVATE)
            } catch (_: Exception) {
                null
            }
            val origMap = origSrc?.all.orEmpty()
            if (origMap.isNotEmpty()) {
                copyMapToEditor(origMap, editor)
                break
            }
        }
        editor.putBoolean("_migrated_to_stable", true).apply()
    }

    private fun copyMapToEditor(map: Map<String, *>, editor: SharedPreferences.Editor) {
        map.forEach { (k, v) ->
            when (v) {
                is Boolean -> editor.putBoolean(k, v)
                is Int -> editor.putInt(k, v)
                is Long -> editor.putLong(k, v)
                is Float -> editor.putFloat(k, v)
                is String -> editor.putString(k, v)
            }
        }
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    // 0: VI Telex, 1: VI VNI, 2: EN QWERTY
    var inputMode: Int
        get() = prefs.getInt("input_mode", 0)
        set(value) = prefs.edit().putInt("input_mode", value.coerceIn(0, 2)).apply()

    /** The Vietnamese method (Telex or VNI) to return to when switching back from English. */
    var vietnameseMethod: Int
        get() = prefs.getInt("vietnamese_method", if (inputMode == 1) 1 else 0).coerceIn(0, 1)
        set(value) = prefs.edit().putInt("vietnamese_method", value.coerceIn(0, 1)).apply()

    /** 0: các phím dính thành một tấm kính, 1: phím rời, 2: viền mảnh. */
    var keyStyle: Int
        get() = prefs.getInt("key_style", 0).coerceIn(0, 2)
        set(value) = prefs.edit().putInt("key_style", value.coerceIn(0, 2)).apply()

    /** Gợi ý từ nằm trên hàng riêng, thanh công cụ luôn hiện. */
    var separateSuggestionRow: Boolean
        get() = prefs.getBoolean("separate_suggestion_row", true)
        set(value) = prefs.edit().putBoolean("separate_suggestion_row", value).apply()

    /** Keeps the panel solid whenever the phone does not really blur the app behind it. */
    var legibilityGuard: Boolean
        get() = prefs.getBoolean("legibility_guard", true)
        set(value) = prefs.edit().putBoolean("legibility_guard", value).apply()

    /** Largest share of the screen height the keyboard may take when the phone is held sideways. */
    var landscapeHeightPct: Int
        get() = prefs.getInt("landscape_height_pct", 55).coerceIn(40, 65)
        set(value) = prefs.edit().putInt("landscape_height_pct", value.coerceIn(40, 65)).apply()

    var landscapeNumberRow: Boolean
        get() = prefs.getBoolean("landscape_number_row", false)
        set(value) = prefs.edit().putBoolean("landscape_number_row", value).apply()

    var landscapeSplit: Boolean
        get() = prefs.getBoolean("landscape_split", false)
        set(value) = prefs.edit().putBoolean("landscape_split", value).apply()

    // 0: Auto System, 1: Light Frosted Glass, 2: Dark Frosted Glass
    var themeMode: Int
        get() = prefs.getInt("theme_mode", 0)
        set(value) = prefs.edit().putInt("theme_mode", value.coerceIn(0, 2)).apply()

    // 0: ColorOS Default, 1: Porcelain Ice, 2: Glacier Blue, 3: Obsidian Smoke, 4: Aurora Lavender
    var glassPreset: Int
        get() = prefs.getInt("glass_preset", 0)
        set(value) = prefs.edit().putInt("glass_preset", value.coerceIn(0, 4)).apply()

    // 0: ColorOS Sans, 1: Rounded/Light, 2: Bold, 3: Monospace
    var keyFontStyle: Int
        get() = prefs.getInt("key_font_style", 0)
        set(value) = prefs.edit().putInt("key_font_style", value.coerceIn(0, 3)).apply()

    var wallpaperRevision: Long
        get() = prefs.getLong("wallpaper_rev", 0L)
        set(value) = prefs.edit().putLong("wallpaper_rev", value).apply()

    var useDynamicColor: Boolean
        get() = prefs.getBoolean("use_dynamic_color", false)
        set(value) = prefs.edit().putBoolean("use_dynamic_color", value).apply()

    var showNumberRow: Boolean
        get() = prefs.getBoolean("show_number_row", true)
        set(value) = prefs.edit().putBoolean("show_number_row", value).apply()

    var showQuickActionRow: Boolean
        get() = prefs.getBoolean("show_quick_action_row", false)
        set(value) = prefs.edit().putBoolean("show_quick_action_row", value).apply()

    var showSubHints: Boolean
        get() = prefs.getBoolean("show_sub_hints", true)
        set(value) = prefs.edit().putBoolean("show_sub_hints", value).apply()

    // Opt-in (default false) so fast thumb rolls on j/h never accidentally insert ')' / '('
    var flickUpSubHintEnabled: Boolean
        get() = prefs.getBoolean("flick_up_sub_hint_v2", false)
        set(value) = prefs.edit().putBoolean("flick_up_sub_hint_v2", value).apply()

    var autoCap: Boolean
        get() = prefs.getBoolean("auto_cap", true)
        set(value) = prefs.edit().putBoolean("auto_cap", value).apply()

    var doubleSpacePeriod: Boolean
        get() = prefs.getBoolean("double_space_period", true)
        set(value) = prefs.edit().putBoolean("double_space_period", value).apply()

    var autoSwitchAbcOnSpace: Boolean
        get() = prefs.getBoolean("auto_switch_abc_on_space", true)
        set(value) = prefs.edit().putBoolean("auto_switch_abc_on_space", value).apply()

    var showKeyPreview: Boolean
        get() = prefs.getBoolean("show_key_preview", true)
        set(value) = prefs.edit().putBoolean("show_key_preview", value).apply()

    var newStyleTone: Boolean
        get() = prefs.getBoolean("new_style_tone", true)
        set(value) = prefs.edit().putBoolean("new_style_tone", value).apply()

    var telexExtended: Boolean
        get() = prefs.getBoolean("telex_extended", false)
        set(value) = prefs.edit().putBoolean("telex_extended", value).apply()

    var autoRestoreEnglish: Boolean
        get() = prefs.getBoolean("auto_restore_english", true)
        set(value) = prefs.edit().putBoolean("auto_restore_english", value).apply()

    var dualLanguageSuggestions: Boolean
        get() = prefs.getBoolean("dual_language_suggestions", true)
        set(value) = prefs.edit().putBoolean("dual_language_suggestions", value).apply()

    var glideTypingEnabled: Boolean
        get() = prefs.getBoolean("glide_typing_enabled", true)
        set(value) = prefs.edit().putBoolean("glide_typing_enabled", value).apply()

    var inlineCalculatorEnabled: Boolean
        get() = prefs.getBoolean("inline_calculator_enabled", true)
        set(value) = prefs.edit().putBoolean("inline_calculator_enabled", value).apply()

    var perAppLanguage: Boolean
        get() = prefs.getBoolean("per_app_language", true)
        set(value) = prefs.edit().putBoolean("per_app_language", value).apply()

    var dynamicHitbox: Boolean
        get() = prefs.getBoolean("dynamic_hitbox", true)
        set(value) = prefs.edit().putBoolean("dynamic_hitbox", value).apply()

    var clipboardSuggestionEnabled: Boolean
        get() = prefs.getBoolean("clipboard_suggestion_enabled", true)
        set(value) = prefs.edit().putBoolean("clipboard_suggestion_enabled", value).apply()

    var recomposeOnBackspace: Boolean
        get() = prefs.getBoolean("recompose_on_backspace", true)
        set(value) = prefs.edit().putBoolean("recompose_on_backspace", value).apply()

    var autoCorrectOnSpace: Boolean
        get() = prefs.getBoolean("auto_correct_on_space", false)
        set(value) = prefs.edit().putBoolean("auto_correct_on_space", value).apply()

    var aiAutoSuggestStyle: Boolean
        get() = prefs.getBoolean("ai_auto_suggest_style", true)
        set(value) = prefs.edit().putBoolean("ai_auto_suggest_style", value).apply()

    var aiGeminiTranslate: Boolean
        get() = prefs.getBoolean("ai_gemini_translate", true)
        set(value) = prefs.edit().putBoolean("ai_gemini_translate", value).apply()

    /** Copied messages go to Gemini only after the user said so once ("Luôn cho phép") or for that one time. */
    var aiCloudClipboard: Boolean
        get() = prefs.getBoolean("ai_cloud_clipboard", false)
        set(value) = prefs.edit().putBoolean("ai_cloud_clipboard", value).apply()

    /** Offer the whole sentence with accents while typing without them. */
    var aiSentenceFix: Boolean
        get() = prefs.getBoolean("ai_sentence_fix", true)
        set(value) = prefs.edit().putBoolean("ai_sentence_fix", value).apply()

    var incognitoMode: Boolean
        get() = prefs.getBoolean("incognito_mode", false)
        set(value) = prefs.edit().putBoolean("incognito_mode", value).apply()

    // 0: Full, 1: One-Hand Left, 2: One-Hand Right, 3: Split, 4: Floating, 5: T9 Compact
    var layoutMode: Int
        get() = prefs.getInt("layout_mode", 0)
        set(value) = prefs.edit().putInt("layout_mode", value.coerceIn(0, 5)).apply()

    var floatingOffsetX: Int
        get() = prefs.getInt("floating_offset_x", 0)
        set(value) = prefs.edit().putInt("floating_offset_x", value).apply()

    var keyHeightDp: Int
        get() = prefs.getInt("key_height_dp", 46).coerceIn(40, 56)
        set(value) = prefs.edit().putInt("key_height_dp", value.coerceIn(40, 56)).apply()

    var keyCornerDp: Int
        get() = prefs.getInt("key_corner_dp", 13).coerceIn(6, 18)
        set(value) = prefs.edit().putInt("key_corner_dp", value.coerceIn(6, 18)).apply()

    var keyFontSp: Int
        get() = prefs.getInt("key_font_sp", 19).coerceIn(16, 24)
        set(value) = prefs.edit().putInt("key_font_sp", value.coerceIn(16, 24)).apply()

    var bottomSpacerDp: Int
        get() = prefs.getInt("bottom_spacer_dp", 42).coerceIn(12, 64)
        set(value) = prefs.edit().putInt("bottom_spacer_dp", value.coerceIn(12, 64)).apply()

    var longPressDelayMs: Int
        get() = prefs.getInt("long_press_delay_ms", 300).coerceIn(180, 450)
        set(value) = prefs.edit().putInt("long_press_delay_ms", value.coerceIn(180, 450)).apply()

    // Ba mức kính, 0..100. Mức gốc là "Trong vừa": thấy ứng dụng phía sau mà chữ trên phím vẫn dễ đọc.
    /** Độ mờ của ứng dụng phía sau: 0 là nhìn rõ, 100 là nhòe hẳn. */
    var glassBlurPct: Int
        get() = prefs.getInt("glass_blur_pct", DEFAULT_BLUR_PCT).coerceIn(0, 100)
        set(value) = prefs.edit().putInt("glass_blur_pct", value.coerceIn(0, 100)).apply()

    /** Độ trong của nền bàn phím: 0 là đặc, 100 là trong nhất. */
    var glassClarityPct: Int
        get() = prefs.getInt("glass_clarity_pct", DEFAULT_CLARITY_PCT).coerceIn(0, 100)
        set(value) = prefs.edit().putInt("glass_clarity_pct", value.coerceIn(0, 100)).apply()

    /** Độ trong của mặt phím và thanh công cụ. */
    var keyClarityPct: Int
        get() = prefs.getInt("key_clarity_pct", DEFAULT_KEY_CLARITY_PCT).coerceIn(0, 100)
        set(value) = prefs.edit().putInt("key_clarity_pct", value.coerceIn(0, 100)).apply()

    /** Mức nhòe 0..80 dùng khi vẽ và khi gọi hệ thống làm mờ. */
    val glassBlurRadius: Int get() = (glassBlurPct * 0.8f).roundToInt()

    fun resetGlass() {
        prefs.edit().remove("glass_blur_pct").remove("glass_clarity_pct").remove("key_clarity_pct").remove("border_glow_pct").apply()
    }

    // Runtime flag written by ColorOS17IME so Settings Preview mirrors real IME blur 1:1
    var lastImeHwBlurActive: Boolean
        get() = prefs.getBoolean("last_ime_hw_blur_active", false)
        set(value) = prefs.edit().putBoolean("last_ime_hw_blur_active", value).apply()

    // Specular Glass Rim / Border Brightness % (0..100, default = 70)
    var borderGlowPct: Int
        get() = prefs.getInt("border_glow_pct", 70).coerceIn(0, 100)
        set(value) = prefs.edit().putInt("border_glow_pct", value.coerceIn(0, 100)).apply()

    // Accent color for Enter/Shift: 0..8 = curated swatches, 4 = ColorOS blue (default), -1 = custom hex
    var accentPresetIndex: Int
        get() = prefs.getInt("accent_preset_index", 4).coerceIn(-1, 8)
        set(value) = prefs.edit().putInt("accent_preset_index", value.coerceIn(-1, 8)).apply()

    var customAccentHex: String
        get() = prefs.getString("custom_accent_hex", "#2B3548") ?: "#2B3548"
        set(value) = prefs.edit().putString("custom_accent_hex", value.trim()).apply()

    var vibrateMs: Int
        get() = prefs.getInt("vibrate_ms", 14).coerceIn(0, 35)
        set(value) = prefs.edit().putInt("vibrate_ms", value.coerceIn(0, 35)).apply()

    var soundVolumePct: Int
        get() = prefs.getInt("sound_volume_pct", 35).coerceIn(0, 100)
        set(value) = prefs.edit().putInt("sound_volume_pct", value.coerceIn(0, 100)).apply()

    // Updater & Optional AI Cloud Key
    var githubUpdateRepo: String
        get() = prefs.getString("github_update_repo", "").orEmpty().ifBlank { DEFAULT_UPDATE_REPO }
        set(value) = prefs.edit().putString("github_update_repo", value.trim()).apply()

    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    // Typing Insights Stats
    var totalWordsTyped: Long
        get() = prefs.getLong("stat_total_words", 0L)
        set(value) = prefs.edit().putLong("stat_total_words", value.coerceAtLeast(0L)).apply()

    var totalKeystrokes: Long
        get() = prefs.getLong("stat_total_keys", 0L)
        set(value) = prefs.edit().putLong("stat_total_keys", value.coerceAtLeast(0L)).apply()

    var totalGlideWords: Long
        get() = prefs.getLong("stat_glide_words", 0L)
        set(value) = prefs.edit().putLong("stat_glide_words", value.coerceAtLeast(0L)).apply()

    var averageWpm: Int
        get() = prefs.getInt("stat_avg_wpm", 0)
        set(value) = prefs.edit().putInt("stat_avg_wpm", value.coerceAtLeast(0)).apply()

    var peakWpm: Int
        get() = prefs.getInt("stat_peak_wpm", 0)
        set(value) = prefs.edit().putInt("stat_peak_wpm", value.coerceAtLeast(0)).apply()

    fun resetTypingStats() {
        prefs.edit()
            .remove("stat_total_words")
            .remove("stat_total_keys")
            .remove("stat_glide_words")
            .remove("stat_avg_wpm")
            .remove("stat_peak_wpm")
            .apply()
    }

    var shortcutsRaw: String
        get() = prefs.getString("shortcuts_raw", "@@=email@example.com\nsdt=0987654321") ?: ""
        set(value) = prefs.edit().putString("shortcuts_raw", value).apply()

    var quickPhrasesRaw: String
        get() = prefs.getString(
            "quick_phrases_raw",
            "Cảm ơn bạn rất nhiều! 🙏\nMình đang bận một chút, lát mình nhắn lại nhé.\nGửi bạn thông tin nhận hàng:\nChúc bạn một ngày tốt lành! ✨"
        ) ?: ""
        set(value) = prefs.edit().putString("quick_phrases_raw", value).apply()

    fun getQuickPhrases(): List<String> =
        quickPhrasesRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }

    fun addQuickPhrase(phrase: String) {
        val cleaned = phrase.trim()
        if (cleaned.isEmpty()) return
        val list = getQuickPhrases().toMutableList()
        if (!list.contains(cleaned)) {
            list.add(0, cleaned)
            quickPhrasesRaw = list.take(25).joinToString("\n")
        }
    }

    fun removeQuickPhrase(phrase: String) {
        val list = getQuickPhrases().filter { it != phrase }
        quickPhrasesRaw = list.joinToString("\n")
    }

    fun getAppInputMode(packageName: String?): Int? {
        if (packageName.isNullOrBlank()) return null
        val key = "app_lang_$packageName"
        return if (prefs.contains(key)) prefs.getInt(key, inputMode).coerceIn(0, 2) else null
    }

    fun setAppInputMode(packageName: String?, mode: Int) {
        if (packageName.isNullOrBlank()) return
        prefs.edit().putInt("app_lang_$packageName", mode.coerceIn(0, 2)).apply()
    }

    // These three are read on every key press; parse the stored text only when it has changed.
    private class Parsed<T>(val raw: String, val value: T)
    @Volatile private var shortcutCache: Parsed<Map<String, String>>? = null
    @Volatile private var wordCache: Parsed<Map<String, Int>>? = null
    @Volatile private var bigramCache: Parsed<Map<String, Map<String, Int>>>? = null

    fun getShortcutMap(): Map<String, String> {
        val raw = shortcutsRaw
        shortcutCache?.let { if (it.raw == raw) return it.value }
        return parseShortcuts(raw).also { shortcutCache = Parsed(raw, it) }
    }

    private fun parseShortcuts(raw: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        raw.lines().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase()
                val value = line.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) map[key] = value
            }
        }
        return map
    }

    fun getLearnedWordWeights(): Map<String, Int> {
        val raw = prefs.getString("learned_words_v2", "").orEmpty()
        if (raw.isEmpty()) return emptyMap()
        wordCache?.let { if (it.raw == raw) return it.value }
        val result = LinkedHashMap<String, Int>()
        raw.lines().forEach { line ->
            val parts = line.split('\t')
            val word = parts.getOrNull(0)?.trim().orEmpty()
            val count = parts.getOrNull(1)?.toIntOrNull() ?: 1
            if (word.isNotEmpty()) result[word] = count
        }
        wordCache = Parsed(raw, result)
        return result
    }

    fun saveLearnedWordWeights(weights: Map<String, Int>) {
        val serialized = weights.entries
            .sortedByDescending { it.value }
            .take(500)
            .joinToString("\n") { "${it.key}\t${it.value}" }
        prefs.edit().putString("learned_words_v2", serialized).apply()
    }

    fun getLearnedBigrams(): Map<String, Map<String, Int>> {
        val raw = prefs.getString("learned_bigrams_v1", "").orEmpty()
        if (raw.isEmpty()) return emptyMap()
        bigramCache?.let { if (it.raw == raw) return it.value }
        val out = LinkedHashMap<String, MutableMap<String, Int>>()
        raw.lines().forEach { line ->
            val p = line.split('\t')
            if (p.size >= 3) {
                val prev = p[0].trim().lowercase()
                val next = p[1].trim()
                val cnt = p[2].toIntOrNull() ?: 1
                if (prev.isNotEmpty() && next.isNotEmpty()) {
                    out.getOrPut(prev) { LinkedHashMap() }[next] = cnt
                }
            }
        }
        bigramCache = Parsed(raw, out)
        return out
    }

    fun saveLearnedBigrams(bigrams: Map<String, Map<String, Int>>) {
        val flat = ArrayList<Triple<String, String, Int>>()
        bigrams.forEach { (prev, nexts) ->
            nexts.entries.sortedByDescending { it.value }.take(4).forEach { (next, cnt) ->
                flat.add(Triple(prev, next, cnt))
            }
        }
        val serialized = flat.sortedByDescending { it.third }
            .take(400)
            .joinToString("\n") { "${it.first}\t${it.second}\t${it.third}" }
        prefs.edit().putString("learned_bigrams_v1", serialized).apply()
    }

    fun getLearnedWords(): List<String> = getLearnedWordWeights().keys.toList()

    fun clearLearnedWords() {
        prefs.edit()
            .remove("learned_words_v2")
            .remove("learned_bigrams_v1")
            .apply()
    }

    fun getPinnedClips(): List<String> {
        val raw = prefs.getString("pinned_clips", "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split("\u001F").filter { it.isNotEmpty() }
    }

    fun savePinnedClips(clips: List<String>) {
        prefs.edit().putString("pinned_clips", clips.distinct().take(15).joinToString("\u001F")).apply()
    }

    fun togglePinClip(clip: String): Boolean {
        val current = getPinnedClips().toMutableList()
        val pinned = if (current.contains(clip)) {
            current.remove(clip)
            false
        } else {
            current.add(0, clip)
            true
        }
        savePinnedClips(current)
        return pinned
    }

    fun getRecentEmojis(): List<String> {
        val raw = prefs.getString("recent_emojis", "").orEmpty()
        if (raw.isEmpty()) return listOf("😂", "❤️", "👍", "🔥", "🙏", "😍", "😎", "🎉", "🤔", "✅", "😭", "✨")
        return raw.split("\u001F").filter { it.isNotEmpty() }
    }

    fun recordRecentEmoji(emoji: String) {
        val list = getRecentEmojis().toMutableList()
        list.remove(emoji)
        list.add(0, emoji)
        prefs.edit().putString("recent_emojis", list.take(28).joinToString("\u001F")).apply()
    }

    companion object {
        // Permanent stable filename — NEVER change in future updates so user data always survives upgrades!
        const val PREFS_NAME = "coloros17_ime_prefs_stable"
        const val DEFAULT_UPDATE_REPO = "huuhuy1994/ColorOS17Keyboard"

        /** Data written while typing. None of it changes how the keyboard looks. */
        const val DEFAULT_BLUR_PCT = 40
        const val DEFAULT_CLARITY_PCT = 60
        const val DEFAULT_KEY_CLARITY_PCT = 46

        fun affectsAppearance(key: String?): Boolean = when {
            key == null -> true
            key in setOf(
                "last_ime_hw_blur_active", "learned_words_v2", "learned_bigrams_v1", "recent_emojis",
                "pinned_clips", "quick_phrases_raw", "shortcuts_raw", "floating_offset_x", "vietnamese_method",
                "github_update_repo", "gemini_api_key", "_migrated_to_stable"
            ) -> false
            key.startsWith("stat_") || key.startsWith("app_lang_") -> false
            else -> true
        }
    }
}
