package com.example.coloros17ime.core.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.widget.Toast
import java.util.Locale

/** Đọc to bản dịch bằng giọng đọc có sẵn của máy. Chỉ khởi động khi người dùng bấm nghe. */
class TextSpeaker(private val context: Context) {
    private var tts: TextToSpeech? = null

    fun speak(text: String, languageTag: String) {
        val engine = tts
        if (engine != null) { say(engine, text, languageTag); return }
        tts = TextToSpeech(context.applicationContext) { status ->
            val ready = tts
            if (status == TextToSpeech.SUCCESS && ready != null) say(ready, text, languageTag)
            else { tts = null; Toast.makeText(context, "Máy chưa có giọng đọc", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun say(engine: TextToSpeech, text: String, languageTag: String) {
        val locale = Locale.forLanguageTag(languageTag.ifBlank { "vi" })
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            Toast.makeText(context, "Máy chưa có giọng đọc cho ngôn ngữ này", Toast.LENGTH_SHORT).show()
            return
        }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dich")
    }

    fun release() { tts?.shutdown(); tts = null }
}
