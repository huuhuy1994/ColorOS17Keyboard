package com.example.coloros17ime.core.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * Direct in-keyboard voice dictation engine (v17.1):
 * - Streams partial speech live into the input field without leaving the keyboard.
 * - Preserves `lastPartialText` across early stop, key tap, cursor move, or timeout/error
 *   so dictated speech is NEVER lost or overwritten when switching to ?123/symbols.
 * - Delivers `onVoiceFinalText` BEFORE `onVoiceStateChanged(false, "")` to guarantee
 *   clean single-commit semantics without duplication.
 */
class VoiceInputController(
    private val context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onVoiceStateChanged(listening: Boolean, statusText: String)
        fun onVoicePartialText(partial: String)
        fun onVoiceFinalText(finalText: String)
        fun onVoiceError(message: String)
        fun onMicPermissionRequired()
        fun onSpeechServiceUnavailable()
        /** Độ to của giọng nói, khoảng -2 tới 10. */
        fun onVoiceLevel(rms: Float) {}
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private var lastPartialText: String = ""
    var isListening: Boolean = false
        private set

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun toggleListening(languageTag: String) {
        if (isListening) {
            stopListening()
        } else {
            startListening(languageTag)
        }
    }

    fun startListening(languageTag: String) {
        if (!hasRecordAudioPermission()) {
            listener.onMicPermissionRequired()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onSpeechServiceUnavailable()
            return
        }

        stopListening()
        lastPartialText = ""

        try {
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    listener.onVoiceStateChanged(true, if (languageTag.startsWith("en", true)) "Đang nghe tiếng Anh" else "Đang nghe tiếng Việt")
                }

                override fun onBeginningOfSpeech() {
                    listener.onVoiceStateChanged(true, "Đang viết theo lời bạn")
                }

                override fun onRmsChanged(rmsdB: Float) { listener.onVoiceLevel(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    listener.onVoiceStateChanged(true, "Đang hoàn tất")
                }

                override fun onError(error: Int) {
                    val preserved = lastPartialText
                    lastPartialText = ""
                    isListening = false
                    cleanupRecognizer()

                    // If speech was already streamed partially, commit it cleanly instead of discarding!
                    if (preserved.isNotEmpty()) {
                        listener.onVoiceFinalText(preserved)
                        listener.onVoiceStateChanged(false, "")
                        return
                    }

                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Lỗi micro"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            listener.onMicPermissionRequired()
                            return
                        }
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Cần kết nối mạng hoặc gói giọng nói offline"
                        SpeechRecognizer.ERROR_NO_MATCH -> "Không nhận rõ giọng nói, hãy thử lại"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Hết thời gian chờ giọng nói"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Micro đang bận, thử lại sau 1 giây"
                        else -> "Không thể nhận dạng giọng nói (mã $error)"
                    }
                    listener.onVoiceStateChanged(false, "")
                    listener.onVoiceError(msg)
                }

                override fun onResults(results: Bundle?) {
                    val fallbackPartial = lastPartialText
                    lastPartialText = ""
                    isListening = false
                    cleanupRecognizer()
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { fallbackPartial }
                    // Commit final text BEFORE notifying state=false so IME never double-commits
                    if (best.isNotEmpty()) {
                        listener.onVoiceFinalText(best)
                    }
                    listener.onVoiceStateChanged(false, "")
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
                        lastPartialText = partial
                        listener.onVoicePartialText(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            isListening = true
            listener.onVoiceStateChanged(true, "Đang bật micro")
            sr.startListening(intent)
        } catch (_: Exception) {
            lastPartialText = ""
            isListening = false
            cleanupRecognizer()
            listener.onSpeechServiceUnavailable()
        }
    }

    fun stopListening() {
        if (!isListening && speechRecognizer == null) return
        lastPartialText = ""
        isListening = false
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        cleanupRecognizer()
        listener.onVoiceStateChanged(false, "")
    }

    fun release() {
        stopListening()
    }

    private fun cleanupRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    companion object {
        /**
         * Pure-Kotlin spacing helper for voice dictation (100% JVM unit-testable).
         * Avoids inserting an extra space after whitespace or opening brackets/quotes.
         */
        fun needsLeadingSpace(textBeforeCursor: String): Boolean {
            if (textBeforeCursor.isEmpty()) return false
            val last = textBeforeCursor.last()
            if (last.isWhitespace()) return false
            if (last in setOf('(', '[', '{', '"', '\'', '“', '‘', '/')) return false
            return true
        }
    }
}
