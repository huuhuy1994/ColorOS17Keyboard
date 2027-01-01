package com.example.coloros17ime.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.example.coloros17ime.KeyboardPrefs
import java.lang.ref.WeakReference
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
    val activeShiftFill: Int,
    /** Kính nhìn xuyên xuống ứng dụng phía sau: không vẽ dải màu, không bẻ cong nền. */
    val clear: Boolean = false
)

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

    private var appliedWindow: WeakReference<Window>? = null
    private var appliedRequest: List<Any>? = null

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
            1, 2 -> return false
            3, 4 -> return true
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

    fun isPowerSaveMode(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Throwable) {
            false
        }
    }

    fun isHardwareWindowBlurSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.isCrossWindowBlurEnabled == true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Lowest panel alpha that keeps the app behind from showing through as readable text.
     * Without real blur a translucent panel mixes two layers of letters (the bug in the landscape video),
     * so the panel turns solid; the glass look then comes from the sheen, grain and light orbs alone.
     */
    fun panelAlphaFloor(
        prefs: KeyboardPrefs,
        hardwareBlurActive: Boolean,
        hasWallpaper: Boolean,
        isLandscape: Boolean
    ): Int = panelAlphaFloor(prefs.legibilityGuard, prefs.glassBlurRadius, hardwareBlurActive, hasWallpaper, isLandscape)

    internal fun panelAlphaFloor(
        guard: Boolean,
        blurRadius: Int,
        hardwareBlurActive: Boolean,
        hasWallpaper: Boolean,
        isLandscape: Boolean
    ): Int = when {
        !guard || hasWallpaper -> 0
        !hardwareBlurActive -> 255
        // Nằm ngang bàn phím che nửa màn hình nên giữ nền đậm hơn; độ mờ thấp thì đậm dần, không nhảy bậc
        else -> maxOf(if (isLandscape) 150 else 0, 110 * (20 - blurRadius).coerceIn(0, 20) / 20)
    }

    /**
     * Độ đậm của lớp phủ trên ứng dụng đã được máy làm mờ. [norm] 0 là trong nhất, 1 là gần đặc.
     * Mức gốc 0,4 cho ra khoảng 40% ở trên và 50% ở dưới với nền tối.
     */
    internal fun clearAlpha(dark: Boolean, norm: Float, top: Boolean): Int = when {
        dark && top -> 10 + 230 * norm
        dark -> 40 + 210 * norm
        top -> 24 + 226 * norm
        else -> 44 + 206 * norm
    }.roundToInt().coerceIn(0, 250)

    /** Độ nhòe thật (px) mà hệ thống áp lên ứng dụng phía sau. */
    fun surfaceBlurPx(blurStrength: Int): Int = (blurStrength.coerceIn(0, 80) * 1.85f).roundToInt()

    fun buildPalette(
        context: Context,
        prefs: KeyboardPrefs,
        incognitoActive: Boolean = false,
        hasWallpaper: Boolean = false,
        hardwareBlurActive: Boolean = isHardwareWindowBlurSupported(context) && prefs.lastImeHwBlurActive,
        isLandscape: Boolean = false
    ): GlassPalette {
        val dark = isDarkEffective(context, prefs) || incognitoActive
        val panelFloor = panelAlphaFloor(prefs, hardwareBlurActive, hasWallpaper, isLandscape)

        val clear = hardwareBlurActive && !hasWallpaper
        val panelNorm = 1f - prefs.glassClarityPct / 100f
        val keyNorm = 1f - prefs.keyClarityPct / 100f
        val blurNorm = (prefs.glassBlurRadius.coerceIn(0, 80) / 80f)
        val borderNorm = (prefs.borderGlowPct.coerceIn(0, 100) / 100f)
        val wpOffset = if (hasWallpaper) -28 else 0

        // CRITICAL FIX FOR PREVIEW == REALITY & FACEBOOK READABILITY:
        // When OS cross-window blur is OFF (e.g., Power Saving Mode at 11% or ROM blocks IME blur),
        // the `glassBlurRadius` slider acts as an Acrylic Frost Diffusion Shield (+0..+168 panel alpha,
        // +0..+88 key alpha) so increasing "Độ nhòe kính" smoothly frosts out sharp underlying app text!
        val acrylicPanelBoost = if (!hardwareBlurActive && !hasWallpaper) (blurNorm * 168f).roundToInt() else 0
        val acrylicKeyBoost = if (!hardwareBlurActive) (blurNorm * 88f).roundToInt() else 0

        val (accentStart, accentEnd, accentPressed) = resolveAccentColors(context, prefs, incognitoActive)
        val onAccentText = if (GlassColorMath.isLightColor(accentStart)) Color.parseColor("#111928") else Color.WHITE

        return if (dark) {
            val panelTopAlpha = (if (clear) clearAlpha(true, panelNorm, true) else (32 + panelNorm * 196 + acrylicPanelBoost + wpOffset).roundToInt().coerceIn(26, 244)).coerceAtLeast(panelFloor)
            val panelBotAlpha = (if (clear) clearAlpha(true, panelNorm, false) else (46 + panelNorm * 194 + acrylicPanelBoost + wpOffset).roundToInt().coerceIn(36, 250)).coerceAtLeast(panelFloor)
            val normalTopAlpha = (54 + keyNorm * 176 + acrylicKeyBoost).roundToInt().coerceIn(48, 240)
            val normalBotAlpha = (38 + keyNorm * 160 + (acrylicKeyBoost * 0.85f).roundToInt()).roundToInt().coerceIn(32, 214)
            val specialAlpha = (46 + keyNorm * 166 + (acrylicKeyBoost * 0.85f).roundToInt()).roundToInt().coerceIn(40, 222)

            val panelRimAlpha = (borderNorm * 245f).roundToInt().coerceIn(0, 250)
            val keyRimTopAlpha = (borderNorm * 235f).roundToInt().coerceIn(0, 240)
            val keyRimBotAlpha = (borderNorm * 88f).roundToInt().coerceIn(0, 96)
            val glossTopAlpha = (borderNorm * 78f).roundToInt().coerceIn(0, 88)

            val isAurora = prefs.glassPreset == 4 && !incognitoActive
            val isObsidian = prefs.glassPreset == 3 && !incognitoActive

            val topPanel = when {
                incognitoActive -> Color.argb(panelTopAlpha, 28, 18, 50)
                isAurora -> Color.argb(panelTopAlpha, 38, 26, 66)
                isObsidian -> Color.argb(panelTopAlpha, 16, 18, 24)
                clear -> Color.argb(panelTopAlpha, 14, 20, 32)
                else -> Color.argb(panelTopAlpha, 20, 27, 42)
            }
            val botPanel = when {
                incognitoActive -> Color.argb(panelBotAlpha, 16, 10, 32)
                isAurora -> Color.argb(panelBotAlpha, 20, 14, 42)
                isObsidian -> Color.argb(panelBotAlpha, 10, 11, 16)
                clear -> Color.argb(panelBotAlpha, 10, 15, 25)
                else -> Color.argb(panelBotAlpha, 12, 16, 28)
            }
            val bloomScale = (0.35f + panelNorm * 0.65f)
            val bloom1 = when {
                incognitoActive -> Color.argb((84 * bloomScale).roundToInt(), 138, 92, 248)
                isAurora -> Color.argb((105 * bloomScale).roundToInt(), 174, 118, 250)
                isObsidian -> Color.argb((58 * bloomScale).roundToInt(), 148, 162, 190)
                else -> Color.argb((78 * bloomScale).roundToInt(), 82, 128, 202)
            }
            val bloom2 = when {
                incognitoActive -> Color.argb((68 * bloomScale).roundToInt(), 88, 122, 240)
                isAurora -> Color.argb((84 * bloomScale).roundToInt(), 106, 164, 246)
                isObsidian -> Color.argb((46 * bloomScale).roundToInt(), 108, 120, 148)
                else -> Color.argb((64 * bloomScale).roundToInt(), 96, 112, 174)
            }
            val keyTop = when {
                isAurora -> Color.argb(normalTopAlpha, 86, 72, 136)
                isObsidian -> Color.argb(normalTopAlpha, 60, 66, 78)
                else -> Color.argb(normalTopAlpha, 72, 86, 114)
            }
            val keyBot = when {
                isAurora -> Color.argb(normalBotAlpha, 50, 40, 88)
                isObsidian -> Color.argb(normalBotAlpha, 36, 40, 50)
                else -> Color.argb(normalBotAlpha, 44, 54, 76)
            }
            val specTop = when {
                isAurora -> Color.argb(specialAlpha, 56, 46, 98)
                isObsidian -> Color.argb(specialAlpha, 40, 44, 56)
                else -> Color.argb(specialAlpha, 46, 58, 82)
            }
            val rimRgb = if (isAurora) Triple(226, 206, 255) else Triple(212, 228, 252)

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
                keyNormalPressed = Color.argb(236, 102, 124, 164),
                keyGlossTop = Color.argb(glossTopAlpha, 236, 246, 255),
                keyGlossBottom = Color.argb(6, 236, 246, 255),
                keySpecialTop = specTop,
                keySpecialBottom = Color.argb((specialAlpha * 0.84f).roundToInt(), 26, 32, 48),
                keySpecialPressed = Color.argb(226, 72, 90, 126),
                keyAccentStart = accentStart,
                keyAccentEnd = accentEnd,
                keyAccentPressed = accentPressed,
                keyBorderTop = Color.argb(keyRimTopAlpha, rimRgb.first, rimRgb.second, rimRgb.third),
                keyBorderBottom = Color.argb(keyRimBotAlpha, 148, 178, 224),
                keyShadowColor = Color.argb((54 + keyNorm * 48).roundToInt(), 2, 4, 12),
                specularGlowColor = Color.argb(145, 222, 238, 255),
                glideTrailColor = if (GlassColorMath.isLightColor(accentStart)) accentStart else Color.parseColor("#7CC4FF"),
                textPrimary = Color.parseColor("#F5F8FF"),
                textSecondary = Color.parseColor(if (clear) "#CCD9EE" else "#B0C2DE"),
                subHintColor = if (clear) Color.argb(205, 214, 226, 248) else Color.argb(150, 200, 216, 244),
                textOnAccent = onAccentText,
                activeShiftFill = accentStart,
                clear = clear
            )
        } else {
            val panelTopAlpha = (if (clear) clearAlpha(false, panelNorm, true) else (42 + panelNorm * 196 + acrylicPanelBoost + wpOffset).roundToInt().coerceIn(34, 246)).coerceAtLeast(panelFloor)
            val panelBotAlpha = (if (clear) clearAlpha(false, panelNorm, false) else (58 + panelNorm * 188 + acrylicPanelBoost + wpOffset).roundToInt().coerceIn(46, 250)).coerceAtLeast(panelFloor)
            val normalTopAlpha = (64 + keyNorm * 180 + acrylicKeyBoost).roundToInt().coerceIn(54, 248)
            val normalBotAlpha = (48 + keyNorm * 182 + (acrylicKeyBoost * 0.85f).roundToInt()).roundToInt().coerceIn(40, 238)
            val specialAlpha = (56 + keyNorm * 172 + (acrylicKeyBoost * 0.85f).roundToInt()).roundToInt().coerceIn(46, 234)

            val panelRimAlpha = (borderNorm * 252f).roundToInt().coerceIn(0, 254)
            val keyRimTopAlpha = (borderNorm * 248f).roundToInt().coerceIn(0, 254)
            val keyRimBotAlpha = (borderNorm * 130f).roundToInt().coerceIn(0, 145)
            val glossTopAlpha = (borderNorm * 150f).roundToInt().coerceIn(0, 165)

            val isGlacier = prefs.glassPreset == 2
            val isPorcelain = prefs.glassPreset == 1

            val topPanel = when {
                isGlacier -> Color.argb(panelTopAlpha, 208, 234, 252)
                isPorcelain -> Color.argb(panelTopAlpha, 242, 246, 252)
                clear -> Color.argb(panelTopAlpha, 240, 246, 253)
                else -> Color.argb(panelTopAlpha, 226, 236, 248)
            }
            val botPanel = when {
                isGlacier -> Color.argb(panelBotAlpha, 186, 218, 244)
                isPorcelain -> Color.argb(panelBotAlpha, 226, 232, 242)
                clear -> Color.argb(panelBotAlpha, 232, 240, 250)
                else -> Color.argb(panelBotAlpha, 208, 222, 240)
            }
            val bloomScale = (0.35f + panelNorm * 0.65f)
            val bloom1 = when {
                isGlacier -> Color.argb((118 * bloomScale).roundToInt(), 128, 210, 252)
                isPorcelain -> Color.argb((138 * bloomScale).roundToInt(), 255, 255, 255)
                else -> Color.argb((126 * bloomScale).roundToInt(), 255, 255, 255)
            }
            val bloom2 = when {
                isGlacier -> Color.argb((92 * bloomScale).roundToInt(), 152, 198, 248)
                isPorcelain -> Color.argb((88 * bloomScale).roundToInt(), 210, 222, 242)
                else -> Color.argb((96 * bloomScale).roundToInt(), 184, 212, 244)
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
                toolbarPillFill = Color.argb((normalTopAlpha * 0.92f).roundToInt().coerceIn(55, 232), 250, 253, 255),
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
                keyShadowColor = Color.argb((22 + keyNorm * 22).roundToInt(), 18, 38, 76),
                specularGlowColor = Color.argb(165, 255, 255, 255),
                glideTrailColor = accentStart,
                textPrimary = Color.parseColor("#131B2A"),
                textSecondary = Color.parseColor(if (clear) "#33445E" else "#475A76"),
                subHintColor = if (clear) Color.argb(200, 44, 60, 88) else Color.argb(138, 62, 82, 114),
                textOnAccent = onAccentText,
                activeShiftFill = accentStart,
                clear = clear
            )
        }
    }

    /** Dải sáng sau kính, theo bộ màu. Có ảnh nền riêng thì không vẽ. */
    fun ribbons(prefs: KeyboardPrefs, palette: GlassPalette, hasWallpaper: Boolean, variant: Int = 0): LiquidRibbons? {
        if (hasWallpaper) return null
        fun c(a: String, b: String, d: String, k: Float = 1f) =
            LiquidRibbons(palette.isDark, Color.parseColor(a), Color.parseColor(b), Color.parseColor(d), k, variant)
        return when {
            palette.isIncognito -> c("#5B3EC4", "#3B3F9E", "#7C3AA8")
            palette.isDark && prefs.glassPreset == 3 -> c("#4A566B", "#323C4E", "#5A6175", 0.8f)
            palette.isDark && prefs.glassPreset == 4 -> c("#7C4DFF", "#3E63C8", "#A8479C")
            palette.isDark -> c("#2C62D6", "#12808F", "#5B3FC4")
            prefs.glassPreset == 1 -> c("#C4D3EC", "#D5DFEF", "#CCD0EA", 0.8f)
            prefs.glassPreset == 2 -> c("#8FC8FF", "#9FE3EE", "#B2C6FF")
            else -> c("#A9C4FF", "#A6EBDD", "#CDBBFF")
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

        if (prefs.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val c1 = ContextCompat.getColor(context, android.R.color.system_accent1_600)
                val c2 = ContextCompat.getColor(context, android.R.color.system_accent1_700)
                val c3 = ContextCompat.getColor(context, android.R.color.system_accent1_800)
                return Triple(c1, c2, c3)
            } catch (_: Throwable) {
            }
        }

        if (prefs.accentPresetIndex == -1) {
            val base = GlassColorMath.parseHexColorOrNull(prefs.customAccentHex)
            if (base != null) {
                val end = GlassColorMath.shiftBrightness(base, 0.80f)
                val pressed = GlassColorMath.shiftBrightness(base, 0.64f)
                return Triple(base, end, pressed)
            }
        }

        val swatch = accentSwatches.getOrElse(prefs.accentPresetIndex.coerceIn(0, accentSwatches.lastIndex)) {
            accentSwatches[0]
        }
        return Triple(
            Color.parseColor(swatch.startHex),
            Color.parseColor(swatch.endHex),
            Color.parseColor(swatch.pressedHex)
        )
    }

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
                val r = (blurRadiusPx.coerceIn(0, 80) * 0.75f)
                if (r >= 1f) {
                    backdropView.setRenderEffect(
                        RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
                    )
                } else {
                    backdropView.setRenderEffect(null)
                }
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * One-time IME Window initialization for hardware-accelerated translucent frosted blur.
     */
    fun initImeWindowForBlur(window: Window?) {
        if (window == null) return
        try {
            window.setFormat(PixelFormat.TRANSLUCENT)
            window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_BLUR_BEHIND or
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND
            )
            window.setDimAmount(0f)
            window.setGravity(Gravity.BOTTOM)
            window.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            )
        } catch (_: Throwable) {
        }
    }

    /**
     * Enables REAL Android 12-17 Hardware Cross-Window Frosted Glass Blur (`setBackgroundBlurRadius`)
     * strictly inside the bottom-docked keyboard IME window bounds — NEVER sets FLAG_BLUR_BEHIND!
     * Uses UNIFORM cornerRadius on windowBackground so AOSP BackgroundBlurDrawable Outline always succeeds.
     */
    fun configureFrostedImeWindow(
        context: Context,
        window: Window?,
        keyboardRoot: View?,
        palette: GlassPalette,
        topCornerPx: Float,
        blurStrength: Int,
        force: Boolean = false
    ): Boolean {
        if (window == null) return false
        var hwBlurApplied = false
        try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val hardwareBlurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                wm?.isCrossWindowBlurEnabled == true

            val screenH = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
                wm.currentWindowMetrics.bounds.height()
            } else {
                context.resources.displayMetrics.heightPixels
            }
            val decorH = window.decorView.height
            val rootH = keyboardRoot?.height ?: 0

            // Safe bounded check: SoftInputWindow is NOT full-screen (occupies < 78% of screen height).
            // Never enables blur if decorH is full-screen, guaranteeing the app above is NEVER blurred!
            val isWindowBounded = rootH > 0 && decorH > 0 && decorH < (screenH * 0.78f).toInt()

            // Máy làm mờ được thì kính luôn nhìn xuyên, kể cả khi người dùng kéo Độ mờ về 0
            val available = hardwareBlurSupported && isWindowBounded
            val request = listOf(available, blurStrength, palette.panelTopColor, palette.isDark, topCornerPx)
            val sameWindow = appliedWindow?.get() === window
            if (!force && sameWindow && appliedRequest == request) return available
            appliedWindow = WeakReference(window)
            appliedRequest = request

            // Đổi thuộc tính cửa sổ bắt hệ thống xếp lại cả cửa sổ, nên chỉ làm một lần chứ không làm theo từng nấc kéo
            if (force || !sameWindow) {
                window.setFormat(PixelFormat.TRANSLUCENT)
                window.clearFlags(
                    WindowManager.LayoutParams.FLAG_BLUR_BEHIND or
                        WindowManager.LayoutParams.FLAG_DIM_BEHIND
                )
                window.setDimAmount(0f)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && available) {
                // CRITICAL: Use UNIFORM cornerRadius (not mixed 8-float array) so GradientDrawable.getOutline()
                // supplies a valid round-rect Outline to AOSP's BackgroundBlurDrawable!
                // Màu gần như trong suốt: lớp phủ thật nằm ở glass_backdrop_view để thanh kéo điều khiển trọn vẹn.
                val uniformRoundedBg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(Color.argb(4, Color.red(palette.panelTopColor), Color.green(palette.panelTopColor), Color.blue(palette.panelTopColor)))
                    cornerRadius = topCornerPx
                }
                window.setBackgroundDrawable(uniformRoundedBg)
                window.setBackgroundBlurRadius(surfaceBlurPx(blurStrength))
                if (window.attributes.blurBehindRadius != 0) window.attributes = window.attributes.apply { blurBehindRadius = 0 }
                window.decorView.invalidate()
                hwBlurApplied = true
            } else {
                window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    window.setBackgroundBlurRadius(0)
                    if (window.attributes.blurBehindRadius != 0) window.attributes = window.attributes.apply { blurBehindRadius = 0 }
                }
            }

            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightNavigationBars = !palette.isDark
            }
        } catch (_: Throwable) {
        }
        return hwBlurApplied
    }
}
