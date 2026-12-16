package com.example.coloros17ime

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import java.util.function.Consumer
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17ime.core.engine.ClipboardSuggestionHelper
import com.example.coloros17ime.core.engine.DictionaryManager
import com.example.coloros17ime.core.engine.DynamicHitboxModel
import com.example.coloros17ime.core.engine.GlideTypingDecoder
import com.example.coloros17ime.core.engine.InlineCalculatorEngine
import com.example.coloros17ime.core.engine.SmartTextTransformer
import com.example.coloros17ime.core.engine.T9InputEngine
import com.example.coloros17ime.core.engine.VietnameseInputEngine
import com.example.coloros17ime.core.stats.TypingStatsTracker
import com.example.coloros17ime.core.haptic.HapticFeedbackEngine
import com.example.coloros17ime.core.sound.GlassSoundEngine
import com.example.coloros17ime.core.voice.VoiceInputController
import com.example.coloros17ime.ui.keyboard.KeyboardMode
import com.example.coloros17ime.ui.keyboard.LiquidGlassKeyboardView
import com.example.coloros17ime.ui.keyboard.OverlayPanelController
import com.example.coloros17ime.ui.keyboard.SuggestionStripController
import com.example.coloros17ime.ui.keyboard.ToolbarController
import com.example.coloros17ime.ui.settings.SettingsActivity
import com.example.coloros17ime.ui.theme.FrostedGlassDrawable
import com.example.coloros17ime.ui.theme.LiquidGlassBackdropDrawable
import com.example.coloros17ime.ui.theme.GlassThemeEngine
import com.example.coloros17ime.ui.theme.WallpaperFrostManager

