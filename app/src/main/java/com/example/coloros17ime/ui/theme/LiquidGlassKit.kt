package com.example.coloros17ime.ui.theme

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Bộ kính lỏng dùng chung: lớp nền, thanh điều hướng có giọt kính kéo được, tấm kính nổi và chất kính cho thẻ.
 *
 * Android 13 trở lên: khúc xạ thật ở mép kính bằng RuntimeShader.
 * Android 12: làm mờ nền, không khúc xạ. Android cũ hơn hoặc đang tiết kiệm pin: nền gần đặc để vẫn dễ đọc.
 */

/** Nơi cung cấp hình ảnh nằm sau tấm kính. */
interface LiquidSource {
    /** RenderNode chứa nội dung đã vẽ, hoặc null khi máy không hỗ trợ. Kiểu Any để lớp này nạp được trên Android 8. */
    val liquidNode: Any?
    val liquidView: View
}

/** Bọc toàn bộ nội dung nằm sau dock. Nội dung chỉ dựng một lần, tấm kính phía trên dùng lại đúng bản dựng đó. */
open class LiquidBackdrop @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs), LiquidSource {

    private val node: Any? = if (Build.VERSION.SDK_INT >= 31) RenderNode("liquid-backdrop") else null
    private var recorded = false

    override val liquidNode: Any? get() = if (recorded) node else null
    override val liquidView: View get() = this

    init { setWillNotDraw(false) }

    override fun draw(canvas: Canvas) {
        val n = node
        if (Build.VERSION.SDK_INT >= 31 && n is RenderNode && canvas.isHardwareAccelerated && width > 0 && height > 0) {
            n.setPosition(0, 0, width, height)
            val rec = n.beginRecording(width, height)
            try { super.draw(rec) } finally { n.endRecording() }
            canvas.drawRenderNode(n)
            recorded = true
        } else {
            recorded = false
            super.draw(canvas)
        }
    }
}

/** Màu của một tấm kính. */
class LiquidStyle(
    /** Lớp phủ trong khi nền được làm mờ thật. */
    val surface: Int,
    /** Lớp phủ gần đặc khi máy không làm mờ được. */
    val surfaceSolid: Int,
    val content: Int,
    val accent: Int,
    /** Nền của mục đang chọn khi để yên. */
    val pill: Int,
    val rimBright: Int,
    val rimDim: Int,
    val shadow: Int,
    val blurDp: Float = 11f
) {
    /** Cùng màu nhưng nền trong hơn, cho thanh chọn nằm ngay trong trang. */
    fun inline(): LiquidStyle = LiquidStyle(surface, alpha(surface, if (Color.luminance(content) > 0.5f) 0.34f else 0.62f), content, accent, pill, rimBright, rimDim, shadow, blurDp)

    companion object {
        fun of(dark: Boolean, accent: Int, content: Int = if (dark) Color.WHITE else 0xFF1B2430.toInt(), hue: Int? = null): LiquidStyle {
            val base = if (dark) 0xFF45484D.toInt() else Color.WHITE
            val tinted = hue?.let { mix(base, it, if (dark) 0.22f else 0.06f) } ?: base
            return if (dark) LiquidStyle(
                surface = alpha(tinted, 0.55f), surfaceSolid = alpha(mix(tinted, Color.BLACK, 0.34f), 0.97f),
                content = content, accent = accent, pill = alpha(Color.WHITE, 0.17f),
                rimBright = alpha(Color.WHITE, 0.46f), rimDim = alpha(Color.WHITE, 0.07f), shadow = alpha(Color.BLACK, 0.34f)
            ) else LiquidStyle(
                surface = alpha(tinted, 0.66f), surfaceSolid = alpha(tinted, 0.97f),
                content = content, accent = accent, pill = alpha(0xFF10203A.toInt(), 0.085f),
                rimBright = alpha(Color.WHITE, 0.95f), rimDim = alpha(0xFF8FA3C0.toInt(), 0.22f), shadow = alpha(0xFF1E3458.toInt(), 0.22f)
            )
        }

        fun alpha(c: Int, a: Float): Int = (c and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255f).roundToInt() shl 24)

        fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(x: Int, y: Int) = (x + (y - x) * t).roundToInt().coerceIn(0, 255)
            return Color.argb(Color.alpha(a), ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
        }
    }
}

