package com.example.coloros17ime.ui.keyboard

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.coloros17ime.KeyboardPrefs
import com.example.coloros17ime.core.ai.InlineTranslateEngine
import com.example.coloros17ime.core.ai.SentenceIntentAnalyzer
import com.example.coloros17ime.core.ai.SmartRewriteEngine
import com.example.coloros17ime.core.emoji.EmojiRepository
import com.example.coloros17ime.ui.theme.GlassPalette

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
    private val onSearchEmoji: () -> Unit = {}
) {
    enum class ActivePanel { NONE, EMOJI, TEXT_EDIT, CLIPBOARD, TRANSLATE, AI_REWRITE }

    var activePanel: ActivePanel = ActivePanel.NONE
        private set

    private var currentPalette: GlassPalette? = null
    private var selectedEmojiTab = 0
    private var selectedClipboardTab = 0 // 0: Bộ nhớ tạm, 1: Mẫu câu nhanh
    private var selectionModeActive = false
    private var lastRecentClips: List<String> = emptyList()
    private var isIncognitoActive = false
    private var selectedTranslatePairIdx = 0
    private var translateSourceText = ""
    private var translateWasSelected = false
    private var translateOutputText = ""
    private var translateEngineLabel = ""
    private var translateBusy = false

    private var selectedRewriteStyle = SmartRewriteEngine.Style.GRAMMAR
    private var rewriteSourceText = ""
    private var rewriteWasSelected = false
    private var rewriteFromClipboard = false
    private var rewriteOutputText = ""
    private var rewriteAlternatives: List<String> = emptyList()
    private var rewriteAnalysis: SentenceIntentAnalyzer.SentenceAnalysis? = null
    private var rewriteEngineLabel = ""
    private var rewriteStatusNote: String? = null
    private var rewriteVariationIndex = 0
    private var rewriteBusy = false

    // Recent, the nine Unicode groups, symbols, kaomoji
    private val emojiTabs = listOf(
        "🕘" to "Gần đây", "😀" to "Mặt cười", "👋" to "Con người", "🐻" to "Động vật và thiên nhiên",
        "🍔" to "Đồ ăn", "🚗" to "Du lịch", "⚽" to "Hoạt động", "💡" to "Đồ vật",
        "❤️" to "Biểu tượng", "🏁" to "Cờ", "π" to "Ký tự", "^_^" to "Kaomoji"
    )

    private val symbolItems = listOf("•", "·", "—", "–", "…", "«", "»", "„", "“", "”", "™", "©", "®", "°", "±", "×", "÷", "≈", "≠", "≤", "≥", "∞", "√", "π", "€", "£", "¥", "₫", "←", "→", "↑", "↓", "✓", "✗", "★", "☆", "✦", "½", "¼", "¾", "²", "³", "№", "§", "¶", "†", "♪", "♫", "Ω", "µ", "∑", "∆")
    private val kaomojiItems = listOf("(＾▽＾)", "(｡•̀ᴗ-)✧", "(つ≧▽≦)つ", "¯\\_(ツ)_/¯", "(╯°□°)╯︵ ┻━┻", "(ಥ﹏ಥ)", "( •_•)>⌐■-■", "(⌐■_■)", "ʕ•ᴥ•ʔ", "(づ｡◕‿‿◕｡)づ", "(¬‿¬)", "(*^▽^*)", "(•‿•)", "(>_<)", "(T_T)", "(^_^)v", "(✿◠‿◠)", "(ง'̀-'́)ง")

    private val repeatHandler = Handler(Looper.getMainLooper())
    private var emojiScroll: ScrollView? = null

    fun applyTheme(palette: GlassPalette, incognito: Boolean) {
        val changed = currentPalette != palette || isIncognitoActive != incognito
        currentPalette = palette
        isIncognitoActive = incognito
        // Rebuilding an open panel for nothing threw the emoji list back to the top after every pick
        if (changed && activePanel != ActivePanel.NONE) {
            renderActivePanel()
        }
    }

    fun toggleEmoji() {
        activePanel = if (activePanel == ActivePanel.EMOJI) ActivePanel.NONE else ActivePanel.EMOJI
        renderActivePanel()
    }

    fun toggleTextEdit() {
        selectionModeActive = false
        activePanel = if (activePanel == ActivePanel.TEXT_EDIT) ActivePanel.NONE else ActivePanel.TEXT_EDIT
        renderActivePanel()
    }

    fun toggleClipboard(recentClips: List<String>) {
        lastRecentClips = recentClips
        activePanel = if (activePanel == ActivePanel.CLIPBOARD) ActivePanel.NONE else ActivePanel.CLIPBOARD
        renderActivePanel()
    }

    fun toggleTranslate() {
        if (activePanel == ActivePanel.TRANSLATE) {
            close()
            return
        }
        val (src, wasSel) = onGrabContextText()
        val effectiveSrc = src.ifBlank { onGrabClipboardText() }
        translateSourceText = effectiveSrc
        translateWasSelected = wasSel && src.isNotBlank()
        translateOutputText = ""
        translateEngineLabel = ""
        translateBusy = false
        if (effectiveSrc.isNotBlank()) {
            val analysis = SentenceIntentAnalyzer.analyze(effectiveSrc)
            if (analysis.isLikelyEnglish && selectedTranslatePairIdx == 0) selectedTranslatePairIdx = 1
            else if (!analysis.isLikelyEnglish && selectedTranslatePairIdx == 1) selectedTranslatePairIdx = 0
        }
        activePanel = ActivePanel.TRANSLATE
        renderActivePanel()
        if (effectiveSrc.isNotBlank()) runTranslateNow()
    }

    fun toggleAiRewrite() {
        try {
            if (activePanel == ActivePanel.AI_REWRITE) {
                close()
                return
            }
            val (src, wasSel) = onGrabContextText()
            val clipText = onGrabClipboardText()
            rewriteVariationIndex = 0
            rewriteOutputText = ""
            rewriteAlternatives = emptyList()
            rewriteStatusNote = null
            rewriteEngineLabel = ""
            rewriteBusy = false

            if (src.isNotBlank()) {
                rewriteSourceText = src
                rewriteWasSelected = wasSel
                rewriteFromClipboard = false
                val analysis = SentenceIntentAnalyzer.analyze(src)
                rewriteAnalysis = analysis
                if (prefs.aiAutoSuggestStyle) selectedRewriteStyle = analysis.recommendedStyle
            } else if (clipText.isNotBlank()) {
                rewriteSourceText = clipText
                rewriteWasSelected = false
                rewriteFromClipboard = true
                rewriteAnalysis = SentenceIntentAnalyzer.analyze(clipText)
                selectedRewriteStyle = SmartRewriteEngine.Style.SMART_REPLY
            } else {
                rewriteSourceText = ""
                rewriteWasSelected = false
                rewriteFromClipboard = false
                rewriteAnalysis = null
            }

            activePanel = ActivePanel.AI_REWRITE
            renderActivePanel()
            if (rewriteSourceText.isNotBlank()) runRewriteNow()
        } catch (_: Exception) {
            rewriteBusy = false
            rewriteOutputText = "Không thể khởi chạy AI lúc này, hãy thử lại."
            if (activePanel == ActivePanel.AI_REWRITE) renderActivePanel()
        }
    }

    private fun runTranslateNow() {
        val pair = InlineTranslateEngine.supportedPairs.getOrElse(selectedTranslatePairIdx) {
            InlineTranslateEngine.supportedPairs[0]
        }
        translateBusy = true
        translateOutputText = "Đang dịch (${pair.label})..."
        renderActivePanel()
        InlineTranslateEngine.translateDetailedAsync(
            text = translateSourceText,
            pair = pair,
            optionalGeminiApiKey = prefs.geminiApiKey,
            useGeminiAi = prefs.aiGeminiTranslate
        ) { res ->
            translateBusy = false
            translateOutputText = res.translated
            translateEngineLabel = res.engineLabel
            if (activePanel == ActivePanel.TRANSLATE) renderActivePanel()
        }
    }

    private fun runRewriteNow() {
        try {
            rewriteBusy = true
            rewriteStatusNote = null
            rewriteOutputText = if (selectedRewriteStyle == SmartRewriteEngine.Style.SMART_REPLY) {
                "Đang tạo 3 gợi ý trả lời thông minh..."
            } else {
                "Đang tối ưu câu (${selectedRewriteStyle.label})..."
            }
            renderActivePanel()
            SmartRewriteEngine.rewriteDetailedAsync(
                input = rewriteSourceText,
                style = selectedRewriteStyle,
                optionalGeminiApiKey = prefs.geminiApiKey,
                variationIndex = rewriteVariationIndex
            ) { res ->
                rewriteBusy = false
                rewriteOutputText = res.primaryText
                rewriteAlternatives = res.alternatives
                rewriteAnalysis = res.analysis
                rewriteEngineLabel = res.engineLabel
                rewriteStatusNote = res.statusNote
                if (activePanel == ActivePanel.AI_REWRITE) renderActivePanel()
            }
        } catch (_: Exception) {
            rewriteBusy = false
            rewriteOutputText = rewriteSourceText
            if (activePanel == ActivePanel.AI_REWRITE) renderActivePanel()
        }
    }

    fun close() {
        repeatHandler.removeCallbacksAndMessages(null)
        emojiScroll = null
        activePanel = ActivePanel.NONE
        selectionModeActive = false
        container.visibility = View.GONE
        container.removeAllViews()
        keyboardView.visibility = View.VISIBLE
    }

    private fun renderActivePanel() {
        if (activePanel == ActivePanel.NONE) {
            close()
            return
        }
        val p = currentPalette ?: return
        // Same height as the keys, in landscape too (there it is well under the old 140 dp minimum)
        val targetHeight = keyboardView.height.takeIf { it > dp(90f) } ?: dp(200f)
        keyboardView.visibility = View.INVISIBLE
        container.visibility = View.VISIBLE
        container.layoutParams = container.layoutParams.apply { height = targetHeight }
        container.removeAllViews()
        container.setPadding(dp(4f), dp(4f), dp(4f), dp(4f))

        when (activePanel) {
            ActivePanel.EMOJI -> buildEmojiPanel(p)
            ActivePanel.TEXT_EDIT -> buildTextEditPanel(p)
            ActivePanel.CLIPBOARD -> buildClipboardPanel(p)
            ActivePanel.TRANSLATE -> buildTranslatePanel(p)
            ActivePanel.AI_REWRITE -> buildAiRewritePanel(p)
            ActivePanel.NONE -> Unit
        }
    }

    private fun buildEmojiPanel(p: GlassPalette) {
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = false
        }
        emojiScroll = scroll
        container.addView(scroll)
        fillEmojiGrid(p)

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36f)).apply {
                topMargin = dp(3f)
            }
        }
        bar.addView(barButton("ABC", p, widthDp = 52f, accent = true) { close() })
        bar.addView(barButton("🔍", p, widthDp = 40f, accent = false) {
            close()
            onSearchEmoji()
        }.apply { contentDescription = "Tìm emoji" })

        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        val tabRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabViews = ArrayList<TextView>(emojiTabs.size)
        fun styleTabs() = tabViews.forEachIndexed { idx, tv ->
            tv.background = if (idx == selectedEmojiTab) makePill(p.keyNormalPressed, p.keyBorderTop, 11f) else null
        }
        emojiTabs.forEachIndexed { idx, (icon, name) ->
            val tv = TextView(context).apply {
                text = icon
                contentDescription = name
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, if (icon.length > 2) 12f else 17f)
                setTextColor(p.textPrimary)
                layoutParams = LinearLayout.LayoutParams(dp(38f), dp(32f)).apply { marginEnd = dp(2f) }
                setOnClickListener {
                    if (selectedEmojiTab != idx) {
                        selectedEmojiTab = idx
                        styleTabs()
                        fillEmojiGrid(p)
                    }
                }
            }
            tabViews.add(tv)
            tabRow.addView(tv)
        }
        styleTabs()
        tabScroll.addView(tabRow)
        bar.addView(tabScroll)
        bar.addView(makeBackspaceButton(p, widthDp = 48f))
        container.addView(bar)

        EmojiRepository.ensureLoaded(context) {
            if (activePanel == ActivePanel.EMOJI && emojiScroll === scroll && selectedEmojiTab in 1..EmojiRepository.groupCount) {
                fillEmojiGrid(p)
            }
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
                minCellWidthDp = if (isKaomoji) 112f else 43f,
                cellHeightDp = 42f,
                textSizeDp = if (isKaomoji) 14f else if (isSymbols) 20f else 26f,
                textColor = p.textPrimary,
                highlightColor = p.keyNormalPressed,
                onPick = { item ->
                    if (!isKaomoji && !isSymbols && !isIncognitoActive) prefs.recordRecentEmoji(item)
                    onInsertText(item)
                }
            )
        )
        scroll.scrollTo(0, 0)
    }

    private fun barButton(label: String, p: GlassPalette, widthDp: Float, accent: Boolean, onClick: () -> Unit) =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (accent) p.textOnAccent else p.textPrimary)
            background = makePill(if (accent) p.keyAccentStart else p.keySpecialTop, p.keyBorderTop, 11f)
            layoutParams = LinearLayout.LayoutParams(dp(widthDp), LinearLayout.LayoutParams.MATCH_PARENT).apply {
                marginEnd = dp(5f)
            }
            setOnClickListener { onClick() }
        }

    /** Deletes on touch and keeps deleting while held, like the key it stands in for. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun makeBackspaceButton(p: GlassPalette, widthDp: Float): TextView {
        val view = barButton("⌫", p, widthDp, accent = false) {}
        view.textSize = 17f
        view.contentDescription = "Xóa"
        val repeater = object : Runnable {
            override fun run() {
                if (activePanel == ActivePanel.NONE) return
                onBackspace()
                repeatHandler.postDelayed(this, 62L)
            }
        }
        view.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    onBackspace()
                    repeatHandler.postDelayed(repeater, 380L)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> repeatHandler.removeCallbacks(repeater)
            }
            true
        }
        return view
    }

    private fun buildTextEditPanel(p: GlassPalette) {
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val dpad = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.25f)
        }
        dpad.addView(makeActionRow(p, listOf("Đầu" to "HOME", "▲" to "UP", "Cuối" to "END")))
        dpad.addView(
            makeActionRow(
                p,
                listOf(
                    "◀" to "LEFT",
                    (if (selectionModeActive) "✓ Chọn" else "Chọn") to "TOGGLE_SELECT",
                    "▶" to "RIGHT"
                ),
                highlightCenter = selectionModeActive
            )
        )
        dpad.addView(makeActionRow(p, listOf("Xóa từ" to "DEL_WORD", "▼" to "DOWN", "⌫" to "BACKSPACE")))
        body.addView(dpad)

        val side = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.85f).apply {
                marginStart = dp(6f)
            }
        }
        listOf(
            "Chọn hết" to "SELECT_ALL",
            "Sao chép" to "COPY",
            "Cắt" to "CUT",
            "Dán" to "PASTE"
        ).forEach { (label, cmd) ->
            side.addView(makeGlassButton(label, p, accent = cmd == "PASTE") {
                onEditCommand(cmd, selectionModeActive)
            })
        }
        body.addView(side)
        container.addView(body)
        container.addView(
            buildOverlayFooter(p, includeBackspace = false, extra = listOf("↶ Hoàn tác" to "UNDO", "↷ Làm lại" to "REDO"))
        )
    }

    private fun buildClipboardPanel(p: GlassPalette) {
        // Dual Tab Header: [📋 Bộ nhớ tạm] [⚡ Mẫu câu nhanh] + Action Button
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34f))
        }

        listOf("📋 Bộ nhớ tạm", "⚡ Mẫu câu nhanh").forEachIndexed { idx, label ->
            val selected = selectedClipboardTab == idx
            val tabBtn = TextView(context).apply {
                text = label
                textSize = 11.5f
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (selected) p.textOnAccent else p.textPrimary)
                setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                background = makePill(if (selected) p.keyAccentStart else p.keySpecialTop, p.keyBorderTop, 11f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(5f) }
                setOnClickListener {
                    selectedClipboardTab = idx
                    renderActivePanel()
                }
            }
            header.addView(tabBtn)
        }

        header.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })

        val rightActionBtn = TextView(context).apply {
            text = if (selectedClipboardTab == 0) "Xóa tạm" else "+ Lưu Clip"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.textPrimary)
            setPadding(dp(9f), dp(4f), dp(9f), dp(4f))
            background = makePill(p.keySpecialTop, p.keyBorderTop, 10f)
            setOnClickListener {
                if (selectedClipboardTab == 0) {
                    onClearRecentClipboard()
                    lastRecentClips = emptyList()
                } else {
                    lastRecentClips.firstOrNull()?.let { prefs.addQuickPhrase(it) }
                }
                renderActivePanel()
            }
        }
        header.addView(rightActionBtn)
        container.addView(header)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4f)
            }
        }
        val listLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (selectedClipboardTab == 0) {
            val pinned = prefs.getPinnedClips()
            val combined = (pinned + lastRecentClips.filter { it !in pinned }).take(14)

            if (combined.isEmpty()) {
                val empty = TextView(context).apply {
                    text = if (isIncognitoActive) {
                        "🕶️ Chế độ Ẩn danh đang tắt lưu lịch sử Clipboard."
                    } else {
                        "Chưa có mục sao chép (nhấn giữ mục để ghim)."
                    }
                    gravity = Gravity.CENTER
                    setTextColor(p.textSecondary)
                    setPadding(dp(12f), dp(26f), dp(12f), dp(26f))
                }
                listLayout.addView(empty)
            } else {
                combined.forEach { clip ->
                    val isPinned = clip in pinned
                    val card = TextView(context).apply {
                        text = (if (isPinned) "📌 " else "") + clip.replace("\n", " ").take(90)
                        setTextColor(p.textPrimary)
                        textSize = 13.5f
                        maxLines = 2
                        setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
                        background = makePill(
                            if (isPinned) p.keySpecialTop else p.keyNormalTop,
                            if (isPinned) p.keyAccentStart else p.keyBorderTop,
                            12f
                        )
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(5f) }
                        setOnClickListener {
                            onInsertText(clip)
                            close()
                        }
                        setOnLongClickListener {
                            prefs.togglePinClip(clip)
                            renderActivePanel()
                            true
                        }
                    }
                    listLayout.addView(card)
                }
            }
        } else {
            // Quick Phrases / Snippets tab
            val phrases = prefs.getQuickPhrases()
            if (phrases.isEmpty()) {
                val empty = TextView(context).apply {
                    text = "Chưa có mẫu câu. Thêm trong Cài đặt hoặc bấm '+ Lưu Clip'."
                    gravity = Gravity.CENTER
                    setTextColor(p.textSecondary)
                    setPadding(dp(12f), dp(26f), dp(12f), dp(26f))
                }
                listLayout.addView(empty)
            } else {
                phrases.forEach { phrase ->
                    val card = TextView(context).apply {
                        text = "⚡ $phrase"
                        setTextColor(p.textPrimary)
                        textSize = 13.5f
                        maxLines = 2
                        setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
                        background = makePill(p.keyNormalTop, p.keyBorderTop, 12f)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(5f) }
                        setOnClickListener {
                            onInsertText(phrase)
                            close()
                        }
                        setOnLongClickListener {
                            prefs.removeQuickPhrase(phrase)
                            renderActivePanel()
                            true
                        }
                    }
                    listLayout.addView(card)
                }
            }
        }

        scroll.addView(listLayout)
        container.addView(scroll)
        container.addView(buildOverlayFooter(p, includeBackspace = true))
    }

    private fun buildTranslatePanel(p: GlassPalette) {
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34f))
        }
        val pairScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        val pairRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        InlineTranslateEngine.supportedPairs.forEachIndexed { idx, pair ->
            val selected = idx == selectedTranslatePairIdx
            val pill = TextView(context).apply {
                text = pair.label
                textSize = 11.5f
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (selected) p.textOnAccent else p.textPrimary)
                setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                background = makePill(if (selected) p.keyAccentStart else p.keySpecialTop, p.keyBorderTop, 11f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(5f) }
                setOnClickListener {
                    selectedTranslatePairIdx = idx
                    if (translateSourceText.isNotBlank()) runTranslateNow() else renderActivePanel()
                }
            }
            pairRow.addView(pill)
        }
        pairScroll.addView(pairRow)

        val swapBtn = TextView(context).apply {
            text = "⇄"
            gravity = Gravity.CENTER
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.textPrimary)
            background = makePill(p.keySpecialTop, p.keyBorderTop, 11f)
            layoutParams = LinearLayout.LayoutParams(dp(34f), dp(30f)).apply { marginStart = dp(4f) }
            setOnClickListener {
                selectedTranslatePairIdx = InlineTranslateEngine.findReversePairIndex(selectedTranslatePairIdx)
                if (translateSourceText.isNotBlank()) runTranslateNow() else renderActivePanel()
            }
        }
        topBar.addView(pairScroll)
        topBar.addView(swapBtn)
        container.addView(topBar)

        val bodyScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(5f)
            }
        }
        val bodyCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        if (translateSourceText.isBlank()) {
            val hint = TextView(context).apply {
                text = "🌐 Gõ, bôi đen hoặc Sao chép đoạn văn bản rồi bấm Dịch — tự nhận diện ngôn ngữ & hỗ trợ Gemini AI."
                gravity = Gravity.CENTER
                setTextColor(p.textSecondary)
                textSize = 12.5f
                setPadding(dp(14f), dp(22f), dp(14f), dp(22f))
            }
            bodyCol.addView(hint)
        } else {
            val tag = translateEngineLabel.ifBlank { "🌐 Dịch nhanh" }
            val srcCard = TextView(context).apply {
                text = "$tag · Gốc: $translateSourceText"
                setTextColor(p.textSecondary)
                textSize = 11.5f
                maxLines = 2
                setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
                background = makePill(p.keySpecialTop, p.keyBorderTop, 10f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5f) }
            }
            val outCard = TextView(context).apply {
                text = translateOutputText.ifBlank { "Chạm 'Dịch lại' để dịch..." }
                setTextColor(p.textPrimary)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
                background = makePill(p.keyNormalTop, p.keyAccentStart, 12f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            bodyCol.addView(srcCard)
            bodyCol.addView(outCard)
        }
        bodyScroll.addView(bodyCol)
        container.addView(bodyScroll)

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36f)).apply {
                topMargin = dp(5f)
            }
        }
        val backBtn = makeCompactFooterPill("ABC", p, accent = false, weight = 0.72f) { close() }
        val refreshBtn = makeCompactFooterPill("↻", p, accent = false, weight = 0.55f) {
            val (s, sel) = onGrabContextText()
            val eff = s.ifBlank { onGrabClipboardText() }
            if (eff.isNotBlank()) {
                translateSourceText = eff
                translateWasSelected = sel && s.isNotBlank()
                runTranslateNow()
            }
        }
        val insertBtn = makeCompactFooterPill("Chèn thêm", p, accent = false, weight = 1f) {
            if (!translateBusy && translateOutputText.isNotBlank() && !translateOutputText.startsWith("[")) {
                onInsertText(translateOutputText)
                close()
            }
        }
        val applyBtn = makeCompactFooterPill("Thay thế", p, accent = true, weight = 1.2f) {
            if (!translateBusy && translateOutputText.isNotBlank() && !translateOutputText.startsWith("[")) {
                onReplaceContextText(translateOutputText, translateWasSelected, translateSourceText.length)
                close()
            }
        }
        footer.addView(backBtn)
        footer.addView(refreshBtn)
        footer.addView(insertBtn)
        footer.addView(applyBtn)
        container.addView(footer)
    }

    private fun buildAiRewritePanel(p: GlassPalette) {
        val styleScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34f))
        }
        val styleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        SmartRewriteEngine.Style.values().forEach { style ->
            val selected = style == selectedRewriteStyle
            val isRecommended = rewriteAnalysis?.recommendedStyle == style && !selected && !rewriteFromClipboard
            val pill = TextView(context).apply {
                text = if (isRecommended) "✦ ${style.label}" else style.label
                gravity = Gravity.CENTER
                textSize = 11.5f
                typeface = if (selected || isRecommended) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (selected) p.textOnAccent else p.textPrimary)
                setPadding(dp(11f), dp(5f), dp(11f), dp(5f))
                background = makePill(
                    if (selected) p.keyAccentStart else p.keySpecialTop,
                    if (isRecommended) p.keyAccentStart else p.keyBorderTop,
                    11f
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(5f) }
                setOnClickListener {
                    selectedRewriteStyle = style
                    rewriteVariationIndex = 0
                    if (style == SmartRewriteEngine.Style.SMART_REPLY && rewriteSourceText.isBlank()) {
                        val clip = onGrabClipboardText()
                        if (clip.isNotBlank()) {
                            rewriteSourceText = clip
                            rewriteFromClipboard = true
                            rewriteWasSelected = false
                        }
                    }
                    if (rewriteSourceText.isNotBlank()) runRewriteNow() else renderActivePanel()
                }
            }
            styleRow.addView(pill)
        }
        styleScroll.addView(styleRow)
        container.addView(styleScroll)

        val bodyScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4f)
            }
        }
        val bodyCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        if (rewriteSourceText.isBlank()) {
            val hint = TextView(context).apply {
                text = "✨ Gõ câu cần chỉnh văn phong, viết vài từ ý chính rồi chọn 'Mở rộng', hoặc Sao chép tin nhắn đến rồi chọn 'Trả lời' để nhận 3 gợi ý 1 chạm."
                gravity = Gravity.CENTER
                setTextColor(p.textSecondary)
                textSize = 12.5f
                setPadding(dp(14f), dp(20f), dp(14f), dp(20f))
            }
            bodyCol.addView(hint)
        } else {
            val analysis = rewriteAnalysis
            val engineTag = rewriteEngineLabel.ifBlank {
                if (prefs.geminiApiKey.isNotBlank()) "✦ Gemini AI" else "✦ AI Ngoại tuyến"
            }
            val srcPrefix = if (rewriteFromClipboard) "📋 Tin nhắn đã chép" else "Gốc"
            val intentLine = if (analysis != null) {
                val recHint = if (analysis.recommendedStyle != selectedRewriteStyle && !rewriteFromClipboard) {
                    " · Gợi ý: ${analysis.recommendedStyle.label}"
                } else ""
                "$engineTag · ${analysis.summaryHint}$recHint"
            } else engineTag

            val statusBanner = TextView(context).apply {
                text = if (!rewriteStatusNote.isNullOrBlank()) "$intentLine\n⚠️ $rewriteStatusNote" else intentLine
                setTextColor(p.textSecondary)
                textSize = 11f
                setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                background = makePill(p.keySpecialTop, p.keyBorderTop, 9f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5f) }
                setOnClickListener {
                    val rec = rewriteAnalysis?.recommendedStyle
                    if (rec != null && rec != selectedRewriteStyle && !rewriteFromClipboard) {
                        selectedRewriteStyle = rec
                        rewriteVariationIndex = 0
                        runRewriteNow()
                    }
                }
            }
            bodyCol.addView(statusBanner)

            if (selectedRewriteStyle == SmartRewriteEngine.Style.SMART_REPLY) {
                val incomingCard = TextView(context).apply {
                    text = "$srcPrefix: \"$rewriteSourceText\""
                    setTextColor(p.textSecondary)
                    textSize = 11.5f
                    maxLines = 2
                    setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(4f) }
                }
                bodyCol.addView(incomingCard)

                val replies = if (rewriteBusy) listOf(rewriteOutputText) else rewriteAlternatives.ifEmpty { listOf(rewriteOutputText) }
                val badges = listOf("👍 Đồng ý / Lịch sự", "💬 Trao đổi thêm", "🙏 Khéo léo / Báo bận")
                replies.forEachIndexed { idx, reply ->
                    val replyCard = TextView(context).apply {
                        val badge = badges.getOrNull(idx) ?: "✦ Gợi ý ${idx + 1}"
                        text = if (rewriteBusy) reply else "$badge\n$reply"
                        setTextColor(p.textPrimary)
                        textSize = 12.8f
                        typeface = if (idx == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        setPadding(dp(10f), dp(7f), dp(10f), dp(7f))
                        background = makePill(p.keyNormalTop, if (idx == 0) p.keyAccentStart else p.keyBorderTop, 11f)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(5f) }
                        setOnClickListener {
                            if (!rewriteBusy && reply.isNotBlank()) {
                                onInsertText(reply)
                                close()
                            }
                        }
                    }
                    bodyCol.addView(replyCard)
                }
            } else {
                val outCard = TextView(context).apply {
                    text = rewriteOutputText.ifBlank { rewriteSourceText }
                    setTextColor(p.textPrimary)
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    background = makePill(p.keyNormalTop, p.keyAccentStart, 12f)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                bodyCol.addView(outCard)
            }
        }
        bodyScroll.addView(bodyCol)
        container.addView(bodyScroll)

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36f)).apply {
                topMargin = dp(4f)
            }
        }
        val backBtn = makeCompactFooterPill("ABC", p, accent = false, weight = 0.72f) { close() }
        val regenBtn = makeCompactFooterPill("↻ Khác", p, accent = false, weight = 0.88f) {
            if (!rewriteBusy && rewriteSourceText.isNotBlank()) {
                rewriteVariationIndex++
                runRewriteNow()
            }
        }
        footer.addView(backBtn)
        footer.addView(regenBtn)

        if (selectedRewriteStyle == SmartRewriteEngine.Style.SMART_REPLY) {
            val clipBtn = makeCompactFooterPill("📋 Lấy tin đã chép", p, accent = true, weight = 1.8f) {
                val clip = onGrabClipboardText()
                if (clip.isNotBlank()) {
                    rewriteSourceText = clip
                    rewriteFromClipboard = true
                    rewriteWasSelected = false
                    rewriteVariationIndex = 0
                    runRewriteNow()
                }
            }
            footer.addView(clipBtn)
        } else {
            val copyBtn = makeCompactFooterPill("Chép", p, accent = false, weight = 0.75f) {
                if (!rewriteBusy && rewriteOutputText.isNotBlank()) onCopyText(rewriteOutputText)
            }
            val insertBtn = makeCompactFooterPill("Chèn", p, accent = false, weight = 0.78f) {
                if (!rewriteBusy && rewriteOutputText.isNotBlank()) {
                    onInsertText(rewriteOutputText)
                    close()
                }
            }
            val applyBtn = makeCompactFooterPill("Thay thế", p, accent = true, weight = 1.15f) {
                if (!rewriteBusy && rewriteOutputText.isNotBlank()) {
                    if (rewriteFromClipboard) onInsertText(rewriteOutputText)
                    else onReplaceContextText(rewriteOutputText, rewriteWasSelected, rewriteSourceText.length)
                    close()
                }
            }
            footer.addView(copyBtn)
            footer.addView(insertBtn)
            footer.addView(applyBtn)
        }
        container.addView(footer)
    }

    private fun makeCompactFooterPill(
        label: String,
        p: GlassPalette,
        accent: Boolean,
        weight: Float,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 11.8f
            setSingleLine(true)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (accent) p.textOnAccent else p.textPrimary)
            background = makePill(if (accent) p.keyAccentStart else p.keySpecialTop, p.keyBorderTop, 11f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(dp(2f), 0, dp(2f), 0)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeFooterPill(label: String, p: GlassPalette, accent: Boolean, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (accent) p.textOnAccent else p.textPrimary)
            background = makePill(if (accent) p.keyAccentStart else p.keySpecialTop, p.keyBorderTop, 11f)
            layoutParams = LinearLayout.LayoutParams(
                if (accent) 0 else dp(76f),
                LinearLayout.LayoutParams.MATCH_PARENT,
                if (accent) 1f else 0f
            ).apply { marginEnd = dp(5f) }
            setOnClickListener { onClick() }
        }
    }

    private fun makeActionRow(
        p: GlassPalette,
        items: List<Pair<String, String>>,
        highlightCenter: Boolean = false
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            items.forEachIndexed { idx, (label, cmd) ->
                val isHighlight = highlightCenter && idx == 1
                val btn = makeGlassButton(label, p, accent = isHighlight) {
                    if (cmd == "TOGGLE_SELECT") {
                        selectionModeActive = !selectionModeActive
                        renderActivePanel()
                    } else if (cmd == "BACKSPACE") {
                        onBackspace()
                    } else {
                        onEditCommand(cmd, selectionModeActive)
                    }
                }
                btn.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    setMargins(dp(2.5f), dp(2.5f), dp(2.5f), dp(2.5f))
                }
                addView(btn)
            }
        }
    }

    private fun makeGlassButton(label: String, p: GlassPalette, accent: Boolean = false, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (accent) p.textOnAccent else p.textPrimary)
            background = makePill(if (accent) p.keyAccentStart else p.keyNormalTop, p.keyBorderTop, 11f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                setMargins(dp(2f), dp(2.5f), dp(2f), dp(2.5f))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun buildOverlayFooter(
        p: GlassPalette,
        includeBackspace: Boolean,
        extra: List<Pair<String, String>>? = null
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36f)).apply {
                topMargin = dp(4f)
            }
            val backBtn = TextView(context).apply {
                text = "ABC"
                gravity = Gravity.CENTER
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(p.textOnAccent)
                background = makePill(p.keyAccentStart, p.keyBorderTop, 11f)
                layoutParams = LinearLayout.LayoutParams(dp(72f), LinearLayout.LayoutParams.MATCH_PARENT)
                setOnClickListener { close() }
            }
            addView(backBtn)

            addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            })

            extra?.forEach { (label, cmd) ->
                addView(TextView(context).apply {
                    text = label
                    gravity = Gravity.CENTER
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(p.textPrimary)
                    setPadding(dp(14f), 0, dp(14f), 0)
                    background = makePill(p.keySpecialTop, p.keyBorderTop, 11f)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT
                    ).apply { marginStart = dp(5f) }
                    setOnClickListener { onEditCommand(cmd, false) }
                })
            }
            if (includeBackspace) addView(makeBackspaceButton(p, widthDp = 64f))
        }
    }

    private fun makePill(fill: Int, stroke: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(fill)
            setStroke(1, stroke)
        }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()
}
