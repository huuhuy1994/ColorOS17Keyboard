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
import java.text.BreakIterator
import java.util.function.Consumer
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17ime.core.ai.SmartRewriteEngine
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
import com.example.coloros17ime.core.voice.SpokenPunctuation
import com.example.coloros17ime.core.voice.VoiceInputController
import com.example.coloros17ime.ui.keyboard.EmojiSearchController
import com.example.coloros17ime.ui.keyboard.FieldKind
import com.example.coloros17ime.ui.keyboard.KeyboardMetrics
import com.example.coloros17ime.ui.keyboard.KeyboardMode
import com.example.coloros17ime.ui.keyboard.KeyboardViewState
import com.example.coloros17ime.ui.keyboard.LiquidGlassKeyboardView
import com.example.coloros17ime.ui.keyboard.OverlayPanelController
import com.example.coloros17ime.ui.keyboard.SuggestionStripController
import com.example.coloros17ime.ui.keyboard.ToolbarController
import com.example.coloros17ime.ui.settings.SettingsActivity
import com.example.coloros17ime.ui.theme.FrostedGlassDrawable
import com.example.coloros17ime.ui.theme.LiquidGlassBackdropDrawable
import com.example.coloros17ime.ui.theme.LiquidScene
import com.example.coloros17ime.ui.theme.GlassPalette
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
    private lateinit var emojiSearch: EmojiSearchController
    private lateinit var stripRow: View
    private lateinit var emojiSearchRow: View
    private lateinit var suggestionRow: View
    private var appliedBackdrop: List<Any>? = null

    private var metrics: KeyboardMetrics? = null
    private var palette: GlassPalette? = null

    private var keyboardMode: KeyboardMode = KeyboardMode.QWERTY
    private var isShifted = false
    private var isCapsLock = false
    private var isShiftHeld = false
    private var isPasswordField = false
    private var isEditorIncognito = false
    private var fieldKind = FieldKind.TEXT
    /** Editor without text support of its own (terminals, some games): it only understands key events. */
    private var isRawKeyField = false
    private var editorInputType = 0
    private var currentImeAction = EditorInfo.IME_ACTION_NONE
    private var customActionId = 0
    /** A suggestion was just inserted with a trailing space; punctuation typed next takes its place. */
    private var suggestionSpacePending = false
    /** Where the space-bar trackpad has moved the cursor, ahead of the editor's own reports. */
    private var trackpadPosition = -1
    private var trackpadLastMs = 0L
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
    /** This editor was caught dropping the composing span; never rely on the span in it again. */
    private var editorDropsSpans: Boolean = false
    private var activeVoicePartial: String = ""
    private var voiceNeedsLeadingSpace: Boolean = false

    private val composingWord = StringBuilder()
    private val rawComposingWord = StringBuilder()
    private val wordHistoryStack = ArrayDeque<String>()
    private val t9DigitBuffer = StringBuilder()
    private val clipboardHistory = ArrayList<String>(14)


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

    /** The user tapped elsewhere right after a letter: let go of the word that was being typed. */
    private val verifyComposingRunnable = Runnable {
        val ic = currentInputConnection
        if (ic != null && composingWord.isNotEmpty() && SystemClock.uptimeMillis() - lastComposingMutationMs >= 200L) {
            val before = ic.getTextBeforeCursor(composingWord.length, 0)?.toString()
            if (before != null && before != composingWord.toString()) {
                ic.finishComposingText()
                editorHasComposingSpan = false
                clearComposingState()
                if (::suggestions.isInitialized && suggestions.isShowingWords) suggestions.hide()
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
        // Learned words, statistics and recent emoji are saved while typing; redrawing for them caused hitches
        if (!KeyboardPrefs.affectsAppearance(key)) return@OnSharedPreferenceChangeListener
        uiHandler.removeCallbacks(refreshUiRunnable)
        uiHandler.post(refreshUiRunnable)
    }

    override fun onCreate() {
        super.onCreate()
        // Không thay bản mới trong lúc đang gõ
        com.example.coloros17ime.core.update.AutoUpdate.setGate { isInputViewShown }
        com.example.coloros17ime.core.update.AutoUpdate.start(this)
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
        uiHandler.removeCallbacksAndMessages(null)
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

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (::keyboardView.isInitialized) keyboardView.cancelAllTouches()
        super.onConfigurationChanged(newConfig)
        // The framework may keep the old view after a rotation; its sizes must follow the new window
        uiHandler.removeCallbacks(refreshUiRunnable)
        uiHandler.post(refreshUiRunnable)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.keyboard_view, null) as FrameLayout
        rootView = root
        appliedBackdrop = null
        glassBackdropView = root.findViewById(R.id.glass_backdrop_view)
        keyboardContent = root.findViewById(R.id.keyboard_content)
        keysWrapper = root.findViewById(R.id.keys_wrapper)
        bottomNavSpacer = root.findViewById(R.id.bottom_nav_spacer)
        keyboardView = root.findViewById(R.id.liquid_glass_keyboard_view)
        keyboardView.callback = this
        keyboardView.popupHost = root
        stripRow = root.findViewById(R.id.toolbar_row)
        emojiSearchRow = root.findViewById(R.id.emoji_search_row)
        suggestionRow = root.findViewById(R.id.suggestion_row)

        GlassThemeEngine.initImeWindowForBlur(window?.window)
        installBottomNavInsetGuards(root)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post { applyWindowFrostedBlurNow(force = true) }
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
            onCopyText = { text -> copyTextToClipboard(text) },
            onSearchEmoji = { emojiSearch.open() },
            onStopVoice = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                finalizeVoicePartialIfAny()
                voiceController.stopListening()
            },
            onDeleteLastSentence = { deleteLastSentence() },
            onOpenGlassSettings = {
                startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(SettingsActivity.EXTRA_OPEN_GLASS, true))
            },
            onPanelChanged = { panel ->
                if (::toolbar.isInitialized) toolbar.setActive(panel)
                val open = panel != OverlayPanelController.ActivePanel.NONE
                val own = (metrics?.suggestionRowDp ?: 0f) > 0f
                suggestionRow.visibility = if (own && !open && !emojiSearch.isOpen) View.VISIBLE else View.GONE
                if (panel == OverlayPanelController.ActivePanel.NONE && ::voiceController.isInitialized && voiceController.isListening) {
                    finalizeVoicePartialIfAny()
                    voiceController.stopListening()
                }
                if (own && open) dpToPx(metrics!!.suggestionRowDp) else 0
            }
        )

        emojiSearch = EmojiSearchController(
            context = this,
            rootView = root,
            prefs = prefs,
            engineConfig = { currentEngineConfig() },
            onPick = { emoji ->
                onHaptic(HapticFeedbackEngine.Intensity.LETTER)
                if (!isIncognitoEffective) prefs.recordRecentEmoji(emoji)
                currentInputConnection?.commitText(emoji, 1)
            },
            onOpenChanged = { open ->
                // The search needs letters, even when the user normally types on the T9 pad
                keyboardMode = if (open) KeyboardMode.QWERTY else baseKeyboardMode(fieldKind)
                isShifted = false
                refreshKeys()
                if (!open) updateAutoCapitalization()
            }
        )

        toolbar = ToolbarController(
            context = this,
            rootView = root,
            prefs = prefs,
            onToggleLanguage = {
                switchInputMode(if (prefs.inputMode == 2) prefs.vietnameseMethod else 2)
            },
            onCycleTypingMethod = {
                val next = if (prefs.inputMode == 2) prefs.vietnameseMethod else 1 - prefs.vietnameseMethod
                prefs.vietnameseMethod = next
                switchInputMode(next)
                Toast.makeText(this, if (next == 1) "Tiếng Việt kiểu VNI" else "Tiếng Việt kiểu Telex", Toast.LENGTH_SHORT).show()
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
                if (isLandscape) {
                    prefs.landscapeSplit = !prefs.landscapeSplit
                } else {
                    prefs.layoutMode = (prefs.layoutMode + 1) % 6
                }
                if (keyboardMode == KeyboardMode.QWERTY || keyboardMode == KeyboardMode.T9) {
                    keyboardMode = baseKeyboardMode(fieldKind)
                }
                refreshAllUi()
            },
            onToggleGlass = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                voiceController.stopListening()
                overlayPanel.toggleGlass()
            },
            onToggleIncognito = {
                onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
                prefs.incognitoMode = !prefs.incognitoMode
                refreshAllUi()
                showIdleStrip()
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
                emojiSearch.close()
                keyboardView.cancelAllTouches()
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
                    suggestionSpacePending = true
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
            },
            onSentenceFix = { fixed -> applySentenceFix(fixed) },
            onSentenceFixDismiss = {
                onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
                sentenceFixMuted = true
                showNextWordPredictions()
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

    private val isLandscape: Boolean
        get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun baseKeyboardMode(kind: FieldKind): KeyboardMode = when {
        kind == FieldKind.NUMBER || kind == FieldKind.PHONE || kind == FieldKind.DATE_TIME -> KeyboardMode.NUMPAD
        prefs.layoutMode == 5 && !isLandscape -> KeyboardMode.T9
        else -> KeyboardMode.QWERTY
    }

    private fun switchInputMode(mode: Int) {
        onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
        voiceController.stopListening()
        commitComposing()
        prefs.inputMode = mode
        if (mode != 2) prefs.vietnameseMethod = mode
        if (prefs.perAppLanguage) prefs.setAppInputMode(currentAppPackage, mode)
        refreshAllUi()
    }

    private fun computeMetrics(): KeyboardMetrics {
        val density = resources.displayMetrics.density
        return KeyboardMetrics.compute(
            windowHeightDp = getWindowHeightPx() / density,
            isLandscape = isLandscape,
            preferredKeyHeightDp = prefs.keyHeightDp,
            preferredBottomSpacerDp = prefs.bottomSpacerDp,
            // VNI types its accents with digits, so it always needs them within reach
            wantNumberRow = prefs.showNumberRow || prefs.inputMode == 1,
            wantNumberRowLandscape = prefs.landscapeNumberRow || prefs.inputMode == 1,
            wantQuickRow = prefs.showQuickActionRow && !isPasswordField,
            landscapeSharePct = prefs.landscapeHeightPct,
            navigationBarDp = navigationButtonsPx() / density,
            oneSlab = prefs.keyStyle == 0,
            twoRows = prefs.separateSuggestionRow && !isPasswordField && fieldKind in TEXT_FIELDS
        )
    }

    /** Height of a real button bar at the bottom; 0 with gesture navigation. */
    private fun navigationButtonsPx(): Int = try {
        ViewCompat.getRootWindowInsets(rootView)
            ?.getInsets(WindowInsetsCompat.Type.tappableElement())?.bottom ?: 0
    } catch (_: Throwable) {
        0
    }

    private fun setHeight(view: View, heightPx: Int) {
        val lp = view.layoutParams ?: return
        if (lp.height != heightPx) {
            lp.height = heightPx
            view.layoutParams = lp
        }
    }

    private fun applyBottomSafeSpacer() {
        if (!::bottomNavSpacer.isInitialized) return
        setHeight(bottomNavSpacer, dpToPx(computeMetrics().bottomSpacerDp))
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
            editorDropsSpans = false
        } else if (candidatesStart == -1 && candidatesEnd == -1 &&
            (elapsedSinceEdit >= 120L || (editorHasComposingSpan && composingWord.isNotEmpty() && isCurrentCursor(newSelEnd)))
        ) {
            if (composingWord.isNotEmpty() && editorHasComposingSpan) editorDropsSpans = true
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

        // A report this soon may describe an earlier keystroke. Look again once the editor has settled.
        if (elapsedSinceEdit < 160L) {
            uiHandler.removeCallbacks(verifyComposingRunnable)
            uiHandler.postDelayed(verifyComposingRunnable, 220L)
            return
        }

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
            showIdleStrip()
        }
    }

    /**
     * Tells a late report about an earlier edit from a current one. Some ColorOS search fields drop the
     * composing span the moment text is set; missing that doubled the letters when typing fast.
     */
    private fun isCurrentCursor(reportedEnd: Int): Boolean = try {
        val text = currentInputConnection?.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        text != null && text.startOffset + text.selectionEnd == reportedEnd
    } catch (_: Throwable) {
        false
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
        suggestionSpacePending = false
        trackpadPosition = -1
        isShiftHeld = false
        editorDropsSpans = false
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

        editorInputType = inputType
        // The variation bits mean different things per class: 0x10 is "URI" for text but "PIN" for numbers
        isPasswordField = when (inputClass) {
            InputType.TYPE_CLASS_TEXT -> variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
        fieldKind = when (inputClass) {
            InputType.TYPE_CLASS_NUMBER -> FieldKind.NUMBER
            InputType.TYPE_CLASS_PHONE -> FieldKind.PHONE
            InputType.TYPE_CLASS_DATETIME -> FieldKind.DATE_TIME
            InputType.TYPE_CLASS_TEXT -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> FieldKind.EMAIL
                InputType.TYPE_TEXT_VARIATION_URI -> FieldKind.URL
                else -> FieldKind.TEXT
            }
            else -> FieldKind.TEXT
        }
        isRawKeyField = inputType == InputType.TYPE_NULL

        val imeOptions = info?.imeOptions ?: 0
        isEditorIncognito = (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        // A chat box may declare "Send" and still want Enter to start a new line. Ignoring that flag
        // made Enter send half-written messages.
        currentImeAction = if ((imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            EditorInfo.IME_ACTION_NONE
        } else {
            imeOptions and EditorInfo.IME_MASK_ACTION
        }
        customActionId = if (info?.actionLabel != null && (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) info.actionId else 0

        if (::emojiSearch.isInitialized) emojiSearch.close()
        keyboardMode = baseKeyboardMode(fieldKind)

        if (::rootView.isInitialized) {
            refreshAllUi()
            // Suggestions and Undo belong to the previous field
            suggestions.hide()
            if (isIncognitoEffective) {
                suggestions.showIncognitoBanner()
            } else {
                checkSmartClipboardSuggestion()
            }
            updateAutoCapitalization()
            if (!suggestions.isShowingSmartPaste) showIdleStrip()
        }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (::rootView.isInitialized && !isIncognitoEffective && composingWord.isEmpty()) {
            checkSmartClipboardSuggestion()
            if (!suggestions.isShowingSmartPaste) showIdleStrip()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        finalizeVoicePartialIfAny()
        voiceController.stopListening()
        if (::keyboardView.isInitialized) keyboardView.cancelAllTouches()
        if (::overlayPanel.isInitialized) overlayPanel.close()
        if (::emojiSearch.isInitialized) emojiSearch.close()
        commitComposing()
        DictionaryManager.flushLearnedWords(prefs)
        TypingStatsTracker.flushToPrefs(prefs)
    }

    private fun applyWindowFrostedBlurNow(force: Boolean = false) {
        if (!::rootView.isInitialized) return
        val wallpaper = WallpaperFrostManager.loadWallpaper(this)
        val prevHw = prefs.lastImeHwBlurActive
        val provisionalPalette = GlassThemeEngine.buildPalette(
            context = this,
            prefs = prefs,
            incognitoActive = isIncognitoEffective,
            hasWallpaper = wallpaper != null,
            hardwareBlurActive = prevHw,
            isLandscape = isLandscape
        )
        val topCorner = dpToPx(26f).toFloat()
        val hwActive = GlassThemeEngine.configureFrostedImeWindow(
            context = this,
            window = window?.window,
            keyboardRoot = rootView,
            palette = provisionalPalette,
            topCornerPx = topCorner,
            blurStrength = prefs.glassBlurRadius,
            force = force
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
        val isFloating = prefs.layoutMode == 4 && !isLandscape
        val botCorner = if (isFloating) topCorner else 0f
        val blurStrength = prefs.glassBlurRadius

        val provisionalPalette = GlassThemeEngine.buildPalette(
            context = this,
            prefs = prefs,
            incognitoActive = isIncognitoEffective,
            hasWallpaper = wallpaper != null,
            hardwareBlurActive = prefs.lastImeHwBlurActive,
            isLandscape = isLandscape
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
            hardwareBlurActive = hwActive,
            isLandscape = isLandscape
        )
        this.palette = palette
        val m = computeMetrics()
        metrics = m
        rootView.post { applyWindowFrostedBlurNow() }

        // Layer 0: Translucent Liquid Glass refraction + frosted scatter + optional user wallpaper
        // Kính phía trên bẻ cong chính lớp nền này, nên chỉ dựng lại khi màu, ảnh hoặc độ nhòe đổi
        val backdropKey = listOf(palette, blurStrength, prefs.wallpaperRevision, prefs.glassPreset, isFloating)
        if (backdropKey != appliedBackdrop) {
            appliedBackdrop = backdropKey
            val backdrop = LiquidGlassBackdropDrawable(
                palette = palette,
                wallpaperBitmap = wallpaper,
                blurStrength = blurStrength,
                // Lúc máy tắt làm mờ, nền đặc chỉ có quầng sáng nhẹ để không đổi hẳn màu so với lúc kính trong
                ribbons = null
            )
            if (palette.clear) {
                LiquidScene.detach(glassBackdropView)
                glassBackdropView.background = backdrop
            } else LiquidScene.attach(glassBackdropView, backdrop)
            GlassThemeEngine.applyGpuGlassBlurToBackdrop(
                backdropView = glassBackdropView,
                cornerRadiusPx = topCorner,
                roundAllCorners = isFloating,
                // Dải sáng phải sắc nét thì nhìn qua kính mới thấy cong; chỉ làm nhòe ảnh nền của người dùng
                blurRadiusPx = if (wallpaper != null) blurStrength else 0
            )
            glassBackdropView.invalidate()
        }

        // Layer 1: Crisp unblurred frost micro-grain + sheen + luminous top specular bevel rim
        keyboardContent.background = FrostedGlassDrawable(
            palette = palette,
            topCornerRadiusPx = topCorner,
            bottomCornerRadiusPx = botCorner,
            density = resources.displayMetrics.density,
            blurStrength = blurStrength
        )
        keyboardContent.invalidate()

        toolbar.updateLabels(isLandscape)
        toolbar.applyTheme(palette, m.showQuickRow, isIncognitoEffective)
        suggestions.applyTheme(palette, OverlayPanelController.fillNorm(prefs), resources.displayMetrics.density)
        suggestions.setWide(getWindowWidthPx() / resources.displayMetrics.density >= 640f)
        overlayPanel.applyTheme(palette, isIncognitoEffective)
        emojiSearch.applyTheme(palette)

        val padH = dpToPx(5f)
        keyboardContent.setPadding(padH, dpToPx(m.topPaddingDp), padH, dpToPx(m.bottomPaddingDp))
        setHeight(stripRow, dpToPx(m.stripHeightDp))
        setHeight(emojiSearchRow, dpToPx(m.stripHeightDp))
        suggestions.setSeparateRow(m.suggestionRowDp > 0f)
        if (m.suggestionRowDp > 0f) setHeight(suggestionRow, dpToPx(m.suggestionRowDp))
        suggestionRow.visibility = if (m.suggestionRowDp > 0f && overlayPanel.activePanel == OverlayPanelController.ActivePanel.NONE && !emojiSearch.isOpen) View.VISIBLE else View.GONE
        setHeight(bottomNavSpacer, dpToPx(m.bottomSpacerDp))
        applyLayoutGeometry()
        refreshKeys()
    }

    /** Redraws only the keys. Enough after ?123, a language switch or a new Enter action. */
    private fun refreshKeys() {
        val p = palette ?: return
        val m = metrics ?: return
        keyboardView.updateShiftState(isShifted, isCapsLock)
        keyboardView.configure(
            KeyboardViewState(
                palette = p,
                metrics = m,
                mode = keyboardMode,
                field = if (emojiSearch.isOpen) FieldKind.TEXT else fieldKind,
                showSubHints = prefs.showSubHints,
                flickUpSubHintEnabled = prefs.flickUpSubHintEnabled,
                glideTypingEnabled = prefs.glideTypingEnabled,
                isSplit = if (isLandscape) prefs.landscapeSplit else prefs.layoutMode == 3,
                showKeyPreview = prefs.showKeyPreview,
                isPasswordField = isPasswordField,
                spaceLabel = spaceBarLabel(),
                imeAction = if (emojiSearch.isOpen) EditorInfo.IME_ACTION_DONE else currentImeAction,
                keyCornerDp = prefs.keyCornerDp,
                keyFontSp = prefs.keyFontSp,
                keyFontStyle = prefs.keyFontStyle,
                longPressDelayMs = prefs.longPressDelayMs,
                keyStyle = prefs.keyStyle,
                fillNorm = OverlayPanelController.fillNorm(prefs)
            )
        )
    }

    private fun spaceBarLabel(): String {
        val language = when (prefs.inputMode) {
            0 -> "Tiếng Việt · Telex"
            1 -> "Tiếng Việt · VNI"
            else -> "English"
        }
        return if (isIncognitoEffective) "Ẩn danh · $language" else language
    }

    private fun applyLayoutGeometry() {
        val screenWidth = getWindowWidthPx()
        val lp = (keysWrapper.layoutParams as? LinearLayout.LayoutParams) ?: return
        rootView.translationX = 0f
        when (if (isLandscape) 0 else prefs.layoutMode) {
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

    private fun getWindowHeightPx(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.currentWindowMetrics.bounds.height()
        } else {
            resources.displayMetrics.heightPixels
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
        if (!listening && ::overlayPanel.isInitialized) overlayPanel.hideVoice()
        if (::suggestions.isInitialized) {
            if (listening && statusText.isNotEmpty()) {
                overlayPanel.showVoice(statusText)
            } else if (!listening && composingWord.isEmpty()) {
                showIdleStrip()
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
        val spoken = SpokenPunctuation.apply(finalText)
        val textToCommit = (if (voiceNeedsLeadingSpace && spoken.first() !in ",.;:?!…\n") " " else "") + spoken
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

    override fun onVoiceLevel(rms: Float) { if (::overlayPanel.isInitialized) overlayPanel.voiceLevel(rms) }

    /** Xóa câu vừa nói hoặc vừa gõ, giữ lại phần trước đó. */
    private fun deleteLastSentence() {
        onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
        finalizeVoicePartialIfAny()
        commitComposing()
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(600, 0)?.toString().orEmpty()
        val body = before.trimEnd()
        if (body.isEmpty()) return
        val cut = body.dropLast(1).indexOfLast { it == '.' || it == '!' || it == '?' || it == '\n' || it == '…' } + 1
        val erased = before.substring(cut)
        ic.deleteSurroundingText(erased.length, 0)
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
        if (!emojiSearch.isOpen) commitComposing()
        val includeEn = prefs.dualLanguageSuggestions || prefs.inputMode == 2
        val candidates = GlideTypingDecoder.decode(
            visitedKeys = visitedKeys,
            pathPoints = pathPoints,
            keyCenters = keyCenters,
            candidatesPlainToWord = DictionaryManager.getGlideCandidateSnapshot(includeEnglish = includeEn),
            keyUnitWidth = keyUnitWidth,
            limit = 3,
            frequencyOf = DictionaryManager::wordFrequency,
            contextWords = DictionaryManager.contextWordsAfter(lastCommittedWord, prefs.getLearnedBigrams())
        ).map { VietnameseInputEngine.applyToneStyle(it, prefs.newStyleTone) }.distinct()
        if (candidates.isEmpty()) return
        if (emojiSearch.isOpen) {
            emojiSearch.appendWord(candidates.first())
            return
        }

        val topRaw = candidates.first()
        val topWord = if (isShifted || isCapsLock) {
            if (isCapsLock) topRaw.uppercase() else topRaw.replaceFirstChar { it.uppercase() }
        } else topRaw

        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val prefix = if (before.isNotEmpty() && !before.last().isWhitespace() && before.last() !in OPENING_CHARS) " " else ""
        val inserted = prefix + topWord
        ic.commitText(inserted, 1)

        val prev = lastCommittedWord
        recordCommittedContext(topWord)
        suggestionSpacePending = false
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

    override fun onSpaceTrackpadStep(steps: Int) {
        if (emojiSearch.isOpen) return
        clearUndoAndGlide()
        commitComposing()
        moveCursorBy(steps)
    }

    /**
     * Moves the cursor by whole visible characters (an emoji or a letter with accents is one step).
     * Arrow keys are only a fallback: at the ends of the text they move the focus out of the field.
     */
    private fun moveCursorBy(steps: Int) {
        val ic = currentInputConnection ?: return
        if (steps == 0) return
        val now = SystemClock.uptimeMillis()
        val count = kotlin.math.abs(steps)
        val nearby = (if (steps < 0) ic.getTextBeforeCursor(count * 12, 0) else ic.getTextAfterCursor(count * 12, 0))?.toString()
        if (nearby != null && nearby.isEmpty()) return

        // The editor reports positions late; while dragging, trust our own count instead
        val known = if (trackpadPosition >= 0 && now - trackpadLastMs < 700L) {
            trackpadPosition
        } else if (currentSelStart >= 0 && currentSelEnd >= 0) {
            if (steps < 0) minOf(currentSelStart, currentSelEnd) else maxOf(currentSelStart, currentSelEnd)
        } else -1

        if (known < 0 || nearby == null) {
            val key = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            repeat(if (nearby != null) minOf(count, nearby.length) else count) { sendDownUpKeyEvents(key) }
            return
        }
        val target = known + if (steps < 0) -charsInGraphemes(nearby, count, fromEnd = true) else charsInGraphemes(nearby, count, fromEnd = false)
        trackpadPosition = target.coerceAtLeast(0)
        trackpadLastMs = now
        ic.setSelection(trackpadPosition, trackpadPosition)
        currentSelStart = trackpadPosition
        currentSelEnd = trackpadPosition
    }

    /** Length in chars of [count] visible characters at one end of [text]. */
    private fun charsInGraphemes(text: String, count: Int, fromEnd: Boolean): Int {
        val boundary = BreakIterator.getCharacterInstance()
        boundary.setText(text)
        if (fromEnd) {
            var pos = boundary.last()
            repeat(count) {
                val previous = boundary.previous()
                if (previous == BreakIterator.DONE) return text.length
                pos = previous
            }
            return text.length - pos
        }
        var pos = boundary.first()
        repeat(count) {
            val next = boundary.next()
            if (next == BreakIterator.DONE) return text.length
            pos = next
        }
        return pos
    }

    override fun onSpaceLongPress() {
        try {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        } catch (_: Throwable) {
        }
    }

    override fun onShiftHold(active: Boolean) {
        isShiftHeld = active
        isShifted = active || isCapsLock
        keyboardView.updateShiftState(isShifted, isCapsLock)
    }

    /** One-shot Shift ends after one letter, unless Shift is still being held down. */
    private fun consumeOneShotShift() {
        if (isShifted && !isCapsLock && !isShiftHeld && !isAllCapsField) {
            isShifted = false
            keyboardView.updateShiftState(false, false)
        }
    }

    private val isAllCapsField: Boolean
        get() = prefs.autoCap && (editorInputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0 &&
            (editorInputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT

    override fun onBackspaceSwipeDelete(wholeWord: Boolean) {
        if (emojiSearch.handleKey("DEL")) return
        if (wholeWord) deleteWholeWord() else deleteOneUnit()
    }

    override fun onBackspaceRepeatDelete(repeatCount: Int) {
        if (emojiSearch.handleKey("DEL")) return
        if (repeatCount > LiquidGlassKeyboardView.WORD_DELETE_AFTER) deleteWholeWord() else deleteOneUnit()
    }

    override fun onFlickUpSubHint(text: String) {
        if (emojiSearch.isOpen) return
        clearUndoAndGlide()
        commitComposing()
        takeBackSuggestionSpace(text.firstOrNull())
        currentInputConnection?.commitText(text, 1)
        TypingStatsTracker.recordKeystroke(isPasswordField || isIncognitoEffective)
        if (text == "=") checkInlineCalculator()
        consumeOneShotShift()
    }

    override fun onLongPressVariantSelected(text: String) {
        if (emojiSearch.isOpen) return
        clearUndoAndGlide()
        val ic = currentInputConnection
        val continuesWord = text.length == 1 && (text[0].isLetter() || (text == "'" && prefs.inputMode == 2 && composingWord.isNotEmpty()))
        if (text.length == 1 && text[0].isDigit() && prefs.inputMode == 1 && composingWord.isNotEmpty()) {
            // VNI: a digit is a tone key wherever it is typed from
            handleCharacterKey(text)
            return
        }
        if (ic != null && continuesWord && usesComposing) {
            // "ti" + long press "ế" + "ng" is one word, so it keeps its suggestions and later tone keys
            appendToComposing(ic, composingWord.toString() + text, text[0])
        } else {
            commitComposing()
            takeBackSuggestionSpace(text.firstOrNull())
            ic?.commitText(text, 1)
            if (text == "=") checkInlineCalculator()
            if (text in setOf(".", "!", "?")) updateAutoCapitalization()
        }
        consumeOneShotShift()
    }

    override fun onKeyTap(code: String) {
        if (emojiSearch.isOpen && code != "SHIFT" && !code.startsWith("SYM") && code != "ABC") {
            if (emojiSearch.handleKey(code)) consumeOneShotShift()
            return
        }
        trackpadPosition = -1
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

                val now = SystemClock.uptimeMillis()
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
                commitComposing(allowAutoRestore = true)
                keyboardMode = KeyboardMode.SYMBOLS
                refreshKeys()
            }
            "SYM2" -> {
                clearUndoAndGlide()
                commitComposing()
                keyboardMode = KeyboardMode.SYMBOLS_EXTRA
                refreshKeys()
            }
            "ABC" -> {
                clearUndoAndGlide()
                commitComposing()
                // ABC on the T9 pad leaves T9; ABC on the symbol pages goes back to whichever pad was in use
                if (keyboardMode == KeyboardMode.T9) prefs.layoutMode = 0
                keyboardMode = if (keyboardMode == KeyboardMode.NUMPAD || emojiSearch.isOpen) {
                    KeyboardMode.QWERTY
                } else {
                    baseKeyboardMode(FieldKind.TEXT)
                }
                refreshAllUi()
                updateAutoCapitalization()
            }
            "DEL" -> deleteOneUnit()
            "SPACE" -> {
                val now = SystemClock.uptimeMillis()
                val restoredOriginal = if (!expandShortcutIfMatched()) {
                    commitComposing(allowAutoRestore = true)
                } else null

                val beforeSpace = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
                if (suggestionSpacePending && beforeSpace.endsWith(" ")) {
                    // The suggestion already added this space
                    suggestionSpacePending = false
                } else if (prefs.doubleSpacePeriod && now - lastSpaceTapTime < 350L && keyboardMode == KeyboardMode.QWERTY &&
                    fieldKind == FieldKind.TEXT && !isPasswordField &&
                    beforeSpace.length == 2 && beforeSpace[1] == ' ' && beforeSpace[0].isLetterOrDigit()
                ) {
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(". ", 1)
                    ic.endBatchEdit()
                } else {
                    ic.commitText(" ", 1)
                }
                lastSpaceTapTime = now

                if (prefs.autoSwitchAbcOnSpace &&
                    (keyboardMode == KeyboardMode.SYMBOLS || keyboardMode == KeyboardMode.SYMBOLS_EXTRA)
                ) {
                    keyboardMode = baseKeyboardMode(FieldKind.TEXT)
                    refreshKeys()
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
                    keyboardMode = baseKeyboardMode(FieldKind.TEXT)
                    refreshKeys()
                }
                if (isRawKeyField) {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                } else if (customActionId != 0) {
                    ic.performEditorAction(customActionId)
                } else if (currentImeAction != EditorInfo.IME_ACTION_NONE &&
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
        val followsGlide = lastGlideCommittedWord != null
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
            suggestionSpacePending = false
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
        takeBackSuggestionSpace(rawChar)
        // A letter tapped right after a glided word starts a new word
        if (followsGlide && rawChar.isLetter() && usesComposing &&
            ic.getTextBeforeCursor(1, 0)?.lastOrNull()?.isLetterOrDigit() == true
        ) {
            ic.commitText(" ", 1)
        }

        val isViMode = prefs.inputMode == 0 || prefs.inputMode == 1
        val engineMode = if (prefs.inputMode == 1) VietnameseInputEngine.Mode.VNI else VietnameseInputEngine.Mode.TELEX
        val canComposeVi = isViMode && keyboardMode == KeyboardMode.QWERTY && usesComposing &&
            (rawChar.isLetter() ||
                (engineMode == VietnameseInputEngine.Mode.VNI && rawChar in '0'..'9' && composingWord.isNotEmpty()) ||
                (engineMode == VietnameseInputEngine.Mode.TELEX && prefs.telexExtended && rawChar in setOf('[', ']', '{', '}')))

        if (canComposeVi) {
            syncComposingWithEditorIfStale(ic)
            val updated = VietnameseInputEngine.processWord(
                currentWord = composingWord.toString(),
                inputChar = rawChar,
                config = currentEngineConfig()
            )
            appendToComposing(ic, updated, rawChar)
        } else if (prefs.inputMode == 2 && keyboardMode == KeyboardMode.QWERTY && usesComposing &&
            (rawChar.isLetter() || (rawChar == '\'' && composingWord.isNotEmpty()))
        ) {
            // English QWERTY composing for live suggestions & fuzzy correction
            syncComposingWithEditorIfStale(ic)
            appendToComposing(ic, composingWord.toString() + rawChar, rawChar)
        } else if (usesComposing && rawChar in SHORTCUT_CHARS && composingWord.all { it in SHORTCUT_CHARS }) {
            // Shortcuts may start with a symbol ("@@"); inside a word the symbol simply ends the word
            syncComposingWithEditorIfStale(ic)
            appendToComposing(ic, composingWord.toString() + rawChar, rawChar)
        } else {
            commitComposing(allowAutoRestore = true)
            if (suggestions.isShowingWords) suggestions.hide()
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

        consumeOneShotShift()
    }

    /** Fields where words are built up before they are committed. */
    private val usesComposing: Boolean
        get() = !isPasswordField && !isRawKeyField && fieldKind != FieldKind.EMAIL

    private fun appendToComposing(ic: InputConnection, updated: String, typed: Char) {
        val prevComp = composingWord.toString()
        wordHistoryStack.addLast(prevComp)
        rawComposingWord.append(typed)
        composingWord.clear()
        composingWord.append(updated)
        applyComposingText(ic, updated, previousComposing = prevComp, finishOrphanFirst = prevComp.isEmpty())
        updateDynamicHitbox()
        updateSuggestionBar()
    }

    /** "word " + "," -> "word,": punctuation takes the place of the space a suggestion added. */
    private fun takeBackSuggestionSpace(next: Char?) {
        if (!suggestionSpacePending) return
        suggestionSpacePending = false
        if (next == null || next !in CLOSING_PUNCTUATION) return
        val ic = currentInputConnection ?: return
        if (ic.getTextBeforeCursor(1, 0)?.toString() == " ") ic.deleteSurroundingText(1, 0)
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
            editorHasComposingSpan = text.isNotEmpty() && !editorDropsSpans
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
            editorHasComposingSpan = false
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
            "CURSOR_LEFT" -> { commitComposing(); moveCursorBy(-1) }
            "CURSOR_RIGHT" -> { commitComposing(); moveCursorBy(1) }
            "CMD_SELECT_ALL" -> { commitComposing(); ic.performContextMenuAction(android.R.id.selectAll) }
            "CMD_COPY" -> { commitComposing(); ic.performContextMenuAction(android.R.id.copy) }
            else -> if (action.startsWith("SYM:")) {
                commitComposing()
                val sym = action.removePrefix("SYM:")
                takeBackSuggestionSpace(sym.firstOrNull())
                ic.commitText(sym, 1)
                if (sym == "=") checkInlineCalculator()
            }
        }
    }

    private fun handleTextEditCommand(cmd: String, selecting: Boolean) {
        val ic = currentInputConnection ?: return
        trackpadPosition = -1
        clearUndoAndGlide()
        onHaptic(HapticFeedbackEngine.Intensity.SPECIAL)
        onKeySound(GlassSoundEngine.ToneType.SPECIAL)
        val meta = if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        // An arrow key pressed at the very start or end of the text would jump to another field
        val atStart = ic.getTextBeforeCursor(1, 0)?.isEmpty() == true
        val atEnd = ic.getTextAfterCursor(1, 0)?.isEmpty() == true
        when (cmd) {
            "LEFT" -> if (selecting) { if (!atStart) sendKeyWithMeta(KeyEvent.KEYCODE_DPAD_LEFT, meta) } else moveCursorBy(-1)
            "RIGHT" -> if (selecting) { if (!atEnd) sendKeyWithMeta(KeyEvent.KEYCODE_DPAD_RIGHT, meta) } else moveCursorBy(1)
            "UP" -> if (!atStart) sendKeyWithMeta(KeyEvent.KEYCODE_DPAD_UP, meta)
            "DOWN" -> if (!atEnd) sendKeyWithMeta(KeyEvent.KEYCODE_DPAD_DOWN, meta)
            "UNDO" -> {
                commitComposing()
                if (!ic.performContextMenuAction(android.R.id.undo)) {
                    sendKeyWithMeta(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
                }
            }
            "REDO" -> {
                commitComposing()
                if (!ic.performContextMenuAction(android.R.id.redo)) {
                    sendKeyWithMeta(
                        KeyEvent.KEYCODE_Z,
                        KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
                    )
                }
            }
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
        val now = SystemClock.uptimeMillis()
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
        trackpadPosition = -1
        suggestionSpacePending = false
        if (isRawKeyField) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            return
        }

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

        syncComposingWithEditorIfStale(ic)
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
                usesComposing &&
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
        trackpadPosition = -1
        suggestionSpacePending = false
        // Several words swiped away in a row come back together with one Undo
        val alreadyErased = (pendingUndo as? UndoState.DeletedText)?.restoredText.orEmpty()

        // If user selected text (e.g. Select All) and swiped Backspace, delete the entire selection!
        if (deleteSelectedTextIfAny(ic)) return

        if (composingWord.isNotEmpty()) {
            val erased = composingWord.toString()
            replaceComposingWithCommittedText(ic, "", erased)
            clearComposingState()
            offerUndoOfDeletion(erased + alreadyErased)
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
            offerUndoOfDeletion(erased + alreadyErased)
            updateAutoCapitalization()
        }
    }

    private fun offerUndoOfDeletion(erased: String) {
        if (isPasswordField || erased.isBlank()) return
        pendingUndo = UndoState.DeletedText(erased)
        suggestions.showUndoBanner(erased.trim().replace('\n', ' '))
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
            // These candidates completed the word that was just finished; tapping one now would add it twice
            if (::suggestions.isInitialized && suggestions.isShowingWords) suggestions.hide()
            DictionaryManager.recordLearnedWordDebounced(learnableForm(finalWord), prev, prefs, isPasswordField || isIncognitoEffective)
            TypingStatsTracker.recordCommittedWord(finalWord, isGlide = false, disabled = isPasswordField || isIncognitoEffective)
        }
        clearComposingState()
        return autoRestorePair
    }

    /** Caps Lock says nothing about how a word is normally written. */
    private fun learnableForm(word: String): String =
        if ((isCapsLock || isAllCapsField) && word.length > 1) word.lowercase() else word

    private fun clearComposingState() {
        composingWord.clear()
        rawComposingWord.clear()
        t9DigitBuffer.clear()
        wordHistoryStack.clear()
        if (::keyboardView.isInitialized) keyboardView.updateDynamicHitbox(emptySet())
    }

    private fun updateSuggestionBar() {
        if (!usesComposing || composingWord.isEmpty()) {
            showIdleStrip()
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
            storedBigrams = prefs.getLearnedBigrams(),
            newStyleTone = prefs.newStyleTone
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
        var right = ordered.getOrNull(2) ?: ""
        // "this" typed in Telex reads "thí". Keep the English reading one tap away.
        if (raw.length >= 2 && !raw.equals(current, ignoreCase = true) && raw !in ordered.take(3) &&
            DictionaryManager.isKnownEnglishWord(raw)
        ) {
            right = "\"$raw\""
        }
        suggestions.showSuggestions(left, center, right)
    }

    /** Chưa có gì để gợi ý: hàng riêng thì đoán từ kế tiếp, hàng chung thì nhường chỗ cho công cụ. */
    private fun showIdleStrip() {
        when {
            isIncognitoEffective -> suggestions.showIncognitoBanner()
            (metrics?.suggestionRowDp ?: 0f) > 0f && composingWord.isEmpty() -> showNextWordPredictions()
            else -> suggestions.hide()
        }
    }

    private fun showNextWordPredictions() {
        if (isIncognitoEffective) {
            suggestions.showIncognitoBanner()
            return
        }
        if (isPasswordField || prefs.inputMode == 2 || (lastCommittedWord.isEmpty() && metrics?.suggestionRowDp == 0f)) {
            suggestions.hide()
            return
        }
        val preds = DictionaryManager.predictNextWords(lastCommittedWord, prefs.getLearnedBigrams(), secondLastWord = secondLastCommittedWord)
            .map { if (isShifted && it.length > 0) it.replaceFirstChar { c -> c.uppercase() } else it }
        if (preds.size >= 3) suggestions.showSuggestions(preds[1], preds[0], preds[2]) else suggestions.hide()
        offerSentenceFix()
    }

    // ---- Thêm dấu cả câu ----

    private val sentenceExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var sentenceTicket = 0
    private var sentenceFixMuted = false
    private var sentenceSource = ""

    private fun sentenceBeforeCursor(): String {
        val before = currentInputConnection?.getTextBeforeCursor(260, 0)?.toString().orEmpty()
        return before.substring(before.trimEnd().indexOfLast { it in ".!?\n…" } + 1)
    }

    /** Người dùng đang gõ không dấu: đọc cả câu rồi đề nghị bản có dấu, chạm một lần là thay. */
    private fun offerSentenceFix() {
        if (!prefs.aiSentenceFix || prefs.inputMode == 2 || fieldKind != FieldKind.TEXT || emojiSearch.isOpen) return
        val source = sentenceBeforeCursor()
        if (source.trim().count { it == ' ' } < 2) { sentenceFixMuted = false; return }
        if (sentenceFixMuted) return
        val ticket = ++sentenceTicket
        sentenceExecutor.execute {
            val fixed = try { SmartRewriteEngine.suggestWholeSentence(source) } catch (_: Throwable) { null } ?: return@execute
            uiHandler.post {
                if (ticket != sentenceTicket || composingWord.isNotEmpty() || isPasswordField) return@post
                sentenceSource = source
                suggestions.showSentenceFix(fixed)
            }
        }
    }

    private fun applySentenceFix(fixed: String) {
        onHaptic(HapticFeedbackEngine.Intensity.LETTER)
        val ic = currentInputConnection ?: return
        // Câu đã đổi trong lúc chờ thì thôi, không thay nhầm
        if (sentenceSource.isEmpty() || sentenceBeforeCursor() != sentenceSource) { suggestions.hide(); return }
        clearUndoAndGlide()
        val lead = sentenceSource.takeWhile { it.isWhitespace() }
        val tail = sentenceSource.takeLastWhile { it.isWhitespace() }
        ic.beginBatchEdit()
        try {
            ic.finishComposingText()
            ic.deleteSurroundingText(sentenceSource.length, 0)
            ic.commitText(lead + fixed + tail, 1)
        } finally {
            ic.endBatchEdit()
        }
        val words = fixed.split(' ')
        secondLastCommittedWord = words.getOrNull(words.size - 2).orEmpty()
        lastCommittedWord = words.last()
        sentenceSource = ""
        sentenceTicket++
        showNextWordPredictions()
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
        if (keyboardMode != KeyboardMode.QWERTY || isCapsLock || isShiftHeld) return
        if (::emojiSearch.isInitialized && emojiSearch.isOpen) return
        val shouldCap = shouldAutoCapitalize()
        if (isShifted != shouldCap) {
            isShifted = shouldCap
            if (::keyboardView.isInitialized) keyboardView.updateShiftState(isShifted, isCapsLock)
        }
    }

    private fun shouldAutoCapitalize(): Boolean {
        if (!prefs.autoCap || isPasswordField || isRawKeyField) return false
        // User names, addresses and links are written in lower case
        if (fieldKind == FieldKind.EMAIL || fieldKind == FieldKind.URL) return false
        val asksForCaps = editorInputType and (
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            )
        if (asksForCaps == 0 && (editorInputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return false
        if ((asksForCaps and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0) return true
        val before = currentInputConnection?.getTextBeforeCursor(20, 0)?.toString().orEmpty()
        if (before.isEmpty() || before.endsWith("\n")) return true
        if ((asksForCaps and InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0) return before.last().isWhitespace()
        val trimmed = before.trimEnd()
        return trimmed.isNotEmpty() && trimmed.last() in setOf('.', '!', '?') && before.last().isWhitespace()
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

    private companion object {
        /** Ô nhập chữ bình thường; ô số và ngày giờ không cần hàng gợi ý. */
        val TEXT_FIELDS = setOf(FieldKind.TEXT, FieldKind.EMAIL, FieldKind.URL)
        const val SHORTCUT_CHARS = "@#/"
        const val OPENING_CHARS = "([{\"“‘/@#"
        const val CLOSING_PUNCTUATION = ".,!?;:)]}…"
    }
}
