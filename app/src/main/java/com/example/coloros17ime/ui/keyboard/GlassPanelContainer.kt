package com.example.coloros17ime.ui.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import com.example.coloros17ime.R

/**
 * Custom FrameLayout container for the 2-layer Liquid Glass IME panel.
 *
 * Fixes the classic Android FrameLayout bug where a plain backdrop <View> with
 * layout_height="match_parent" receives AT_MOST(screenHeight) and expands to the
 * entire screen height (pushing the keyboard to the top of the screen).
 *
 * Instead, this container measures `keyboard_content` FIRST to obtain the exact
 * compact keyboard height, then forces `glass_backdrop_view` to EXACTLY that size.
 */
class GlassPanelContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val contentView: View? = findViewById(R.id.keyboard_content)
        val backdropView: View? = findViewById(R.id.glass_backdrop_view)

        if (contentView == null) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }

        measureChildWithMargins(contentView, widthMeasureSpec, 0, heightMeasureSpec, 0)
        val targetW = contentView.measuredWidth
        val targetH = contentView.measuredHeight

        if (backdropView != null) {
            val exactW = MeasureSpec.makeMeasureSpec(targetW, MeasureSpec.EXACTLY)
            val exactH = MeasureSpec.makeMeasureSpec(targetH, MeasureSpec.EXACTLY)
            backdropView.measure(exactW, exactH)
        }

        setMeasuredDimension(
            resolveSize(targetW, widthMeasureSpec),
            resolveSize(targetH, heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val h = bottom - top
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility != GONE) {
                child.layout(0, 0, w, h)
            }
        }
    }
}
