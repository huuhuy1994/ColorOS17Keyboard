package com.example.coloros17ime

import com.example.coloros17ime.core.ai.InlineTranslateEngine
import com.example.coloros17ime.core.ai.SmartRewriteEngine
import com.example.coloros17ime.core.engine.T9InputEngine
import com.example.coloros17ime.core.update.InAppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V14FeaturesTest {

    @Test
    fun t9EnginePredictsVietnameseAndEnglishFromDigits() {
        val index = mapOf(
            "cam" to listOf("cảm", "cam"),
            "ban" to listOf("bạn", "bàn"),
            "khong" to listOf("không"),
            "hello" to listOf("hello")
        )
        assertEquals("226", T9InputEngine.wordToDigits("cam"))
        assertEquals("54664", T9InputEngine.wordToDigits("khong"))

        val res = T9InputEngine.predictFromDigits("226", index)
        assertTrue("Expected 'cảm' in $res", res.contains("cảm"))
        assertTrue("Expected 'bạn' in $res", res.contains("bạn"))

        val res2 = T9InputEngine.predictFromDigits("54664", index)
        assertEquals("không", res2.first())
    }

    @Test
    fun smartRewriteCleansGrammarAndStylesOffline() {
        val raw = "hnay mn ko di dc ak"
        val fixed = SmartRewriteEngine.rewriteOffline(raw, SmartRewriteEngine.Style.GRAMMAR)
        assertTrue(fixed.startsWith("Hôm nay mọi người không"))
        assertTrue(fixed.contains("được"))
        assertTrue(fixed.endsWith("."))

        val formal = SmartRewriteEngine.rewriteOffline("ok nhe", SmartRewriteEngine.Style.FORMAL)
        assertTrue("Expected a short polite yes in: $formal", formal.startsWith("Vâng") && formal.contains("ạ"))

        val concise = SmartRewriteEngine.rewriteOffline("nói chung là tôi thực sự là rất thích", SmartRewriteEngine.Style.CONCISE)
        assertTrue(!concise.lowercase().contains("nói chung là"))
        assertTrue(!concise.lowercase().contains("thực sự là"))

        val friendly = SmartRewriteEngine.rewriteOffline("cảm ơn bạn", SmartRewriteEngine.Style.FRIENDLY)
        assertTrue(friendly.contains("🙏"))

        // Ensure Vietnamese word boundary does NOT corrupt "nhà" when replacing "nha"
        val houseFormal = SmartRewriteEngine.rewriteOffline("tôi về nhà nhé", SmartRewriteEngine.Style.FORMAL)
        assertTrue("Expected 'nhà' preserved in: $houseFormal", houseFormal.contains("nhà"))
        assertTrue("Expected 'nhé' -> 'ạ' in: $houseFormal", houseFormal.contains("ạ"))
    }

    @Test
    fun offlineTranslateFallbackWorks() {
        val viToEn = InlineTranslateEngine.supportedPairs[0]
        assertEquals("Thank you", InlineTranslateEngine.tryOfflineFallback("cảm ơn bạn", viToEn))
        val enToVi = InlineTranslateEngine.supportedPairs[1]
        assertEquals("Xin chào", InlineTranslateEngine.tryOfflineFallback("hello", enToVi))
    }

    @Test
    fun fuzzyExtraCharDeletionRecoversTypo() {
        val fix1 = com.example.coloros17ime.core.engine.DictionaryManager.suggestCandidates("duchc")
        assertTrue("Expected 'đục' or 'đức' in $fix1", fix1.contains("đục") || fix1.contains("đức"))

        val fix2 = com.example.coloros17ime.core.engine.DictionaryManager.suggestCandidates("khonhg")
        assertTrue("Expected 'không' in $fix2", fix2.contains("không"))
    }

    @Test
    fun glassColorMathParsesHexAndContrastSafely() {
        val darkGraphite = com.example.coloros17ime.ui.theme.GlassColorMath.parseHexColorOrNull("#2E3A4E")
        assertEquals(0xFF2E3A4E.toInt(), darkGraphite)
        assertTrue(!com.example.coloros17ime.ui.theme.GlassColorMath.isLightColor(darkGraphite!!))

        val lightIce = com.example.coloros17ime.ui.theme.GlassColorMath.parseHexColorOrNull("F0F5FF")
        assertEquals(0xFFF0F5FF.toInt(), lightIce)
        assertTrue(com.example.coloros17ime.ui.theme.GlassColorMath.isLightColor(lightIce!!))

        assertEquals(null, com.example.coloros17ime.ui.theme.GlassColorMath.parseHexColorOrNull("not-a-color"))
    }

    @Test
    fun shortTwoKeyThumbSlipDoesNotTriggerGlide() {
        val centers = mapOf(
            'j' to com.example.coloros17ime.core.engine.GlideTypingDecoder.Point2D(700f, 200f),
            'u' to com.example.coloros17ime.core.engine.GlideTypingDecoder.Point2D(700f, 100f),
            'i' to com.example.coloros17ime.core.engine.GlideTypingDecoder.Point2D(800f, 100f)
        )
        val candidates = mapOf("iu" to listOf("iu"), "ju" to listOf("ju"))
        // Short 100px vertical slip (1.0x keyUnitWidth) between j and u must be rejected!
        val res = com.example.coloros17ime.core.engine.GlideTypingDecoder.decode(
            visitedKeys = listOf('j', 'u'),
            pathPoints = listOf(
                com.example.coloros17ime.core.engine.GlideTypingDecoder.Point2D(700f, 200f),
                com.example.coloros17ime.core.engine.GlideTypingDecoder.Point2D(700f, 100f)
            ),
            keyCenters = centers,
            candidatesPlainToWord = candidates,
            keyUnitWidth = 100f
        )
        assertTrue("Expected empty result for short 2-key slip, got $res", res.isEmpty())
    }

    @Test
    fun dictionaryRejectsConsonantMashJunkFromLearning() {
        assertTrue(!com.example.coloros17ime.core.engine.DictionaryManager.isLearnableWord("djdjd"))
        assertTrue(!com.example.coloros17ime.core.engine.DictionaryManager.isLearnableWord("Ffjfjdjd"))
        assertTrue(!com.example.coloros17ime.core.engine.DictionaryManager.isLearnableWord("skxxj"))
        assertTrue(com.example.coloros17ime.core.engine.DictionaryManager.isLearnableWord("người"))
        assertTrue(com.example.coloros17ime.core.engine.DictionaryManager.isLearnableWord("cảm"))
        assertTrue(com.example.coloros17ime.core.engine.DictionaryManager.isLearnableWord("coloros"))
    }

    @Test
    fun modifiedVowelPrefixSuggestsMatchingVowelShape() {
        com.example.coloros17ime.core.engine.DictionaryManager.loadWords(
            listOf("áp", "ánh", "à", "âm", "ẩn", "ấn", "ẩm")
        )
        val res = com.example.coloros17ime.core.engine.DictionaryManager.suggestCandidates("Â")
        // Whichever is most frequent may come first, but it must keep the typed "â"
        val first = res.firstOrNull().orEmpty()
        assertTrue(
            "Expected a word starting with 'â' to rank first for 'Â', got $res",
            com.example.coloros17ime.core.engine.VietnameseInputEngine.getBaseVowel(first.lowercase().firstOrNull() ?: ' ') == 'â'
        )
    }

    @Test
    fun updaterParsesReleaseTagsCorrectly() {
        assertEquals(14015, InAppUpdateManager.parseVersionCodeFromTag("v14.0.15"))
        assertEquals(15102, InAppUpdateManager.parseVersionCodeFromTag("v15.1.2"))
    }
}
