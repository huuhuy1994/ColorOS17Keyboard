package com.example.coloros17ime.ui.keyboard

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.coloros17ime.KeyboardPrefs
import com.example.coloros17ime.core.ai.InlineTranslateEngine
import com.example.coloros17ime.core.ai.SmartRewriteEngine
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
    private val onReplaceContextText: (newText: String, wasSelected: Boolean, origLen: Int) -> Unit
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
    private var translateBusy = false

    private var selectedRewriteStyle = SmartRewriteEngine.Style.GRAMMAR
    private var rewriteSourceText = ""
    private var rewriteWasSelected = false
    private var rewriteOutputText = ""
    private var rewriteBusy = false

    private val emojiTabs = listOf(
        "Gần đây", "Mặt cười", "Cử chỉ", "Trái tim", "Ký tự", "Kaomoji"
    )

    private val emojiCategories = listOf(
        emptyList(),
        listOf("😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂", "🙂", "😉", "😊", "😇", "🥰", "😍", "🤩", "😘", "😋", "😜", "🤪", "🤨", "🧐", "🤓", "😎", "🥳", "😏", "😒", "😞", "😔", "😟", "😢", "😭", "😤", "😠", "🤯", "😳", "🥺", "😱", "🤔", "🤫", "🤭", "😴", "🤧"),
        listOf("👍", "👎", "👏", "🙌", "👐", "🤲", "🤝", "🙏", "✌️", "🤞", "🤟", "🤘", "👌", "🤌", "🤏", "👈", "👉", "👆", "👇", "☝️", "✋", "🤚", "🖐️", "🖖", "👋", "💪", "✍️", "👀"),
        listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔", "❤️‍🔥", "💕", "💞", "💓", "💗", "💖", "💘", "💝", "✨", "⭐", "🌟", "💫", "🔥", "🎉", "🎊", "💯", "✅", "⚡"),
        listOf("•", "·", "—", "–", "…", "«", "»", "„", "“", "”", "™", "©", "®", "°", "±", "×", "÷", "≈", "≠", "≤", "≥", "∞", "√", "π", "€", "£", "¥", "₫", "←", "→", "↑", "↓", "✓", "✗", "★", "✦"),
        listOf("(＾▽＾)", "(｡•̀ᴗ-)✧", "(つ≧▽≦)つ", "¯\\_(ツ)_/¯", "(╯°□°)╯︵ ┻━┻", "(ಥ﹏ಥ)", "( •_•)>⌐■-■", "(⌐■_■)", "ʕ•ᴥ•ʔ", "(づ｡◕‿‿◕｡)づ", "(¬‿¬)", "(*^▽^*)")
    )

    fun applyTheme(palette: GlassPalette, incognito: Boolean) {
        currentPalette = palette
        isIncognitoActive = incognito
        if (activePanel != ActivePanel.NONE) {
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
        translateSourceText = src
        translateWasSelected = wasSel
        translateOutputText = ""
        translateBusy = false
        activePanel = ActivePanel.TRANSLATE
        renderActivePanel()
        if (src.isNotBlank()) runTranslateNow()
    }

    fun toggleAiRewrite() {
        try {
            if (activePanel == ActivePanel.AI_REWRITE) {
                close()
                return
            }
            val (src, wasSel) = onGrabContextText()
            rewriteSourceText = src
            rewriteWasSelected = wasSel
            rewriteOutputText = ""
            rewriteBusy = false
            activePanel = ActivePanel.AI_REWRITE
            renderActivePanel()
            if (src.isNotBlank()) runRewriteNow()
        } catch (_: Exception) {
            rewriteBusy = false
            rewriteOutputText = "Không thể khởi chạy AI lúc này, hãy thử lại."
            if (activePanel == ActivePanel.AI_REWRITE) renderActivePanel()
        }
    }

    private fun runTranslateNow() {
        val pair = InlineTranslateEngine.supportedPairs[selectedTranslatePairIdx]
        translateBusy = true
        translateOutputText = "Đang dịch (${pair.label})..."
        renderActivePanel()
        InlineTranslateEngine.translateAsync(translateSourceText, pair) { result, _ ->
            translateBusy = false
            translateOutputText = result
            if (activePanel == ActivePanel.TRANSLATE) renderActivePanel()
        }
    }

    private fun runRewriteNow() {
        try {
            rewriteBusy = true
            rewriteOutputText = "Đang tối ưu câu (${selectedRewriteStyle.label})..."
            renderActivePanel()
            SmartRewriteEngine.rewriteAsync(
                input = rewriteSourceText,
                style = selectedRewriteStyle,
                optionalGeminiApiKey = prefs.geminiApiKey
            ) { result ->
                rewriteBusy = false
                rewriteOutputText = result
                if (activePanel == ActivePanel.AI_REWRITE) renderActivePanel()
            }
        } catch (_: Exception) {
            rewriteBusy = false
            rewriteOutputText = rewriteSourceText
            if (activePanel == ActivePanel.AI_REWRITE) renderActivePanel()
        }
    }

    fun close() {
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
        val targetHeight = keyboardView.height.takeIf { it > dp(140f) } ?: dp(235f)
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
        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34f))
        }
        val tabRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        emojiTabs.forEachIndexed { idx, title ->
            val selected = idx == selectedEmojiTab
            val tv = TextView(context).apply {
                text = title
                textSize = 12f
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (selected) p.textOnAccent else p.textPrimary)
                setPadding(dp(11f), dp(4f), dp(11f), dp(4f))
                background = makePill(if (selected) p.keyAccentStart else p.keySpecialTop, p.keyBorderTop, 12f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(5f) }
                setOnClickListener {
                    selectedEmojiTab = idx
                    renderActivePanel()
                }
            }
            tabRow.addView(tv)
        }
        tabScroll.addView(tabRow)
        container.addView(tabScroll)

        val isKaomoji = selectedEmojiTab == 5
        val items = if (selectedEmojiTab == 0) prefs.getRecentEmojis() else emojiCategories[selectedEmojiTab]
        val cols = if (isKaomoji) 3 else 7

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4f)
            }
        }
        val grid = GridLayout(context).apply {
            columnCount = cols
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        items.forEach { item ->
            val cell = TextView(context).apply {
                text = item
                gravity = Gravity.CENTER
                setTextColor(p.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isKaomoji) 13f else 22f)
                setPadding(dp(4f), dp(7f), dp(4f), dp(7f))
                if (isKaomoji) background = makePill(p.keyNormalTop, p.keyBorderTop, 10f)
                val glp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = GridLayout.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(2f), dp(2f), dp(2f), dp(2f))
                }
                layoutParams = glp
                setOnClickListener {
                    if (!isKaomoji && !isIncognitoActive) prefs.recordRecentEmoji(item)
                    onInsertText(item)
                }
            }
            grid.addView(cell)
        }
        scroll.addView(grid)
        container.addView(scroll)
        container.addView(buildOverlayFooter(p, includeBackspace = true))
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
        container.addView(buildOverlayFooter(p, includeBackspace = false))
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
        // Language pair selector pills
        val pairScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34f))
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
        container.addView(pairScroll)

        // Content card: Source + Result
        val bodyScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(5f)
            }
        }
        val bodyCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        if (translateSourceText.isBlank()) {
            val hint = TextView(context).apply {
                text = "🌐 Gõ hoặc bôi đen văn bản trong ô nhập, sau đó chạm nút Dịch để dịch tức thì."
                gravity = Gravity.CENTER
                setTextColor(p.textSecondary)
                textSize = 13f
                setPadding(dp(14f), dp(24f), dp(14f), dp(24f))
            }
            bodyCol.addView(hint)
        } else {
            val srcCard = TextView(context).apply {
                text = "Gốc: $translateSourceText"
                setTextColor(p.textSecondary)
                textSize = 12f
                maxLines = 2
                setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
                background = makePill(p.keySpecialTop, p.keyBorderTop, 10f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6f) }
            }
            val outCard = TextView(context).apply {
                text = translateOutputText.ifBlank { "Chạm 'Dịch lại' để dịch..." }
                setTextColor(p.textPrimary)
                textSize = 14.5f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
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

        // Footer: ABC + Re-translate + Replace
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36f)).apply {
                topMargin = dp(5f)
            }
        }
        val backBtn = makeFooterPill("ABC", p, accent = false) { close() }
        val refreshBtn = makeFooterPill("Dịch lại", p, accent = false) {
            val (s, sel) = onGrabContextText()
            if (s.isNotBlank()) {
                translateSourceText = s
                translateWasSelected = sel
                runTranslateNow()
            }
        }
        val applyBtn = makeFooterPill("Thay thế bản dịch", p, accent = true) {
            if (!translateBusy && translateOutputText.isNotBlank() && !translateOutputText.startsWith("[")) {
                onReplaceContextText(translateOutputText, translateWasSelected, translateSourceText.length)
                close()
            }
        }
        footer.addView(backBtn)
        footer.addView(refreshBtn)
        footer.addView(applyBtn)
        container.addView(footer)
    }

    private fun buildAiRewritePanel(p: GlassPalette) {
        val styleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34f))
        }
        SmartRewriteEngine.Style.values().forEach { style ->
            val selected = style == selectedRewriteStyle
            val pill = TextView(context).apply {
                text = style.label
                gravity = Gravity.CENTER
                textSize = 11.5f
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (selected) p.textOnAccent else p.textPrimary)
                background = makePill(if (selected) p.keyAccentStart else p.keySpecialTop, p.keyBorderTop, 11f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    setMargins(dp(2f), dp(2f), dp(2f), dp(2f))
                }
                setOnClickListener {
                    selectedRewriteStyle = style
                    if (rewriteSourceText.isNotBlank()) runRewriteNow() else renderActivePanel()
                }
            }
            styleRow.addView(pill)
        }
        container.addView(styleRow)

        val bodyScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(5f)
            }
        }
        val bodyCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        if (rewriteSourceText.isBlank()) {
            val hint = TextView(context).apply {
                text = "✨ Gõ câu hoặc bôi đen đoạn văn bản, rồi bấm AI để sửa chính tả, viết lịch sự hoặc rút gọn."
                gravity = Gravity.CENTER
                setTextColor(p.textSecondary)
                textSize = 13f
                setPadding(dp(14f), dp(24f), dp(14f), dp(24f))
            }
            bodyCol.addView(hint)
        } else {
            val engineTag = if (prefs.geminiApiKey.isNotBlank()) "✦ Gemini AI" else "✦ AI Ngoại tuyến (Tức thì)"
            val srcCard = TextView(context).apply {
                text = "$engineTag · Gốc: $rewriteSourceText"
                setTextColor(p.textSecondary)
                textSize = 11.5f
                maxLines = 2
                setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
                background = makePill(p.keySpecialTop, p.keyBorderTop, 10f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6f) }
            }
            val outCard = TextView(context).apply {
                text = rewriteOutputText.ifBlank { rewriteSourceText }
                setTextColor(p.textPrimary)
                textSize = 14.5f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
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
        val backBtn = makeFooterPill("ABC", p, accent = false) { close() }
        val applyBtn = makeFooterPill("Áp dụng câu đã sửa", p, accent = true) {
            if (!rewriteBusy && rewriteOutputText.isNotBlank()) {
                onReplaceContextText(rewriteOutputText, rewriteWasSelected, rewriteSourceText.length)
                close()
            }
        }
        footer.addView(backBtn)
        footer.addView(applyBtn)
        container.addView(footer)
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

    private fun buildOverlayFooter(p: GlassPalette, includeBackspace: Boolean): LinearLayout {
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

            if (includeBackspace) {
                val delBtn = TextView(context).apply {
                    text = "⌫"
                    gravity = Gravity.CENTER
                    textSize = 17f
                    setTextColor(p.textPrimary)
                    background = makePill(p.keySpecialTop, p.keyBorderTop, 11f)
                    layoutParams = LinearLayout.LayoutParams(dp(64f), LinearLayout.LayoutParams.MATCH_PARENT)
                    setOnClickListener { onBackspace() }
                }
                addView(delBtn)
            }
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