/** Lò xo tắt dần, tính theo thời gian thật nên chạy đều ở mọi tần số quét. */
internal class LiquidSpring(private val stiffness: Float, private val damping: Float, var value: Float = 0f) {
    var target = value
    var velocity = 0f

    fun snap(v: Float) { value = v; target = v; velocity = 0f }

    fun step(dt: Float) {
        var left = dt
        val c = 2f * damping * sqrt(stiffness)
        while (left > 0f) {
            val h = min(left, 0.004f)
            velocity += (stiffness * (target - value) - c * velocity) * h
            value += velocity * h
            left -= h
        }
    }

    fun resting(eps: Float): Boolean = abs(value - target) < eps && abs(velocity) < eps * 12f
}

@RequiresApi(33)
internal object LiquidLens {
    private const val SRC = """
        uniform shader content;
        uniform float4 box;
        uniform float radius;
        uniform float2 refr;
        uniform float chroma;

        float sdf(float2 p, float2 h, float r) {
            float2 q = abs(p) - h + r;
            return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
        }
        float2 outward(float2 p, float2 h, float r) {
            float2 q = abs(p) - h + r;
            float2 s = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
            if (q.x > 0.0 && q.y > 0.0) return s * normalize(q);
            return q.x > q.y ? float2(s.x, 0.0) : float2(0.0, s.y);
        }
        half4 main(float2 xy) {
            float2 h = (box.zw - box.xy) * 0.5;
            float2 p = xy - (box.xy + box.zw) * 0.5;
            float d = sdf(p, h, radius);
            float a = clamp(0.5 - d, 0.0, 1.0);
            if (a <= 0.0) return half4(0.0);
            float t = clamp(1.0 + d / max(refr.x, 0.001), 0.0, 1.0);
            float bend = 1.0 - sqrt(max(1.0 - t * t, 0.0));
            float2 off = -outward(p, h, radius) * bend * refr.y;
            half4 c = content.eval(xy + off);
            if (chroma > 0.0 && t > 0.0) {
                float2 e = off * 0.07 * chroma;
                c.r = content.eval(xy + off + e).r;
                c.b = content.eval(xy + off - e).b;
            }
            return c * a;
        }
    """

    /** Mỗi hiệu ứng cần một shader riêng vì hiệu ứng giữ tham chiếu tới tham số. */
    fun effect(box: RectF, radius: Float, depth: Float, amount: Float, chroma: Float): RenderEffect {
        val s = RuntimeShader(SRC)
        s.setFloatUniform("box", box.left, box.top, box.right, box.bottom)
        s.setFloatUniform("radius", radius)
        s.setFloatUniform("refr", depth, amount)
        s.setFloatUniform("chroma", chroma)
        return RenderEffect.createRuntimeShaderEffect(s, "content")
    }
}

/** Vẽ thân của một tấm kính: nền sau kính đã mờ và bẻ cong ở mép, lớp phủ, viền sáng chéo và bóng. */
internal class LiquidGlassPainter(private val host: View) {
    private val d = host.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val tmp = RectF()
    private val at = IntArray(2)
    private val origin = IntArray(2)
    private val node: Any? = if (Build.VERSION.SDK_INT >= 31) RenderNode("liquid-glass") else null
    private var effectKey = ""

    var source: LiquidSource? = null
    var relX = 0f; private set
    var relY = 0f; private set

    /** Cập nhật vị trí của tấm kính so với lớp nền. Trả về true khi vị trí vừa đổi. */
    fun locate(): Boolean {
        val s = source ?: return false
        host.getLocationInWindow(at)
        s.liquidView.getLocationInWindow(origin)
        val x = (at[0] - origin[0]).toFloat()
        val y = (at[1] - origin[1]).toFloat()
        if (x == relX && y == relY) return false
        relX = x; relY = y
        return true
    }

    fun live(canvas: Canvas): Boolean =
        Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated && source?.liquidNode != null && !LiquidEnv.reduced(host.context)

