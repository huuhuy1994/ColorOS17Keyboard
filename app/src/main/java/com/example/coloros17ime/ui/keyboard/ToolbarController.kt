package com.example.coloros17ime.ui.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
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
import com.example.coloros17ime.ui.theme.KeyGlass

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
    private val onToggleGlass: () -> Unit,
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
    private val glassBtn: ImageButton = rootView.findViewById(R.id.btn_glass_bar)
    private val incognitoBtn: ImageButton = rootView.findViewById(R.id.btn_incognito)
    private val voiceBtn: ImageButton = rootView.findViewById(R.id.btn_voice_input)
    private val settingsBtn: ImageButton = rootView.findViewById(R.id.btn_open_settings)
    private val hideBtn: ImageButton = rootView.findViewById(R.id.btn_hide_keyboard)

    private val pill: View = rootView.findViewById(R.id.toolbar_pill)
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
        glassBtn.setOnClickListener { onToggleGlass() }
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
            0 -> "Telex"
            1 -> "VNI"
            else -> "English"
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
        styleVoiceButton()
    }

    private var glass: KeyGlass? = null
    private var active = OverlayPanelController.ActivePanel.NONE

    fun applyTheme(palette: GlassPalette, showQuickRow: Boolean, incognitoActive: Boolean) {
        val fill = OverlayPanelController.fillNorm(prefs)
        val key = listOf(palette, showQuickRow, incognitoActive, fill)
        if (key == lastThemeKey) return
        lastThemeKey = key
        lastPalette = palette
        val g = KeyGlass(palette, fill, dp(1f)).also { glass = it }

        pill.background = g.slab(99f)
        pill.clipToOutline = true
        listOf(langToggle, emojiBtn, clipBtn, textEditBtn, translateBtn, aiRewriteBtn, oneHandBtn, glassBtn, incognitoBtn, settingsBtn, hideBtn)
            .forEach { it.background = g.touch(99f) }
        langToggle.setTextColor(g.ink)
        oneHandLabel.setTextColor(palette.textPrimary)
        g.legible(langToggle); g.legible(oneHandLabel)
        listOf(oneHandIcon, settingsBtn, hideBtn).forEach { it.setColorFilter(palette.textPrimary, PorterDuff.Mode.SRC_IN) }
        incognitoBtn.setColorFilter(if (incognitoActive) g.ink else palette.textPrimary, PorterDuff.Mode.SRC_IN)
        if (incognitoActive) incognitoBtn.background = g.lens()

        styleVoiceButton()
        markActive()
        rebuildQuickActionRow(palette, g, showQuickRow)
    }

    /** Biểu tượng của bảng đang mở nằm trong giọt kính và mang màu nhấn. */
    fun setActive(panel: OverlayPanelController.ActivePanel) {
        active = panel
        markActive()
    }

    private fun markActive() {
        val g = glass ?: return
        val plain = g.palette.textPrimary
        listOf(
            emojiBtn to OverlayPanelController.ActivePanel.EMOJI, clipIcon to OverlayPanelController.ActivePanel.CLIPBOARD,
            translateBtn to OverlayPanelController.ActivePanel.TRANSLATE, aiRewriteBtn to OverlayPanelController.ActivePanel.AI_REWRITE,
            textEditBtn to OverlayPanelController.ActivePanel.TEXT_EDIT, glassBtn to OverlayPanelController.ActivePanel.GLASS
        ).forEach { (icon, panel) ->
            icon.setColorFilter(if (panel == active) g.ink else plain, PorterDuff.Mode.SRC_IN)
            val button = if (icon === clipIcon) clipBtn else icon
            button.background = if (panel == active) g.lens() else g.touch(99f)
        }
    }

    private fun styleVoiceButton() {
        val g = glass ?: return
        voiceBtn.background = if (voiceListening) g.red() else g.slab(99f)
        voiceBtn.setColorFilter(if (voiceListening) Color.WHITE else g.palette.textPrimary, PorterDuff.Mode.SRC_IN)
    }

    private fun rebuildQuickActionRow(palette: GlassPalette, g: KeyGlass, showQuickRow: Boolean) {
        quickActionStrip.removeAllViews()
        quickActionScroll.visibility = if (showQuickRow) View.VISIBLE else View.GONE
        if (!showQuickRow) return
        quickItems.forEach { (label, action) ->
            quickActionStrip.addView(TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(palette.textPrimary)
                textSize = if (label.length <= 2) 14.5f else 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                val padH = dp(if (label.length <= 2) 14f else 12f).toInt()
                setPadding(padH, 0, padH, 0)
                background = g.slab(99f)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT)
                    .apply { marginEnd = dp(5f).toInt() }
                setOnClickListener { onQuickCommand(action) }
            })
        }
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics)
}
