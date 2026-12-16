package com.example.coloros17ime

import com.example.coloros17ime.core.ai.InlineTranslateEngine
import com.example.coloros17ime.core.ai.SentenceIntentAnalyzer
import com.example.coloros17ime.core.ai.SmartRewriteEngine
import com.example.coloros17ime.core.engine.ClipboardSuggestionHelper
import com.example.coloros17ime.core.engine.DictionaryManager
import com.example.coloros17ime.core.engine.DynamicHitboxModel
import com.example.coloros17ime.core.engine.VietnameseInputEngine
import com.example.coloros17ime.core.voice.VoiceInputController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V17AiAndTypingTest {

    @Test
    fun clipboardHelperCreatesQuickSuggestionForAnyCopiedSentenceOrParagraph() {
        // Multi-line paragraph keeps full newlines in payload while preview is clean single-line
        val paragraph = "Chào bạn,\nHôm nay 15h họp tại phòng 302 nhé!"
        val pChip = ClipboardSuggestionHelper.classify(paragraph)
        assertNotNull(pChip)
        assertEquals("📋 Dán", pChip!!.badge)
        assertEquals(paragraph, pChip.payload)
        assertFalse(pChip.preview.contains("\n"))
        assertTrue(pChip.preview.startsWith("Chào bạn, Hôm nay"))

        // Sentence mentioning a 4-digit year must NOT be misclassified as an OTP!
        val yearSentence = "Kế hoạch du lịch năm 2026 của gia đình"
        val yChip = ClipboardSuggestionHelper.classify(yearSentence)
        assertNotNull(yChip)
        assertEquals("📋 Dán", yChip!!.badge)
        assertEquals(yearSentence, yChip.payload)

        // Real OTP SMS is still extracted cleanly
        val otpChip = ClipboardSuggestionHelper.classify("Mã OTP xác thực giao dịch của bạn là 482910")
        assertNotNull(otpChip)
        assertEquals("✦ OTP", otpChip!!.badge)
        assertEquals("482910", otpChip.payload)

        // URL, Email, Phone still get dedicated badges
        assertEquals("🔗 Link", ClipboardSuggestionHelper.classify("https://github.com/huuhuy199/ColorOS17Keyboard")?.badge)
        assertEquals("✉️ Email", ClipboardSuggestionHelper.classify("contact@example.com")?.badge)
        assertEquals("📞 SĐT", ClipboardSuggestionHelper.classify("0987654321")?.badge)

        // Blank text returns null
        assertNull(ClipboardSuggestionHelper.classify("   \n  "))
    }

    @Test
    fun sentenceAnalyzerDetectsIntentLanguageAndMissingQuestionMark() {
        val q = SentenceIntentAnalyzer.analyze("hom nay ban di lam khong")
        assertEquals(SentenceIntentAnalyzer.Intent.QUESTION, q.intent)
        assertTrue(q.isLikelyQuestion)
        assertTrue(q.isAccentlessVietnamese)

        val req = SentenceIntentAnalyzer.analyze("nhờ anh gửi báo giá giúp em")
        assertEquals(SentenceIntentAnalyzer.Intent.REQUEST, req.intent)
        assertEquals(SmartRewriteEngine.Style.FORMAL, req.recommendedStyle)

        val en = SentenceIntentAnalyzer.analyze("Could you please send the report today")
        assertTrue(en.isLikelyEnglish)
        assertTrue(en.isLikelyQuestion)

        val note = SentenceIntentAnalyzer.analyze("mai xin nghỉ ốm")
        assertTrue(note.isShortNote)
        assertEquals(SmartRewriteEngine.Style.EXPAND, note.recommendedStyle)
    }

    @Test
    fun smartRewriteHandlesAllSixStylesAndQuestionMarkRestoration() {
        val qFixed = SmartRewriteEngine.rewriteOffline("hom nay ban ban an com chuaaa", SmartRewriteEngine.Style.GRAMMAR)
        assertTrue("Expected restored accents & '?' in: $qFixed", qFixed.contains("Hôm nay") && qFixed.contains("ăn cơm") && qFixed.endsWith("?"))
        assertFalse("Duplicate word 'bạn bạn' should be deduplicated: $qFixed", qFixed.lowercase().contains("bạn bạn"))

        val qFormal = SmartRewriteEngine.rewriteOffline("bạn gửi báo giá chưa", SmartRewriteEngine.Style.FORMAL)
        assertTrue("Expected polite question with '?': $qFormal", qFormal.endsWith("?"))
        assertFalse("Question should not end with 'Xin cảm ơn!': $qFormal", qFormal.contains("Xin cảm ơn!"))

        val expanded = SmartRewriteEngine.rewriteOffline("mai xin nghỉ ốm", SmartRewriteEngine.Style.EXPAND)
        assertTrue("Expected expanded leave message: $expanded", expanded.length > 45 && expanded.contains("nghỉ"))

        val replyRes = SmartRewriteEngine.rewriteOfflineDetailed("Chiều nay 3h họp được không bạn?", SmartRewriteEngine.Style.SMART_REPLY)
        assertEquals(3, replyRes.alternatives.size)
        assertNotEquals(replyRes.alternatives[0], replyRes.alternatives[1])

        val enReply = SmartRewriteEngine.rewriteOfflineDetailed("Thank you so much for your help!", SmartRewriteEngine.Style.SMART_REPLY)
        assertEquals(3, enReply.alternatives.size)
        assertTrue(enReply.alternatives.first().lowercase().contains("welcome"))

        val v0 = SmartRewriteEngine.rewriteOffline("nhờ bạn kiểm tra file này", SmartRewriteEngine.Style.FORMAL, variationIndex = 0)
        val v1 = SmartRewriteEngine.rewriteOffline("nhờ bạn kiểm tra file này", SmartRewriteEngine.Style.FORMAL, variationIndex = 1)
        assertNotEquals(v0, v1)
    }

    @Test
    fun translatorSupportsAutoDetectAndOneTapSwap() {
        assertEquals(1, InlineTranslateEngine.findReversePairIndex(0))
        assertEquals(0, InlineTranslateEngine.findReversePairIndex(1))
        val autoPair = InlineTranslateEngine.supportedPairs.first { it.source == "auto" }
        assertEquals("Xin chào", InlineTranslateEngine.tryOfflineFallback("hello", autoPair))
    }

    @Test
    fun vietnameseClosedSyllableToneGuardAndContextualSuggestions() {
        assertFalse(VietnameseInputEngine.isValidVietnameseSyllable("càt"))
        assertFalse(VietnameseInputEngine.isValidVietnameseSyllable("pảt"))
        assertTrue(VietnameseInputEngine.isValidVietnameseSyllable("cắt"))
        assertTrue(VietnameseInputEngine.isValidVietnameseSyllable("được"))

        var w = ""
        for (c in "catf") w = VietnameseInputEngine.processWord(w, c)
        assertEquals("catf", w)

        DictionaryManager.loadWords(listOf("ơn", "ở", "ông", "cơm", "cảm", "điện", "thoại", "không"))
        val afterCamO = DictionaryManager.suggestCandidates("o", previousWord = "cảm")
        assertEquals("ơn", afterCamO.first())

        val trigramNext = DictionaryManager.predictNextWords("điện", secondLastWord = "số")
        assertEquals("thoại", trigramNext.first())

        val nextAfterThoa = DynamicHitboxModel.predictedNextKeys("thoa", isVietnamese = true)
        assertTrue("Expected 'i' from Trie for 'thoa': $nextAfterThoa", nextAfterThoa.contains("i"))
    }

    @Test
    fun voiceLeadingSpaceRuleHandlesBracketsAndWhitespaceCleanly() {
        assertFalse(VoiceInputController.needsLeadingSpace(""))
        assertFalse(VoiceInputController.needsLeadingSpace("hình 1) "))
        assertFalse(VoiceInputController.needsLeadingSpace("hình 1)("))
        assertTrue(VoiceInputController.needsLeadingSpace("hình 1)"))
        assertTrue(VoiceInputController.needsLeadingSpace("xin chào"))
    }
}
