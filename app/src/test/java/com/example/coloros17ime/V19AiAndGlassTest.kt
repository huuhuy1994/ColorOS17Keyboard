package com.example.coloros17ime

import com.example.coloros17ime.core.ai.ReplyComposer
import com.example.coloros17ime.core.ai.SensitiveText
import com.example.coloros17ime.core.ai.SentenceRestorer
import com.example.coloros17ime.core.ai.SmartRewriteEngine
import com.example.coloros17ime.core.ai.VietnameseLanguageModel
import com.example.coloros17ime.core.engine.DictionaryManager
import com.example.coloros17ime.core.voice.SpokenPunctuation
import com.example.coloros17ime.ui.keyboard.KeyboardMetrics
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class V19AiAndGlassTest {
    private lateinit var lm: VietnameseLanguageModel

    @Before
    fun loadModel() {
        val file = listOf("src/main/assets/vi_lm.bin", "app/src/main/assets/vi_lm.bin").map(::File).first { it.exists() }
        lm = VietnameseLanguageModel.load { file.inputStream() }!!
        SmartRewriteEngine.isEnglishWord = { it in setOf("meeting", "file", "email", "check", "ok", "report", "please", "send") }
    }

    /** Các bài kiểm tra cũ chạy không có mô hình; trả lại đúng trạng thái đó. */
    @After
    fun unloadModel() {
        VietnameseLanguageModel.shared = null
        SmartRewriteEngine.isEnglishWord = { false }
    }

    private fun restore(text: String) = SentenceRestorer(lm).restore(text, SmartRewriteEngine.isEnglishWord).text

    @Test
    fun accentsFollowTheWholeSentence() {
        assertEquals("tối nay ăn cơm ở nhà", restore("toi nay an com o nha"))
        assertEquals("đặt bàn cho 4 người", restore("dat ban cho 4 nguoi"))
        assertEquals("cảm ơn bạn nhiều nhé", restore("cam on ban nhieu nhe"))
    }

    @Test
    fun unitsSizesAndEnglishStayAsTyped() {
        assertTrue(restore("lay cho em size M").endsWith("M"))
        assertTrue(restore("mua 1 kg cam").contains("1 kg"))
        assertTrue(restore("gui file cho anh").contains("file"))
    }

    @Test
    fun wholeSentenceIsOfferedOnlyWhenItHelps() {
        assertNotNull(SmartRewriteEngine.suggestWholeSentence("toi nay an com o nha"))
        assertNull(SmartRewriteEngine.suggestWholeSentence("Tối nay ăn cơm ở nhà"))
        assertNull(SmartRewriteEngine.suggestWholeSentence("please send the report"))
        assertNull(SmartRewriteEngine.suggestWholeSentence("toi nay"))
    }

    @Test
    fun repliesAnswerTheMessageOrStaySilent() {
        val ask = ReplyComposer.compose("Anh ơi chiều nay 3 giờ họp được không?", 0)
        assertTrue(ask.options.isNotEmpty())
        val otp = ReplyComposer.compose("Ma OTP cua ban la 482913. Khong chia se ma nay.", 0)
        assertTrue("Không được gợi ý trả lời mã OTP", otp.options.isEmpty())
        assertNotNull(otp.note)
    }

    @Test
    fun privateTextNeverLeavesThePhone() {
        assertTrue(SensitiveText.isSensitive("Mã xác thực của bạn là 482913"))
        assertFalse(SensitiveText.isSensitive("Chiều nay 3 giờ họp nhé"))
    }

    @Test
    fun nextWordsComeFromRealPhrases() {
        assertTrue(DictionaryManager.predictNextWords("chúc").any { it == "mừng" || it == "bạn" || it == "em" })
        assertTrue(DictionaryManager.predictNextWords("ơn", secondLastWord = "cảm").isNotEmpty())
        assertEquals(4, DictionaryManager.predictNextWords("").size)
    }

    @Test
    fun spokenPunctuationBecomesRealMarks() {
        assertEquals("anh ơi, mấy giờ họp?", SpokenPunctuation.apply("anh ơi dấu phẩy mấy giờ họp chấm hỏi"))
        assertEquals("em tới rồi. Chờ em chút", SpokenPunctuation.apply("em tới rồi dấu chấm chờ em chút"))
        assertEquals("gạch đầu dòng\nMua rau", SpokenPunctuation.apply("gạch đầu dòng xuống dòng mua rau"))
        assertEquals("tối nay ăn lẩu", SpokenPunctuation.apply("tối nay ăn lẩu"))
    }

    @Test
    fun oneSlabKeepsEveryLayoutTheSameHeight() {
        val m = KeyboardMetrics.compute(
            windowHeightDp = 792f, isLandscape = false, preferredKeyHeightDp = 46, preferredBottomSpacerDp = 42, wantNumberRow = true,
            wantNumberRowLandscape = false, wantQuickRow = false, landscapeSharePct = 55, oneSlab = true, twoRows = true
        )
        val even = 4 * (m.evenRowHeightDp(4) + m.rowGapDp) + KeyboardMetrics.STAGE_TAIL_DP + m.barGapDp
        assertEquals(m.stageHeightDp, even, 0.01f)
        assertTrue(m.totalHeightDp <= 792f * KeyboardMetrics.PORTRAIT_MAX_SHARE + 0.5f)
    }
}
