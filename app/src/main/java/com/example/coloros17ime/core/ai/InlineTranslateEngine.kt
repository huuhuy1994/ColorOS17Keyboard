package com.example.coloros17ime.core.ai

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * Lightweight inline translator supporting VI <-> EN / ZH / JA / KO / FR.
 * Runs asynchronously over HTTPS with an instant offline phrasebook fallback.
 */
object InlineTranslateEngine {

    data class LangPair(
        val label: String,
        val source: String,
        val target: String
    )

    val supportedPairs = listOf(
        LangPair("Việt → Anh", "vi", "en"),
        LangPair("Anh → Việt", "en", "vi"),
        LangPair("Việt → Trung", "vi", "zh-CN"),
        LangPair("Việt → Nhật", "vi", "ja"),
        LangPair("Việt → Hàn", "vi", "ko"),
        LangPair("Việt → Pháp", "vi", "fr")
    )

    private val offlineViEn = mapOf(
        "xin chào" to "Hello",
        "chào bạn" to "Hello friend",
        "cảm ơn" to "Thank you",
        "cảm ơn bạn" to "Thank you",
        "cảm ơn rất nhiều" to "Thank you very much",
        "xin lỗi" to "Sorry",
        "không có gì" to "You're welcome",
        "hẹn gặp lại" to "See you again",
        "chúc ngủ ngon" to "Good night",
        "chào buổi sáng" to "Good morning",
        "tôi đang bận" to "I am busy",
        "được rồi" to "Okay",
        "tuyệt vời" to "Awesome"
    )

    private val offlineEnVi = offlineViEn.entries.associate { (k, v) -> v.lowercase() to k.replaceFirstChar { it.uppercase() } }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    fun translateAsync(
        text: String,
        pair: LangPair,
        onResult: (translated: String, usedOffline: Boolean) -> Unit
    ) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) {
            onResult("", true)
            return
        }

        executor.execute {
            val online = tryOnlineTranslate(cleaned, pair.source, pair.target)
            if (!online.isNullOrBlank()) {
                mainHandler.post { onResult(online, false) }
                return@execute
            }
            val fallback = tryOfflineFallback(cleaned, pair)
            mainHandler.post {
                onResult(fallback ?: "[Cần kết nối mạng để dịch] $cleaned", true)
            }
        }
    }

    internal fun tryOfflineFallback(text: String, pair: LangPair): String? {
        val key = text.trim().lowercase().trimEnd('.', '!', '?')
        return when {
            pair.source == "vi" && pair.target == "en" -> offlineViEn[key]
            pair.source == "en" && pair.target == "vi" -> offlineEnVi[key]
            else -> null
        }
    }

    private fun tryOnlineTranslate(text: String, sl: String, tl: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$encoded")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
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
