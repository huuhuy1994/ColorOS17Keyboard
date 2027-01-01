package com.example.coloros17ime.ui.theme

import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.AttributeSet
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import org.xmlpull.v1.XmlPullParser
import com.example.coloros17ime.R

/** Chất kính dùng được trong XML: `<drawable class="…LiquidShape" app:liquidTop=… />`. */
class LiquidShape : Drawable() {
    private var look = Look(0, 0, 0, 0, 0f, 1f)
    private var inner: LiquidSurfaceDrawable? = null

    private class Look(val top: Int, val bottom: Int, val bright: Int, val dim: Int, val radius: Float, val density: Float) : ConstantState() {
        override fun newDrawable(): Drawable = LiquidShape().also { it.use(this) }
        override fun getChangingConfigurations(): Int = 0
    }

    private fun use(l: Look) {
        look = l
        inner = LiquidSurfaceDrawable(l.top, l.bottom, l.bright, l.dim, l.radius, l.density).also { it.owner = this }
    }

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        val a = theme?.obtainStyledAttributes(attrs, R.styleable.LiquidShape, 0, 0) ?: r.obtainAttributes(attrs, R.styleable.LiquidShape)
        val top = a.getColor(R.styleable.LiquidShape_liquidTop, Color.TRANSPARENT)
        use(Look(top, a.getColor(R.styleable.LiquidShape_liquidBottom, top),
            a.getColor(R.styleable.LiquidShape_liquidRimBright, 0x66FFFFFF), a.getColor(R.styleable.LiquidShape_liquidRimDim, 0x14FFFFFF),
            a.getDimension(R.styleable.LiquidShape_liquidRadius, 0f), r.displayMetrics.density))
        a.recycle()
    }

    override fun getConstantState(): ConstantState = look
    override fun onBoundsChange(bounds: Rect) { inner?.bounds = bounds }
    override fun draw(canvas: Canvas) { inner?.draw(canvas) }
    override fun getOutline(outline: Outline) { inner?.getOutline(outline) ?: super.getOutline(outline) }
    override fun setAlpha(alpha: Int) { inner?.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { inner?.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Phần có chuyển động của công tắc: theo dõi trạng thái chạm và bật, tự chạy lò xo. */
internal abstract class LiquidStateDrawable : Drawable() {
    protected val press = LiquidSpring(520f, 0.62f)
    protected val on = LiquidSpring(420f, 1f)
    private var last = 0L
    private var running = false
    private var first = true
    private val frame = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val dt = if (last == 0L) 0.008f else ((now - last) / 1000f).coerceIn(0.001f, 0.034f)
            last = now
            press.step(dt); on.step(dt)
            invalidateSelf()
            if (press.resting(0.002f) && on.resting(0.002f)) { press.snap(press.target); on.snap(on.target); running = false; last = 0L }
            else scheduleSelf(this, now + 8)
        }
    }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        val p = if (android.R.attr.state_pressed in state) 1f else 0f
        val c = if (android.R.attr.state_checked in state) 1f else 0f
        if (first || LiquidEnv.reduceMotion || callback == null) { first = false; press.snap(p); on.snap(c); invalidateSelf(); return true }
        if (press.target == p && on.target == c) return false
        press.target = p; on.target = c
        if (!running) { running = true; scheduleSelf(frame, SystemClock.uptimeMillis()) }
        return true
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private class LiquidTrack(private val d: Float, private val off: Int, private val accent: Int) : LiquidStateDrawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.85f * d }
    private val box = RectF()
    override fun getIntrinsicWidth() = (54 * d).toInt()
    override fun getIntrinsicHeight() = (28 * d).toInt()
    override fun draw(canvas: Canvas) {
        box.set(bounds)
        val k = on.value.coerceIn(0f, 1f)
        fill.color = LiquidStyle.mix(off, accent, k).let { LiquidStyle.alpha(it, Color.alpha(off) / 255f * (1 - k) + k) }
        canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, fill)
        rim.shader = LinearGradient(box.left, box.top, box.right, box.bottom,
            intArrayOf(0x8CFFFFFF.toInt(), 0x14FFFFFF, 0x52FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        box.inset(rim.strokeWidth / 2, rim.strokeWidth / 2)
        canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, rim)
    }
}

internal class LiquidThumb(private val d: Float) : LiquidStateDrawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d }
    private val box = RectF()
    override fun getIntrinsicWidth() = (27 * d).toInt()
    override fun getIntrinsicHeight() = (28 * d).toInt()
    override fun draw(canvas: Canvas) {
        val p = press.value; val q = p.coerceIn(0f, 1f)
        val w = (24f + 7f * p) * d; val h = (21.5f + 6f * q) * d
        box.set(bounds.exactCenterX() - w / 2, bounds.exactCenterY() - h / 2, bounds.exactCenterX() + w / 2, bounds.exactCenterY() + h / 2)
        val r = h / 2
        if (q < 0.9f) {
            shade.color = Color.argb((46 * (1 - q)).toInt(), 0, 0, 0)
            box.offset(0f, d); canvas.drawRoundRect(box, r, r, shade); box.offset(0f, -d)
        }
        fill.color = Color.argb((255 * (1f - 0.72f * q)).toInt(), 255, 255, 255)
        canvas.drawRoundRect(box, r, r, fill)
        if (q > 0.02f) {
            fun a(x: Int) = Color.argb((x * q).toInt(), 255, 255, 255)
            rim.shader = LinearGradient(box.left, box.top, box.right, box.bottom, intArrayOf(a(240), a(50), a(190)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            box.inset(d / 2, d / 2)
            canvas.drawRoundRect(box, r, r, rim)
        }
    }
}

/** Công tắc kính lỏng: chạm vào thì núm nở ra và trong dần như giọt kính trên dock. */
class LiquidSwitch @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : SwitchCompat(context, attrs) {
    init {
        val d = resources.displayMetrics.density
        thumbTintList = null
        trackTintList = null
        background = null
        thumbDrawable = LiquidThumb(d)
        showText = false
        setColors(ContextCompat.getColor(context, R.color.switch_off), ContextCompat.getColor(context, R.color.switch_on))
    }

    /** [off] là màu rãnh khi tắt, [accent] là màu khi bật. */
    fun setColors(off: Int, accent: Int) {
        trackDrawable = LiquidTrack(resources.displayMetrics.density, off, accent)
        refreshDrawableState()
    }
}
