package com.example.coloros17ime.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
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
    val bloomColor: Int,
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
    val glideTrailColor: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val subHintColor: Int,
    val textOnAccent: Int,
    val activeShiftFill: Int
)

object GlassThemeEngine {

    fun isDarkEffective(context: Context, prefs: KeyboardPrefs): Boolean {
        // Specific presets override light/dark when explicitly selected
        when (prefs.glassPreset) {
            1, 2 -> return false // Porcelain Ice / Glacier Blue
            3, 4 -> return true  // Obsidian Smoke / Aurora Lavender
        }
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
        incognitoActive: Boolean = false,
        hasWallpaper: Boolean = false
    ): GlassPalette {
        val dark = isDarkEffective(context, prefs) || incognitoActive
        val sliderNorm = ((prefs.keyOpacityPct.coerceIn(25, 95) - 25f) / 70f).coerceIn(0f, 1f)
        val (accentStart, accentEnd, accentPressed) = resolveAccentColors(context, prefs, incognitoActive)

        // When user has custom frosted photo background, keep panel slightly more translucent so photo glows softly
        val wpAlphaOffset = if (hasWallpaper) -38 else 0

        return if (dark) {
            val panelTopAlpha = (206 + sliderNorm * 40 + wpAlphaOffset).toInt().coerceIn(155, 246)
            val panelBotAlpha = (224 + sliderNorm * 28 + wpAlphaOffset).toInt().coerceIn(170, 252)
            val normalTopAlpha = (162 + sliderNorm * 68).toInt().coerceIn(145, 234)
            val normalBotAlpha = (132 + sliderNorm * 64).toInt().coerceIn(118, 206)
            val specialAlpha = (145 + sliderNorm * 64).toInt().coerceIn(130, 214)

            val isAurora = prefs.glassPreset == 4 && !incognitoActive
            val isObsidian = prefs.glassPreset == 3 && !incognitoActive

            val topPanel = when {
                incognitoActive -> Color.argb(panelTopAlpha, 26, 20, 44)
                isAurora -> Color.argb(panelTopAlpha, 34, 24, 58)
                isObsidian -> Color.argb(panelTopAlpha, 18, 20, 26)
                else -> Color.argb(panelTopAlpha, 22, 29, 44)
            }
            val botPanel = when {
                incognitoActive -> Color.argb(panelBotAlpha, 16, 12, 30)
                isAurora -> Color.argb(panelBotAlpha, 19, 14, 38)
                isObsidian -> Color.argb(panelBotAlpha, 10, 12, 16)
                else -> Color.argb(panelBotAlpha, 14, 19, 31)
            }
            val bloom = when {
                incognitoActive -> Color.argb(50, 132, 86, 255)
                isAurora -> Color.argb(58, 174, 114, 255)
                isObsidian -> Color.argb(28, 160, 175, 200)
                else -> Color.argb(38, 72, 148, 255)
            }
            val keyTop = when {
                isAurora -> Color.argb(normalTopAlpha, 76, 62, 118)
                isObsidian -> Color.argb(normalTopAlpha, 54, 58, 68)
                else -> Color.argb(normalTopAlpha, 66, 82, 114)
            }
            val keyBot = when {
                isAurora -> Color.argb(normalBotAlpha, 50, 40, 82)
                isObsidian -> Color.argb(normalBotAlpha, 36, 40, 48)
                else -> Color.argb(normalBotAlpha, 44, 56, 82)
            }
            val specTop = when {
                isAurora -> Color.argb(specialAlpha, 52, 42, 88)
                isObsidian -> Color.argb(specialAlpha, 36, 40, 48)
                else -> Color.argb(specialAlpha, 42, 56, 86)
            }

            GlassPalette(
                isDark = true,
                isIncognito = incognitoActive,
                panelTopColor = topPanel,
                panelBottomColor = botPanel,
                panelBorderColor = if (isAurora) Color.argb(165, 226, 204, 255) else Color.argb(150, 194, 222, 255),
                bloomColor = bloom,
                toolbarPillFill = specTop,
                toolbarPillBorder = Color.argb(135, 200, 224, 255),
                keyNormalTop = keyTop,
                keyNormalBottom = keyBot,
                keyNormalPressed = Color.argb(242, 96, 128, 186),
                keyGlossTop = Color.argb(48, 232, 244, 255),
                keyGlossBottom = Color.argb(4, 232, 244, 255),
                keySpecialTop = specTop,
                keySpecialBottom = Color.argb((specialAlpha * 0.86f).toInt(), 26, 32, 50),
                keySpecialPressed = Color.argb(230, 72, 96, 146),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(158, 218, 236, 255),
                keyBorderBottom = Color.argb(48, 142, 182, 242),
                keyShadowColor = Color.argb(98, 2, 5, 14),
                specularGlowColor = Color.argb(138, 218, 240, 255),
                glideTrailColor = accentEnd,
                textPrimary = Color.parseColor("#F5F8FF"),
                textSecondary = Color.parseColor("#AEC2E4"),
                subHintColor = Color.argb(130, 196, 216, 248),
                textOnAccent = Color.WHITE,
                activeShiftFill = accentStart
            )
        } else {
            val panelTopAlpha = (214 + sliderNorm * 34 + wpAlphaOffset).toInt().coerceIn(162, 248)
            val panelBotAlpha = (228 + sliderNorm * 24 + wpAlphaOffset).toInt().coerceIn(176, 252)
            val normalTopAlpha = (212 + sliderNorm * 40).toInt().coerceIn(198, 252)
            val normalBotAlpha = (194 + sliderNorm * 44).toInt().coerceIn(182, 244)
            val specialAlpha = (186 + sliderNorm * 48).toInt().coerceIn(172, 238)

            val isGlacier = prefs.glassPreset == 2
            val isPorcelain = prefs.glassPreset == 1

            val topPanel = when {
                isGlacier -> Color.argb(panelTopAlpha, 214, 236, 254)
                isPorcelain -> Color.argb(panelTopAlpha, 242, 245, 250)
                else -> Color.argb(panelTopAlpha, 232, 240, 252)
            }
            val botPanel = when {
                isGlacier -> Color.argb(panelBotAlpha, 190, 220, 248)
                isPorcelain -> Color.argb(panelBotAlpha, 226, 232, 242)
                else -> Color.argb(panelBotAlpha, 214, 227, 245)
            }
            val specTop = when {
                isGlacier -> Color.argb(specialAlpha, 194, 222, 250)
                isPorcelain -> Color.argb(specialAlpha, 222, 228, 238)
                else -> Color.argb(specialAlpha, 212, 226, 246)
            }

            GlassPalette(
                isDark = false,
                isIncognito = false,
                panelTopColor = topPanel,
                panelBottomColor = botPanel,
                panelBorderColor = Color.argb(244, 255, 255, 255),
                bloomColor = if (isGlacier) Color.argb(72, 164, 226, 255) else Color.argb(78, 255, 255, 255),
                toolbarPillFill = Color.argb(226, 248, 252, 255),
                toolbarPillBorder = Color.argb(242, 255, 255, 255),
                keyNormalTop = Color.argb(normalTopAlpha, 255, 255, 255),
                keyNormalBottom = Color.argb(normalBotAlpha, 242, 248, 255),
                keyNormalPressed = Color.argb(248, 214, 234, 255),
                keyGlossTop = Color.argb(128, 255, 255, 255),
                keyGlossBottom = Color.argb(14, 255, 255, 255),
                keySpecialTop = specTop,
                keySpecialBottom = Color.argb((specialAlpha * 0.92f).toInt(), 194, 212, 238),
                keySpecialPressed = Color.argb(240, 176, 204, 242),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(250, 255, 255, 255),
                keyBorderBottom = Color.argb(105, 152, 182, 224),
                keyShadowColor = Color.argb(34, 20, 42, 84),
                specularGlowColor = Color.argb(165, 255, 255, 255),
                glideTrailColor = accentStart,
                textPrimary = Color.parseColor("#131B2A"),
                textSecondary = Color.parseColor("#475A78"),
                subHintColor = Color.argb(128, 68, 88, 122),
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
        if (prefs.glassPreset == 4) {
            return Triple(
                Color.parseColor("#9B6BFF"),
                Color.parseColor("#6C8CFF"),
                Color.parseColor("#7B4CE8")
            )
        }
        if (prefs.glassPreset == 2) {
            return Triple(
                Color.parseColor("#0284C7"),
                Color.parseColor("#06B6D4"),
                Color.parseColor("#0369A1")
            )
        }
        if (prefs.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val c1 = ContextCompat.getColor(context, android.R.color.system_accent1_500)
                val hsv = FloatArray(3)
                Color.colorToHSV(c1, hsv)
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

    fun configureFrostedImeWindow(window: Window?, keyboardRoot: View?, isDark: Boolean) {
        if (window == null) return
        try {
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_BLUR_BEHIND or
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND
            )
            window.setDimAmount(0f)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val decorH = window.decorView.height
                val rootH = keyboardRoot?.height ?: 0
                val wm = window.windowManager
                val isStrictlyBoundedToKeyboard =
                    rootH > 0 && decorH > 0 && decorH <= rootH + 48
                val safeBlur = if (isStrictlyBoundedToKeyboard && wm?.isCrossWindowBlurEnabled == true) 48 else 0
                window.setBackgroundBlurRadius(safeBlur)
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
