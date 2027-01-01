package com.example.coloros17ime.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Nền có dải sáng uốn lượn và chất kính bẻ cong nền đó.
 *
 * Nền đứng yên nên chỉ cần một ảnh thu nhỏ; mỗi tấm kính trong trang lấy ảnh này, uốn cong ở mép bằng một shader
 * rồi phủ màu, vệt sáng và viền. Nhờ vậy cả trang đầy kính vẫn cuộn mượt.
 * Android 12 trở xuống hoặc đang tiết kiệm pin: dùng kính vẽ bằng gradient.
 */

/** Ba màu của dải sáng. [strength] nhỏ hơn 1 thì dải mờ hơn. */
class LiquidRibbons(val dark: Boolean, val c1: Int, val c2: Int, val c3: Int, val strength: Float = 1f, val variant: Int = 0) {

    fun draw(canvas: Canvas, w: Float, h: Float) {
        if (w <= 0f || h <= 0f || strength <= 0f) return
        val save = canvas.save()
        // Bản vẽ gốc rộng 390, cao 844
        val k = max(w / 390f, h / 844f)
        canvas.translate((w - 390f * k) / 2f, (h - 844f * k) / 2f)
        canvas.scale(k, k)
        val y = when (variant % 3) { 0 -> 0f; 1 -> 84f; else -> -62f }
        val a = curve(-70f, 220f + y, 60f, 90f + y, 140f, 390f + y, 270f, 270f + y, 440f, 120f + y, 470f, 180f + y)
        val b = curve(-80f, 610f + y, 40f, 490f + y, 180f, 770f + y, 300f, 630f + y, 450f, 530f + y, 480f, 590f + y)
        val c = curve(300f, -70f, 220f, 90f, 390f, 230f, 300f, 400f, 170f, 670f, 270f, 900f)
        val op = if (dark) floatArrayOf(0.55f, 0.42f, 0.34f) else floatArrayOf(0.62f, 0.50f, 0.40f)
        ribbon(canvas, c, 120f, c3, c1, op[2])
        ribbon(canvas, a, 92f, c1, c2, op[0]); edge(canvas, a, -46f, if (dark) 0.24f else 0.55f); edge(canvas, a, 46f, if (dark) 0.11f else 0.32f)
        ribbon(canvas, b, 110f, c2, c3, op[1]); edge(canvas, b, -55f, if (dark) 0.22f else 0.55f); edge(canvas, b, 55f, if (dark) 0.09f else 0.32f)
        canvas.restoreToCount(save)
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    private fun curve(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, x4: Float, y4: Float, x5: Float, y5: Float) =
        Path().apply { moveTo(x0, y0); cubicTo(x1, y1, x2, y2, x3, y3); cubicTo(2 * x3 - x2, 2 * y3 - y2, x4, y4, x5, y5) }

    private fun ribbon(canvas: Canvas, path: Path, width: Float, from: Int, to: Int, opacity: Float) {
        val box = RectF(); @Suppress("DEPRECATION") path.computeBounds(box, true); box.inset(-width / 2, -width / 2)
        paint.shader = LinearGradient(box.left, box.top, box.right, box.bottom, intArrayOf(from, to, LiquidStyle.alpha(from, 0f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        paint.alpha = (255 * opacity * strength).roundToInt().coerceIn(0, 255)
        paint.strokeWidth = width
        canvas.drawPath(path, paint)
    }

    private fun edge(canvas: Canvas, path: Path, dy: Float, opacity: Float) {
        paint.shader = null
        paint.color = LiquidStyle.alpha(Color.WHITE, opacity * strength)
        paint.strokeWidth = 1.5f
        canvas.save(); canvas.translate(0f, dy); canvas.drawPath(path, paint); canvas.restore()
    }

    override fun equals(other: Any?): Boolean = other is LiquidRibbons && other.dark == dark && other.c1 == c1 && other.c2 == c2 &&
        other.c3 == c3 && other.strength == strength && other.variant == variant
    override fun hashCode(): Int = ((c1 * 31 + c2) * 31 + c3) * 31 + variant + if (dark) 1 else 0
}

/** Nền của cả màn hình: lớp nền có sẵn của ứng dụng, thêm dải sáng lên trên. */
class LiquidSceneDrawable(val base: Drawable?, val ribbons: LiquidRibbons) : Drawable() {
    override fun onBoundsChange(b: Rect) { base?.bounds = b }
    override fun draw(canvas: Canvas) {
        base?.draw(canvas)
        val b = bounds
        canvas.save(); canvas.clipRect(b); canvas.translate(b.left.toFloat(), b.top.toFloat())
        ribbons.draw(canvas, b.width().toFloat(), b.height().toFloat())
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) { base?.alpha = alpha }
    override fun setColorFilter(f: ColorFilter?) { base?.colorFilter = f }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Ảnh thu nhỏ của nền, gắn với một khung nhìn. Kính nằm trong cùng cửa sổ sẽ tự tìm thấy. */
class LiquidScene private constructor(view: View, private var drawable: Drawable) {
    private val host = WeakReference(view)
    private val origin = IntArray(2)
    internal var shader: BitmapShader? = null; private set
    internal val scale = 0.36f
    private var bw = 0
    private var bh = 0
    private val glass = ArrayList<WeakReference<View>>()
    private val spots = WeakHashMap<View, Long>()

    private val preDraw = ViewTreeObserver.OnPreDrawListener { follow(); true }

    private fun build() {
        val v = host.get() ?: return
        val w = (v.width * scale).roundToInt(); val h = (v.height * scale).roundToInt()
        if (w < 2 || h < 2 || (w == bw && h == bh && shader != null)) return
        bw = w; bh = h
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.scale(scale, scale)
        val old = Rect(drawable.bounds)
        drawable.setBounds(0, 0, v.width, v.height)
        drawable.draw(c)
        drawable.bounds = old
        shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(1f / scale, 1f / scale) })
        }
        glass.forEach { it.get()?.invalidate() }
    }

    /** Kính di chuyển khi cuộn thì phần nền nhìn qua kính phải đổi theo. */
    private fun follow() {
        build()
        val it = glass.iterator()
        while (it.hasNext()) {
            val v = it.next().get()
            if (v == null || !v.isAttachedToWindow) { v?.let { spots.remove(v) }; it.remove(); continue }
            if (!v.isShown) continue
            val now = place(v)
            if (spots[v] != now) { spots[v] = now; v.invalidate() }
        }
    }

    private val at = IntArray(2)
    private fun place(v: View): Long { v.getLocationInWindow(at); return (at[0].toLong() shl 32) xor (at[1].toLong() and 0xffffffffL) }

    internal fun offset(v: View, out: FloatArray) {
        host.get()?.getLocationInWindow(origin)
        if (spots.put(v, place(v)) == null) glass.add(WeakReference(v))
        out[0] = (at[0] - origin[0]).toFloat(); out[1] = (at[1] - origin[1]).toFloat()
    }

    private fun start(v: View) { v.viewTreeObserver.addOnPreDrawListener(preDraw) }
    private fun stop(v: View) { v.viewTreeObserver.removeOnPreDrawListener(preDraw) }

    companion object {
        private val scenes = WeakHashMap<View, LiquidScene>()
        private val listeners = WeakHashMap<View, View.OnAttachStateChangeListener>()

        /** Đặt [drawable] làm nền của [view] và cho kính trong cửa sổ đó bẻ cong nền này. */
        fun attach(view: View, drawable: Drawable, paintBackground: Boolean = true) {
            listeners.remove(view)?.let { view.removeOnAttachStateChangeListener(it); if (view.isAttachedToWindow) it.onViewDetachedFromWindow(view) }
            if (paintBackground) view.background = drawable
            val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable
            val scene = LiquidScene(view, copy)
            val l = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { scenes[v.rootView] = scene; scene.start(v) }
                override fun onViewDetachedFromWindow(v: View) { scene.stop(v); scenes.entries.removeAll { it.value === scene } }
            }
            view.addOnAttachStateChangeListener(l)
            listeners[view] = l
            if (view.isAttachedToWindow) l.onViewAttachedToWindow(view)
        }

        /** Bỏ cảnh nền: kính trong cửa sổ này chỉ phủ màu chứ không bẻ cong nữa. */
        fun detach(view: View) {
            val l = listeners.remove(view) ?: return
            view.removeOnAttachStateChangeListener(l)
            if (view.isAttachedToWindow) l.onViewDetachedFromWindow(view)
        }

        fun of(view: View): LiquidScene? = scenes[view.rootView]

        /** Đổi cảnh mà kính trong cửa sổ của [view] nhìn thấy, khi có một lớp nền khác phủ lên nền gốc. */
        fun swap(view: View, drawable: Drawable) {
            val s = of(view) ?: return
            if (s.drawable === drawable) return
            s.drawable = drawable; s.shader = null; s.build()
        }

        /** Khung nhìn đang vẽ [drawable], kể cả khi drawable nằm trong drawable khác. */
        fun hostOf(drawable: Drawable): View? {
            var cb: Any? = drawable.callback
            var hops = 0
            while (cb is Drawable && hops++ < 6) cb = cb.callback
            return cb as? View
        }
    }
}

/** Chất kính vẽ trực tiếp lên Canvas, dùng cho thẻ, phím, nút và giọt kính. */
object LiquidGlass {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val inner = RectF()
    private val at = FloatArray(2)

