package com.example.coloros17ime

import com.example.coloros17ime.core.engine.DictionaryManager
import com.example.coloros17ime.core.engine.GlideTypingDecoder
import com.example.coloros17ime.core.engine.GlideTypingDecoder.Point2D
import com.example.coloros17ime.core.engine.InlineCalculatorEngine
import com.example.coloros17ime.core.engine.SmartTextTransformer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V13FeaturesTest {

    @Test
    fun inlineCalculatorEvaluatesExpressionsCleanly() {
        val r1 = InlineCalculatorEngine.evaluateFromContext("Tổng tiền 125000*3=")
        assertNotNull(r1)
        assertEquals("375.000", r1!!.formatted)
        assertEquals("375000", r1.raw)

        val r2 = InlineCalculatorEngine.evaluateFromContext("(450+320)/2=")
        assertNotNull(r2)
        assertEquals("385", r2!!.formatted)

        val r3 = InlineCalculatorEngine.evaluateFromContext("200+15%=")
        assertNotNull(r3)
        assertEquals("230", r3!!.formatted)

        val r4 = InlineCalculatorEngine.evaluateFromContext("1.500.000/3=")
        assertNotNull(r4)
        assertEquals("500.000", r4!!.formatted)

        // Non-math '=' should not trigger calculator
        assertNull(InlineCalculatorEngine.evaluateFromContext("email="))
    }

    @Test
    fun smartShiftCyclesCaseProperly() {
        assertEquals("Xin Chào Việt Nam", SmartTextTransformer.cycleCase("xin chào việt nam"))
        assertEquals("XIN CHÀO VIỆT NAM", SmartTextTransformer.cycleCase("Xin Chào Việt Nam"))
        assertEquals("xin chào việt nam", SmartTextTransformer.cycleCase("XIN CHÀO VIỆT NAM"))
        assertEquals("Điện Thoại", SmartTextTransformer.cycleCase("điện thoại"))
    }

    @Test
    fun glideDecoderMatchesPathToWord() {
        val centers = mapOf(
            'c' to Point2D(300f, 300f),
            'a' to Point2D(100f, 200f),
            'm' to Point2D(700f, 300f),
            'o' to Point2D(850f, 100f),
            'n' to Point2D(600f, 300f),
            'h' to Point2D(550f, 200f),
            'e' to Point2D(250f, 100f),
            'l' to Point2D(850f, 200f)
        )
        val candidates = mapOf(
            "cam" to listOf("cảm", "cam"),
            "con" to listOf("con", "còn"),
            "hello" to listOf("hello")
        )
        val path = listOf(Point2D(300f, 300f), Point2D(100f, 200f), Point2D(700f, 300f))
        val decoded = GlideTypingDecoder.decode(
            visitedKeys = listOf('c', 'a', 'm'),
            pathPoints = path,
            keyCenters = centers,
            candidatesPlainToWord = candidates,
            keyUnitWidth = 100f
        )
        assertTrue("Expected 'cảm' in glide results: $decoded", decoded.contains("cảm"))
    }

    @Test
    fun dualLanguageAndDateTimeSuggestions() {
        DictionaryManager.loadWords(listOf("không", "cùng", "hôm"))
        DictionaryManager.loadEnglishWords(listOf("keyboard", "screen", "hello"))

        val enMatches = DictionaryManager.suggestCandidates("keyb", dualLanguage = true)
        assertTrue("Expected English prefix 'keyboard': $enMatches", enMatches.contains("keyboard"))

        val dt = DictionaryManager.smartDateTimeSuggestions("homnay")
        assertTrue(dt.isNotEmpty() && dt.first().contains("/"))
    }
}
