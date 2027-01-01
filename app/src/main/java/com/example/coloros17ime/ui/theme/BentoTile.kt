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
import android.widget.CompoundButton
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17ime.R

/** Màu của ô kính, mỗi ứng dụng khai báo một lần trong [BentoTile.skin]. */
class TileSkin(val card: (Float) -> Drawable, val text: Int, val sub: Int, val accent: Int, val dark: Boolean, val font: Typeface? = null)

/**
 * Hàng kính giãn được dùng trong XML: android:title, android:summary, android:icon, android:color, android:checked (mở sẵn).
 * Các hàng liền nhau dính thành một tấm trong [BentoLayout]; chạm vào hàng nào thì hàng đó mở ra các view con bên trong.
 * Hàng chỉ có một công tắc thì công tắc nằm ngay trên hàng, không cần mở.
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
    private var quick: CompoundButton? = null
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
        orb.addView(iconIv, FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER))
        chevron.setImageResource(R.drawable.ic_tile_chevron)
        titles.addView(titleTv)
        titles.addView(badgeTv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2f) })
        head.addView(orb); head.addView(titles); head.addView(chevron, LayoutParams(dp(18f), dp(18f)))
        head.isClickable = true; head.isFocusable = true
        head.contentDescription = titleTv.text
        head.setOnClickListener { quick?.toggle() ?: toggle(!isOpen) }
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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val only = body.getChildAt(0) as? CompoundButton
        if (quick != null || only == null || body.childCount != 1 || ownTint == null && id == View.NO_ID) return
        body.removeView(only)
        quick = only
        only.contentDescription = titleTv.text
        only.text = ""
        only.minWidth = 0; only.minimumWidth = 0
        head.addView(only, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        arrange()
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
        orb.background = LiquidSurfaceDrawable(
            LiquidStyle.alpha(tint, if (skin.dark) 0.30f else 0.17f), LiquidStyle.alpha(tint, if (skin.dark) 0.16f else 0.10f),
            0, 0, 99f * d, d, if (skin.dark) 0.9f else 0.6f, LiquidStyle.alpha(tint, 0.34f), dark = skin.dark
        )
        background = null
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
        val w = isOpen && quick == null
        head.orientation = HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.minimumHeight = dp(64f)
        head.setPadding(dp(15f), dp(10f), dp(15f), dp(if (w) 6f else 10f))
        orb.layoutParams = LayoutParams(dp(40f), dp(40f)).apply { marginEnd = dp(13f) }
        titles.gravity = Gravity.CENTER_VERTICAL
        titles.layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) }
        head.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        chevron.visibility = if (quick == null) VISIBLE else GONE
        chevron.animate().rotation(if (w) 180f else 90f).setDuration(200L).start()
        body.visibility = if (w) VISIBLE else GONE
    }

    companion object {
        private const val NS = "http://schemas.android.com/apk/res/android"
        private val opened = HashSet<Int>()
        /** Đặt ở đầu ứng dụng, trước khi dựng giao diện. */
        @JvmStatic var skin: (Context) -> TileSkin = { throw IllegalStateException("Chưa đặt BentoTile.skin") }
    }
}
