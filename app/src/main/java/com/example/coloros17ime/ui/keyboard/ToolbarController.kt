package com.example.coloros17ime.ui.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17ime.KeyboardPrefs
import com.example.coloros17ime.R
import com.example.coloros17ime.ui.theme.GlassPalette

class ToolbarController(
    private val context: Context,
    rootView: View,
    private val prefs: KeyboardPrefs,
    private val onToggleLanguage: () -> Unit,
    private val onCycleTypingMethod: () -> Unit,
    private val onToggleEmoji: () -> Unit,
    private val onToggleClipboard: () -> Unit,
    private val onToggleTextEdit: () -> Unit,
    private val onToggleTranslate: () -> Unit,
    private val onToggleAiRewrite: () -> Unit,
    private val onCycleLayoutMode: () -> Unit,
    private val onToggleIncognito: () -> Unit,
    private val onVoiceInput: () -> Unit,
    private val onOpenSettings: () -> Unit,
    private val onHideKeyboard: () -> Unit,
    private val onQuickCommand: (String) -> Unit,
    private val onFloatingDragDelta: (Int) -> Unit
) {
    private val floatingDragBar: View = rootView.findViewById(R.id.floating_drag_bar)
    private val langToggle: TextView = rootView.findViewById(R.id.tv_lang_toggle)
    private val emojiBtn: ImageButton = rootView.findViewById(R.id.btn_emoji_bar)
    private val clipBtn: View = rootView.findViewById(R.id.btn_clipboard_bar)
    private val clipIcon: ImageView = rootView.findViewById(R.id.img_clipboard_icon)
    private val clipLabel: TextView = rootView.findViewById(R.id.tv_clipboard_label)
    private val textEditBtn: ImageButton = rootView.findViewById(R.id.btn_text_edit)
    private val translateBtn: ImageButton = rootView.findViewById(R.id.btn_translate_bar)
    private val aiRewriteBtn: ImageButton = rootView.findViewById(R.id.btn_ai_rewrite)
    private val oneHandBtn: View = rootView.findViewById(R.id.btn_one_hand)
    private val oneHandIcon: ImageView = rootView.findViewById(R.id.img_one_hand_icon)
    private val oneHandLabel: TextView = rootView.findViewById(R.id.tv_one_hand_label)
    private val incognitoBtn: ImageButton = rootView.findViewById(R.id.btn_incognito)
    private val voiceBtn: ImageButton = rootView.findViewById(R.id.btn_voice_input)
    private val settingsBtn: ImageButton = rootView.findViewById(R.id.btn_open_settings)
    private val hideBtn: ImageButton = rootView.findViewById(R.id.btn_hide_keyboard)

    private val quickActionScroll: HorizontalScrollView = rootView.findViewById(R.id.quick_action_scroll)
    private val quickActionStrip: LinearLayout = rootView.findViewById(R.id.quick_action_strip)

    private var lastPalette: GlassPalette? = null
    private var lastThemeKey: List<Any>? = null
    private var voiceListening = false

    private val quickItems = listOf(
        "◀" to "CURSOR_LEFT",
        "▶" to "CURSOR_RIGHT",
        "@" to "SYM:@",
        "#" to "SYM:#",
        "/" to "SYM:/",
        "-" to "SYM:-",
        "_" to "SYM:_",
        ":" to "SYM::",
        "?" to "SYM:?",
        "!" to "SYM:!",
        "%" to "SYM:%",
        "&" to "SYM:&",
        "All" to "CMD_SELECT_ALL",
        "Copy" to "CMD_COPY"
    )

    init {
        // One tap switches language; Telex / VNI is a rare choice, so it sits behind a long press.
        langToggle.setOnClickListener { onToggleLanguage() }
        langToggle.setOnLongClickListener {
            onCycleTypingMethod()
            true
        }
        emojiBtn.setOnClickListener { onToggleEmoji() }
        clipBtn.setOnClickListener { onToggleClipboard() }
        textEditBtn.setOnClickListener { onToggleTextEdit() }
        translateBtn.setOnClickListener { onToggleTranslate() }
        aiRewriteBtn.setOnClickListener { onToggleAiRewrite() }
        oneHandBtn.setOnClickListener { onCycleLayoutMode() }
        incognitoBtn.setOnClickListener { onToggleIncognito() }
        voiceBtn.setOnClickListener { onVoiceInput() }
        settingsBtn.setOnClickListener { onOpenSettings() }
        hideBtn.setOnClickListener { onHideKeyboard() }
        setupFloatingDrag()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFloatingDrag() {
        var lastRawX = 0f
        floatingDragBar.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { lastRawX = ev.rawX; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - lastRawX).toInt()
                    if (dx != 0) {
                        onFloatingDragDelta(dx)
                        lastRawX = ev.rawX
                    }
                    true
                }
                else -> false
            }
        }
    }

    fun updateLabels(isLandscape: Boolean) {
        langToggle.text = when (prefs.inputMode) {
            0 -> "VI · Telex"
            1 -> "VI · VNI"
            else -> "EN"
        }
        if (isLandscape) {
            oneHandLabel.text = if (prefs.landscapeSplit) "Tách đôi" else "Liền"
            floatingDragBar.visibility = View.GONE
            return
        }
        oneHandLabel.text = when (prefs.layoutMode) {
            1 -> "◀ 1 tay"
            2 -> "1 tay ▶"
            3 -> "Tách đôi"
            4 -> "Nổi"
            5 -> "T9 gọn"
            else -> "1 tay"
        }
        floatingDragBar.visibility = if (prefs.layoutMode == 4) View.VISIBLE else View.GONE
    }

    fun setVoiceListening(listening: Boolean) {
        voiceListening = listening
        val p = lastPalette ?: return
        styleVoiceButton(p)
    }

    fun applyTheme(palette: GlassPalette, showQuickRow: Boolean, incognitoActive: Boolean) {
        val key = listOf(palette, showQuickRow, incognitoActive, prefs.keyCornerDp)
        if (key == lastThemeKey) return
        lastThemeKey = key
        lastPalette = palette
        val strokePx = dp(0.9f).toInt().coerceAtLeast(1)
        val pillRadius = dp(14f)

        listOf(langToggle, emojiBtn, clipBtn, textEditBtn, translateBtn, aiRewriteBtn, oneHandBtn, incognitoBtn, settingsBtn, hideBtn)
            .forEach { view ->
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = pillRadius
                    setColor(palette.toolbarPillFill)
                    setStroke(strokePx, palette.toolbarPillBorder)
                }
            }

        listOf(langToggle, clipLabel, oneHandLabel).forEach { it.setTextColor(palette.textPrimary) }
        listOf(emojiBtn, clipIcon, textEditBtn, translateBtn, aiRewriteBtn, oneHandIcon, settingsBtn, hideBtn)
            .forEach { it.setColorFilter(palette.textPrimary, PorterDuff.Mode.SRC_IN) }

        if (incognitoActive) {
            incognitoBtn.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = pillRadius
                setColor(palette.keyAccentStart)
                setStroke(strokePx, palette.toolbarPillBorder)
            }
        }
        incognitoBtn.setColorFilter(
            if (incognitoActive) palette.textOnAccent else palette.textPrimary,
            PorterDuff.Mode.SRC_IN
        )

        styleVoiceButton(palette)
        rebuildQuickActionRow(palette, showQuickRow)
    }

    private fun styleVoiceButton(palette: GlassPalette) {
        val strokePx = dp(0.9f).toInt().coerceAtLeast(1)
        voiceBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14f)
            if (voiceListening) {
                setColor(Color.parseColor("#E53935"))
                setStroke(strokePx, Color.argb(200, 255, 255, 255))
            } else {
                setColor(palette.toolbarPillFill)
                setStroke(strokePx, palette.toolbarPillBorder)
            }
        }
        voiceBtn.setColorFilter(
            if (voiceListening) Color.WHITE else palette.textPrimary,
            PorterDuff.Mode.SRC_IN
        )
    }

    private fun rebuildQuickActionRow(palette: GlassPalette, showQuickRow: Boolean) {
        quickActionStrip.removeAllViews()
        if (!showQuickRow) {
            quickActionScroll.visibility = View.GONE
            return
        }
        quickActionScroll.visibility = View.VISIBLE
        val radiusPx = dp((prefs.keyCornerDp - 3).coerceAtLeast(8).toFloat())

        quickItems.forEach { (label, action) ->
            val chip = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(palette.textPrimary)
                textSize = if (label.length <= 2) 13.5f else 11.5f
                setTypeface(typeface, Typeface.BOLD)
                val padH = dp(if (label.length <= 2) 11f else 9f).toInt()
                setPadding(padH, 0, padH, 0)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusPx
                    setColor(palette.toolbarPillFill)
                    setStroke(dp(0.8f).toInt().coerceAtLeast(1), palette.toolbarPillBorder)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(28f).toInt()
                ).apply { marginEnd = dp(5f).toInt() }
                setOnClickListener { onQuickCommand(action) }
            }
            quickActionStrip.addView(chip)
        }
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics)
}
