package com.example.coloros17ime.core.backup

import com.example.coloros17ime.KeyboardPrefs
import org.json.JSONArray
import org.json.JSONObject

object SettingsBackupManager {

    fun exportToJson(prefs: KeyboardPrefs): String {
        val root = JSONObject()
        root.put("version", 18)
        root.put("app", "ColorOS17LiquidGlassKeyboard")

        val settings = JSONObject().apply {
            put("inputMode", prefs.inputMode)
            put("themeMode", prefs.themeMode)
            put("glassPreset", prefs.glassPreset)
            put("keyFontStyle", prefs.keyFontStyle)
            put("flickUpSubHintEnabled", prefs.flickUpSubHintEnabled)
            put("githubUpdateRepo", prefs.githubUpdateRepo)
            put("useDynamicColor", prefs.useDynamicColor)
            put("showNumberRow", prefs.showNumberRow)
            put("showQuickActionRow", prefs.showQuickActionRow)
            put("showSubHints", prefs.showSubHints)
            put("legibilityGuard", prefs.legibilityGuard)
            put("landscapeHeightPct", prefs.landscapeHeightPct)
            put("landscapeNumberRow", prefs.landscapeNumberRow)
            put("landscapeSplit", prefs.landscapeSplit)
            put("vietnameseMethod", prefs.vietnameseMethod)
            put("autoCap", prefs.autoCap)
            put("doubleSpacePeriod", prefs.doubleSpacePeriod)
            put("autoSwitchAbcOnSpace", prefs.autoSwitchAbcOnSpace)
            put("showKeyPreview", prefs.showKeyPreview)
            put("newStyleTone", prefs.newStyleTone)
            put("telexExtended", prefs.telexExtended)
            put("autoRestoreEnglish", prefs.autoRestoreEnglish)
            put("dualLanguageSuggestions", prefs.dualLanguageSuggestions)
            put("glideTypingEnabled", prefs.glideTypingEnabled)
            put("inlineCalculatorEnabled", prefs.inlineCalculatorEnabled)
            put("perAppLanguage", prefs.perAppLanguage)
            put("dynamicHitbox", prefs.dynamicHitbox)
            put("clipboardSuggestionEnabled", prefs.clipboardSuggestionEnabled)
            put("recomposeOnBackspace", prefs.recomposeOnBackspace)
            put("autoCorrectOnSpace", prefs.autoCorrectOnSpace)
            put("aiAutoSuggestStyle", prefs.aiAutoSuggestStyle)
            put("keyStyle", prefs.keyStyle)
            put("separateSuggestionRow", prefs.separateSuggestionRow)
            put("aiSentenceFix", prefs.aiSentenceFix)
            put("aiGeminiTranslate", prefs.aiGeminiTranslate)
            put("incognitoMode", prefs.incognitoMode)
            put("layoutMode", prefs.layoutMode)
            put("keyHeightDp", prefs.keyHeightDp)
            put("keyCornerDp", prefs.keyCornerDp)
            put("keyFontSp", prefs.keyFontSp)
            put("bottomSpacerDp", prefs.bottomSpacerDp)
            put("longPressDelayMs", prefs.longPressDelayMs)
            put("panelOpacityPct", prefs.panelOpacityPct)
            put("keyOpacityPct", prefs.keyOpacityPct)
            put("glassBlurRadius", prefs.glassBlurRadius)
            put("borderGlowPct", prefs.borderGlowPct)
            put("accentPresetIndex", prefs.accentPresetIndex)
            put("customAccentHex", prefs.customAccentHex)
            put("vibrateMs", prefs.vibrateMs)
            put("soundVolumePct", prefs.soundVolumePct)
            put("shortcutsRaw", prefs.shortcutsRaw)
            put("quickPhrasesRaw", prefs.quickPhrasesRaw)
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
                if (s.has("glassPreset")) prefs.glassPreset = s.getInt("glassPreset")
                if (s.has("keyFontStyle")) prefs.keyFontStyle = s.getInt("keyFontStyle")
                if (s.has("flickUpSubHintEnabled")) prefs.flickUpSubHintEnabled = s.getBoolean("flickUpSubHintEnabled")
                if (s.has("githubUpdateRepo")) prefs.githubUpdateRepo = s.getString("githubUpdateRepo")
                if (s.has("useDynamicColor")) prefs.useDynamicColor = s.getBoolean("useDynamicColor")
                if (s.has("showNumberRow")) prefs.showNumberRow = s.getBoolean("showNumberRow")
                if (s.has("showQuickActionRow")) prefs.showQuickActionRow = s.getBoolean("showQuickActionRow")
                if (s.has("showSubHints")) prefs.showSubHints = s.getBoolean("showSubHints")
                if (s.has("legibilityGuard")) prefs.legibilityGuard = s.getBoolean("legibilityGuard")
                if (s.has("landscapeHeightPct")) prefs.landscapeHeightPct = s.getInt("landscapeHeightPct")
                if (s.has("landscapeNumberRow")) prefs.landscapeNumberRow = s.getBoolean("landscapeNumberRow")
                if (s.has("landscapeSplit")) prefs.landscapeSplit = s.getBoolean("landscapeSplit")
                if (s.has("vietnameseMethod")) prefs.vietnameseMethod = s.getInt("vietnameseMethod")
                if (s.has("autoCap")) prefs.autoCap = s.getBoolean("autoCap")
                if (s.has("doubleSpacePeriod")) prefs.doubleSpacePeriod = s.getBoolean("doubleSpacePeriod")
                if (s.has("autoSwitchAbcOnSpace")) prefs.autoSwitchAbcOnSpace = s.getBoolean("autoSwitchAbcOnSpace")
                if (s.has("showKeyPreview")) prefs.showKeyPreview = s.getBoolean("showKeyPreview")
                if (s.has("newStyleTone")) prefs.newStyleTone = s.getBoolean("newStyleTone")
                if (s.has("telexExtended")) prefs.telexExtended = s.getBoolean("telexExtended")
                if (s.has("autoRestoreEnglish")) prefs.autoRestoreEnglish = s.getBoolean("autoRestoreEnglish")
                if (s.has("dualLanguageSuggestions")) prefs.dualLanguageSuggestions = s.getBoolean("dualLanguageSuggestions")
                if (s.has("glideTypingEnabled")) prefs.glideTypingEnabled = s.getBoolean("glideTypingEnabled")
                if (s.has("inlineCalculatorEnabled")) prefs.inlineCalculatorEnabled = s.getBoolean("inlineCalculatorEnabled")
                if (s.has("perAppLanguage")) prefs.perAppLanguage = s.getBoolean("perAppLanguage")
                if (s.has("dynamicHitbox")) prefs.dynamicHitbox = s.getBoolean("dynamicHitbox")
                if (s.has("clipboardSuggestionEnabled")) prefs.clipboardSuggestionEnabled = s.getBoolean("clipboardSuggestionEnabled")
                if (s.has("recomposeOnBackspace")) prefs.recomposeOnBackspace = s.getBoolean("recomposeOnBackspace")
                if (s.has("autoCorrectOnSpace")) prefs.autoCorrectOnSpace = s.getBoolean("autoCorrectOnSpace")
                if (s.has("aiAutoSuggestStyle")) prefs.aiAutoSuggestStyle = s.getBoolean("aiAutoSuggestStyle")
                if (s.has("keyStyle")) prefs.keyStyle = s.getInt("keyStyle")
                if (s.has("separateSuggestionRow")) prefs.separateSuggestionRow = s.getBoolean("separateSuggestionRow")
                if (s.has("aiSentenceFix")) prefs.aiSentenceFix = s.getBoolean("aiSentenceFix")
                if (s.has("aiGeminiTranslate")) prefs.aiGeminiTranslate = s.getBoolean("aiGeminiTranslate")
                if (s.has("incognitoMode")) prefs.incognitoMode = s.getBoolean("incognitoMode")
                if (s.has("layoutMode")) prefs.layoutMode = s.getInt("layoutMode")
                if (s.has("keyHeightDp")) prefs.keyHeightDp = s.getInt("keyHeightDp")
                if (s.has("keyCornerDp")) prefs.keyCornerDp = s.getInt("keyCornerDp")
                if (s.has("keyFontSp")) prefs.keyFontSp = s.getInt("keyFontSp")
                if (s.has("bottomSpacerDp")) prefs.bottomSpacerDp = s.getInt("bottomSpacerDp")
                if (s.has("longPressDelayMs")) prefs.longPressDelayMs = s.getInt("longPressDelayMs")
                if (s.has("panelOpacityPct")) prefs.panelOpacityPct = s.getInt("panelOpacityPct")
                if (s.has("keyOpacityPct")) prefs.keyOpacityPct = s.getInt("keyOpacityPct")
                if (s.has("glassBlurRadius")) prefs.glassBlurRadius = s.getInt("glassBlurRadius")
                if (s.has("borderGlowPct")) prefs.borderGlowPct = s.getInt("borderGlowPct")
                if (s.has("accentPresetIndex")) prefs.accentPresetIndex = s.getInt("accentPresetIndex")
                if (s.has("customAccentHex")) prefs.customAccentHex = s.getString("customAccentHex")
                if (s.has("vibrateMs")) prefs.vibrateMs = s.getInt("vibrateMs")
                if (s.has("soundVolumePct")) prefs.soundVolumePct = s.getInt("soundVolumePct")
                if (s.has("shortcutsRaw")) prefs.shortcutsRaw = s.getString("shortcutsRaw")
                if (s.has("quickPhrasesRaw")) prefs.quickPhrasesRaw = s.getString("quickPhrasesRaw")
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
