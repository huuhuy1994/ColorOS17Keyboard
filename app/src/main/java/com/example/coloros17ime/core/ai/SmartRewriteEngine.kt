package com.example.coloros17ime.core.ai

import android.os.Handler
import android.os.Looper
import com.example.coloros17ime.core.engine.VietnameseInputEngine
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Rewrites, accent restoration and quick replies.
 * - On the phone: a Vietnamese language model ([VietnameseLanguageModel]) fixes whole sentences and
 *   [ReplyComposer] answers what the message really asks. Nothing leaves the device.
 * - With the user's own Gemini key: [GeminiClient], three options per request.
 * The offline answer is always ready first, so the panel never waits for the network to show something.
 */
object SmartRewriteEngine {

    enum class Style(val label: String) {
        GRAMMAR("Sửa lỗi"),
        FORMAL("Lịch sự"),
        CONCISE("Gọn"),
        FRIENDLY("Thân mật"),
        EXPAND("Dài hơn"),
        SMART_REPLY("Trả lời")
    }

    data class RewriteResult(
        val primaryText: String,
        val alternatives: List<String>,
        val analysis: SentenceIntentAnalyzer.SentenceAnalysis,
        val engineLabel: String,
        val usedCloud: Boolean,
        val statusNote: String? = null,
        /** True while a better answer is still on its way from Gemini. */
        val partial: Boolean = false
    )

    private val viLocale = Locale.forLanguageTag("vi-VN")
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
    private val requestSeq = AtomicLong(0L)

