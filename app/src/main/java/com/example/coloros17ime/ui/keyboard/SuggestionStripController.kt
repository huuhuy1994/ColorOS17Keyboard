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
    private val onPasteOtp: (String) -> Unit,
    private val onStopVoice: () -> Unit
) {
    private val strip: LinearLayout = rootView.findViewById(R.id.suggestion_strip)
    private val leftCell: TextView = rootView.findViewById(R.id.sug_left)
    private val centerCell: TextView = rootView.findViewById(R.id.sug_center)
    private val rightCell: TextView = rootView.findViewById(R.id.sug_right)

    private var activeOtpCode: String? = null
    private var voiceBannerActive = false

    init {
        listOf(leftCell, centerCell, rightCell).forEach { cell ->
            cell.setOnClickListener {
                if (voiceBannerActive) {
                    onStopVoice()
                    return@setOnClickListener
                }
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
        strip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 13f * density
            setColor(palette.toolbarPillFill)
            setStroke((1f * density).toInt().coerceAtLeast(1), palette.toolbarPillBorder)
        }
        leftCell.setTextColor(palette.textSecondary)
        rightCell.setTextColor(palette.textSecondary)
        centerCell.setTextColor(if (palette.isDark) Color.parseColor("#8BC5FF") else palette.keyAccentStart)
        centerCell.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * density
            setColor(if (palette.isDark) Color.argb(72, 24, 116, 248) else Color.argb(228, 255, 255, 255))
        }
    }

    fun showSuggestions(left: String, center: String, right: String) {
        voiceBannerActive = false
        activeOtpCode = null
        leftCell.text = left
        centerCell.text = center
        rightCell.text = right
        strip.visibility = View.VISIBLE
    }

    fun showOtp(otpCode: String) {
        voiceBannerActive = false
        activeOtpCode = otpCode
        leftCell.text = "✦ OTP"
        centerCell.text = otpCode
        rightCell.text = "Dán ngay"
        strip.visibility = View.VISIBLE
    }

    fun showVoiceStatus(statusText: String) {
        voiceBannerActive = true
        activeOtpCode = null
        leftCell.text = ""
        centerCell.text = statusText
        rightCell.text = "Dừng"
        strip.visibility = View.VISIBLE
    }

    fun showIncognitoBanner() {
        voiceBannerActive = false
        activeOtpCode = null
        leftCell.text = ""
        centerCell.text = "🕶️ Chế độ Ẩn danh đang bật"
        rightCell.text = ""
        strip.visibility = View.VISIBLE
    }

    fun hide() {
        voiceBannerActive = false
        activeOtpCode = null
        strip.visibility = View.GONE
    }
}