    /** Dựng lại nền mờ sau kính. Gọi trước [body] trong mỗi lượt vẽ. */
    @RequiresApi(31)
    fun refresh(box: RectF, radius: Float, style: LiquidStyle) {
        val n = node as RenderNode
        val src = source?.liquidNode as? RenderNode ?: return
        val blur = style.blurDp * d
        val pad = ceil(blur * 1.5f)
        val l = floor(box.left - pad).toInt(); val t = floor(box.top - pad).toInt()
        val r = ceil(box.right + pad).toInt(); val b = ceil(box.bottom + pad).toInt()
        n.setPosition(l, t, r, b)
        val rec = n.beginRecording(r - l, b - t)
        rec.translate(-l - relX, -t - relY)
        rec.drawRenderNode(src)
        n.endRecording()
        val key = "$box|$radius|$blur|$l|$t"
        if (key != effectKey) {
            effectKey = key
            val vivid = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.45f) })
            val soft = RenderEffect.createChainEffect(
                RenderEffect.createColorFilterEffect(vivid),
                RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
            )
            n.setRenderEffect(
                if (Build.VERSION.SDK_INT >= 33) {
                    tmp.set(box); tmp.offset(-l.toFloat(), -t.toFloat())
                    val deep = min(18f * d, box.height() * 0.5f)
                    RenderEffect.createChainEffect(LiquidLens.effect(tmp, radius, deep, deep * 1.25f, 0.35f), soft)
                } else soft
            )
        }
    }

    fun dropShadow(canvas: Canvas, box: RectF, radius: Float, style: LiquidStyle) {
        if (Build.VERSION.SDK_INT < 28) return
        shadow.color = LiquidStyle.alpha(Color.BLACK, 1f)
        shadow.setShadowLayer(16f * d, 0f, 6f * d, style.shadow)
        path.rewind(); path.addRoundRect(box, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipOutPath(path)
        canvas.drawPath(path, shadow)
        canvas.restore()
    }

    fun body(canvas: Canvas, box: RectF, radius: Float, style: LiquidStyle, live: Boolean) {
        if (live && Build.VERSION.SDK_INT >= 31) {
            if (Build.VERSION.SDK_INT >= 33) canvas.drawRenderNode(node as RenderNode)
            else {
                path.rewind(); path.addRoundRect(box, radius, radius, Path.Direction.CW)
                canvas.save(); canvas.clipPath(path)
                canvas.drawRenderNode(node as RenderNode)
                canvas.restore()
            }
        }
        fill.color = if (live) style.surface else style.surfaceSolid
        canvas.drawRoundRect(box, radius, radius, fill)
        edge(canvas, box, radius, style.rimBright, style.rimDim, 1f)
    }

    /** Viền sáng ở góc trên trái và dưới phải, tối dần ở hai góc còn lại, kèm quầng sáng mỏng bên trong mép. */
    fun edge(canvas: Canvas, box: RectF, radius: Float, bright: Int, dim: Int, strength: Float) {
        if (strength <= 0.01f) return
        glow.color = LiquidStyle.alpha(bright, Color.alpha(bright) / 255f * 0.05f * strength)
        for (i in 1..GLOW_STEPS) {
            val wide = 1.3f * d * i
            glow.strokeWidth = wide
            tmp.set(box); tmp.inset(wide / 2, wide / 2)
            canvas.drawRoundRect(tmp, radius - wide / 2, radius - wide / 2, glow)
        }
        val line = 0.85f * d
        rim.strokeWidth = line
        val hi = LiquidStyle.alpha(bright, Color.alpha(bright) / 255f * strength)
        val lo = LiquidStyle.alpha(dim, Color.alpha(dim) / 255f * strength)
        rim.shader = LinearGradient(
            box.left, box.top, box.right, box.bottom,
            intArrayOf(hi, lo, lo, LiquidStyle.alpha(hi, Color.alpha(hi) / 255f * 0.75f)), floatArrayOf(0f, 0.36f, 0.66f, 1f), Shader.TileMode.CLAMP
        )
        tmp.set(box); tmp.inset(line / 2, line / 2)
        canvas.drawRoundRect(tmp, radius - line / 2, radius - line / 2, rim)
    }

    private companion object { const val GLOW_STEPS = 5 }

    /** Vẽ phần nền chưa làm mờ cộng thân kính, để giọt kính nhìn xuyên qua cả hai. */
    @RequiresApi(31)
    fun behindLens(canvas: Canvas) {
        val src = source?.liquidNode as? RenderNode ?: return
        canvas.save()
        canvas.translate(-relX, -relY)
        canvas.drawRenderNode(src)
        canvas.restore()
    }
}