    fun canBend(canvas: Canvas, host: View?): Boolean = Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated &&
        host != null && !LiquidEnv.reduced(host.context) && LiquidScene.of(host)?.shader != null

    /**
     * @param top,bottom màu phủ trên kính; độ trong lấy theo alpha
     * @param glow màu hắt ở mép dưới
     * @param bend 1 là thẻ thường, lớn hơn cho giọt kính
     */
    fun draw(
        canvas: Canvas, host: View?, box: RectF, radius: Float, top: Int, bottom: Int, glow: Int,
        density: Float, dark: Boolean, bend: Float = 1f, shine: Float = 1f, sheen: Boolean = true
    ) {
        if (box.width() < 2f || box.height() < 2f) return
        val r = min(radius, min(box.width(), box.height()) / 2f)
        val solid = Color.alpha(top) > 226
        if (!solid && Build.VERSION.SDK_INT >= 33 && canBend(canvas, host)) {
            val scene = LiquidScene.of(host!!)!!
            scene.offset(host, at)
            LiquidShaders.bend(canvas, box, r, scene.shader!!, at[0] + box.left, at[1] + box.top, top, bottom, density, dark, bend)
        } else {
            fill.shader = LinearGradient(0f, box.top, 0f, box.bottom, top, bottom, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(box, r, r, fill)
        }
        skin(canvas, box, r, glow, density, dark, shine, solid, sheen)
    }

    /** Vệt sáng, quầng trong, ánh hắt và viền. Phủ lên bất kỳ tấm kính hay nút màu nào. */
    fun skin(canvas: Canvas, box: RectF, r: Float, glow: Int, density: Float, dark: Boolean, shine: Float = 1f, tinted: Boolean = false, sheen: Boolean = true) {
        if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated) {
            LiquidShaders.skin(canvas, box, r, glow, density, dark || tinted, shine, tinted, sheen)
            return
        }
        val w = 1.1f * density
        line.strokeWidth = w
        val hi = if (dark) 0.62f else 1f
        line.shader = LinearGradient(
            box.left, box.top, box.left + min(box.width(), box.height() * 2.2f), box.bottom,
            intArrayOf(LiquidStyle.alpha(Color.WHITE, hi * shine), LiquidStyle.alpha(Color.WHITE, 0.07f), LiquidStyle.alpha(Color.WHITE, 0.07f), LiquidStyle.alpha(Color.WHITE, hi * 0.55f * shine)),
            floatArrayOf(0f, 0.4f, 0.68f, 1f), Shader.TileMode.MIRROR
        )
        inner.set(box); inner.inset(w / 2, w / 2)
        canvas.drawRoundRect(inner, r - w / 2, r - w / 2, line)
    }
}

@RequiresApi(33)
internal object LiquidShaders {
    private const val SHAPE = """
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
    """

