package com.example.coloros17ime.ui.theme

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/** Trang cuộn mờ dần ở mép trên. Mép dưới không mờ vì nội dung còn chạy tiếp phía sau dock kính. */
class TopFadeScrollView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ScrollView(context, attrs) {
    override fun getBottomFadingEdgeStrength() = 0f
}
