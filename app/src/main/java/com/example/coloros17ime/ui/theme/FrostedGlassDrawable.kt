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

class FrostedGlassDrawable(
    private val palette: GlassPalette,
    private val topCornerRadiusPx: Float,
    private val bottomCornerRadiusPx: Float,
    private val density: Float,
    private val wallpaperBitmap: Bitmap? = null
) : Drawable() {

    private val wallpaperPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = sharedNoiseShader
        alpha = if (palette.isDark) 14 else 11
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.35f * density).coerceAtLeast(1.5f)
    }

    private val clipPath = Path()
    private val rectF = RectF()
    private val srcRect = Rect()
    private val dstRect = Rect()
    private val radii = floatArrayOf(
        topCornerRadiusPx, topCornerRadiusPx,
        topCornerRadiusPx, topCornerRadiusPx,
        bottomCornerRadiusPx, bottomCornerRadiusPx,
        bottomCornerRadiusPx, bottomCornerRadiusPx
    )

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        dstRect.set(bounds)
        clipPath.reset()
        clipPath.addRoundRect(rectF, radii, Path.Direction.CW)

        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = bounds.height().toFloat().coerceAtLeast(1f)

        // Compute center-crop rect for custom frosted wallpaper photo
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

        bloomPaint.shader = RadialGradient(
            w * 0.22f, 0f, w * 0.68f,
            palette.bloomColor, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )

        shimmerPaint.shader = LinearGradient(
            0f, 0f, 0f, 30f * density,
            if (palette.isDark) Color.argb(38, 210, 232, 255) else Color.argb(128, 255, 255, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )

        borderPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.35f,
            palette.panelBorderColor,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return
        val save = canvas.save()
        canvas.clipPath(clipPath)

        // 0. Optional pre-blurred frosted user photo underneath acrylic glaze
        wallpaperBitmap?.let { bmp ->
            if (!bmp.isRecycled && !srcRect.isEmpty) {
                canvas.drawBitmap(bmp, srcRect, dstRect, wallpaperPaint)
            }
        }
        // 1. High-density frosted acrylic glaze
        canvas.drawRect(rectF, basePaint)
        // 2. Soft corner refraction bloom
        canvas.drawRect(rectF, bloomPaint)
        // 3. Upper crystalline frost sheen
        canvas.drawRect(rectF.left, rectF.top, rectF.right, rectF.top + 30f * density, shimmerPaint)
        // 4. Micro-grain sandblasted frost texture
        canvas.drawRect(rectF, grainPaint)

        canvas.restoreToCount(save)

        // 5. Crisp top specular bezel rim
        canvas.drawPath(clipPath, borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        basePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        basePaint.colorFilter = colorFilter
    }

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
                val a = 40 + rng.nextInt(140)
                pixels[i] = Color.argb(a, lum, lum, lum)
            }
            bmp.setPixels(pixels, 0, size, 0, 0, size, size)
            BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }
}