/** Trạng thái chung của máy: tiết kiệm pin và giảm chuyển động. */
object LiquidEnv {
    /** Ứng dụng đặt true khi người dùng chọn Giảm chuyển động trong cài đặt. */
    @Volatile var reduceMotion = false
    /** Ứng dụng đặt true khi người dùng tắt làm mờ trong cài đặt. */
    @Volatile var reduceBlur = false

    fun reduced(c: Context): Boolean = reduceBlur || try {
        (c.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
    } catch (_: Throwable) { false }

    fun still(c: Context): Boolean = reduceMotion || try {
        Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Throwable) { false }
}

/**
 * Thanh điều hướng kính lỏng.
 * Chạm: giọt kính nở ra, trượt tới mục được chạm. Giữ và kéo: giọt kính theo ngón tay, thả ở đâu thì chọn mục gần nhất.
 * Phần hình và chữ nằm trong giọt kính mang màu nhấn, phần nằm ngoài giữ màu thường.
 */
class LiquidDockView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {

    /** Một mục trên dock. Có [accentIcon] thì dùng nguyên màu của hình đó, không có thì nhuộm [icon] theo màu nhấn. */
    class Tab(val label: String, val icon: Drawable?, val accentIcon: Drawable? = null, val accent: Int? = null)

    private val d = resources.displayMetrics.density
    private val painter = LiquidGlassPainter(this)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensShade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensNode: Any? = if (Build.VERSION.SDK_INT >= 33) RenderNode("liquid-lens") else null

    private var tabs: List<Tab> = emptyList()
    private var normalIcons: List<Drawable?> = emptyList()
    private var accentIcons: List<Drawable?> = emptyList()
    private var labels: List<String> = emptyList()
    private var style = LiquidStyle.of(true, 0xFF3B82F6.toInt())

    var iconSizePx = 22f * d
        set(v) { field = v; invalidate() }
    var labelSizePx = 11f * resources.displayMetrics.scaledDensity.coerceAtMost(d * 1.3f)
        set(v) { field = v; text.textSize = v; fitLabels(); invalidate() }
    var labelTypeface: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        set(v) { field = v; text.typeface = v; fitLabels(); invalidate() }
    var showLabels = true
        set(v) { field = v; invalidate() }

    /** Cỡ nhỏ, nằm trong nội dung trang: giọt kính nở ít hơn, không đổ bóng. */
    var compact = false
        set(v) { field = v; invalidate() }

    var selected = 0; private set
    var onSelect: ((Int) -> Unit)? = null
    var onReselect: ((Int) -> Unit)? = null
    /** Gọi khi giọt kính đi qua ranh giới giữa hai mục lúc đang kéo. Để trống thì rung nhẹ theo hệ thống. */
    var onTick: (() -> Unit)? = null

    var source: LiquidSource?
        get() = painter.source
        set(v) { painter.source = v; painter.locate(); invalidate() }

    private val pos = LiquidSpring(620f, 0.86f)
    private val press = LiquidSpring(620f, 1f)
    private val growX = LiquidSpring(300f, 0.62f)
    private val growY = LiquidSpring(300f, 0.56f)
    private var squash = 0f
    private var touching = false
    private var dragging = false
    private var downX = 0f
    private var lastHover = 0
    private var lastFrame = 0L
    private var running = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val cap = RectF()
    private val lens = RectF()
    private val lensPath = Path()

