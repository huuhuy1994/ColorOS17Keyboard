package com.example.coloros17ime.core.ai

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Comprehensive AI Rewrite, Sentence Understanding & Smart Reply Engine (v17.0):
 * - 6 modes: Sửa lỗi (GRAMMAR), Lịch sự (FORMAL), Gọn gàng (CONCISE),
 *   Thân thiện (FRIENDLY), Mở rộng (EXPAND), Trả lời nhanh (SMART_REPLY).
 * - Deep Offline AI + Production Gemini Cloud AI (Anti-race Token, 40-entry LRU Cache, Auto-Fallback).
 * - Uses Android ICU + OpenJDK-universal (?<!\p{L})...(?!\p{L}) boundaries (zero crashes).
 */
object SmartRewriteEngine {

    enum class Style(val label: String) {
        GRAMMAR("Sửa lỗi"),
        FORMAL("Lịch sự"),
        CONCISE("Gọn gàng"),
        FRIENDLY("Thân thiện"),
        EXPAND("Mở rộng"),
        SMART_REPLY("Trả lời")
    }

    data class RewriteResult(
        val primaryText: String,
        val alternatives: List<String>,
        val analysis: SentenceIntentAnalyzer.SentenceAnalysis,
        val engineLabel: String,
        val usedCloud: Boolean,
        val statusNote: String? = null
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

    private val fillerPatterns = listOf(
        wordRegex("thực sự là|thật sự là|kiểu như là|nói chung là|cơ bản là|thật ra thì|thực ra thì|kiểu là|đại loại là|nói thật là|tính ra thì|thấy kiểu"),
        wordRegex("ấy mà|nhỉ|nhé ạ|cơ mà|kiểu vậy")
    )

    private val formalAloRegex = wordRegex("alo|ê|này|ơi này")
    private val formalOkRegex = wordRegex("ok|oke|okie|okela")
    private val formalNheRegex = wordRegex("nhé|nha|hen|nhá")
    private val formalSelfRegex = wordRegex("tui")

    fun rewriteOffline(input: String, style: Style, variationIndex: Int = 0): String =
        rewriteOfflineDetailed(input, style, variationIndex).primaryText

    fun rewriteOfflineDetailed(input: String, style: Style, variationIndex: Int = 0): RewriteResult {
        val trimmed = input.trim()
        val analysis = SentenceIntentAnalyzer.analyze(trimmed)
        if (trimmed.isEmpty()) {
            return RewriteResult("", emptyList(), analysis, "✦ AI Ngoại tuyến", false)
        }

        val cleaned = normalizeGrammarAndPunctuation(trimmed, analysis)
        val seed = (variationIndex % 3 + 3) % 3

        return when (style) {
            Style.GRAMMAR -> RewriteResult(cleaned, listOf(cleaned), analysis, "✦ AI Ngoại tuyến (Tức thì)", false)
            Style.FORMAL -> {
                val out = makeFormal(cleaned, analysis, seed)
                RewriteResult(out, listOf(out), analysis, "✦ AI Ngoại tuyến (Tức thì)", false)
            }
            Style.CONCISE -> {
                val out = makeConcise(cleaned, analysis)
                RewriteResult(out, listOf(out), analysis, "✦ AI Ngoại tuyến (Tức thì)", false)
            }
            Style.FRIENDLY -> {
                val out = makeFriendly(cleaned, analysis, seed)
                RewriteResult(out, listOf(out), analysis, "✦ AI Ngoại tuyến (Tức thì)", false)
            }
            Style.EXPAND -> {
                val out = makeExpanded(cleaned, analysis, seed)
                RewriteResult(out, listOf(out), analysis, "✦ AI Ngoại tuyến (Tức thì)", false)
            }
            Style.SMART_REPLY -> {
                val replies = generateSmartRepliesOffline(cleaned, analysis, seed)
                RewriteResult(replies.firstOrNull() ?: cleaned, replies, analysis, "✦ Trả lời nhanh Ngoại tuyến", false)
            }
        }
    }

    fun rewriteAsync(
        input: String,
        style: Style,
        optionalGeminiApiKey: String,
        onResult: (String) -> Unit
    ) {
        rewriteDetailedAsync(input, style, optionalGeminiApiKey, variationIndex = 0) { res ->
            onResult(res.primaryText)
        }
    }

    fun rewriteDetailedAsync(
        input: String,
        style: Style,
        optionalGeminiApiKey: String,
        variationIndex: Int = 0,
        onResult: (RewriteResult) -> Unit
    ) {
        val cleanedInput = input.trim()
        val token = requestSeq.incrementAndGet()
        val offline = try {
            rewriteOfflineDetailed(cleanedInput, style, variationIndex)
        } catch (_: Exception) {
            RewriteResult(cleanedInput, listOf(cleanedInput), SentenceIntentAnalyzer.analyze(cleanedInput), "✦ AI Ngoại tuyến", false)
        }

        val key = optionalGeminiApiKey.trim()
        if (key.isEmpty() || cleanedInput.isEmpty()) {
            onResult(offline)
            return
        }

        val cacheKey = "${cleanedInput.lowercase(viLocale)}|${style.name}|$variationIndex|${key.hashCode()}"
        synchronized(resultCache) {
            resultCache[cacheKey]?.let { cached ->
                onResult(cached)
                return
            }
        }

        executor.execute {
            val startMs = System.currentTimeMillis()
            val (cloudText, usedModel, errorHint) = tryGeminiWithFallback(
                text = cleanedInput,
                style = style,
                analysis = offline.analysis,
                variationIndex = variationIndex,
                apiKey = key
            )
            if (requestSeq.get() != token) return@execute

            val finalResult = if (!cloudText.isNullOrBlank()) {
                val elapsedSec = ((System.currentTimeMillis() - startMs) / 100L) / 10.0
                val modelShort = if (usedModel.contains("lite")) "Gemini 2.5 Lite" else "Gemini 2.5 Flash"
                if (style == Style.SMART_REPLY) {
                    val parsedReplies = parseSmartReplyLines(cloudText).ifEmpty { offline.alternatives }
                    RewriteResult(parsedReplies.first(), parsedReplies, offline.analysis, "✦ $modelShort · ${elapsedSec}s", true)
                } else {
                    val cleanedCloud = cloudText.trim().removeSurrounding("\"")
                    RewriteResult(cleanedCloud, listOf(cleanedCloud), offline.analysis, "✦ $modelShort · ${elapsedSec}s", true)
                }
            } else {
                offline.copy(statusNote = errorHint)
            }

            if (finalResult.usedCloud) {
                synchronized(resultCache) { resultCache[cacheKey] = finalResult }
            }
            mainHandler.post {
                if (requestSeq.get() == token) onResult(finalResult)
            }
        }
    }

    fun clearCache() {
        synchronized(resultCache) { resultCache.clear() }
    }

    private fun normalizeGrammarAndPunctuation(
        text: String,
        analysis: SentenceIntentAnalyzer.SentenceAnalysis
    ): String {
        var working = elongatedCharRegex.replace(text) { m -> m.groupValues[1] }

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

        var fixed = duplicateWordRegex.replace(expanded, "$1")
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

        if (fixed.isNotEmpty() && fixed.last().isLetterOrDigit()) {
            fixed += if (analysis.isLikelyQuestion) "?" else "."
        } else if (analysis.isLikelyQuestion && fixed.endsWith(".")) {
            fixed = fixed.dropLast(1) + "?"
        }
        return fixed
    }

    private fun makeFormal(
        cleaned: String,
        analysis: SentenceIntentAnalyzer.SentenceAnalysis,
        seed: Int
    ): String {
        if (analysis.isLikelyEnglish) {
            val body = cleaned.trimEnd('.', '!')
            return when (analysis.intent) {
                SentenceIntentAnalyzer.Intent.QUESTION -> "Could you please let me know: ${body.replaceFirstChar { it.lowercase() }}"
                SentenceIntentAnalyzer.Intent.REQUEST -> "Could you kindly assist with this: ${body.replaceFirstChar { it.lowercase() }}? Thank you in advance."
                else -> "$body. Thank you very much."
            }
        }

        var s = cleaned
            .replace(formalAloRegex, "Xin chào")
            .replace(formalOkRegex, "Vâng, đã rõ")
            .replace(formalNheRegex, "ạ")
            .replace(formalSelfRegex, "em")
            .replace(Regex("\\s{2,}"), " ")
            .trim()

        val lower = s.lowercase(viLocale)
        return when (analysis.intent) {
            SentenceIntentAnalyzer.Intent.QUESTION -> {
                val core = s.trimEnd('?', '.', '!').replaceFirstChar { it.lowercase(viLocale) }
                val politeCore = if (core.endsWith(" ạ") || core.endsWith(" ạ?")) core else "$core ạ"
                when (seed) {
                    1 -> "Anh/chị cho em hỏi thêm: $politeCore?"
                    2 -> "Phiền anh/chị xác nhận giúp em: $politeCore?"
                    else -> if (lower.startsWith("dạ") || lower.startsWith("em chào")) s else "Dạ cho em hỏi, $politeCore?"
                }
            }
            SentenceIntentAnalyzer.Intent.REQUEST -> {
                val core = s.trimEnd('.', '!', '?')
                val withPolite = if (core.lowercase(viLocale).endsWith("ạ")) core else "$core ạ"
                when (seed) {
                    1 -> "Nhờ anh/chị hỗ trợ giúp em: ${withPolite.replaceFirstChar { it.lowercase(viLocale) }}. Trân trọng cảm ơn!"
                    2 -> "Dạ phiền anh/chị xem xét giúp em: ${withPolite.replaceFirstChar { it.lowercase(viLocale) }}. Em cảm ơn anh/chị!"
                    else -> if (lower.startsWith("dạ")) "$withPolite. Em cảm ơn ạ!" else "Dạ $withPolite. Em xin cảm ơn anh/chị ạ!"
                }
            }
            SentenceIntentAnalyzer.Intent.APOLOGY -> {
                val core = s.trimEnd('.', '!')
                when (seed) {
                    1 -> "Em chân thành xin lỗi về sự bất tiện này. $core. Mong anh/chị thông cảm giúp em ạ!"
                    2 -> "$core. Em sẽ khắc phục ngay và phản hồi sớm nhất ạ."
                    else -> "Dạ em rất xin lỗi anh/chị. $core ạ."
                }
            }
            SentenceIntentAnalyzer.Intent.THANKS -> {
                val core = s.trimEnd('.', '!')
                when (seed) {
                    1 -> "Em xin chân thành cảm ơn sự hỗ trợ của anh/chị ạ!"
                    2 -> "$core. Rất trân trọng sự giúp đỡ của anh/chị ạ!"
                    else -> "Dạ $core rất nhiều ạ!"
                }
            }
            else -> {
                if (!lower.contains("cảm ơn") && !lower.contains("trân trọng") && s.length < 90) {
                    when (seed) {
                        1 -> "$s Trân trọng cảm ơn anh/chị!"
                        2 -> "Dạ $s Xin cảm ơn ạ!"
                        else -> "$s Xin cảm ơn!"
                    }
                } else s
            }
        }
    }

    private fun makeConcise(cleaned: String, analysis: SentenceIntentAnalyzer.SentenceAnalysis): String {
        var s = cleaned
        for (pattern in fillerPatterns) s = s.replace(pattern, "")
        return normalizeGrammarAndPunctuation(s, analysis)
    }

    private fun makeFriendly(
        cleaned: String,
        analysis: SentenceIntentAnalyzer.SentenceAnalysis,
        seed: Int
    ): String {
        if (analysis.isLikelyEnglish) {
            val base = cleaned.trimEnd('.')
            return when (seed) {
                1 -> "$base! 😊"
                2 -> "Hey, ${base.replaceFirstChar { it.lowercase() }} ✨"
                else -> "$base 😊"
            }
        }
        val s = cleaned.trimEnd('.')
        val lower = s.lowercase(viLocale)
        if (s.endsWith("?") || s.endsWith("!")) {
            val emoji = when (seed) { 1 -> " ✨"; 2 -> " 😄"; else -> " 😊" }
            return "$s$emoji"
        }
        val suffix = when {
            lower.contains("cảm ơn") -> when (seed) { 1 -> " nhiều nha! 🙏✨"; 2 -> " rất nhiều nhé! ❤️"; else -> " nhé! 🙏" }
            lower.contains("chào") -> when (seed) { 1 -> " nhé! Chúc bạn ngày mới vui vẻ ✨"; 2 -> " nha! 👋😊"; else -> " nha! 👋" }
            lower.contains("chúc") -> " nhé! ✨"
            else -> when (seed) { 1 -> " nha! 😄"; 2 -> " nhé bạn! ✨"; else -> " nhé! 😊" }
        }
        return "$s$suffix"
    }

    private fun makeExpanded(
        cleaned: String,
        analysis: SentenceIntentAnalyzer.SentenceAnalysis,
        seed: Int
    ): String {
        val core = cleaned.trimEnd('.', '!', '?')
        val lower = core.lowercase(viLocale)
        if (analysis.isLikelyEnglish) {
            return when (seed) {
                1 -> "Hi there, just a quick note regarding: $core. Please let me know your thoughts!"
                2 -> "Hello, I wanted to follow up on: $core. Looking forward to your reply."
                else -> "Hi, I'm reaching out about $core. Please let me know if you need any further details."
            }
        }
        return when {
            lower.contains("nghỉ") || lower.contains("ốm") || lower.contains("bận") -> when (seed) {
                1 -> "Chào anh/chị, do lý do cá nhân nên em xin phép: ${core.replaceFirstChar { it.lowercase(viLocale) }}. Các đầu việc gấp em vẫn hỗ trợ qua tin nhắn ạ. Em cảm ơn anh/chị!"
                2 -> "Dạ em nhắn báo trước về việc ${core.replaceFirstChar { it.lowercase(viLocale) }}. Mong anh/chị thông cảm và hỗ trợ sắp xếp giúp em ạ."
                else -> "Em chào anh/chị ạ. Em xin phép nhắn báo: ${core.replaceFirstChar { it.lowercase(viLocale) }}. Em sẽ cập nhật lại tiến độ ngay khi quay lại ạ. Em cảm ơn!"
            }
            lower.contains("báo giá") || lower.contains("báo cáo") || lower.contains("gửi") -> when (seed) {
                1 -> "Em chào anh/chị, em xin gửi thông tin liên quan đến ${core.replaceFirstChar { it.lowercase(viLocale) }}. Anh/chị xem qua và phản hồi nếu cần điều chỉnh thêm nhé ạ."
                2 -> "Dạ gửi anh/chị cập nhật mới nhất về ${core.replaceFirstChar { it.lowercase(viLocale) }}. Cần trao đổi thêm phần nào anh/chị cứ nhắn em ngay ạ!"
                else -> "Chào anh/chị, em vừa hoàn thiện phần ${core.replaceFirstChar { it.lowercase(viLocale) }}. Mời anh/chị kiểm tra giúp em và xác nhận lại ạ. Xin cảm ơn!"
            }
            lower.contains("hẹn") || lower.contains("họp") || lower.contains("gặp") -> when (seed) {
                1 -> "Chào bạn, mình nhắn xác nhận lại lịch: ${core.replaceFirstChar { it.lowercase(viLocale) }}. Nếu có thay đổi thời gian thì báo sớm cho mình biết nhé!"
                2 -> "Dạ em xin phép xác nhận lịch ${core.replaceFirstChar { it.lowercase(viLocale) }} ạ. Rất mong được gặp và trao đổi trực tiếp!"
                else -> "Chào bạn, mình thống nhất lịch ${core.replaceFirstChar { it.lowercase(viLocale) }} nhé. Hẹn gặp lại bạn đúng giờ!"
            }
            lower.contains("chuyển khoản") || lower.contains("thanh toán") -> when (seed) {
                1 -> "Mình đã kiểm tra thông tin: ${core.replaceFirstChar { it.lowercase(viLocale) }}. Khi nhận được bạn xác nhận lại giúp mình nhé, cảm ơn bạn!"
                else -> "Dạ em nhắn thông tin thanh toán: ${core.replaceFirstChar { it.lowercase(viLocale) }}. Anh/chị kiểm tra giúp em nhé ạ!"
            }
            else -> when (seed) {
                1 -> "Chào bạn, mình nhắn trao đổi nhanh về việc: ${core.replaceFirstChar { it.lowercase(viLocale) }}. Bạn xem qua rồi phản hồi giúp mình nhé!"
                2 -> "Dạ em xin phép cập nhật thêm: $core. Có điểm nào cần làm rõ hơn anh/chị cứ nhắn em ạ."
                else -> "Chào bạn, liên quan đến nội dung \"$core\", mình muốn trao đổi cụ thể hơn để hai bên thống nhất sớm nhé!"
            }
        }
    }

    fun generateSmartRepliesOffline(
        incomingMessage: String,
        analysis: SentenceIntentAnalyzer.SentenceAnalysis = SentenceIntentAnalyzer.analyze(incomingMessage),
        seed: Int = 0
    ): List<String> {
        if (analysis.isLikelyEnglish) {
            return when (analysis.intent) {
                SentenceIntentAnalyzer.Intent.QUESTION -> listOf(
                    "Yes, sounds good! Let me check and confirm shortly.",
                    "Could you share a bit more detail on that?",
                    "I'm a bit tied up right now — I'll get back to you soon!"
                )
                SentenceIntentAnalyzer.Intent.THANKS -> listOf(
                    "You're very welcome! Happy to help anytime. 😊",
                    "No problem at all!",
                    "Glad I could help — let me know if you need anything else."
                )
                SentenceIntentAnalyzer.Intent.APOLOGY -> listOf(
                    "No worries at all, totally understand!",
                    "It's completely fine, take your time.",
                    "No problem — thanks for letting me know!"
                )
                else -> listOf(
                    "Got it, thank you for the update!",
                    "Sounds great, I'll follow up on this.",
                    "Thanks for letting me know — let's discuss more soon."
                )
            }
        }

        val shift = seed % 2
        return when (analysis.intent) {
            SentenceIntentAnalyzer.Intent.QUESTION -> if (shift == 0) listOf(
                "Dạ được ạ, để em kiểm tra rồi báo lại anh/chị ngay nhé!",
                "Mình đồng ý nhé, bạn gửi thêm chi tiết giúp mình với!",
                "Hiện mình đang hơi bận một chút, lát nữa mình nhắn lại ngay nhé."
            ) else listOf(
                "Ok bạn nhé, mình nắm được rồi!",
                "Bạn cần gấp không, khoảng 15 phút nữa mình trả lời kỹ hơn nhé?",
                "Xin lỗi hiện mình chưa tiện nghe/xử lý, xong việc mình báo liền nha."
            )
            SentenceIntentAnalyzer.Intent.REQUEST -> listOf(
                "Dạ vâng, em nhận được rồi ạ. Em sẽ xử lý và gửi lại sớm nhất!",
                "Ok để mình hỗ trợ ngay nhé, bạn chờ mình một lát.",
                "Mình đang dở chút việc, xong mình làm ngay giúp bạn nhé!"
            )
            SentenceIntentAnalyzer.Intent.SCHEDULING -> listOf(
                "Dạ em xác nhận lịch này ạ, hẹn gặp anh/chị đúng giờ!",
                "Lịch này ổn nhé bạn, cho mình xin địa điểm / link họp với.",
                "Giờ đó mình hơi kẹt lịch, mình dời sang khung giờ khác được không ạ?"
            )
            SentenceIntentAnalyzer.Intent.THANKS -> listOf(
                "Không có gì đâu ạ, rất vui được hỗ trợ anh/chị! 😊",
                "Không có gì nha, cần gì cứ nhắn mình nhé! ✨",
                "Rất hân hạnh ạ, chúc anh/chị một ngày tốt lành!"
            )
            SentenceIntentAnalyzer.Intent.APOLOGY -> listOf(
                "Không sao đâu bạn, mình hoàn toàn thông cảm nhé!",
                "Dạ không có gì đâu ạ, anh/chị cứ thong thả xử lý nhé.",
                "Ổn mà, cảm ơn bạn đã nhắn báo sớm cho mình biết!"
            )
            SentenceIntentAnalyzer.Intent.GREETING -> listOf(
                "Chào bạn nhé! Hôm nay bạn thế nào, có việc gì cần mình hỗ trợ không? 👋",
                "Dạ em chào anh/chị ạ! Anh/chị cần trao đổi nội dung gì cứ nhắn em nhé.",
                "Hi bạn! Mình nghe đây 😊"
            )
            SentenceIntentAnalyzer.Intent.CONFIRMATION -> listOf(
                "Tuyệt vời, cảm ơn bạn đã xác nhận nhé! 👍",
                "Dạ vâng, vậy cứ thống nhất theo phương án này ạ.",
                "Ok chốt vậy nhé, có gì phát sinh mình báo nhau sớm nha!"
            )
            SentenceIntentAnalyzer.Intent.STATEMENT -> listOf(
                "Dạ em đã nắm rõ thông tin rồi ạ, cảm ơn anh/chị!",
                "Ok bạn nhé, để mình xem kỹ rồi phản hồi thêm.",
                "Cảm ơn bạn đã chia sẻ thông tin này nha! 👍"
            )
        }
    }

    private fun parseSmartReplyLines(raw: String): List<String> {
        return raw.lines()
            .map { line ->
                line.trim()
                    .replace(Regex("^(?:[0-9]+[.)]|[-*•])\\s*"), "")
                    .removeSurrounding("\"")
                    .trim()
            }
            .filter { it.length >= 4 }
            .distinct()
            .take(3)
    }

    private fun tryGeminiWithFallback(
        text: String,
        style: Style,
        analysis: SentenceIntentAnalyzer.SentenceAnalysis,
        variationIndex: Int,
        apiKey: String
    ): Triple<String?, String, String?> {
        val models = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite")
        var lastError: String? = null
        for (model in models) {
            val (result, errCode) = callGeminiModel(model, text, style, analysis, variationIndex, apiKey)
            if (!result.isNullOrBlank()) return Triple(result, model, null)
            lastError = when (errCode) {
                400, 401, 403 -> "API Key không hợp lệ — đang dùng AI ngoại tuyến"
                429 -> "API tạm quá tải (429) — đang dùng AI ngoại tuyến"
                -1 -> "Không có mạng — đang dùng AI ngoại tuyến"
                else -> "Gemini tạm bận ($errCode) — đang dùng AI ngoại tuyến"
            }
            if (errCode == 400 || errCode == 401 || errCode == 403 || errCode == -1) break
        }
        return Triple(null, "", lastError)
    }

    private fun callGeminiModel(
        model: String,
        text: String,
        style: Style,
        analysis: SentenceIntentAnalyzer.SentenceAnalysis,
        variationIndex: Int,
        apiKey: String
    ): Pair<String?, Int> {
        var conn: HttpURLConnection? = null
        return try {
            val variationHint = if (variationIndex > 0) " Hãy diễn đạt theo một cách khác tự nhiên mới mẻ (lần thử #${variationIndex + 1})." else ""
            val intentContext = "Ngữ cảnh nhận diện: ${analysis.summaryHint}."
            val instruction = when (style) {
                Style.GRAMMAR -> "$intentContext Sửa lỗi chính tả, thêm đủ dấu tiếng Việt nếu thiếu, giải mã từ viết tắt, sửa viết hoa và dấu câu (?, .) chính xác. Giữ nguyên ý và ngôn ngữ gốc.$variationHint Chỉ trả về văn bản đã sửa, không giải thích:"
                Style.FORMAL -> "$intentContext Viết lại câu sau theo văn phong lịch sự, chuyên nghiệp, tinh tế để gửi cấp trên hoặc đối tác (nếu là câu hỏi hãy hỏi lịch sự có dấu ?).$variationHint Chỉ trả về văn bản đã sửa:"
                Style.CONCISE -> "$intentContext Rút gọn câu sau thật súc tích, rõ ý, bỏ từ thừa nhưng giữ nguyên thông tin cốt lõi.$variationHint Chỉ trả về văn bản đã rút gọn:"
                Style.FRIENDLY -> "$intentContext Viết lại câu sau thật tự nhiên, thân thiện, ấm áp như nhắn tin hằng ngày (có thể thêm tối đa 1 emoji tinh tế).$variationHint Chỉ trả về văn bản đã sửa:"
                Style.EXPAND -> "$intentContext Từ ghi chú ngắn sau, hãy viết thành một tin nhắn hoàn chỉnh, mạch lạc, lịch sự để gửi ngay.$variationHint Chỉ trả về nội dung tin nhắn:"
                Style.SMART_REPLY -> "$intentContext Người khác vừa gửi tin nhắn sau. Hãy viết ĐÚNG 3 câu trả lời ngắn gọn tự nhiên (dòng 1: đồng ý/lịch sự, dòng 2: hỏi thêm/linh hoạt, dòng 3: từ chối khéo/báo bận), cùng ngôn ngữ với tin nhắn gốc.$variationHint Chỉ trả về 3 dòng, mỗi dòng 1 câu trả lời, không tiêu đề:"
            }

            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "$instruction\n$text")))))
                put("generationConfig", JSONObject().apply {
                    put("temperature", if (variationIndex > 0) 0.85 else 0.45)
                    put("maxOutputTokens", 280)
                })
            }

            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 6500
                readTimeout = 9000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(bodyJson.toString()) }
            val code = conn.responseCode
            if (code != 200) return null to code
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            val candidates = JSONObject(resp).optJSONArray("candidates") ?: return null to 500
            val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null to 500
            val out = parts.optJSONObject(0)?.optString("text")?.trim()?.takeIf { it.isNotEmpty() }
            out to 200
        } catch (_: Exception) {
            null to -1
        } finally {
            conn?.disconnect()
        }
    }
}