class ColorOS17IME : InputMethodService(),
    LiquidGlassKeyboardView.Callback,
    VoiceInputController.Listener {

    private sealed class UndoState {
        data class DeletedText(val restoredText: String) : UndoState()
        data class AutoRestored(val committedLenWithSpace: Int, val originalComposed: String) : UndoState()
        data class GlideCommitted(val committedLenWithPrefix: Int, val word: String) : UndoState()
    }

    private lateinit var prefs: KeyboardPrefs
    private lateinit var haptics: HapticFeedbackEngine
    private lateinit var soundEngine: GlassSoundEngine
    private lateinit var voiceController: VoiceInputController

    private lateinit var rootView: FrameLayout
    private lateinit var glassBackdropView: View
    private lateinit var keyboardContent: LinearLayout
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
    private var currentAppPackage: String? = null
    private var lastSpaceTapTime = 0L
    private var lastShiftTapTime = 0L
    private var lastCommittedWord = ""
    private var secondLastCommittedWord = ""
    private var lastSeenClipSignature: String? = null
    private var lastSeenClipTimeMs: Long = 0L
    private var dismissedClipSignature: String? = null
    private var clipboardManagerRef: ClipboardManager? = null
    private var pendingUndo: UndoState? = null
    private var lastGlideCommittedWord: String? = null
    private var lastGlideTotalLen: Int = 0
    private var currentSelStart: Int = -1
    private var currentSelEnd: Int = -1
    private var lastComposingMutationMs: Long = 0L
    private var editorHasComposingSpan: Boolean = false
    private var activeVoicePartial: String = ""
    private var voiceNeedsLeadingSpace: Boolean = false

    private val composingWord = StringBuilder()
    private val rawComposingWord = StringBuilder()
    private val wordHistoryStack = ArrayDeque<String>()
    private val t9DigitBuffer = StringBuilder()
    private val clipboardHistory = ArrayList<String>(14)

    private val otpRegex = Regex("\\b\\d{4,8}\\b")
    private val urlRegex = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val phoneRegex = Regex("(?:\\+84|0)[35789]\\d{8}\\b")

    private val isIncognitoEffective: Boolean
        get() = prefs.incognitoMode || isEditorIncognito

    private val uiHandler = Handler(Looper.getMainLooper())
    private val refreshUiRunnable = Runnable {
        if (::rootView.isInitialized) {
            try {
                refreshAllUi()
            } catch (_: Throwable) {
            }
        }
    }

    private val crossWindowBlurListener: Consumer<Boolean>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Consumer { _ ->
                uiHandler.removeCallbacks(refreshUiRunnable)
                uiHandler.post(refreshUiRunnable)
            }
        } else null

    private val primaryClipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        uiHandler.post {
            try {
                onPrimaryClipboardChanged()
            } catch (_: Throwable) {
            }
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "last_ime_hw_blur_active") return@OnSharedPreferenceChangeListener
        uiHandler.removeCallbacks(refreshUiRunnable)
        uiHandler.post(refreshUiRunnable)
    }

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPrefs(this)
        haptics = HapticFeedbackEngine(this)
        soundEngine = GlassSoundEngine()
        voiceController = VoiceInputController(this, this)
        prefs.registerListener(prefListener)
        try {
            clipboardManagerRef = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboardManagerRef?.addPrimaryClipChangedListener(primaryClipChangedListener)
        } catch (_: Throwable) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && crossWindowBlurListener != null) {
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.addCrossWindowBlurEnabledListener(crossWindowBlurListener)
            } catch (_: Throwable) {
            }
        }
        DictionaryManager.ensureLoadedAsync(this)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(refreshUiRunnable)
        prefs.unregisterListener(prefListener)
        try {
            clipboardManagerRef?.removePrimaryClipChangedListener(primaryClipChangedListener)
        } catch (_: Throwable) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && crossWindowBlurListener != null) {
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.removeCrossWindowBlurEnabledListener(crossWindowBlurListener)
            } catch (_: Throwable) {
            }
        }
        voiceController.release()
        DictionaryManager.flushLearnedWords(prefs)
        TypingStatsTracker.flushToPrefs(prefs)
        soundEngine.release()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.keyboard_view, null) as FrameLayout
        rootView = root
        glassBackdropView = root.findViewById(R.id.glass_backdrop_view)
        keyboardContent = root.findViewById(R.id.keyboard_content)
        keysWrapper = root.findViewById(R.id.keys_wrapper)
        bottomNavSpacer = root.findViewById(R.id.bottom_nav_spacer)
        keyboardView = root.findViewById(R.id.liquid_glass_keyboard_view)
        keyboardView.callback = this

        GlassThemeEngine.initImeWindowForBlur(window?.window)
        installBottomNavInsetGuards(root)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post { applyWindowFrostedBlurNow() }
            }
            override fun onViewDetachedFromWindow(v: View) {}
        })
        root.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if ((bottom - top) != (oldBottom - oldTop) && (bottom - top) > 0) {
                applyWindowFrostedBlurNow()
            }
        }

        overlayPanel = OverlayPanelController(
            context = this,
            container = root.findViewById(R.id.overlay_panel_container),
            keyboardView = keyboardView,
            prefs = prefs,
            onInsertText = { text ->
                onHaptic(HapticFeedbackEngine.Intensity.LETTER)
                onKeySound(GlassSoundEngine.ToneType.LETTER)
                clearUndoAndGlide()
                commitComposing()
                currentInputConnection?.commitText(text, 1)
            },
            onBackspace = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                onKeySound(GlassSoundEngine.ToneType.DELETE)
                deleteOneUnit()
            },
            onEditCommand = { cmd, selecting -> handleTextEditCommand(cmd, selecting) },
            onClearRecentClipboard = { clipboardHistory.clear() },
            onGrabContextText = { grabContextTextForTool() },
            onReplaceContextText = { newText, wasSel, origLen -> replaceContextTextFromTool(newText, wasSel, origLen) },
            onGrabClipboardText = { grabLatestClipboardText() },
            onCopyText = { text -> copyTextToClipboard(text) }
        )

        toolbar = ToolbarController(
            context = this,
            rootView = root,
            prefs = prefs,
            onCycleInputMode = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                commitComposing()
                val nextMode = (prefs.inputMode + 1) % 3
                prefs.inputMode = nextMode
                if (prefs.perAppLanguage) prefs.setAppInputMode(currentAppPackage, nextMode)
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
            onToggleTranslate = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                commitComposing()
                overlayPanel.toggleTranslate()
            },
            onToggleAiRewrite = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                commitComposing()
                overlayPanel.toggleAiRewrite()
            },
            onCycleLayoutMode = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                commitComposing()
                prefs.layoutMode = (prefs.layoutMode + 1) % 6
                keyboardMode = if (prefs.layoutMode == 5) KeyboardMode.T9 else KeyboardMode.QWERTY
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
                if (voiceController.isListening) {
                    finalizeVoicePartialIfAny()
                    voiceController.stopListening()
                } else {
                    commitComposing()
                    val before = currentInputConnection?.getTextBeforeCursor(2, 0)?.toString().orEmpty()
                    voiceNeedsLeadingSpace = VoiceInputController.needsLeadingSpace(before)
                    activeVoicePartial = ""
                    val lang = if (prefs.inputMode == 2) "en-US" else "vi-VN"
                    voiceController.startListening(lang)
                }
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
                clearUndoAndGlide()
                val prev = lastCommittedWord
                val ic = currentInputConnection
                if (ic != null) {
                    replaceComposingWithCommittedText(ic, "$chosen ", composingWord.toString())
                }
                recordCommittedContext(chosen)
                DictionaryManager.recordLearnedWordDebounced(chosen, prev, prefs, isPasswordField || isIncognitoEffective)
                clearComposingState()
                updateAutoCapitalization()
                showNextWordPredictions()
            },
            onReplaceGlideWord = { altWord ->
                onHaptic(HapticFeedbackEngine.Intensity.LETTER)
                replaceLastGlideWord(altWord)
            },
            onSmartActionPaste = { payload, sig ->
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                if (sig != null) dismissedClipSignature = sig
                clearUndoAndGlide()
                commitComposing()
                currentInputConnection?.commitText(payload, 1)
                updateAutoCapitalization()
            },
            onSmartActionDismiss = { sig ->
                onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
                if (sig != null) dismissedClipSignature = sig
            },
            onUndoTriggered = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                performPendingUndo()
            },
            onStopVoice = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                finalizeVoicePartialIfAny()
                voiceController.stopListening()
            }
        )

        refreshAllUi()
        return root
    }

    private fun installBottomNavInsetGuards(root: View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            applyBottomSafeSpacer()
            insets
        }
        applyBottomSafeSpacer()
        ViewCompat.requestApplyInsets(root)
    }

    private fun applyBottomSafeSpacer() {
        if (!::bottomNavSpacer.isInitialized) return
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val targetDp = if (isLandscape) (prefs.bottomSpacerDp * 0.5f).coerceAtLeast(10f) else prefs.bottomSpacerDp.toFloat()
        val resolvedPx = dpToPx(targetDp)
        val lp = bottomNavSpacer.layoutParams
        if (lp.height != resolvedPx) {
            lp.height = resolvedPx
            bottomNavSpacer.layoutParams = lp
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        currentSelStart = newSelStart
        currentSelEnd = newSelEnd

        val elapsedSinceEdit = SystemClock.uptimeMillis() - lastComposingMutationMs

        if (newSelStart != newSelEnd) {
            // User highlighted a range (Select All / long-press word):
            // finalize any voice or typed composing span cleanly without disturbing selection.
            if (activeVoicePartial.isNotEmpty() || voiceController.isListening) {
                finalizeVoicePartialIfAny()
                voiceController.stopListening()
            }
            if (composingWord.isNotEmpty()) {
                currentInputConnection?.finishComposingText()
                editorHasComposingSpan = false
                clearComposingState()
                if (::suggestions.isInitialized) suggestions.hide()
            }
            clearUndoAndGlide()
            return
        }

        if (candidatesStart >= 0 && candidatesEnd > candidatesStart) {
            editorHasComposingSpan = true
        } else if (candidatesStart == -1 && candidatesEnd == -1 && elapsedSinceEdit >= 120L) {
            editorHasComposingSpan = false
        }

        // CRITICAL FIX (v17.1): If user tapped elsewhere in the text field while voice partial text
        // was still underlined, immediately finalize the dictated text & stop voice so the next key
        // NEVER overwrites the spoken sentence!
        if (activeVoicePartial.isNotEmpty() && elapsedSinceEdit >= 180L) {
            val voiceCursorMoved = candidatesStart == -1 ||
                newSelStart < candidatesStart || newSelEnd > candidatesEnd || newSelEnd != candidatesEnd
            if (voiceCursorMoved) {
                finalizeVoicePartialIfAny()
                if (voiceController.isListening) voiceController.stopListening()
            }
        }

        if (composingWord.isEmpty()) return

        val composingDroppedByEditor = candidatesStart == -1 && candidatesEnd == -1
        val cursorOutsideComposing = candidatesStart >= 0 &&
            (newSelStart < candidatesStart || newSelEnd > candidatesEnd || newSelEnd != candidatesEnd)

        if (!composingDroppedByEditor && !cursorOutsideComposing) return

        // Ignore transient in-flight Binder callbacks during rapid multi-touch typing
        if (elapsedSinceEdit < 160L) return

        val before = currentInputConnection?.getTextBeforeCursor(composingWord.length, 0)?.toString()
        // If editor (e.g. ColorOS Settings Search COUIEditText) dropped the composing span while
        // the exact word is still right before cursor, keep composingWord synced with editorHasComposingSpan=false
        // so the next Telex keystroke cleanly replaces it via delete+setComposing, and ENTER/SPACE uses finishComposingText!
        if (composingDroppedByEditor && before == composingWord.toString()) {
            editorHasComposingSpan = false
            return
        }
        if (candidatesStart >= 0 && before == composingWord.toString() && newSelStart >= candidatesStart && newSelEnd == candidatesEnd) {
            return
        }

        // Cursor genuinely moved away (e.g. tapped mid-sentence) or message was sent/cleared:
        currentInputConnection?.finishComposingText()
        activeVoicePartial = ""
        voiceNeedsLeadingSpace = false
        editorHasComposingSpan = false
        clearComposingState()
        if (::suggestions.isInitialized) {
            if (isIncognitoEffective) suggestions.showIncognitoBanner() else suggestions.hide()
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentSelStart = info?.initialSelStart ?: -1
        currentSelEnd = info?.initialSelEnd ?: -1
        currentInputConnection?.finishComposingText()
        editorHasComposingSpan = false
        clearComposingState()
        clearUndoAndGlide()
        voiceController.stopListening()
        if (::overlayPanel.isInitialized) overlayPanel.close()

        currentAppPackage = info?.packageName
        if (prefs.perAppLanguage && !currentAppPackage.isNullOrBlank()) {
            prefs.getAppInputMode(currentAppPackage)?.let { savedMode ->
                if (prefs.inputMode != savedMode) prefs.inputMode = savedMode
            }
        }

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

        keyboardMode = when {
            inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE -> KeyboardMode.NUMPAD
            prefs.layoutMode == 5 -> KeyboardMode.T9
            else -> KeyboardMode.QWERTY
        }

        if (::rootView.isInitialized) {
            refreshAllUi()
            if (isIncognitoEffective) {
                suggestions.showIncognitoBanner()
            } else {
                checkSmartClipboardSuggestion()
            }
            updateAutoCapitalization()
        }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (::rootView.isInitialized && !isIncognitoEffective && composingWord.isEmpty()) {
            checkSmartClipboardSuggestion()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        finalizeVoicePartialIfAny()
        voiceController.stopListening()
        if (::keyboardView.isInitialized) keyboardView.dismissPopup()
        if (::overlayPanel.isInitialized) overlayPanel.close()
        commitComposing()
        DictionaryManager.flushLearnedWords(prefs)
        TypingStatsTracker.flushToPrefs(prefs)
    }

    private fun applyWindowFrostedBlurNow() {
        if (!::rootView.isInitialized) return
        val wallpaper = WallpaperFrostManager.loadWallpaper(this)
        val prevHw = prefs.lastImeHwBlurActive
        val provisionalPalette = GlassThemeEngine.buildPalette(
            context = this,
            prefs = prefs,
            incognitoActive = isIncognitoEffective,
            hasWallpaper = wallpaper != null,
            hardwareBlurActive = prevHw
        )
        val topCorner = dpToPx(26f).toFloat()
        val hwActive = GlassThemeEngine.configureFrostedImeWindow(
            context = this,
            window = window?.window,
            keyboardRoot = rootView,
            palette = provisionalPalette,
            topCornerPx = topCorner,
            blurStrength = prefs.glassBlurRadius
        )
        if (prefs.lastImeHwBlurActive != hwActive) {
            prefs.lastImeHwBlurActive = hwActive
            // Re-render once with the exact verified hardwareBlurActive palette
            uiHandler.removeCallbacks(refreshUiRunnable)
            uiHandler.post(refreshUiRunnable)
        }
    }

    private fun refreshAllUi() {
        val wallpaper = WallpaperFrostManager.loadWallpaper(this)
        val topCorner = dpToPx(26f).toFloat()
        val isFloating = prefs.layoutMode == 4
        val botCorner = if (isFloating) topCorner else 0f
        val blurStrength = prefs.glassBlurRadius

        val provisionalPalette = GlassThemeEngine.buildPalette(
            context = this,
            prefs = prefs,
            incognitoActive = isIncognitoEffective,
            hasWallpaper = wallpaper != null,
            hardwareBlurActive = prefs.lastImeHwBlurActive
        )
        val hwActive = GlassThemeEngine.configureFrostedImeWindow(
            context = this,
            window = window?.window,
            keyboardRoot = rootView,
            palette = provisionalPalette,
            topCornerPx = topCorner,
            blurStrength = blurStrength
        )
        if (prefs.lastImeHwBlurActive != hwActive) {
            prefs.lastImeHwBlurActive = hwActive
        }
        val palette = GlassThemeEngine.buildPalette(
            context = this,
            prefs = prefs,
            incognitoActive = isIncognitoEffective,
            hasWallpaper = wallpaper != null,
            hardwareBlurActive = hwActive
        )
        rootView.post { applyWindowFrostedBlurNow() }

        // Layer 0: Translucent Liquid Glass refraction + frosted scatter + optional user wallpaper
        glassBackdropView.background = LiquidGlassBackdropDrawable(
            palette = palette,
            wallpaperBitmap = wallpaper,
            blurStrength = blurStrength
        )
        GlassThemeEngine.applyGpuGlassBlurToBackdrop(
            backdropView = glassBackdropView,
            cornerRadiusPx = topCorner,
            roundAllCorners = isFloating,
            blurRadiusPx = blurStrength
        )
        glassBackdropView.invalidate()

        // Layer 1: Crisp unblurred frost micro-grain + sheen + luminous top specular bevel rim
        keyboardContent.background = FrostedGlassDrawable(
            palette = palette,
            topCornerRadiusPx = topCorner,
            bottomCornerRadiusPx = botCorner,
            density = resources.displayMetrics.density,
            blurStrength = blurStrength
        )
        keyboardContent.invalidate()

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
            showSubHints = prefs.showSubHints,
            flickUpSubHintEnabled = prefs.flickUpSubHintEnabled,
            glideTypingEnabled = prefs.glideTypingEnabled,
            isSplitMode = prefs.layoutMode == 3,
            isShifted = isShifted,
            isCapsLock = isCapsLock,
            showKeyPreview = prefs.showKeyPreview,
            isPasswordField = isPasswordField,
            inputMode = prefs.inputMode,
            imeAction = currentImeAction,
            keyHeightDp = prefs.keyHeightDp,
            keyCornerDp = prefs.keyCornerDp,
            keyFontSp = prefs.keyFontSp,
            keyFontStyle = prefs.keyFontStyle,
            longPressDelayMs = prefs.longPressDelayMs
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

    private fun finalizeVoicePartialIfAny() {
        if (activeVoicePartial.isEmpty()) return
        lastComposingMutationMs = SystemClock.uptimeMillis()
        currentInputConnection?.finishComposingText()
        activeVoicePartial = ""
        voiceNeedsLeadingSpace = false
        editorHasComposingSpan = false
        updateAutoCapitalization()
    }

    override fun onVoiceStateChanged(listening: Boolean, statusText: String) {
        if (!listening && activeVoicePartial.isNotEmpty()) {
            // Voice stopped early (user tapped Dừng / Mic / toolbar / another key):
            // lock the streamed partial text in place via finishComposingText()!
            finalizeVoicePartialIfAny()
        }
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
        val ic = currentInputConnection ?: return
        val displayText = (if (voiceNeedsLeadingSpace) " " else "") + partial
        val prevPartial = activeVoicePartial
        activeVoicePartial = displayText
        lastComposingMutationMs = SystemClock.uptimeMillis()
        ic.beginBatchEdit()
        try {
            if (prevPartial.isNotEmpty() && !editorHasComposingSpan) {
                val before = ic.getTextBeforeCursor(prevPartial.length, 0)?.toString()
                if (before == prevPartial) {
                    ic.deleteSurroundingText(prevPartial.length, 0)
                }
            }
            ic.setComposingText(displayText, 1)
            editorHasComposingSpan = true
        } finally {
            ic.endBatchEdit()
        }
        lastComposingMutationMs = SystemClock.uptimeMillis()
    }

    override fun onVoiceFinalText(finalText: String) {
        val ic = currentInputConnection ?: return
        val textToCommit = (if (voiceNeedsLeadingSpace) " " else "") + finalText
        val prevPartial = activeVoicePartial
        activeVoicePartial = ""
        voiceNeedsLeadingSpace = false
        lastComposingMutationMs = SystemClock.uptimeMillis()
        ic.beginBatchEdit()
        try {
            if (prevPartial.isNotEmpty() && !editorHasComposingSpan) {
                val before = ic.getTextBeforeCursor(prevPartial.length, 0)?.toString()
                if (before == prevPartial) {
                    ic.deleteSurroundingText(prevPartial.length, 0)
                }
            }
            ic.commitText(textToCommit, 1)
            ic.finishComposingText()
            editorHasComposingSpan = false
        } finally {
            ic.endBatchEdit()
        }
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

    override fun onGlideSwipeCompleted(
        visitedKeys: List<Char>,
        pathPoints: List<GlideTypingDecoder.Point2D>,
        keyCenters: Map<Char, GlideTypingDecoder.Point2D>,
        keyUnitWidth: Float
    ) {
        val ic = currentInputConnection ?: return
        commitComposing()
        val includeEn = prefs.dualLanguageSuggestions || prefs.inputMode == 2
        val candidates = GlideTypingDecoder.decode(
            visitedKeys = visitedKeys,
            pathPoints = pathPoints,
            keyCenters = keyCenters,
            candidatesPlainToWord = DictionaryManager.getGlideCandidateSnapshot(includeEnglish = includeEn),
            keyUnitWidth = keyUnitWidth,
            limit = 3
        )
        if (candidates.isEmpty()) return

        val topRaw = candidates.first()
        val topWord = if (isShifted || isCapsLock) {
            if (isCapsLock) topRaw.uppercase() else topRaw.replaceFirstChar { it.uppercase() }
        } else topRaw

        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val prefix = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
        val inserted = prefix + topWord
        ic.commitText(inserted, 1)

        val prev = lastCommittedWord
        lastCommittedWord = topWord
        lastGlideCommittedWord = topWord
        lastGlideTotalLen = inserted.length
        pendingUndo = UndoState.GlideCommitted(inserted.length, topWord)
        DictionaryManager.recordLearnedWordDebounced(topWord, prev, prefs, isPasswordField || isIncognitoEffective)
        TypingStatsTracker.recordCommittedWord(topWord, isGlide = true, disabled = isPasswordField || isIncognitoEffective)

        val formattedAlts = candidates.map { w ->
            if (isCapsLock) w.uppercase() else if (isShifted) w.replaceFirstChar { it.uppercase() } else w
        }
        suggestions.showGlideAlternatives(formattedAlts)

        if (isShifted && !isCapsLock) {
            isShifted = false
            keyboardView.updateShiftState(false, false)
        }
        onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
    }

    private fun replaceLastGlideWord(replacement: String) {
        val ic = currentInputConnection ?: return
        val current = lastGlideCommittedWord ?: return
        if (replacement == current) return
        val before = ic.getTextBeforeCursor(current.length, 0)?.toString().orEmpty()
        if (before == current) {
            ic.deleteSurroundingText(current.length, 0)
            ic.commitText(replacement, 1)
            lastGlideCommittedWord = replacement
            lastCommittedWord = replacement
            pendingUndo = UndoState.GlideCommitted(replacement.length, replacement)
        }
    }

    override fun onSpaceTrackpadStep(direction: Int) {
        clearUndoAndGlide()
        commitComposing()
        sendDownUpKeyEvents(if (direction > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
    }

    override fun onBackspaceSwipeDelete(wholeWord: Boolean) {
        if (wholeWord) deleteWholeWord() else deleteOneUnit()
    }

    override fun onBackspaceRepeatDelete() = deleteOneUnit()

    override fun onFlickUpSubHint(text: String) {
        clearUndoAndGlide()
        commitComposing()
        currentInputConnection?.commitText(text, 1)
        TypingStatsTracker.recordKeystroke(isPasswordField || isIncognitoEffective)
        if (text == "=") checkInlineCalculator()
        if (isShifted && !isCapsLock) {
            isShifted = false
            keyboardView.updateShiftState(false, false)
        }
    }

    override fun onLongPressVariantSelected(text: String) {
        clearUndoAndGlide()
        commitComposing()
        currentInputConnection?.commitText(text, 1)
        if (text == "=") checkInlineCalculator()
        DictionaryManager.recordLearnedWordDebounced(text, lastCommittedWord, prefs, isPasswordField || isIncognitoEffective)
        if (isShifted && !isCapsLock) {
            isShifted = false
            keyboardView.updateShiftState(false, false)
        }
    }

    override fun onKeyTap(code: String) {
        if (voiceController.isListening) {
            finalizeVoicePartialIfAny()
            voiceController.stopListening()
        } else if (activeVoicePartial.isNotEmpty()) {
            finalizeVoicePartialIfAny()
        }
        val ic = currentInputConnection ?: return
        when (code) {
            "SHIFT" -> {
                // Smart Shift Cycling on highlighted text: lower -> Title -> UPPER
                val selected = ic.getSelectedText(0)?.toString()
                if (!selected.isNullOrEmpty()) {
                    val transformed = SmartTextTransformer.cycleCase(selected)
                    ic.commitText(transformed, 1)
                    // Re-select the transformed span so user can cycle again immediately
                    val before = ic.getTextBeforeCursor(transformed.length + 1, 0)?.toString().orEmpty()
                    val endPos = before.length
                    // Attempt cursor re-selection via extracted text position
                    val extracted = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
                    if (extracted != null && extracted.selectionEnd >= transformed.length) {
                        ic.setSelection(extracted.selectionEnd - transformed.length, extracted.selectionEnd)
                    } else if (endPos >= transformed.length) {
                        // Fallback: leave cursor after transformed text cleanly
                    }
                    return
                }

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
                clearUndoAndGlide()
                commitComposing()
                keyboardMode = KeyboardMode.SYMBOLS
                refreshAllUi()
            }
            "SYM2" -> {
                clearUndoAndGlide()
                commitComposing()
                keyboardMode = KeyboardMode.SYMBOLS_EXTRA
                refreshAllUi()
            }
            "ABC" -> {
                clearUndoAndGlide()
                commitComposing()
                if (prefs.layoutMode == 5) prefs.layoutMode = 0
                keyboardMode = KeyboardMode.QWERTY
                refreshAllUi()
            }
            "DEL" -> deleteOneUnit()
            "SPACE" -> {
                val now = System.currentTimeMillis()
                val restoredOriginal = if (!expandShortcutIfMatched()) {
                    commitComposing(allowAutoRestore = true)
                } else null

                if (prefs.doubleSpacePeriod && now - lastSpaceTapTime < 300L && keyboardMode == KeyboardMode.QWERTY) {
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(". ", 1)
                } else {
                    ic.commitText(" ", 1)
                }
                lastSpaceTapTime = now

                if (prefs.autoSwitchAbcOnSpace &&
                    (keyboardMode == KeyboardMode.SYMBOLS || keyboardMode == KeyboardMode.SYMBOLS_EXTRA)
                ) {
                    keyboardMode = KeyboardMode.QWERTY
                    refreshAllUi()
                }
                updateAutoCapitalization()

                if (restoredOriginal != null) {
                    val (committedWord, originalVi) = restoredOriginal
                    pendingUndo = UndoState.AutoRestored(committedWord.length + 1, originalVi)
                    suggestions.showUndoBanner(originalVi)
                } else {
                    showNextWordPredictions()
                }
            }
            "ENTER" -> {
                clearUndoAndGlide()
                if (!expandShortcutIfMatched()) commitComposing(allowAutoRestore = true)
                if (::suggestions.isInitialized) suggestions.hide()
                if (prefs.autoSwitchAbcOnSpace &&
                    (keyboardMode == KeyboardMode.SYMBOLS || keyboardMode == KeyboardMode.SYMBOLS_EXTRA)
                ) {
                    keyboardMode = KeyboardMode.QWERTY
                    refreshAllUi()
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
            else -> handleCharacterKey(code)
        }
    }

    private fun handleCharacterKey(code: String) {
        val ic = currentInputConnection ?: return
        clearUndoAndGlide()
        TypingStatsTracker.recordKeystroke(isPasswordField || isIncognitoEffective)

        // T9 3x4 Compact Predictive Pad handling
        if (code.startsWith("T9_")) {
            val digit = code.removePrefix("T9_").firstOrNull() ?: return
            if (digit == '1') {
                commitComposing()
                ic.commitText(".", 1)
                updateAutoCapitalization()
                return
            }
            t9DigitBuffer.append(digit)
            val includeEn = prefs.dualLanguageSuggestions || prefs.inputMode == 2
            val candidates = T9InputEngine.predictFromDigits(
                digits = t9DigitBuffer.toString(),
                candidatesPlainToWords = DictionaryManager.getGlideCandidateSnapshot(includeEnglish = includeEn),
                limit = 4
            )
            val topRaw = candidates.firstOrNull() ?: t9DigitBuffer.toString()
            val top = if (isCapsLock) topRaw.uppercase() else if (isShifted) topRaw.replaceFirstChar { it.uppercase() } else topRaw
            val prevComp = composingWord.toString()
            wordHistoryStack.addLast(prevComp)
            composingWord.clear()
            composingWord.append(top)
            rawComposingWord.append(digit)
            applyComposingText(ic, top, previousComposing = prevComp, finishOrphanFirst = t9DigitBuffer.length == 1)
            val cased = candidates.map { w ->
                if (isCapsLock) w.uppercase() else if (isShifted) w.replaceFirstChar { it.uppercase() } else w
            }
            suggestions.showSuggestions(
                left = cased.getOrNull(1).orEmpty(),
                center = cased.getOrNull(0) ?: top,
                right = cased.getOrNull(2).orEmpty()
            )
            return
        }
        val upper = isShifted || isCapsLock
        val rawChar = if (upper && code.length == 1 && code[0].isLetter()) code.uppercase()[0] else code[0]

        val isViMode = prefs.inputMode == 0 || prefs.inputMode == 1
        val engineMode = if (prefs.inputMode == 1) VietnameseInputEngine.Mode.VNI else VietnameseInputEngine.Mode.TELEX
        val canComposeVi = isViMode && keyboardMode == KeyboardMode.QWERTY && !isPasswordField &&
            (rawChar.isLetter() ||
                (engineMode == VietnameseInputEngine.Mode.VNI && rawChar in '0'..'9' && composingWord.isNotEmpty()) ||
                (engineMode == VietnameseInputEngine.Mode.TELEX && prefs.telexExtended && rawChar in setOf('[', ']', '{', '}')))

        if (canComposeVi) {
            syncComposingWithEditorIfStale(ic)
            val prevComp = composingWord.toString()
            val startingNewWord = prevComp.isEmpty()
            wordHistoryStack.addLast(prevComp)
            rawComposingWord.append(rawChar)
            val updated = VietnameseInputEngine.processWord(
                currentWord = prevComp,
                inputChar = rawChar,
                config = currentEngineConfig()
            )
            composingWord.clear()
            composingWord.append(updated)
            applyComposingText(ic, composingWord.toString(), previousComposing = prevComp, finishOrphanFirst = startingNewWord)
            updateDynamicHitbox()
            updateSuggestionBar()
        } else if (prefs.inputMode == 2 && keyboardMode == KeyboardMode.QWERTY && !isPasswordField && rawChar.isLetter()) {
            // English QWERTY composing for live suggestions & fuzzy correction
            syncComposingWithEditorIfStale(ic)
            val prevComp = composingWord.toString()
            val startingNewWord = prevComp.isEmpty()
            wordHistoryStack.addLast(prevComp)
            composingWord.append(rawChar)
            rawComposingWord.append(rawChar)
            applyComposingText(ic, composingWord.toString(), previousComposing = prevComp, finishOrphanFirst = startingNewWord)
            updateDynamicHitbox()
            updateSuggestionBar()
        } else if (!isPasswordField && rawChar in setOf('@', '#', '/')) {
            syncComposingWithEditorIfStale(ic)
            val prevComp = composingWord.toString()
            val startingNewWord = prevComp.isEmpty()
            wordHistoryStack.addLast(prevComp)
            composingWord.append(rawChar)
            rawComposingWord.append(rawChar)
            applyComposingText(ic, composingWord.toString(), previousComposing = prevComp, finishOrphanFirst = startingNewWord)
            updateSuggestionBar()
        } else {
            commitComposing(allowAutoRestore = true)
            ic.beginBatchEdit()
            try {
                if (editorHasComposingSpan) {
                    ic.finishComposingText()
                    editorHasComposingSpan = false
                }
                ic.commitText(rawChar.toString(), 1)
            } finally {
                ic.endBatchEdit()
            }
            if (rawChar == '=') {
                checkInlineCalculator()
            } else if (rawChar in setOf('.', '!', '?')) {
                updateAutoCapitalization()
            }
        }

        if (isShifted && !isCapsLock) {
            isShifted = false
            keyboardView.updateShiftState(false, false)
        }
    }

    /**
     * Atomically updates composing text inside a batch edit.
     * - When starting a new word, finishes any orphaned composing span first.
     * - When updating an existing word whose composing span was silently dropped by an OEM editor
     *   (e.g., ColorOS Settings COUIEditText inline autocomplete), deletes the previous plain word
     *   before setting the updated composing text so "A" + "a" -> "Â" NEVER becomes "AÂ".
     */
    private fun applyComposingText(
        ic: InputConnection,
        text: String,
        previousComposing: String = "",
        finishOrphanFirst: Boolean
    ) {
        lastComposingMutationMs = SystemClock.uptimeMillis()
        ic.beginBatchEdit()
        try {
            if (finishOrphanFirst) {
                ic.finishComposingText()
            } else if (!editorHasComposingSpan && previousComposing.isNotEmpty()) {
                val before = ic.getTextBeforeCursor(previousComposing.length, 0)?.toString()
                if (before == previousComposing) {
                    ic.deleteSurroundingText(previousComposing.length, 0)
                }
            }
            ic.setComposingText(text, 1)
            editorHasComposingSpan = text.isNotEmpty()
        } finally {
            ic.endBatchEdit()
        }
        lastComposingMutationMs = SystemClock.uptimeMillis()
    }

    /**
     * Safely commits a replacement string (suggestion / shortcut / auto-restore) in place of
     * `expectedComposing`, even if the host editor detached the composing span beforehand.
     */
    private fun replaceComposingWithCommittedText(
        ic: InputConnection,
        replacement: String,
        expectedComposing: String
    ) {
        lastComposingMutationMs = SystemClock.uptimeMillis()
        ic.beginBatchEdit()
        try {
            if (expectedComposing.isNotEmpty() && !editorHasComposingSpan) {
                val before = ic.getTextBeforeCursor(expectedComposing.length, 0)?.toString()
                if (before == expectedComposing) {
                    ic.deleteSurroundingText(expectedComposing.length, 0)
                }
            }
            ic.commitText(replacement, 1)
            editorHasComposingSpan = false
        } finally {
            ic.endBatchEdit()
        }
        lastComposingMutationMs = SystemClock.uptimeMillis()
    }

    /**
     * Defense-in-depth sync: if the cursor was silently moved elsewhere (or message was sent)
     * without an onUpdateSelection event, finish the stale span and start fresh at the new cursor.
     */
    private fun syncComposingWithEditorIfStale(ic: InputConnection) {
        if (composingWord.isEmpty()) return
        if (SystemClock.uptimeMillis() - lastComposingMutationMs <= 300L) return
        val before = ic.getTextBeforeCursor(composingWord.length, 0)?.toString()
        if (before != null && before != composingWord.toString()) {
            ic.finishComposingText()
            clearComposingState()
        }
    }

    private fun checkInlineCalculator() {
        if (!prefs.inlineCalculatorEnabled || isPasswordField) return
        val before = currentInputConnection?.getTextBeforeCursor(44, 0)?.toString().orEmpty()
        val calc = InlineCalculatorEngine.evaluateFromContext(before) ?: return
        suggestions.showCalculatorResult(calc.formatted, calc.raw)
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
        clearUndoAndGlide()
        onHaptic(HapticFeedbackEngine.Intensity.LETTER)
        onKeySound(GlassSoundEngine.ToneType.LETTER)
        when (action) {
            "CURSOR_LEFT" -> { commitComposing(); sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT) }
            "CURSOR_RIGHT" -> { commitComposing(); sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT) }
            "CMD_SELECT_ALL" -> { commitComposing(); ic.performContextMenuAction(android.R.id.selectAll) }
            "CMD_COPY" -> { commitComposing(); ic.performContextMenuAction(android.R.id.copy) }
            else -> if (action.startsWith("SYM:")) {
                commitComposing()
                val sym = action.removePrefix("SYM:")
                ic.commitText(sym, 1)
                if (sym == "=") checkInlineCalculator()
            }
        }
    }

    private fun handleTextEditCommand(cmd: String, selecting: Boolean) {
        val ic = currentInputConnection ?: return
        clearUndoAndGlide()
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
            "SELECT_ALL" -> { commitComposing(); ic.performContextMenuAction(android.R.id.selectAll) }
            "COPY" -> { commitComposing(); ic.performContextMenuAction(android.R.id.copy) }
            "CUT" -> { commitComposing(); ic.performContextMenuAction(android.R.id.cut) }
            "PASTE" -> { commitComposing(); ic.performContextMenuAction(android.R.id.paste) }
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
        val current = composingWord.toString()
        val expansion = prefs.getShortcutMap()[current.lowercase()] ?: return false
        val ic = currentInputConnection ?: return false
        replaceComposingWithCommittedText(ic, expansion, current)
        lastCommittedWord = expansion
        clearComposingState()
        return true
    }

    /**
     * Deletes any active text selection (including Select All) cleanly across EditText,
     * Compose, WebView/Chrome, and chat apps, with 1-tap Undo recovery.
     */
    private fun deleteSelectedTextIfAny(ic: InputConnection): Boolean {
        val selected = ic.getSelectedText(0)?.toString()
        val hasTrackedSelection =
            currentSelStart >= 0 && currentSelEnd >= 0 && currentSelStart != currentSelEnd

        if (selected.isNullOrEmpty() && !hasTrackedSelection) return false

        ic.finishComposingText()
        clearComposingState()
        clearUndoAndGlide()

        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            // Fallback for custom editors/WebViews that ignore empty commitText on selection
            if (!ic.getSelectedText(0).isNullOrEmpty()) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
            if (!isPasswordField && selected.length <= 1000) {
                pendingUndo = UndoState.DeletedText(selected)
                val preview = selected.trim().replace("\n", " ").ifEmpty { "đoạn đã chọn" }
                suggestions.showUndoBanner(preview)
            }
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }

        currentSelStart = -1
        currentSelEnd = -1
        updateAutoCapitalization()
        return true
    }

    private fun deleteOneUnit() {
        val ic = currentInputConnection ?: return

        // Always delete highlighted text / Select All first!
        if (deleteSelectedTextIfAny(ic)) return

        // 1-Tap Undo on immediate Backspace after Auto-Restore or Glide Commit!
        when (val undo = pendingUndo) {
            is UndoState.AutoRestored -> {
                ic.deleteSurroundingText(undo.committedLenWithSpace, 0)
                ic.commitText(undo.originalComposed + " ", 1)
                clearUndoAndGlide()
                suggestions.hide()
                return
            }
            is UndoState.GlideCommitted -> {
                ic.deleteSurroundingText(undo.committedLenWithPrefix, 0)
                pendingUndo = UndoState.DeletedText(undo.word)
                lastGlideCommittedWord = null
                suggestions.showUndoBanner(undo.word)
                return
            }
            else -> Unit
        }

        if (composingWord.isNotEmpty()) {
            val prevBeforeDel = composingWord.toString()
            if (wordHistoryStack.isNotEmpty()) {
                val prev = wordHistoryStack.removeLast()
                composingWord.clear()
                composingWord.append(prev)
                if (rawComposingWord.isNotEmpty()) rawComposingWord.deleteCharAt(rawComposingWord.lastIndex)
                if (t9DigitBuffer.isNotEmpty()) t9DigitBuffer.deleteCharAt(t9DigitBuffer.lastIndex)
            } else {
                composingWord.deleteCharAt(composingWord.lastIndex)
            }
            if (composingWord.isEmpty()) {
                lastComposingMutationMs = SystemClock.uptimeMillis()
                ic.beginBatchEdit()
                try {
                    if (!editorHasComposingSpan) {
                        val before = ic.getTextBeforeCursor(prevBeforeDel.length, 0)?.toString()
                        if (before == prevBeforeDel) ic.deleteSurroundingText(prevBeforeDel.length, 0)
                    } else {
                        ic.setComposingText("", 1)
                    }
                    ic.finishComposingText()
                    editorHasComposingSpan = false
                } finally {
                    ic.endBatchEdit()
                }
                clearComposingState()
                if (!isIncognitoEffective) checkSmartClipboardSuggestion()
            } else {
                applyComposingText(ic, composingWord.toString(), previousComposing = prevBeforeDel, finishOrphanFirst = false)
                updateDynamicHitbox()
                updateSuggestionBar()
            }
        } else {
            clearUndoAndGlide()
            val shouldRecompose = prefs.recomposeOnBackspace &&
                !isPasswordField &&
                keyboardMode == KeyboardMode.QWERTY &&
                (prefs.inputMode == 0 || prefs.inputMode == 1)
            val beforeDel = if (shouldRecompose) ic.getTextBeforeCursor(26, 0)?.toString().orEmpty() else ""

            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)

            if (shouldRecompose && beforeDel.length >= 2 && beforeDel.last() == ' ') {
                val prevToken = beforeDel.dropLast(1).takeLastWhile { it.isLetter() }
                if (prevToken.length in 1..10 && VietnameseInputEngine.isValidVietnameseStructureSoFar(prevToken)) {
                    composingWord.clear()
                    composingWord.append(prevToken)
                    rawComposingWord.clear()
                    rawComposingWord.append(prevToken)
                    wordHistoryStack.clear()
                    editorHasComposingSpan = false
                    updateDynamicHitbox()
                    updateSuggestionBar()
                }
            }
            updateAutoCapitalization()
        }
    }

    private fun deleteWholeWord() {
        val ic = currentInputConnection ?: return

        // If user selected text (e.g. Select All) and swiped Backspace, delete the entire selection!
        if (deleteSelectedTextIfAny(ic)) return

        if (composingWord.isNotEmpty()) {
            val erased = composingWord.toString()
            ic.setComposingText("", 1)
            clearComposingState()
            pendingUndo = UndoState.DeletedText(erased)
            suggestions.showUndoBanner(erased)
            return
        }
        val before = ic.getTextBeforeCursor(40, 0)?.toString().orEmpty()
        var idx = before.lastIndex
        var count = 0
        while (idx >= 0 && before[idx].isWhitespace()) { count++; idx-- }
        while (idx >= 0 && !before[idx].isWhitespace()) { count++; idx-- }
        if (count > 0) {
            val erased = before.substring(before.length - count)
            ic.deleteSurroundingText(count, 0)
            pendingUndo = UndoState.DeletedText(erased)
            suggestions.showUndoBanner(erased.trim())
        }
    }

    private fun performPendingUndo() {
        val ic = currentInputConnection ?: return
        when (val undo = pendingUndo) {
            is UndoState.DeletedText -> {
                ic.commitText(undo.restoredText, 1)
            }
            is UndoState.AutoRestored -> {
                ic.deleteSurroundingText(undo.committedLenWithSpace, 0)
                ic.commitText(undo.originalComposed + " ", 1)
            }
            is UndoState.GlideCommitted -> {
                ic.deleteSurroundingText(undo.committedLenWithPrefix, 0)
            }
            null -> Unit
        }
        clearUndoAndGlide()
    }

    private fun clearUndoAndGlide() {
        pendingUndo = null
        lastGlideCommittedWord = null
        lastGlideTotalLen = 0
    }

    /**
     * Commits composing text. Returns Pair(restoredWord, originalComposed) ONLY if Auto-Restore
     * modified the word, enabling instant 1-tap Undo.
     */
    private fun commitComposing(allowAutoRestore: Boolean = false): Pair<String, String>? {
        finalizeVoicePartialIfAny()
        var autoRestorePair: Pair<String, String>? = null
        if (composingWord.isNotEmpty()) {
            val composed = composingWord.toString()
            val raw = rawComposingWord.toString()
            val restored = if (allowAutoRestore) {
                VietnameseInputEngine.autoRestoreIfInvalidVietnamese(composed, raw, currentEngineConfig())
                    ?: if (prefs.autoCorrectOnSpace && !isPasswordField) {
                        DictionaryManager.findAutoCorrectCandidate(
                            composed = composed,
                            raw = raw,
                            previousWord = lastCommittedWord,
                            storedLearnedWeights = prefs.getLearnedWordWeights(),
                            dualLanguage = prefs.dualLanguageSuggestions,
                            englishOnly = prefs.inputMode == 2
                        )
                    } else null
            } else null
            val finalWord = restored ?: composed
            val ic = currentInputConnection
            if (ic != null) {
                if (restored != null && restored != composed) {
                    autoRestorePair = restored to composed
                    replaceComposingWithCommittedText(ic, finalWord, composed)
                } else {
                    // CRITICAL: The exact composed text is ALREADY in the editor!
                    // Using finishComposingText() instead of commitText(composed, 1) guarantees
                    // ColorOS Settings Search (COUIEditText) & WebViews NEVER duplicate "Â" -> "ÂÂ"!
                    lastComposingMutationMs = SystemClock.uptimeMillis()
                    ic.finishComposingText()
                    editorHasComposingSpan = false
                }
            }
            val prev = lastCommittedWord
            recordCommittedContext(finalWord)
            DictionaryManager.recordLearnedWordDebounced(finalWord, prev, prefs, isPasswordField || isIncognitoEffective)
            TypingStatsTracker.recordCommittedWord(finalWord, isGlide = false, disabled = isPasswordField || isIncognitoEffective)
        }
        clearComposingState()
        return autoRestorePair
    }

    private fun clearComposingState() {
        composingWord.clear()
        rawComposingWord.clear()
        t9DigitBuffer.clear()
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
        val candidates = DictionaryManager.suggestCandidates(
            composing = current,
            storedLearnedWeights = prefs.getLearnedWordWeights(),
            limit = 5,
            dualLanguage = prefs.dualLanguageSuggestions,
            englishOnly = prefs.inputMode == 2,
            previousWord = lastCommittedWord,
            twoWordsAgo = secondLastCommittedWord,
            storedBigrams = prefs.getLearnedBigrams()
        )

        val unique = LinkedHashSet<String>()
        shortcut?.let { unique.add(it) }
        autoRestored?.let { unique.add(it) }
        candidates.forEach { unique.add(it) }
        unique.add(current)

        val ordered = unique.toList()
        val center = ordered.getOrNull(0) ?: current
        val showRawLeft = !raw.equals(center, true) &&
            raw.length <= 10 &&
            (VietnameseInputEngine.isValidVietnameseStructureSoFar(raw) || autoRestored != null)
        val left = ordered.getOrNull(1) ?: if (showRawLeft) "\"$raw\"" else ""
        val right = ordered.getOrNull(2) ?: ""
        suggestions.showSuggestions(left, center, right)
    }

    private fun showNextWordPredictions() {
        if (isPasswordField || prefs.inputMode == 2 || lastCommittedWord.isEmpty()) {
            if (isIncognitoEffective) suggestions.showIncognitoBanner() else suggestions.hide()
            return
        }
        val preds = DictionaryManager.predictNextWords(lastCommittedWord, prefs.getLearnedBigrams(), secondLastWord = secondLastCommittedWord)
        if (preds.size >= 3) suggestions.showSuggestions(preds[0], preds[1], preds[2])
    }

    private fun readSafeClipboardText(): String? {
        if (isIncognitoEffective) return null
        return try {
            val cm = clipboardManagerRef ?: (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager) ?: return null
            val clipData = cm.primaryClip ?: return null
            if (clipData.itemCount <= 0) return null
            // Respect Android 13+ EXTRA_IS_SENSITIVE (copied passwords) so secrets are never exposed on suggestion bar
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val isSensitive = clipData.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
                if (isSensitive) return null
            }
            clipData.getItemAt(0)?.coerceToText(this)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun onPrimaryClipboardChanged() {
        if (isIncognitoEffective) return
        val text = readSafeClipboardText() ?: return
        clipboardHistory.remove(text)
        clipboardHistory.add(0, text)
        if (clipboardHistory.size > 14) clipboardHistory.removeAt(clipboardHistory.lastIndex)

        val sig = ClipboardSuggestionHelper.computeSignature(text)
        lastSeenClipSignature = sig
        lastSeenClipTimeMs = SystemClock.uptimeMillis()
        // Explicit new copy always re-enables the quick suggestion chip even if same text was copied again
        dismissedClipSignature = null

        if (::suggestions.isInitialized && composingWord.isEmpty() && !isPasswordField && prefs.clipboardSuggestionEnabled) {
            val chip = ClipboardSuggestionHelper.classify(text) ?: return
            suggestions.showSmartClipboardChip(chip.badge, chip.preview, chip.payload, chip.signature)
        }
    }

    private fun checkSmartClipboardSuggestion() {
        if (!::suggestions.isInitialized || composingWord.isNotEmpty() || isIncognitoEffective) return
        if (!prefs.clipboardSuggestionEnabled || isPasswordField) {
            if (suggestions.isShowingSmartPaste) suggestions.hide()
            return
        }
        val clip = readSafeClipboardText()
        if (clip.isNullOrEmpty()) {
            if (suggestions.isShowingSmartPaste) suggestions.hide()
            return
        }

        // Also keep clipboardHistory up-to-date when text was copied before keyboard opened
        if (clipboardHistory.firstOrNull() != clip) {
            clipboardHistory.remove(clip)
            clipboardHistory.add(0, clip)
            if (clipboardHistory.size > 14) clipboardHistory.removeAt(clipboardHistory.lastIndex)
        }

        val chip = ClipboardSuggestionHelper.classify(clip)
        if (chip == null) {
            if (suggestions.isShowingSmartPaste) suggestions.hide()
            return
        }

        val now = SystemClock.uptimeMillis()
        if (chip.signature != lastSeenClipSignature) {
            lastSeenClipSignature = chip.signature
            lastSeenClipTimeMs = now
        }

        // Hide if user already pasted or tapped "✕ Ẩn" on this exact clip, or clip is older than 10 minutes
        val expired = lastSeenClipTimeMs > 0L && (now - lastSeenClipTimeMs) > 600_000L
        if (chip.signature == dismissedClipSignature || expired) {
            if (suggestions.isShowingSmartPaste) suggestions.hide()
            return
        }

        suggestions.showSmartClipboardChip(chip.badge, chip.preview, chip.payload, chip.signature)
    }

    private fun captureClipboard() {
        if (isIncognitoEffective) return
        val text = readSafeClipboardText() ?: return
        clipboardHistory.remove(text)
        clipboardHistory.add(0, text)
        if (clipboardHistory.size > 14) clipboardHistory.removeAt(clipboardHistory.lastIndex)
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

    private fun recordCommittedContext(word: String) {
        val cleaned = word.trim()
        if (cleaned.isNotEmpty()) {
            secondLastCommittedWord = lastCommittedWord
            lastCommittedWord = cleaned
        }
    }

    private fun grabLatestClipboardText(): String {
        if (isIncognitoEffective) return ""
        return readSafeClipboardText() ?: clipboardHistory.firstOrNull().orEmpty()
    }

    private fun copyTextToClipboard(text: String) {
        try {
            val cm = clipboardManagerRef ?: (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            cm.setPrimaryClip(ClipData.newPlainText("ColorOS17 AI", text))
            Toast.makeText(this, "Đã sao chép kết quả AI", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    private fun grabContextTextForTool(): Pair<String, Boolean> {
        val ic = currentInputConnection ?: return "" to false
        commitComposing()
        val selected = ic.getSelectedText(0)?.toString()?.trim()
        if (!selected.isNullOrEmpty()) return selected to true
        val before = ic.getTextBeforeCursor(260, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(140, 0)?.toString().orEmpty()
        val lineBefore = before.substringAfterLast('\n')
        val lineAfter = after.substringBefore('\n')
        return (lineBefore + lineAfter).trim() to false
    }

    private fun replaceContextTextFromTool(newText: String, wasSelected: Boolean, origLen: Int) {
        val ic = currentInputConnection ?: return
        if (wasSelected) {
            ic.commitText(newText, 1)
            return
        }
        val before = ic.getTextBeforeCursor(260, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(140, 0)?.toString().orEmpty()
        val lineBefore = before.substringAfterLast('\n')
        val lineAfter = after.substringBefore('\n')
        val delBefore = lineBefore.length.coerceAtMost(before.length)
        val delAfter = lineAfter.length.coerceAtMost(after.length)
        ic.beginBatchEdit()
        try {
            if (delBefore > 0 || delAfter > 0) {
                ic.deleteSurroundingText(delBefore, delAfter)
            } else if (origLen > 0) {
                ic.deleteSurroundingText(origLen.coerceAtMost(before.length), 0)
            }
            ic.commitText(newText, 1)
        } finally {
            ic.endBatchEdit()
        }
    }

    private fun dpToPx(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics).toInt()
}