    private val frame = object : Runnable {
        override fun run() {
            running = false
            val now = System.nanoTime()
            val dt = if (lastFrame == 0L) 0.008f else ((now - lastFrame) / 1e9f).coerceIn(0.001f, 0.034f)
            lastFrame = now
            if (!touching && abs(pos.value - pos.target) < 0.12f) { press.target = 0f; growX.target = 0f; growY.target = 0f }
            pos.step(dt); press.step(dt); growX.step(dt); growY.step(dt)
            val want = (pos.velocity * 0.055f).coerceIn(-0.34f, 0.18f)
            squash += (want - squash) * (1f - Math.exp((-dt * 22f).toDouble()).toFloat())
            invalidate()
            val done = !touching && pos.resting(0.001f) && press.resting(0.002f) && growX.resting(0.002f) && growY.resting(0.002f) && abs(squash) < 0.002f
            if (done) {
                pos.snap(pos.target); press.snap(0f); growX.snap(0f); growY.snap(0f); squash = 0f; lastFrame = 0L
            } else kick()
        }
    }

    private val preDraw = ViewTreeObserver.OnPreDrawListener { if (isShown && painter.locate()) invalidate(); true }

    init {
        setWillNotDraw(false)
        clipChildren = false
        text.textSize = labelSizePx
        text.typeface = labelTypeface
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setTabs(items: List<Tab>, initial: Int = selected) {
        tabs = items
        fun copy(x: Drawable?): Drawable? = x?.let { (it.constantState?.newDrawable(resources) ?: it).mutate() }
        normalIcons = items.map { if (it.accentIcon != null) it.icon else copy(it.icon) }
        accentIcons = items.map { it.accentIcon ?: copy(it.icon) }
        selected = initial.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        if (!touching) pos.snap(selected.toFloat())
        removeAllViews()
        items.forEachIndexed { i, t ->
            addView(View(context).apply {
                contentDescription = t.label
                isSelected = i == selected
                isFocusable = true
                isClickable = true
                background = null
                if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = true
                setOnClickListener { choose(i) }
            })
        }
        fitLabels()
        requestLayout()
        invalidate()
    }

    fun setStyle(s: LiquidStyle) { style = s; invalidate() }

    /** Đổi mục đang chọn từ mã, không gọi lại [onSelect]. */
    fun select(index: Int, animate: Boolean = true) {
        if (tabs.isEmpty()) return
        val to = index.coerceIn(0, tabs.size - 1)
        mark(to)
        if (touching) return
        if (!animate || !isAttachedToWindow || LiquidEnv.still(context)) {
            pos.snap(to.toFloat()); press.snap(0f); growX.snap(0f); growY.snap(0f); squash = 0f
            invalidate()
        } else if (pos.target != to.toFloat()) { swell(); pos.target = to.toFloat(); kick() }
    }

    private fun mark(i: Int) {
        selected = i
        for (k in 0 until childCount) getChildAt(k).isSelected = k == i
    }

    private fun choose(i: Int) {
        val same = i == selected
        select(i)
        if (same) onReselect?.invoke(i) else onSelect?.invoke(i)
    }

    private fun swell() { press.target = 1f; growX.target = 1f; growY.target = 1f }

    private fun kick() { if (!running) { running = true; postOnAnimation(frame) } }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Giọt kính nhô ra ngoài dock nên các khung bao quanh không được cắt phần thừa.
        var p = parent
        var hops = 0
        while (p is ViewGroup && hops < 4) { p.clipChildren = false; p.clipToPadding = false; p = p.parent; hops++ }
        viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(preDraw)
        removeCallbacks(frame)
        running = false; touching = false; lastFrame = 0L
        pos.snap(selected.toFloat()); press.snap(0f); growX.snap(0f); growY.snap(0f); squash = 0f
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec) else (60f * d).roundToInt()
        setMeasuredDimension(w, h)
        for (i in 0 until childCount) getChildAt(i).measure(
            MeasureSpec.makeMeasureSpec(w / childCount.coerceAtLeast(1), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val x = (EDGE * d + cell() * i).roundToInt()
            getChildAt(i).layout(x, 0, (EDGE * d + cell() * (i + 1)).roundToInt(), height)
        }
        fitLabels()
        painter.locate()
    }

    private fun cell(): Float = ((width - 2 * EDGE * d) / tabs.size.coerceAtLeast(1)).coerceAtLeast(1f)

