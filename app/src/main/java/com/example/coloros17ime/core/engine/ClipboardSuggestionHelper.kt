package com.example.coloros17ime.core.engine

/**
 * Classifies ANY copied text (sentence, multi-line paragraph, OTP, URL, email, phone)
 * into a crisp 1-tap suggestion chip for the suggestion strip.
 * Pure-Kotlin with zero Android framework dependencies (100% JVM unit-testable).
 */
object ClipboardSuggestionHelper {

    data class ClipSuggestion(
        val badge: String,
        val preview: String,
        val payload: String,
        val signature: String
    )

    private val pureOtpRegex = Regex("^\\d{4,8}$")
    private val contextualOtpRegex = Regex(
        "(?i)(?:otp|mã|code|pin|xác thực|xác minh|verify)[^\\d]{0,20}(\\d{4,8})(?!\\d)"
    )
    private val urlRegex = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
    private val embeddedUrlRegex = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val emailRegex = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val phoneRegex = Regex("^(?:\\+84|0)[35789]\\d{8}$")
    private val whitespaceRegex = Regex("\\s+")

    fun classify(rawClip: String, maxPreviewChars: Int = 28): ClipSuggestion? {
        // Keep internal newlines for paragraph fidelity; only trim leading/trailing blank whitespace
        val payload = rawClip.trim()
        if (payload.isEmpty() || payload.length > 8000) return null

        val signature = computeSignature(payload)

        // 1. Dedicated OTP detection (pure 4-8 digits OR explicit OTP keyword in short SMS <= 140 chars)
        //    Avoids falsely treating a normal sentence mentioning a year like "Năm 2026..." as an OTP!
        if (pureOtpRegex.matches(payload)) {
            return ClipSuggestion("✦ OTP", payload, payload, signature)
        }
        if (payload.length <= 140) {
            contextualOtpRegex.find(payload)?.groupValues?.getOrNull(1)?.let { otp ->
                return ClipSuggestion("✦ OTP", otp, otp, signature)
            }
        }

        // 2. Pure URL / short link
        if (urlRegex.matches(payload)) {
            val shortUrl = truncate(payload.removePrefix("https://").removePrefix("http://"), maxPreviewChars)
            return ClipSuggestion("🔗 Link", shortUrl, payload, signature)
        }
        if (payload.length <= 120) {
            embeddedUrlRegex.find(payload)?.value?.let { url ->
                if (url.length >= payload.length * 0.65) {
                    val shortUrl = truncate(url.removePrefix("https://").removePrefix("http://"), maxPreviewChars)
                    return ClipSuggestion("🔗 Link", shortUrl, payload, signature)
                }
            }
        }

        // 3. Pure Email address
        if (emailRegex.matches(payload)) {
            return ClipSuggestion("✉️ Email", truncate(payload, maxPreviewChars), payload, signature)
        }

        // 4. Pure Vietnamese phone number
        val digitsOnly = payload.replace(Regex("[\\s.-]"), "")
        if (phoneRegex.matches(digitsOnly)) {
            return ClipSuggestion("📞 SĐT", payload, payload, signature)
        }

        // 5. General copied sentence, phrase, or multi-line paragraph -> instant 1-tap paste!
        val singleLine = payload.replace(whitespaceRegex, " ").trim()
        val preview = truncate(singleLine, maxPreviewChars)
        return ClipSuggestion(
            badge = "📋 Dán",
            preview = preview,
            payload = payload,
            signature = signature
        )
    }

    fun computeSignature(text: String): String = "${text.length}:${text.hashCode()}"

    private fun truncate(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        return text.take((maxChars - 1).coerceAtLeast(4)).trimEnd() + "…"
    }
}
