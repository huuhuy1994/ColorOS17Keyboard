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
    private val onSmartActionPaste: (payload: String, signature: String?) -> Unit,
    private val onSmartActionDismiss: (signature: String?) -> Unit = {},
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
    private var smartSignature: String? = null
    private var calcFormatted: String? = null
    private var calcRaw: String? = null

    val isShowingSmartPaste: Boolean
        get() = mode == StripMode.SMART_PASTE && strip.visibility == View.VISIBLE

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
                        val sig = smartSignature
                        if (idx == 2) {
                            // Right cell = "✕ Ẩn" -> dismiss cleanly without pasting
                            mode = StripMode.HIDDEN
                            smartPayload = null
                            smartSignature = null
                            strip.visibility = View.GONE
                            onSmartActionDismiss(sig)
                        } else {
                            // Left badge or Center preview -> paste full copied text immediately!
                            val payload = smartPayload ?: return@setOnClickListener
                            mode = StripMode.HIDDEN
                            smartPayload = null
                            smartSignature = null
                            strip.visibility = View.GONE
                            onSmartActionPaste(payload, sig)
                        }
                    }
                    StripMode.CALC -> {
                        val out = if (idx == 2 && !calcRaw.isNullOrEmpty()) calcRaw!! else calcFormatted
                        if (!out.isNullOrEmpty()) {
                            mode = StripMode.HIDDEN
                            strip.visibility = View.GONE
                            onSmartActionPaste(out, null)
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

    private fun setCellWeights(leftW: Float, centerW: Float, rightW: Float) {
        (leftCell.layoutParams as? LinearLayout.LayoutParams)?.let {
            if (it.weight != leftW) { it.weight = leftW; leftCell.layoutParams = it }
        }
        (centerCell.layoutParams as? LinearLayout.LayoutParams)?.let {
            if (it.weight != centerW) { it.weight = centerW; centerCell.layoutParams = it }
        }
        (rightCell.layoutParams as? LinearLayout.LayoutParams)?.let {
            if (it.weight != rightW) { it.weight = rightW; rightCell.layoutParams = it }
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
        setCellWeights(1f, 1.35f, 1f)
        mode = StripMode.SUGGESTIONS
        leftCell.text = left
        centerCell.text = center
        rightCell.text = right
        strip.visibility = View.VISIBLE
    }

    fun showGlideAlternatives(candidates: List<String>) {
        if (candidates.isEmpty()) return
        setCellWeights(1f, 1.35f, 1f)
        mode = StripMode.GLIDE_ALTS
        centerCell.text = candidates.getOrNull(0).orEmpty()
        leftCell.text = candidates.getOrNull(1).orEmpty()
        rightCell.text = candidates.getOrNull(2).orEmpty()
        strip.visibility = View.VISIBLE
    }

    fun showSmartClipboardChip(badge: String, preview: String, payload: String, signature: String? = null) {
        // Give copied sentence/paragraph wide room in the center pill!
        setCellWeights(0.78f, 2.35f, 0.65f)
        mode = StripMode.SMART_PASTE
        smartPayload = payload
        smartSignature = signature
        leftCell.text = badge
        centerCell.text = preview
        rightCell.text = "✕ Ẩn"
        strip.visibility = View.VISIBLE
    }

    fun showCalculatorResult(formatted: String, raw: String) {
        setCellWeights(0.95f, 1.45f, 0.95f)
        mode = StripMode.CALC
        calcFormatted = formatted
        calcRaw = raw
        leftCell.text = "🧮 Kết quả"
        centerCell.text = formatted
        rightCell.text = if (raw != formatted) raw else "Chèn"
        strip.visibility = View.VISIBLE
    }

    fun showUndoBanner(label: String) {
        setCellWeights(0.95f, 1.45f, 0.95f)
        mode = StripMode.UNDO
        leftCell.text = "↩ Hoàn tác"
        centerCell.text = label.take(20)
        rightCell.text = "Khôi phục"
        strip.visibility = View.VISIBLE
    }

    fun showVoiceStatus(statusText: String) {
        setCellWeights(0.4f, 2.4f, 0.7f)
        mode = StripMode.VOICE
        leftCell.text = ""
        centerCell.text = statusText
        rightCell.text = "Dừng"
        strip.visibility = View.VISIBLE
    }

    fun showIncognitoBanner() {
        setCellWeights(0.2f, 3.0f, 0.2f)
        mode = StripMode.INCOGNITO
        leftCell.text = ""
        centerCell.text = "🕶️ Chế độ Ẩn danh đang bật"
        rightCell.text = ""
        strip.visibility = View.VISIBLE
    }

    fun hide() {
        mode = StripMode.HIDDEN
        smartPayload = null
        smartSignature = null
        calcFormatted = null
        calcRaw = null
        strip.visibility = View.GONE
    }
}
