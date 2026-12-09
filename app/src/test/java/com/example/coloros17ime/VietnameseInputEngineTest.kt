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
    fun autoRestoreEnglishInTelex() {
        val cfg = Config(autoRestoreEnglish = true)
        val screenComposed = type("screen", cfg)
        assertEquals("screen", VietnameseInputEngine.autoRestoreIfInvalidVietnamese(screenComposed, "screen", cfg))

        val windowsComposed = type("windows", cfg)
        assertEquals("windows", VietnameseInputEngine.autoRestoreIfInvalidVietnamese(windowsComposed, "windows", cfg))

        val serverComposed = type("server", cfg)
        assertEquals("server", VietnameseInputEngine.autoRestoreIfInvalidVietnamese(serverComposed, "server", cfg))

        val coffeeComposed = type("coffee", cfg)
        assertEquals("coffee", VietnameseInputEngine.autoRestoreIfInvalidVietnamese(coffeeComposed, "coffee", cfg))

        // Valid Vietnamese must NOT be reverted
        val vietComposed = type("nguoiwf", cfg)
        assertNull(VietnameseInputEngine.autoRestoreIfInvalidVietnamese(vietComposed, "nguoiwf", cfg))
    }

    @Test
    fun dictionaryAndDynamicHitbox() {
        DictionaryManager.loadWords(listOf("cùng", "cũng", "người", "tuyết", "tuyệt"))
        val suggestions = DictionaryManager.suggestCandidates("ko")
        assertTrue("Expected 'không' for shorthand 'ko'", suggestions.contains("không"))

        val nextAfterQ = DynamicHitboxModel.predictedNextKeys("q", isVietnamese = true)
        assertTrue(nextAfterQ.contains("u"))

        val nextAfterNg = DynamicHitboxModel.predictedNextKeys("ng", isVietnamese = true)
        assertNotNull(nextAfterNg)
        assertTrue(nextAfterNg.contains("u"))
        assertTrue(nextAfterNg.contains("a"))
    }
}
