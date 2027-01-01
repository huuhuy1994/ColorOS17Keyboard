package com.example.coloros17ime.ui.theme

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable

/** Viên kính cho nút và ô nhập trong phần cài đặt: viền sáng chéo thay cho viền đều bốn cạnh. */
fun glassPill(fill: Int, rim: Int, radiusPx: Float, density: Float): Drawable {
    fun fade(c: Int, k: Float) = LiquidStyle.alpha(c, Color.alpha(c) / 255f * k)
    return LiquidSurfaceDrawable(fill, fade(fill, 0.84f), rim, fade(rim, 0.24f), radiusPx, density, 0.8f)
}

/** Một chất kính cho mọi phần của bàn phím: tấm phím, thanh công cụ, bảng dịch, bảng AI. */
class KeyGlass(val palette: GlassPalette, /** 0 là trong nhất, 1 là đục nhất. */ val fill: Float, val density: Float) {
    private val dark = palette.isDark

    val top: Int = if (dark) Color.argb((18 + 92 * fill).toInt(), 142, 164, 214) else Color.argb((52 + 140 * fill).toInt(), 255, 255, 255)
    val bottom: Int = if (dark) Color.argb((34 + 110 * fill).toInt(), 40, 54, 92) else Color.argb((34 + 104 * fill).toInt(), 246, 250, 255)
    val glow: Int = LiquidStyle.alpha(if (dark) palette.glideTrailColor else palette.keyAccentStart, if (dark) 0.34f else 0.20f)
    val shine: Float = 0.55f + 0.65f * (Color.alpha(palette.keyBorderTop) / 255f)

    /** Màu chữ nhấn, đủ tương phản trên kính. */
    val ink: Int = palette.keyAccentStart.let { c ->
        val l = Color.luminance(c)
        when {
            dark && l < 0.42f -> LiquidStyle.mix(c, Color.WHITE, if (l < 0.06f) 0.72f else 0.5f)
            !dark && l > 0.20f -> LiquidStyle.mix(c, Color.BLACK, 0.36f)
            else -> c
        }
    }
    /** Chữ nằm trên giọt kính: sáng hơn hẳn trên nền tối, đậm hơn trên nền sáng. */
    val onLens: Int = if (dark) LiquidStyle.mix(palette.keyAccentStart, Color.WHITE, 0.80f) else LiquidStyle.mix(palette.keyAccentStart, Color.BLACK, 0.30f)
    val danger: Int = if (dark) 0xFFFF9C98.toInt() else 0xFFB3201B.toInt()

    fun slab(radiusDp: Float): Drawable =
        LiquidSurfaceDrawable(top, bottom, Color.WHITE, 0, radiusDp * density, density, shine, glow, dark = dark)

    /** Giọt kính: mục đang chọn hoặc nút đang bị nhấn. */
    fun lens(radiusDp: Float = 99f): Drawable = LiquidSurfaceDrawable(
        if (dark) Color.argb(58, 226, 236, 255) else Color.argb(206, 255, 255, 255),
        if (dark) Color.argb(30, 120, 160, 255) else Color.argb(150, 255, 255, 255),
        Color.WHITE, 0, radiusDp * density, density, 1f, LiquidStyle.alpha(glow, if (dark) 0.62f else 0.36f), 1.5f, dark
    )

    fun accent(radiusDp: Float = 99f): Drawable = pressable(
        solid(LiquidStyle.mix(palette.keyAccentStart, Color.WHITE, 0.10f), palette.keyAccentEnd, radiusDp), solid(palette.keyAccentPressed, palette.keyAccentPressed, radiusDp)
    )

    fun red(radiusDp: Float = 99f): Drawable = pressable(solid(0xFFE5484D.toInt(), 0xFFB92A30.toInt(), radiusDp), solid(0xFFA3232A.toInt(), 0xFF94202A.toInt(), radiusDp))

    private fun solid(a: Int, b: Int, radiusDp: Float) = LiquidSurfaceDrawable(a, b, Color.WHITE, 0, radiusDp * density, density, 1f, 0, 1f, true)

    /** Trong suốt khi yên, hiện giọt kính khi nhấn. */
    fun touch(radiusDp: Float = 99f): Drawable = pressable(null, lens(radiusDp))

    private fun pressable(rest: Drawable?, held: Drawable) = StateListDrawable().apply {
        setExitFadeDuration(150)
        addState(intArrayOf(android.R.attr.state_pressed), held)
        addState(intArrayOf(), rest ?: android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
    }
}
