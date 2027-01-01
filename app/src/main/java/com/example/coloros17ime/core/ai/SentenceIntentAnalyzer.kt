package com.example.coloros17ime.core.ai

import java.util.Locale

/**
 * Pure-Kotlin fast on-device sentence intelligence engine (v17.0):
 * - Automatically detects sentence intent (Question, Request, Greeting, Thanks, Apology,
 *   Confirmation, Scheduling, Statement), language (Vietnamese / Accentless Vietnamese / English),
 *   teencode/typo density, and recommends the ideal AI rewrite style in <1ms.
 */
object SentenceIntentAnalyzer {

    enum class Intent(val labelVi: String) {
        QUESTION("Câu hỏi"),
        REQUEST("Nhờ hỗ trợ"),
        GREETING("Chào hỏi"),
        THANKS("Cảm ơn"),
        APOLOGY("Xin lỗi"),
        CONFIRMATION("Xác nhận"),
        SCHEDULING("Hẹn lịch / Công việc"),
        STATEMENT("Câu trần thuật")
    }

    data class SentenceAnalysis(
        val intent: Intent,
        val isLikelyQuestion: Boolean,
        val isLikelyEnglish: Boolean,
        val isAccentlessVietnamese: Boolean,
        val hasTeencodeOrTypos: Boolean,
        val isShortNote: Boolean,
        val recommendedStyle: SmartRewriteEngine.Style,
        val summaryHint: String
    )

    private val viLocale = Locale.forLanguageTag("vi-VN")

    private fun wordRegex(alternation: String): Regex =
        Regex("(?<!\\p{L})(?:$alternation)(?!\\p{L})", RegexOption.IGNORE_CASE)

    private val teencodeDetector = wordRegex(
        "ko|k|kh|hok|dc|đc|đk|mn|mng|ntn|nnao|hnay|hqua|tks|thx|vs|bt|bth|đt|dt|ms|ng|ngta|j|r|rùi|bn|bnh|cx|lun|nma|nhma|bh|bjo|đg|dg|okela|trc|trog|kbh|kbt|kco|mih|mk|mik|tui|ib|rep|sdt|sđt"
    )
    private val elongatedCharRegex = Regex("([a-zA-Zà-ỹÀ-Ỹ])\\1{2,}")
    private val duplicateWordRegex = Regex("(?<!\\p{L})(\\p{L}{2,})\\s+\\1(?!\\p{L})", RegexOption.IGNORE_CASE)

    private val viQuestionAnywhereRegex = wordRegex(
        "bao nhiêu|bao nhieu|bao giờ|bao gio|khi nào|khi nao|ở đâu|o dau|thế nào|the nao|như thế nào|nhu the nao|tại sao|tai sao|vì sao|vi sao|mấy giờ|may gio|mấy ngày|may ngay|ai vậy|cái gì|cai gi|làm sao|lam sao|ra sao|được không|duoc khong|được chưa|duoc chua|có chưa|co chua|phải không|phai khong|đúng không|dung khong|hay chưa|hay chua|hay không|hay khong|chưa nhỉ|không nhỉ|nhỉ|ntn|nnao|bn|bnh|bjo|dc ko|đc ko|đc k|dc k"
    )
    private val viQuestionEndingRegex = Regex(
        "(?<!\\p{L})(?:chưa|chua|không|khong|ko|k|à|hả|há|chứ|nhỉ|sao|đâu|dau|gì|gi|j|ạ không|được không|duoc khong|phải không|phai khong|đúng không|dung khong)[\\s.!]*$",
        RegexOption.IGNORE_CASE
    )
    private val enQuestionStartRegex = Regex(
        "^(?:what|where|when|why|how|who|whom|which|can|could|would|will|should|shall|do|does|did|is|are|was|were|have|has|had|may)\\b",
        RegexOption.IGNORE_CASE
    )

    /** "không sao đâu", "không có gì", "chẳng biết gì": they end like questions but are not. */
    private val notQuestionRegex = Regex(
        "(?<!\\p{L})(?:không|ko|k|khong|chẳng|chả|đừng)(?!\\p{L})[^?.,!]{0,24}(?:đâu|dau|gì|gi|ai|sao|nào)(?: (?:đâu|ạ|nhé|nha|bạn|em|anh|chị|cả|hết|mà))*[\\s.!]*$",
        RegexOption.IGNORE_CASE
    )

