package com.example.coloros17ime.ui.keyboard

import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17ime.R
import com.example.coloros17ime.ui.theme.GlassPalette

/**
 * Shares one fixed-height strip between the tools and the suggestions.
 * Portrait: suggestions replace the tools while there is something to suggest, with a button to switch back.
 * Landscape: both are visible side by side.
 */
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

    private val toolbarScroll: View = rootView.findViewById(R.id.toolbar_scroll)
    private val toggleButton: ImageButton = rootView.findViewById(R.id.btn_strip_toggle)

    private var mode: StripMode = StripMode.HIDDEN
        set(value) {
            field = value
            applyVisibility()
        }

    /** Enough room for tools and suggestions at once. */
    private var isWide = false

    /** The user asked for the tools while suggestions were showing. Forgotten when the strip empties. */
    private var toolsRequested = false

    private var smartPayload: String? = null
    private var smartSignature: String? = null
    private var calcFormatted: String? = null
    private var calcRaw: String? = null

    val isShowingSmartPaste: Boolean
        get() = mode == StripMode.SMART_PASTE

    val isShowingWords: Boolean
        get() = mode == StripMode.SUGGESTIONS

    init {
        toggleButton.setOnClickListener {
            toolsRequested = !toolsRequested
            applyVisibility()
        }
        listOf(leftCell, centerCell, rightCell).forEachIndexed { idx, cell ->
            cell.setOnClickListener {
                when (mode) {
                    StripMode.VOICE -> onStopVoice()
                    StripMode.UNDO -> {
                        mode = StripMode.HIDDEN
                        onUndoTriggered()
                    }
                    StripMode.SMART_PASTE -> {
                        val sig = smartSignature
                        if (idx == 2) {
                            // Right cell = "✕ Ẩn" -> dismiss cleanly without pasting
                            mode = StripMode.HIDDEN
                            smartPayload = null
                            smartSignature = null
                            onSmartActionDismiss(sig)
                        } else {
                            // Left badge or Center preview -> paste full copied text immediately!
                            val payload = smartPayload ?: return@setOnClickListener
                            mode = StripMode.HIDDEN
                            smartPayload = null
                            smartSignature = null
                            onSmartActionPaste(payload, sig)
                        }
                    }
                    StripMode.CALC -> {
                        val out = if (idx == 2 && !calcRaw.isNullOrEmpty()) calcRaw!! else calcFormatted
                        if (!out.isNullOrEmpty()) {
                            mode = StripMode.HIDDEN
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

    fun setWide(wide: Boolean) {
        if (isWide == wide) return
        isWide = wide
        applyVisibility()
    }

    private fun applyVisibility() {
        if (mode == StripMode.HIDDEN) toolsRequested = false
        // In portrait the incognito state is shown by the highlighted icon and the space bar label;
        // a permanent banner would hide every tool.
        val hasContent = mode != StripMode.HIDDEN && (isWide || mode != StripMode.INCOGNITO)
        val showStrip = hasContent && (isWide || !toolsRequested)
        strip.visibility = if (showStrip) View.VISIBLE else View.GONE
        toolbarScroll.visibility = if (isWide || !showStrip) View.VISIBLE else View.GONE
        toggleButton.visibility = if (!isWide && hasContent) View.VISIBLE else View.GONE
        toggleButton.setImageResource(if (showStrip) R.drawable.vec_ic_tools else R.drawable.vec_ic_back)
        toggleButton.contentDescription = if (showStrip) "Hiện thanh công cụ" else "Hiện gợi ý"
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
        toggleButton.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * density
            setColor(palette.toolbarPillFill)
            setStroke((0.9f * density).toInt().coerceAtLeast(1), palette.toolbarPillBorder)
        }
        toggleButton.setColorFilter(palette.textPrimary, PorterDuff.Mode.SRC_IN)
        leftCell.setTextColor(palette.textPrimary)
        rightCell.setTextColor(palette.textPrimary)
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
    }

    fun showGlideAlternatives(candidates: List<String>) {
        if (candidates.isEmpty()) return
        setCellWeights(1f, 1.35f, 1f)
        mode = StripMode.GLIDE_ALTS
        centerCell.text = candidates.getOrNull(0).orEmpty()
        leftCell.text = candidates.getOrNull(1).orEmpty()
        rightCell.text = candidates.getOrNull(2).orEmpty()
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
    }

    fun showCalculatorResult(formatted: String, raw: String) {
        setCellWeights(0.95f, 1.45f, 0.95f)
        mode = StripMode.CALC
        calcFormatted = formatted
        calcRaw = raw
        leftCell.text = "🧮 Kết quả"
        centerCell.text = formatted
        rightCell.text = if (raw != formatted) raw else "Chèn"
    }

    fun showUndoBanner(label: String) {
        setCellWeights(0.95f, 1.45f, 0.95f)
        toolsRequested = false
        mode = StripMode.UNDO
        leftCell.text = "↩ Hoàn tác"
        centerCell.text = label.take(20)
        rightCell.text = "Khôi phục"
    }

    fun showVoiceStatus(statusText: String) {
        setCellWeights(0.4f, 2.4f, 0.7f)
        toolsRequested = false
        mode = StripMode.VOICE
        leftCell.text = ""
        centerCell.text = statusText
        rightCell.text = "Dừng"
    }

    fun showIncognitoBanner() {
        setCellWeights(0.2f, 3.0f, 0.2f)
        mode = StripMode.INCOGNITO
        leftCell.text = ""
        centerCell.text = "🕶️ Chế độ Ẩn danh đang bật"
        rightCell.text = ""
    }

    fun hide() {
        mode = StripMode.HIDDEN
        smartPayload = null
        smartSignature = null
        calcFormatted = null
        calcRaw = null
    }
}
