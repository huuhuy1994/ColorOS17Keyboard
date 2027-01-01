package com.example.coloros17ime

import com.example.coloros17ime.core.ai.GeminiClient
import com.sun.net.httpserver.HttpServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/** Máy chủ giả đứng thay Google, trả lời đúng khuôn của Gemini API. */
class GeminiClientTest {
    private lateinit var server: HttpServer
    private val asked = ArrayList<String>()
    private var reply: (path: String, body: String) -> Pair<Int, String> = { _, _ -> 500 to "" }
    private var keyHeader: String? = null
    private val realUrl = GeminiClient.baseUrl
    private val realTimeout = GeminiClient.readTimeoutMs

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val path = ex.requestURI.toString()
            val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            asked.add(path)
            keyHeader = ex.requestHeaders.getFirst("x-goog-api-key")
            val (code, text) = reply(path, body)
            val out = text.toByteArray()
            ex.sendResponseHeaders(code, out.size.toLong())
            ex.responseBody.use { it.write(out) }
        }
        server.start()
        GeminiClient.baseUrl = "http://127.0.0.1:${server.address.port}"
        GeminiClient.readTimeoutMs = 800
    }

    @After
    fun stop() {
        server.stop(0)
        GeminiClient.baseUrl = realUrl
        GeminiClient.readTimeoutMs = realTimeout
    }

    private fun answer(vararg options: String, finish: String = "STOP"): String {
        val json = JSONObject().put("options", JSONArray(options.toList())).toString()
        return wrap(json, finish)
    }

    private fun wrap(text: String, finish: String): String = JSONObject().put("candidates", JSONArray().put(
        JSONObject().put("finishReason", finish).put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
    )).toString()

    private fun ask(key: String) = GeminiClient.ask(key, "hệ thống", "câu", 3, preferSmart = false)

    @Test
    fun returnsThreeOptionsAndKeepsTheKeyOutOfTheAddress() {
        reply = { _, _ -> 200 to answer("một", "hai", "ba") }
        val a = ask("khoa-1")
        assertNull(a.failure)
        assertEquals(listOf("một", "hai", "ba"), a.options)
        assertEquals("khoa-1", keyHeader)
        assertFalse(asked.any { "khoa-1" in it })
    }

    @Test
    fun retiredModelFallsThroughAndIsNotAskedAgain() {
        reply = { path, _ -> if ("gemini-3.5-flash-lite" in path) 404 to "{}" else 200 to answer("được") }
        assertEquals(listOf("được"), ask("khoa-2").options)
        asked.clear()
        ask("khoa-2")
        assertFalse(asked.any { "gemini-3.5-flash-lite" in it })
    }

    @Test
    fun rejectedOptionIsRetriedWithABareRequest() {
        reply = { _, body -> if ("thinkingLevel" in body || "thinkingConfig" in body) 400 to "{\"error\":{\"message\":\"Unknown name thinkingLevel\"}}" else 200 to answer("ổn") }
        assertEquals(listOf("ổn"), ask("khoa-3").options)
    }

    @Test
    fun cutAnswerIsNeverShown() {
        reply = { _, _ -> 200 to wrap("{\"options\": [\"Chào anh, em xin phép", "MAX_TOKENS") }
        val a = ask("khoa-4")
        assertTrue(a.options.isEmpty())
        assertEquals(GeminiClient.Failure.CUT, a.failure)
    }

    @Test
    fun wrongKeyStopsAtOnce() {
        reply = { _, _ -> 400 to "{\"error\":{\"message\":\"API key not valid. Please pass a valid API key.\",\"status\":\"INVALID_ARGUMENT\"}}" }
        assertEquals(GeminiClient.Failure.BAD_KEY, ask("khoa-5").failure)
        assertEquals(1, asked.size)
    }

    @Test
    fun quotaIsReportedInPlainWords() {
        reply = { _, _ -> 429 to "{}" }
        assertEquals(GeminiClient.Failure.QUOTA, ask("khoa-6").failure)
    }
}
