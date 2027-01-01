package com.example.coloros17ime.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import java.util.Random
import kotlin.math.roundToInt

/**
 * Layer-0 Liquid Glass Backdrop Drawable:
 * Draws the translucent base veil, dual ambient liquid light refraction orbs,
 * and optional user frosted photo. GPU-blurred via RenderEffect when blurStrength > 0.
 */
class LiquidGlassBackdropDrawable(
    private val palette: GlassPalette,
    private val wallpaperBitmap: Bitmap? = null,
    private val blurStrength: Int = 45,
    private val ribbons: LiquidRibbons? = null
) : Drawable() {

    private val wallpaperPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbPrimaryPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbSecondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frostScatterPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val rectF = RectF()
    private val srcRect = Rect()
    private val dstRect = Rect()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        dstRect.set(bounds)

        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = bounds.height().toFloat().coerceAtLeast(1f)
        val blurNorm = (blurStrength.coerceIn(0, 80) / 80f)

        wallpaperBitmap?.let { bmp ->
            val scale = maxOf(w / bmp.width.toFloat(), h / bmp.height.toFloat())
            val cropW = (w / scale).toInt().coerceIn(1, bmp.width)
            val cropH = (h / scale).toInt().coerceIn(1, bmp.height)
            val left = ((bmp.width - cropW) / 2).coerceAtLeast(0)
            val top = ((bmp.height - cropH) / 2).coerceAtLeast(0)
            srcRect.set(left, top, left + cropW, top + cropH)
        }

        basePaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            palette.panelTopColor,
            palette.panelBottomColor,
            Shader.TileMode.CLAMP
        )
        // Ambient frosted light refraction orbs expand and soften smoothly as blur increases
        val orbScale = 0.42f + blurNorm * 0.34f
        orbPrimaryPaint.shader = RadialGradient(
            w * 0.22f, h * 0.16f, w * orbScale,
            palette.bloomColorPrimary, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        orbSecondaryPaint.shader = RadialGradient(
            w * 0.80f, h * 0.68f, w * orbScale,
            palette.bloomColorSecondary, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )

        // Subtle milky acrylic frost scatter proportional to blurStrength (0 at blur=0, silky frost at blur=80)
        val scatterAlpha = if (palette.isDark) {
            (blurNorm * 52f).roundToInt().coerceIn(0, 56)
        } else {
            (blurNorm * 78f).roundToInt().coerceIn(0, 84)
        }
        val scatterTop = if (palette.isDark) {
            Color.argb(scatterAlpha, 198, 218, 248)
        } else {
            Color.argb(scatterAlpha, 255, 255, 255)
        }
        val scatterBot = if (palette.isDark) {
            Color.argb((scatterAlpha * 0.45f).roundToInt(), 150, 178, 224)
        } else {
            Color.argb((scatterAlpha * 0.55f).roundToInt(), 238, 246, 255)
        }
        frostScatterPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            scatterTop, scatterBot,
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return
        wallpaperBitmap?.let { bmp ->
            if (!bmp.isRecycled && !srcRect.isEmpty) {
                canvas.drawBitmap(bmp, srcRect, dstRect, wallpaperPaint)
            }
        }
        canvas.drawRect(rectF, basePaint)
        // Kính trong: chỉ một lớp phủ, mọi thứ khác đều che mất ứng dụng phía sau
        if (palette.clear) return
        if (blurStrength > 0) {
            // Đã có dải sáng thì chỉ phủ sương rất nhẹ, để nền giữ độ sâu và chữ trên kính rõ hơn
            if (ribbons != null && palette.isDark) { orbPrimaryPaint.alpha = 120; orbSecondaryPaint.alpha = 120; frostScatterPaint.alpha = 50 }
            canvas.drawRect(rectF, orbPrimaryPaint)
            canvas.drawRect(rectF, orbSecondaryPaint)
            canvas.drawRect(rectF, frostScatterPaint)
        }
        ribbons?.let {
            canvas.save(); canvas.translate(rectF.left, rectF.top)
            it.draw(canvas, rectF.width(), rectF.height())
            canvas.restore()
        }
    }

    override fun setAlpha(alpha: Int) { basePaint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { basePaint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Layer-1 Crisp Frosted Acrylic Surface Overlay:
 * Scales sandblasted crystal micro-grain and upper crystalline sheen directly with blurStrength,
 * plus renders the luminous top glass bevel rim.
 */
class FrostedGlassDrawable(
    private val palette: GlassPalette,
    private val topCornerRadiusPx: Float,
    private val bottomCornerRadiusPx: Float,
    private val density: Float,
    private val blurStrength: Int = 45
) : Drawable() {

    private val blurNorm = (blurStrength.coerceIn(0, 80) / 80f)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = sharedNoiseShader
        // 0 grain when blur=0 (clear glass) -> rich frosted acrylic grain up to blur=80
        alpha = if (palette.isDark) {
            (blurNorm * 38f).roundToInt().coerceIn(0, 40)
        } else {
            (blurNorm * 30f).roundToInt().coerceIn(0, 32)
        }
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.5f * density).coerceAtLeast(1.8f)
    }

    private val clipPath = Path()
    private val rectF = RectF()
    private val radii = floatArrayOf(
        topCornerRadiusPx, topCornerRadiusPx,
        topCornerRadiusPx, topCornerRadiusPx,
        bottomCornerRadiusPx, bottomCornerRadiusPx,
        bottomCornerRadiusPx, bottomCornerRadiusPx
    )

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        clipPath.reset()
        clipPath.addRoundRect(rectF, radii, Path.Direction.CW)

        val h = bounds.height().toFloat().coerceAtLeast(1f)
        val sheenAlpha = if (palette.clear) {
            if (palette.isDark) 20 else 64
        } else if (palette.isDark) {
            (14 + blurNorm * 54f).roundToInt().coerceIn(10, 72)
        } else {
            (40 + blurNorm * 118f).roundToInt().coerceIn(30, 165)
        }
        shimmerPaint.shader = LinearGradient(
            0f, 0f, 0f, (26f + blurNorm * 22f) * density,
            if (palette.isDark) Color.argb(sheenAlpha, 224, 240, 255) else Color.argb(sheenAlpha, 255, 255, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        borderPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.44f,
            palette.panelBorderColor,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return
        val save = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(rectF.left, rectF.top, rectF.right, rectF.top + (26f + blurNorm * 22f) * density, shimmerPaint)
        if (blurStrength > 0 && !palette.clear) {
            grainPaint.alpha = grainPaint.alpha.coerceAtMost(6)
            canvas.drawRect(rectF, grainPaint)
        }
        canvas.restoreToCount(save)
        canvas.drawPath(clipPath, borderPaint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private val sharedNoiseShader: BitmapShader by lazy {
            val size = 128
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(size * size)
            val rng = Random(17017L)
            for (i in pixels.indices) {
                val lum = if (rng.nextBoolean()) 255 else 0
                val a = 45 + rng.nextInt(155)
                pixels[i] = Color.argb(a, lum, lum, lum)
            }
            bmp.setPixels(pixels, 0, size, 0, 0, size, size)
            BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }
}