    private fun fitLabels() {
        val room = if (width > 0) cell() - 2f * d else Float.MAX_VALUE
        labels = tabs.map { TextUtils.ellipsize(it.label, text, room, TextUtils.TruncateAt.END).toString() }
    }

    // ---- Chạm và kéo ----

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (tabs.isEmpty() || !isEnabled) return false
        val at = ((e.x - EDGE * d) / cell() - 0.5f).coerceIn(0f, (tabs.size - 1).toFloat())
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                touching = true; dragging = false; downX = e.x
                lastHover = at.roundToInt()
                if (!LiquidEnv.still(context)) swell()
                pos.target = lastHover.toFloat()
                kick()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.x - downX) > slop) dragging = true
                if (dragging) {
                    pos.target = at
                    val over = at.roundToInt()
                    if (over != lastHover) {
                        lastHover = over
                        onTick?.invoke() ?: performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    kick()
                }
            }
            MotionEvent.ACTION_UP -> {
                touching = false
                pos.target = at.roundToInt().toFloat()
                val to = at.roundToInt()
                val same = to == selected
                mark(to)
                kick()
                if (same) { if (!dragging) onReselect?.invoke(to) } else onSelect?.invoke(to)
            }
            MotionEvent.ACTION_CANCEL -> { touching = false; pos.target = selected.toFloat(); kick() }
        }
        return true
    }

    // ---- Vẽ ----

    override fun onDraw(canvas: Canvas) {
        if (tabs.isEmpty() || width == 0 || height == 0) return
        val w = width.toFloat(); val h = height.toFloat()
        val p = press.value.coerceIn(0f, 1f)
        val k = 1f + (if (compact) 4f else 13f) * d / w * growX.value.coerceIn(0f, 1.2f)
        val cx = w / 2; val cy = h / 2
        cap.set(cx - w / 2 * k, cy - h / 2 * k, cx + w / 2 * k, cy + h / 2 * k)
        val r = cap.height() / 2

        val live = painter.live(canvas)
        painter.locate()
        if (live && Build.VERSION.SDK_INT >= 31) painter.refresh(cap, r, style)
        if (!compact) painter.dropShadow(canvas, cap, r, style)
        painter.body(canvas, cap, r, style, live)

        placeLens(k, cx, cy, h)
        val lr = min(lens.height() / 2, lens.width() / 2)
        lensPath.rewind(); lensPath.addRoundRect(lens, lr, lr, Path.Direction.CW)

        if (p < 1f) {
            pillPaint.color = LiquidStyle.alpha(style.pill, Color.alpha(style.pill) / 255f * (1f - p))
            canvas.drawRoundRect(lens, lr, lr, pillPaint)
        }
        canvas.save()
        if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(lensPath)
        canvas.scale(k, k, cx, cy)
        drawTabs(canvas, false)
        canvas.restore()

        if (live && Build.VERSION.SDK_INT >= 33 && p > 0.01f) drawLens(canvas, k, cx, cy, lr, p)
        else {
            canvas.save(); canvas.clipPath(lensPath); canvas.scale(k, k, cx, cy); drawTabs(canvas, true); canvas.restore()
        }
        if (p > 0.01f) {
            lensShade.color = LiquidStyle.alpha(if (Color.luminance(style.content) > 0.5f) Color.BLACK else Color.WHITE, 0.05f * p)
            canvas.drawRoundRect(lens, lr, lr, lensShade)
            val dark = Color.luminance(style.content) > 0.5f
            val hi = if (dark) LiquidStyle.alpha(Color.WHITE, 0.82f) else LiquidStyle.alpha(Color.WHITE, 1f)
            val lo = if (dark) LiquidStyle.alpha(Color.WHITE, 0.10f) else LiquidStyle.alpha(0xFF6B7F9E.toInt(), 0.42f)
            painter.edge(canvas, lens, lr, hi, lo, p)
        }
    }

    private fun placeLens(k: Float, cx: Float, cy: Float, h: Float) {
        val rest = (EDGE - GAP) * d
        val gx = growX.value; val gy = growY.value
        val lw = (cell() + 2 * rest + (if (compact) 8f else 24f) * d * gx) / (1f - squash)
        val lh = (h - 2 * GAP * d + (if (compact) 7f else 16f) * d * gy) * (1f - squash * 0.5f)
        val x = cx + (EDGE * d + cell() * (pos.value + 0.5f) - cx) * k
        lens.set(x - lw / 2, cy - lh / 2, x + lw / 2, cy + lh / 2)
    }

    @RequiresApi(33)
    private fun drawLens(canvas: Canvas, k: Float, cx: Float, cy: Float, lr: Float, p: Float) {
        val n = lensNode as RenderNode
        val l = floor(lens.left).toInt() - 1; val t = floor(lens.top).toInt() - 1
        val r = ceil(lens.right).toInt() + 1; val b = ceil(lens.bottom).toInt() + 1
        if (r <= l || b <= t) return
        n.setPosition(l, t, r, b)
        val rec = n.beginRecording(r - l, b - t)
        rec.translate(-l.toFloat(), -t.toFloat())
        painter.behindLens(rec)
        painter.body(rec, cap, cap.height() / 2, style, true)
        rec.save(); rec.scale(k, k, cx, cy); drawTabs(rec, true); rec.restore()
        n.endRecording()
        val box = RectF(lens).apply { offset(-l.toFloat(), -t.toFloat()) }
        n.setRenderEffect(LiquidLens.effect(box, lr, 7f * d * p, 6f * d * p, 1f))
        canvas.drawRenderNode(n)
    }

    private fun drawTabs(canvas: Canvas, accent: Boolean) {
        val fm = text.fontMetrics
        val lineH = if (showLabels) fm.descent - fm.ascent else 0f
        val gap = if (showLabels) 1.5f * d else 0f
        val top = (height - iconSizePx - gap - lineH) / 2f
        tabs.forEachIndexed { i, tab ->
            val x = EDGE * d + cell() * (i + 0.5f)
            val col = if (accent) tab.accent ?: style.accent else style.content
            (if (accent) accentIcons else normalIcons).getOrNull(i)?.let { ic ->
                val half = iconSizePx / 2
                ic.setBounds((x - half).roundToInt(), top.roundToInt(), (x + half).roundToInt(), (top + iconSizePx).roundToInt())
                if (tab.accentIcon == null) ic.setTint(col)
                ic.draw(canvas)
            }
            if (showLabels) {
                text.color = col
                canvas.drawText(labels.getOrElse(i) { tab.label }, x, top + iconSizePx + gap - fm.ascent, text)
            }
        }
    }

    private companion object {
        /** Lề trong hai đầu dock và khe giữa mục đang chọn với mép dock, tính bằng dp. */
        const val EDGE = 7.5f
        const val GAP = 3.5f
    }
}

