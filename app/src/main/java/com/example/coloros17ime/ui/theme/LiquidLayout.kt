package com.example.coloros17ime.ui.theme

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import kotlin.math.max

/**
 * Lưới ô kính: con được [setHalf] chiếm nửa hàng, còn lại chiếm cả hàng. Ô lẻ cuối hàng tự giãn ra hết chiều ngang.
 * Kế thừa LinearLayout dọc nên mã cũ thêm con như thường; chỉ cách xếp là khác.
 */
class BentoLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    var gapPx = (12f * resources.displayMetrics.density).toInt()

    init { orientation = VERTICAL; setWillNotDraw(false) }

    private fun half(v: View) = v in halves
    private fun isRow(v: View) = v is BentoTile || v in rows
    private class Cell(val v: View, val x: Int, val y: Int, val w: Int, val h: Int)
    private val cells = ArrayList<Cell>()

    /** Các ô [BentoTile] đứng liền nhau dính thành một tấm kính, mỗi ô là một hàng. */
    private class Group(val top: Int, var bottom: Int) { val lines = ArrayList<Int>() }
    private val groups = ArrayList<Group>()
    private val cards = ArrayList<Drawable>()
    private var cardKey: Any? = null
    private val linePaint = Paint()

    /** Đọc lại màu khi ứng dụng đổi nền sáng, tối hoặc màu nhấn. */
    fun restyleGroups() { cardKey = null; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (groups.isEmpty()) return
        val d = resources.displayMetrics.density
        val skin = BentoTile.skin(context)
        if (cardKey == null || cards.size != groups.size) {
            cards.clear(); repeat(groups.size) { cards += skin.card(26f * d).also { c -> c.callback = this } }
            cardKey = Unit
        }
        linePaint.color = LiquidStyle.alpha(skin.text, if (skin.dark) 0.12f else 0.10f)
        groups.forEachIndexed { i, g ->
            cards[i].setBounds(paddingLeft, g.top, width - paddingRight, g.bottom)
            cards[i].draw(canvas)
            for (y in g.lines) canvas.drawRect(paddingLeft + 67f * d, y - 0.4f * d, width - paddingRight - 16f * d, y + 0.4f * d, linePaint)
        }
    }

    override fun verifyDrawable(who: Drawable): Boolean = who in cards || super.verifyDrawable(who)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val inner = w - paddingLeft - paddingRight
        val col = (inner - gapPx) / 2
        cells.clear(); groups.clear()
        var y = paddingTop
        val kids = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != View.GONE }
        var i = 0
        while (i < kids.size) {
            val a = kids[i]
            val b = kids.getOrNull(i + 1)
            if (isRow(a)) {
                a.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                if (i > 0 && isRow(kids[i - 1]) && kids[i - 1] !in breaks) groups.last().lines += y else groups += Group(y, y)
                cells += Cell(a, paddingLeft, y, inner, a.measuredHeight)
                y += a.measuredHeight
                groups.last().bottom = y
                if (b == null || !isRow(b) || a in breaks) y += gapPx
                i++
            } else if (half(a) && b != null && half(b)) {
                fun size(v: View) = v.measure(MeasureSpec.makeMeasureSpec(col, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                size(a); size(b)
                val h = max(a.measuredHeight, b.measuredHeight)
                for (v in arrayOf(a, b)) v.measure(MeasureSpec.makeMeasureSpec(col, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
                cells += Cell(a, paddingLeft, y, col, h); cells += Cell(b, paddingLeft + col + gapPx, y, col, h)
                y += h + gapPx; i += 2
            } else {
                val lp = a.layoutParams as? MarginLayoutParams
                val ml = lp?.leftMargin ?: 0; val mr = lp?.rightMargin ?: 0
                val spec = lp?.height?.takeIf { it > 0 }?.let { MeasureSpec.makeMeasureSpec(it, MeasureSpec.EXACTLY) } ?: MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                a.measure(MeasureSpec.makeMeasureSpec((inner - ml - mr).coerceAtLeast(0), MeasureSpec.EXACTLY), spec)
                y += lp?.topMargin ?: 0
                cells += Cell(a, paddingLeft + ml, y, a.measuredWidth, a.measuredHeight)
                y += a.measuredHeight + max(gapPx, lp?.bottomMargin ?: 0); i++
            }
        }
        setMeasuredDimension(w, (if (cells.isEmpty()) y else y - gapPx) + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (c in cells) c.v.layout(c.x, c.y, c.x + c.w, c.y + c.h)
    }

    /** Gọi ngay trước khi đổi ô để lưới tự trượt sang chỗ mới. */
    fun animateNext() {
        if (!isLaidOut || LiquidEnv.still(context)) return
        TransitionManager.beginDelayedTransition(this, AutoTransition().apply {
            ordering = AutoTransition.ORDERING_TOGETHER
            duration = 240L
            interpolator = PathInterpolator(0.2f, 0.9f, 0.2f, 1f)
        })
    }

    companion object {
        private val halves: MutableSet<View> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())
        private val rows: MutableSet<View> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())
        private val breaks: MutableSet<View> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())
        /** View này là một hàng: các hàng liền nhau dính thành một tấm kính. */
        fun setRow(v: View, on: Boolean = true) { if (on) rows.add(v) else rows.remove(v); v.requestLayout() }
        /** Kết thúc tấm kính sau hàng này; hàng kế tiếp mở tấm mới. */
        fun breakAfter(v: View) { breaks.add(v); v.requestLayout() }
        /** Ô này chiếm nửa hàng hay cả hàng. */
        fun setHalf(v: View, on: Boolean) { if (on) halves.add(v) else halves.remove(v); v.requestLayout() }
    }
}

