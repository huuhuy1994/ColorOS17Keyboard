package com.example.coloros17ime.core.backup

import com.example.coloros17ime.KeyboardPrefs
import org.json.JSONArray
import org.json.JSONObject

object SettingsBackupManager {

    fun exportToJson(prefs: KeyboardPrefs): String {
        val root = JSONObject()
        root.put("version", 11)
        root.put("app", "ColorOS17LiquidGlassKeyboard")

        val settings = JSONObject().apply {
            put("inputMode", prefs.inputMode)
            put("themeMode", prefs.themeMode)
            put("useDynamicColor", prefs.useDynamicColor)
            put("showNumberRow", prefs.showNumberRow)
            put("showQuickActionRow", prefs.showQuickActionRow)
            put("autoCap", prefs.autoCap)
            put("doubleSpacePeriod", prefs.doubleSpacePeriod)
            put("showKeyPreview", prefs.showKeyPreview)
            put("newStyleTone", prefs.newStyleTone)
            put("telexExtended", prefs.telexExtended)
            put("autoRestoreEnglish", prefs.autoRestoreEnglish)
            put("dynamicHitbox", prefs.dynamicHitbox)
            put("incognitoMode", prefs.incognitoMode)
            put("layoutMode", prefs.layoutMode)
            put("keyHeightDp", prefs.keyHeightDp)
            put("keyCornerDp", prefs.keyCornerDp)
            put("keyOpacityPct", prefs.keyOpacityPct)
            put("vibrateMs", prefs.vibrateMs)
            put("soundVolumePct", prefs.soundVolumePct)
            put("shortcutsRaw", prefs.shortcutsRaw)
        }
        root.put("settings", settings)

        val learnedObj = JSONObject()
        prefs.getLearnedWordWeights().forEach { (w, count) -> learnedObj.put(w, count) }
        root.put("learnedWords", learnedObj)

        val pinnedArr = JSONArray()
        prefs.getPinnedClips().forEach { pinnedArr.put(it) }
        root.put("pinnedClips", pinnedArr)

        return root.toString(2)
    }

    fun importFromJson(prefs: KeyboardPrefs, jsonString: String): Boolean {
        return try {
            val root = JSONObject(jsonString)
            val s = root.optJSONObject("settings")
            if (s != null) {
                if (s.has("inputMode")) prefs.inputMode = s.getInt("inputMode")
                if (s.has("themeMode")) prefs.themeMode = s.getInt("themeMode")
                if (s.has("useDynamicColor")) prefs.useDynamicColor = s.getBoolean("useDynamicColor")
                if (s.has("showNumberRow")) prefs.showNumberRow = s.getBoolean("showNumberRow")
                if (s.has("showQuickActionRow")) prefs.showQuickActionRow = s.getBoolean("showQuickActionRow")
                if (s.has("autoCap")) prefs.autoCap = s.getBoolean("autoCap")
                if (s.has("doubleSpacePeriod")) prefs.doubleSpacePeriod = s.getBoolean("doubleSpacePeriod")
                if (s.has("showKeyPreview")) prefs.showKeyPreview = s.getBoolean("showKeyPreview")
                if (s.has("newStyleTone")) prefs.newStyleTone = s.getBoolean("newStyleTone")
                if (s.has("telexExtended")) prefs.telexExtended = s.getBoolean("telexExtended")
                if (s.has("autoRestoreEnglish")) prefs.autoRestoreEnglish = s.getBoolean("autoRestoreEnglish")
                if (s.has("dynamicHitbox")) prefs.dynamicHitbox = s.getBoolean("dynamicHitbox")
                if (s.has("incognitoMode")) prefs.incognitoMode = s.getBoolean("incognitoMode")
                if (s.has("layoutMode")) prefs.layoutMode = s.getInt("layoutMode")
                if (s.has("keyHeightDp")) prefs.keyHeightDp = s.getInt("keyHeightDp")
                if (s.has("keyCornerDp")) prefs.keyCornerDp = s.getInt("keyCornerDp")
                if (s.has("keyOpacityPct")) prefs.keyOpacityPct = s.getInt("keyOpacityPct")
                if (s.has("vibrateMs")) prefs.vibrateMs = s.getInt("vibrateMs")
                if (s.has("soundVolumePct")) prefs.soundVolumePct = s.getInt("soundVolumePct")
                if (s.has("shortcutsRaw")) prefs.shortcutsRaw = s.getString("shortcutsRaw")
            }

            val learnedObj = root.optJSONObject("learnedWords")
            if (learnedObj != null) {
                val merged = prefs.getLearnedWordWeights().toMutableMap()
                val keys = learnedObj.keys()
                while (keys.hasNext()) {
                    val word = keys.next()
                    merged[word] = learnedObj.optInt(word, 1).coerceAtLeast(1)
                }
                prefs.saveLearnedWordWeights(merged)
            }

            val pinnedArr = root.optJSONArray("pinnedClips")
            if (pinnedArr != null) {
                val clips = ArrayList<String>(pinnedArr.length())
                for (i in 0 until pinnedArr.length()) {
                    val item = pinnedArr.optString(i)
                    if (item.isNotEmpty()) clips.add(item)
                }
                prefs.savePinnedClips(clips)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