    private val resultCache = object : LinkedHashMap<String, RewriteResult>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RewriteResult>?): Boolean =
            size > 40
    }

    private fun wordRegex(alternation: String): Regex =
        Regex("(?<!\\p{L})(?:$alternation)(?!\\p{L})", RegexOption.IGNORE_CASE)

    private val elongatedCharRegex = Regex("([a-zA-Zà-ỹÀ-Ỹ])\\1{2,}")
    private val duplicateWordRegex = Regex("(?<!\\p{L})(\\p{L}{2,})\\s+\\1(?!\\p{L})", RegexOption.IGNORE_CASE)

    private val shorthandExpansions = mapOf(
        "ko" to "không",
        "k" to "không",
        "kh" to "không",
        "hok" to "không",
        "hong" to "không",
        "khg" to "không",
        "koq" to "không",
        "dc" to "được",
        "đc" to "được",
        "đk" to "được",
        "dk" to "được",
        "mn" to "mọi người",
        "mng" to "mọi người",
        "ntn" to "như thế nào",
        "nnao" to "như nào",
        "hnay" to "hôm nay",
        "hqua" to "hôm qua",
        "hnao" to "hôm nào",
        "tks" to "cảm ơn",
        "thx" to "cảm ơn",
        "thanks" to "cảm ơn",
        "thank" to "cảm ơn",
        "vs" to "với",
        "v" to "vậy",
        "z" to "vậy",
        "bt" to "bình thường",
        "bth" to "bình thường",
        "bthg" to "bình thường",
        "đt" to "điện thoại",
        "dt" to "điện thoại",
        "sdt" to "số điện thoại",
        "sđt" to "số điện thoại",
        "ms" to "mới",
        "ng" to "người",
        "ngta" to "người ta",
        "j" to "gì",
        "r" to "rồi",
        "rùi" to "rồi",
        "ròi" to "rồi",
        "bn" to "bao nhiêu",
        "bnh" to "bao nhiêu",
        "bnhiu" to "bao nhiêu",
        "ck" to "chuyển khoản",
        "stk" to "số tài khoản",
        "cx" to "cũng",
        "cg" to "cũng",
        "lun" to "luôn",
        "luon" to "luôn",
        "nma" to "nhưng mà",
        "nhma" to "nhưng mà",
        "nhg" to "nhưng",
        "bh" to "bao giờ",
        "bjo" to "bây giờ",
        "bgio" to "bây giờ",
        "đg" to "đang",
        "dg" to "đang",
        "trc" to "trước",
        "trog" to "trong",
        "trg" to "trong",
        "kbh" to "không bao giờ",
        "kbt" to "không biết",
        "kco" to "không có",
        "mih" to "mình",
        "mk" to "mình",
        "mik" to "mình",
        "tui" to "tôi",
        "cty" to "công ty",
        "nv" to "nhân viên",
        "sp" to "sản phẩm",
        "sl" to "số lượng",
        "kq" to "kết quả",
        "tl" to "trả lời",
        "rep" to "trả lời",
        "ib" to "nhắn tin riêng",
        "inb" to "nhắn tin riêng",
        "cf" to "cà phê",
        "cafe" to "cà phê",
        "đh" to "đồng hồ",
        "ny" to "người yêu",
        "gd" to "gia đình",
        "gđ" to "gia đình",
        "hđ" to "hợp đồng",
        "tg" to "thời gian",
        "tgian" to "thời gian",
        "tbinh" to "trung bình",
        "t2" to "thứ Hai",
        "t3" to "thứ Ba",
        "t4" to "thứ Tư",
        "t5" to "thứ Năm",
        "t6" to "thứ Sáu",
        "t7" to "thứ Bảy",
        "cn" to "Chủ Nhật",
        "wa" to "quá",
        "qá" to "quá",
        "wá" to "quá",
        "nhiu" to "nhiều",
        "nhìu" to "nhiều",
        "iu" to "yêu",
        "bik" to "biết",
        "bit" to "biết",
        "bít" to "biết",
        "hỉu" to "hiểu",
        "nt" to "nhắn tin",
        "nc" to "nói chuyện",
        "đag" to "đang",
        "okela" to "được rồi",
        "okla" to "được rồi",
        "m" to "mình",
        "uh" to "ừ",
        "uhm" to "ừm",
        "uk" to "ừ",
        "ukm" to "ừm",
        "thui" to "thôi",
        "thoai" to "thôi"
    )

    private val accentlessPhraseRestorations: List<Pair<Regex, String>> = listOf(
        "cam on ban" to "cảm ơn bạn",
        "cam on anh" to "cảm ơn anh",
        "cam on chi" to "cảm ơn chị",
        "cam on nhieu" to "cảm ơn nhiều",
        "cam on" to "cảm ơn",
        "xin loi" to "xin lỗi",
        "xin chao" to "xin chào",
        "chao ban" to "chào bạn",
        "chao anh" to "chào anh",
        "chao chi" to "chào chị",
        "chao em" to "chào em",
        "chao buoi sang" to "chào buổi sáng",
        "chuc ngu ngon" to "chúc ngủ ngon",
        "chuc mung" to "chúc mừng",
        "hen gap lai" to "hẹn gặp lại",
        "hom nay" to "hôm nay",
        "hom qua" to "hôm qua",
        "ngay mai" to "ngày mai",
        "buoi sang" to "buổi sáng",
        "buoi trua" to "buổi trưa",
        "buoi chieu" to "buổi chiều",
        "buoi toi" to "buổi tối",
        "cuoi tuan" to "cuối tuần",
        "tuan nay" to "tuần này",
        "tuan sau" to "tuần sau",
        "bay gio" to "bây giờ",
        "bao gio" to "bao giờ",
        "bao nhieu" to "bao nhiêu",
        "nhu the nao" to "như thế nào",
        "the nao" to "thế nào",
        "o dau" to "ở đâu",
        "duoc khong" to "được không",
        "duoc chua" to "được chưa",
        "duoc roi" to "được rồi",
        "khong co gi" to "không có gì",
        "khong co" to "không có",
        "khong duoc" to "không được",
        "khong biet" to "không biết",
        "khong sao" to "không sao",
        "moi nguoi" to "mọi người",
        "cong viec" to "công việc",
        "di lam" to "đi làm",
        "di choi" to "đi chơi",
        "ve nha" to "về nhà",
        "an com" to "ăn cơm",
        "uong ca phe" to "uống cà phê",
        "giup minh" to "giúp mình",
        "giup em" to "giúp em",
        "cho em hoi" to "cho em hỏi",
        "cho minh hoi" to "cho mình hỏi",
        "gui anh" to "gửi anh",
        "gui chi" to "gửi chị",
        "gui ban" to "gửi bạn",
        "bao gia" to "báo giá",
        "bao cao" to "báo cáo",
        "hop dong" to "hợp đồng",
        "chuyen khoan" to "chuyển khoản",
        "tai khoan" to "tài khoản",
        "so dien thoai" to "số điện thoại",
        "dien thoai" to "điện thoại",
        "dia chi" to "địa chỉ",
        "thong tin" to "thông tin",
        "xac nhan" to "xác nhận",
        "hoan thanh" to "hoàn thành",
        "kiem tra" to "kiểm tra",
        "xin nghi" to "xin nghỉ",
        "nghi om" to "nghỉ ốm",
        "nghi phep" to "nghỉ phép",
        "nhan tin" to "nhắn tin",
        "goi dien" to "gọi điện",
        "khach hang" to "khách hàng",
        "van phong" to "văn phòng",
        "rat nhieu" to "rất nhiều",
        "tuyet voi" to "tuyệt vời"
    ).map { (plain, vi) -> wordRegex(Regex.escape(plain)) to vi }

    private val accentlessSingleWordMap = mapOf(
        "khong" to "không",
        "duoc" to "được",
        "nguoi" to "người",
        "chua" to "chưa",
        "roi" to "rồi",
        "nhieu" to "nhiều",
        "minh" to "mình",
        "ban" to "bạn",
        "dang" to "đang",
        "viec" to "việc",
        "ngay" to "ngày",
        "tuan" to "tuần",
        "thang" to "tháng",
        "gui" to "gửi",
        "giup" to "giúp",
        "chao" to "chào",
        "nhe" to "nhé",
        "nha" to "nha"
    )

    /** Written by the settings: hoà/khoẻ (new) or hòa/khỏe (old). */
    @Volatile var newToneStyle = true

    /** Words of the English dictionary, so "meeting" is left alone. */
    @Volatile var isEnglishWord: (String) -> Boolean = { false }

    fun rewriteOffline(input: String, style: Style, variationIndex: Int = 0): String =
        rewriteOfflineDetailed(input, style, variationIndex).primaryText

    fun rewriteOfflineDetailed(input: String, style: Style, variationIndex: Int = 0): RewriteResult {
        val trimmed = input.trim()
        val analysis = SentenceIntentAnalyzer.analyze(trimmed)
        if (trimmed.isEmpty()) return RewriteResult("", emptyList(), analysis, ON_PHONE, false)

        if (style == Style.SMART_REPLY) {
            if (analysis.isLikelyEnglish) {
                val replies = englishReplies(analysis)
                return RewriteResult(replies.first(), replies, analysis, ON_PHONE, false)
            }
            val readable = restoreSentence(trimmed, analysis)
            val replies = ReplyComposer.compose(readable, variationIndex)
            val options = replies.options.map { tone(it) }
            return RewriteResult(options.firstOrNull().orEmpty(), options, analysis, ON_PHONE, false, replies.note)
        }

        val cleaned = normalizeGrammarAndPunctuation(trimmed, analysis)
        val after = if (analysis.isLikelyEnglish) analysis else SentenceIntentAnalyzer.analyze(cleaned)
        val options = when (style) {
            Style.GRAMMAR -> listOf(cleaned)
            Style.FORMAL -> if (analysis.isLikelyEnglish) listOf(englishFormal(cleaned, analysis)) else OfflineStyles.formal(cleaned, after)
            Style.CONCISE -> OfflineStyles.concise(cleaned)
            Style.FRIENDLY -> OfflineStyles.friendly(cleaned, analysis.isLikelyEnglish)
            else -> if (analysis.isLikelyEnglish) englishExpanded(cleaned) else OfflineStyles.expand(cleaned, after)
        }.map { tone(it) }.distinct()
        val shift = (variationIndex % options.size + options.size) % options.size
        val ordered = options.drop(shift) + options.take(shift)
        val note = if (style == Style.CONCISE && ordered.first() == tone(cleaned) && ordered.size == 1) "Câu này đã gọn rồi" else null
        return RewriteResult(ordered.first(), ordered, analysis, ON_PHONE, false, note)
    }

    /** Accents and shorthand for the sentence being typed, or null when there is nothing worth offering. */
    fun suggestWholeSentence(sentence: String): String? {
        val lm = VietnameseLanguageModel.shared ?: return null
        val text = sentence.trim()
        val letters = Regex("\\p{L}+").findAll(text).map { it.value }.toList()
        if (letters.size < 3 || letters.size > 40) return null
        if (letters.count { VietnameseText.hasAccent(it) } * 3 > letters.size) return null
        if (SentenceIntentAnalyzer.analyze(text).isLikelyEnglish) return null
        val r = SentenceRestorer(lm).restore(text, isEnglishWord)
        if (r.changedWords < 2 || r.changedWords * 2 < r.totalWords) return null
        return tone(r.text)
    }

    private const val ON_PHONE = "✦ AI trong máy"

    private fun tone(text: String): String = Regex("\\p{L}+").replace(text) { m ->
        val w = m.value
        if (w.length >= 2 && VietnameseText.hasAccent(w)) VietnameseInputEngine.applyToneStyle(w, newToneStyle) else w
    }

    fun rewriteAsync(
        input: String,
        style: Style,
        optionalGeminiApiKey: String,
        onResult: (String) -> Unit
    ) {
        rewriteDetailedAsync(input, style, optionalGeminiApiKey, variationIndex = 0) { res ->
            if (!res.partial) onResult(res.primaryText)
        }
    }

    /**
     * Calls back once with the on-phone answer; when a key is present and the text may be sent, the
     * first answer is marked [RewriteResult.partial] and a second one follows from Gemini.
     */
    fun rewriteDetailedAsync(
        input: String,
        style: Style,
        optionalGeminiApiKey: String,
        variationIndex: Int = 0,
        allowCloud: Boolean = true,
        onResult: (RewriteResult) -> Unit
    ) {
        val cleanedInput = input.trim()
        val token = requestSeq.incrementAndGet()
        val offline = try {
            rewriteOfflineDetailed(cleanedInput, style, variationIndex)
        } catch (_: Exception) {
            RewriteResult(cleanedInput, listOf(cleanedInput), SentenceIntentAnalyzer.analyze(cleanedInput), ON_PHONE, false)
        }

        val key = optionalGeminiApiKey.trim()
        if (key.isEmpty() || cleanedInput.isEmpty() || !allowCloud) {
            onResult(offline)
            return
        }
        if (SensitiveText.isSensitive(cleanedInput)) {
            onResult(offline.copy(statusNote = offline.statusNote ?: "Có mã hoặc số riêng tư nên không gửi lên Gemini"))
            return
        }

        val cacheKey = "${cleanedInput.lowercase(viLocale)}|${style.name}|$variationIndex|${key.hashCode()}"
        synchronized(resultCache) { resultCache[cacheKey] }?.let { onResult(it); return }

        onResult(offline.copy(partial = true))
        executor.execute {
            if (requestSeq.get() != token) return@execute
            val startMs = System.currentTimeMillis()
            val answer = GeminiClient.ask(
                apiKey = key,
                system = GeminiPrompts.system(style, newToneStyle),
                user = GeminiPrompts.user(cleanedInput, style, offline.analysis, variationIndex),
                count = if (style == Style.GRAMMAR) 1 else 3,
                preferSmart = style != Style.GRAMMAR && style != Style.CONCISE
            )
            val final = if (answer.failure == null) {
                val seconds = ((System.currentTimeMillis() - startMs) / 100L) / 10.0
                RewriteResult(
                    answer.options.first(), answer.options, offline.analysis,
                    "✦ ${GeminiClient.modelName(answer.model)} · ${seconds}s", true
                ).also { synchronized(resultCache) { resultCache[cacheKey] = it } }
            } else {
                offline.copy(statusNote = "${answer.failure.message}. Đang dùng AI trong máy")
            }
            mainHandler.post { if (requestSeq.get() == token) onResult(final) }
        }
    }

    /** Checks a freshly pasted key and says which model answers. Blocking. */
    fun testKey(apiKey: String): String {
        val answer = GeminiClient.ask(apiKey.trim(), "Trả lời bằng JSON.", "Viết một lời chào ngắn bằng tiếng Việt.", 1, preferSmart = false)
        return if (answer.failure == null) "Khóa dùng được, đang chạy ${GeminiClient.modelName(answer.model)}" else answer.failure.message
    }

    fun clearCache() {
        synchronized(resultCache) { resultCache.clear() }
    }

    private fun normalizeGrammarAndPunctuation(
        text: String,
        analysis: SentenceIntentAnalyzer.SentenceAnalysis
    ): String {
        var working = elongatedCharRegex.replace(text) { m -> m.groupValues[1] }
        val model = VietnameseLanguageModel.shared
        if (model != null && !analysis.isLikelyEnglish) {
            return punctuate(SentenceRestorer(model).restore(duplicateWordRegex.replace(working, "$1"), isEnglishWord).text, analysis)
        }

        if (analysis.isAccentlessVietnamese) {
            for ((regex, replacement) in accentlessPhraseRestorations) {
                working = regex.replace(working, replacement)
            }
        }

        val tokens = working.replace(Regex("\\s+"), " ").split(" ")
        val expanded = tokens.map { token ->
            val lead = token.takeWhile { !it.isLetterOrDigit() }
            val trail = token.takeLastWhile { !it.isLetterOrDigit() }
            val core = token.removePrefix(lead).removeSuffix(trail)
            val coreLower = core.lowercase(viLocale)
            val mapped = shorthandExpansions[coreLower]
                ?: if (analysis.isAccentlessVietnamese) accentlessSingleWordMap[coreLower] else null
            if (mapped != null) {
                val cased = if (core.firstOrNull()?.isUpperCase() == true) {
                    mapped.replaceFirstChar { it.uppercase(viLocale) }
                } else mapped
                "$lead$cased$trail"
            } else token
        }.joinToString(" ")
        return punctuate(expanded, analysis)
    }

    /** The message as its sender meant it, without touching its punctuation. */
    private fun restoreSentence(text: String, analysis: SentenceIntentAnalyzer.SentenceAnalysis): String {
        val model = VietnameseLanguageModel.shared ?: return normalizeGrammarAndPunctuation(text, analysis)
        return SentenceRestorer(model).restore(text, isEnglishWord).text
    }

    private fun punctuate(text: String, analysis: SentenceIntentAnalyzer.SentenceAnalysis): String {
        var fixed = duplicateWordRegex.replace(text, "$1")
            .replace(Regex("\\s+([,.;:!?])"), "$1")
            .replace(Regex("([,.;:!?])([^\\s0-9.,!?;:])"), "$1 $2")
            .replace(Regex("\\s{2,}"), " ")
            .trim()

        val sb = StringBuilder(fixed.length)
        var capNext = true
        for (ch in fixed) {
            if (capNext && ch.isLetter()) {
                sb.append(ch.toString().uppercase(viLocale))
                capNext = false
            } else {
                sb.append(ch)
                if (ch in setOf('.', '!', '?', '\n')) capNext = true
            }
        }
        fixed = sb.toString()

        val question = analysis.isLikelyQuestion || (!analysis.isLikelyEnglish && SentenceIntentAnalyzer.isVietnameseQuestion(fixed))
        if (fixed.isNotEmpty() && fixed.last().isLetterOrDigit()) {
            fixed += if (question) "?" else "."
        } else if (question && fixed.endsWith(".")) {
            fixed = fixed.dropLast(1) + "?"
        }
        return fixed
    }

    private fun englishFormal(cleaned: String, analysis: SentenceIntentAnalyzer.SentenceAnalysis): String {
        val body = cleaned.trimEnd('.', '!', '?')
        return when (analysis.intent) {
            SentenceIntentAnalyzer.Intent.QUESTION -> "Could you please let me know: ${body.replaceFirstChar { it.lowercase() }}?"
            SentenceIntentAnalyzer.Intent.REQUEST -> "Could you kindly assist with this: ${body.replaceFirstChar { it.lowercase() }}? Thank you in advance."
            else -> "$body. Thank you very much."
        }
    }

    private fun englishExpanded(cleaned: String): List<String> {
        val core = cleaned.trimEnd('.', '!', '?')
        return listOf(
            "Hi, I'm reaching out about $core. Please let me know if you need any further details.",
            "Hi there, just a quick note regarding: $core. Please let me know your thoughts!",
            "Hello, I wanted to follow up on: $core. Looking forward to your reply."
        )
    }

    private fun englishReplies(analysis: SentenceIntentAnalyzer.SentenceAnalysis): List<String> = when (analysis.intent) {
        SentenceIntentAnalyzer.Intent.QUESTION -> listOf(
            "Yes, sounds good! Let me check and confirm shortly.",
            "Could you share a bit more detail on that?",
            "I'm a bit tied up right now. I'll get back to you soon!"
        )
        SentenceIntentAnalyzer.Intent.THANKS -> listOf(
            "You're very welcome! Happy to help anytime. 😊",
            "No problem at all!",
            "Glad I could help. Let me know if you need anything else."
        )
        SentenceIntentAnalyzer.Intent.APOLOGY -> listOf(
            "No worries at all, totally understand!",
            "It's completely fine, take your time.",
            "No problem, thanks for letting me know!"
        )
        else -> listOf(
            "Got it, thank you for the update!",
            "Sounds great, I'll follow up on this.",
            "Thanks for letting me know. Let's discuss more soon."
        )
    }
}
