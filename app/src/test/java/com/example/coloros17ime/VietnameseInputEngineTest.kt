package com.example.coloros17ime

import com.example.coloros17ime.core.engine.DictionaryManager
import com.example.coloros17ime.core.engine.DynamicHitboxModel
import com.example.coloros17ime.core.engine.VietnameseInputEngine
import com.example.coloros17ime.core.engine.VietnameseInputEngine.Config
import com.example.coloros17ime.core.engine.VietnameseInputEngine.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VietnameseInputEngineTest {

    private fun type(seq: String, config: Config = Config()): String {
        var word = ""
        for (c in seq) word = VietnameseInputEngine.processWord(word, c, config)
        return word
    }

    private fun typeAndCommit(seq: String, config: Config = Config()): String {
        val composed = type(seq, config)
        return VietnameseInputEngine.autoRestoreIfInvalidVietnamese(composed, seq, config) ?: composed
    }

    @Test
    fun freeToneAndHornPlacement() {
        assertEquals("cùng", type("cungf"))
        assertEquals("ngươi", type("nguoiw"))
        assertEquals("người", type("nguoiwf"))
        assertEquals("người", type("nguoifw"))
        assertEquals("tuyết", type("tuyetes"))
        assertEquals("tuyết", type("tuyetse"))
        assertEquals("tuyết", type("tuyeets"))
        assertEquals("đương", type("duongdw"))
        assertEquals("cường", type("cuongwf"))
        assertEquals("cường", type("cuongfw"))
    }

    @Test
    fun initialGiAndQuRules() {
        assertEquals("quá", type("quas"))
        assertEquals("quý", type("quys"))
        assertEquals("giá", type("gias"))
        assertEquals("gí", type("gis"))
        assertEquals("giường", type("giuongwf"))
    }

    @Test
    fun smartUoUpgradeAndToneStyle() {
        assertEquals("thuở", type("thuowr"))
        assertEquals("thước", type("thuowcs"))
        assertEquals("hươu", type("huowu"))
        assertEquals("hoà", type("hoaf", Config(newStyleTone = true)))
        assertEquals("hòa", type("hoaf", Config(newStyleTone = false)))
        assertEquals("khoẻ", type("khoer", Config(newStyleTone = true)))
        assertEquals("khỏe", type("khoer", Config(newStyleTone = false)))
        assertEquals("thuý", type("thuys", Config(newStyleTone = true)))
        assertEquals("thúy", type("thuys", Config(newStyleTone = false)))
    }

    @Test
    fun doubleTapUndoAndVni() {
        assertEquals("cungf", type("cungff"))
        assertEquals("dd", type("ddd"))
        assertEquals("aa", type("aaa"))
        assertEquals("cùng", type("cung2", Config(mode = Mode.VNI)))
        assertEquals("người", type("nguoi72", Config(mode = Mode.VNI)))
        assertEquals("được", type("duoc975", Config(mode = Mode.VNI)))
    }

    @Test
    fun telexExtendedShortcuts() {
        val cfg = Config(telexExtended = true)
        assertEquals("ư", type("w", cfg))
        assertEquals("ơ", type("[", cfg))
        assertEquals("ư", type("]", cfg))
    }

    @Test
    fun coloros17AndAutoRestoreEnglishInTelex() {
        val cfg = Config(autoRestoreEnglish = true)
        // Must NEVER turn into "coloorrooss17" or "côl" while typing!
        assertEquals("coloros", type("coloros", cfg))
        assertEquals("coloros17", type("coloros17", cfg))
        assertEquals("coloros", typeAndCommit("coloros", cfg))
        assertEquals("screen", typeAndCommit("screen", cfg))
        assertEquals("windows", typeAndCommit("windows", cfg))
        assertEquals("android", typeAndCommit("android", cfg))
        assertEquals("kotlin", typeAndCommit("kotlin", cfg))
        assertEquals("server", typeAndCommit("server", cfg))
        assertEquals("coffee", typeAndCommit("coffee", cfg))
        assertEquals("google", typeAndCommit("google", cfg))
        assertEquals("software", typeAndCommit("software", cfg))
        assertEquals("password", typeAndCommit("password", cfg))

        // Clean ASCII composed word after manual undo must NEVER be inflated by rawSequence
        assertNull(VietnameseInputEngine.autoRestoreIfInvalidVietnamese("card", "carrd", cfg))

        // Valid Vietnamese must NOT be reverted
        val vietComposed = type("nguoiwf", cfg)
        assertNull(VietnameseInputEngine.autoRestoreIfInvalidVietnamese(vietComposed, "nguoiwf", cfg))
    }

    @Test
    fun smartDictionaryFuzzyTypoAndBigrams() {
        DictionaryManager.loadWords(listOf("cùng", "cũng", "người", "tuyết", "tuyệt", "không", "được"))

        // Shorthand expansion
        assertTrue(DictionaryManager.suggestCandidates("ko").contains("không"))
        assertTrue(DictionaryManager.suggestCandidates("dc").contains("được"))

        // Fuzzy typo fix (QWERTY adjacent key slip)
        assertTrue(DictionaryManager.suggestCandidates("khonh").contains("không"))
        assertTrue(DictionaryManager.suggestCandidates("dupc").contains("được"))

        // Rich Vietnamese next-word bigrams + contextual emoji
        val afterCam = DictionaryManager.predictNextWords("cảm")
        assertEquals("ơn", afterCam.first())
        assertTrue(afterCam.contains("🙏"))

        val afterBan = DictionaryManager.predictNextWords("bàn")
        assertEquals("phím", afterBan.first())

        val nextAfterQ = DynamicHitboxModel.predictedNextKeys("q", isVietnamese = true)
        assertTrue(nextAfterQ.contains("u"))

        val nextAfterNg = DynamicHitboxModel.predictedNextKeys("ng", isVietnamese = true)
        assertNotNull(nextAfterNg)
        assertTrue(nextAfterNg.contains("u"))
        assertTrue(nextAfterNg.contains("a"))
    }
}
