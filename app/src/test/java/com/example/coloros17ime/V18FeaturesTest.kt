package com.example.coloros17ime

import com.example.coloros17ime.core.emoji.EmojiRepository
import com.example.coloros17ime.core.engine.DictionaryManager
import com.example.coloros17ime.core.engine.GlideTypingDecoder
import com.example.coloros17ime.core.engine.GlideTypingDecoder.Point2D
import com.example.coloros17ime.core.engine.VietnameseInputEngine
import com.example.coloros17ime.core.engine.VietnameseInputEngine.Config
import com.example.coloros17ime.core.engine.VietnameseInputEngine.Mode
import com.example.coloros17ime.ui.keyboard.FieldKind
import com.example.coloros17ime.ui.keyboard.KeyboardLayouts
import com.example.coloros17ime.ui.keyboard.KeyboardMetrics
import com.example.coloros17ime.ui.theme.GlassThemeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class V18FeaturesTest {

    @Before
    fun loadShippedDictionaries() {
        if (loaded) return
        DictionaryManager.loadWords(asset("vi_words.txt"))
        DictionaryManager.loadEnglishWords(asset("en_words.txt"))
        loaded = true
    }

    private fun asset(name: String): List<String> =
        listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.exists() }
            .readLines().filter { it.isNotBlank() }

    private fun type(seq: String, config: Config = Config()): String {
        var w = ""
        for (c in seq) w = VietnameseInputEngine.processWord(w, c, config)
        return w
    }

    private fun commit(seq: String): String {
        val composed = type(seq)
        return VietnameseInputEngine.autoRestoreIfInvalidVietnamese(composed, seq, Config()) ?: composed
    }

    // ---- Telex / VNI ----

    @Test
    fun hornGoesToTheFirstVowelOfUaAndUu() {
        assertEquals("chưa", type("chuaw"))
        assertEquals("nữa", type("nuawx"))
        assertEquals("mưa", type("muaw"))
        assertEquals("của", type("cuar"))
        assertEquals("lưu", type("luuw"))
        assertEquals("cứu", type("cuuws"))
        assertEquals("quă", type("quaw"))
        assertEquals("chưa", type("chua7", Config(mode = Mode.VNI)))
        // A second w undoes it
        assertEquals("chuaw", type("chuaww"))
    }

    @Test
    fun unfinishedUoClusterIsCompleted() {
        assertEquals("được", type("dduwocj"))
        assertEquals("người", type("nguwoif"))
        assertEquals("được", type("dduowcj"))
        assertEquals("Đắk", type("DDaswk"))
    }

    @Test
    fun englishWordsSurviveTelexButVietnameseWins() {
        for (w in listOf("area", "software", "room", "test", "using", "different", "here", "most")) assertEquals(w, commit(w))
        assertEquals("thêm", commit("theme"))
        assertEquals("thí", commit("this"))
        assertEquals("đi", commit("did"))
        assertEquals("của", commit("cuar"))
    }

    @Test
    fun halfTypedWordIsNotTurnedBackIntoRawKeys() {
        for (raw in listOf("dduo", "nguwo", "tieej", "chuaa")) assertEquals(type(raw), commit(raw))
        assertEquals("law", commit("law"))
    }

    @Test
    fun toneStyleConversionOnlyTouchesOpenPairs() {
        assertEquals("hoà", VietnameseInputEngine.applyToneStyle("hòa", newStyleTone = true))
        assertEquals("hòa", VietnameseInputEngine.applyToneStyle("hoà", newStyleTone = false))
        assertEquals("quý", VietnameseInputEngine.applyToneStyle("quý", newStyleTone = false))
        assertEquals("người", VietnameseInputEngine.applyToneStyle("người", newStyleTone = false))
        assertTrue(DictionaryManager.isKnownVietnameseSyllable("hoà"))
        assertTrue(DictionaryManager.isKnownVietnameseSyllable("hòa"))
    }

    // ---- Suggestions ----

    @Test
    fun everydayWordsAreKnownAndRankedByFrequency() {
        for (w in listOf("để", "những", "việc", "biết", "độ", "lên", "khác", "ngoài", "hoặc", "uống", "gặp")) {
            assertTrue("$w is missing from the dictionary", DictionaryManager.isKnownVietnameseSyllable(w))
        }
        assertEquals("để", DictionaryManager.suggestCandidates("de").first())
        assertEquals("không", DictionaryManager.suggestCandidates("khong").first())
        assertEquals("người", DictionaryManager.suggestCandidates("nguoi").first())
        assertTrue(DictionaryManager.suggestCandidates("ngoui").contains("người"))
        assertEquals("CẢM", DictionaryManager.suggestCandidates("CAM").first())
    }

    @Test
    fun oneAccidentalLearnedWordDoesNotOutrankCommonOnes() {
        val res = DictionaryManager.suggestCandidates("de", storedLearnedWeights = mapOf("dé" to 1))
        assertEquals("để", res.first())
    }

    @Test
    fun glideUsesShapeAndFrequency() {
        val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
        val centers = HashMap<Char, Point2D>()
        rows.forEachIndexed { r, (keys, offset) ->
            keys.forEachIndexed { i, c -> centers[c] = Point2D((i + offset + 0.5f) * 100f, (r + 0.5f) * 145f) }
        }
        fun glide(plain: String): List<String> {
            val pts = ArrayList<Point2D>()
            val stops = plain.map { centers.getValue(it) }
            for (i in 1 until stops.size) for (k in 0..9) {
                val t = k / 10f
                pts.add(Point2D(stops[i - 1].x + (stops[i].x - stops[i - 1].x) * t, stops[i - 1].y + (stops[i].y - stops[i - 1].y) * t))
            }
            pts.add(stops.last())
            return GlideTypingDecoder.decode(
                visitedKeys = plain.toList(), pathPoints = pts, keyCenters = centers,
                candidatesPlainToWord = DictionaryManager.getGlideCandidateSnapshot(includeEnglish = true),
                keyUnitWidth = 100f, frequencyOf = DictionaryManager::wordFrequency
            )
        }
        assertEquals("không", glide("khong").first())
        assertEquals("người", glide("nguoi").first())
        assertEquals("trong", glide("trong").first())
        assertEquals("được", glide("duoc").first())
    }

    // ---- Layout ----

    private fun metrics(
        height: Float, landscape: Boolean, numberRow: Boolean = true, landscapeNumbers: Boolean = false, key: Int = 56, share: Int = 55
    ) = KeyboardMetrics.compute(
        windowHeightDp = height, isLandscape = landscape, preferredKeyHeightDp = key, preferredBottomSpacerDp = 42,
        wantNumberRow = numberRow, wantNumberRowLandscape = landscapeNumbers, wantQuickRow = true, landscapeSharePct = share
    )

    @Test
    fun landscapeKeyboardLeavesRoomForTheTextField() {
        // The phone in the bug report: 1080 px high at density 2.585, keys set to 56 dp
        val m = metrics(1080 / 2.585f, landscape = true)
        assertTrue(m.compact)
        assertFalse(m.showNumberRow)
        assertFalse(m.showQuickRow)
        assertTrue("${m.totalHeightDp} dp is too tall", m.totalHeightDp <= 1080 / 2.585f * 0.551f)
        assertTrue("${m.keyHeightDp} dp keys are too small", m.keyHeightDp >= 34f)
    }

    @Test
    fun portraitKeepsTheChosenKeyHeight() {
        val m = metrics(2376 / 2.585f, landscape = false, key = 50)
        assertFalse(m.compact)
        assertEquals(50f, m.keyHeightDp, 0.01f)
        assertTrue(m.showNumberRow)
    }

    @Test
    fun switchingToSymbolsDoesNotChangeTheHeight() {
        for (m in listOf(metrics(919f, false), metrics(919f, false, numberRow = false), metrics(418f, true), metrics(418f, true, landscapeNumbers = true))) {
            val evenRows = 4 * (m.evenRowHeightDp(4) + m.rowGapDp) + KeyboardMetrics.STAGE_TAIL_DP
            assertEquals(m.stageHeightDp, evenRows, 0.01f)
        }
    }

    @Test
    fun panelIsSolidWheneverTheAppBehindIsNotBlurred() {
        fun floor(guard: Boolean, blur: Int, hw: Boolean, wallpaper: Boolean, land: Boolean) =
            GlassThemeEngine.panelAlphaFloor(guard, blur, hw, wallpaper, land)
        assertEquals(255, floor(guard = true, blur = 45, hw = false, wallpaper = false, land = false))
        assertEquals(255, floor(guard = true, blur = 45, hw = false, wallpaper = false, land = true))
        assertTrue(floor(guard = true, blur = 32, hw = true, wallpaper = false, land = true) in 130..200)
        assertEquals(0, floor(guard = true, blur = 32, hw = true, wallpaper = false, land = false))
        // Kéo Độ mờ xuống thấp thì nền đậm dần chứ không nhảy thành đặc
        assertTrue(floor(guard = true, blur = 0, hw = true, wallpaper = false, land = false) in 90..130)
        assertTrue(floor(guard = true, blur = 10, hw = true, wallpaper = false, land = false) in 40..70)
        assertEquals(0, floor(guard = false, blur = 0, hw = true, wallpaper = false, land = true))
        assertEquals(0, floor(guard = false, blur = 0, hw = false, wallpaper = false, land = true))
    }

    @Test
    fun clearGlassFollowsTheSlider() {
        // Mức gốc: Độ trong 60% cho lớp phủ tối khoảng 40% ở trên, 50% ở dưới
        assertEquals(0.40f, GlassThemeEngine.clearAlpha(true, 0.4f, true) / 255f, 0.02f)
        assertEquals(0.50f, GlassThemeEngine.clearAlpha(true, 0.4f, false) / 255f, 0.02f)
        assertEquals(0.46f, GlassThemeEngine.clearAlpha(false, 0.4f, true) / 255f, 0.02f)
        for (dark in listOf(true, false)) for (top in listOf(true, false)) {
            val steps = (0..10).map { GlassThemeEngine.clearAlpha(dark, it / 10f, top) }
            assertEquals(steps.sorted(), steps)
            assertTrue(steps.first() < 50 && steps.last() > 230)
        }
        assertEquals(59, GlassThemeEngine.surfaceBlurPx(32))
        assertEquals(0, GlassThemeEngine.surfaceBlurPx(0))
    }

    @Test
    fun topRowCarriesDigitsOnlyWhenTheNumberRowIsHidden() {
        assertEquals("1", KeyboardLayouts.letterRows(digitsOnTopRow = true, field = FieldKind.TEXT)[0][0].subHint)
        assertEquals("@", KeyboardLayouts.letterRows(digitsOnTopRow = false, field = FieldKind.TEXT)[0][0].subHint)
        assertEquals("3", KeyboardLayouts.variantsFor("e", digitsOnTopRow = true).first())
        assertEquals("ê", KeyboardLayouts.variantsFor("e", digitsOnTopRow = false).first())
        assertEquals("@", KeyboardLayouts.letterRows(false, FieldKind.EMAIL)[3][1].code)
        assertTrue(KeyboardLayouts.padRows(FieldKind.PHONE).flatten().map { it.code }.containsAll(listOf("+", "*", "#")))
    }

    // ---- Emoji, settings ----

    @Test
    fun emojiCanBeFoundInVietnameseWithOrWithoutAccents() {
        val groups = EmojiRepository.parse(asset("emoji.tsv")) { true }
        assertEquals(EmojiRepository.groupCount, groups.size)
        assertTrue(groups.sumOf { it.size } > 1800)
        assertTrue("🎂" in EmojiRepository.searchIn(groups, "sinh nhật", 40))
        assertTrue("☕" in EmojiRepository.searchIn(groups, "ca phe", 40))
        assertTrue("🇻🇳" in EmojiRepository.searchIn(groups, "việt nam", 40))
        assertTrue("❤️" in EmojiRepository.searchIn(groups, "heart", 60))
        assertTrue(EmojiRepository.searchIn(groups, "zzzz", 40).isEmpty())
        assertTrue(EmojiRepository.searchIn(groups, "  ", 40).isEmpty())
    }

    @Test
    fun dataSavedWhileTypingDoesNotRedrawTheKeyboard() {
        for (k in listOf("stat_total_keys", "learned_words_v2", "recent_emojis", "app_lang_com.zing.zalo")) {
            assertFalse(k, KeyboardPrefs.affectsAppearance(k))
        }
        for (k in listOf("key_height_dp", "landscape_height_pct", "legibility_guard", "theme_mode")) {
            assertTrue(k, KeyboardPrefs.affectsAppearance(k))
        }
    }

    @Test
    fun cleanAsciiWordsAreLeftAlone() {
        assertNull(VietnameseInputEngine.autoRestoreIfInvalidVietnamese("card", "carrd", Config()))
        assertNull(VietnameseInputEngine.autoRestoreIfInvalidVietnamese("of", "off", Config()))
    }

    private companion object {
        var loaded = false
    }
}