/** Tấm kính nổi cùng chất với dock: nút tròn cạnh dock, viên trạng thái, thanh công cụ nổi. */
open class LiquidPane @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private val painter = LiquidGlassPainter(this)
    private val box = RectF()
    private var style = LiquidStyle.of(true, 0xFF3B82F6.toInt())

    /** Bán kính góc, để âm thì bo tròn hết cỡ. */
    var radiusPx = -1f
        set(v) { field = v; invalidate() }

    var source: LiquidSource?
        get() = painter.source
        set(v) { painter.source = v; painter.locate(); invalidate() }

    private val preDraw = ViewTreeObserver.OnPreDrawListener { if (isShown && painter.locate()) invalidate(); true }

    init { setWillNotDraw(false) }

    fun setStyle(s: LiquidStyle) { style = s; invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (parent as? ViewGroup)?.clipChildren = false
        viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(preDraw)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        val r = if (radiusPx < 0f) min(box.width(), box.height()) / 2 else min(radiusPx, min(box.width(), box.height()) / 2)
        painter.locate()
        val live = painter.live(canvas)
        if (live && Build.VERSION.SDK_INT >= 31) painter.refresh(box, r, style)
        painter.dropShadow(canvas, box, r, style)
        painter.body(canvas, box, r, style, live)
    }
}

