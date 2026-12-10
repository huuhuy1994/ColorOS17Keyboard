package com.example.coloros17ime.ui.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.example.coloros17ime.R
import com.example.coloros17ime.core.engine.GlideTypingDecoder
import com.example.coloros17ime.core.haptic.HapticFeedbackEngine
import com.example.coloros17ime.core.sound.GlassSoundEngine
import com.example.coloros17ime.ui.theme.GlassPalette
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Hardware-accelerated 120Hz Canvas keyboard view v13.0:
 * - Glide/Swipe Typing with luminous tapering Liquid Light Trail
 * - Subtle top-right secondary symbol/accent hints on keycaps
 * - Configurable key font size (16..24sp) & long-press delay (180..450ms)
 * - Dirty-Rect redraw optimization + Ultra-Fast Typing Mode (>8 keys/sec skips bounce overhead)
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
        fun onSpaceTrackpadStep(direction: Int)
        fun onBackspaceSwipeDelete(wholeWord: Boolean)
        fun onBackspaceRepeatDelete()
        fun onHaptic(intensity: HapticFeedbackEngine.Intensity)
        fun onKeySound(toneType: GlassSoundEngine.ToneType)
    }

    var callback: Callback? = null

    private var palette: GlassPalette? = null
    private var keyboardMode: KeyboardMode = KeyboardMode.QWERTY
    private var showNumberRow = true
    private var showSubHints = true
    private var flickUpSubHintEnabled = true
    private var keyFontStyle = 0
    private var glideTypingEnabled = true
    private var isSplitMode = false
    private var isShifted = false
    private var isCapsLock = false
    private var showKeyPreview = true
    private var isPasswordField = false
    private var inputMode = 0
    private var imeAction = EditorInfo.IME_ACTION_NONE
    private var keyHeightDp = 46
    private var keyCornerDp = 13
    private var keyFontSp = 19
    private var longPressDelayMs = 300
    private var boostedHitboxKeys: Set<String> = emptySet()

    private val drawnKeys = ArrayList<DrawnKey>(52)
    private val letterCenterMap = HashMap<Char, GlideTypingDecoder.Point2D>(32)
    private var averageLetterKeyWidth = 90f

    private val activePointers = HashMap<Int, PointerSession>()
    private val springStates = HashMap<String, SpringState>()
    private val handler = Handler(Looper.getMainLooper())
    private var lastKeyDownTimeMs = 0L
    private var lastKeyTapCommitMs = 0L
    private var lastTappedKeyCode = ""
    private var lastTappedKeyTimeMs = 0L

    // Glide trail visual state (120Hz liquid light ribbon)
    private data class TrailPoint(val x: Float, val y: Float, val timeMs: Long)
    private val glideTrail = ArrayList<TrailPoint>(64)
    private val glideVisitedKeys = ArrayList<Char>(32)
    private val glidePoints2D = ArrayList<GlideTypingDecoder.Point2D>(64)
    private var isGlideActive = false
    private var glidePointerId = -1

    private var popupWindow: PopupWindow? = null
    private val popupViews = ArrayList<TextView>()
    private var popupValues: List<String> = emptyList()
    private var selectedPopupIdx = 0

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossRect = RectF()
    private val dirtyRect = Rect()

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
        textSize = sp(9.5f)
    }
    private val trailOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trailCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trailPath = Path()

    private data class SpringState(
        val startTimeMs: Long,
        val fromScale: Float,
        val toScale: Float,
        val durationMs: Long = 75L
    )

    private data class PointerSession(
        var key: DrawnKey,
        var downX: Float,
        var downY: Float,
        var lastMoveX: Float,
        var touchX: Float,
        var touchY: Float,
        var isDragging: Boolean = false,
        var longPressTriggered: Boolean = false,
        var pendingRunnable: Runnable? = null
    )

    fun configure(
        palette: GlassPalette,
        keyboardMode: KeyboardMode,
        showNumberRow: Boolean,
        showSubHints: Boolean,
        flickUpSubHintEnabled: Boolean,
        glideTypingEnabled: Boolean,
        isSplitMode: Boolean,
        isShifted: Boolean,
        isCapsLock: Boolean,
        showKeyPreview: Boolean,
        isPasswordField: Boolean,
        inputMode: Int,
        imeAction: Int,
        keyHeightDp: Int,
        keyCornerDp: Int,
        keyFontSp: Int,
        keyFontStyle: Int,
        longPressDelayMs: Int
    ) {
        val layoutChanged = this.showNumberRow != showNumberRow ||
            this.keyboardMode != keyboardMode ||
            this.isSplitMode != isSplitMode ||
            this.keyHeightDp != keyHeightDp

        this.palette = palette
        this.keyboardMode = keyboardMode
        this.showNumberRow = showNumberRow
        this.showSubHints = showSubHints
        this.flickUpSubHintEnabled = flickUpSubHintEnabled
        this.glideTypingEnabled = glideTypingEnabled
        this.isSplitMode = isSplitMode
        this.isShifted = isShifted
        this.isCapsLock = isCapsLock
        this.showKeyPreview = showKeyPreview
        this.isPasswordField = isPasswordField
        this.inputMode = inputMode
        this.imeAction = imeAction
        this.keyHeightDp = keyHeightDp
        this.keyCornerDp = keyCornerDp
        this.keyFontSp = keyFontSp
        this.keyFontStyle = keyFontStyle
        this.longPressDelayMs = longPressDelayMs
        applyFontStyle(keyFontStyle)

        if (layoutChanged) {
            requestLayout()
            rebuildGeometry(width)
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

    private fun applyFontStyle(style: Int) {
        when (style) {
            1 -> { // Rounded / Light soft modern look
                textPaint.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                boldTextPaint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            2 -> { // High-contrast Bold
                textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                boldTextPaint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            3 -> { // Technical Monospace
                textPaint.typeface = Typeface.MONOSPACE
                boldTextPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            else -> { // ColorOS Clean Sans
                textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                boldTextPaint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            }
        }
    }

    fun updateDynamicHitbox(predictedKeys: Set<String>) {
        this.boostedHitboxKeys = predictedKeys
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val hasNumRow = showNumberRow && keyboardMode == KeyboardMode.QWERTY
        val numH = if (hasNumRow) dp(36f) + dp(4f) else 0f
        val rows = when (keyboardMode) {
            KeyboardMode.QWERTY -> KeyboardLayouts.qwertyRows.size
            KeyboardMode.SYMBOLS -> KeyboardLayouts.symbolRows.size
            KeyboardMode.SYMBOLS_EXTRA -> KeyboardLayouts.symbolExtraRows.size
            KeyboardMode.NUMPAD -> KeyboardLayouts.numpadRows.size
            KeyboardMode.T9 -> KeyboardLayouts.t9Rows.size
        }
        val rowH = if (keyboardMode == KeyboardMode.NUMPAD || keyboardMode == KeyboardMode.T9) dp((keyHeightDp + 6).toFloat()) else dp(keyHeightDp.toFloat())
        val gapY = dp(6f)
        val totalH = (paddingTop + paddingBottom + numH + rows * rowH + rows * gapY + dp(4f)).toInt()
        setMeasuredDimension(w, totalH)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGeometry(w)
    }

    private fun rebuildGeometry(totalWidth: Int) {
        drawnKeys.clear()
        letterCenterMap.clear()
        if (totalWidth <= 0) return

        val availWidth = (totalWidth - paddingLeft - paddingRight).toFloat()
        var topY = paddingTop.toFloat()
        val gapX = dp(5f)
        val gapY = dp(6f)
        val splitGap = if (isSplitMode && keyboardMode != KeyboardMode.NUMPAD && keyboardMode != KeyboardMode.T9) availWidth * 0.14f else 0f

        if (showNumberRow && keyboardMode == KeyboardMode.QWERTY) {
            val rowH = dp(36f)
            topY += dp(4f)
            layoutRow(KeyboardLayouts.numberRow, availWidth, topY, rowH, 0f, gapX, splitGap, isNumberRow = true)
            topY += rowH
        }

        val activeRows = when (keyboardMode) {
            KeyboardMode.QWERTY -> KeyboardLayouts.qwertyRows
            KeyboardMode.SYMBOLS -> KeyboardLayouts.symbolRows
            KeyboardMode.SYMBOLS_EXTRA -> KeyboardLayouts.symbolExtraRows
            KeyboardMode.NUMPAD -> KeyboardLayouts.numpadRows
            KeyboardMode.T9 -> KeyboardLayouts.t9Rows
        }
        val rowH = if (keyboardMode == KeyboardMode.NUMPAD || keyboardMode == KeyboardMode.T9) dp((keyHeightDp + 6).toFloat()) else dp(keyHeightDp.toFloat())
        activeRows.forEachIndexed { idx, row ->
            topY += gapY
            val inset = if (idx == 1 && keyboardMode == KeyboardMode.QWERTY && !isSplitMode) dp(14f) else 0f
            layoutRow(row, availWidth, topY, rowH, inset, gapX, splitGap, isNumberRow = false)
            topY += rowH
        }

        var wSum = 0f
        var wCnt = 0
        for (dk in drawnKeys) {
            if (!dk.isNumberRow && dk.spec.code.length == 1 && dk.spec.code[0].isLetter()) {
                val ch = dk.spec.code[0].lowercaseChar()
                letterCenterMap[ch] = GlideTypingDecoder.Point2D(dk.bounds.centerX(), dk.bounds.centerY())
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
        val splitIndex = keys.size / 2
        val usableWidth = availWidth - horizontalInset * 2f - gapX * (keys.size + 1) - (if (hasSplit) splitGap else 0f)
        var x = paddingLeft + horizontalInset + gapX
        keys.forEachIndexed { i, spec ->
            if (hasSplit && i == splitIndex) x += splitGap
            val kw = usableWidth * (spec.weight / totalWeight)
            drawnKeys.add(
                DrawnKey(
                    spec = spec,
                    bounds = RectF(x, topY, x + kw, topY + rowHeight),
                    isNumberRow = isNumberRow
                )
            )
            x += kw + gapX
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = palette ?: return
        val radius = dp(keyCornerDp.toFloat())
        val now = SystemClock.uptimeMillis()
        val activeByCode = activePointers.values.associateBy { it.key.spec.code }
        var needsNextFrame = false
        var singleDirtyKey: RectF? = null
        var activeAnimCount = 0

        for (dk in drawnKeys) {
            val r = dk.bounds
            val session = if (isGlideActive) null else activeByCode[dk.spec.code]
            val pressed = session != null
            val shiftActive = dk.spec.code == "SHIFT" && (isShifted || isCapsLock)
            val scale = computeSpringScale(dk.spec.code, now) {
                needsNextFrame = true
                activeAnimCount++
                singleDirtyKey = r
            }

            canvas.save()
            if (scale != 1f) {
                canvas.scale(scale, scale, r.centerX(), r.centerY())
            }

            shadowPaint.color = p.keyShadowColor
            canvas.drawRoundRect(r.left, r.top + dp(1.5f), r.right, r.bottom + dp(1.5f), radius, radius, shadowPaint)

            val topColor: Int
            val botColor: Int
            when {
                dk.spec.type == KeyType.ENTER -> {
                    topColor = if (pressed) p.keyAccentPressed else p.keyAccentStart
                    botColor = if (pressed) p.keyAccentPressed else p.keyAccentEnd
                }
                shiftActive -> {
                    topColor = p.activeShiftFill
                    botColor = p.keyAccentEnd
                }
                dk.spec.type == KeyType.SPECIAL -> {
                    topColor = if (pressed) p.keySpecialPressed else p.keySpecialTop
                    botColor = if (pressed) p.keySpecialPressed else p.keySpecialBottom
                }
                else -> {
                    topColor = if (pressed) p.keyNormalPressed else p.keyNormalTop
                    botColor = if (pressed) p.keyNormalPressed else p.keyNormalBottom
                }
            }
            fillPaint.shader = LinearGradient(
                r.left, r.top, r.left, r.bottom, topColor, botColor, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(r, radius, radius, fillPaint)

            // Liquid Glass upper specular sheen band
            val inset = dp(1.2f)
            glossRect.set(
                r.left + inset,
                r.top + inset,
                r.right - inset,
                r.top + r.height() * 0.44f
            )
            val glossTop = if (dk.spec.type == KeyType.ENTER || shiftActive) Color.argb(95, 255, 255, 255) else p.keyGlossTop
            val glossBot = if (dk.spec.type == KeyType.ENTER || shiftActive) Color.argb(8, 255, 255, 255) else p.keyGlossBottom
            glossPaint.shader = LinearGradient(
                glossRect.left, glossRect.top, glossRect.left, glossRect.bottom,
                glossTop, glossBot, Shader.TileMode.CLAMP
            )
            val innerR = (radius - inset).coerceAtLeast(4f)
            canvas.drawRoundRect(glossRect, innerR, innerR, glossPaint)

            if (session != null) {
                val glowR = (r.width().coerceAtLeast(r.height()) * 0.85f).coerceAtLeast(16f)
                glowPaint.shader = RadialGradient(
                    session.touchX.coerceIn(r.left, r.right),
                    session.touchY.coerceIn(r.top, r.bottom),
                    glowR,
                    p.specularGlowColor,
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(r, radius, radius, glowPaint)
            }

            borderPaint.shader = LinearGradient(
                r.left, r.top, r.left, r.bottom, p.keyBorderTop, p.keyBorderBottom, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(r, radius, radius, borderPaint)

            // Secondary subtle sub-hint in top-right corner of keycap
            if (showSubHints && keyboardMode == KeyboardMode.QWERTY && !dk.isNumberRow) {
                val hint = dk.spec.subHint
                if (hint != null) {
                    subHintPaint.color = p.subHintColor
                    canvas.drawText(hint, r.right - dp(4.5f), r.top + dp(11f), subHintPaint)
                }
            }

            // Primary key label
            val label = formatLabel(dk.spec.code)
            val paint = if (dk.spec.type == KeyType.ENTER || shiftActive || keyboardMode == KeyboardMode.NUMPAD) {
                boldTextPaint
            } else {
                textPaint
            }
            paint.color = when {
                dk.spec.type == KeyType.ENTER || shiftActive -> p.textOnAccent
                dk.spec.type == KeyType.SPACE -> p.textSecondary
                else -> p.textPrimary
            }
            paint.textSize = when {
                keyboardMode == KeyboardMode.NUMPAD && dk.spec.code.length == 1 -> sp((keyFontSp + 3).toFloat())
                dk.spec.type == KeyType.SPACE -> sp(12.5f)
                dk.spec.type == KeyType.ENTER && label.length > 2 -> sp(13.5f)
                dk.spec.code == "SYM" || dk.spec.code == "SYM2" || dk.spec.code == "ABC" -> sp(13.5f)
                dk.isNumberRow -> sp((keyFontSp - 4).coerceAtLeast(13).toFloat())
                else -> sp(keyFontSp.toFloat())
            }
            if (keyboardMode == KeyboardMode.T9 && dk.spec.code.startsWith("T9_")) {
                paint.textSize = sp((keyFontSp + 1).toFloat())
                val numY = r.centerY() - dp(3f)
                canvas.drawText(label, r.centerX(), numY, paint)
                val letters = dk.spec.subHint.orEmpty()
                if (letters.isNotEmpty()) {
                    subHintPaint.textAlign = Paint.Align.CENTER
                    subHintPaint.textSize = sp(10.5f)
                    subHintPaint.color = p.textSecondary
                    canvas.drawText(letters, r.centerX(), r.bottom - dp(7f), subHintPaint)
                    subHintPaint.textAlign = Paint.Align.RIGHT
                    subHintPaint.textSize = sp(9.5f)
                }
            } else {
                val textY = r.centerY() - (paint.descent() + paint.ascent()) / 2f
                canvas.drawText(label, r.centerX(), textY, paint)
            }
            canvas.restore()
        }

        // Draw luminous liquid light trail while Glide Typing or fading out
        if (glideTrail.isNotEmpty()) {
            val trailAlive = drawLiquidGlideTrail(canvas, p, now)
            if (trailAlive) needsNextFrame = true
        }

        if (needsNextFrame) {
            if (glideTrail.isEmpty() && activeAnimCount == 1 && singleDirtyKey != null) {
                val pad = dp(4f).toInt()
                dirtyRect.set(
                    (singleDirtyKey!!.left - pad).toInt(),
                    (singleDirtyKey!!.top - pad).toInt(),
                    (singleDirtyKey!!.right + pad).toInt(),
                    (singleDirtyKey!!.bottom + pad).toInt()
                )
                @Suppress("DEPRECATION")
                postInvalidateOnAnimation(dirtyRect.left, dirtyRect.top, dirtyRect.right, dirtyRect.bottom)
            } else {
                postInvalidateOnAnimation()
            }
        }
    }

    private fun drawLiquidGlideTrail(canvas: Canvas, p: GlassPalette, now: Long): Boolean {
        val ttl = 230L
        glideTrail.removeAll { now - it.timeMs > ttl }
        if (glideTrail.size < 2) return glideTrail.isNotEmpty()

        val baseColor = p.glideTrailColor
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)

        for (i in 1 until glideTrail.size) {
            val a = glideTrail[i - 1]
            val c = glideTrail[i]
            val progress = i.toFloat() / glideTrail.size.toFloat()
            val ageFactor = (1f - ((now - c.timeMs).toFloat() / ttl.toFloat())).coerceIn(0f, 1f)
            val widthPx = dp(2.5f + 7.5f * progress) * ageFactor

            trailPath.reset()
            trailPath.moveTo(a.x, a.y)
            trailPath.lineTo(c.x, c.y)

            trailOuterPaint.strokeWidth = widthPx * 1.65f
            trailOuterPaint.color = Color.argb((125 * progress * ageFactor).toInt().coerceIn(0, 255), r, g, b)
            canvas.drawPath(trailPath, trailOuterPaint)

            trailCorePaint.strokeWidth = widthPx * 0.6f
            trailCorePaint.color = Color.argb((235 * progress * ageFactor).toInt().coerceIn(0, 255), 255, 255, 255)
            canvas.drawPath(trailPath, trailCorePaint)
        }
        return true
    }

    private fun computeSpringScale(code: String, now: Long, onActive: () -> Unit): Float {
        val st = springStates[code] ?: return 1f
        val elapsed = (now - st.startTimeMs).coerceAtLeast(0L)
        if (elapsed >= st.durationMs) {
            if (st.toScale == 1f) springStates.remove(code)
            return st.toScale
        }
        onActive()
        val t = elapsed.toFloat() / st.durationMs.toFloat()
        val eased = 1f - (1f - t) * (1f - t) * (1f - t)
        return st.fromScale + (st.toScale - st.fromScale) * eased
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val actionIndex = event.actionIndex
        val pointerId = event.getPointerId(actionIndex)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val now = SystemClock.uptimeMillis()
                val ultraFastTyping = (now - lastKeyDownTimeMs) < 125L // >8 keys/sec
                lastKeyDownTimeMs = now

                val x = event.getX(actionIndex)
                val y = event.getY(actionIndex)
                val hit = findKeySmart(x, y) ?: return true

                // Guard against accidental palm/thumb-edge micro-bounce on the exact same letter within 42ms
                if (hit.spec.type == KeyType.NORMAL &&
                    hit.spec.code == lastTappedKeyCode &&
                    (now - lastTappedKeyTimeMs) < 42L
                ) {
                    return true
                }
                lastTappedKeyCode = hit.spec.code
                lastTappedKeyTimeMs = now

                if (activePointers.isNotEmpty() && hit.spec.type == KeyType.NORMAL) {
                    val toFlush = activePointers.entries.filter {
                        !it.value.isDragging && !it.value.longPressTriggered && it.value.key.spec.type == KeyType.NORMAL
                    }
                    for ((oldId, oldSession) in toFlush) {
                        cancelRunnable(oldSession)
                        activePointers.remove(oldId)
                        if (!ultraFastTyping) triggerReleaseSpring(oldSession.key.spec.code)
                        lastKeyTapCommitMs = now
                        callback?.onKeyTap(oldSession.key.spec.code)
                    }
                }

                val session = PointerSession(hit, x, y, x, x, y)
                activePointers[pointerId] = session
                if (!ultraFastTyping) {
                    springStates[hit.spec.code] = SpringState(now, 1f, 0.94f, 55L)
                }

                val hapticType = if (hit.spec.type == KeyType.NORMAL) {
                    HapticFeedbackEngine.Intensity.LETTER
                } else {
                    HapticFeedbackEngine.Intensity.SPECIAL
                }
                callback?.onHaptic(hapticType)
                val soundType = when (hit.spec.code) {
                    "SPACE" -> GlassSoundEngine.ToneType.SPACE
                    "DEL" -> GlassSoundEngine.ToneType.DELETE
                    "SHIFT", "ENTER", "SYM", "SYM2", "ABC" -> GlassSoundEngine.ToneType.SPECIAL
                    else -> GlassSoundEngine.ToneType.LETTER
                }
                callback?.onKeySound(soundType)

                if (showKeyPreview && hit.spec.type == KeyType.NORMAL && !isPasswordField && keyboardMode != KeyboardMode.NUMPAD && keyboardMode != KeyboardMode.T9) {
                    showSingleKeyPreview(hit, formatLabel(hit.spec.code))
                }

                scheduleLongPressOrRepeat(session)
                invalidateKeyBounds(hit.bounds)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val now = SystemClock.uptimeMillis()
                val inRapidTapBurst = (now - lastKeyTapCommitMs) < 240L
                var needsRedraw = false

                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    val session = activePointers[id] ?: continue
                    val x = event.getX(i)
                    val y = event.getY(i)
                    session.touchX = x
                    session.touchY = y
                    val deltaStep = x - session.lastMoveX
                    val totalDeltaX = x - session.downX
                    val totalDist = hypot(x - session.downX, y - session.downY)

                    if (session.key.spec.code == "SPACE" && abs(deltaStep) > dp(13f)) {
                        session.isDragging = true
                        cancelRunnable(session)
                        callback?.onSpaceTrackpadStep(if (deltaStep > 0) 1 else -1)
                        callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
                        session.lastMoveX = x
                        needsRedraw = true
                    } else if (session.key.spec.code == "DEL" && session.downX - x > dp(24f)) {
                        session.isDragging = true
                        cancelRunnable(session)
                        val wholeWord = (session.downX - x) > dp(74f)
                        callback?.onBackspaceSwipeDelete(wholeWord)
                        callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
                        session.downX = x
                        needsRedraw = true
                    } else if (session.longPressTriggered && popupViews.isNotEmpty()) {
                        updatePopupSelection(totalDeltaX)
                    } else if (
                        flickUpSubHintEnabled &&
                        !inRapidTapBurst &&
                        !isGlideActive &&
                        !session.longPressTriggered &&
                        !session.isDragging &&
                        keyboardMode == KeyboardMode.QWERTY &&
                        !session.key.isNumberRow &&
                        session.key.spec.subHint != null &&
                        (session.downY - y) > session.key.bounds.height() * 0.92f &&
                        abs(session.downY - y) > abs(x - session.downX) * 2.1f
                    ) {
                        session.isDragging = true
                        cancelRunnable(session)
                        dismissPopup()
                        val rawHint = session.key.spec.subHint!!
                        val outHint = if ((isShifted || isCapsLock) && rawHint.length == 1 && rawHint[0].isLetter()) {
                            rawHint.uppercase()
                        } else rawHint
                        callback?.onHaptic(HapticFeedbackEngine.Intensity.LONG_PRESS)
                        callback?.onFlickUpSubHint(outHint)
                        needsRedraw = true
                    } else if (
                        glideTypingEnabled &&
                        !isPasswordField &&
                        keyboardMode == KeyboardMode.QWERTY &&
                        !session.longPressTriggered &&
                        !session.key.isNumberRow &&
                        session.key.spec.code.length == 1 &&
                        session.key.spec.code[0].isLetter() &&
                        (
                            (isGlideActive && id == glidePointerId) ||
                            (!isGlideActive && !inRapidTapBurst && activePointers.size == 1 && totalDist > averageLetterKeyWidth * 1.45f)
                        )
                    ) {
                        if (!isGlideActive) {
                            isGlideActive = true
                            glidePointerId = id
                            session.isDragging = true
                            cancelRunnable(session)
                            dismissPopup()
                            glideTrail.clear()
                            glideVisitedKeys.clear()
                            glidePoints2D.clear()
                            glideVisitedKeys.add(session.key.spec.code[0].lowercaseChar())
                            glidePoints2D.add(GlideTypingDecoder.Point2D(session.downX, session.downY))
                            glideTrail.add(TrailPoint(session.downX, session.downY, now))
                        }
                        glideTrail.add(TrailPoint(x, y, now))
                        if (glideTrail.size > 64) glideTrail.removeAt(0)
                        glidePoints2D.add(GlideTypingDecoder.Point2D(x, y))
                        val over = drawnKeys.firstOrNull {
                            !it.isNumberRow && it.spec.code.length == 1 && it.spec.code[0].isLetter() && it.bounds.contains(x, y)
                        }
                        if (over != null) {
                            val ch = over.spec.code[0].lowercaseChar()
                            if (glideVisitedKeys.lastOrNull() != ch) {
                                glideVisitedKeys.add(ch)
                            }
                        }
                        needsRedraw = true
                    }
                }
                if (needsRedraw) invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val nowUp = SystemClock.uptimeMillis()
                val session = activePointers.remove(pointerId)
                if (isGlideActive && pointerId == glidePointerId) {
                    isGlideActive = false
                    glidePointerId = -1
                    // Require at least 3 distinct visited keys so short 2-key thumb slips (j->u)
                    // NEVER trigger random 2-letter words like "iu" / "lu" / "ki"!
                    if (glideVisitedKeys.size >= 3) {
                        callback?.onGlideSwipeCompleted(
                            visitedKeys = ArrayList(glideVisitedKeys),
                            pathPoints = ArrayList(glidePoints2D),
                            keyCenters = HashMap(letterCenterMap),
                            keyUnitWidth = averageLetterKeyWidth
                        )
                    } else {
                        glideTrail.clear()
                        if (session != null) {
                            lastKeyTapCommitMs = nowUp
                            callback?.onKeyTap(session.key.spec.code)
                        }
                    }
                    invalidate()
                    return true
                }

                if (session != null) {
                    cancelRunnable(session)
                    val fast = (nowUp - lastKeyDownTimeMs) < 125L
                    if (!fast) triggerReleaseSpring(session.key.spec.code)
                    if (session.longPressTriggered && popupValues.isNotEmpty()) {
                        val chosen = popupValues[selectedPopupIdx.coerceIn(0, popupValues.lastIndex)]
                        lastKeyTapCommitMs = nowUp
                        callback?.onLongPressVariantSelected(chosen)
                    } else if (!session.longPressTriggered && !session.isDragging) {
                        lastKeyTapCommitMs = nowUp
                        callback?.onKeyTap(session.key.spec.code)
                    }
                    invalidateKeyBounds(session.key.bounds)
                }
                if (activePointers.isEmpty()) dismissPopup()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                isGlideActive = false
                glidePointerId = -1
                glideTrail.clear()
                activePointers.values.forEach {
                    cancelRunnable(it)
                    triggerReleaseSpring(it.key.spec.code)
                }
                activePointers.clear()
                dismissPopup()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun invalidateKeyBounds(r: RectF) {
        val pad = dp(5f).toInt()
        @Suppress("DEPRECATION")
        invalidate((r.left - pad).toInt(), (r.top - pad).toInt(), (r.right + pad).toInt(), (r.bottom + pad).toInt())
    }

    private fun triggerReleaseSpring(code: String) {
        springStates[code] = SpringState(SystemClock.uptimeMillis(), 0.94f, 1f, 75L)
    }

    private fun findKeySmart(x: Float, y: Float): DrawnKey? {
        val exact = drawnKeys.firstOrNull { it.bounds.contains(x, y) }
        if (exact != null && boostedHitboxKeys.isEmpty()) return exact

        if (exact != null && exact.spec.type == KeyType.NORMAL) {
            val edgeMargin = exact.bounds.width() * 0.16f
            val nearEdge = (x - exact.bounds.left) < edgeMargin || (exact.bounds.right - x) < edgeMargin
            if (!nearEdge || exact.spec.code.lowercase() in boostedHitboxKeys) {
                return exact
            }
        }

        return drawnKeys.minByOrNull { dk ->
            val dx = (x - dk.bounds.centerX())
            val dy = (y - dk.bounds.centerY()) * 1.45f
            val dist = hypot(dx, dy)
            val boost = if (dk.spec.code.lowercase() in boostedHitboxKeys) 0.82f else 1.0f
            dist * boost
        }
    }

    private fun scheduleLongPressOrRepeat(session: PointerSession) {
        val code = session.key.spec.code
        if (code == "DEL") {
            val repeater = object : Runnable {
                override fun run() {
                    session.longPressTriggered = true
                    callback?.onBackspaceRepeatDelete()
                    callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
                    handler.postDelayed(this, 68L)
                }
            }
            session.pendingRunnable = repeater
            handler.postDelayed(repeater, (longPressDelayMs + 50).toLong())
            return
        }

        val variants = KeyboardLayouts.longPressVariants[code.lowercase()] ?: return
        val lpRunnable = Runnable {
            if (isGlideActive) return@Runnable
            session.longPressTriggered = true
            callback?.onHaptic(HapticFeedbackEngine.Intensity.LONG_PRESS)
            showLongPressPopup(session.key, variants)
        }
        session.pendingRunnable = lpRunnable
        handler.postDelayed(lpRunnable, longPressDelayMs.toLong())
    }

    private fun cancelRunnable(session: PointerSession) {
        session.pendingRunnable?.let { handler.removeCallbacks(it) }
        session.pendingRunnable = null
    }

    private fun showSingleKeyPreview(key: DrawnKey, label: String) {
        dismissPopup()
        if (windowToken == null) return
        val box = LinearLayout(context).apply {
            setBackgroundResource(R.drawable.popup_bubble)
            gravity = Gravity.CENTER
            val tv = TextView(context).apply {
                text = label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12f).toInt(), dp(3f).toInt(), dp(12f).toInt(), dp(3f).toInt())
            }
            addView(tv)
        }
        val loc = IntArray(2)
        getLocationInWindow(loc)
        val px = (loc[0] + key.bounds.centerX() - dp(24f)).toInt()
        val py = (loc[1] + key.bounds.top - dp(58f)).toInt()
        try {
            popupWindow = PopupWindow(box, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, false).apply {
                isClippingEnabled = false
                showAtLocation(this@LiquidGlassKeyboardView, Gravity.NO_GRAVITY, px, py)
            }
        } catch (_: Exception) {
            popupWindow = null
        }
    }

    private fun showLongPressPopup(key: DrawnKey, variants: List<String>) {
        dismissPopup()
        if (windowToken == null) return
        val box = LinearLayout(context).apply {
            setBackgroundResource(R.drawable.popup_bubble)
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6f).toInt(), dp(4f).toInt(), dp(6f).toInt(), dp(4f).toInt())
        }
        popupViews.clear()
        popupValues = variants.map { if ((isShifted || isCapsLock) && it.length == 1 && it[0].isLetter()) it.uppercase() else it }
        selectedPopupIdx = 0

        popupValues.forEachIndexed { idx, v ->
            val tv = TextView(context).apply {
                text = v
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(if (idx == 0) Color.parseColor("#1874F8") else Color.WHITE)
                setBackgroundColor(if (idx == 0) Color.WHITE else Color.TRANSPARENT)
                setPadding(dp(9f).toInt(), dp(4f).toInt(), dp(9f).toInt(), dp(4f).toInt())
            }
            popupViews.add(tv)
            box.addView(tv)
        }

        val loc = IntArray(2)
        getLocationInWindow(loc)
        val estWidth = dp(34f * popupValues.size)
        val px = (loc[0] + key.bounds.centerX() - estWidth / 2f).toInt()
            .coerceIn(dp(8f).toInt(), (width - estWidth - dp(8f)).toInt().coerceAtLeast(8))
        val py = (loc[1] + key.bounds.top - dp(60f)).toInt()
        try {
            popupWindow = PopupWindow(box, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, false).apply {
                isClippingEnabled = false
                showAtLocation(this@LiquidGlassKeyboardView, Gravity.NO_GRAVITY, px, py)
            }
        } catch (_: Exception) {
            popupWindow = null
        }
    }

    private fun updatePopupSelection(totalDeltaX: Float) {
        val step = dp(30f).coerceAtLeast(1f)
        val idx = (totalDeltaX / step).toInt().coerceIn(0, popupViews.lastIndex)
        if (idx != selectedPopupIdx) {
            selectedPopupIdx = idx
            callback?.onHaptic(HapticFeedbackEngine.Intensity.GESTURE_TICK)
            popupViews.forEachIndexed { i, tv ->
                val active = i == selectedPopupIdx
                tv.setTextColor(if (active) Color.parseColor("#1874F8") else Color.WHITE)
                tv.setBackgroundColor(if (active) Color.WHITE else Color.TRANSPARENT)
            }
        }
    }

    fun dismissPopup() {
        try {
            popupWindow?.dismiss()
        } catch (_: Exception) {
        }
        popupWindow = null
        popupViews.clear()
        popupValues = emptyList()
    }

    private fun formatLabel(code: String): String = when (code) {
        "SHIFT" -> when {
            isCapsLock -> "⇪"
            isShifted -> "⬆"
            else -> "⇧"
        }
        "DEL" -> "⌫"
        "SYM" -> "?123"
        "SYM2" -> "=\\<"
        "T9_1" -> "1"
        "T9_2" -> "2"
        "T9_3" -> "3"
        "T9_4" -> "4"
        "T9_5" -> "5"
        "T9_6" -> "6"
        "T9_7" -> "7"
        "T9_8" -> "8"
        "T9_9" -> "9"
        "SPACE" -> when (inputMode) {
            0 -> "Tiếng Việt · Telex"
            1 -> "Tiếng Việt · VNI"
            else -> "English · ColorOS 17"
        }
        "ENTER" -> when (imeAction) {
            EditorInfo.IME_ACTION_SEARCH -> "Tìm"
            EditorInfo.IME_ACTION_SEND -> "Gửi"
            EditorInfo.IME_ACTION_GO -> "Đi"
            EditorInfo.IME_ACTION_NEXT -> "Tiếp"
            EditorInfo.IME_ACTION_DONE -> "Xong"
            else -> "↵"
        }
        else -> if ((isShifted || isCapsLock) && code.length == 1 && code[0].isLetter()) {
            code.uppercase()
        } else code
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
