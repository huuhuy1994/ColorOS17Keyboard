package com.example.coloros17ime.core.stats

import com.example.coloros17ime.KeyboardPrefs

/**
 * Tracks rolling WPM, Peak WPM, Total Words, Total Keystrokes and Glide Words in RAM
 * and flushes cleanly when the keyboard closes. Strictly disabled in Incognito/Password fields.
 */
object TypingStatsTracker {
    private var sessionStartMs = 0L
    private var lastActivityMs = 0L
    private var sessionChars = 0

    private var pendingKeystrokes = 0L
    private var pendingWords = 0L
    private var pendingGlideWords = 0L
    private var latestSessionWpm = 0

    fun recordKeystroke(disabled: Boolean) {
        if (disabled) return
        val now = System.currentTimeMillis()
        if (sessionStartMs == 0L || now - lastActivityMs > 8000L) {
            sessionStartMs = now
            sessionChars = 0
        }
        lastActivityMs = now
        sessionChars++
        pendingKeystrokes++
    }

    fun recordCommittedWord(word: String, isGlide: Boolean, disabled: Boolean) {
        if (disabled || word.isBlank()) return
        val now = System.currentTimeMillis()
        if (sessionStartMs == 0L || now - lastActivityMs > 8000L) {
            sessionStartMs = now
            sessionChars = word.length
        } else {
            if (isGlide) sessionChars += word.length
        }
        lastActivityMs = now
        pendingWords++
        if (isGlide) pendingGlideWords++

        val elapsedMs = (now - sessionStartMs).coerceAtLeast(1500L)
        if (sessionChars >= 12) {
            val wpm = ((sessionChars / 5.0) / (elapsedMs / 60000.0)).toInt().coerceIn(5, 180)
            latestSessionWpm = wpm
        }
    }

    fun flushToPrefs(prefs: KeyboardPrefs) {
        if (pendingKeystrokes == 0L && pendingWords == 0L && latestSessionWpm == 0) return
        prefs.totalKeystrokes += pendingKeystrokes
        prefs.totalWordsTyped += pendingWords
        prefs.totalGlideWords += pendingGlideWords

        if (latestSessionWpm > 0) {
            val prevAvg = prefs.averageWpm
            prefs.averageWpm = if (prevAvg <= 0) latestSessionWpm else ((prevAvg * 3 + latestSessionWpm) / 4)
            if (latestSessionWpm > prefs.peakWpm) {
                prefs.peakWpm = latestSessionWpm
            }
        }
        pendingKeystrokes = 0L
        pendingWords = 0L
        pendingGlideWords = 0L
        latestSessionWpm = 0
    }
}
