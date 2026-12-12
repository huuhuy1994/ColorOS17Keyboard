package com.example.coloros17ime.core.ai

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.LinkedHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

object InlineTranslateEngine {

    data class LangPair(val label: String, val source: String, val target: String)
    data class TranslateResult(val translated: String, val engineLabel: String, val usedOffline: Boolean)

    val supportedPairs = listOf(
        LangPair("Việt → Anh", "vi", "en"),
        LangPair("Anh → Việt", "en", "vi"),
        LangPair("Tự động → Việt", "auto", "vi"),
        LangPair("Việt → Trung", "vi", "zh-CN"),
        LangPair("Trung → Việt", "zh-CN", "vi"),
        LangPair("Việt → Nhật", "vi", "ja"),
        LangPair("Nhật → Việt", "ja", "vi"),
        LangPair("Việt → Hàn", "vi", "ko"),
        LangPair("Hàn → Việt", "ko", "vi"),
        LangPair("Việt → Pháp", "vi", "fr")
    )

    private val offlineViEn = mapOf(
        "xin chào" to "Hello",
        "chào bạn" to "Hello friend",
        "chào anh" to "Hello",
        "chào buổi sáng" to "Good morning",
        "chào buổi chiều" to "Good afternoon",
        "chào buổi tối" to "Good evening",
        "chúc ngủ ngon" to "Good night",
        "cảm ơn" to "Thank you",
        "cảm ơn bạn" to "Thank you",
        "cảm ơn rất nhiều" to "Thank you very much",
        "xin lỗi" to "Sorry",
        "tôi xin lỗi" to "I am sorry",
        "không có gì" to "You're welcome",
        "không sao đâu" to "No problem",
        "hẹn gặp lại" to "See you again",
        "hẹn gặp lại sau" to "See you later",
        "tạm biệt" to "Goodbye",
        "tôi đang bận" to "I am busy",
        "được rồi" to "Okay",
        "đồng ý" to "Agreed",
        "tuyệt vời" to "Awesome",
        "chúc mừng" to "Congratulations",
        "chúc một ngày tốt lành" to "Have a nice day",
        "bạn khỏe không" to "How are you?",
        "tôi khỏe" to "I am fine",
        "tôi hiểu rồi" to "I understand",
        "chờ tôi một chút" to "Wait a moment",
        "vui lòng chờ một lát" to "Please wait a moment",
        "gửi tôi thông tin" to "Please send me the information",
        "bạn ở đâu" to "Where are you?",
        "mấy giờ rồi" to "What time is it?",
        "giá bao nhiêu" to "How much is it?",
        "tôi đồng ý" to "I agree",
        "tôi không biết" to "I don't know",
        "giúp tôi với" to "Please help me",
        "chúc may mắn" to "Good luck",
        "rất vui được gặp bạn" to "Nice to meet you",
        "hãy giữ liên lạc" to "Keep in touch",
        "tôi đang trên đường đến" to "I am on my way",
        "tôi đã đến nơi" to "I have arrived",
        "xác nhận" to "Confirmed",
        "báo cáo" to "Report",
        "báo giá" to "Quotation",
        "cuộc họp" to "Meeting",
        "hợp đồng" to "Contract"
    )

