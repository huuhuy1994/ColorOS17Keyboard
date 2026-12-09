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
 * Direct in-keyboard voice dictation engine using Android's native SpeechRecognizer.
 * Streams partial speech live into the input field without leaving the keyboard.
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
    }

    private var speechRecognizer: SpeechRecognizer? = null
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

        try {
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    val langLabel = if (languageTag.startsWith("en", true)) "English" else "Tiếng Việt"
                    listener.onVoiceStateChanged(true, "🎙️ Đang nghe ($langLabel)... Chạm để dừng")
                }

                override fun onBeginningOfSpeech() {
                    listener.onVoiceStateChanged(true, "🎙️ Đang nhận giọng nói...")
                }

                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    listener.onVoiceStateChanged(true, "🎙️ Đang xử lý...")
                }

                override fun onError(error: Int) {
                    isListening = false
                    cleanupRecognizer()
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
                    isListening = false
                    cleanupRecognizer()
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    listener.onVoiceStateChanged(false, "")
                    if (best.isNotEmpty()) {
                        listener.onVoiceFinalText(best)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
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
            listener.onVoiceStateChanged(true, "🎙️ Đang bật micro...")
            sr.startListening(intent)
        } catch (_: Exception) {
            isListening = false
            cleanupRecognizer()
            listener.onSpeechServiceUnavailable()
        }
    }

    fun stopListening() {
        if (!isListening && speechRecognizer == null) return
        isListening = false
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        cleanupRecognizer()
        listener.onVoiceStateChanged(false, "")
    }

    private fun cleanupRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    fun release() {
        stopListening()
    }
}
