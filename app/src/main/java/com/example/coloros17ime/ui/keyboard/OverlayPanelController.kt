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
import com.example.coloros17ime.ui.theme.GlassPalette

class OverlayPanelController(
    private val context: Context,
    private val container: LinearLayout,
    private val keyboardView: View,
    private val prefs: KeyboardPrefs,
    private val onInsertText: (String) -> Unit,
    private val onBackspace: () -> Unit,
    private val onEditCommand: (String, Boolean) -> Unit,
    private val onClearRecentClipboard: () -> Unit
) {
    enum class ActivePanel { NONE, EMOJI, TEXT_EDIT, CLIPBOARD }

    var activePanel: ActivePanel = ActivePanel.NONE
        private set

    private var currentPalette: GlassPalette? = null
    private var selectedEmojiTab = 0
    private var selectionModeActive = false
    private var lastRecentClips: List<String> = emptyList()
    private var isIncognitoActive = false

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
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32f))
        }
        val titleTv = TextView(context).apply {
            text = if (isIncognitoActive) "🕶️ Ẩn danh (tạm dừng lưu Clipboard)" else "📋 Bộ nhớ tạm · Nhấn giữ để ghim"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val clearBtn = TextView(context).apply {
            text = "Xóa tạm"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.textPrimary)
            setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
            background = makePill(p.keySpecialTop, p.keyBorderTop, 10f)
            setOnClickListener {
                onClearRecentClipboard()
                lastRecentClips = emptyList()
                renderActivePanel()
            }
        }
        header.addView(titleTv)
        header.addView(clearBtn)
        container.addView(header)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4f)
            }
        }
        val listLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val pinned = prefs.getPinnedClips()
        val combined = (pinned + lastRecentClips.filter { it !in pinned }).take(14)

        if (combined.isEmpty()) {
            val empty = TextView(context).apply {
                text = "Chưa có mục sao chép nào."
                gravity = Gravity.CENTER
                setTextColor(p.textSecondary)
                setPadding(dp(12f), dp(28f), dp(12f), dp(28f))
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

        scroll.addView(listLayout)
        container.addView(scroll)
        container.addView(buildOverlayFooter(p, includeBackspace = true))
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
