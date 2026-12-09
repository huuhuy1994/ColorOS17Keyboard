package com.example.coloros17ime.ui.keyboard

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17ime.R
import com.example.coloros17ime.ui.theme.GlassPalette

class SuggestionStripController(
    rootView: View,
    private val onCommitWord: (String) -> Unit,
    private val onPasteOtp: (String) -> Unit
) {
    private val strip: LinearLayout = rootView.findViewById(R.id.suggestion_strip)
    private val leftCell: TextView = rootView.findViewById(R.id.sug_left)
    private val centerCell: TextView = rootView.findViewById(R.id.sug_center)
    private val rightCell: TextView = rootView.findViewById(R.id.sug_right)

    private var activeOtpCode: String? = null

    init {
        listOf(leftCell, centerCell, rightCell).forEach { cell ->
            cell.setOnClickListener {
                val otp = activeOtpCode
                if (otp != null) {
                    activeOtpCode = null
                    strip.visibility = View.GONE
                    onPasteOtp(otp)
                    return@setOnClickListener
                }
                val word = cell.text?.toString().orEmpty().removeSurrounding("\"").trim()
                if (word.isNotEmpty() && !word.startsWith("🕶️")) onCommitWord(word)
            }
        }
    }

    fun applyTheme(palette: GlassPalette, density: Float) {
        leftCell.setTextColor(palette.textSecondary)
        rightCell.setTextColor(palette.textSecondary)
        centerCell.setTextColor(if (palette.isDark) Color.parseColor("#8BC5FF") else palette.keyAccentStart)
        centerCell.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * density
            setColor(if (palette.isDark) Color.argb(65, 25, 118, 255) else Color.argb(228, 255, 255, 255))
        }
    }

    fun showSuggestions(left: String, center: String, right: String) {
        activeOtpCode = null
        leftCell.text = left
        centerCell.text = center
        rightCell.text = right
        strip.visibility = View.VISIBLE
    }

    fun showOtp(otpCode: String) {
        activeOtpCode = otpCode
        leftCell.text = "✦ OTP"
        centerCell.text = otpCode
        rightCell.text = "Dán ngay"
        strip.visibility = View.VISIBLE
    }

    fun showIncognitoBanner() {
        activeOtpCode = null
        leftCell.text = ""
        centerCell.text = "🕶️ Chế độ Ẩn danh đang bật"
        rightCell.text = ""
        strip.visibility = View.VISIBLE
    }

    fun hide() {
        activeOtpCode = null
        strip.visibility = View.GONE
    }
}
