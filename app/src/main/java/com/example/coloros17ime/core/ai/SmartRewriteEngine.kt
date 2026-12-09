package com.example.coloros17ime.core.ai

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Smart Rewrite & Grammar Assistant:
 * - Instant 100% offline engine with 4 styles: Fix Grammar, Polite/Formal, Concise, Friendly.
 * - Optional cloud upgrade if the user provides their own Gemini API key in Settings.
 */
object SmartRewriteEngine {

    enum class Style(val label: String) {
        GRAMMAR("Sửa lỗi"),
        FORMAL("Lịch sự"),
        CONCISE("Gọn gàng"),
        FRIENDLY("Thân thiện")
    }

    private val viLocale = Locale.forLanguageTag("vi-VN")
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    private val shorthandExpansions = mapOf(
        "ko" to "không",
        "k" to "không",
        "kh" to "không",
        "dc" to "được",
        "đc" to "được",
        "mn" to "mọi người",
        "ntn" to "như thế nào",
        "hnay" to "hôm nay",
        "hqua" to "hôm qua",
        "tks" to "cảm ơn",
        "thanks" to "cảm ơn",
        "vs" to "với",
        "bt" to "bình thường",
        "đt" to "điện thoại",
        "dt" to "điện thoại",
        "ms" to "mới",
        "ng" to "người",
        "j" to "gì",
        "r" to "rồi",
        "bn" to "bao nhiêu",
        "ck" to "chuyển khoản",
        "stk" to "số tài khoản"
    )

    private val fillerPatterns = listOf(
        Regex("""(?U)\b(thực sự là|thật sự là|kiểu như là|nói chung là|cơ bản là|thật ra thì|kiểu là)\b""", RegexOption.IGNORE_CASE),
        Regex("""(?U)\b(ấy mà|nhỉ|nhé ạ)\b""", RegexOption.IGNORE_CASE)
    )

    fun rewriteOffline(input: String, style: Style): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""

        val cleaned = normalizeGrammarAndPunctuation(trimmed)
        return when (style) {
            Style.GRAMMAR -> cleaned
            Style.FORMAL -> makeFormal(cleaned)
            Style.CONCISE -> makeConcise(cleaned)
            Style.FRIENDLY -> makeFriendly(cleaned)
        }
    }

    fun rewriteAsync(
        input: String,
        style: Style,
        optionalGeminiApiKey: String,
        onResult: (String) -> Unit
    ) {
        val offline = rewriteOffline(input, style)
        val key = optionalGeminiApiKey.trim()
        if (key.isEmpty() || input.isBlank()) {
            onResult(offline)
            return
        }
        executor.execute {
            val cloud = tryGeminiRewrite(input.trim(), style, key)
            mainHandler.post { onResult(cloud ?: offline) }
        }
    }

    private fun normalizeGrammarAndPunctuation(text: String): String {
        // 1. Expand common Vietnamese chat abbreviations preserving word boundaries
        val tokens = text.replace(Regex("""\s+"""), " ").split(" ")
        val expanded = tokens.map { token ->
            val lead = token.takeWhile { !it.isLetterOrDigit() }
            val trail = token.takeLastWhile { !it.isLetterOrDigit() }
            val core = token.removePrefix(lead).removeSuffix(trail)
            val mapped = shorthandExpansions[core.lowercase(viLocale)]
            if (mapped != null) {
                val cased = if (core.firstOrNull()?.isUpperCase() == true) {
                    mapped.replaceFirstChar { it.uppercase(viLocale) }
                } else mapped
                "$lead$cased$trail"
            } else token
        }.joinToString(" ")

        // 2. Fix punctuation spacing ("xin chào , bạn !" -> "xin chào, bạn!")
        var fixed = expanded
            .replace(Regex("""\s+([,.;:!?])"""), "$1")
            .replace(Regex("""([,.;:!?])([^\s0-9.,!?;:])"""), "$1 $2")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()

        // 3. Capitalize first character and character after sentence enders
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
            fixed += "."
        }
        return fixed
    }

    private fun makeFormal(cleaned: String): String {
        var s = cleaned
            .replace(Regex("""(?U)\b(alo|ê|này)\b""", RegexOption.IGNORE_CASE), "Xin chào")
            .replace(Regex("""(?U)\b(ok|oke|okie)\b""", RegexOption.IGNORE_CASE), "Vâng, đã rõ")
            .replace(Regex("""(?U)\bnhé\b""", RegexOption.IGNORE_CASE), "ạ")
            .replace(Regex("""(?U)\bnha\b""", RegexOption.IGNORE_CASE), "ạ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        if (!s.lowercase(viLocale).contains("cảm ơn") && !s.lowercase(viLocale).contains("trân trọng") && s.length < 90) {
            s = "$s Xin cảm ơn!"
        }
        return s
    }

    private fun makeConcise(cleaned: String): String {
        var s = cleaned
        for (pattern in fillerPatterns) {
            s = s.replace(pattern, "")
        }
        return normalizeGrammarAndPunctuation(s)
    }

    private fun makeFriendly(cleaned: String): String {
        var s = cleaned.trimEnd('.')
        val lower = s.lowercase(viLocale)
        val suffix = when {
            lower.contains("cảm ơn") -> " nhé! 🙏"
            lower.contains("chào") -> " nha! 👋"
            lower.contains("chúc") -> " nhé! ✨"
            else -> " nhé! 😊"
        }
        if (s.endsWith("?") || s.endsWith("!")) return "$s 😊"
        return "$s$suffix"
    }

    private fun tryGeminiRewrite(text: String, style: Style, apiKey: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val instruction = when (style) {
                Style.GRAMMAR -> "Sửa lỗi chính tả, viết hoa và dấu câu cho đoạn sau, giữ nguyên ý và ngôn ngữ gốc. Chỉ trả về văn bản đã sửa:"
                Style.FORMAL -> "Viết lại đoạn sau theo văn phong lịch sự, chuyên nghiệp để gửi đối tác hoặc cấp trên. Chỉ trả về văn bản đã sửa:"
                Style.CONCISE -> "Rút gọn đoạn sau thật súc tích, rõ ràng, giữ đủ ý chính. Chỉ trả về văn bản đã sửa:"
                Style.FRIENDLY -> "Viết lại đoạn sau theo giọng điệu thân thiện, tự nhiên, ấm áp. Chỉ trả về văn bản đã sửa:"
            }
            val bodyJson = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", "$instruction\n$text"))
                        )
                    )
                )
            }
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 7000
                readTimeout = 9000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(bodyJson.toString()) }
            if (conn.responseCode != 200) return null
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            val candidates = JSONObject(resp).optJSONArray("candidates") ?: return null
            val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null
            parts.optJSONObject(0)?.optString("text")?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
