package com.example.coloros17ime.ui.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import com.example.coloros17ime.ui.theme.GlassPalette

/**
 * Key preview bubble and long-press choices, drawn in the overlay of the keyboard itself.
 * The old version opened a new system window for every key press, which cost several milliseconds
 * per letter and could flicker.
 */
internal class KeyPopupDrawable(private val density: Float) : Drawable() {

    private val box = RectF()
    private var cells: List<String> = emptyList()
    private var cellWidth = 0f
    /** Choices run right-to-left when the key sits near the right edge. */
    private var reversed = false
    private var textSizePx = 0f
    private var palette: GlassPalette? = null

    var selectedIndex = 0
        private set
    val isChoosing: Boolean get() = cells.size > 1
    val isVisibleNow: Boolean get() = cells.isNotEmpty()
    val values: List<String> get() = cells

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    fun showPreview(label: String, key: RectF, hostWidth: Float, palette: GlassPalette) {
        val w = maxOf(key.width() + 10f * density, 44f * density)
        val h = maxOf(44f * density, key.height() * 1.05f)
        place(listOf(label), w, h, key.centerX() - w / 2f, key, hostWidth, palette)
        textSizePx = h * 0.52f
        reversed = false
        selectedIndex = 0
    }

    fun showChoices(values: List<String>, key: RectF, hostWidth: Float, palette: GlassPalette) {
        val margin = 4f * density
        val widest = values.maxOf { it.length }
        val wanted = if (widest > 2) 52f * density else 40f * density
        val cw = minOf(wanted, (hostWidth - margin * 2f) / values.size)
        val total = cw * values.size
        val h = 46f * density
        // First choice right above the finger, the rest towards the side that has room
        val rightward = key.centerX() - cw / 2f
        reversed = rightward + total > hostWidth - margin && key.centerX() > hostWidth / 2f
        val left = if (reversed) key.centerX() + cw / 2f - total else rightward
        cellWidth = cw
        place(values, total, h, left, key, hostWidth, palette)
        textSizePx = minOf(h * 0.46f, if (widest > 2) 15f * density else 21f * density)
        selectedIndex = 0
    }

    private fun place(
        values: List<String>, w: Float, h: Float, left: Float, key: RectF, hostWidth: Float, palette: GlassPalette
    ) {
        this.palette = palette
        cells = values
        if (values.size == 1) cellWidth = w
        val margin = 3f * density
        val x = left.coerceIn(margin, maxOf(margin, hostWidth - w - margin))
        val y = maxOf(density, key.top - h - 4f * density)
        box.set(x, y, x + w, y + h)
        val pad = 6f * density
        setBounds((x - pad).toInt(), (y - pad).toInt(), (x + w + pad).toInt() + 1, (y + h + pad).toInt() + 1)
        invalidateSelf()
    }

    /**
     * Follows the finger relative to where it landed, so a wide landscape key does not start on the
     * second choice. Returns true when the highlighted choice changed.
     */
    fun selectByOffset(dx: Float): Boolean {
        if (!isChoosing || cellWidth <= 0f) return false
        val firstSlot = if (reversed) cells.lastIndex else 0
        val slot = kotlin.math.floor(firstSlot + 0.5f + dx / cellWidth).toInt().coerceIn(0, cells.lastIndex)
        val idx = if (reversed) cells.lastIndex - slot else slot
        if (idx == selectedIndex) return false
        selectedIndex = idx
        invalidateSelf()
        return true
    }

    fun clear() {
        if (cells.isEmpty()) return
        cells = emptyList()
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val p = palette ?: return
        if (cells.isEmpty()) return
        val radius = minOf(16f * density, box.height() / 2)
        shadowPaint.color = Color.argb(if (p.isDark) 120 else 46, 0, 0, 0)
        canvas.drawRoundRect(
            box.left - density, box.top + density, box.right + density, box.bottom + 3f * density,
            radius, radius, shadowPaint
        )
        fillPaint.shader = LinearGradient(
            0f, box.top, 0f, box.bottom,
            if (p.isDark) Color.argb(246, 84, 98, 124) else Color.argb(252, 255, 255, 255),
            if (p.isDark) Color.argb(240, 54, 65, 87) else Color.argb(244, 238, 244, 253), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(box, radius, radius, fillPaint)
        val bright = if (p.isDark) Color.argb(200, 255, 255, 255) else Color.WHITE
        val dim = if (p.isDark) Color.argb(36, 255, 255, 255) else Color.argb(96, 120, 146, 184)
        borderPaint.shader = LinearGradient(
            box.left, box.top, box.right, box.bottom, intArrayOf(bright, dim, dim, bright), floatArrayOf(0f, 0.4f, 0.65f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(box, radius, radius, borderPaint)

        textPaint.textSize = textSizePx
        val baseline = box.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        cells.forEachIndexed { i, label ->
            val slot = if (reversed) cells.lastIndex - i else i
            val cx = box.left + cellWidth * (slot + 0.5f)
            val selected = isChoosing && i == selectedIndex
            if (selected) {
                selectedPaint.color = p.keyAccentStart
                val inset = 4f * density
                canvas.drawRoundRect(
                    cx - cellWidth / 2f + inset / 2f, box.top + inset, cx + cellWidth / 2f - inset / 2f, box.bottom - inset,
                    13f * density, 13f * density, selectedPaint
                )
                canvas.drawRoundRect(
                    cx - cellWidth / 2f + inset / 2f, box.top + inset, cx + cellWidth / 2f - inset / 2f, box.bottom - inset,
                    13f * density, 13f * density, borderPaint
                )
            }
            textPaint.color = when {
                selected -> p.textOnAccent
                p.isDark -> Color.WHITE
                else -> Color.rgb(19, 27, 42)
            }
            canvas.drawText(label, cx, baseline, textPaint)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
