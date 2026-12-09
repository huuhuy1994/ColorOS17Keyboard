package com.example.coloros17ime

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17ime.core.engine.DictionaryManager
import com.example.coloros17ime.core.engine.DynamicHitboxModel
import com.example.coloros17ime.core.engine.VietnameseInputEngine
import com.example.coloros17ime.core.haptic.HapticFeedbackEngine
import com.example.coloros17ime.core.sound.GlassSoundEngine
import com.example.coloros17ime.core.voice.VoiceInputController
import com.example.coloros17ime.ui.keyboard.KeyboardMode
import com.example.coloros17ime.ui.keyboard.LiquidGlassKeyboardView
import com.example.coloros17ime.ui.keyboard.OverlayPanelController
import com.example.coloros17ime.ui.keyboard.SuggestionStripController
import com.example.coloros17ime.ui.keyboard.ToolbarController
import com.example.coloros17ime.ui.settings.SettingsActivity
import com.example.coloros17ime.ui.theme.GlassThemeEngine

class ColorOS17IME : InputMethodService(),
    LiquidGlassKeyboardView.Callback,
    VoiceInputController.Listener {

    private lateinit var prefs: KeyboardPrefs
    private lateinit var haptics: HapticFeedbackEngine
    private lateinit var soundEngine: GlassSoundEngine
    private lateinit var voiceController: VoiceInputController

    private lateinit var rootView: LinearLayout
    private lateinit var keysWrapper: LinearLayout
    private lateinit var bottomNavSpacer: View
    private lateinit var keyboardView: LiquidGlassKeyboardView
    private lateinit var toolbar: ToolbarController
    private lateinit var suggestions: SuggestionStripController
    private lateinit var overlayPanel: OverlayPanelController

    private var keyboardMode: KeyboardMode = KeyboardMode.QWERTY
    private var isShifted = false
    private var isCapsLock = false
    private var isPasswordField = false
    private var isEditorIncognito = false
    private var currentImeAction = EditorInfo.IME_ACTION_NONE
    private var lastSpaceTapTime = 0L
    private var lastShiftTapTime = 0L
    private var lastCommittedWord = ""
    private var measuredBottomInsetPx = 0

    private val composingWord = StringBuilder()
    private val rawComposingWord = StringBuilder()
    private val wordHistoryStack = ArrayDeque<String>()
    private val clipboardHistory = ArrayList<String>(14)
    private val otpRegex = Regex("\\b\\d{4,8}\\b")

    private val isIncognitoEffective: Boolean
        get() = prefs.incognitoMode || isEditorIncognito

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (::rootView.isInitialized) refreshAllUi()
    }

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPrefs(this)
        haptics = HapticFeedbackEngine(this)
        soundEngine = GlassSoundEngine()
        voiceController = VoiceInputController(this, this)
        prefs.registerListener(prefListener)
        DictionaryManager.ensureLoadedAsync(this)
    }

    override fun onDestroy() {
        prefs.unregisterListener(prefListener)
        voiceController.release()
        DictionaryManager.flushLearnedWords(prefs)
        soundEngine.release()
        super.onDestroy()
    }

    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.keyboard_view, null) as LinearLayout
        rootView = root
        keysWrapper = root.findViewById(R.id.keys_wrapper)
        bottomNavSpacer = root.findViewById(R.id.bottom_nav_spacer)
        keyboardView = root.findViewById(R.id.liquid_glass_keyboard_view)
        keyboardView.callback = this

        installBottomNavInsetGuards(root)

        overlayPanel = OverlayPanelController(
            context = this,
            container = root.findViewById(R.id.overlay_panel_container),
            keyboardView = keyboardView,
            prefs = prefs,
            onInsertText = { text ->
                onHaptic(HapticFeedbackEngine.Intensity.LETTER)
                onKeySound(GlassSoundEngine.ToneType.LETTER)
                commitComposing()
                currentInputConnection?.commitText(text, 1)
            },
            onBackspace = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                onKeySound(GlassSoundEngine.ToneType.DELETE)
                deleteOneUnit()
            },
            onEditCommand = { cmd, selecting -> handleTextEditCommand(cmd, selecting) },
            onClearRecentClipboard = { clipboardHistory.clear() }
        )

        toolbar = ToolbarController(
            context = this,
            rootView = root,
            prefs = prefs,
            onCycleInputMode = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                commitComposing()
                prefs.inputMode = (prefs.inputMode + 1) % 3
                refreshAllUi()
            },
            onToggleEmoji = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                overlayPanel.toggleEmoji()
            },
            onToggleClipboard = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                if (!isIncognitoEffective) captureClipboard()
                overlayPanel.toggleClipboard(clipboardHistory)
            },
            onToggleTextEdit = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                commitComposing()
                overlayPanel.toggleTextEdit()
            },
            onCycleLayoutMode = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                prefs.layoutMode = (prefs.layoutMode + 1) % 5
                refreshAllUi()
            },
            onToggleIncognito = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                prefs.incognitoMode = !prefs.incognitoMode
                refreshAllUi()
                if (isIncognitoEffective) suggestions.showIncognitoBanner() else suggestions.hide()
            },
            onVoiceInput = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                overlayPanel.close()
                commitComposing()
                val lang = if (prefs.inputMode == 2) "en-US" else "vi-VN"
                voiceController.toggleListening(lang)
            },
            onOpenSettings = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            onHideKeyboard = {
                voiceController.stopListening()
                overlayPanel.close()
                keyboardView.dismissPopup()
                requestHideSelf(0)
            },
            onQuickCommand = { action -> handleQuickAction(action) },
            onFloatingDragDelta = { dx ->
                val maxShift = (getWindowWidthPx() * 0.12f).toInt()
                prefs.floatingOffsetX = (prefs.floatingOffsetX + dx).coerceIn(-maxShift, maxShift)
                applyLayoutGeometry()
            }
        )

        suggestions = SuggestionStripController(
            rootView = root,
            onCommitWord = { chosen ->
                onHaptic(HapticFeedbackEngine.Intensity.LETTER)
                currentInputConnection?.commitText("$chosen ", 1)
                lastCommittedWord = chosen
                DictionaryManager.recordLearnedWordDebounced(chosen, prefs, isPasswordField || isIncognitoEffective)
                clearComposingState()
                updateAutoCapitalization()
                showNextWordPredictions()
            },
            onPasteOtp = { otp ->
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                commitComposing()
                currentInputConnection?.commitText(otp, 1)
            },
            onStopVoice = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
            }
        )

        refreshAllUi()
        return root
    }

    /**
     * Resolves exact bottom IME navigation bar clearance across ColorOS / Android 15-17
     * so bottom row keys (?123 / ABC / Enter) NEVER overlap system chevron & IME switcher icons.
     */
    private fun installBottomNavInsetGuards(root: View) {
        val updateInset: (WindowInsetsCompat) -> Unit = { insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val tappable = insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
            val gestures = insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom
            val best = maxOf(nav, tappable, gestures)
            if (best > 0) {
                measuredBottomInsetPx = best
            }
            applyBottomSafeSpacer()
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            updateInset(insets)
            insets
        }
        window?.window?.decorView?.let { decor ->
            ViewCompat.setOnApplyWindowInsetsListener(decor) { v, insets ->
                updateInset(insets)
                ViewCompat.onApplyWindowInsets(v, insets)
            }
        }
        applyBottomSafeSpacer()
        ViewCompat.requestApplyInsets(root)
    }

    private fun applyBottomSafeSpacer() {
        if (!::bottomNavSpacer.isInitialized) return
        val metricsNav = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val wi = wm.currentWindowMetrics.windowInsets
                maxOf(
                    wi.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom,
                    wi.getInsets(WindowInsets.Type.navigationBars()).bottom
                )
            } catch (_: Exception) {
                0
            }
        } else 0

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val minImeNavDp = if (isLandscape) 20f else 42f
        val minSafePx = dpToPx(minImeNavDp)
        val maxSafePx = dpToPx(64f)

        val resolvedPx = maxOf(measuredBottomInsetPx, metricsNav, minSafePx).coerceAtMost(maxSafePx)
        val lp = bottomNavSpacer.layoutParams
        if (lp.height != resolvedPx) {
            lp.height = resolvedPx
            bottomNavSpacer.layoutParams = lp
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        clearComposingState()
        voiceController.stopListening()
        if (::overlayPanel.isInitialized) overlayPanel.close()

        val inputType = info?.inputType ?: 0
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION

        isPasswordField = variation in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        )
        isEditorIncognito = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        currentImeAction = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION

        keyboardMode = if (inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE) {
            KeyboardMode.NUMPAD
        } else {
            KeyboardMode.QWERTY
        }

        if (::rootView.isInitialized) {
            refreshAllUi()
            applyBottomSafeSpacer()
            if (isIncognitoEffective) {
                suggestions.showIncognitoBanner()
            } else {
                checkOtpSuggestion()
            }
            updateAutoCapitalization()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        voiceController.stopListening()
        if (::keyboardView.isInitialized) keyboardView.dismissPopup()
        if (::overlayPanel.isInitialized) overlayPanel.close()
        commitComposing()
        DictionaryManager.flushLearnedWords(prefs)
    }

    private fun refreshAllUi() {
        val palette = GlassThemeEngine.buildPalette(this, prefs, isIncognitoEffective)
        // Guarantee sharp unblurred app behind the IME window!
        GlassThemeEngine.configureTransparentImeWindow(window?.window, palette.isDark)

        val topCorner = dpToPx(22f).toFloat()
        val botCorner = if (prefs.layoutMode == 4) topCorner else 0f
        rootView.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(palette.panelTopColor, palette.panelBottomColor)
        ).apply {
            cornerRadii = floatArrayOf(
                topCorner, topCorner, topCorner, topCorner,
                botCorner, botCorner, botCorner, botCorner
            )
            setStroke(dpToPx(1.2f).coerceAtLeast(1), palette.panelBorderColor)
        }

        toolbar.updateLabels()
        toolbar.applyTheme(palette, isPasswordField, isIncognitoEffective)
        suggestions.applyTheme(palette, resources.displayMetrics.density)
        overlayPanel.applyTheme(palette, isIncognitoEffective)
        applyLayoutGeometry()
        applyBottomSafeSpacer()

        keyboardView.configure(
            palette = palette,
            keyboardMode = keyboardMode,
            showNumberRow = prefs.showNumberRow,
            isSplitMode = prefs.layoutMode == 3,
            isShifted = isShifted,
            isCapsLock = isCapsLock,
            showKeyPreview = prefs.showKeyPreview,
            isPasswordField = isPasswordField,
            inputMode = prefs.inputMode,
            imeAction = currentImeAction,
            keyHeightDp = prefs.keyHeightDp,
            keyCornerDp = prefs.keyCornerDp
        )
    }

    private fun applyLayoutGeometry() {
        val screenWidth = getWindowWidthPx()
        val lp = (keysWrapper.layoutParams as? LinearLayout.LayoutParams) ?: return
        rootView.translationX = 0f
        when (prefs.layoutMode) {
            1 -> { lp.width = (screenWidth * 0.84f).toInt(); lp.gravity = Gravity.START }
            2 -> { lp.width = (screenWidth * 0.84f).toInt(); lp.gravity = Gravity.END }
            4 -> {
                lp.width = (screenWidth * 0.86f).toInt()
                lp.gravity = Gravity.CENTER_HORIZONTAL
                rootView.translationX = prefs.floatingOffsetX.toFloat()
            }
            else -> { lp.width = LinearLayout.LayoutParams.MATCH_PARENT; lp.gravity = Gravity.CENTER_HORIZONTAL }
        }
        keysWrapper.layoutParams = lp
    }

    private fun getWindowWidthPx(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.currentWindowMetrics.bounds.width()
        } else {
            resources.displayMetrics.widthPixels
        }
    }

    // ---- VoiceInputController.Listener ----

    override fun onVoiceStateChanged(listening: Boolean, statusText: String) {
        if (::toolbar.isInitialized) toolbar.setVoiceListening(listening)
        if (::suggestions.isInitialized) {
            if (listening && statusText.isNotEmpty()) {
                suggestions.showVoiceStatus(statusText)
            } else if (!listening && composingWord.isEmpty()) {
                if (isIncognitoEffective) suggestions.showIncognitoBanner() else suggestions.hide()
            }
        }
    }

    override fun onVoicePartialText(partial: String) {
        currentInputConnection?.setComposingText(partial, 1)
    }

    override fun onVoiceFinalText(finalText: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val needsLeadingSpace = before.isNotEmpty() && !before.last().isWhitespace()
        val textToCommit = (if (needsLeadingSpace) " " else "") + finalText + " "
        ic.commitText(textToCommit, 1)
        updateAutoCapitalization()
    }

    override fun onVoiceError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onMicPermissionRequired() {
        Toast.makeText(this, "Vui lòng cấp quyền Micro để nói trực tiếp trên bàn phím", Toast.LENGTH_SHORT).show()
        val intent = Intent(this, SettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(SettingsActivity.EXTRA_REQUEST_MIC_PERMISSION, true)
        }
        startActivity(intent)
    }

    override fun onSpeechServiceUnavailable() {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val voiceIme = imm.enabledInputMethodList.firstOrNull { imi ->
                (0 until imi.subtypeCount).any { idx -> imi.getSubtypeAt(idx).mode.equals("voice", true) }
            }
            if (voiceIme != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                switchInputMethod(voiceIme.id)
                return
            }
        } catch (_: Exception) {
        }
        Toast.makeText(this, "Máy chưa có dịch vụ nhận dạng giọng nói Google", Toast.LENGTH_SHORT).show()
    }

    // ---- LiquidGlassKeyboardView.Callback ----

    override fun onHaptic(intensity: HapticFeedbackEngine.Intensity) {
        haptics.perform(prefs.vibrateMs, intensity)
    }

    override fun onKeySound(toneType: GlassSoundEngine.ToneType) {
        soundEngine.play(prefs.soundVolumePct, toneType)
    }

    override fun onSpaceTrackpadStep(direction: Int) {
        commitComposing()
        sendDownUpKeyEvents(if (direction > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
    }

    override fun onBackspaceSwipeDelete(wholeWord: Boolean) {
        if (wholeWord) deleteWholeWord() else deleteOneUnit()
    }

    override fun onBackspaceRepeatDelete() = deleteOneUnit()

    override fun onLongPressVariantSelected(text: String) {
        commitComposing()
        currentInputConnection?.commitText(text, 1)
        DictionaryManager.recordLearnedWordDebounced(text, prefs, isPasswordField || isIncognitoEffective)
        if (isShifted && !isCapsLock) {
            isShifted = false
            keyboardView.updateShiftState(false, false)
        }
    }

    override fun onKeyTap(code: String) {
        if (voiceController.isListening) voiceController.stopListening()
        val ic = currentInputConnection ?: return
        when (code) {
            "SHIFT" -> {
                val now = System.currentTimeMillis()
                if (now - lastShiftTapTime < 300L) {
                    isCapsLock = !isCapsLock
                    isShifted = isCapsLock
                } else {
                    isCapsLock = false
                    isShifted = !isShifted
                }
                lastShiftTapTime = now
                keyboardView.updateShiftState(isShifted, isCapsLock)
            }
            "SYM" -> {
                commitComposing()
                keyboardMode = KeyboardMode.SYMBOLS
                refreshAllUi()
            }
            "ABC" -> {
                commitComposing()
                keyboardMode = KeyboardMode.QWERTY
                refreshAllUi()
            }
            "DEL" -> deleteOneUnit()
            "SPACE" -> {
                val now = System.currentTimeMillis()
                if (!expandShortcutIfMatched()) commitComposing(allowAutoRestore = true)
                if (prefs.doubleSpacePeriod && now - lastSpaceTapTime < 300L) {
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
                if (!expandShortcutIfMatched()) commitComposing(allowAutoRestore = true)
                if (currentImeAction != EditorInfo.IME_ACTION_NONE &&
                    currentImeAction != EditorInfo.IME_ACTION_UNSPECIFIED
                ) {
                    ic.performEditorAction(currentImeAction)
                } else {
                    ic.commitText("\n", 1)
                    updateAutoCapitalization()
                }
            }
            else -> handleCharacterKey(code)
        }
    }

    private fun handleCharacterKey(code: String) {
        val ic = currentInputConnection ?: return
        val upper = isShifted || isCapsLock
        val rawChar = if (upper && code.length == 1 && code[0].isLetter()) code.uppercase()[0] else code[0]

        val isViMode = prefs.inputMode == 0 || prefs.inputMode == 1
        val engineMode = if (prefs.inputMode == 1) VietnameseInputEngine.Mode.VNI else VietnameseInputEngine.Mode.TELEX
        val canComposeVi = isViMode && keyboardMode == KeyboardMode.QWERTY && !isPasswordField &&
            (rawChar.isLetter() ||
                (engineMode == VietnameseInputEngine.Mode.VNI && rawChar in '0'..'9' && composingWord.isNotEmpty()) ||
                (engineMode == VietnameseInputEngine.Mode.TELEX && prefs.telexExtended && rawChar in setOf('[', ']', '{', '}')))

        if (canComposeVi) {
            wordHistoryStack.addLast(composingWord.toString())
            rawComposingWord.append(rawChar)
            val updated = VietnameseInputEngine.processWord(
                currentWord = composingWord.toString(),
                inputChar = rawChar,
                config = currentEngineConfig()
            )
            composingWord.clear()
            composingWord.append(updated)
            ic.setComposingText(composingWord.toString(), 1)
            updateDynamicHitbox()
            updateSuggestionBar()
        } else if (!isPasswordField && rawChar in setOf('@', '#', '/')) {
            wordHistoryStack.addLast(composingWord.toString())
            composingWord.append(rawChar)
            rawComposingWord.append(rawChar)
            ic.setComposingText(composingWord.toString(), 1)
            updateSuggestionBar()
        } else {
            commitComposing(allowAutoRestore = true)
            ic.commitText(rawChar.toString(), 1)
            if (rawChar in setOf('.', '!', '?')) updateAutoCapitalization()
        }

        if (isShifted && !isCapsLock) {
            isShifted = false
            keyboardView.updateShiftState(false, false)
        }
    }

    private fun currentEngineConfig() = VietnameseInputEngine.Config(
        mode = if (prefs.inputMode == 1) VietnameseInputEngine.Mode.VNI else VietnameseInputEngine.Mode.TELEX,
        newStyleTone = prefs.newStyleTone,
        telexExtended = prefs.telexExtended,
        autoRestoreEnglish = prefs.autoRestoreEnglish
    )

    private fun updateDynamicHitbox() {
        if (!prefs.dynamicHitbox || keyboardMode != KeyboardMode.QWERTY) {
            keyboardView.updateDynamicHitbox(emptySet())
            return
        }
        val predicted = DynamicHitboxModel.predictedNextKeys(
            composingWord = composingWord.toString(),
            isVietnamese = prefs.inputMode != 2
        )
        keyboardView.updateDynamicHitbox(predicted)
    }

    private fun handleQuickAction(action: String) {
        val ic = currentInputConnection ?: return
        onHaptic(HapticFeedbackEngine.Intensity.LETTER)
        onKeySound(GlassSoundEngine.ToneType.LETTER)
        when (action) {
            "CURSOR_LEFT" -> { commitComposing(); sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT) }
            "CURSOR_RIGHT" -> { commitComposing(); sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT) }
            "CMD_SELECT_ALL" -> { commitComposing(); ic.performContextMenuAction(android.R.id.selectAll) }
            "CMD_COPY" -> { commitComposing(); ic.performContextMenuAction(android.R.id.copy) }
            else -> if (action.startsWith("SYM:")) {
                commitComposing()
                ic.commitText(action.removePrefix("SYM:"), 1)
            }
        }
    }

    private fun handleTextEditCommand(cmd: String, selecting: Boolean) {
        val ic = currentInputConnection ?: return
        onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
        onKeySound(GlassSoundEngine.ToneType.SPECIAL)
        val meta = if (selecting) KeyEvent.META_SHIFT_ON else 0
        when (cmd) {
            "LEFT" -> sendKeyWithMeta(KeyEvent.KEYCODE_DPAD_LEFT, meta)
            "RIGHT" -> sendKeyWithMeta(KeyEvent.KEYCODE_DPAD_RIGHT, meta)
            "UP" -> sendKeyWithMeta(KeyEvent.KEYCODE_DPAD_UP, meta)
            "DOWN" -> sendKeyWithMeta(KeyEvent.KEYCODE_DPAD_DOWN, meta)
            "HOME" -> sendKeyWithMeta(KeyEvent.KEYCODE_MOVE_HOME, meta)
            "END" -> sendKeyWithMeta(KeyEvent.KEYCODE_MOVE_END, meta)
            "DEL_WORD" -> deleteWholeWord()
            "SELECT_ALL" -> ic.performContextMenuAction(android.R.id.selectAll)
            "COPY" -> ic.performContextMenuAction(android.R.id.copy)
            "CUT" -> ic.performContextMenuAction(android.R.id.cut)
            "PASTE" -> ic.performContextMenuAction(android.R.id.paste)
        }
    }

    private fun sendKeyWithMeta(keyCode: Int, metaState: Int) {
        val ic = currentInputConnection ?: return
        val now = System.currentTimeMillis()
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, metaState))
    }

    private fun expandShortcutIfMatched(): Boolean {
        if (composingWord.isEmpty() || isPasswordField) return false
        val expansion = prefs.getShortcutMap()[composingWord.toString().lowercase()] ?: return false
        currentInputConnection?.commitText(expansion, 1)
        lastCommittedWord = expansion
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
            } else {
                composingWord.deleteCharAt(composingWord.lastIndex)
            }
            if (composingWord.isEmpty()) {
                ic.setComposingText("", 1)
                clearComposingState()
                if (!isIncognitoEffective) checkOtpSuggestion()
            } else {
                ic.setComposingText(composingWord.toString(), 1)
                updateDynamicHitbox()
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
            suggestions.hide()
            return
        }
        val before = ic.getTextBeforeCursor(40, 0)?.toString().orEmpty()
        var idx = before.lastIndex
        var count = 0
        while (idx >= 0 && before[idx].isWhitespace()) { count++; idx-- }
        while (idx >= 0 && !before[idx].isWhitespace()) { count++; idx-- }
        if (count > 0) ic.deleteSurroundingText(count, 0)
    }

    private fun commitComposing(allowAutoRestore: Boolean = false) {
        if (composingWord.isNotEmpty()) {
            val composed = composingWord.toString()
            val raw = rawComposingWord.toString()
            val finalWord = if (allowAutoRestore) {
                VietnameseInputEngine.autoRestoreIfInvalidVietnamese(composed, raw, currentEngineConfig())
                    ?: composed
            } else {
                composed
            }
            currentInputConnection?.commitText(finalWord, 1)
            lastCommittedWord = finalWord
            DictionaryManager.recordLearnedWordDebounced(finalWord, prefs, isPasswordField || isIncognitoEffective)
        }
        clearComposingState()
    }

    private fun clearComposingState() {
        composingWord.clear()
        rawComposingWord.clear()
        wordHistoryStack.clear()
        if (::keyboardView.isInitialized) keyboardView.updateDynamicHitbox(emptySet())
    }

    private fun updateSuggestionBar() {
        if (isPasswordField || composingWord.isEmpty()) {
            if (isIncognitoEffective) suggestions.showIncognitoBanner() else suggestions.hide()
            return
        }
        val current = composingWord.toString()
        val raw = rawComposingWord.toString()
        val autoRestored = VietnameseInputEngine.autoRestoreIfInvalidVietnamese(current, raw, currentEngineConfig())
        val shortcut = prefs.getShortcutMap()[current.lowercase()]
        val candidates = DictionaryManager.suggestCandidates(current, prefs.getLearnedWordWeights())

        val primary = shortcut ?: autoRestored ?: candidates.firstOrNull { !it.equals(current, true) } ?: current
        val secondary = candidates.firstOrNull { !it.equals(current, true) && it != primary }
            ?: if (primary != current) current else ""
        val left = if (raw != current && autoRestored == null) {
            "\"$raw\""
        } else {
            candidates.firstOrNull { it != primary && it != secondary } ?: current
        }
        suggestions.showSuggestions(left, primary, secondary)
    }

    private fun showNextWordPredictions() {
        if (isPasswordField || prefs.inputMode == 2 || lastCommittedWord.isEmpty()) {
            if (isIncognitoEffective) suggestions.showIncognitoBanner() else suggestions.hide()
            return
        }
        val preds = DictionaryManager.predictNextWords(lastCommittedWord)
        if (preds.size >= 3) suggestions.showSuggestions(preds[0], preds[1], preds[2])
    }

    private fun checkOtpSuggestion() {
        if (composingWord.isNotEmpty() || isIncognitoEffective) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        val otp = otpRegex.find(clip)?.value
        if (otp != null) suggestions.showOtp(otp) else suggestions.hide()
    }

    private fun captureClipboard() {
        if (isIncognitoEffective) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            clipboardHistory.remove(text)
            clipboardHistory.add(0, text)
            if (clipboardHistory.size > 14) clipboardHistory.removeAt(clipboardHistory.lastIndex)
        }
    }

    private fun updateAutoCapitalization() {
        if (!prefs.autoCap || isPasswordField || keyboardMode != KeyboardMode.QWERTY || isCapsLock) return
        val before = currentInputConnection?.getTextBeforeCursor(20, 0)?.toString().orEmpty()
        val trimmed = before.trimEnd()
        val shouldCap = before.isEmpty() ||
            before.endsWith("\n") ||
            (trimmed.isNotEmpty() && trimmed.last() in setOf('.', '!', '?') && before.last().isWhitespace())
        if (isShifted != shouldCap) {
            isShifted = shouldCap
            if (::keyboardView.isInitialized) keyboardView.updateShiftState(isShifted, isCapsLock)
        }
    }

    private fun dpToPx(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics).toInt()
}
