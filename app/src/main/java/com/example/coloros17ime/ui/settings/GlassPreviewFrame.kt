package com.example.coloros17ime.ui.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import com.example.coloros17ime.ui.theme.FrostedGlassDrawable
import com.example.coloros17ime.ui.theme.GlassPalette
import com.example.coloros17ime.ui.theme.LiquidGlassBackdropDrawable

/** Mặt phím mẫu đặt trên một đoạn tin nhắn mẫu, để kéo Độ mờ và Độ trong là thấy ngay kết quả. */
class GlassPreviewFrame @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private val d = resources.displayMetrics.density
    private val app = SampleApp(context)
    private val sheet = Sheet(context)

    init {
        // Hai lớp nền phủ cả phần đệm
        clipToPadding = false
        addView(app, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, 24f * d)
        }
    }

    /** [blurPx] là độ nhòe thật mà bàn phím xin hệ thống. Kính không trong thì bỏ tin nhắn mẫu, chỉ còn mặt phím. */
    fun show(palette: GlassPalette, blurPx: Int, blurStrength: Int) {
        val on = palette.clear && Build.VERSION.SDK_INT >= 31
        clipToOutline = on
        val pad = if (on) (7 * d).toInt() else 0
        setPadding(pad, pad, pad, pad)
        listOf(app, sheet).forEach {
            it.visibility = if (on) View.VISIBLE else View.GONE
            (it.layoutParams as LayoutParams).setMargins(-pad, -pad, -pad, -pad)
        }
        if (!on) return
        app.dark = palette.isDark
        // Hệ thống làm mờ cửa sổ với độ lệch chuẩn khoảng nửa bán kính; đổi sang bán kính của RenderEffect
        val r = (blurPx / 2.05f - 0.5f) / 0.57735f
        if (Build.VERSION.SDK_INT >= 31) app.setRenderEffect(if (r >= 1f) RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP) else null)
        sheet.background = LayerDrawable(arrayOf(
            LiquidGlassBackdropDrawable(palette, null, blurStrength, null), FrostedGlassDrawable(palette, 24f * d, 24f * d, d, blurStrength)
        ))
    }

    /** Hai lớp nền lấy đúng cỡ mặt phím, không tự đẩy khung cao lên. */
    private class Sheet(context: Context) : View(context) {
        override fun onMeasure(w: Int, h: Int) = fit(w, h) { a, b -> setMeasuredDimension(a, b) }
    }

    private class SampleApp(context: Context) : View(context) {
        var dark = true
            set(v) { if (field != v) { field = v; invalidate() } }
        private val d = resources.displayMetrics.density
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f * d }
        private val box = RectF()

        override fun onMeasure(w: Int, h: Int) = fit(w, h) { a, b -> setMeasuredDimension(a, b) }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            canvas.drawColor(if (dark) 0xFF101319.toInt() else 0xFFF7F8FB.toInt())
            bubble(canvas, "Tối nay đi ăn bún chả nhé?", 14f * d, 12f * d, false)
            bubble(canvas, "Ừ, bảy giờ mình qua đón", w - 14f * d, 56f * d, true)
            // Ảnh chụp hoàng hôn
            box.set(14f * d, 102f * d, 14f * d + w * 0.56f, maxOf(h - 12f * d, 150f * d))
            p.shader = LinearGradient(0f, box.top, 0f, box.bottom, intArrayOf(0xFF3A2C78.toInt(), 0xFFD8577A.toInt(), 0xFFFFB45E.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(box, 18f * d, 18f * d, p)
            val cx = box.left + box.width() * 0.62f; val cy = box.top + box.height() * 0.62f
            p.shader = RadialGradient(cx, cy, 34f * d, intArrayOf(0xFFFFF3C4.toInt(), 0x66FFE08A, 0x00FFE08A), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, 34f * d, p)
            p.shader = null
            bubble(canvas, "Ảnh đẹp quá", w - 14f * d, 124f * d, true)
            bubble(canvas, "Mai gửi thêm nhé", w - 14f * d, 168f * d, true)
        }

        private fun bubble(canvas: Canvas, text: String, x: Float, y: Float, mine: Boolean) {
            val tw = t.measureText(text) + 26f * d
            if (mine) box.set(x - tw, y, x, y + 35f * d) else box.set(x, y, x + tw, y + 35f * d)
            p.color = if (mine) 0xFF2F7BFF.toInt() else if (dark) 0xFF2B303B.toInt() else 0xFFE2E6EE.toInt()
            canvas.drawRoundRect(box, 17f * d, 17f * d, p)
            t.color = if (mine || dark) Color.WHITE else 0xFF151B27.toInt()
            canvas.drawText(text, box.left + 13f * d, box.centerY() - (t.ascent() + t.descent()) / 2f, t)
        }
    }
}

private inline fun fit(w: Int, h: Int, set: (Int, Int) -> Unit) =
    set(View.MeasureSpec.getSize(w), if (View.MeasureSpec.getMode(h) == View.MeasureSpec.EXACTLY) View.MeasureSpec.getSize(h) else 0)
