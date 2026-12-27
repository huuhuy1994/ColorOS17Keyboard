package com.example.coloros17ime.ui.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * Shift, backspace and enter drawn as vectors. The font glyphs used before (⬆ ⇪ ⌫ ↵) had a different
 * size and weight on every phone.
 */
internal class KeyIconPainter {
    enum class Icon { SHIFT_OFF, SHIFT_ON, CAPS_LOCK, BACKSPACE, ENTER }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    // All paths live in a 24 x 24 box
    private val shiftPath = Path().apply {
        moveTo(12f, 3.6f); lineTo(3.8f, 12.2f); lineTo(8.2f, 12.2f); lineTo(8.2f, 18.6f)
        lineTo(15.8f, 18.6f); lineTo(15.8f, 12.2f); lineTo(20.2f, 12.2f); close()
    }
    private val backspacePath = Path().apply {
        moveTo(8.6f, 5.4f); lineTo(19f, 5.4f); quadTo(21f, 5.4f, 21f, 7.4f); lineTo(21f, 16.6f)
        quadTo(21f, 18.6f, 19f, 18.6f); lineTo(8.6f, 18.6f); lineTo(2.8f, 12f); close()
        moveTo(11.6f, 9.4f); lineTo(16.8f, 14.6f)
        moveTo(16.8f, 9.4f); lineTo(11.6f, 14.6f)
    }
    private val enterPath = Path().apply {
        moveTo(19.4f, 6.2f); lineTo(19.4f, 11f); quadTo(19.4f, 13f, 17.4f, 13f); lineTo(5f, 13f)
        moveTo(9f, 8.8f); lineTo(4.8f, 13f); lineTo(9f, 17.2f)
    }

    fun draw(canvas: Canvas, icon: Icon, centerX: Float, centerY: Float, sizePx: Float, color: Int) {
        val saved = canvas.save()
        val scale = sizePx / 24f
        canvas.translate(centerX - sizePx / 2f, centerY - sizePx / 2f)
        canvas.scale(scale, scale)
        stroke.color = color
        fill.color = color
        when (icon) {
            Icon.SHIFT_OFF -> canvas.drawPath(shiftPath, stroke)
            Icon.SHIFT_ON -> {
                canvas.drawPath(shiftPath, fill)
                canvas.drawPath(shiftPath, stroke)
            }
            Icon.CAPS_LOCK -> {
                canvas.drawPath(shiftPath, fill)
                canvas.drawPath(shiftPath, stroke)
                canvas.drawLine(7.4f, 22.2f, 16.6f, 22.2f, stroke)
            }
            Icon.BACKSPACE -> canvas.drawPath(backspacePath, stroke)
            Icon.ENTER -> canvas.drawPath(enterPath, stroke)
        }
        canvas.restoreToCount(saved)
    }
}