    fun isVietnameseQuestion(text: String): Boolean {
        val lower = text.trim().lowercase(viLocale)
        if (lower.endsWith("?")) return true
        if (notQuestionRegex.containsMatchIn(lower)) return false
        val clean = lower.replace(Regex("(?:\\s+(?:ạ|vậy|thế|bạn|em|anh|chị|con|mẹ|bố|shop|nhỉ|ơi|nè|đấy|đó))+[\\s.!]*$"), "")
        return viQuestionAnywhereRegex.containsMatchIn(lower) ||
            (lower.contains(' ') && (viQuestionEndingRegex.containsMatchIn(lower) || viQuestionEndingRegex.containsMatchIn(clean)))
    }

    private val greetingRegex = wordRegex("xin chào|chào bạn|chào anh|chào chị|chào em|chào mọi người|chào buổi|alo|hello|hi|hey|good morning|good evening|chao ban|chao anh|chao chi|chao em")
    private val thanksRegex = wordRegex("cảm ơn|cám ơn|cam on|tks|thx|thanks|thank you|biết ơn|đa tạ")
    private val apologyRegex = wordRegex("xin lỗi|xin loi|sorry|thành thật xin lỗi|mong .{0,12}thông cảm")
    private val confirmationRegex = wordRegex("ok|oke|okie|okela|được rồi|được ạ|vâng|dạ vâng|đã rõ|đã nhận|xác nhận|nhất trí|đồng ý|chốt|duoc roi|da nhan|xac nhan|confirmed|agreed|got it|sure|sounds good")
    private val requestRegex = wordRegex("nhờ|giúp|hỗ trợ|vui lòng|làm ơn|gửi giúp|gửi cho|cho mình|cho em|cho tôi|xem giúp|check giúp|kiểm tra giúp|giup minh|gui giup|cho em hoi|please|could you|can you|help me")
    private val schedulingRegex = wordRegex("hẹn|họp|lịch|gặp nhau|báo giá|báo cáo|hợp đồng|chuyển khoản|thanh toán|xin nghỉ|nghỉ phép|nghỉ ốm|deadline|meeting|schedule|report|invoice|bao gia|bao cao|xin nghi|hen gap|chuyen khoan")

    private val accentlessViMarkers = setOf(
        "khong", "duoc", "nguoi", "hom", "nay", "ngay", "cam", "xin", "loi", "chao",
        "ban", "anh", "chi", "minh", "toi", "dang", "lam", "viec", "gui", "giup",
        "thong", "tin", "bao", "gia", "cao", "chua", "roi", "nhieu", "rat", "dep",
        "ngon", "chuc", "mung", "hen", "gap", "lai", "nha", "com", "nuoc", "di",
        "ve", "cho", "voi", "cua", "nhung", "thi", "ma", "neu", "vi", "tai",
        "sao", "dau", "nao", "the", "gio", "phut", "sang", "trua", "chieu", "toi",
        "tuan", "thang", "nam", "tien", "hang", "mua", "dat", "xem", "kiem", "tra",
        "xac", "nhan", "hoan", "thanh", "nghi", "om", "ban", "hop", "lich", "sdt"
    )

    private val englishCommonMarkers = setOf(
        "the", "is", "are", "was", "were", "have", "has", "had", "will", "would",
        "could", "should", "can", "please", "thank", "thanks", "sorry", "hello",
        "hi", "meeting", "tomorrow", "today", "send", "check", "update", "project",
        "email", "schedule", "time", "good", "morning", "afternoon", "evening",
        "you", "your", "we", "our", "this", "that", "with", "from", "for", "about",
        "what", "when", "where", "how", "why", "need", "want", "let", "know"
    )

