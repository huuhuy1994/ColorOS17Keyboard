package com.example.coloros17ime.ui.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import com.example.coloros17ime.ui.theme.GlassPalette
import com.example.coloros17ime.ui.theme.LiquidGlass
import com.example.coloros17ime.ui.theme.LiquidScene
import com.example.coloros17ime.ui.theme.LiquidStyle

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

    /** Khung chứa bàn phím; lớp phủ không báo cho drawable biết nó đang nằm trong khung nào. */
    var host: android.view.View? = null
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cell = RectF()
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
        val radius = if (isChoosing) box.height() / 2 else minOf(17f * density, box.height() / 2)
        val glow = LiquidStyle.alpha(if (p.isDark) p.glideTrailColor else p.keyAccentStart, if (p.isDark) 0.55f else 0.30f)
        shadowPaint.color = Color.argb(if (p.isDark) 90 else 34, 0, 10, 40)
        canvas.drawRoundRect(box.left - density, box.top + density, box.right + density, box.bottom + 3f * density, radius, radius, shadowPaint)
        LiquidGlass.draw(
            canvas, if (p.clear) null else host ?: LiquidScene.hostOf(this), box, radius,
            if (p.isDark) Color.argb(if (p.clear) 224 else 198, 84, 106, 160) else Color.argb(if (p.clear) 236 else 214, 255, 255, 255),
            if (p.isDark) Color.argb(if (p.clear) 224 else 206, 48, 66, 116) else Color.argb(if (p.clear) 236 else 196, 240, 246, 255),
            glow, density, p.isDark, 1.4f, 1.1f
        )

        textPaint.textSize = textSizePx
        val baseline = box.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        cells.forEachIndexed { i, label ->
            val slot = if (reversed) cells.lastIndex - i else i
            val cx = box.left + cellWidth * (slot + 0.5f)
            val selected = isChoosing && i == selectedIndex
            if (selected) {
                val inset = 4f * density
                cell.set(cx - cellWidth / 2f + inset / 2f, box.top + inset, cx + cellWidth / 2f - inset / 2f, box.bottom - inset)
                LiquidGlass.draw(canvas, null, cell, cell.height() / 2f, LiquidStyle.mix(p.keyAccentStart, Color.WHITE, 0.14f), p.keyAccentEnd, 0, density, true)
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