/**
 * Một khúc của tấm kính liền khối dùng cho danh sách: hàng đầu bo góc trên, hàng cuối bo góc dưới,
 * các hàng giữa nối liền, cách nhau bằng một vạch mảnh.
 */
class LiquidGroupDrawable(
    private val fill: Int,
    private val rimBright: Int,
    private val rimDim: Int,
    private val line: Int,
    private val radiusPx: Float,
    private val density: Float,
    private val first: Boolean,
    private val last: Boolean,
    private val insetStartPx: Float = 0f
) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val over = radiusPx + 26 * density
        box.set(b.left.toFloat(), b.top - (if (first) 0f else over), b.right.toFloat(), b.bottom + (if (last) 0f else over))
        canvas.save()
        canvas.clipRect(b)
        if (Color.alpha(rimBright) == 0) {
            p.shader = null; p.style = Paint.Style.FILL; p.color = fill
            canvas.drawRoundRect(box, radiusPx, radiusPx, p)
        } else LiquidGlass.draw(canvas, LiquidScene.hostOf(this), box, radiusPx, fill, fill, rimDim, density, Color.red(line) > 128, 1f, 0.9f, false)
        canvas.restore()
        if (!last) {
            p.shader = null; p.style = Paint.Style.FILL; p.color = line
            canvas.drawRect(b.left + insetStartPx, b.bottom - (0.6f * density).coerceAtLeast(1f), b.right - 16f * density, b.bottom.toFloat(), p)
        }
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Thanh chọn dùng đúng giọt kính của dock, cỡ nhỏ, không có hình. */
fun liquidSegment(context: Context, items: List<String>, selected: Int, style: LiquidStyle, heightDp: Float = 44f, textSp: Float = 13.5f, onSelect: (Int) -> Unit): LiquidDockView =
    LiquidDockView(context).apply {
        compact = true
        iconSizePx = 0f
        labelSizePx = textSp * resources.displayMetrics.scaledDensity.coerceAtMost(resources.displayMetrics.density * 1.25f)
        setStyle(style.inline())
        setTabs(items.map { LiquidDockView.Tab(it, null) }, selected)
        this.onSelect = onSelect
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (heightDp * resources.displayMetrics.density).toInt())
    }

/** Đếm số chạy lên, dùng cho các ô thống kê. */
fun countUp(from: Int, to: Int, still: Boolean, show: (Int) -> Unit) {
    if (still || from == to) { show(to); return }
    ValueAnimator.ofInt(from, to).apply { duration = 520L; interpolator = PathInterpolator(0.2f, 0.8f, 0.2f, 1f); addUpdateListener { show(it.animatedValue as Int) }; start() }
}
