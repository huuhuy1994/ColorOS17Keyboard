package com.example.coloros17ime

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PorterDuff
import android.widget.ImageButton
import android.widget.ImageView
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import kotlin.math.abs

class ColorOS17IME : InputMethodService() {
    private var shouldCapitalizeNext = false

    private lateinit var prefs: KeyboardPrefs
    private var isShifted = false
    private var isCapsLock = false
    private var isSymbolMode = false
    private var isPasswordField = false
    private var currentImeAction = EditorInfo.IME_ACTION_NONE
    private var lastSpaceTapTime = 0L
    private var lastShiftTapTime = 0L
    private var lastCommittedWord = ""
    private var detectedQuickPasteValue: String? = null

    private val composingWord = StringBuilder()
    private val rawComposingWord = StringBuilder()
    private val wordHistoryStack = ArrayDeque<String>()
    private val clipboardHistory = mutableListOf<String>()

    private lateinit var rootView: LinearLayout
    private lateinit var keysWrapper: LinearLayout
    private lateinit var keysContainer: LinearLayout
    private lateinit var suggestionStrip: LinearLayout
    private lateinit var sugLeft: TextView
    private lateinit var sugCenter: TextView
    private lateinit var sugRight: TextView
    private lateinit var quickTrayScroll: HorizontalScrollView
    private lateinit var quickTrayContainer: LinearLayout
    private lateinit var langToggle: TextView
    private lateinit var oneHandBtn: View
    private lateinit var oneHandLabel: TextView

    private var popupWindow: PopupWindow? = null
    private var popupOptionViews = mutableListOf<TextView>()
    private var popupOptionValues = listOf<String>()
    private var selectedPopupIndex = 0
    private val handler = Handler(Looper.getMainLooper())

