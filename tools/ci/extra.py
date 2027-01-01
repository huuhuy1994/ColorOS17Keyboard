"""Chỉ dùng khi thử: thêm một màn hình tin nhắn vẽ tràn xuống dưới bàn phím."""
import pathlib
J=pathlib.Path("app/src/main/java/com/example/coloros17ime/Thu.kt")
J.write_text('''package com.example.coloros17ime
import android.app.Activity
import android.graphics.*
import android.os.Bundle
import android.view.*
import android.widget.*
class Thu : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val dark = intent.getBooleanExtra("toi", true); val d = resources.displayMetrics.density
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        window.setDecorFitsSystemWindows(false)
        val f = FrameLayout(this)
        f.addView(object : View(this) {
            val p = Paint(1); val t = Paint(1).apply { textSize = 15 * d }
            override fun onDraw(c: Canvas) {
                c.drawColor(if (dark) 0xFF1B1A17.toInt() else Color.WHITE)
                val cs = arrayOf(intArrayOf(0xFF3A2C78.toInt(), 0xFFD8577A.toInt(), 0xFFFFB45E.toInt()), intArrayOf(0xFF8EC9F2.toInt(), 0xFFF2F0DC.toInt(), 0xFF2E7D4F.toInt()), intArrayOf(0xFF0B57D0.toInt(), 0xFF2F7BFF.toInt(), 0xFF7CC4FF.toInt()))
                var y = 110 * d; var i = 0
                while (y < height) {
                    val w = width.toFloat(); val r = RectF(w - 104 * d, y, w - 16 * d, y + 74 * d)
                    p.shader = LinearGradient(0f, r.top, 0f, r.bottom, cs[i % 3], null, Shader.TileMode.CLAMP); c.drawRoundRect(r, 14 * d, 14 * d, p); p.shader = null
                    t.color = if (dark) Color.WHITE else 0xFF15171C.toInt(); t.typeface = Typeface.DEFAULT_BOLD
                    c.drawText("Tin số ${i + 1}: quy chuẩn mới", 16 * d, y + 20 * d, t); t.typeface = Typeface.DEFAULT
                    c.drawText("Nội dung tóm tắt của bài viết này", 16 * d, y + 42 * d, t); c.drawText("2 giờ trước", 16 * d, y + 64 * d, t)
                    y += 92 * d; i++
                }
            }
        })
        f.addView(EditText(this).apply { hint = "Nhập tin nhắn"; setSingleLine(); setTextColor(if (dark) Color.WHITE else Color.BLACK); setHintTextColor(Color.GRAY); requestFocus() }, FrameLayout.LayoutParams(-1, -2).apply { topMargin = (44 * d).toInt(); leftMargin = (12 * d).toInt(); rightMargin = leftMargin })
        setContentView(f)
    }
}
''')
m=pathlib.Path("app/src/main/AndroidManifest.xml"); s=m.read_text()
m.write_text(s.replace("    </application>",'        <activity android:name="com.example.coloros17ime.Thu" android:exported="true" android:configChanges="orientation|screenSize|screenLayout|uiMode" android:theme="@android:style/Theme.DeviceDefault.NoActionBar" />\n    </application>',1))
