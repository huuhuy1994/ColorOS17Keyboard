package com.example.coloros17ime.ui.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import com.example.coloros17ime.core.engine.GlideTypingDecoder
import com.example.coloros17ime.core.haptic.HapticFeedbackEngine
import com.example.coloros17ime.core.sound.GlassSoundEngine
import com.example.coloros17ime.ui.theme.GlassPalette
import kotlin.math.abs
import kotlin.math.hypot

/** Everything the key area needs to know to draw itself. */
data class KeyboardViewState(
    val palette: GlassPalette,
    val metrics: KeyboardMetrics,
    val mode: KeyboardMode,
    val field: FieldKind = FieldKind.TEXT,
    val showSubHints: Boolean = true,
    val flickUpSubHintEnabled: Boolean = false,
    val glideTypingEnabled: Boolean = true,
    val isSplit: Boolean = false,
    val showKeyPreview: Boolean = true,
    val isPasswordField: Boolean = false,
    val spaceLabel: String = "",
    val imeAction: Int = EditorInfo.IME_ACTION_NONE,
    val keyCornerDp: Int = 13,
    val keyFontSp: Int = 19,
    val keyFontStyle: Int = 0,
    val longPressDelayMs: Int = 300
)

/**
 * Canvas keyboard view v18.0.
 * - Key sizes come from [KeyboardMetrics], so portrait and landscape are laid out separately.
 * - Gradients are built once per layout or theme change instead of ~150 objects per frame.
 * - Every finger is tracked in press order: fast rollover never swaps a letter and a space.
 * - Previews and long-press choices are drawn in the overlay of the keyboard, not in popup windows.
 */
class LiquidGlassKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface Callback {
        fun onKeyTap(code: String)
        fun onLongPressVariantSelected(text: String)
        fun onFlickUpSubHint(text: String)
        fun onGlideSwipeCompleted(
            visitedKeys: List<Char>,
            pathPoints: List<GlideTypingDecoder.Point2D>,
            keyCenters: Map<Char, GlideTypingDecoder.Point2D>,
            keyUnitWidth: Float
        )
        /** Negative = left, positive = right, in characters. */
        fun onSpaceTrackpadStep(steps: Int)
        fun onSpaceLongPress()
        fun onBackspaceSwipeDelete(wholeWord: Boolean)
        fun onBackspaceRepeatDelete(repeatCount: Int)
        /** Shift is being held down while other keys are typed. */
        fun onShiftHold(active: Boolean)
        fun onHaptic(intensity: HapticFeedbackEngine.Intensity)
        fun onKeySound(toneType: GlassSoundEngine.ToneType)
    }

    var callback: Callback? = null

    /** Parent whose overlay shows previews; it must cover the strip above the keys as well. */
    var popupHost: ViewGroup? = null

    private var state: KeyboardViewState? = null
    private var isShifted = false
    private var isCapsLock = false
    private var boostedHitboxKeys: Set<String> = emptySet()

    /** Shaders of one key; created once, reused every frame. */
    private class KeyFace {
        var normal: Shader? = null
        var pressed: Shader? = null
        var accent: Shader? = null
        var gloss: Shader? = null
        var border: Shader? = null
    }

    private val drawnKeys = ArrayList<DrawnKey>(52)
    private val faces = ArrayList<KeyFace>(52)
    private val letterCenterMap = HashMap<Char, GlideTypingDecoder.Point2D>(32)
    private var averageLetterKeyWidth = 90f

    private val activePointers = LinkedHashMap<Int, PointerSession>()
    private val springStates = HashMap<String, SpringState>()
    private val handler = Handler(Looper.getMainLooper())
    private var lastKeyTapCommitMs = 0L
    private var lastTappedKeyCode = ""
    private var lastTappedKeyTimeMs = 0L

    private data class TrailPoint(val x: Float, val y: Float, val timeMs: Long)
    private val glideTrail = ArrayList<TrailPoint>(64)
    private val glideVisitedKeys = ArrayList<Char>(32)
    private val glidePoints2D = ArrayList<GlideTypingDecoder.Point2D>(128)
    private var isGlideActive = false
    private var glidePointerId = -1

    private val density = context.resources.displayMetrics.density
    private val popup = KeyPopupDrawable(density)
    private val hidePreviewRunnable = Runnable { if (!popup.isChoosing) popup.clear() }
    private var popupAttachedTo: ViewGroup? = null
    private val popupKeyRect = RectF()
    private val hostLocation = IntArray(2)
    private val ownLocation = IntArray(2)

    private val icons = KeyIconPainter()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossRect = RectF()
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f).coerceAtLeast(1f)
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val boldTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val subHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val trailOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val trailCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private class SpringState(
        val startTimeMs: Long,
        val fromScale: Float,
        val toScale: Float,
        val durationMs: Long
    )

    private class PointerSession(
        val key: DrawnKey,
        val downX: Float,
        val downY: Float
    ) {
        var touchX = downX
        var touchY = downY
        /** Last x at which a cursor step or a word deletion was reported. */
        var anchorX = downX
        var isDragging = false
        var longPressTriggered = false
        var shiftChorded = false
        var pendingRunnable: Runnable? = null
    }

    // ---- State ----

    fun configure(newState: KeyboardViewState) {
        val old = state
        state = newState
        val layoutChanged = old == null || old.metrics != newState.metrics || old.mode != newState.mode ||
            old.field != newState.field || old.isSplit != newState.isSplit
        if (old == null || old.keyFontStyle != newState.keyFontStyle) applyFontStyle(newState.keyFontStyle)
        if (layoutChanged) {
            if (old?.mode != newState.mode) cancelAllTouches()
            if (old?.metrics != newState.metrics) requestLayout()
            rebuildGeometry(width)
        } else if (old?.palette != newState.palette) {
            clearFaces()
        }
        invalidate()
    }

    fun updateShiftState(shifted: Boolean, capsLock: Boolean) {
        if (isShifted != shifted || isCapsLock != capsLock) {
            isShifted = shifted
            isCapsLock = capsLock
            invalidate()
        }
    }

    fun updateDynamicHitbox(predictedKeys: Set<String>) {
        boostedHitboxKeys = predictedKeys
    }

    private fun applyFontStyle(style: Int) {
        when (style) {
            1 -> {
                textPaint.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                boldTextPaint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            2 -> {
                textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                boldTextPaint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            3 -> {
                textPaint.typeface = Typeface.MONOSPACE
                boldTextPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            else -> {
                textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                boldTextPaint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            }
        }
    }

    // ---- Geometry ----

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val stage = state?.metrics?.stageHeightDp ?: 210f
        setMeasuredDimension(w, (paddingTop + paddingBottom + dp(stage)).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGeometry(w)
    }

    private fun rebuildGeometry(totalWidth: Int) {
        drawnKeys.clear()
        faces.clear()
        letterCenterMap.clear()
        val st = state ?: return
        if (totalWidth <= 0) return
        val m = st.metrics

        val availWidth = (totalWidth - paddingLeft - paddingRight).toFloat()
        val gapX = dp(m.columnGapDp)
        val gapY = dp(m.rowGapDp)
        val isLetters = st.mode == KeyboardMode.QWERTY
        val canSplit = st.isSplit && st.mode != KeyboardMode.NUMPAD && st.mode != KeyboardMode.T9
        val splitGap = if (canSplit) availWidth * (if (m.compact) 0.26f else 0.14f) else 0f
        var topY = paddingTop.toFloat()

        if (isLetters && m.showNumberRow) {
            topY += gapY
            val rowH = dp(m.numberRowHeightDp)
            layoutRow(KeyboardLayouts.numberRow, availWidth, topY, rowH, 0f, gapX, splitGap, isNumberRow = true)
            topY += rowH
        }

        val rows = when (st.mode) {
            KeyboardMode.QWERTY -> KeyboardLayouts.letterRows(digitsOnTopRow = !m.showNumberRow, field = st.field)
            KeyboardMode.SYMBOLS -> KeyboardLayouts.symbolRows
            KeyboardMode.SYMBOLS_EXTRA -> KeyboardLayouts.symbolExtraRows
            KeyboardMode.NUMPAD -> KeyboardLayouts.padRows(st.field)
            KeyboardMode.T9 -> KeyboardLayouts.t9Rows
        }
        val rowH = dp(if (isLetters) m.keyHeightDp else m.evenRowHeightDp(rows.size))
        rows.forEachIndexed { idx, row ->
            topY += gapY
            val inset = if (idx == 1 && isLetters && !canSplit) dp(m.homeRowInsetDp) else 0f
            layoutRow(row, availWidth, topY, rowH, inset, gapX, splitGap, isNumberRow = false)
            topY += rowH
        }

        var wSum = 0f
        var wCnt = 0
        for (dk in drawnKeys) {
            if (isLetterKey(dk)) {
                letterCenterMap[dk.spec.code[0].lowercaseChar()] =
                    GlideTypingDecoder.Point2D(dk.bounds.centerX(), dk.bounds.centerY())
                wSum += dk.bounds.width()
                wCnt++
            }
        }
        if (wCnt > 0) averageLetterKeyWidth = wSum / wCnt
    }

    private fun layoutRow(
        keys: List<KeySpec>,
        availWidth: Float,
        topY: Float,
        rowHeight: Float,
        horizontalInset: Float,
        gapX: Float,
        splitGap: Float,
        isNumberRow: Boolean
    ) {
        val totalWeight = keys.sumOf { it.weight.toDouble() }.toFloat()
        val hasSplit = splitGap > 0f && keys.size >= 6
        val splitIndex = (keys.size + 1) / 2
        val usableWidth = availWidth - horizontalInset * 2f - gapX * (keys.size + 1) - (if (hasSplit) splitGap else 0f)
        var x = paddingLeft + horizontalInset + gapX
        keys.forEachIndexed { i, spec ->
            if (hasSplit && i == splitIndex) x += splitGap
            val kw = usableWidth * (spec.weight / totalWeight)
            drawnKeys.add(DrawnKey(spec, RectF(x, topY, x + kw, topY + rowHeight), isNumberRow))
            faces.add(KeyFace())
            x += kw + gapX
        }
    }

    private fun clearFaces() {
        for (i in faces.indices) faces[i] = KeyFace()
    }

    private fun isLetterKey(dk: DrawnKey): Boolean =
        !dk.isNumberRow && dk.spec.code.length == 1 && dk.spec.code[0].isLetter()

    // ---- Drawing ----

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val st = state ?: return
        val p = st.palette
        val m = st.metrics
        val now = SystemClock.uptimeMillis()
        var needsNextFrame = false

        val isLetters = st.mode == KeyboardMode.QWERTY
        for (i in drawnKeys.indices) {
            val dk = drawnKeys[i]
            val face = faces[i]
            val r = dk.bounds
            val radius = minOf(dp(st.keyCornerDp.toFloat()), r.height() * 0.42f)
            val session = if (isGlideActive) null else sessionOf(dk)
            val pressed = session != null
            val shiftActive = dk.spec.code == "SHIFT" && (isShifted || isCapsLock)
            val accented = dk.spec.type == KeyType.ENTER || shiftActive

            val scale = springScale(dk.spec.code, pressed, now)
            if (springStates.containsKey(dk.spec.code) && !pressed) needsNextFrame = true
            if (pressed && scale > PRESSED_SCALE) needsNextFrame = true

            val saved = canvas.save()
            if (scale != 1f) canvas.scale(scale, scale, r.centerX(), r.centerY())

            shadowPaint.color = p.keyShadowColor
            canvas.drawRoundRect(r.left, r.top + dp(1.5f), r.right, r.bottom + dp(1.5f), radius, radius, shadowPaint)

            fillPaint.shader = fillShader(face, dk, p, pressed, accented)
            canvas.drawRoundRect(r, radius, radius, fillPaint)

            // Soft sheen on the upper part. Accent keys get a much fainter one than before:
            // at full strength it cut Shift and Enter into two visible bands.
            val inset = dp(1.2f)
            glossRect.set(r.left + inset, r.top + inset, r.right - inset, r.top + r.height() * 0.5f)
            val gloss = face.gloss ?: LinearGradient(
                0f, glossRect.top, 0f, glossRect.bottom,
                p.keyGlossTop, Color.argb(0, Color.red(p.keyGlossTop), Color.green(p.keyGlossTop), Color.blue(p.keyGlossTop)),
                Shader.TileMode.CLAMP
            ).also { face.gloss = it }
            glossPaint.shader = gloss
            glossPaint.alpha = if (accented) 120 else 255
            val innerR = (radius - inset).coerceAtLeast(2f)
            canvas.drawRoundRect(glossRect, innerR, innerR, glossPaint)

            if (session != null) {
                val glowR = (maxOf(r.width(), r.height()) * 0.85f).coerceAtLeast(16f)
                glowPaint.shader = RadialGradient(
                    session.touchX.coerceIn(r.left, r.right), session.touchY.coerceIn(r.top, r.bottom), glowR,
                    p.specularGlowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(r, radius, radius, glowPaint)
            }

            borderPaint.shader = face.border ?: LinearGradient(
                r.left, r.top, r.left + minOf(r.width(), r.height() * 2.2f), r.bottom,
                intArrayOf(p.keyBorderTop, p.keyBorderBottom, p.keyBorderBottom, fade(p.keyBorderTop, 0.6f)),
                RIM_STOPS, Shader.TileMode.MIRROR
            ).also { face.border = it }
            canvas.drawRoundRect(r, radius, radius, borderPaint)

            // Digits stay visible even with hints off: with the number row hidden they are the only sign
            // of where the numbers went.
            val hint = dk.spec.subHint
            if (isLetters && !dk.isNumberRow && hint != null &&
                (st.showSubHints || (hint.length == 1 && hint[0].isDigit()))
            ) {
                subHintPaint.textAlign = Paint.Align.RIGHT
                subHintPaint.textSize = minOf(sp(9.5f), r.height() * 0.26f)
                subHintPaint.color = p.subHintColor
                canvas.drawText(hint, r.right - dp(5f), r.top + dp(2f) + subHintPaint.textSize, subHintPaint)
            }

            drawKeyFaceContent(canvas, st, p, m, dk, r, accented, shiftActive)
            canvas.restoreToCount(saved)
        }

        if (glideTrail.isNotEmpty() && drawLiquidGlideTrail(canvas, p, now)) needsNextFrame = true
        if (needsNextFrame) postInvalidateOnAnimation()
    }

    private fun drawKeyFaceContent(
        canvas: Canvas, st: KeyboardViewState, p: GlassPalette, m: KeyboardMetrics,
        dk: DrawnKey, r: RectF, accented: Boolean, shiftActive: Boolean
    ) {
        val label = formatLabel(dk.spec.code)
        val color = when {
            accented -> p.textOnAccent
            dk.spec.type == KeyType.SPACE -> p.textSecondary
            else -> p.textPrimary
        }
        val iconSize = minOf(dp(23f), r.height() * 0.58f)
        val icon = when {
            dk.spec.code == "SHIFT" -> when {
                isCapsLock -> KeyIconPainter.Icon.CAPS_LOCK
                shiftActive -> KeyIconPainter.Icon.SHIFT_ON
                else -> KeyIconPainter.Icon.SHIFT_OFF
            }
            dk.spec.code == "DEL" -> KeyIconPainter.Icon.BACKSPACE
            dk.spec.code == "ENTER" && label.isEmpty() -> KeyIconPainter.Icon.ENTER
            else -> null
        }
        if (icon != null) {
            icons.draw(canvas, icon, r.centerX(), r.centerY(), iconSize, color)
            return
        }

        val paint = if (dk.spec.type == KeyType.ENTER || st.mode == KeyboardMode.NUMPAD) boldTextPaint else textPaint
        paint.color = color
        val wanted = when {
            dk.spec.type == KeyType.SPACE -> sp(12.5f)
            dk.spec.type == KeyType.ENTER -> sp(13.5f)
            dk.spec.code == "SYM" || dk.spec.code == "SYM2" || dk.spec.code == "ABC" -> sp(13.5f)
            st.mode == KeyboardMode.NUMPAD && dk.spec.code.length == 1 -> sp(st.keyFontSp + 3f)
            dk.isNumberRow -> sp((st.keyFontSp - 3).coerceAtLeast(14).toFloat())
            else -> sp(st.keyFontSp.toFloat())
        }
        paint.textSize = minOf(wanted, r.height() * 0.56f)

        if (st.mode == KeyboardMode.T9 && dk.spec.code.startsWith("T9_")) {
            val letters = dk.spec.subHint.orEmpty()
            subHintPaint.textAlign = Paint.Align.CENTER
            subHintPaint.textSize = minOf(sp(10.5f), r.height() * 0.26f)
            subHintPaint.color = p.textSecondary
            val block = paint.textSize + subHintPaint.textSize
            val top = r.centerY() - block / 2f
            canvas.drawText(label, r.centerX(), top + paint.textSize * 0.86f, paint)
            canvas.drawText(letters, r.centerX(), top + block, subHintPaint)
            return
        }
        // Long labels ("Tiếng Việt · Telex") must never run over the edge of a narrow split space bar
        if (label.length > 3) {
            val maxText = r.width() - dp(8f)
            val textW = paint.measureText(label)
            if (textW > maxText) paint.textSize = paint.textSize * (maxText / textW)
        }
        val textY = r.centerY() - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(label, r.centerX(), textY, paint)
    }

    private fun fade(c: Int, k: Float): Int = Color.argb((Color.alpha(c) * k).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    private fun fillShader(face: KeyFace, dk: DrawnKey, p: GlassPalette, pressed: Boolean, accented: Boolean): Shader {
        val r = dk.bounds
        if (accented) {
            if (pressed) return LinearGradient(0f, r.top, 0f, r.bottom, p.keyAccentPressed, p.keyAccentPressed, Shader.TileMode.CLAMP)
            return face.accent ?: LinearGradient(
                0f, r.top, 0f, r.bottom, p.keyAccentStart, p.keyAccentEnd, Shader.TileMode.CLAMP
            ).also { face.accent = it }
        }
        val special = dk.spec.type == KeyType.SPECIAL
        if (pressed) {
            return face.pressed ?: (if (special) p.keySpecialPressed else p.keyNormalPressed).let { c ->
                LinearGradient(0f, r.top, 0f, r.bottom, c, c, Shader.TileMode.CLAMP).also { face.pressed = it }
            }
        }
        return face.normal ?: LinearGradient(
            0f, r.top, 0f, r.bottom,
            if (special) p.keySpecialTop else p.keyNormalTop,
            if (special) p.keySpecialBottom else p.keyNormalBottom,
            Shader.TileMode.CLAMP
        ).also { face.normal = it }
    }

    private fun drawLiquidGlideTrail(canvas: Canvas, p: GlassPalette, now: Long): Boolean {
        val ttl = 230L
        glideTrail.removeAll { now - it.timeMs > ttl }
        if (glideTrail.size < 2) return glideTrail.isNotEmpty()

        val r = Color.red(p.glideTrailColor)
        val g = Color.green(p.glideTrailColor)
        val b = Color.blue(p.glideTrailColor)
        for (i in 1 until glideTrail.size) {
            val a = glideTrail[i - 1]
            val c = glideTrail[i]
            val progress = i.toFloat() / glideTrail.size
            val age = (1f - (now - c.timeMs).toFloat() / ttl).coerceIn(0f, 1f)
            val widthPx = dp(2.5f + 7.5f * progress) * age
            trailOuterPaint.strokeWidth = widthPx * 1.65f
            trailOuterPaint.color = Color.argb((125 * progress * age).toInt().coerceIn(0, 255), r, g, b)
            canvas.drawLine(a.x, a.y, c.x, c.y, trailOuterPaint)
            trailCorePaint.strokeWidth = widthPx * 0.6f
            trailCorePaint.color = Color.argb((235 * progress * age).toInt().coerceIn(0, 255), 255, 255, 255)
            canvas.drawLine(a.x, a.y, c.x, c.y, trailCorePaint)
        }
        return true
    }

    // ---- Press animation ----

    /**
     * A key can only stay small while a finger is on it. Before, fast typing skipped the release
     * animation and left keys shrunk for good (visible on "0" and backspace in the bug video).
     */
    private fun springScale(code: String, pressed: Boolean, now: Long): Float {
        val s = springStates[code] ?: return if (pressed) PRESSED_SCALE else 1f
        val elapsed = (now - s.startTimeMs).coerceAtLeast(0L)
        if (elapsed >= s.durationMs) {
            springStates.remove(code)
            return if (pressed) PRESSED_SCALE else 1f
        }
        if (!pressed && s.toScale < 1f) {
            springStates.remove(code)
            return 1f
        }
        val t = elapsed.toFloat() / s.durationMs
        val eased = 1f - (1f - t) * (1f - t) * (1f - t)
        return s.fromScale + (s.toScale - s.fromScale) * eased
    }

    private fun startPressSpring(code: String) {
        springStates[code] = SpringState(SystemClock.uptimeMillis(), 1f, PRESSED_SCALE, 50L)
    }

    private fun startReleaseSpring(code: String) {
        springStates[code] = SpringState(SystemClock.uptimeMillis(), PRESSED_SCALE, 1f, 80L)
    }

    // ---- Touch ----

    private fun sessionOf(dk: DrawnKey): PointerSession? {
        for (s in activePointers.values) if (s.key === dk) return s
        return null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val actionIndex = event.actionIndex
        val pointerId = event.getPointerId(actionIndex)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN && activePointers.isNotEmpty()) {
                    // The system never told us the previous gesture ended
                    cancelAllTouches()
                }
                handleDown(pointerId, event.getX(actionIndex), event.getY(actionIndex))
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                handleMove(event)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                handleUp(pointerId)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelAllTouches()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleDown(pointerId: Int, x: Float, y: Float) {
        val st = state ?: return
        if (isGlideActive) return
        val now = SystemClock.uptimeMillis()
        val hit = findKeySmart(x, y) ?: return

        // Contact bounce: nobody can press the same key twice within 30 ms (Telex needs real aa, ee, oo, dd)
        if (hit.spec.type == KeyType.NORMAL && hit.spec.code == lastTappedKeyCode && now - lastTappedKeyTimeMs < 30L) return
        lastTappedKeyCode = hit.spec.code
        lastTappedKeyTimeMs = now

        settleEarlierFingers(hit)

        val session = PointerSession(hit, x, y)
        activePointers[pointerId] = session
        startPressSpring(hit.spec.code)

        callback?.onHaptic(
            if (hit.spec.type == KeyType.NORMAL) HapticFeedbackEngine.Intensity.LETTER
            else HapticFeedbackEngine.Intensity.SPECIAL
        )
        callback?.onKeySound(
            when (hit.spec.code) {
                "SPACE" -> GlassSoundEngine.ToneType.SPACE
                "DEL" -> GlassSoundEngine.ToneType.DELETE
                "SHIFT", "ENTER", "SYM", "SYM2", "ABC" -> GlassSoundEngine.ToneType.SPECIAL
                else -> GlassSoundEngine.ToneType.LETTER
            }
        )

        val previewable = st.showKeyPreview && hit.spec.type == KeyType.NORMAL && !st.isPasswordField &&
            st.mode != KeyboardMode.NUMPAD && st.mode != KeyboardMode.T9
        if (previewable) showPreview(hit) else popup.clear()
        scheduleLongPressOrRepeat(session)
        invalidate()
    }

    /**
     * A new finger landed while others are still down (fast typing). Whatever they pressed is typed now,
     * in the order it was pressed, so "xin" + space can never come out as "xi n".
     */
    private fun settleEarlierFingers(newKey: DrawnKey) {
        if (activePointers.isEmpty()) return
        val iterator = activePointers.entries.iterator()
        val toCommit = ArrayList<PointerSession>(2)
        while (iterator.hasNext()) {
            val session = iterator.next().value
            if (session.key.spec.code == "SHIFT") {
                if (newKey.spec.code != "SHIFT") {
                    session.shiftChorded = true
                    callback?.onShiftHold(true)
                }
                continue
            }
            cancelRunnable(session)
            iterator.remove()
            startReleaseSpring(session.key.spec.code)
            if (!session.isDragging && !session.longPressTriggered) toCommit.add(session)
        }
        toCommit.forEach { commitTap(it) }
    }

    private fun commitTap(session: PointerSession) {
        lastKeyTapCommitMs = SystemClock.uptimeMillis()
        callback?.onKeyTap(session.key.spec.code)
    }

    private fun handleMove(event: MotionEvent) {
        val st = state ?: return
        val now = SystemClock.uptimeMillis()
        val inRapidTapBurst = now - lastKeyTapCommitMs < 240L
        var needsRedraw = false

        for (i in 0 until event.pointerCount) {
            val id = event.getPointerId(i)
            val session = activePointers[id] ?: continue
            val x = event.getX(i)
            val y = event.getY(i)
            session.touchX = x
            session.touchY = y
            val code = session.key.spec.code

            if (session.longPressTriggered) {
                if (popup.isChoosing && popup.selectByOffset(x - session.downX)) {
                    callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
                }
                continue
            }
            if (code == "SPACE") {
                if (trackSpaceDrag(session, x)) needsRedraw = true
                continue
            }
            if (code == "DEL") {
                if (trackBackspaceDrag(session, x)) needsRedraw = true
                continue
            }
            if (isGlideActive && id == glidePointerId) {
                extendGlide(x, y, now)
                needsRedraw = true
                continue
            }
            if (session.isDragging || isGlideActive || st.mode != KeyboardMode.QWERTY || session.key.isNumberRow) continue

            val dx = x - session.downX
            val up = session.downY - y
            val hint = session.key.spec.subHint
            if (st.flickUpSubHintEnabled && !inRapidTapBurst && hint != null &&
                up > session.key.bounds.height() * 0.92f && up > abs(dx) * 2.1f
            ) {
                session.isDragging = true
                cancelRunnable(session)
                popup.clear()
                callback?.onHaptic(HapticFeedbackEngine.Intensity.LONG_PRESS)
                callback?.onFlickUpSubHint(applyShift(hint))
                needsRedraw = true
            } else if (st.glideTypingEnabled && !st.isPasswordField && !inRapidTapBurst && isLetterKey(session.key) &&
                activePointers.size == 1 && hypot(dx, y - session.downY) > glideStartDistance()
            ) {
                beginGlide(id, session, now)
                extendGlide(x, y, now)
                needsRedraw = true
            }
        }
        if (needsRedraw) invalidate()
    }

    /** Landscape keys are twice as wide, so the distance also depends on the row height. */
    private fun glideStartDistance(): Float =
        minOf(averageLetterKeyWidth * 1.45f, dp(state?.metrics?.keyHeightDp ?: 46f) * 1.7f)

    private fun trackSpaceDrag(session: PointerSession, x: Float): Boolean {
        if (!session.isDragging) {
            if (abs(x - session.downX) < dp(18f)) return false
            session.isDragging = true
            session.anchorX = x
            cancelRunnable(session)
            callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
            return true
        }
        val steps = ((x - session.anchorX) / dp(9f)).toInt()
        if (steps == 0) return false
        session.anchorX += steps * dp(9f)
        callback?.onSpaceTrackpadStep(steps)
        callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
        return true
    }

    private fun trackBackspaceDrag(session: PointerSession, x: Float): Boolean {
        val step = if (session.isDragging) dp(28f) else dp(24f)
        if (session.anchorX - x < step) return false
        session.isDragging = true
        session.anchorX = x
        cancelRunnable(session)
        callback?.onBackspaceSwipeDelete(true)
        callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
        return true
    }

    private fun beginGlide(id: Int, session: PointerSession, now: Long) {
        isGlideActive = true
        glidePointerId = id
        session.isDragging = true
        cancelRunnable(session)
        popup.clear()
        glideTrail.clear()
        glideVisitedKeys.clear()
        glidePoints2D.clear()
        glideVisitedKeys.add(session.key.spec.code[0].lowercaseChar())
        glidePoints2D.add(GlideTypingDecoder.Point2D(session.downX, session.downY))
        glideTrail.add(TrailPoint(session.downX, session.downY, now))
    }

    private fun extendGlide(x: Float, y: Float, now: Long) {
        glideTrail.add(TrailPoint(x, y, now))
        if (glideTrail.size > 64) glideTrail.removeAt(0)
        glidePoints2D.add(GlideTypingDecoder.Point2D(x, y))
        val over = drawnKeys.firstOrNull { isLetterKey(it) && it.bounds.contains(x, y) } ?: return
        val ch = over.spec.code[0].lowercaseChar()
        if (glideVisitedKeys.lastOrNull() != ch) glideVisitedKeys.add(ch)
    }

    private fun handleUp(pointerId: Int) {
        val session = activePointers.remove(pointerId)
        if (isGlideActive && pointerId == glidePointerId) {
            finishGlide(session)
            return
        }
        if (session == null) return
        cancelRunnable(session)
        startReleaseSpring(session.key.spec.code)

        when {
            session.key.spec.code == "SHIFT" && session.shiftChorded -> callback?.onShiftHold(false)
            session.longPressTriggered && popup.isVisibleNow && session.key.spec.code != "DEL" -> {
                val chosen = popup.values.getOrNull(popup.selectedIndex)
                popup.clear()
                lastKeyTapCommitMs = SystemClock.uptimeMillis()
                if (chosen != null) callback?.onLongPressVariantSelected(chosen)
            }
            !session.longPressTriggered && !session.isDragging -> commitTap(session)
        }
        if (activePointers.isEmpty()) {
            handler.removeCallbacks(hidePreviewRunnable)
            handler.postDelayed(hidePreviewRunnable, 60L)
        }
        invalidate()
    }

    private fun finishGlide(session: PointerSession?) {
        isGlideActive = false
        glidePointerId = -1
        // At least 3 keys: a 2-key thumb slip (j -> u) must never become a word
        if (glideVisitedKeys.size >= 3) {
            callback?.onGlideSwipeCompleted(
                visitedKeys = ArrayList(glideVisitedKeys),
                pathPoints = ArrayList(glidePoints2D),
                keyCenters = HashMap(letterCenterMap),
                keyUnitWidth = averageLetterKeyWidth
            )
        } else {
            glideTrail.clear()
            if (session != null) commitTap(session)
        }
        invalidate()
    }

    /** Forgets every finger without typing anything. Also stops a backspace that is still repeating. */
    fun cancelAllTouches() {
        isGlideActive = false
        glidePointerId = -1
        glideTrail.clear()
        var releaseShift = false
        for (s in activePointers.values) {
            cancelRunnable(s)
            if (s.shiftChorded) releaseShift = true
        }
        activePointers.clear()
        springStates.clear()
        handler.removeCallbacks(hidePreviewRunnable)
        popup.clear()
        if (releaseShift) callback?.onShiftHold(false)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelAllTouches()
        popupAttachedTo?.overlay?.remove(popup)
        popupAttachedTo = null
        super.onDetachedFromWindow()
    }

    /**
     * Inside a key the key wins, whatever it is. Only the outer edge of a letter can be claimed by the
     * neighbouring letter that is likely to come next. The previous version compared distances to key
     * centers, so tapping the left part of the wide space bar typed a comma.
     */
    private fun findKeySmart(x: Float, y: Float): DrawnKey? {
        val exact = drawnKeys.firstOrNull { it.bounds.contains(x, y) }
        if (exact != null) {
            if (boostedHitboxKeys.isEmpty() || !isLetterKey(exact) || isBoosted(exact)) return exact
            val margin = exact.bounds.width() * 0.14f
            val side = when {
                x - exact.bounds.left < margin -> -1
                exact.bounds.right - x < margin -> 1
                else -> return exact
            }
            val neighbour = drawnKeys.firstOrNull {
                it !== exact && isLetterKey(it) && it.bounds.top == exact.bounds.top &&
                    (if (side < 0) abs(exact.bounds.left - it.bounds.right) else abs(it.bounds.left - exact.bounds.right)) < dp(12f)
            }
            return if (neighbour != null && isBoosted(neighbour)) neighbour else exact
        }
        // In a gap or outside the rows: nearest edge wins, a likely letter wins a near tie
        var best: DrawnKey? = null
        var bestDist = Float.MAX_VALUE
        for (dk in drawnKeys) {
            val b = dk.bounds
            val dx = maxOf(b.left - x, 0f, x - b.right)
            val dy = maxOf(b.top - y, 0f, y - b.bottom)
            var d = hypot(dx, dy)
            if (isLetterKey(dk) && isBoosted(dk)) d *= 0.7f
            if (d < bestDist) {
                bestDist = d
                best = dk
            }
        }
        return best
    }

    private fun isBoosted(dk: DrawnKey): Boolean = dk.spec.code in boostedHitboxKeys

    // ---- Long press ----

    private fun scheduleLongPressOrRepeat(session: PointerSession) {
        val st = state ?: return
        val code = session.key.spec.code
        val delay = st.longPressDelayMs.toLong()
        when (code) {
            "DEL" -> {
                var count = 0
                val repeater = object : Runnable {
                    override fun run() {
                        session.longPressTriggered = true
                        count++
                        callback?.onBackspaceRepeatDelete(count)
                        callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
                        // Speeds up, then switches to whole words (which need a slower beat to stay controllable)
                        handler.postDelayed(this, if (count > WORD_DELETE_AFTER) 170L else maxOf(38L, 72L - count * 2L))
                    }
                }
                session.pendingRunnable = repeater
                handler.postDelayed(repeater, delay + 50L)
            }
            "SPACE" -> {
                val r = Runnable {
                    session.longPressTriggered = true
                    callback?.onHaptic(HapticFeedbackEngine.Intensity.LONG_PRESS)
                    callback?.onSpaceLongPress()
                }
                session.pendingRunnable = r
                handler.postDelayed(r, delay + 250L)
            }
            else -> {
                if (st.mode == KeyboardMode.NUMPAD || st.mode == KeyboardMode.T9) return
                val variants = KeyboardLayouts.variantsFor(
                    code, digitsOnTopRow = st.mode == KeyboardMode.QWERTY && !st.metrics.showNumberRow
                )
                if (variants.isEmpty()) return
                val r = Runnable {
                    if (isGlideActive || !activePointers.containsValue(session)) return@Runnable
                    session.longPressTriggered = true
                    callback?.onHaptic(HapticFeedbackEngine.Intensity.LONG_PRESS)
                    showChoices(session.key, variants.map(::applyShift))
                }
                session.pendingRunnable = r
                handler.postDelayed(r, delay)
            }
        }
    }

    private fun cancelRunnable(session: PointerSession) {
        session.pendingRunnable?.let { handler.removeCallbacks(it) }
        session.pendingRunnable = null
    }

    private fun applyShift(text: String): String =
        if ((isShifted || isCapsLock) && text.length == 1 && text[0].isLetter()) text.uppercase() else text

    // ---- Previews ----

    private fun attachPopup(): ViewGroup? {
        val host = popupHost ?: return null
        if (popupAttachedTo !== host) {
            popupAttachedTo?.overlay?.remove(popup)
            host.overlay.add(popup)
            popupAttachedTo = host
        }
        return host
    }

    private fun keyRectInHost(host: ViewGroup, key: DrawnKey): RectF {
        host.getLocationInWindow(hostLocation)
        getLocationInWindow(ownLocation)
        popupKeyRect.set(key.bounds)
        popupKeyRect.offset(
            (ownLocation[0] - hostLocation[0]).toFloat(),
            (ownLocation[1] - hostLocation[1]).toFloat()
        )
        return popupKeyRect
    }

    private fun showPreview(key: DrawnKey) {
        val p = state?.palette ?: return
        val host = attachPopup() ?: return
        handler.removeCallbacks(hidePreviewRunnable)
        popup.showPreview(formatLabel(key.spec.code), keyRectInHost(host, key), host.width.toFloat(), p)
    }

    private fun showChoices(key: DrawnKey, values: List<String>) {
        val p = state?.palette ?: return
        val host = attachPopup() ?: return
        handler.removeCallbacks(hidePreviewRunnable)
        popup.showChoices(values, keyRectInHost(host, key), host.width.toFloat(), p)
    }

    fun dismissPopup() {
        handler.removeCallbacks(hidePreviewRunnable)
        popup.clear()
    }

    // ---- Labels ----

    private fun formatLabel(code: String): String = when (code) {
        "SHIFT", "DEL" -> ""
        "SYM" -> "?123"
        "SYM2" -> "=\\<"
        "SPACE" -> state?.spaceLabel.orEmpty()
        "ENTER" -> when (state?.imeAction) {
            EditorInfo.IME_ACTION_SEARCH -> "Tìm"
            EditorInfo.IME_ACTION_SEND -> "Gửi"
            EditorInfo.IME_ACTION_GO -> "Đi"
            EditorInfo.IME_ACTION_NEXT -> "Tiếp"
            EditorInfo.IME_ACTION_PREVIOUS -> "Trước"
            EditorInfo.IME_ACTION_DONE -> "Xong"
            else -> ""
        }
        else -> when {
            code.startsWith("T9_") -> code.removePrefix("T9_")
            else -> applyShift(code)
        }
    }

    private fun dp(value: Float): Float = value * density

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    companion object {
        /** Viền phím sáng ở góc trên trái và dưới phải, tối ở hai góc còn lại, cùng quy tắc với dock. */
        private val RIM_STOPS = floatArrayOf(0f, 0.45f, 0.68f, 1f)
        private const val PRESSED_SCALE = 0.94f
        const val WORD_DELETE_AFTER = 18
    }
}
