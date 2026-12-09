package com.example.coloros17ime.ui.keyboard

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17ime.R
import com.example.coloros17ime.ui.theme.GlassPalette

class SuggestionStripController(
    rootView: View,
    private val onCommitWord: (String) -> Unit,
    private val onReplaceGlideWord: (String) -> Unit,
    private val onSmartActionPaste: (String) -> Unit,
    private val onUndoTriggered: () -> Unit,
    private val onStopVoice: () -> Unit
) {
    private enum class StripMode { HIDDEN, SUGGESTIONS, GLIDE_ALTS, SMART_PASTE, CALC, UNDO, VOICE, INCOGNITO }

    private val strip: LinearLayout = rootView.findViewById(R.id.suggestion_strip)
    private val leftCell: TextView = rootView.findViewById(R.id.sug_left)
    private val centerCell: TextView = rootView.findViewById(R.id.sug_center)
    private val rightCell: TextView = rootView.findViewById(R.id.sug_right)

    private var mode: StripMode = StripMode.HIDDEN
    private var smartPayload: String? = null
    private var calcFormatted: String? = null
    private var calcRaw: String? = null

    init {
        listOf(leftCell, centerCell, rightCell).forEachIndexed { idx, cell ->
            cell.setOnClickListener {
                when (mode) {
                    StripMode.VOICE -> onStopVoice()
                    StripMode.UNDO -> {
                        mode = StripMode.HIDDEN
                        strip.visibility = View.GONE
                        onUndoTriggered()
                    }
                    StripMode.SMART_PASTE -> {
                        val payload = smartPayload ?: return@setOnClickListener
                        mode = StripMode.HIDDEN
                        smartPayload = null
                        strip.visibility = View.GONE
                        onSmartActionPaste(payload)
                    }
                    StripMode.CALC -> {
                        val out = if (idx == 2 && !calcRaw.isNullOrEmpty()) calcRaw!! else calcFormatted
                        if (!out.isNullOrEmpty()) {
                            mode = StripMode.HIDDEN
                            strip.visibility = View.GONE
                            onSmartActionPaste(out)
                        }
                    }
                    StripMode.GLIDE_ALTS -> {
                        val word = cell.text?.toString().orEmpty().trim()
                        if (word.isNotEmpty()) onReplaceGlideWord(word)
                    }
                    StripMode.SUGGESTIONS -> {
                        val word = cell.text?.toString().orEmpty().removeSurrounding("\"").trim()
                        if (word.isNotEmpty()) onCommitWord(word)
                    }
                    StripMode.INCOGNITO, StripMode.HIDDEN -> Unit
                }
            }
        }
    }

    fun applyTheme(palette: GlassPalette, density: Float) {
        strip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 13f * density
            setColor(palette.toolbarPillFill)
            setStroke((1f * density).toInt().coerceAtLeast(1), palette.toolbarPillBorder)
        }
        leftCell.setTextColor(palette.textSecondary)
        rightCell.setTextColor(palette.textSecondary)
        centerCell.setTextColor(if (palette.isDark) Color.parseColor("#8BC5FF") else palette.keyAccentStart)
        centerCell.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * density
            setColor(if (palette.isDark) Color.argb(72, 24, 116, 248) else Color.argb(228, 255, 255, 255))
        }
    }

    fun showSuggestions(left: String, center: String, right: String) {
        mode = StripMode.SUGGESTIONS
        leftCell.text = left
        centerCell.text = center
        rightCell.text = right
        strip.visibility = View.VISIBLE
    }

    fun showGlideAlternatives(candidates: List<String>) {
        if (candidates.isEmpty()) return
        mode = StripMode.GLIDE_ALTS
        centerCell.text = candidates.getOrNull(0).orEmpty()
        leftCell.text = candidates.getOrNull(1).orEmpty()
        rightCell.text = candidates.getOrNull(2).orEmpty()
        strip.visibility = View.VISIBLE
    }

    fun showSmartClipboardChip(badge: String, preview: String, payload: String) {
        mode = StripMode.SMART_PASTE
        smartPayload = payload
        leftCell.text = badge
        centerCell.text = preview
        rightCell.text = "Dán ngay"
        strip.visibility = View.VISIBLE
    }

    fun showCalculatorResult(formatted: String, raw: String) {
        mode = StripMode.CALC
        calcFormatted = formatted
        calcRaw = raw
        leftCell.text = "🧮 Kết quả"
        centerCell.text = formatted
        rightCell.text = if (raw != formatted) raw else "Chèn"
        strip.visibility = View.VISIBLE
    }

    fun showUndoBanner(label: String) {
        mode = StripMode.UNDO
        leftCell.text = "↩ Hoàn tác"
        centerCell.text = label.take(18)
        rightCell.text = "Khôi phục"
        strip.visibility = View.VISIBLE
    }

    fun showVoiceStatus(statusText: String) {
        mode = StripMode.VOICE
        leftCell.text = ""
        centerCell.text = statusText
        rightCell.text = "Dừng"
        strip.visibility = View.VISIBLE
    }

    fun showIncognitoBanner() {
        mode = StripMode.INCOGNITO
        leftCell.text = ""
        centerCell.text = "🕶️ Chế độ Ẩn danh đang bật"
        rightCell.text = ""
        strip.visibility = View.VISIBLE
    }

    fun hide() {
        mode = StripMode.HIDDEN
        smartPayload = null
        calcFormatted = null
        calcRaw = null
        strip.visibility = View.GONE
    }
}
