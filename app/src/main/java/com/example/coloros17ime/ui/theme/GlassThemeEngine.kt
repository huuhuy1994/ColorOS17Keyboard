package com.example.coloros17ime.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.example.coloros17ime.KeyboardPrefs

data class GlassPalette(
    val isDark: Boolean,
    val isIncognito: Boolean,
    val panelTopColor: Int,
    val panelBottomColor: Int,
    val keyNormalTop: Int,
    val keyNormalBottom: Int,
    val keyNormalPressed: Int,
    val keySpecialTop: Int,
    val keySpecialBottom: Int,
    val keySpecialPressed: Int,
    val keyAccentStart: Int,
    val keyAccentEnd: Int,
    val keyAccentPressed: Int,
    val keyBorderTop: Int,
    val keyBorderBottom: Int,
    val keyShadowColor: Int,
    val specularGlowColor: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textOnAccent: Int,
    val activeShiftFill: Int
)

object GlassThemeEngine {

    fun isDarkEffective(context: Context, prefs: KeyboardPrefs): Boolean {
        return when (prefs.themeMode) {
            1 -> false
            2 -> true
            else -> {
                val nightMode =
                    context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMode == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    fun buildPalette(
        context: Context,
        prefs: KeyboardPrefs,
        incognitoActive: Boolean = false
    ): GlassPalette {
        val dark = isDarkEffective(context, prefs) || incognitoActive
        val opacity = prefs.keyOpacityPct.coerceIn(25, 95) / 100f

        val (accentStart, accentEnd, accentPressed) = resolveAccentColors(context, prefs, incognitoActive)

        return if (dark) {
            val normalTopAlpha = (opacity * 110 + 36).toInt().coerceIn(45, 165)
            val normalBotAlpha = (opacity * 88 + 26).toInt().coerceIn(36, 138)
            val specialAlpha = (opacity * 95 + 28).toInt().coerceIn(40, 145)
            val topPanel = if (incognitoActive) Color.argb(224, 24, 18, 42) else Color.argb(214, 15, 21, 34)
            val botPanel = if (incognitoActive) Color.argb(238, 14, 10, 28) else Color.argb(232, 10, 14, 24)
            GlassPalette(
                isDark = true,
                isIncognito = incognitoActive,
                panelTopColor = topPanel,
                panelBottomColor = botPanel,
                keyNormalTop = Color.argb(normalTopAlpha, 56, 70, 98),
                keyNormalBottom = Color.argb(normalBotAlpha, 34, 44, 64),
                keyNormalPressed = Color.argb((normalTopAlpha + 55).coerceAtMost(230), 82, 112, 164),
                keySpecialTop = Color.argb(specialAlpha, 38, 52, 82),
                keySpecialBottom = Color.argb((specialAlpha * 0.85f).toInt(), 25, 34, 56),
                keySpecialPressed = Color.argb(200, 62, 88, 136),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(122, 215, 232, 255),
                keyBorderBottom = Color.argb(38, 160, 195, 255),
                keyShadowColor = Color.argb(95, 0, 0, 0),
                specularGlowColor = Color.argb(115, 210, 236, 255),
                textPrimary = Color.parseColor("#F4F7FF"),
                textSecondary = Color.parseColor("#9DB0D4"),
                textOnAccent = Color.WHITE,
                activeShiftFill = accentStart
            )
        } else {
            val normalTopAlpha = (opacity * 195 + 48).toInt().coerceIn(85, 246)
            val normalBotAlpha = (opacity * 165 + 42).toInt().coerceIn(72, 232)
            val specialAlpha = (opacity * 150 + 42).toInt().coerceIn(70, 215)
            GlassPalette(
                isDark = false,
                isIncognito = false,
                panelTopColor = Color.argb(204, 224, 234, 248),
                panelBottomColor = Color.argb(228, 208, 222, 242),
                keyNormalTop = Color.argb(normalTopAlpha, 255, 255, 255),
                keyNormalBottom = Color.argb(normalBotAlpha, 240, 246, 255),
                keyNormalPressed = Color.argb(245, 214, 232, 255),
                keySpecialTop = Color.argb(specialAlpha, 216, 229, 248),
                keySpecialBottom = Color.argb((specialAlpha * 0.9f).toInt(), 196, 213, 238),
                keySpecialPressed = Color.argb(235, 178, 204, 242),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(235, 255, 255, 255),
                keyBorderBottom = Color.argb(95, 165, 190, 224),
                keyShadowColor = Color.argb(34, 22, 42, 78),
                specularGlowColor = Color.argb(150, 255, 255, 255),
                textPrimary = Color.parseColor("#141C2B"),
                textSecondary = Color.parseColor("#4B5B78"),
                textOnAccent = Color.WHITE,
                activeShiftFill = accentStart
            )
        }
    }

    private fun resolveAccentColors(
        context: Context,
        prefs: KeyboardPrefs,
        incognitoActive: Boolean
    ): Triple<Int, Int, Int> {
        if (incognitoActive) {
            return Triple(
                Color.parseColor("#7C4DFF"),
                Color.parseColor("#536DFE"),
                Color.parseColor("#5E35B1")
            )
        }
        if (prefs.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val c1 = ContextCompat.getColor(context, android.R.color.system_accent1_500)
                val c2 = ContextCompat.getColor(context, android.R.color.system_accent1_400)
                val c3 = ContextCompat.getColor(context, android.R.color.system_accent1_700)
                return Triple(c1, c2, c3)
            } catch (_: Exception) {
            }
        }
        return Triple(
            Color.parseColor("#1874F8"),
            Color.parseColor("#0EA5E9"),
            Color.parseColor("#0E5BD4")
        )
    }

    fun applyWindowGlassBlur(window: Window?, blurRadiusPx: Int = 68) {
        if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            val wm = window.windowManager
            if (wm != null && wm.isCrossWindowBlurEnabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.setBackgroundBlurRadius(blurRadiusPx)
                window.attributes = window.attributes.apply {
                    blurBehindRadius = (blurRadiusPx / 2).coerceAtLeast(16)
                }
            }
        } catch (_: Exception) {
        }
    }
}
