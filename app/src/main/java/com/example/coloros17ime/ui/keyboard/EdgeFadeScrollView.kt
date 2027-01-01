package com.example.coloros17ime.ui.keyboard

import android.content.Context
import android.util.AttributeSet
import android.widget.HorizontalScrollView

/** Hàng cuộn ngang mờ dần ở hai đầu, để biết còn mục phía sau mà không bị cắt cụt ngay mép kính. */
class EdgeFadeScrollView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : HorizontalScrollView(context, attrs) {
    init { isHorizontalFadingEdgeEnabled = true }
}
