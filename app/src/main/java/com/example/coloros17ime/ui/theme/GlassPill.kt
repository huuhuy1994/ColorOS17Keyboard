package com.example.coloros17ime.ui.theme

import android.graphics.Color
import android.graphics.drawable.Drawable

/** Viên kính cho thanh công cụ, bảng emoji và hàng gợi ý của bàn phím: viền sáng chéo thay cho viền đều bốn cạnh. */
fun glassPill(fill: Int, rim: Int, radiusPx: Float, density: Float): Drawable {
    fun fade(c: Int, k: Float) = LiquidStyle.alpha(c, Color.alpha(c) / 255f * k)
    return LiquidSurfaceDrawable(fill, fade(fill, 0.84f), rim, fade(rim, 0.24f), radiusPx, density, 0.8f)
}
