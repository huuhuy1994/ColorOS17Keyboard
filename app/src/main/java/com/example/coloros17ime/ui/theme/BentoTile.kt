package com.example.coloros17ime.ui.theme

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17ime.R

/** Màu của ô kính, mỗi ứng dụng khai báo một lần trong [BentoTile.skin]. */
class TileSkin(val card: (Float) -> Drawable, val text: Int, val sub: Int, val accent: Int, val dark: Boolean, val font: Typeface? = null)

/**
 * Ô kính giãn được dùng trong XML: android:title, android:summary, android:icon, android:color, android:checked (mở sẵn).
 * Đóng thì chiếm nửa hàng của [BentoLayout]; chạm vào thì giãn hết hàng và hiện các view con bên trong.
 */
class BentoTile @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = (v * d).toInt()
    private var skin = BentoTile.skin(context)
    private var ownTint: Int?
    private val iconIv = ImageView(context)
    private val head = LinearLayout(context)
    private val orb = FrameLayout(context)
    private val titles = LinearLayout(context).apply { orientation = VERTICAL }
    private val titleTv = TextView(context)
    private val badgeTv = TextView(context)
    private val chevron = ImageView(context)
    private val body = LinearLayout(context).apply { orientation = VERTICAL }
    var isOpen = false; private set
    var onToggle: ((Boolean) -> Unit)? = null

    var summary: CharSequence
        get() = badgeTv.text
        set(v) { badgeTv.text = v; badgeTv.visibility = if (v.isEmpty()) GONE else VISIBLE }

    init {
        orientation = VERTICAL
        fun str(n: String): String = attrs?.getAttributeResourceValue(NS, n, 0)?.takeIf { it != 0 }?.let { context.getString(it) } ?: attrs?.getAttributeValue(NS, n).orEmpty()
        ownTint = attrs?.getAttributeResourceValue(NS, "color", 0)?.takeIf { it != 0 }?.let { context.getColor(it) }
        titleTv.text = str("title")
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        titleTv.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        badgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        badgeTv.maxLines = 3
        badgeTv.ellipsize = android.text.TextUtils.TruncateAt.END
        summary = str("summary")
        attrs?.getAttributeResourceValue(NS, "icon", 0)?.takeIf { it != 0 }?.let { iconIv.setImageResource(it) }
        orb.addView(iconIv, FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.CENTER))
        chevron.setImageResource(R.drawable.ic_tile_chevron)
        titles.addView(titleTv)
        titles.addView(badgeTv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2f) })
        head.addView(orb); head.addView(titles); head.addView(chevron, LayoutParams(dp(20f), dp(20f)))
        head.isClickable = true; head.isFocusable = true
        head.contentDescription = titleTv.text
        head.setOnClickListener { toggle(!isOpen) }
        body.setPadding(dp(17f), 0, dp(17f), dp(17f))
        super.addView(head, -1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        super.addView(body, -1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        paint()
        isOpen = attrs?.getAttributeBooleanValue(NS, "checked", false) == true || (id != View.NO_ID && id in opened)
        arrange()
    }

    /** Dựng ô từ mã thay vì XML. */
    fun setup(id: Int, title: CharSequence, icon: Int, tint: Int, summary: CharSequence): BentoTile {
        this.id = id
        titleTv.text = title; head.contentDescription = title
        iconIv.setImageResource(icon)
        ownTint = tint
        this.summary = summary
        isOpen = id in opened
        paint(); arrange()
        return this
    }

    /** View con khai báo trong XML nằm trong phần thân. */
    override fun addView(child: View, index: Int, params: ViewGroup.LayoutParams?) {
        body.addView(child, index, params)
    }

    /** Đọc lại màu khi ứng dụng đổi nền sáng, tối hoặc màu nhấn. */
    fun restyle() { skin = BentoTile.skin(context); paint() }

    private fun paint() {
        val tint = ownTint ?: skin.accent
        skin.font?.let { titleTv.typeface = it }
        titleTv.setTextColor(skin.text)
        badgeTv.setTextColor(skin.sub)
        chevron.setColorFilter(skin.sub)
        iconIv.setColorFilter(if (skin.dark) LiquidStyle.mix(tint, 0xFFFFFFFF.toInt(), 0.45f) else tint)
        orb.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(LiquidStyle.alpha(tint, if (skin.dark) 0.24f else 0.15f))
            setStroke((0.9f * d).toInt().coerceAtLeast(1), LiquidStyle.alpha(if (skin.dark) 0xFFFFFFFF.toInt() else tint, if (skin.dark) 0.26f else 0.22f))
        }
        background = skin.card(26f * d)
    }

    fun toggle(open: Boolean) {
        if (open == isOpen) return
        isOpen = open
        if (id != View.NO_ID) { if (open) opened += id else opened -= id }
        (parent as? BentoLayout)?.animateNext()
        arrange()
        onToggle?.invoke(open)
        if (open) postDelayed({ requestRectangleOnScreen(Rect(0, 0, width, height.coerceAtMost(dp(440f))), false) }, 280L)
    }

    private fun arrange() {
        val w = isOpen
        head.orientation = if (w) HORIZONTAL else VERTICAL
        head.gravity = if (w) Gravity.CENTER_VERTICAL else Gravity.START
        head.setPadding(dp(16f), dp(15f), dp(16f), dp(if (w) 12f else 15f))
        orb.layoutParams = LayoutParams(dp(44f), dp(44f)).apply { if (w) marginEnd = dp(13f) }
        titles.gravity = if (w) Gravity.CENTER_VERTICAL else Gravity.BOTTOM
        titles.layoutParams = if (w) LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f) else LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(13f) }
        head.minimumHeight = if (w) 0 else dp(138f)
        head.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, if (w) LayoutParams.WRAP_CONTENT else 0, if (w) 0f else 1f)
        chevron.visibility = if (w) VISIBLE else GONE
        chevron.rotation = 180f
        body.visibility = if (w) VISIBLE else GONE
        BentoLayout.setHalf(this, !w)
    }

    companion object {
        private const val NS = "http://schemas.android.com/apk/res/android"
        private val opened = HashSet<Int>()
        /** Đặt ở đầu ứng dụng, trước khi dựng giao diện. */
        @JvmStatic var skin: (Context) -> TileSkin = { throw IllegalStateException("Chưa đặt BentoTile.skin") }
    }
}
