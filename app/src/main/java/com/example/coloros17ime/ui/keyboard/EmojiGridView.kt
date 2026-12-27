package com.example.coloros17ime.ui.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View

/**
 * Draws a whole emoji category in one view. Hundreds of TextViews would make the panel slow to open.
 * Lives inside a ScrollView; a scroll arrives as ACTION_CANCEL, so it never counts as a tap.
 */
internal class EmojiGridView(
    context: Context,
    private val items: List<String>,
    private val minCellWidthDp: Float,
    private val cellHeightDp: Float,
    private val textSizeDp: Float,
    textColor: Int,
    highlightColor: Int,
    private val onPick: (String) -> Unit
) : View(context) {

    private val density = resources.displayMetrics.density
    private var columns = 8
    private var pressedIndex = -1
    private val clip = Rect()
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = highlightColor }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = textColor
    }

    private val cellHeight: Float get() = cellHeightDp * density
    private val rowCount: Int get() = (items.size + columns - 1) / columns

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        columns = (w / (minCellWidthDp * density)).toInt().coerceAtLeast(1)
        setMeasuredDimension(w, (rowCount * cellHeight).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (items.isEmpty() || width == 0) return
        val cw = width.toFloat() / columns
        var first = 0
        var last = rowCount - 1
        if (canvas.getClipBounds(clip)) {
            first = (clip.top / cellHeight).toInt().coerceIn(0, last)
            last = (clip.bottom / cellHeight).toInt().coerceIn(first, last)
        }
        for (row in first..last) {
            for (col in 0 until columns) {
                val i = row * columns + col
                if (i >= items.size) return
                val left = col * cw
                val top = row * cellHeight
                if (i == pressedIndex) {
                    val pad = 2f * density
                    canvas.drawRoundRect(
                        left + pad, top + pad, left + cw - pad, top + cellHeight - pad,
                        10f * density, 10f * density, highlightPaint
                    )
                }
                textPaint.textSize = textSizeDp * density
                val textW = textPaint.measureText(items[i])
                if (textW > cw * 0.94f) textPaint.textSize *= cw * 0.94f / textW
                val baseline = top + cellHeight / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText(items[i], left + cw / 2f, baseline, textPaint)
            }
        }
    }

    private fun indexAt(x: Float, y: Float): Int {
        if (width == 0 || x < 0f || y < 0f || x >= width) return -1
        val i = (y / cellHeight).toInt() * columns + (x / (width.toFloat() / columns)).toInt()
        return if (i in items.indices) i else -1
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> setPressedIndex(indexAt(event.x, event.y))
            MotionEvent.ACTION_UP -> {
                val i = indexAt(event.x, event.y)
                val picked = i >= 0 && i == pressedIndex
                setPressedIndex(-1)
                if (picked) {
                    performClick()
                    onPick(items[i])
                }
            }
            MotionEvent.ACTION_CANCEL -> setPressedIndex(-1)
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun setPressedIndex(i: Int) {
        if (i == pressedIndex) return
        pressedIndex = i
        invalidate()
    }
}
