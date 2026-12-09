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

/**
 * Layer-0 Liquid Glass Backdrop Drawable (GPU-blurred via RenderEffect on Android 12-17):
 * Draws the translucent base veil, dual ambient liquid light refraction orbs,
 * and optional user frosted photo.
 */
class LiquidGlassBackdropDrawable(
    private val palette: GlassPalette,
    private val wallpaperBitmap: Bitmap? = null
) : Drawable() {

    private val wallpaperPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbPrimaryPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbSecondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val rectF = RectF()
    private val srcRect = Rect()
    private val dstRect = Rect()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        dstRect.set(bounds)

        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = bounds.height().toFloat().coerceAtLeast(1f)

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
        orbPrimaryPaint.shader = RadialGradient(
            w * 0.20f, h * 0.14f, w * 0.58f,
            palette.bloomColorPrimary, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        orbSecondaryPaint.shader = RadialGradient(
            w * 0.82f, h * 0.65f, w * 0.56f,
            palette.bloomColorSecondary, Color.TRANSPARENT,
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
        canvas.drawRect(rectF, orbPrimaryPaint)
        canvas.drawRect(rectF, orbSecondaryPaint)
    }

    override fun setAlpha(alpha: Int) { basePaint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { basePaint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Layer-1 Crisp Frosted Acrylic Surface Overlay (rendered unblurred on top of GPU-blurred backdrop):
 * Adds fine sandblasted crystal micro-grain, upper crystalline sheen band, and luminous 1.5dp top glass bevel.
 */
class FrostedGlassDrawable(
    private val palette: GlassPalette,
    private val topCornerRadiusPx: Float,
    private val bottomCornerRadiusPx: Float,
    private val density: Float
) : Drawable() {

    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = sharedNoiseShader
        alpha = if (palette.isDark) 24 else 18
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
        shimmerPaint.shader = LinearGradient(
            0f, 0f, 0f, 38f * density,
            if (palette.isDark) Color.argb(56, 224, 240, 255) else Color.argb(148, 255, 255, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        borderPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.42f,
            palette.panelBorderColor,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return
        val save = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(rectF.left, rectF.top, rectF.right, rectF.top + 38f * density, shimmerPaint)
        canvas.drawRect(rectF, grainPaint)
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
