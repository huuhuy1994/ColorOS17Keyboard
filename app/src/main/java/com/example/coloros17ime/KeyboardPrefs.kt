package com.example.coloros17ime

import android.content.Context

class KeyboardPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("coloros17_ime_prefs", Context.MODE_PRIVATE)

    var inputMode: Int
        get() = prefs.getInt("input_mode", 0)
        set(value) = prefs.edit().putInt("input_mode", value).apply()

    var showNumberRow: Boolean
        get() = prefs.getBoolean("show_number_row", true)
        set(value) = prefs.edit().putBoolean("show_number_row", value).apply()

    var autoCap: Boolean
        get() = prefs.getBoolean("auto_cap", true)
        set(value) = prefs.edit().putBoolean("auto_cap", value).apply()

    var doubleSpacePeriod: Boolean
        get() = prefs.getBoolean("double_space_period", true)
        set(value) = prefs.edit().putBoolean("double_space_period", value).apply()

    var oneHandMode: Int
        get() = prefs.getInt("one_hand_mode", 0)
        set(value) = prefs.edit().putInt("one_hand_mode", value).apply()

    var keyHeightDp: Int
        get() = prefs.getInt("key_height_dp", 46)
        set(value) = prefs.edit().putInt("key_height_dp", value).apply()

    var vibrateMs: Int
        get() = prefs.getInt("vibrate_ms", 14)
        set(value) = prefs.edit().putInt("vibrate_ms", value).apply()

    var shortcutsRaw: String
        get() = prefs.getString("shortcuts_raw", "@@=email@example.com\nsdt=0987654321") ?: ""
        set(value) = prefs.edit().putString("shortcuts_raw", value).apply()

    fun getShortcutMap(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        shortcutsRaw.lines().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase()
                val value = line.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
        }
        return map
    }

    fun recordLearnedWord(word: String) {
        val cleaned = word.trim()
        if (cleaned.length < 2 || cleaned.length > 24) return
        if (cleaned.all { it.isDigit() || !it.isLetterOrDigit() }) return

        val current = getLearnedWords().toMutableList()
        current.remove(cleaned)
        current.add(0, cleaned)
        val trimmed = current.take(200)
        prefs.edit().putString("learned_words", trimmed.joinToString("\n")).apply()
    }

    fun getLearnedWords(): List<String> {
        val raw = prefs.getString("learned_words", "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun clearLearnedWords() {
        prefs.edit().remove("learned_words").apply()
    }
}