    private val numberRow = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    private val qwertyRows = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("SHIFT", "z", "x", "c", "v", "b", "n", "m", "DEL"),
        listOf("SYM", ",", "SPACE", ".", "ENTER")
    )

    private val symbolRows = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
        listOf("ABC", "*", "\"", "'", ":", ";", "!", "?", "DEL"),
        listOf("ABC", ",", "SPACE", ".", "ENTER")
    )

    private val longPressMap = mapOf(
        "a" to listOf("à", "á", "ả", "ã", "ạ", "ă", "â"),
        "e" to listOf("è", "é", "ẻ", "ẽ", "ẹ", "ê"),
        "i" to listOf("ì", "í", "ỉ", "ĩ", "ị"),
        "o" to listOf("ò", "ó", "ỏ", "õ", "ọ", "ô", "ơ"),
        "u" to listOf("ù", "ú", "ủ", "ũ", "ụ", "ư"),
        "y" to listOf("ỳ", "ý", "ỷ", "ỹ", "ỵ"),
        "d" to listOf("đ"),
        "s" to listOf("ß", "$"),
        "0" to listOf("°", "+"),
        "." to listOf(",", "?", "!", "…", "@", ".vn", ".com")
    )

    private val quickEmojis = listOf("😂", "❤️", "👍", "🔥", "🙏", "😍", "😎", "🎉", "🤔", "✅", "😭", "✨")

    private fun isDarkTheme(): Boolean {
        return when (prefs.themeMode) {
            1 -> false
            2 -> true
            else -> {
                val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMode == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPrefs(this)
        VietnameseDictionary.ensureLoaded(this)
    }

    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onCreateInputView(): View {
        prefs = KeyboardPrefs(this)
        try {
            VietnameseDictionary.ensureLoaded(this)
        } catch (_: Exception) {
        }
        val root = layoutInflater.inflate(R.layout.keyboard_view, null) as LinearLayout
        rootView = root
        keysWrapper = root.findViewById(R.id.keys_wrapper)
        keysContainer = root.findViewById(R.id.keys_container)
        suggestionStrip = root.findViewById(R.id.suggestion_strip)
        sugLeft = root.findViewById(R.id.sug_left)
        sugCenter = root.findViewById(R.id.sug_center)
        sugRight = root.findViewById(R.id.sug_right)
        quickTrayScroll = root.findViewById(R.id.quick_tray_scroll)
        quickTrayContainer = root.findViewById(R.id.quick_tray_container)
        langToggle = root.findViewById(R.id.tv_lang_toggle)
        oneHandBtn = root.findViewById(R.id.btn_one_hand)
        oneHandLabel = root.findViewById(R.id.tv_one_hand_label)

        updateLangLabel()

        langToggle.setOnClickListener {
            vibrateKey()
            commitComposing()
            prefs.inputMode = (prefs.inputMode + 1) % 3
            updateLangLabel()
            rebuildKeyboard()
        }

        root.findViewById<View>(R.id.btn_emoji_bar).setOnClickListener {
            vibrateKey()
            toggleEmojiTray()
        }

        root.findViewById<View>(R.id.btn_clipboard_bar).setOnClickListener {
            vibrateKey()
            captureClipboard()
            toggleClipboardTray()
        }

        oneHandBtn.setOnClickListener {
            vibrateKey()
            prefs.oneHandMode = (prefs.oneHandMode + 1) % 3
            applyOneHandLayout()
        }

        root.findViewById<View>(R.id.btn_open_settings).setOnClickListener {
            vibrateKey()
            val intent = Intent(this, SettingsActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }

        root.findViewById<View>(R.id.btn_hide_keyboard).setOnClickListener {
            dismissPopup()
            requestHideSelf(0)
        }

        listOf(sugLeft, sugCenter, sugRight).forEach { cell ->
            cell.setOnClickListener {
                val rawLabel = cell.text?.toString().orEmpty()
                if (rawLabel.isEmpty()) return@setOnClickListener
                vibrateKey()

                if (composingWord.isEmpty() && rawLabel.startsWith("OTP:") && detectedQuickPasteValue != null) {
                    currentInputConnection?.commitText(detectedQuickPasteValue, 1)
                    detectedQuickPasteValue = null
                    suggestionStrip.visibility = View.GONE
                    return@setOnClickListener
                }

                val chosen = rawLabel.removeSurrounding("\"").trim()
                if (chosen.isEmpty()) return@setOnClickListener

                currentInputConnection?.commitText("$chosen ", 1)
                lastCommittedWord = chosen
                if (!isPasswordField) prefs.recordLearnedWord(chosen)
                clearComposingState()
                updateAutoCapitalization()
                showNextWordPredictions()
            }
        }

        rebuildKeyboard()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        try {
            clearComposingState()
            updateLangLabel()
            val inputType = info?.inputType ?: 0
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            isPasswordField = variation in listOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )
            currentImeAction = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
            checkSmartOtpOrClipboardSuggestion()
            updateAutoCapitalization()
            if (::rootView.isInitialized) {
                rebuildKeyboard()
            }
        } catch (_: Exception) {
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        dismissPopup()
        commitComposing()
    }

    private fun checkSmartOtpOrClipboardSuggestion() {
        if (!::suggestionStrip.isInitialized || composingWord.isNotEmpty()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        val otpMatch = Regex("""\b\d{4,8}\b""").find(clip)?.value
        if (otpMatch != null) {
            detectedQuickPasteValue = otpMatch
            sugLeft.text = ""
            sugCenter.text = "OTP: $otpMatch"
            sugRight.text = "Dán"
            suggestionStrip.visibility = View.VISIBLE
        } else {
            detectedQuickPasteValue = null
            suggestionStrip.visibility = View.GONE
        }
    }

    private fun updateLangLabel() {
        langToggle.text = when (prefs.inputMode) {
            0 -> "VI · Telex"
            1 -> "VI · VNI"
            else -> "EN · QWERTY"
        }
    }

    private fun applyOneHandLayout() {
        val screenWidth = resources.displayMetrics.widthPixels
        val lp = (keysWrapper.layoutParams as? LinearLayout.LayoutParams) ?: return
        when (prefs.oneHandMode) {
            1 -> {
                lp.width = (screenWidth * 0.84f).toInt()
                lp.gravity = Gravity.START
                if (::oneHandLabel.isInitialized) oneHandLabel.text = "◀ 1 tay"
            }
            2 -> {
                lp.width = (screenWidth * 0.84f).toInt()
                lp.gravity = Gravity.END
                if (::oneHandLabel.isInitialized) oneHandLabel.text = "1 tay ▶"
            }
            else -> {
                lp.width = LinearLayout.LayoutParams.MATCH_PARENT
                lp.gravity = Gravity.CENTER_HORIZONTAL
                if (::oneHandLabel.isInitialized) oneHandLabel.text = "🤏 1 tay"
            }
        }
        keysWrapper.layoutParams = lp
    }

    private fun rebuildKeyboard() {
        if (!::rootView.isInitialized || !::keysContainer.isInitialized) return
        val dark = isDarkTheme()
        try {
            rootView.setBackgroundResource(if (dark) R.drawable.bg_panel_dark else R.drawable.bg_panel_light)
        } catch (_: Exception) {
        }

        val pillBg = if (dark) R.drawable.toolbar_pill_dark else R.drawable.toolbar_pill_light
        val chipText = if (dark) Color.parseColor("#F1F5FF") else Color.parseColor("#161B26")

        val emojiBtn = rootView.findViewById<ImageButton>(R.id.btn_emoji_bar)
        val clipBtn = rootView.findViewById<View>(R.id.btn_clipboard_bar)
        val clipIcon = rootView.findViewById<ImageView>(R.id.img_clipboard_icon)
        val clipLabel = rootView.findViewById<TextView>(R.id.tv_clipboard_label)
        val oneHandIcon = rootView.findViewById<ImageView>(R.id.img_one_hand_icon)
        val settingsBtn = rootView.findViewById<ImageButton>(R.id.btn_open_settings)
        val hideBtn = rootView.findViewById<ImageButton>(R.id.btn_hide_keyboard)

        langToggle.setBackgroundResource(pillBg)
        langToggle.setTextColor(chipText)
        emojiBtn.setBackgroundResource(pillBg)
        clipBtn.setBackgroundResource(pillBg)
        oneHandBtn.setBackgroundResource(pillBg)
        settingsBtn.setBackgroundResource(pillBg)
        hideBtn.setBackgroundResource(pillBg)

        clipLabel.setTextColor(chipText)
        oneHandLabel.setTextColor(chipText)
        listOf(emojiBtn, clipIcon, oneHandIcon, settingsBtn, hideBtn).forEach { img ->
            img.setColorFilter(chipText, PorterDuff.Mode.SRC_IN)
        }
        listOf(sugLeft, sugCenter, sugRight).forEach { it.setTextColor(chipText) }

        rebuildQuickActionRow(dark, chipText)
        applyOneHandLayout()
        keysContainer.removeAllViews()

        if (prefs.showNumberRow && !isSymbolMode) {
            keysContainer.addView(buildRow(numberRow, rowIndex = -1, isNumberRow = true, dark = dark))
        }

        val activeLayout = if (isSymbolMode) symbolRows else qwertyRows
        activeLayout.forEachIndexed { idx, rowKeys ->
            keysContainer.addView(buildRow(rowKeys, rowIndex = idx, isNumberRow = false, dark = dark))
        }
    }

    private fun buildRow(keys: List<String>, rowIndex: Int, isNumberRow: Boolean, dark: Boolean): LinearLayout {
        val heightDp = if (isNumberRow) 36 else prefs.keyHeightDp
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(heightDp)
            ).apply {
                topMargin = dpToPx(if (isNumberRow) 4 else 6)
            }
            if (rowIndex == 1 && !isSymbolMode) {
                setPadding(dpToPx(14), 0, dpToPx(14), 0)
            }
            for (key in keys) {
                addView(createKeyView(key, isNumberRow, dark))
            }
        }
    }

    private fun createKeyView(code: String, isNumberRow: Boolean, dark: Boolean): TextView {
        val isSpecial = code in listOf("SHIFT", "DEL", "SYM", "ABC", "ENTER")
        val weight = when (code) {
            "SPACE" -> 4.4f
            "SHIFT", "DEL", "SYM", "ABC", "ENTER" -> 1.45f
            else -> 1f
        }

        val tv = TextView(this).apply {
            gravity = Gravity.CENTER
            text = formatKeyLabel(code)
            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                when {
                    code == "SPACE" -> 12.5f
                    code == "ENTER" && text.length > 2 -> 13.5f
                    isNumberRow -> 15f
                    else -> 19f
                }
            )
            typeface = if (code == "ENTER") Typeface.DEFAULT_BOLD else Typeface.create("sans-serif", Typeface.NORMAL)

            val radiusPx = dpToPx(prefs.keyCornerDp).toFloat()
            val alphaByte = ((prefs.keyOpacityPct.coerceIn(25, 95) / 100f) * 255).toInt().coerceIn(55, 245)
            if (code == "ENTER") {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(
                        Color.argb((alphaByte + 25).coerceAtMost(250), 10, 108, 255),
                        Color.argb((alphaByte + 25).coerceAtMost(250), 0, 168, 232)
                    )
                ).apply {
                    cornerRadius = radiusPx
                    setStroke(dpToPx(1f).coerceAtLeast(1), Color.argb(145, 255, 255, 255))
                }
                setTextColor(Color.WHITE)
            } else {
                val fillColor = if (dark) {
                    if (isSpecial) Color.argb((alphaByte * 0.65f).toInt(), 58, 76, 114)
                    else Color.argb(alphaByte, 255, 255, 255)
                } else {
                    if (isSpecial) Color.argb((alphaByte * 0.72f).toInt(), 210, 224, 244)
                    else Color.argb(alphaByte, 255, 255, 255)
                }
                val strokeColor = if (dark) {
                    if (isSpecial) Color.argb(72, 180, 212, 255)
                    else Color.argb(115, 210, 230, 255)
                } else {
                    if (isSpecial) Color.argb(140, 255, 255, 255)
                    else Color.argb(215, 255, 255, 255)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(fillColor)
                    cornerRadius = radiusPx
                    setStroke(dpToPx(1f).coerceAtLeast(1), strokeColor)
                }
                setTextColor(if (dark) Color.parseColor("#F5F8FF") else Color.parseColor("#111722"))
            }

            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply {
                marginStart = dpToPx(2.5f)
                marginEnd = dpToPx(2.5f)
            }
        }

        var downX = 0f
        var lastMoveX = 0f
        var isDraggingGesture = false
        var longPressTriggered = false

        val longPressRunnable = Runnable {
            longPressTriggered = true
            val variants = longPressMap[code.lowercase()]
            if (!variants.isNullOrEmpty()) {
                vibrateKey()
                showLongPressPopup(tv, variants)
            } else if (code == "DEL") {
                vibrateKey()
                deleteWholeWord()
            }
        }

        tv.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    lastMoveX = event.x
                    isDraggingGesture = false
                    longPressTriggered = false
                    v.isPressed = true

                    if (prefs.showKeyPreview && !isSpecial && code != "SPACE" && !isPasswordField) {
                        showSingleKeyPreview(tv, formatKeyLabel(code))
                    }

                    if ((!isSpecial && code != "SPACE") || code == "DEL") {
                        handler.postDelayed(longPressRunnable, 340)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaFromLast = event.x - lastMoveX
                    val totalDelta = event.x - downX

                    if (code == "SPACE" && abs(deltaFromLast) > dpToPx(14)) {
                        isDraggingGesture = true
                        commitComposing()
                        val keyCode = if (deltaFromLast > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                        sendDownUpKeyEvents(keyCode)
                        vibrateKey(8)
                        lastMoveX = event.x
                    } else if (code == "DEL" && downX - event.x > dpToPx(24)) {
                        handler.removeCallbacks(longPressRunnable)
                        isDraggingGesture = true
                        vibrateKey(10)
                        if (downX - event.x > dpToPx(75)) deleteWholeWord() else deleteOneUnit()
                        downX = event.x
                    } else if (longPressTriggered && popupOptionViews.isNotEmpty()) {
                        updatePopupSelection(totalDelta)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    v.isPressed = false

                    if (longPressTriggered && popupOptionValues.isNotEmpty()) {
                        val chosen = popupOptionValues[selectedPopupIndex.coerceIn(0, popupOptionValues.lastIndex)]
                        vibrateKey()
                        commitComposing()
                        currentInputConnection?.commitText(chosen, 1)
                        if (!isPasswordField) prefs.recordLearnedWord(chosen)
                        if (isShifted && !isCapsLock) {
                            isShifted = false
                            rebuildKeyboard()
                        }
                    } else if (!longPressTriggered && !isDraggingGesture && event.action == MotionEvent.ACTION_UP) {
                        vibrateKey()
                        handleKeyPress(code)
                    }

                    dismissPopup()
                    true
                }
                else -> false
            }
        }

        return tv
    }

    private fun showSingleKeyPreview(anchor: View, label: String) {
        dismissPopup()
        val popupContent = layoutInflater.inflate(R.layout.key_popup, null) as LinearLayout
        val previewTv = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dpToPx(10), dpToPx(2), dpToPx(10), dpToPx(2))
        }
        popupContent.addView(previewTv)
        try {
            if (anchor.windowToken != null) {
                popupWindow = PopupWindow(
                    popupContent,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    false
                ).apply {
                    isClippingEnabled = false
                    showAsDropDown(anchor, 0, -anchor.height - dpToPx(54))
                }
            }
        } catch (_: Exception) {
            popupWindow = null
        }
    }

    private fun showLongPressPopup(anchor: View, variants: List<String>) {
        dismissPopup()
        val popupContent = layoutInflater.inflate(R.layout.key_popup, null) as LinearLayout
        popupOptionViews.clear()
        popupOptionValues = variants.map { if (isShifted || isCapsLock) it.uppercase() else it }
        selectedPopupIndex = 0

        popupOptionValues.forEachIndexed { idx, variant ->
            val itemTv = TextView(this).apply {
                text = variant
                setTextColor(if (idx == 0) Color.parseColor("#0A6CFF") else Color.WHITE)
                setBackgroundColor(if (idx == 0) Color.WHITE else Color.TRANSPARENT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setPadding(dpToPx(9), dpToPx(4), dpToPx(9), dpToPx(4))
            }
            popupOptionViews.add(itemTv)
            popupContent.addView(itemTv)
        }

        try {
            if (anchor.windowToken != null) {
                popupWindow = PopupWindow(
                    popupContent,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    false
                ).apply {
                    isClippingEnabled = false
                    showAsDropDown(anchor, -dpToPx(24), -anchor.height - dpToPx(58))
                }
            }
        } catch (_: Exception) {
            popupWindow = null
        }
    }

    private fun updatePopupSelection(deltaX: Float) {
        if (popupOptionViews.isEmpty()) return
        val step = dpToPx(32).coerceAtLeast(1)
        val newIndex = (deltaX / step).toInt().coerceIn(0, popupOptionViews.lastIndex)
        if (newIndex != selectedPopupIndex) {
            selectedPopupIndex = newIndex
            vibrateKey(8)
            popupOptionViews.forEachIndexed { idx, tv ->
                val selected = idx == selectedPopupIndex
                tv.setTextColor(if (selected) Color.parseColor("#0A6CFF") else Color.WHITE)
                tv.setBackgroundColor(if (selected) Color.WHITE else Color.TRANSPARENT)
            }
        }
    }

    private fun dismissPopup() {
        popupWindow?.dismiss()
        popupWindow = null
        popupOptionViews.clear()
        popupOptionValues = emptyList()
    }

    private fun formatKeyLabel(code: String): String {
        return when (code) {
            "SHIFT" -> when {
                isCapsLock -> "⇪"
                isShifted -> "⬆"
                else -> "⇧"
            }
            "DEL" -> "⌫"
            "SPACE" -> when (prefs.inputMode) {
                0 -> "Tiếng Việt · Telex"
                1 -> "Tiếng Việt · VNI"
                else -> "English · ColorOS 17"
            }
            "ENTER" -> when (currentImeAction) {
                EditorInfo.IME_ACTION_SEARCH -> "Tìm"
                EditorInfo.IME_ACTION_SEND -> "Gửi"
                EditorInfo.IME_ACTION_GO -> "Đi"
                EditorInfo.IME_ACTION_NEXT -> "Tiếp"
                EditorInfo.IME_ACTION_DONE -> "Xong"
                else -> "↵"
            }
            "SYM" -> "?123"
            else -> if ((isShifted || isCapsLock) && code.length == 1 && code[0].isLetter()) code.uppercase() else code
        }
    }

    private fun handleKeyPress(code: String) {
        val ic = currentInputConnection ?: return

        when (code) {
            "SHIFT" -> {
                val now = System.currentTimeMillis()
                if (now - lastShiftTapTime < 300) {
                    isCapsLock = !isCapsLock
                    isShifted = isCapsLock
                } else {
                    isCapsLock = false
                    isShifted = !isShifted
                }
                lastShiftTapTime = now
                rebuildKeyboard()
            }
            "SYM", "ABC" -> {
                commitComposing()
                isSymbolMode = !isSymbolMode
                rebuildKeyboard()
            }
            "DEL" -> deleteOneUnit()
            "SPACE" -> {
                val now = System.currentTimeMillis()
                val expandedShortcut = expandShortcutIfMatched()
                if (!expandedShortcut) {
                    commitComposing()
                }
                if (prefs.doubleSpacePeriod && now - lastSpaceTapTime < 300) {
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(". ", 1)
                } else {
                    ic.commitText(" ", 1)
                }
                lastSpaceTapTime = now
                updateAutoCapitalization()
                showNextWordPredictions()
            }
            "ENTER" -> {
                if (!expandShortcutIfMatched()) {
                    commitComposing()
                }
                if (currentImeAction != EditorInfo.IME_ACTION_NONE &&
                    currentImeAction != EditorInfo.IME_ACTION_UNSPECIFIED
                ) {
                    ic.performEditorAction(currentImeAction)
                } else {
                    ic.commitText("\n", 1)
                    updateAutoCapitalization()
                }
            }
            else -> {
                val upper = isShifted || isCapsLock
                val rawChar = if (upper && code.length == 1 && code[0].isLetter()) {
                    code.uppercase()[0]
                } else {
                    code[0]
                }

                val isVietnameseMode = prefs.inputMode in listOf(0, 1)
                val engineMode = if (prefs.inputMode == 1) {
                    VietnameseInputEngine.Mode.VNI
                } else {
                    VietnameseInputEngine.Mode.TELEX
                }

                val canComposeVi = isVietnameseMode && !isSymbolMode && !isPasswordField &&
                    (rawChar.isLetter() || (engineMode == VietnameseInputEngine.Mode.VNI && rawChar in '0'..'9' && composingWord.isNotEmpty()))

                if (canComposeVi) {
                    wordHistoryStack.addLast(composingWord.toString())
                    rawComposingWord.append(rawChar)
                    val updated = VietnameseInputEngine.processWord(composingWord.toString(), rawChar, engineMode)
                    composingWord.clear()
                    composingWord.append(updated)
                    ic.setComposingText(composingWord.toString(), 1)
                    updateSuggestionBar()
                } else {
                    if (!isPasswordField && rawChar in listOf('@', '#', '/')) {
                        composingWord.append(rawChar)
                        rawComposingWord.append(rawChar)
                        ic.setComposingText(composingWord.toString(), 1)
                        updateSuggestionBar()
                    } else {
                        commitComposing()
                        ic.commitText(rawChar.toString(), 1)
                        if (rawChar in listOf('.', '!', '?')) updateAutoCapitalization()
                    }
                }

                if (isShifted && !isCapsLock) {
                    isShifted = false
                    rebuildKeyboard()
                }
            }
        }
    }

    private fun expandShortcutIfMatched(): Boolean {
        if (composingWord.isEmpty() || isPasswordField) return false
        val key = composingWord.toString().lowercase()
        val expansion = prefs.getShortcutMap()[key] ?: return false
        currentInputConnection?.commitText(expansion, 1)
        lastCommittedWord = expansion
        prefs.recordLearnedWord(expansion)
        clearComposingState()
        return true
    }

    private fun deleteOneUnit() {
        val ic = currentInputConnection ?: return
        if (composingWord.isNotEmpty()) {
            if (wordHistoryStack.isNotEmpty()) {
                val prev = wordHistoryStack.removeLast()
                composingWord.clear()
                composingWord.append(prev)
                if (rawComposingWord.isNotEmpty()) rawComposingWord.deleteCharAt(rawComposingWord.lastIndex)
                if (composingWord.isEmpty()) {
                    ic.setComposingText("", 1)
                    clearComposingState()
                    checkSmartOtpOrClipboardSuggestion()
                } else {
                    ic.setComposingText(composingWord.toString(), 1)
                    updateSuggestionBar()
                }
            } else {
                composingWord.deleteCharAt(composingWord.lastIndex)
                ic.setComposingText(composingWord.toString(), 1)
                updateSuggestionBar()
            }
        } else {
            ic.deleteSurroundingText(1, 0)
            updateAutoCapitalization()
        }
    }

    private fun deleteWholeWord() {
        val ic = currentInputConnection ?: return
        if (composingWord.isNotEmpty()) {
            ic.setComposingText("", 1)
            clearComposingState()
            return
        }
        val before = ic.getTextBeforeCursor(40, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        var count = 0
        var idx = before.length - 1
        while (idx >= 0 && before[idx].isWhitespace()) {
            count++
            idx--
        }
        while (idx >= 0 && !before[idx].isWhitespace()) {
            count++
            idx--
        }
        if (count > 0) ic.deleteSurroundingText(count, 0)
    }

    private fun commitComposing() {
        if (composingWord.isNotEmpty()) {
            val committed = composingWord.toString()
            currentInputConnection?.commitText(committed, 1)
            lastCommittedWord = committed
            if (!isPasswordField) prefs.recordLearnedWord(committed)
        }
        clearComposingState()
    }

    private fun clearComposingState() {
        composingWord.clear()
        rawComposingWord.clear()
        wordHistoryStack.clear()
    }

    private fun rebuildQuickActionRow(dark: Boolean, textColor: Int) {
        val scroll = rootView.findViewById<HorizontalScrollView>(R.id.quick_action_scroll)
        val strip = rootView.findViewById<LinearLayout>(R.id.quick_action_strip)
        strip.removeAllViews()

        if (!prefs.showQuickActionRow || isPasswordField) {
            scroll.visibility = View.GONE
            return
        }
        scroll.visibility = View.VISIBLE

        val items = listOf(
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

        val radiusPx = dpToPx((prefs.keyCornerDp - 3).coerceAtLeast(8)).toFloat()
        val alphaByte = ((prefs.keyOpacityPct.coerceIn(25, 95) / 100f) * 215).toInt().coerceIn(45, 220)

        items.forEach { (label, action) ->
            val chip = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(textColor)
                textSize = if (label.length <= 2) 13.5f else 11.5f
                setTypeface(typeface, Typeface.BOLD)
                val padH = dpToPx(if (label.length <= 2) 11 else 9)
                setPadding(padH, 0, padH, 0)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusPx
                    setColor(
                        if (dark) Color.argb((alphaByte * 0.7f).toInt(), 54, 72, 108)
                        else Color.argb(alphaByte, 255, 255, 255)
                    )
                    setStroke(
                        dpToPx(0.8f).coerceAtLeast(1),
                        if (dark) Color.argb(85, 190, 218, 255) else Color.argb(190, 255, 255, 255)
                    )
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dpToPx(28)
                ).apply {
                    marginEnd = dpToPx(5)
                }
                setOnClickListener {
                    vibrateTap()
                    handleQuickAction(action)
                }
            }
            strip.addView(chip)
        }
    }

    private fun handleQuickAction(action: String) {
        val ic = currentInputConnection ?: return
        when (action) {
            "CURSOR_LEFT" -> {
                commitComposingIfNeeded()
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
            }
            "CURSOR_RIGHT" -> {
                commitComposingIfNeeded()
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT))
            }
            "CMD_SELECT_ALL" -> {
                commitComposingIfNeeded()
                ic.performContextMenuAction(android.R.id.selectAll)
            }
            "CMD_COPY" -> {
                commitComposingIfNeeded()
                ic.performContextMenuAction(android.R.id.copy)
            }
            else -> {
                if (action.startsWith("SYM:")) {
                    val sym = action.removePrefix("SYM:")
                    commitComposingIfNeeded()
                    ic.commitText(sym, 1)
                    shouldCapitalizeNext = false
                    updateShiftVisual()
                    updateSuggestionBar()
                }
            }
        }
    }

    private fun vibrateTap() {
        val ms = prefs.vibrateMs
        if (ms <= 0) return
        try {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(ms.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(ms.toLong())
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun commitComposingIfNeeded() {
        val ic = currentInputConnection ?: return
        if (composingWord.isNotEmpty()) {
            val word = composingWord.toString()
            prefs.recordLearnedWord(word)
            ic.finishComposingText()
            composingWord.clear()
            rawComposingWord.clear()
            updateSuggestionBar()
        }
    }

    private fun updateShiftVisual() {
        // Shift state is refreshed on next key row build if needed
    }

    private fun updateSuggestionBar() {
        if (isPasswordField || composingWord.isEmpty()) {
            suggestionStrip.visibility = View.GONE
            return
        }
        val current = composingWord.toString()
        val raw = rawComposingWord.toString()
        val shortcutMatch = prefs.getShortcutMap()[current.lowercase()]
        val candidates = VietnameseDictionary.suggestCandidates(current, prefs.getLearnedWords())
        val bestDict = candidates.firstOrNull { it.lowercase() != current.lowercase() } ?: candidates.firstOrNull()
        val altCandidate = candidates.firstOrNull {
            it.lowercase() != current.lowercase() && it != bestDict
        }

        sugLeft.text = if (raw != current) "\"$raw\"" else current
        sugCenter.text = shortcutMatch ?: bestDict ?: current
        sugRight.text = altCandidate ?: if (shortcutMatch != null || bestDict != null) current else ""
        suggestionStrip.visibility = View.VISIBLE
    }

    private fun showNextWordPredictions() {
        if (isPasswordField || prefs.inputMode == 2 || lastCommittedWord.isEmpty()) {
            suggestionStrip.visibility = View.GONE
            return
        }
        val preds = VietnameseDictionary.predictNextWords(lastCommittedWord)
        if (preds.size >= 3) {
            sugLeft.text = preds[0]
            sugCenter.text = preds[1]
            sugRight.text = preds[2]
            suggestionStrip.visibility = View.VISIBLE
        }
    }

    private fun updateAutoCapitalization() {
        if (!prefs.autoCap || isPasswordField || isSymbolMode || isCapsLock) return
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(20, 0)?.toString().orEmpty()
        val trimmed = before.trimEnd()
        val shouldCap = before.isEmpty() ||
            before.endsWith("\n") ||
            (trimmed.isNotEmpty() && trimmed.last() in listOf('.', '!', '?') && before.last().isWhitespace())
        if (isShifted != shouldCap) {
            isShifted = shouldCap
            if (::keysContainer.isInitialized) rebuildKeyboard()
        }
    }

    private fun toggleEmojiTray() {
        if (quickTrayScroll.visibility == View.VISIBLE && quickTrayContainer.tag == "EMOJI") {
            quickTrayScroll.visibility = View.GONE
            return
        }
        quickTrayContainer.removeAllViews()
        quickTrayContainer.tag = "EMOJI"
        for (emoji in quickEmojis) {
            val tv = TextView(this).apply {
                text = emoji
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setPadding(dpToPx(10), dpToPx(2), dpToPx(10), dpToPx(2))
                setOnClickListener {
                    vibrateKey()
                    commitComposing()
                    currentInputConnection?.commitText(emoji, 1)
                }
            }
            quickTrayContainer.addView(tv)
        }
        quickTrayScroll.visibility = View.VISIBLE
    }

    private fun captureClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (!text.isNullOrEmpty() && !clipboardHistory.contains(text)) {
            clipboardHistory.add(0, text)
            if (clipboardHistory.size > 10) clipboardHistory.removeAt(clipboardHistory.lastIndex)
        }
    }

    private fun toggleClipboardTray() {
        if (quickTrayScroll.visibility == View.VISIBLE && quickTrayContainer.tag == "CLIPBOARD") {
            quickTrayScroll.visibility = View.GONE
            return
        }
        quickTrayContainer.removeAllViews()
        quickTrayContainer.tag = "CLIPBOARD"
        if (clipboardHistory.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Chưa có mục sao chép"
                setTextColor(if (isDarkTheme()) Color.LTGRAY else Color.DKGRAY)
                setPadding(dpToPx(8), dpToPx(4), dpToPx(8), dpToPx(4))
            }
            quickTrayContainer.addView(emptyTv)
        } else {
            for (clip in clipboardHistory) {
                val tv = TextView(this).apply {
                    text = clip.replace("\n", " ").take(28)
                    setTextColor(if (isDarkTheme()) Color.WHITE else Color.BLACK)
                    setBackgroundResource(if (isDarkTheme()) R.drawable.key_normal_dark else R.drawable.key_normal_light)
                    setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dpToPx(6) }
                    setOnClickListener {
                        vibrateKey()
                        commitComposing()
                        currentInputConnection?.commitText(clip, 1)
                    }
                }
                quickTrayContainer.addView(tv)
            }
        }
        quickTrayScroll.visibility = View.VISIBLE
    }

    private fun vibrateKey(customMs: Long? = null) {
        val duration = customMs ?: prefs.vibrateMs.toLong()
        if (duration <= 0L) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(duration)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics
        ).toInt()
    }

    private fun dpToPx(dp: Int): Int = dpToPx(dp.toFloat())
}