    private val offlineEnVi: Map<String, String> = buildMap {
        for ((vi, en) in offlineViEn) {
            val enKey = en.lowercase().trimEnd('?', '!', '.')
            if (enKey !in this) {
                put(enKey, vi.replaceFirstChar { it.uppercase() })
            }
        }
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
    private val requestSeq = AtomicLong(0L)

    private val translateCache = object : LinkedHashMap<String, TranslateResult>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TranslateResult>?): Boolean =
            size > 40
    }

    fun findReversePairIndex(currentIndex: Int): Int {
        val current = supportedPairs.getOrNull(currentIndex) ?: return 0
        if (current.source == "auto") return 0
        val revIdx = supportedPairs.indexOfFirst { it.source == current.target && it.target == current.source }
        return if (revIdx != -1) revIdx else 0
    }

    fun translateAsync(text: String, pair: LangPair, onResult: (translated: String, usedOffline: Boolean) -> Unit) {
        translateDetailedAsync(text, pair, optionalGeminiApiKey = "", useGeminiAi = false) { res ->
            onResult(res.translated, res.usedOffline)
        }
    }

    fun translateDetailedAsync(
        text: String,
        pair: LangPair,
        optionalGeminiApiKey: String,
        useGeminiAi: Boolean,
        onResult: (TranslateResult) -> Unit
    ) {
        val cleaned = text.trim()
        val token = requestSeq.incrementAndGet()
        if (cleaned.isEmpty()) {
            onResult(TranslateResult("", "✦ Sẵn sàng", true))
            return
        }

        val key = optionalGeminiApiKey.trim()
        val aiEnabled = useGeminiAi && key.isNotEmpty()
        val cacheKey = "${cleaned.lowercase()}|${pair.source}|${pair.target}|$aiEnabled"
        synchronized(translateCache) {
            translateCache[cacheKey]?.let { cached ->
                onResult(cached)
                return
            }
        }

        executor.execute {
            val result: TranslateResult = if (aiEnabled) {
                val aiTranslated = tryGeminiTranslate(cleaned, pair, key)
                if (!aiTranslated.isNullOrBlank()) TranslateResult(aiTranslated, "✦ Dịch mượt Gemini AI", false)
                else runStandardTranslateOrFallback(cleaned, pair)
            } else {
                runStandardTranslateOrFallback(cleaned, pair)
            }

            if (requestSeq.get() != token) return@execute
            if (!result.usedOffline) {
                synchronized(translateCache) { translateCache[cacheKey] = result }
            }
            mainHandler.post {
                if (requestSeq.get() == token) onResult(result)
            }
        }
    }

    private fun runStandardTranslateOrFallback(cleaned: String, pair: LangPair): TranslateResult {
        val online = tryOnlineTranslate(cleaned, pair.source, pair.target)
        if (!online.isNullOrBlank()) return TranslateResult(online, "🌐 Dịch trực tuyến", false)
        val fallback = tryOfflineFallback(cleaned, pair)
        return if (fallback != null) TranslateResult(fallback, "✦ Từ điển ngoại tuyến", true)
        else TranslateResult("[Cần kết nối mạng để dịch] $cleaned", "✦ Ngoại tuyến", true)
    }

    internal fun tryOfflineFallback(text: String, pair: LangPair): String? {
        val key = text.trim().lowercase().trimEnd('.', '!', '?')
        return when {
            pair.source == "vi" && pair.target == "en" -> offlineViEn[key]
            (pair.source == "en" || pair.source == "auto") && pair.target == "vi" -> offlineEnVi[key]
            else -> null
        }
    }

    private fun tryGeminiTranslate(text: String, pair: LangPair, apiKey: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val targetName = when (pair.target) {
                "en" -> "English"; "vi" -> "Vietnamese"; "zh-CN" -> "Simplified Chinese"
                "ja" -> "Japanese"; "ko" -> "Korean"; "fr" -> "French"; else -> pair.target
            }
            val prompt = "Translate the following message naturally into $targetName, preserving tone and context. Return ONLY the translated text without quotes or explanation:\n$text"
            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                put("generationConfig", JSONObject().apply { put("temperature", 0.25); put("maxOutputTokens", 240) })
            }
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent?key=$apiKey")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 5500; readTimeout = 7500
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(bodyJson.toString()) }
            if (conn.responseCode != 200) return null
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            val candidates = JSONObject(resp).optJSONArray("candidates") ?: return null
            val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null
            parts.optJSONObject(0)?.optString("text")?.trim()?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun tryOnlineTranslate(text: String, sl: String, tl: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$encoded")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 6000; readTimeout = 6000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            if (conn.responseCode != 200) return null
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            val outer = JSONArray(raw)
            val sentences = outer.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val seg = sentences.optJSONArray(i)?.optString(0)
                if (!seg.isNullOrEmpty()) sb.append(seg)
            }
            sb.toString().trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
