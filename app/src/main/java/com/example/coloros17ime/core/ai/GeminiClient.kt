package com.example.coloros17ime.core.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * One place for every call to the Gemini API.
 * - Tries current models first and falls through to Google's "latest" alias, so a retired model
 *   no longer breaks the keyboard.
 * - Asks for JSON, leaves plenty of room for the answer and refuses answers that were cut short.
 * - Sends the key in a header, never in the address.
 */
object GeminiClient {

    enum class Failure(val message: String) {
        BAD_KEY("Khóa Gemini không đúng hoặc đã bị khóa"),
        NO_MODEL("Khóa này chưa dùng được mẫu AI nào"),
        QUOTA("Hết lượt dùng Gemini, thử lại sau ít phút"),
        OFFLINE("Không có mạng"),
        SLOW("Gemini trả lời quá chậm"),
        BLOCKED("Gemini từ chối nội dung này"),
        CUT("Gemini trả lời dở dang"),
        SERVER("Gemini đang bận")
    }

    data class Answer(val options: List<String>, val model: String, val failure: Failure?)

    internal var baseUrl = "https://generativelanguage.googleapis.com/v1beta"
    internal var readTimeoutMs = 12_000

    private const val LITE = "gemini-3.5-flash-lite"
    private const val FLASH = "gemini-3.8-flash"
    private val fast = listOf(LITE, FLASH, "gemini-flash-lite-latest", "gemini-flash-latest")
    private val smart = listOf(FLASH, LITE, "gemini-flash-latest", "gemini-flash-lite-latest")

    /** Models that answered 404/403 for this key; skipped until the key changes. */
    private val missing = HashSet<String>()
    private var missingFor = 0

    fun modelName(model: String): String = when {
        model == LITE -> "Gemini 3.5 Flash-Lite"
        model == FLASH -> "Gemini 3.8 Flash"
        model.contains("lite") -> "Gemini Flash-Lite"
        else -> "Gemini Flash"
    }

    /** Blocking; call from a worker thread. Returns up to [count] options. */
    fun ask(apiKey: String, system: String, user: String, count: Int, preferSmart: Boolean): Answer {
        synchronized(missing) {
            if (missingFor != apiKey.hashCode()) { missing.clear(); missingFor = apiKey.hashCode() }
        }
        var last = Failure.NO_MODEL
        for (model in if (preferSmart) smart else fast) {
            if (synchronized(missing) { model in missing }) continue
            var simple = false
            while (true) {
                val (options, failure) = call(model, apiKey, system, user, count, simple)
                if (failure == null) return Answer(options, model, null)
                // An option this model does not know: repeat once with the bare request
                if (failure == RETRY_SIMPLE && !simple) { simple = true; continue }
                last = failure as? Failure ?: Failure.SERVER
                break
            }
            when (last) {
                Failure.BAD_KEY, Failure.OFFLINE, Failure.BLOCKED -> return Answer(emptyList(), model, last)
                Failure.NO_MODEL -> synchronized(missing) { missing.add(model) }
                else -> Unit
            }
        }
        return Answer(emptyList(), "", last)
    }

    private val RETRY_SIMPLE = Any()

    private fun call(
        model: String, key: String, system: String, user: String, count: Int, simple: Boolean
    ): Pair<List<String>, Any?> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$baseUrl/models/$model:generateContent").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 6_000
                readTimeout = readTimeoutMs
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", key)
            }
            conn.outputStream.use { it.write(body(model, system, user, count, simple).toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code != 200) return emptyList<String>() to failureFor(code, conn.errorStream.text())
            parse(conn.inputStream.text(), count)
        } catch (_: SocketTimeoutException) {
            emptyList<String>() to Failure.SLOW
        } catch (_: java.io.IOException) {
            emptyList<String>() to Failure.OFFLINE
        } catch (_: Exception) {
            emptyList<String>() to Failure.SERVER
        } finally {
            conn?.disconnect()
        }
    }

    private fun InputStream?.text(): String = this?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

    internal fun body(model: String, system: String, user: String, count: Int, simple: Boolean): JSONObject = JSONObject().apply {
        put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
        put("generationConfig", JSONObject().apply {
            // Thinking counts towards this limit, so it is generous; the answer itself stays short
            put("maxOutputTokens", 4096)
            put("responseMimeType", "application/json")
            if (!simple) {
                put("responseSchema", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().put("options", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING"))))
                    put("required", JSONArray().put("options"))
                })
                put("thinkingConfig", JSONObject().put("thinkingLevel", if (model.contains("lite")) "minimal" else "low"))
            }
        })
    }

    internal fun failureFor(code: Int, body: String): Any {
        val reason = body.lowercase()
        return when {
            "api_key_invalid" in reason || "api key not valid" in reason || "api key expired" in reason || code == 401 -> Failure.BAD_KEY
            code == 400 && "api key" in reason -> Failure.BAD_KEY
            code == 400 -> RETRY_SIMPLE
            code == 403 || code == 404 -> Failure.NO_MODEL
            code == 429 -> Failure.QUOTA
            else -> Failure.SERVER
        }
    }

    internal fun parse(response: String, count: Int): Pair<List<String>, Any?> {
        val root = JSONObject(response)
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
            ?: return emptyList<String>() to (if (root.has("promptFeedback")) Failure.BLOCKED else Failure.SERVER)
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
        val text = StringBuilder()
        for (i in 0 until (parts?.length() ?: 0)) {
            val part = parts!!.optJSONObject(i) ?: continue
            if (!part.optBoolean("thought")) text.append(part.optString("text"))
        }
        val finish = candidate.optString("finishReason")
        val options = readOptions(text.toString()).take(count)
        return when {
            options.isNotEmpty() -> options to null
            finish == "MAX_TOKENS" -> emptyList<String>() to Failure.CUT
            finish == "SAFETY" || finish == "PROHIBITED_CONTENT" || finish == "BLOCKLIST" -> emptyList<String>() to Failure.BLOCKED
            else -> emptyList<String>() to Failure.SERVER
        }
    }

    /** Only complete JSON counts, so half a sentence can never reach the text field. */
    private fun readOptions(raw: String): List<String> {
        val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val array = try {
            if (text.startsWith("[")) JSONArray(text) else JSONObject(text).optJSONArray("options")
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        return (0 until array.length()).map { array.optString(it).trim().removeSurrounding("\"").trim() }
            .filter { it.isNotEmpty() }.distinct()
    }
}
