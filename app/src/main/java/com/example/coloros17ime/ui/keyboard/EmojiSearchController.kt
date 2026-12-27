package com.example.coloros17ime.ui.keyboard

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17ime.KeyboardPrefs
import com.example.coloros17ime.R
import com.example.coloros17ime.core.emoji.EmojiRepository
import com.example.coloros17ime.core.engine.VietnameseInputEngine
import com.example.coloros17ime.ui.theme.GlassPalette

/**
 * Emoji search typed on the keyboard itself. While it is open the letters go to the query, not to the
 * app, and the matches take the place of the strip.
 */
class EmojiSearchController(
    private val context: Context,
    rootView: View,
    private val prefs: KeyboardPrefs,
    private val engineConfig: () -> VietnameseInputEngine.Config,
    private val onPick: (String) -> Unit,
    private val onOpenChanged: (Boolean) -> Unit
) {
    private val row: View = rootView.findViewById(R.id.emoji_search_row)
    private val strip: View = rootView.findViewById(R.id.toolbar_row)
    private val queryView: TextView = rootView.findViewById(R.id.tv_emoji_query)
    private val results: LinearLayout = rootView.findViewById(R.id.emoji_search_results)
    private val closeButton: TextView = rootView.findViewById(R.id.btn_emoji_search_close)
    private val query = StringBuilder()
    private var palette: GlassPalette? = null

    var isOpen = false
        private set

    init {
        closeButton.setOnClickListener { close() }
    }

    fun open() {
        query.clear()
        isOpen = true
        strip.visibility = View.GONE
        row.visibility = View.VISIBLE
        render()
        onOpenChanged(true)
        EmojiRepository.ensureLoaded(context) { if (isOpen) render() }
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        query.clear()
        results.removeAllViews()
        row.visibility = View.GONE
        strip.visibility = View.VISIBLE
        onOpenChanged(false)
    }

    /** Returns true when the key was used up by the search. */
    fun handleKey(code: String): Boolean {
        if (!isOpen) return false
        when {
            code == "DEL" -> if (query.isNotEmpty()) query.deleteCharAt(query.lastIndex)
            code == "SPACE" -> if (query.isNotEmpty() && query.last() != ' ') query.append(' ')
            code == "ENTER" -> {
                close()
                return true
            }
            code.length == 1 -> {
                val start = query.lastIndexOf(" ") + 1
                val word = query.substring(start)
                // Telex / VNI work here too; accents are ignored when matching
                val composed = if (prefs.inputMode != 2) {
                    VietnameseInputEngine.processWord(word, code[0], engineConfig())
                } else word + code
                query.replace(start, query.length, composed)
            }
            else -> return false
        }
        render()
        return true
    }

    fun appendWord(word: String) {
        if (!isOpen) return
        if (query.isNotEmpty() && query.last() != ' ') query.append(' ')
        query.append(word).append(' ')
        render()
    }

    fun applyTheme(p: GlassPalette) {
        palette = p
        queryView.background = pill(p.keyNormalTop, p.keyBorderTop)
        closeButton.background = pill(p.keyAccentStart, p.keyBorderTop)
        closeButton.setTextColor(p.textOnAccent)
        if (isOpen) render()
    }

    private fun render() {
        val p = palette ?: return
        val text = query.toString()
        queryView.text = if (text.isEmpty()) "🔍 Tìm emoji" else text
        queryView.setTextColor(if (text.isEmpty()) p.textSecondary else p.textPrimary)
        results.removeAllViews()
        val found = if (text.isBlank()) prefs.getRecentEmojis() else EmojiRepository.search(text)
        if (found.isEmpty()) {
            results.addView(TextView(context).apply {
                this.text = if (EmojiRepository.isLoaded) "Không có emoji phù hợp" else "Đang tải…"
                textSize = 13f
                setTextColor(p.textSecondary)
            })
            return
        }
        val size = dp(38f)
        found.forEach { emoji ->
            results.addView(TextView(context).apply {
                this.text = emoji
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 23f)
                setTextColor(p.textPrimary)
                layoutParams = LinearLayout.LayoutParams(size, LinearLayout.LayoutParams.MATCH_PARENT)
                setOnClickListener { onPick(emoji) }
            })
        }
    }

    private fun pill(fill: Int, stroke: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(13f).toFloat()
        setColor(fill)
        setStroke(1, stroke)
    }

    private fun dp(value: Float): Int = (value * context.resources.displayMetrics.density).toInt()
}
