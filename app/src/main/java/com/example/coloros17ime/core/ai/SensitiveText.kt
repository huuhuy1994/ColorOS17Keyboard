package com.example.coloros17ime.core.ai

/** Finds text that must never leave the phone on its own: codes, cards, ID numbers, passwords. */
object SensitiveText {
    private val otpWords = Regex(
        "(?<!\\p{L})(?:otp|mã xác (?:thực|nhận|minh)|ma xac (?:thuc|nhan|minh)|mã đăng nhập|verification code|security code|one[- ]time)(?!\\p{L})",
        RegexOption.IGNORE_CASE
    )
    private val passwordWords = Regex("(?<!\\p{L})(?:mật khẩu|mat khau|password|passcode|mã pin|ma pin)(?!\\p{L})", RegexOption.IGNORE_CASE)
    private val longNumber = Regex("(?:\\d[ .-]?){12,19}")

    fun isOneTimeCode(text: String): Boolean = otpWords.containsMatchIn(text) && Regex("\\d{4,8}").containsMatchIn(text)

    fun isSensitive(text: String): Boolean =
        isOneTimeCode(text) || passwordWords.containsMatchIn(text) || longNumber.containsMatchIn(text)
}