    private val bendShader by lazy { RuntimeShader("""
        uniform shader scene;
        uniform float2 size;
        uniform float2 at;
        uniform float radius;
        uniform float2 refr;
        uniform float3 tone;
        layout(color) uniform half4 top;
        layout(color) uniform half4 bottom;
        $SHAPE
        half4 main(float2 p) {
            float2 h = size * 0.5;
            float2 q = p - h;
            float d = sdf(q, h, radius);
            float a = clamp(0.5 - d, 0.0, 1.0);
            if (a <= 0.0) return half4(0.0);
            float t = clamp(1.0 + d / refr.x, 0.0, 1.0);
            float2 off = -outward(q, h, radius) * (1.0 - sqrt(max(1.0 - t * t, 0.0))) * refr.y;
            float2 w = at + p + off;
            half4 s0 = scene.eval(w);
            half3 c = s0.rgb;
            if (t > 0.0) {
                float2 e = off * tone.z;
                c.r = scene.eval(w + e).r;
                c.b = scene.eval(w - e).b;
            }
            half l = dot(c, half3(0.299, 0.587, 0.114));
            c = clamp(mix(half3(l), c, half(tone.x)) * half(tone.y), half3(0.0), half3(s0.a));
            half4 tint = mix(top, bottom, half(p.y / size.y));
            return half4(c * (1.0 - tint.a) + tint.rgb * tint.a, s0.a * (1.0 - tint.a) + tint.a) * half(a);
        }
    """) }

