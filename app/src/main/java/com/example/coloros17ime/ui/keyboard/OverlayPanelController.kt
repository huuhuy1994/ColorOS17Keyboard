package com.example.coloros17ime.ui.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.coloros17ime.KeyboardPrefs
import com.example.coloros17ime.R
import com.example.coloros17ime.core.ai.InlineTranslateEngine
import com.example.coloros17ime.core.ai.SensitiveText
import com.example.coloros17ime.core.ai.SentenceIntentAnalyzer
import com.example.coloros17ime.core.ai.SmartRewriteEngine
import com.example.coloros17ime.core.emoji.EmojiRepository
import com.example.coloros17ime.core.voice.TextSpeaker
import com.example.coloros17ime.ui.theme.GlassPalette
import com.example.coloros17ime.ui.theme.KeyGlass
import com.example.coloros17ime.ui.theme.LiquidStyle
import com.example.coloros17ime.ui.theme.liquidSegment

/**
 * Emoji, bộ nhớ tạm, dịch, AI, giọng nói và sửa văn bản. Mỗi bảng có cùng ba phần: hàng chọn ở trên,
 * tấm kính nội dung ở giữa, thanh lệnh và nút chính ở dưới. Bảng chiếm đúng chỗ của gợi ý và phím nên
 * nội dung phía trên không bị đẩy.
 */