/** Chất kính cho thẻ, nút và viên chọn nằm trong danh sách cuộn. Vẽ bằng gradient nên không tốn GPU. */
class LiquidSurfaceDrawable(
    private val top: Int,
    private val bottom: Int,
    private val rimBright: Int,
    private val rimDim: Int,
    private val radiusPx: Float,
    private val density: Float,
    private val glowStrength: Float = 1f
) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = (0.85f * density).coerceAtLeast(1f) }
    private val box = RectF()
    private val inner = RectF()

    override fun onBoundsChange(b: Rect) {
        box.set(b)
        fill.shader = LinearGradient(0f, box.top, 0f, box.bottom, top, bottom, Shader.TileMode.CLAMP)
        // Trục sáng chạy chéo nhưng không quá dẹt ở thẻ rộng, để góc trên trái và dưới phải luôn bắt sáng.
        val reach = min(box.width(), box.height() * 2.4f)
        rim.shader = LinearGradient(
            box.left, box.top, box.left + reach, box.bottom,
            intArrayOf(rimBright, rimDim, rimDim, LiquidStyle.alpha(rimBright, Color.alpha(rimBright) / 255f * 0.55f)),
            floatArrayOf(0f, 0.42f, 0.7f, 1f), Shader.TileMode.MIRROR
        )
        glow.color = LiquidStyle.alpha(rimBright, Color.alpha(rimBright) / 255f * 0.045f * glowStrength)
    }

    override fun draw(canvas: Canvas) {
        if (box.isEmpty) return
        val r = min(radiusPx, min(box.width(), box.height()) / 2)
        canvas.drawRoundRect(box, r, r, fill)
        if (glowStrength > 0f && Color.alpha(glow.color) > 0) for (i in 1..3) {
            val g = 0.8f * density * i
            inner.set(box); inner.inset(g, g)
            if (inner.width() <= 0 || inner.height() <= 0) break
            glow.strokeWidth = g * 2
            canvas.drawRoundRect(inner, (r - g).coerceAtLeast(0f), (r - g).coerceAtLeast(0f), glow)
        }
        val s = rim.strokeWidth / 2
        inner.set(box); inner.inset(s, s)
        canvas.drawRoundRect(inner, (r - s).coerceAtLeast(0f), (r - s).coerceAtLeast(0f), rim)
    }

    override fun getOutline(outline: android.graphics.Outline) {
        outline.setRoundRect(bounds, min(radiusPx, min(bounds.width(), bounds.height()) / 2f))
        outline.alpha = 0f
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha; rim.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { fill.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Làm mờ màn hình phía sau trong lúc một bảng kính mở bằng Dialog, để chữ phía sau không lẫn vào bảng. */
object LiquidBehind {
    private val open = java.util.WeakHashMap<View, Int>()

    /** Gọi ngay sau khi [dialog] đã hiện. Tự gỡ khi bảng đóng. */
    fun blur(dialog: android.app.Dialog, radiusDp: Float = 12f) {
        if (Build.VERSION.SDK_INT < 31 || LiquidEnv.reduced(dialog.context)) return
        val content = activity(dialog.context)?.findViewById<View>(android.R.id.content) ?: return
        val sheet = dialog.window?.decorView ?: return
        val r = radiusDp * content.resources.displayMetrics.density
        open[content] = (open[content] ?: 0) + 1
        content.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
        sheet.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                v.removeOnAttachStateChangeListener(this)
                val left = (open[content] ?: 1) - 1
                open[content] = left
                if (left <= 0) content.setRenderEffect(null)
            }
        })
    }

    private tailrec fun activity(c: Context?): android.app.Activity? = when (c) {
        is android.app.Activity -> c
        is android.content.ContextWrapper -> activity(c.baseContext)
        else -> null
    }
}

/** Viên kính cho thanh công cụ, bảng emoji và hàng gợi ý của bàn phím: viền sáng chéo thay cho viền đều bốn cạnh. */
fun glassPill(fill: Int, rim: Int, radiusPx: Float, density: Float): Drawable {
    fun fade(c: Int, k: Float) = LiquidStyle.alpha(c, Color.alpha(c) / 255f * k)
    return LiquidSurfaceDrawable(fill, fade(fill, 0.84f), rim, fade(rim, 0.24f), radiusPx, density, 0.8f)
}
