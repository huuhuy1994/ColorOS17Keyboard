package com.example.coloros17ime.ui.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
import com.example.coloros17ime.ui.theme.KeyGlass
import com.example.coloros17ime.ui.theme.LiquidGlass
import com.example.coloros17ime.ui.theme.LiquidStyle

/** Thanh kéo là một viên kính lớn: tên bên trái, mức bên phải, phần đã chọn sáng lên. */
@SuppressLint("ViewConstructor")
class GlassSlider(
    context: Context,
    private val g: KeyGlass,
    private val title: String,
    value: Int,
    private val onChange: (Int) -> Unit,
    private val onDone: () -> Unit
) : View(context) {
    private var value = value.coerceIn(0, 100)
    private val dark = g.palette.isDark
    private val box = RectF()
    private val grip = RectF()
    private val shape = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) Color.argb(74, 255, 255, 255) else LiquidStyle.alpha(g.ink, 0.20f) }
    private val gripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) Color.argb(225, 255, 255, 255) else Color.argb(170, 24, 36, 58) }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = g.palette.textPrimary
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15.5f, resources.displayMetrics)
        if (g.palette.clear) setShadowLayer(3f * g.density, 0f, 0.5f * g.density, g.shadow)
    }

    init {
        isFocusable = true
        contentDescription = title
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onDraw(canvas: Canvas) {
        val d = g.density
        box.set(d, d, width - d, height - d)
        val r = box.height() / 2f
        LiquidGlass.draw(canvas, if (g.palette.clear) null else this, box, r, g.top, g.bottom, g.glow, d, dark, 1f, g.shine)
        val x = box.left + box.width() * value / 100f
        shape.rewind(); shape.addRoundRect(box, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(shape)
        canvas.drawRect(box.left, box.top, x, box.bottom, fill)
        canvas.restore()
        // Vạch tay nắm ẩn đi khi sắp đè lên tên hoặc con số
        val gx = x - 9f * d
        if (gx > box.left + 30f * d + ink.measureText(title) && gx < box.right - 30f * d - ink.measureText("100%")) {
            grip.set(gx - 1.6f * d, box.centerY() - box.height() * 0.2f, gx + 1.6f * d, box.centerY() + box.height() * 0.2f)
            canvas.drawRoundRect(grip, 2f * d, 2f * d, gripPaint)
        }
        val y = box.centerY() - (ink.ascent() + ink.descent()) / 2f
        ink.textAlign = Paint.Align.LEFT
        canvas.drawText(title, box.left + 20f * d, y, ink)
        ink.textAlign = Paint.Align.RIGHT
        canvas.drawText("$value%", box.right - 20f * d, y, ink)
    }

    private fun move(x: Float) = set((((x - box.left) / box.width().coerceAtLeast(1f)) * 100f).toInt())

    private fun set(next: Int) {
        val v = next.coerceIn(0, 100)
        if (v == value) return
        value = v
        invalidate()
        onChange(v)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); move(event.x) }
            MotionEvent.ACTION_MOVE -> move(event.x)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onDone()
        }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = SeekBar::class.java.name
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, value.toFloat())
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val step = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 5
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -5
            else -> return super.performAccessibilityAction(action, arguments)
        }
        set(value + step)
        onDone()
        return true
    }
}