class OverlayPanelController(
    private val context: Context,
    private val container: LinearLayout,
    private val keyboardView: View,
    private val prefs: KeyboardPrefs,
    private val onInsertText: (String) -> Unit,
    private val onBackspace: () -> Unit,
    private val onEditCommand: (String, Boolean) -> Unit,
    private val onClearRecentClipboard: () -> Unit,
    private val onGrabContextText: () -> Pair<String, Boolean>,
    private val onReplaceContextText: (newText: String, wasSelected: Boolean, origLen: Int) -> Unit,
    private val onGrabClipboardText: () -> String = { "" },
    private val onCopyText: (String) -> Unit = {},
    private val onSearchEmoji: () -> Unit = {},
    private val onStopVoice: () -> Unit = {},
    private val onDeleteLastSentence: () -> Unit = {},
    private val onOpenGlassSettings: () -> Unit = {},
    /** Báo bảng nào đang mở; trả về phần chiều cao bảng được dùng thêm ngoài khu phím. */
    private val onPanelChanged: (ActivePanel) -> Int = { 0 }
) {
    enum class ActivePanel { NONE, EMOJI, TEXT_EDIT, CLIPBOARD, TRANSLATE, AI_REWRITE, VOICE, GLASS }

    var activePanel: ActivePanel = ActivePanel.NONE
        private set

    private var currentPalette: GlassPalette? = null
    private var glass: KeyGlass? = null
    private var selectedEmojiTab = 0
    private var selectedClipboardTab = 0 // 0: vừa chép, 1: đã ghim, 2: mẫu câu
    private var selectionModeActive = false
    private var lastRecentClips: List<String> = emptyList()
    private var isIncognitoActive = false
    private var glassDragging = false

    private var selectedTranslatePairIdx = 0
    private var translateSourceText = ""
    private var translateWasSelected = false
    private var translateOutputText = ""
    private var translateEngineLabel = ""
    private var translateBusy = false
    private var translateFromClipboard = false

    private var selectedRewriteStyle = SmartRewriteEngine.Style.GRAMMAR
    private var rewriteSourceText = ""
    private var rewriteWasSelected = false
    private var rewriteFromClipboard = false
    private var rewriteOptions: List<String> = emptyList()
    private var rewritePicked = 0
    private var rewriteAnalysis: SentenceIntentAnalyzer.SentenceAnalysis? = null
    private var rewriteEngineLabel = ""
    private var rewriteStatusNote: String? = null
    private var rewriteVariationIndex = 0
    private var rewriteWaiting = false
    /** Đoạn chép đã được người dùng cho phép gửi lên Gemini trong lần mở bảng này. */
    private var allowedClip: String? = null

    private var waveView: VoiceWaveView? = null
    private var voiceStatus: TextView? = null
    private var voiceText = ""

    private val speaker by lazy { TextSpeaker(context) }

    // Recent, the nine Unicode groups, symbols, kaomoji
    private val emojiTabs = listOf(
        "Gần đây", "Mặt cười", "Con người", "Động vật", "Đồ ăn", "Du lịch", "Hoạt động", "Đồ vật", "Biểu tượng", "Cờ", "Ký tự", "Kaomoji"
    )

    private val symbolItems = listOf("•", "·", "—", "–", "…", "«", "»", "„", "“", "”", "™", "©", "®", "°", "±", "×", "÷", "≈", "≠", "≤", "≥", "∞", "√", "π", "€", "£", "¥", "₫", "←", "→", "↑", "↓", "✓", "✗", "★", "☆", "✦", "½", "¼", "¾", "²", "³", "№", "§", "¶", "†", "♪", "♫", "Ω", "µ", "∑", "∆")
    private val kaomojiItems = listOf("(＾▽＾)", "(｡•̀ᴗ-)✧", "(つ≧▽≦)つ", "¯\\_(ツ)_/¯", "(╯°□°)╯︵ ┻━┻", "(ಥ﹏ಥ)", "( •_•)>⌐■-■", "(⌐■_■)", "ʕ•ᴥ•ʔ", "(づ｡◕‿‿◕｡)づ", "(¬‿¬)", "(*^▽^*)", "(•‿•)", "(>_<)", "(T_T)", "(^_^)v", "(✿◠‿◠)", "(ง'̀-'́)ง")

    private val repeatHandler = Handler(Looper.getMainLooper())
    private var emojiScroll: ScrollView? = null

    fun applyTheme(palette: GlassPalette, incognito: Boolean) {
        val fill = fillNorm(prefs)
        val changed = currentPalette != palette || isIncognitoActive != incognito || glass?.fill != fill
        currentPalette = palette
        if (changed) glass = KeyGlass(palette, fill, density)
        isIncognitoActive = incognito
        // Rebuilding an open panel for nothing threw the emoji list back to the top after every pick
        // Đang kéo thanh Độ mờ, Độ trong thì không dựng lại bảng, nếu không ngón tay sẽ tuột khỏi thanh
        if (changed && activePanel != ActivePanel.NONE && !glassDragging) renderActivePanel()
    }

    /** Chỉnh kính ngay trên bàn phím, nhìn thẳng vào ứng dụng đang mở phía sau. */
    fun toggleGlass() = toggle(ActivePanel.GLASS)

    fun toggleEmoji() = toggle(ActivePanel.EMOJI)

    fun toggleTextEdit() {
        selectionModeActive = false
        toggle(ActivePanel.TEXT_EDIT)
    }

    fun toggleClipboard(recentClips: List<String>) {
        lastRecentClips = recentClips
        toggle(ActivePanel.CLIPBOARD)
    }

    private fun toggle(panel: ActivePanel) {
        activePanel = if (activePanel == panel) ActivePanel.NONE else panel
        renderActivePanel()
    }

    fun toggleTranslate() {
        if (activePanel == ActivePanel.TRANSLATE) {
            close()
            return
        }
        val (src, wasSel) = onGrabContextText()
        val clip = if (src.isBlank()) onGrabClipboardText() else ""
        translateFromClipboard = src.isBlank() && clip.isNotBlank()
        translateSourceText = src.ifBlank { clip }
        translateWasSelected = wasSel && src.isNotBlank()
        translateOutputText = ""
        translateEngineLabel = ""
        translateBusy = false
        if (translateSourceText.isNotBlank()) {
            val analysis = SentenceIntentAnalyzer.analyze(translateSourceText)
            if (analysis.isLikelyEnglish && selectedTranslatePairIdx == 0) selectedTranslatePairIdx = 1
            else if (!analysis.isLikelyEnglish && selectedTranslatePairIdx == 1) selectedTranslatePairIdx = 0
        }
        activePanel = ActivePanel.TRANSLATE
        renderActivePanel()
        // Đoạn chép có mã hoặc số riêng tư thì chờ người dùng bấm Dịch
        if (translateSourceText.isNotBlank() && !(translateFromClipboard && SensitiveText.isSensitive(translateSourceText))) runTranslateNow()
    }

    fun toggleAiRewrite() {
        if (activePanel == ActivePanel.AI_REWRITE) {
            close()
            return
        }
        val (src, wasSel) = onGrabContextText()
        val clipText = if (src.isBlank()) onGrabClipboardText() else ""
        rewriteVariationIndex = 0
        rewriteOptions = emptyList()
        rewriteStatusNote = null
        rewriteEngineLabel = ""
        rewriteWaiting = false
        allowedClip = null
        rewriteSourceText = src.ifBlank { clipText }
        rewriteWasSelected = wasSel && src.isNotBlank()
        rewriteFromClipboard = src.isBlank() && clipText.isNotBlank()
        rewriteAnalysis = if (rewriteSourceText.isBlank()) null else SentenceIntentAnalyzer.analyze(rewriteSourceText)
        if (rewriteFromClipboard) selectedRewriteStyle = SmartRewriteEngine.Style.SMART_REPLY
        else if (prefs.aiAutoSuggestStyle) rewriteAnalysis?.let { selectedRewriteStyle = it.recommendedStyle }
        activePanel = ActivePanel.AI_REWRITE
        if (rewriteSourceText.isNotBlank()) runRewriteNow() else renderActivePanel()
    }

    // ---- Giọng nói ----

    fun showVoice(status: String) {
        if (activePanel != ActivePanel.VOICE) {
            activePanel = ActivePanel.VOICE
            voiceText = status
            renderActivePanel()
        } else {
            voiceText = status
            voiceStatus?.text = status
        }
    }

    fun voiceLevel(rms: Float) { waveView?.level(rms) }

    fun hideVoice() { if (activePanel == ActivePanel.VOICE) close() }

    private fun runTranslateNow() {
        val pair = InlineTranslateEngine.supportedPairs.getOrElse(selectedTranslatePairIdx) { InlineTranslateEngine.supportedPairs[0] }
        translateBusy = true
        renderActivePanel()
        val cloud = prefs.aiGeminiTranslate && (!translateFromClipboard || prefs.aiCloudClipboard)
        InlineTranslateEngine.translateDetailedAsync(
            text = translateSourceText,
            pair = pair,
            optionalGeminiApiKey = if (cloud) prefs.geminiApiKey else "",
            useGeminiAi = cloud
        ) { res ->
            translateBusy = false
            translateOutputText = res.translated
            translateEngineLabel = res.engineLabel
            if (activePanel == ActivePanel.TRANSLATE) renderActivePanel()
        }
    }

    private val rewriteNeedsConsent: Boolean
        get() = rewriteFromClipboard && prefs.geminiApiKey.isNotBlank() && !prefs.aiCloudClipboard &&
            allowedClip != rewriteSourceText && !SensitiveText.isSensitive(rewriteSourceText)

    private fun runRewriteNow() {
        rewriteStatusNote = null
        rewritePicked = 0
        SmartRewriteEngine.newToneStyle = prefs.newStyleTone
        SmartRewriteEngine.rewriteDetailedAsync(
            input = rewriteSourceText,
            style = selectedRewriteStyle,
            optionalGeminiApiKey = prefs.geminiApiKey,
            variationIndex = rewriteVariationIndex,
            allowCloud = !rewriteNeedsConsent
        ) { res ->
            rewriteOptions = res.alternatives.ifEmpty { listOf(res.primaryText) }.filter { it.isNotBlank() }.take(3)
            rewritePicked = 0
            rewriteAnalysis = res.analysis
            rewriteEngineLabel = res.engineLabel
            rewriteStatusNote = res.statusNote
            rewriteWaiting = res.partial
            if (activePanel == ActivePanel.AI_REWRITE) renderActivePanel()
        }
    }

    fun close() {
        repeatHandler.removeCallbacksAndMessages(null)
        emojiScroll = null
        waveView = null
        voiceStatus = null
        glassDragging = false
        val was = activePanel
        activePanel = ActivePanel.NONE
        selectionModeActive = false
        container.visibility = View.GONE
        container.removeAllViews()
        keyboardView.visibility = View.VISIBLE
        if (was != ActivePanel.NONE) onPanelChanged(ActivePanel.NONE)
    }

    fun release() = speaker.release()

    private fun renderActivePanel() {
        if (activePanel == ActivePanel.NONE) {
            activePanel = ActivePanel.EMOJI // để close() biết là vừa có bảng
            close()
            return
        }
        val p = currentPalette ?: return
        val extra = onPanelChanged(activePanel)
        // Same height as the keys, in landscape too (there it is well under the old 140 dp minimum)
        val targetHeight = (keyboardView.height.takeIf { it > dp(90f) } ?: dp(200f)) + extra
        keyboardView.visibility = View.INVISIBLE
        container.visibility = View.VISIBLE
        container.layoutParams = container.layoutParams.apply { height = targetHeight }
        container.removeAllViews()
        container.setPadding(dp(1f), dp(2f), dp(1f), dp(1f))
        emojiScroll = null; waveView = null; voiceStatus = null

        when (activePanel) {
            ActivePanel.EMOJI -> buildEmojiPanel(p)
            ActivePanel.TEXT_EDIT -> buildTextEditPanel(p)
            ActivePanel.CLIPBOARD -> buildClipboardPanel(p)
            ActivePanel.TRANSLATE -> buildTranslatePanel(p)
            ActivePanel.AI_REWRITE -> buildAiRewritePanel(p)
            ActivePanel.VOICE -> buildVoicePanel(p)
            ActivePanel.GLASS -> buildGlassPanel(p)
            ActivePanel.NONE -> Unit
        }
    }

    // ---- Khung chung của mọi bảng ----

    private val g: KeyGlass get() = glass!!
    /** Máy nằm ngang hoặc bàn phím thấp: thu gọn hàng trên và hàng dưới. */
    private val tight: Boolean get() = container.layoutParams.height < dp(215f)
    private val topRowPx: Int get() = dp(if (tight) 34f else 42f)
    private val bottomRowPx: Int get() = dp(if (tight) 38f else 50f)

    private fun slab(pad: Float = 0f): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = g.slab(25f)
        clipToOutline = true
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(7f); bottomMargin = dp(8f) }
    }

    /** Thanh chọn bằng giọt kính, dùng khi các mục vừa một hàng. */
    private fun segment(items: List<String>, selected: Int, onSelect: (Int) -> Unit): View {
        val p = currentPalette!!
        val style = LiquidStyle.of(p.isDark, g.onLens, p.textPrimary)
        return liquidSegment(context, items, selected, LiquidStyle(g.top, g.top, p.textPrimary, g.onLens, style.pill, style.rimBright, style.rimDim, 0, glow = g.glow), 42f, if (items.size > 4) 12.5f else 14f, onSelect)
            .apply { layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, topRowPx) }
    }

    /** Hàng chọn cuộn ngang, dùng khi có nhiều mục. */
    private fun chipRow(items: List<String>, selected: Int, trailing: View? = null, onSelect: (Int) -> Unit): View {
        val p = currentPalette!!
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4f), dp(4f), dp(4f), dp(4f)) }
        val scroll = EdgeFadeScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setFadingEdgeLength(dp(26f))
            addView(row)
        }
        items.forEachIndexed { i, label ->
            row.addView(label(label, 14f, if (i == selected) g.onLens else p.textPrimary, bold = i == selected).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14f), 0, dp(14f), 0)
                background = if (i == selected) g.lens() else g.touch()
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT)
                setOnClickListener { onSelect(i) }
                if (i == selected) scroll.post { scroll.scrollTo((left - scroll.width / 3).coerceAtLeast(0), 0) }
            })
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = g.slab(99f)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, topRowPx)
            addView(scroll, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            trailing?.let { addView(it) }
        }
    }

    private class Command(val label: String, val icon: Int = 0, val ink: Int? = null, val push: Boolean = false, val run: () -> Unit)

    /** Thanh lệnh dưới cùng: ABC, các lệnh phụ, rồi nút chính ở bên phải. */
    private fun bottomBar(commands: List<Command>, action: View): View {
        val p = currentPalette!!
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = g.slab(99f)
            setPadding(dp(5f), dp(4f), dp(5f), dp(4f))
        }
        (listOf(Command("ABC", ink = g.ink) { close() }) + commands).forEach { c ->
            if (c.push) bar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            val v: View = if (c.icon != 0) iconButton(c.icon, c.label, c.ink ?: p.textPrimary, c.run).apply { layoutParams = LinearLayout.LayoutParams(dp(44f), MATCH_PARENT) }
            else label(c.label, 14.5f, c.ink ?: p.textPrimary, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(13f), 0, dp(13f), 0)
                background = g.touch()
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT)
                setOnClickListener { c.run() }
            }
            bar.addView(v)
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, bottomRowPx)
            addView(bar, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginEnd = dp(8f) })
            addView(action)
        }
    }

    private fun orb(icon: Int, desc: String, bg: Drawable, ink: Int, onClick: () -> Unit): ImageView = iconButton(icon, desc, ink, onClick).apply {
        background = bg
        layoutParams = LinearLayout.LayoutParams(bottomRowPx, bottomRowPx)
    }

    private fun mainButton(text: String, enabled: Boolean = true, onClick: () -> Unit): TextView =
        label(text, 15f, currentPalette!!.textOnAccent, bold = true).apply {
            gravity = Gravity.CENTER
            background = g.accent()
            alpha = if (enabled) 1f else 0.5f
            isEnabled = enabled
            setPadding(dp(20f), 0, dp(20f), 0)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT)
            minWidth = dp(104f)
            setOnClickListener { onClick() }
        }

    private fun iconButton(icon: Int, desc: String, ink: Int, onClick: () -> Unit): ImageView = ImageView(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(ink)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = desc
        background = g.touch()
        setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        setOnClickListener { onClick() }
    }

    private fun label(text: String, sp: Float, color: Int, bold: Boolean = false): TextView = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        includeFontPadding = false
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        if (color != currentPalette?.textOnAccent) g.legible(this)
    }

    private fun hairline(inset: Float): View = View(context).apply {
        val ink = currentPalette!!.textPrimary
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(LiquidStyle.alpha(ink, 0.02f), LiquidStyle.alpha(ink, 0.15f), LiquidStyle.alpha(ink, 0.02f)))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(0.8f).coerceAtLeast(1)).apply { marginStart = dp(inset); marginEnd = dp(14f) }
    }

    private fun emptyHint(text: String): TextView = TextView(context).apply {
        this.text = text
        gravity = Gravity.CENTER
        setTextColor(currentPalette!!.textSecondary)
        g.legible(this)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setLineSpacing(0f, 1.15f)
        setPadding(dp(24f), dp(16f), dp(24f), dp(16f))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
    }

    private fun scroller(content: View): ScrollView = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength(dp(16f))
        overScrollMode = View.OVER_SCROLL_NEVER
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    // ---- Emoji ----

    private fun buildEmojiPanel(p: GlassPalette) {
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        container.addView(chipRow(emojiTabs, selectedEmojiTab) { i ->
            if (selectedEmojiTab != i) {
                selectedEmojiTab = i
                renderActivePanel()
            }
        })
        container.addView(slab(5f).apply { addView(scroll) })
        emojiScroll = scroll
        fillEmojiGrid(p)
        container.addView(bottomBar(
            listOf(Command("🔍  Tìm emoji", ink = p.textSecondary) { close(); onSearchEmoji() }),
            backspaceOrb(p)
        ))
        EmojiRepository.ensureLoaded(context) {
            if (activePanel == ActivePanel.EMOJI && emojiScroll === scroll && selectedEmojiTab in 1..EmojiRepository.groupCount) fillEmojiGrid(p)
        }
    }

    private fun fillEmojiGrid(p: GlassPalette) {
        val scroll = emojiScroll ?: return
        val tab = selectedEmojiTab
        val isKaomoji = tab == emojiTabs.lastIndex
        val isSymbols = tab == emojiTabs.lastIndex - 1
        val items = when {
            tab == 0 -> prefs.getRecentEmojis()
            isKaomoji -> kaomojiItems
            isSymbols -> symbolItems
            else -> EmojiRepository.group(tab - 1)
        }
        scroll.removeAllViews()
        scroll.addView(
            EmojiGridView(
                context = context,
                items = items,
                minCellWidthDp = if (isKaomoji) 112f else 45f,
                cellHeightDp = 46f,
                textSizeDp = if (isKaomoji) 14f else if (isSymbols) 20f else 27f,
                textColor = p.textPrimary,
                highlightColor = if (p.isDark) Color.argb(70, 210, 225, 255) else Color.argb(210, 255, 255, 255),
                onPick = { item ->
                    if (!isKaomoji && !isSymbols && !isIncognitoActive) prefs.recordRecentEmoji(item)
                    onInsertText(item)
                }
            )
        )
        scroll.scrollTo(0, 0)
    }

    /** Deletes on touch and keeps deleting while held, like the key it stands in for. */
    @SuppressLint("ClickableViewAccessibility")
    private fun repeatingDelete(view: View) {
        val repeater = object : Runnable {
            override fun run() {
                if (activePanel == ActivePanel.NONE) return
                onBackspace()
                repeatHandler.postDelayed(this, 62L)
            }
        }
        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    onBackspace()
                    repeatHandler.postDelayed(repeater, 380L)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    repeatHandler.removeCallbacks(repeater)
                }
            }
            true
        }
    }

    private fun backspaceOrb(p: GlassPalette): View =
        orb(R.drawable.ic_g_backspace, "Xóa", g.slab(99f), p.textPrimary) {}.also { repeatingDelete(it) }

    // ---- Sửa văn bản ----

    private fun buildTextEditPanel(p: GlassPalette) {
        container.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = g.slab(99f)
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, topRowPx)
            listOf("Chọn hết" to "SELECT_ALL", "Sao chép" to "COPY", "Cắt" to "CUT", "Dán" to "PASTE").forEach { (text, cmd) ->
                addView(label(text, 14f, p.textPrimary, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = g.touch()
                    setOnClickListener { onEditCommand(cmd, selectionModeActive) }
                }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            }
        })

        fun cell(text: String, icon: Int, cmd: String): View {
            val on = cmd == "TOGGLE_SELECT" && selectionModeActive
            val v: View = if (icon != 0) iconButton(icon, text, p.textPrimary) { onEditCommand(cmd, selectionModeActive) }
            else label(text, 16f, if (on) g.onLens else p.textPrimary, bold = true).apply {
                gravity = Gravity.CENTER
                background = if (on) g.lens() else g.touch()
                setOnClickListener {
                    if (cmd == "TOGGLE_SELECT") {
                        selectionModeActive = !selectionModeActive
                        renderActivePanel()
                    } else onEditCommand(cmd, selectionModeActive)
                }
            }
            if (cmd == "BACKSPACE") repeatingDelete(v)
            return v
        }
        val body = slab(5f)
        listOf(
            listOf(Triple("Đầu", 0, "HOME"), Triple("Lên", R.drawable.ic_g_up, "UP"), Triple("Cuối", 0, "END")),
            listOf(Triple("Trái", R.drawable.ic_g_left, "LEFT"), Triple(if (selectionModeActive) "Đang chọn" else "Chọn", 0, "TOGGLE_SELECT"), Triple("Phải", R.drawable.ic_g_right, "RIGHT")),
            listOf(Triple("Xóa từ", 0, "DEL_WORD"), Triple("Xuống", R.drawable.ic_g_down, "DOWN"), Triple("Xóa", R.drawable.ic_g_backspace, "BACKSPACE"))
        ).forEachIndexed { i, row ->
            if (i > 0) body.addView(hairline(14f))
            body.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                row.forEach { (text, icon, cmd) -> addView(cell(text, icon, cmd), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { setMargins(dp(3f), dp(2f), dp(3f), dp(2f)) }) }
            }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        container.addView(body)
        container.addView(bottomBar(
            listOf(Command("Hoàn tác") { onEditCommand("UNDO", false) }, Command("Làm lại") { onEditCommand("REDO", false) }),
            orb(R.drawable.ic_g_check, "Xong", g.accent(), p.textOnAccent) { close() }
        ))
    }

    // ---- Bộ nhớ tạm ----

    private fun buildClipboardPanel(p: GlassPalette) {
        container.addView(segment(listOf("Vừa chép", "Đã ghim", "Mẫu câu"), selectedClipboardTab) { i ->
            selectedClipboardTab = i
            container.postDelayed({ if (activePanel == ActivePanel.CLIPBOARD) renderActivePanel() }, 190L)
        })
        val pinned = prefs.getPinnedClips()
        val rows = when (selectedClipboardTab) {
            0 -> lastRecentClips.take(14)
            1 -> pinned
            else -> prefs.getQuickPhrases()
        }
        val body = slab()
        if (rows.isEmpty()) body.addView(emptyHint(when {
            selectedClipboardTab == 0 && isIncognitoActive -> "Đang ẩn danh nên đoạn bạn chép không được lưu lại."
            selectedClipboardTab == 0 -> "Chưa chép gì. Đoạn bạn sao chép sẽ nằm ở đây."
            selectedClipboardTab == 1 -> "Chưa ghim mục nào. Chạm biểu tượng ghim ở mục vừa chép để giữ lại."
            else -> "Chưa có mẫu câu. Chạm Lưu đoạn vừa chép, hoặc thêm trong phần cài đặt."
        })) else {
            val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6f), dp(5f), dp(6f), dp(5f)) }
            rows.forEachIndexed { i, text ->
                if (i > 0) list.addView(hairline(56f))
                list.addView(clipRow(p, text, text in pinned))
            }
            body.addView(scroller(list))
        }
        container.addView(body)
        val command = when (selectedClipboardTab) {
            0 -> if (rows.isEmpty()) null else Command("Xóa tạm", ink = g.danger, push = true) {
                onClearRecentClipboard()
                lastRecentClips = emptyList()
                renderActivePanel()
            }
            2 -> lastRecentClips.firstOrNull()?.let { Command("Lưu đoạn vừa chép", push = true) { prefs.addQuickPhrase(it); renderActivePanel() } }
            else -> null
        }
        container.addView(bottomBar(listOfNotNull(command), backspaceOrb(p)))
    }

    private fun clipRow(p: GlassPalette, text: String, pinned: Boolean): View {
        val phrase = selectedClipboardTab == 2
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = g.touch(18f)
            minimumHeight = dp(52f)
            setPadding(dp(8f), dp(5f), dp(4f), dp(5f))
            addView(ImageView(context).apply {
                setImageResource(if (phrase) R.drawable.ic_t_short else R.drawable.vec_ic_clipboard)
                imageTintList = ColorStateList.valueOf(g.ink)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(LiquidStyle.alpha(g.ink, if (p.isDark) 0.17f else 0.12f)) }
            }, LinearLayout.LayoutParams(dp(36f), dp(36f)))
            addView(label(text.replace("\n", " ").take(160), 15f, p.textPrimary).apply {
                isSingleLine = false
                maxLines = 2
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12f); marginEnd = dp(6f) })
            val icon = if (phrase) R.drawable.ic_g_close else if (pinned) R.drawable.ic_g_pin_on else R.drawable.ic_g_pin
            val desc = if (phrase) "Xóa mẫu câu" else if (pinned) "Bỏ ghim" else "Ghim"
            addView(iconButton(icon, desc, if (pinned) g.ink else p.textSecondary) {
                if (phrase) prefs.removeQuickPhrase(text) else prefs.togglePinClip(text)
                renderActivePanel()
            }, LinearLayout.LayoutParams(dp(44f), dp(44f)))
            setOnClickListener {
                onInsertText(text)
                close()
            }
        }
    }

    // ---- Dịch ----

    private fun buildTranslatePanel(p: GlassPalette) {
        val pairs = InlineTranslateEngine.supportedPairs
        val swap = iconButton(R.drawable.ic_g_swap, "Đổi chiều dịch", g.ink) {
            selectedTranslatePairIdx = InlineTranslateEngine.findReversePairIndex(selectedTranslatePairIdx)
            if (translateSourceText.isNotBlank()) runTranslateNow() else renderActivePanel()
        }.apply { layoutParams = LinearLayout.LayoutParams(topRowPx, MATCH_PARENT) }
        container.addView(chipRow(pairs.map { it.label }, selectedTranslatePairIdx, swap) { i ->
            selectedTranslatePairIdx = i
            if (translateSourceText.isNotBlank()) runTranslateNow() else renderActivePanel()
        })

        val body = slab()
        val done = !translateBusy && translateOutputText.isNotBlank() && !translateOutputText.startsWith("[")
        if (translateSourceText.isBlank()) body.addView(emptyHint("Gõ câu cần dịch, bôi đen hoặc sao chép một đoạn, rồi mở lại bảng này."))
        else {
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18f), dp(14f), dp(18f), dp(6f)) }
            col.addView(label(translateSourceText.replace("\n", " "), 13.5f, p.textSecondary).apply { isSingleLine = false; maxLines = 2 })
            col.addView(label(
                when { translateBusy -> "Đang dịch…"; translateOutputText.isBlank() -> "Đoạn vừa chép có mã hoặc số riêng tư. Bấm Dịch nếu bạn vẫn muốn dịch."; else -> translateOutputText },
                if (translateOutputText.length > 90 || !done) 17f else 20f, p.textPrimary
            ).apply {
                isSingleLine = false
                ellipsize = null
                setLineSpacing(0f, 1.18f)
                alpha = if (translateBusy) 0.6f else 1f
                setPadding(0, dp(9f), 0, dp(6f))
            })
            body.addView(scroller(col))
            if (done) body.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8f), 0, dp(16f), dp(4f))
                val target = pairs.getOrNull(selectedTranslatePairIdx)?.target.orEmpty()
                addView(iconButton(R.drawable.ic_g_sound, "Nghe bản dịch", g.ink) { speaker.speak(translateOutputText, target) }, LinearLayout.LayoutParams(dp(44f), dp(40f)))
                addView(iconButton(R.drawable.vec_ic_clipboard, "Chép bản dịch", g.ink) { onCopyText(translateOutputText) }, LinearLayout.LayoutParams(dp(44f), dp(40f)))
                addView(label(translateEngineLabel, 12f, p.textSecondary).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            })
        }
        container.addView(body)

        val again = Command("Dịch lại") {
            val (s, sel) = onGrabContextText()
            val eff = s.ifBlank { onGrabClipboardText() }
            if (eff.isNotBlank()) {
                translateSourceText = eff
                translateFromClipboard = s.isBlank()
                translateWasSelected = sel && s.isNotBlank()
                runTranslateNow()
            }
        }
        val insert = Command("Chèn thêm") {
            onInsertText(translateOutputText)
            close()
        }
        val action = if (done || translateBusy || translateSourceText.isBlank()) mainButton(if (translateFromClipboard) "Chèn" else "Thay thế", done) {
            if (translateFromClipboard) onInsertText(translateOutputText)
            else onReplaceContextText(translateOutputText, translateWasSelected, translateSourceText.length)
            close()
        } else mainButton("Dịch") { runTranslateNow() }
        container.addView(bottomBar(if (done && !translateFromClipboard) listOf(again, insert) else listOf(again), action))
    }

    // ---- AI ----

    private fun buildAiRewritePanel(p: GlassPalette) {
        val styles = SmartRewriteEngine.Style.values()
        container.addView(segment(styles.map { it.label }, selectedRewriteStyle.ordinal) { i ->
            selectedRewriteStyle = styles[i]
            rewriteVariationIndex = 0
            if (selectedRewriteStyle == SmartRewriteEngine.Style.SMART_REPLY && rewriteSourceText.isBlank()) takeClipboard()
            container.postDelayed({
                if (activePanel == ActivePanel.AI_REWRITE) { if (rewriteSourceText.isNotBlank()) runRewriteNow() else renderActivePanel() }
            }, 190L)
        })
        val reply = selectedRewriteStyle == SmartRewriteEngine.Style.SMART_REPLY
        val body = slab()
        if (rewriteSourceText.isBlank()) {
            body.addView(emptyHint(if (reply) "Sao chép tin nhắn bạn nhận được, rồi bấm Lấy tin đã chép để có sẵn câu trả lời."
                else "Gõ câu của bạn rồi mở lại bảng này. Viết không dấu hoặc viết tắt cũng được."))
        } else {
            val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8f), dp(10f), dp(8f), dp(8f)) }
            list.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10f), 0, dp(10f), dp(5f))
                val head = if (reply) "Trả lời: ${rewriteSourceText.replace("\n", " ")}" else "Gợi ý viết lại"
                addView(label(head, 13f, g.ink, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(10f) })
                addView(label(if (rewriteWaiting) "Gemini đang viết…" else rewriteEngineLabel.removePrefix("✦ "), 12f, p.textSecondary))
            })
            rewriteStatusNote?.let { list.addView(noteText(p, it)) }
            if (rewriteNeedsConsent) list.addView(consentRow(p))
            if (rewriteOptions.isEmpty() && rewriteStatusNote == null) list.addView(noteText(p, "Mình chưa chắc câu này cần gì nên không gợi ý bừa. Thử kiểu khác ở hàng trên."))
            rewriteOptions.forEachIndexed { i, text ->
                val picked = !reply && i == rewritePicked && rewriteOptions.size > 1
                if (i > 0 && !picked && i - 1 != rewritePicked || i > 0 && reply) list.addView(hairline(12f))
                list.addView(label(text, 15.5f, p.textPrimary).apply {
                    isSingleLine = false
                    ellipsize = null
                    setLineSpacing(0f, 1.15f)
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    background = if (picked) g.lens(18f) else g.touch(18f)
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    setOnClickListener {
                        if (reply) {
                            onInsertText(text)
                            close()
                        } else if (rewritePicked != i) {
                            rewritePicked = i
                            renderActivePanel()
                        } else applyRewrite()
                    }
                })
            }
            body.addView(scroller(list))
        }
        container.addView(body)

        val more = Command("Câu khác") {
            if (rewriteSourceText.isNotBlank()) {
                rewriteVariationIndex++
                runRewriteNow()
            }
        }
        val current = rewriteOptions.getOrNull(rewritePicked).orEmpty()
        if (reply) container.addView(bottomBar(if (rewriteOptions.isEmpty()) emptyList() else listOf(more), mainButton("Lấy tin đã chép") {
            takeClipboard()
            rewriteVariationIndex = 0
            if (rewriteSourceText.isNotBlank()) runRewriteNow() else renderActivePanel()
        })) else container.addView(bottomBar(
            if (current.isBlank()) emptyList() else listOf(more, Command("Chép") { onCopyText(current) }),
            mainButton(if (rewriteFromClipboard) "Chèn" else "Thay thế", current.isNotBlank()) { applyRewrite() }
        ))
    }

    private fun applyRewrite() {
        val text = rewriteOptions.getOrNull(rewritePicked).orEmpty()
        if (text.isBlank()) return
        if (rewriteFromClipboard) onInsertText(text) else onReplaceContextText(text, rewriteWasSelected, rewriteSourceText.length)
        close()
    }

    private fun takeClipboard() {
        val clip = onGrabClipboardText()
        if (clip.isBlank()) return
        rewriteSourceText = clip
        rewriteFromClipboard = true
        rewriteWasSelected = false
        rewriteAnalysis = SentenceIntentAnalyzer.analyze(clip)
    }

    private fun noteText(p: GlassPalette, text: String): View = label(text, 13.5f, p.textSecondary).apply {
        isSingleLine = false
        ellipsize = null
        setLineSpacing(0f, 1.12f)
        setPadding(dp(12f), dp(5f), dp(12f), dp(7f))
    }

    /** Tin nhắn chép từ ứng dụng khác là của người khác, nên phải hỏi trước khi gửi ra ngoài máy. */
    private fun consentRow(p: GlassPalette): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(noteText(p, "Gợi ý dưới đây làm ngay trong máy. Gửi tin này lên Gemini để có câu sát ý hơn?"))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10f), 0, dp(10f), dp(8f))
            listOf("Gửi lần này" to false, "Luôn cho phép" to true).forEach { (text, always) ->
                addView(label(text, 13.5f, if (always) p.textPrimary else p.textOnAccent, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = if (always) g.lens() else g.accent()
                    setOnClickListener {
                        if (always) prefs.aiCloudClipboard = true
                        allowedClip = rewriteSourceText
                        runRewriteNow()
                    }
                }, LinearLayout.LayoutParams(0, dp(38f), 1f).apply { marginEnd = if (always) 0 else dp(8f) })
            }
        })
    }

    // ---- Nói để gõ ----

    private fun buildVoicePanel(p: GlassPalette) {
        val status = label(voiceText, 14f, p.textSecondary).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, topRowPx)
        }
        voiceStatus = status
        container.addView(status)
        val wave = VoiceWaveView(context, g.ink)
        waveView = wave
        container.addView(slab().apply {
            addView(wave, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            if (!tight) addView(label("Đọc “dấu phẩy”, “dấu chấm”, “chấm hỏi”, “xuống dòng” để thêm dấu câu", 12.5f, p.textSecondary).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12f), 0, dp(12f), dp(14f))
            })
        })
        container.addView(bottomBar(
            listOf(Command("Xóa câu cuối") { onDeleteLastSentence() }),
            orb(R.drawable.ic_g_pause, "Dừng nghe", g.red(), Color.WHITE) { onStopVoice() }
        ))
    }

    // ---- Độ mờ và độ trong ----

    private fun buildGlassPanel(p: GlassPalette) {
        if (!tight) container.addView(label(if (p.clear) "Kéo và nhìn ngay ứng dụng phía sau" else "Máy đang tắt làm mờ nên nền tạm dùng màu đặc", 13.5f, p.textSecondary).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, topRowPx)
        })
        fun slider(title: String, value: Int, set: (Int) -> Unit) = container.addView(
            GlassSlider(context, g, title, value, { glassDragging = true; set(it) }) {
                glassDragging = false
                if (activePanel == ActivePanel.GLASS) container.post { if (activePanel == ActivePanel.GLASS) renderActivePanel() }
            },
            LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { bottomMargin = dp(if (tight) 6f else 9f) }
        )
        slider("Độ mờ", prefs.glassBlurPct) { prefs.glassBlurPct = it }
        slider("Độ trong", prefs.glassClarityPct) { prefs.glassClarityPct = it }
        container.addView(bottomBar(
            listOf(Command("Về mặc định") { prefs.resetGlass(); renderActivePanel() }, Command("Thêm") { close(); onOpenGlassSettings() }),
            orb(R.drawable.ic_g_check, "Xong", g.accent(), p.textOnAccent) { close() }
        ))
    }

    private val density = context.resources.displayMetrics.density

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

    companion object {
        fun fillNorm(prefs: KeyboardPrefs): Float = 1f - prefs.keyClarityPct / 100f
    }
}
