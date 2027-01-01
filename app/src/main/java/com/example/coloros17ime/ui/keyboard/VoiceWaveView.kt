package com.example.coloros17ime.ui.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import com.example.coloros17ime.ui.theme.LiquidEnv
import kotlin.math.abs
import kotlin.math.sin

/** Các vạch âm thanh lên xuống theo độ to của giọng nói. */
@SuppressLint("ViewConstructor")
internal class VoiceWaveView(context: Context, ink: Int) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; strokeCap = Paint.Cap.ROUND; strokeWidth = 5.5f * d }
    private var level = 0.12f
    private var target = 0.12f

    /** [rms] theo thang của bộ nhận giọng nói, khoảng -2 tới 10. */
    fun level(rms: Float) { target = ((rms + 2f) / 12f).coerceIn(0.08f, 1f) }

    override fun onDraw(canvas: Canvas) {
        level += (target - level) * 0.22f
        val t = if (LiquidEnv.still(context)) 0f else (System.nanoTime() / 1e9 % 1000).toFloat()
        val gap = 12.5f * d
        val n = ((width * 0.74f) / gap).toInt().coerceIn(7, 31)
        val mid = (n - 1) / 2f
        val cy = height / 2f
        for (i in 0 until n) {
            val far = abs(i - mid) / mid
            val wave = 0.55f + 0.45f * sin(t * 5.2f + i * 1.35f) * sin(t * 2.1f + i * 0.6f)
            val h = (0.10f + level * wave * (1f - 0.62f * far * far)) * height * 0.36f
            paint.alpha = (255 * (1f - 0.45f * far)).toInt()
            val x = width / 2f + (i - mid) * gap
            canvas.drawLine(x, cy - h, x, cy + h, paint)
        }
        if (!LiquidEnv.still(context)) postInvalidateOnAnimation() else postInvalidateDelayed(120L)
    }
}