    fun analyze(rawText: String): SentenceAnalysis {
        val text = rawText.trim()
        if (text.isEmpty()) {
            return SentenceAnalysis(
                intent = Intent.STATEMENT,
                isLikelyQuestion = false,
                isLikelyEnglish = false,
                isAccentlessVietnamese = false,
                hasTeencodeOrTypos = false,
                isShortNote = false,
                recommendedStyle = SmartRewriteEngine.Style.GRAMMAR,
                summaryHint = "Sẵn sàng phân tích"
            )
        }

        val lowerRaw = text.lowercase(viLocale)
        val lower = elongatedCharRegex.replace(lowerRaw) { it.groupValues[1] }
        val tokens = lower.split(Regex("[^\\p{L}0-9']+")).filter { it.isNotEmpty() }
        val wordCount = tokens.size
        val hasViDiacritics = lower.any { it.code > 127 }

        val enHits = tokens.count { it in englishCommonMarkers }
        val viPlainHits = tokens.count { it in accentlessViMarkers }

        val isLikelyEnglish = !hasViDiacritics && wordCount >= 2 && enHits >= 2 && enHits > viPlainHits
        val isAccentlessVietnamese = !hasViDiacritics && !isLikelyEnglish &&
            ((wordCount >= 2 && viPlainHits >= 2) || (wordCount == 1 && viPlainHits == 1 && tokens[0].length >= 4))

        val hasTeencodeOrTypos = teencodeDetector.containsMatchIn(lower) ||
            elongatedCharRegex.containsMatchIn(text) ||
            duplicateWordRegex.containsMatchIn(text)

        val explicitQuestionMark = text.endsWith("?")
        val isLikelyQuestion = explicitQuestionMark ||
            (!isLikelyEnglish && isVietnameseQuestion(lower)) ||
            (isLikelyEnglish && enQuestionStartRegex.containsMatchIn(lower))

        val intent = when {
            apologyRegex.containsMatchIn(lower) -> Intent.APOLOGY
            thanksRegex.containsMatchIn(lower) && !isLikelyQuestion && wordCount <= 12 -> Intent.THANKS
            greetingRegex.containsMatchIn(lower) && wordCount <= 8 && !isLikelyQuestion -> Intent.GREETING
            requestRegex.containsMatchIn(lower) -> Intent.REQUEST
            isLikelyQuestion -> Intent.QUESTION
            confirmationRegex.containsMatchIn(lower) && wordCount <= 8 -> Intent.CONFIRMATION
            schedulingRegex.containsMatchIn(lower) -> Intent.SCHEDULING
            else -> Intent.STATEMENT
        }

        val isShortNote = wordCount in 2..5 &&
            !explicitQuestionMark &&
            !text.endsWith("!") &&
            (intent == Intent.SCHEDULING || intent == Intent.REQUEST || intent == Intent.APOLOGY ||
                lower.startsWith("mai ") || lower.startsWith("gửi ") || lower.startsWith("xin ") || lower.startsWith("hẹn "))

        val recommendedStyle = when {
            hasTeencodeOrTypos || isAccentlessVietnamese -> SmartRewriteEngine.Style.GRAMMAR
            isShortNote -> SmartRewriteEngine.Style.EXPAND
            intent == Intent.REQUEST || intent == Intent.APOLOGY || intent == Intent.SCHEDULING -> SmartRewriteEngine.Style.FORMAL
            intent == Intent.GREETING || intent == Intent.THANKS -> SmartRewriteEngine.Style.FRIENDLY
            wordCount >= 18 -> SmartRewriteEngine.Style.CONCISE
            else -> SmartRewriteEngine.Style.GRAMMAR
        }

        val tags = ArrayList<String>(3)
        tags.add(intent.labelVi)
        if (isLikelyEnglish) tags.add("Tiếng Anh")
        else if (isAccentlessVietnamese) tags.add("Không dấu")
        if (hasTeencodeOrTypos) tags.add("Viết tắt")
        if (isLikelyQuestion && !explicitQuestionMark) tags.add("Thiếu dấu ?")
        if (isShortNote && tags.size < 3) tags.add("Ý ngắn")

        return SentenceAnalysis(
            intent = intent,
            isLikelyQuestion = isLikelyQuestion,
            isLikelyEnglish = isLikelyEnglish,
            isAccentlessVietnamese = isAccentlessVietnamese,
            hasTeencodeOrTypos = hasTeencodeOrTypos,
            isShortNote = isShortNote,
            recommendedStyle = recommendedStyle,
            summaryHint = tags.joinToString(" · ")
        )
    }
}
