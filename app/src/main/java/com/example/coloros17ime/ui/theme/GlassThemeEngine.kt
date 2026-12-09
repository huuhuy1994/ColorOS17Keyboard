package com.example.coloros17ime.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.example.coloros17ime.KeyboardPrefs

data class GlassPalette(
    val isDark: Boolean,
    val isIncognito: Boolean,
    val panelTopColor: Int,
    val panelBottomColor: Int,
    val panelBorderColor: Int,
    val toolbarPillFill: Int,
    val toolbarPillBorder: Int,
    val keyNormalTop: Int,
    val keyNormalBottom: Int,
    val keyNormalPressed: Int,
    val keyGlossTop: Int,
    val keyGlossBottom: Int,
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
            // True translucent Dark Liquid Glass: allows background app to subtly shine through keyboard panel
            val panelTopAlpha = (opacity * 118 + 56).toInt().coerceIn(72, 185)
            val panelBotAlpha = (opacity * 125 + 72).toInt().coerceIn(88, 205)
            val normalTopAlpha = (opacity * 128 + 46).toInt().coerceIn(60, 182)
            val normalBotAlpha = (opacity * 100 + 32).toInt().coerceIn(44, 148)
            val specialAlpha = (opacity * 108 + 38).toInt().coerceIn(50, 162)

            val topPanel = if (incognitoActive) {
                Color.argb(panelTopAlpha, 28, 18, 52)
            } else {
                Color.argb(panelTopAlpha, 16, 25, 44)
            }
            val botPanel = if (incognitoActive) {
                Color.argb(panelBotAlpha, 16, 10, 34)
            } else {
                Color.argb(panelBotAlpha, 10, 16, 30)
            }
            GlassPalette(
                isDark = true,
                isIncognito = incognitoActive,
                panelTopColor = topPanel,
                panelBottomColor = botPanel,
                panelBorderColor = Color.argb(128, 178, 214, 255),
                toolbarPillFill = Color.argb((normalTopAlpha * 0.85f).toInt().coerceIn(55, 165), 62, 84, 124),
                toolbarPillBorder = Color.argb(135, 204, 228, 255),
                keyNormalTop = Color.argb(normalTopAlpha, 76, 98, 138),
                keyNormalBottom = Color.argb(normalBotAlpha, 40, 54, 82),
                keyNormalPressed = Color.argb((normalTopAlpha + 68).coerceAtMost(235), 104, 142, 204),
                keyGlossTop = Color.argb(58, 232, 244, 255),
                keyGlossBottom = Color.argb(6, 232, 244, 255),
                keySpecialTop = Color.argb(specialAlpha, 52, 74, 114),
                keySpecialBottom = Color.argb((specialAlpha * 0.82f).toInt(), 30, 44, 72),
                keySpecialPressed = Color.argb(210, 78, 112, 168),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(156, 220, 238, 255),
                keyBorderBottom = Color.argb(54, 148, 192, 255),
                keyShadowColor = Color.argb(82, 0, 4, 14),
                specularGlowColor = Color.argb(135, 220, 242, 255),
                textPrimary = Color.parseColor("#F6F9FF"),
                textSecondary = Color.parseColor("#B5C8EA"),
                textOnAccent = Color.WHITE,
                activeShiftFill = accentStart
            )
        } else {
            // True translucent Light Liquid Glass: crisp crystal frosted panel over sharp background app
            val panelTopAlpha = (opacity * 130 + 62).toInt().coerceIn(82, 198)
            val panelBotAlpha = (opacity * 136 + 78).toInt().coerceIn(96, 214)
            val normalTopAlpha = (opacity * 175 + 62).toInt().coerceIn(98, 242)
            val normalBotAlpha = (opacity * 145 + 48).toInt().coerceIn(82, 224)
            val specialAlpha = (opacity * 142 + 48).toInt().coerceIn(80, 212)

            GlassPalette(
                isDark = false,
                isIncognito = false,
                panelTopColor = Color.argb(panelTopAlpha, 224, 238, 254),
                panelBottomColor = Color.argb(panelBotAlpha, 202, 222, 246),
                panelBorderColor = Color.argb(228, 255, 255, 255),
                toolbarPillFill = Color.argb((normalTopAlpha * 0.85f).toInt().coerceIn(95, 225), 248, 252, 255),
                toolbarPillBorder = Color.argb(235, 255, 255, 255),
                keyNormalTop = Color.argb(normalTopAlpha, 255, 255, 255),
                keyNormalBottom = Color.argb(normalBotAlpha, 236, 246, 255),
                keyNormalPressed = Color.argb(245, 210, 232, 255),
                keyGlossTop = Color.argb(130, 255, 255, 255),
                keyGlossBottom = Color.argb(18, 255, 255, 255),
                keySpecialTop = Color.argb(specialAlpha, 212, 228, 250),
                keySpecialBottom = Color.argb((specialAlpha * 0.88f).toInt(), 188, 210, 240),
                keySpecialPressed = Color.argb(235, 174, 204, 244),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(245, 255, 255, 255),
                keyBorderBottom = Color.argb(110, 152, 184, 228),
                keyShadowColor = Color.argb(32, 18, 40, 82),
                specularGlowColor = Color.argb(165, 255, 255, 255),
                textPrimary = Color.parseColor("#111927"),
                textSecondary = Color.parseColor("#445776"),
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
                val hsv = FloatArray(3)
                Color.colorToHSV(c1, hsv)
                // Guard against dull/monochrome gray dynamic accents so Enter & Shift always stay luminous
                if (hsv[1] >= 0.22f) {
                    val c2 = ContextCompat.getColor(context, android.R.color.system_accent1_400)
                    val c3 = ContextCompat.getColor(context, android.R.color.system_accent1_700)
                    return Triple(c1, c2, c3)
                }
            } catch (_: Exception) {
            }
        }
        return Triple(
            Color.parseColor("#1874F8"),
            Color.parseColor("#0EA5E9"),
            Color.parseColor("#0E5BD4")
        )
    }

    /**
     * Ensures the underlying app remains 100% razor-sharp (NEVER blurs the screen behind the IME)
     * while making the IME window surface itself transparent so the Liquid Glass sheet floats cleanly.
     */
    fun configureTransparentImeWindow(window: Window?, isDark: Boolean) {
        if (window == null) return
        try {
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_BLUR_BEHIND or
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND
            )
            window.setDimAmount(0f)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.setBackgroundBlurRadius(0)
                window.attributes = window.attributes.apply {
                    blurBehindRadius = 0
                }
            }
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightNavigationBars = !isDark
            }
        } catch (_: Exception) {
        }
    }
}
