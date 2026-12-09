package com.example.coloros17ime.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.example.coloros17ime.KeyboardPrefs
import kotlin.math.roundToInt

data class AccentSwatch(
    val name: String,
    val startHex: String,
    val endHex: String,
    val pressedHex: String
)

data class GlassPalette(
    val isDark: Boolean,
    val isIncognito: Boolean,
    val panelTopColor: Int,
    val panelBottomColor: Int,
    val panelBorderColor: Int,
    val bloomColorPrimary: Int,
    val bloomColorSecondary: Int,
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

/**
 * Pure-Kotlin ARGB color utilities (100% JVM unit-test safe without android.graphics.Color).
 */
object GlassColorMath {
    fun parseHexColorOrNull(raw: String): Int? {
        val cleaned = raw.trim().removePrefix("#")
        if (cleaned.length != 6 && cleaned.length != 8) return null
        val parsed = cleaned.toLongOrNull(16) ?: return null
        return if (cleaned.length == 6) {
            (0xFF000000L or parsed).toInt()
        } else {
            parsed.toInt()
        }
    }

    fun shiftBrightness(argb: Int, factor: Float): Int {
        val a = (argb ushr 24) and 0xFF
        val r = (((argb ushr 16) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        val g = (((argb ushr 8) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        val b = ((argb and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun isLightColor(argb: Int): Boolean {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        return luminance > 0.64
    }

    fun argb(alpha: Int, r: Int, g: Int, b: Int): Int {
        val a = alpha.coerceIn(0, 255)
        return (a shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }
}

object GlassThemeEngine {

    /**
     * Curated Accent Swatches for Enter & Shift keys.
     * Index 0 is Dark Graphite by default (matching sleek ColorOS 17 Dark theme).
     */
    val accentSwatches = listOf(
        AccentSwatch("Tối Graphite", "#2E3A4E", "#1F2838", "#161D2B"),
        AccentSwatch("Đen Obsidian", "#222733", "#151922", "#0E1118"),
        AccentSwatch("Xanh Đêm", "#1E3A63", "#152949", "#0E1D36"),
        AccentSwatch("Tím Than", "#3E2C5E", "#2A1E44", "#1F1533"),
        AccentSwatch("Xanh ColorOS", "#1874F8", "#0EA5E9", "#0E5BD4"),
        AccentSwatch("Ngọc Băng", "#0284C7", "#06B6D4", "#0369A1"),
        AccentSwatch("Tím Aurora", "#7C4DFF", "#6366F1", "#5B21B6"),
        AccentSwatch("Ngọc Lục", "#0F766E", "#14B8A6", "#115E59"),
        AccentSwatch("Đỏ Rượu", "#991B1B", "#DC2626", "#7F1D1D")
    )

    fun isDarkEffective(context: Context, prefs: KeyboardPrefs): Boolean {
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

        // Independent balanced sliders for Panel Opacity (20..95%), Key Opacity (20..95%), and Border Glow (0..100%)
        val panelNorm = ((prefs.panelOpacityPct.coerceIn(20, 95) - 20f) / 75f).coerceIn(0f, 1f)
        val keyNorm = ((prefs.keyOpacityPct.coerceIn(20, 95) - 20f) / 75f).coerceIn(0f, 1f)
        val borderNorm = (prefs.borderGlowPct.coerceIn(0, 100) / 100f)
        val wpOffset = if (hasWallpaper) -36 else 0

        val (accentStart, accentEnd, accentPressed) = resolveAccentColors(context, prefs, incognitoActive)
        val onAccentText = if (GlassColorMath.isLightColor(accentStart)) Color.parseColor("#111928") else Color.WHITE

        return if (dark) {
            // Balanced Dark ColorOS 17 Frosted Glass: smooth frosted depth, sharp text contrast
            val panelTopAlpha = (96 + panelNorm * 138 + wpOffset).roundToInt().coerceIn(70, 238)
            val panelBotAlpha = (118 + panelNorm * 124 + wpOffset).roundToInt().coerceIn(88, 246)
            val normalTopAlpha = (84 + keyNorm * 144).roundToInt().coerceIn(66, 232)
            val normalBotAlpha = (62 + keyNorm * 126).roundToInt().coerceIn(48, 198)
            val specialAlpha = (74 + keyNorm * 128).roundToInt().coerceIn(58, 208)

            val panelRimAlpha = (borderNorm * 235f).roundToInt().coerceIn(0, 240)
            val keyRimTopAlpha = (borderNorm * 220f).roundToInt().coerceIn(0, 230)
            val keyRimBotAlpha = (borderNorm * 78f).roundToInt().coerceIn(0, 90)
            val glossTopAlpha = (16 + borderNorm * 62f).roundToInt().coerceIn(8, 86)

            val isAurora = prefs.glassPreset == 4 && !incognitoActive
            val isObsidian = prefs.glassPreset == 3 && !incognitoActive

            val topPanel = when {
                incognitoActive -> Color.argb(panelTopAlpha, 26, 18, 46)
                isAurora -> Color.argb(panelTopAlpha, 34, 24, 58)
                isObsidian -> Color.argb(panelTopAlpha, 16, 18, 24)
                else -> Color.argb(panelTopAlpha, 20, 26, 39) // Refined Dark Slate ColorOS 17
            }
            val botPanel = when {
                incognitoActive -> Color.argb(panelBotAlpha, 14, 10, 28)
                isAurora -> Color.argb(panelBotAlpha, 18, 13, 36)
                isObsidian -> Color.argb(panelBotAlpha, 10, 11, 15)
                else -> Color.argb(panelBotAlpha, 12, 16, 25)
            }
            val bloom1 = when {
                incognitoActive -> Color.argb(96, 134, 88, 248)
                isAurora -> Color.argb(115, 168, 112, 248)
                isObsidian -> Color.argb(66, 142, 156, 182)
                else -> Color.argb(88, 76, 118, 188) // Subtle calm twilight blue-steel bloom
            }
            val bloom2 = when {
                incognitoActive -> Color.argb(78, 84, 116, 238)
                isAurora -> Color.argb(92, 102, 156, 244)
                isObsidian -> Color.argb(52, 102, 114, 142)
                else -> Color.argb(72, 92, 104, 162)
            }
            val keyTop = when {
                isAurora -> Color.argb(normalTopAlpha, 82, 68, 128)
                isObsidian -> Color.argb(normalTopAlpha, 58, 63, 74)
                else -> Color.argb(normalTopAlpha, 68, 80, 106)
            }
            val keyBot = when {
                isAurora -> Color.argb(normalBotAlpha, 48, 38, 84)
                isObsidian -> Color.argb(normalBotAlpha, 35, 39, 48)
                else -> Color.argb(normalBotAlpha, 42, 50, 70)
            }
            val specTop = when {
                isAurora -> Color.argb(specialAlpha, 54, 44, 94)
                isObsidian -> Color.argb(specialAlpha, 38, 42, 52)
                else -> Color.argb(specialAlpha, 44, 54, 76)
            }

            val rimRgb = if (isAurora) Triple(224, 204, 255) else Triple(208, 224, 248)

            GlassPalette(
                isDark = true,
                isIncognito = incognitoActive,
                panelTopColor = topPanel,
                panelBottomColor = botPanel,
                panelBorderColor = Color.argb(panelRimAlpha, rimRgb.first, rimRgb.second, rimRgb.third),
                bloomColorPrimary = bloom1,
                bloomColorSecondary = bloom2,
                toolbarPillFill = specTop,
                toolbarPillBorder = Color.argb((keyRimTopAlpha * 0.85f).roundToInt(), rimRgb.first, rimRgb.second, rimRgb.third),
                keyNormalTop = keyTop,
                keyNormalBottom = keyBot,
                keyNormalPressed = Color.argb(236, 98, 118, 156),
                keyGlossTop = Color.argb(glossTopAlpha, 236, 246, 255),
                keyGlossBottom = Color.argb(6, 236, 246, 255),
                keySpecialTop = specTop,
                keySpecialBottom = Color.argb((specialAlpha * 0.84f).roundToInt(), 25, 31, 46),
                keySpecialPressed = Color.argb(226, 70, 86, 120),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(keyRimTopAlpha, rimRgb.first, rimRgb.second, rimRgb.third),
                keyBorderBottom = Color.argb(keyRimBotAlpha, 146, 174, 218),
                keyShadowColor = Color.argb(96, 2, 4, 12),
                specularGlowColor = Color.argb(140, 222, 238, 255),
                glideTrailColor = if (GlassColorMath.isLightColor(accentStart)) accentStart else Color.parseColor("#7CC4FF"),
                textPrimary = Color.parseColor("#F4F7FF"),
                textSecondary = Color.parseColor("#ABBCD8"),
                subHintColor = Color.argb(145, 198, 214, 242),
                textOnAccent = onAccentText,
                activeShiftFill = accentStart
            )
        } else {
            // Balanced Light ColorOS 17 Frosted Glass (Default Light, Porcelain Ice, Glacier Blue)
            val panelTopAlpha = (118 + panelNorm * 124 + wpOffset).roundToInt().coerceIn(88, 244)
            val panelBotAlpha = (140 + panelNorm * 108 + wpOffset).roundToInt().coerceIn(104, 250)
            val normalTopAlpha = (132 + keyNorm * 116).roundToInt().coerceIn(112, 248)
            val normalBotAlpha = (108 + keyNorm * 122).roundToInt().coerceIn(92, 234)
            val specialAlpha = (112 + keyNorm * 114).roundToInt().coerceIn(96, 230)

            val panelRimAlpha = (borderNorm * 250f).roundToInt().coerceIn(0, 252)
            val keyRimTopAlpha = (borderNorm * 245f).roundToInt().coerceIn(0, 252)
            val keyRimBotAlpha = (borderNorm * 125f).roundToInt().coerceIn(0, 140)
            val glossTopAlpha = (28 + borderNorm * 125f).roundToInt().coerceIn(16, 160)

            val isGlacier = prefs.glassPreset == 2
            val isPorcelain = prefs.glassPreset == 1

            val topPanel = when {
                isGlacier -> Color.argb(panelTopAlpha, 208, 234, 252)
                isPorcelain -> Color.argb(panelTopAlpha, 242, 246, 252)
                else -> Color.argb(panelTopAlpha, 226, 236, 248)
            }
            val botPanel = when {
                isGlacier -> Color.argb(panelBotAlpha, 186, 218, 244)
                isPorcelain -> Color.argb(panelBotAlpha, 226, 232, 242)
                else -> Color.argb(panelBotAlpha, 208, 222, 240)
            }
            val bloom1 = when {
                isGlacier -> Color.argb(128, 128, 210, 252)
                isPorcelain -> Color.argb(150, 255, 255, 255)
                else -> Color.argb(138, 255, 255, 255)
            }
            val bloom2 = when {
                isGlacier -> Color.argb(98, 152, 198, 248)
                isPorcelain -> Color.argb(95, 210, 222, 242)
                else -> Color.argb(104, 184, 212, 244)
            }
            val specTop = when {
                isGlacier -> Color.argb(specialAlpha, 192, 220, 246)
                isPorcelain -> Color.argb(specialAlpha, 222, 228, 238)
                else -> Color.argb(specialAlpha, 208, 222, 242)
            }

            GlassPalette(
                isDark = false,
                isIncognito = false,
                panelTopColor = topPanel,
                panelBottomColor = botPanel,
                panelBorderColor = Color.argb(panelRimAlpha, 255, 255, 255),
                bloomColorPrimary = bloom1,
                bloomColorSecondary = bloom2,
                toolbarPillFill = Color.argb((normalTopAlpha * 0.92f).roundToInt().coerceIn(110, 232), 250, 253, 255),
                toolbarPillBorder = Color.argb(keyRimTopAlpha, 255, 255, 255),
                keyNormalTop = Color.argb(normalTopAlpha, 255, 255, 255),
                keyNormalBottom = Color.argb(normalBotAlpha, 238, 245, 254),
                keyNormalPressed = Color.argb(246, 214, 228, 246),
                keyGlossTop = Color.argb(glossTopAlpha, 255, 255, 255),
                keyGlossBottom = Color.argb(14, 255, 255, 255),
                keySpecialTop = specTop,
                keySpecialBottom = Color.argb((specialAlpha * 0.90f).roundToInt(), 190, 208, 234),
                keySpecialPressed = Color.argb(238, 176, 200, 234),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(keyRimTopAlpha, 255, 255, 255),
                keyBorderBottom = Color.argb(keyRimBotAlpha, 148, 178, 218),
                keyShadowColor = Color.argb(36, 18, 38, 76),
                specularGlowColor = Color.argb(165, 255, 255, 255),
                glideTrailColor = accentStart,
                textPrimary = Color.parseColor("#131B2A"),
                textSecondary = Color.parseColor("#475A76"),
                subHintColor = Color.argb(138, 62, 82, 114),
                textOnAccent = onAccentText,
                activeShiftFill = accentStart
            )
        }
    }

    fun resolvePrimaryAccentColor(context: Context, prefs: KeyboardPrefs): Int =
        resolveAccentColors(context, prefs, incognitoActive = false).first

    private fun resolveAccentColors(
        context: Context,
        prefs: KeyboardPrefs,
        incognitoActive: Boolean
    ): Triple<Int, Int, Int> {
        if (incognitoActive) {
            return Triple(
                Color.parseColor("#5B3EC4"),
                Color.parseColor("#4338CA"),
                Color.parseColor("#3730A3")
            )
        }

        // Dynamic Color overrides swatches when explicitly enabled by user
        if (prefs.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val c1 = ContextCompat.getColor(context, android.R.color.system_accent1_600)
                val c2 = ContextCompat.getColor(context, android.R.color.system_accent1_700)
                val c3 = ContextCompat.getColor(context, android.R.color.system_accent1_800)
                return Triple(c1, c2, c3)
            } catch (_: Exception) {
            }
        }

        // Custom Hex color mode (-1)
        if (prefs.accentPresetIndex == -1) {
            val base = GlassColorMath.parseHexColorOrNull(prefs.customAccentHex)
            if (base != null) {
                val end = GlassColorMath.shiftBrightness(base, 0.80f)
                val pressed = GlassColorMath.shiftBrightness(base, 0.64f)
                return Triple(base, end, pressed)
            }
        }

        // Curated swatch index (default 0 = Dark Graphite #2E3A4E -> #1F2838)
        val swatch = accentSwatches.getOrElse(prefs.accentPresetIndex.coerceIn(0, accentSwatches.lastIndex)) {
            accentSwatches[0]
        }
        return Triple(
            Color.parseColor(swatch.startHex),
            Color.parseColor(swatch.endHex),
            Color.parseColor(swatch.pressedHex)
        )
    }

    /**
     * Applies user-adjustable GPU Gaussian RenderEffect blur (0..60px) strictly to the
     * internal keyboard glass backdrop view so the app behind the IME stays 100% sharp.
     */
    fun applyGpuGlassBlurToBackdrop(
        backdropView: View,
        cornerRadiusPx: Float,
        roundAllCorners: Boolean,
        blurRadiusPx: Int
    ) {
        backdropView.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (roundAllCorners) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                } else {
                    outline.setRoundRect(0, 0, view.width, view.height + cornerRadiusPx.toInt(), cornerRadiusPx)
                }
            }
        }
        backdropView.clipToOutline = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val r = blurRadiusPx.coerceIn(0, 60).toFloat()
                if (r >= 1f) {
                    backdropView.setRenderEffect(
                        RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
                    )
                } else {
                    backdropView.setRenderEffect(null)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun configureFrostedImeWindow(window: Window?, isDark: Boolean) {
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