    private val skinShader by lazy { RuntimeShader("""
        uniform float2 size;
        uniform float radius;
        uniform float px;
        uniform float dark;
        uniform float shine;
        uniform float tinted;
        uniform float sheen;
        layout(color) uniform half4 glow;
        $SHAPE
        half4 over(half4 under, half3 rgb, float a) {
            half k = half(clamp(a, 0.0, 1.0));
            return half4(rgb * k, k) + under * (1.0 - k);
        }
        half4 main(float2 p) {
            float2 h = size * 0.5;
            float2 q = p - h;
            float d = sdf(q, h, radius);
            float a = clamp(0.5 - d, 0.0, 1.0);
            if (a <= 0.0) return half4(0.0);
            float in0 = -d;
            float2 n = outward(q, h, radius);
            float m = min(size.x, size.y);
            float big = clamp((m / px - 60.0) / 60.0, 0.0, 1.0);
            half4 o = half4(0.0);
            float u = (p.x * 0.88 + p.y * 0.47) / (size.x * 0.88 + size.y * 0.47);
            float s1 = (1.0 - smoothstep(0.0, 0.30, u)) * mix(0.46, 0.17, dark) + smoothstep(0.66, 1.0, u) * mix(0.26, 0.08, dark);
            o = over(o, half3(1.0), s1 * shine * sheen * mix(1.0, 0.45, tinted));
            float halo = (1.0 - smoothstep(0.0, mix(8.0, 22.0, big) * px, in0)) * mix(0.34, 0.09, dark);
            o = over(o, half3(1.0), halo * shine);
            float low = (1.0 - smoothstep(0.0, mix(9.0, 20.0, big) * px, in0)) * max(n.y, 0.0);
            o = over(o, glow.rgb, low * float(glow.a) * shine);
            float hi = (1.0 - smoothstep(0.0, mix(7.0, 14.0, big) * px, in0)) * max(-n.y, 0.0);
            o = over(o, half3(1.0), hi * mix(0.62, mix(0.24, 0.50, tinted), dark) * shine);
            if (dark < 0.5) {
                float shade = (1.0 - smoothstep(0.0, mix(6.0, 13.0, big) * px, in0)) * max(dot(n, float2(0.64, 0.77)), 0.0);
                o = over(o, half3(0.27, 0.43, 0.63), shade * 0.15 * shine);
                float hair = (1.0 - smoothstep(0.35 * px, 1.1 * px, in0));
                o = over(o, half3(0.27, 0.41, 0.59), hair * 0.20);
            }
            float f = dot(n, float2(-0.64, -0.77));
            float along = n.y < -0.5 ? 1.0 - 0.62 * smoothstep(0.10, 0.75, p.x / size.x) : 1.0;
            float back = n.y > 0.5 ? 0.35 + 0.65 * smoothstep(0.25, 0.9, p.x / size.x) : 1.0;
            float rim = pow(max(f, 0.0), 0.9) * mix(1.0, 0.92, dark) * along + pow(max(-f, 0.0), 1.2) * mix(0.95, 0.62, dark) * back + 0.05;
            float w = mix(1.1, 1.45, big) * px;
            o = over(o, half3(1.0), (1.0 - smoothstep(w - 0.6, w + 0.6, in0)) * rim * shine);
            return o * half(a);
        }
    """) }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun fillBox(canvas: Canvas, box: RectF) {
        canvas.save()
        canvas.translate(box.left, box.top)
        canvas.drawRect(0f, 0f, box.width(), box.height(), paint)
        canvas.restore()
    }

    fun bend(canvas: Canvas, box: RectF, r: Float, scene: Shader, x: Float, y: Float, top: Int, bottom: Int, density: Float, dark: Boolean, power: Float) {
        val m = min(box.width(), box.height())
        val s = bendShader
        s.setInputShader("scene", scene)
        s.setFloatUniform("size", box.width(), box.height())
        s.setFloatUniform("at", x, y)
        s.setFloatUniform("radius", r)
        val band = min(30f * density, m * if (power > 1f) 0.5f else 0.40f)
        s.setFloatUniform("refr", max(band, 1f), min(46f * density, m * 0.56f) * power)
        s.setFloatUniform("tone", if (dark) 1.34f else 1.30f, if (dark) 1.10f else 1.03f, 0.13f)
        s.setColorUniform("top", top)
        s.setColorUniform("bottom", bottom)
        paint.shader = s
        fillBox(canvas, box)
    }

    fun skin(canvas: Canvas, box: RectF, r: Float, glow: Int, density: Float, dark: Boolean, shine: Float, tinted: Boolean, sheen: Boolean) {
        val s = skinShader
        s.setFloatUniform("size", box.width(), box.height())
        s.setFloatUniform("radius", r)
        s.setFloatUniform("px", density)
        s.setFloatUniform("dark", if (dark) 1f else 0f)
        s.setFloatUniform("shine", shine)
        s.setFloatUniform("tinted", if (tinted) 1f else 0f)
        s.setFloatUniform("sheen", if (sheen) 1f else 0f)
        s.setColorUniform("glow", glow)
        paint.shader = s
        fillBox(canvas, box)
    }
}
