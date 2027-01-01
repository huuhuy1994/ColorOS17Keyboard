package com.example.coloros17ime.ui.keyboard

import android.graphics.PorterDuff
import android.graphics.Typeface
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17ime.R
import com.example.coloros17ime.ui.theme.GlassPalette
import com.example.coloros17ime.ui.theme.KeyGlass

/**
 * Gợi ý từ nằm ở hàng riêng dưới thanh công cụ ([setSeparateRow]), hoặc dùng chung một hàng với thanh công cụ.
 * Dùng chung khi dọc máy: gợi ý thay chỗ công cụ lúc có gì để gợi ý, kèm nút để đổi lại.
 * Nằm ngang: cả hai cùng hiện cạnh nhau.
 */
class SuggestionStripController(
    rootView: View,
    private val onCommitWord: (String) -> Unit,
    private val onReplaceGlideWord: (String) -> Unit,
    private val onSmartActionPaste: (payload: String, signature: String?) -> Unit,
    private val onSmartActionDismiss: (signature: String?) -> Unit = {},
    private val onUndoTriggered: () -> Unit,
    private val onStopVoice: () -> Unit,
    private val onSentenceFix: (fixed: String) -> Unit = {},
    private val onSentenceFixDismiss: () -> Unit = {}
) {
    private enum class StripMode { HIDDEN, SUGGESTIONS, GLIDE_ALTS, SMART_PASTE, CALC, UNDO, VOICE, INCOGNITO, SENTENCE }

    private val strip: LinearLayout = rootView.findViewById(R.id.suggestion_strip)
    private val leftCell: TextView = rootView.findViewById(R.id.sug_left)
    private val centerCell: TextView = rootView.findViewById(R.id.sug_center)
    private val rightCell: TextView = rootView.findViewById(R.id.sug_right)

    private val toolbarScroll: View = rootView.findViewById(R.id.toolbar_pill)
    private val sharedRow: LinearLayout = rootView.findViewById(R.id.toolbar_row)
    private val ownRow: FrameLayout = rootView.findViewById(R.id.suggestion_row)
    private var separate = false
    private var sentence: String? = null
    private var glass: KeyGlass? = null
    private val toggleButton: ImageButton = rootView.findViewById(R.id.btn_strip_toggle)

    private var mode: StripMode = StripMode.HIDDEN
        set(value) {
            field = value
            if (value != StripMode.SENTENCE) centerCell.ellipsize = TextUtils.TruncateAt.END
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
                    StripMode.SENTENCE -> {
                        val fixed = sentence
                        mode = StripMode.HIDDEN
                        if (idx == 2 || fixed == null) onSentenceFixDismiss() else onSentenceFix(fixed)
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

    /** Chuyển thanh gợi ý sang hàng riêng, hoặc trả về hàng chung với thanh công cụ. */
    fun setSeparateRow(on: Boolean) {
        if (separate == on) return
        separate = on
        (strip.parent as? ViewGroup)?.removeView(strip)
        if (on) ownRow.addView(strip, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        else sharedRow.addView(strip, sharedRow.indexOfChild(toolbarScroll) + 1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        applyVisibility()
    }

    private fun applyVisibility() {
        if (mode == StripMode.HIDDEN) toolsRequested = false
        if (separate) {
            strip.visibility = View.VISIBLE
            strip.alpha = 1f
            listOf(leftCell, centerCell, rightCell).forEach { it.visibility = if (mode == StripMode.HIDDEN) View.INVISIBLE else View.VISIBLE }
            toolbarScroll.visibility = View.VISIBLE
            toggleButton.visibility = View.GONE
            styleCenter()
            return
        }
        listOf(leftCell, centerCell, rightCell).forEach { it.visibility = View.VISIBLE }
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

    fun applyTheme(palette: GlassPalette, fill: Float, density: Float) {
        if (glass?.palette == palette && glass?.fill == fill) return
        val g = KeyGlass(palette, fill, density).also { glass = it }
        strip.background = null
        toggleButton.background = g.slab(99f)
        toggleButton.setColorFilter(palette.textPrimary, PorterDuff.Mode.SRC_IN)
        leftCell.setTextColor(palette.textPrimary)
        rightCell.setTextColor(palette.textPrimary)
        listOf(leftCell, rightCell).forEach { it.background = g.touch() }
        listOf(leftCell, centerCell, rightCell).forEach { it.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        centerCell.setTextColor(g.onLens)
        listOf(leftCell, centerCell, rightCell).forEach { g.legible(it) }
        centerCell.background = g.lens()
        centerFor = null
        styleCenter()
    }

    private var centerFor: Boolean? = null

    /** Ô giữa là giọt kính khi có chữ để chạm, không có chữ thì để trống. */
    private fun styleCenter() {
        val g = glass ?: return
        val show = mode != StripMode.INCOGNITO && mode != StripMode.HIDDEN
        if (centerFor == show) return
        centerFor = show
        centerCell.background = if (show) g.lens() else null
    }

    /** Cả câu đã thêm dấu. Chạm để thay câu vừa gõ. */
    fun showSentenceFix(fixed: String) {
        setCellWeights(0.0f, 3.2f, 0.72f)
        sentence = fixed
        mode = StripMode.SENTENCE
        leftCell.text = ""
        centerCell.ellipsize = TextUtils.TruncateAt.START
        centerCell.text = "✦ $fixed"
        rightCell.text = "Bỏ qua"
    }

    val isShowingSentence: Boolean
        get() = mode == StripMode.SENTENCE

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
        centerCell.text = "Đang ẩn danh, không lưu lại gì"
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
