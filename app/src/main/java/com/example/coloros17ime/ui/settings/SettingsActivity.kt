package com.example.coloros17ime.ui.settings

import com.example.coloros17ime.core.update.AutoUpdate
import com.example.coloros17ime.ui.theme.BentoTile
import com.example.coloros17ime.ui.theme.TileSkin
import com.example.coloros17ime.core.ai.SmartRewriteEngine
import com.example.coloros17ime.ui.keyboard.KeyboardMetrics
import com.example.coloros17ime.ui.keyboard.KeyboardMode
import com.example.coloros17ime.ui.keyboard.KeyboardViewState
import com.example.coloros17ime.ui.keyboard.LiquidGlassKeyboardView
import com.example.coloros17ime.ui.keyboard.OverlayPanelController
import com.example.coloros17ime.ui.theme.BentoLayout
import com.example.coloros17ime.ui.theme.KeyGlass
import com.example.coloros17ime.ui.theme.LiquidRibbons
import com.example.coloros17ime.ui.theme.LiquidScene
import com.example.coloros17ime.ui.theme.LiquidSceneDrawable
import com.example.coloros17ime.ui.theme.liquidSegment
import android.view.ViewGroup
import com.example.coloros17ime.ui.theme.LiquidBackdrop
import com.example.coloros17ime.ui.theme.LiquidDockView
import com.example.coloros17ime.ui.theme.LiquidStyle
import com.example.coloros17ime.ui.theme.LiquidSurfaceDrawable
import com.example.coloros17ime.ui.theme.LiquidSwitch
import com.example.coloros17ime.ui.theme.LiquidThumb
import android.app.AlertDialog
import android.graphics.drawable.InsetDrawable
import com.example.coloros17ime.ui.theme.glassPill
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.widget.FrameLayout
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17ime.KeyboardPrefs
import com.example.coloros17ime.R
import com.example.coloros17ime.core.backup.SettingsBackupManager
import com.example.coloros17ime.core.haptic.HapticFeedbackEngine
import com.example.coloros17ime.core.sound.GlassSoundEngine
import com.example.coloros17ime.core.update.InAppUpdateManager
import com.example.coloros17ime.ui.theme.GlassColorMath
import com.example.coloros17ime.ui.theme.FrostedGlassDrawable
import com.example.coloros17ime.ui.theme.GlassThemeEngine
import com.example.coloros17ime.ui.theme.LiquidGlassBackdropDrawable
import com.example.coloros17ime.ui.theme.WallpaperFrostManager

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: KeyboardPrefs
    private lateinit var haptics: HapticFeedbackEngine
    private lateinit var soundEngine: GlassSoundEngine
    private lateinit var tvSmartStatus: TextView
    private lateinit var settingsScroll: ScrollView

    private var activeTabIndex = 0
    private var isSyncingUi = false
    private val accentChipViews = ArrayList<TextView>(10)

    private lateinit var dock: LiquidDockView
    private val pageIds = listOf(R.id.page_home, R.id.page_appearance, R.id.page_typing, R.id.page_tools)

    private val presetButtonIds = listOf(
        R.id.btn_preset_default,
        R.id.btn_preset_porcelain,
        R.id.btn_preset_glacier,
        R.id.btn_preset_obsidian,
        R.id.btn_preset_aurora
    )

    private val fontButtonIds = listOf(
        R.id.btn_font_sans,
        R.id.btn_font_rounded,
        R.id.btn_font_bold,
        R.id.btn_font_mono
    )

    private val localApkPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            if (!InAppUpdateManager.canRequestPackageInstalls(this)) {
                Toast.makeText(this, "Hãy bật 'Cho phép từ nguồn này' để cập nhật trực tiếp!", Toast.LENGTH_LONG).show()
                InAppUpdateManager.openInstallPermissionSettings(this)
                return@registerForActivityResult
            }
            val tvVer = findViewById<TextView>(R.id.tv_updater_version)
            tvVer.text = "Đang kiểm tra và chuẩn bị cài đè file .APK..."
            InAppUpdateManager.installLocalApkUri(this, uri) { result ->
                result.onSuccess {
                    tvVer.text = "Đã mở trình cài đặt cập nhật (dữ liệu của bạn được giữ nguyên)."
                }.onFailure { err ->
                    tvVer.text = "Lỗi cập nhật: ${err.message}"
                    Toast.makeText(this, err.message ?: "Không thể cài file APK", Toast.LENGTH_LONG).show()
                }
            }
        }

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refreshSmartStatus()
            val msg = if (granted) {
                "Đã cấp quyền Micro — chạm nút Mic trên bàn phím để nói trực tiếp!"
            } else {
                "Chưa cấp quyền Micro — bạn có thể bật lại bất kỳ lúc nào"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            if (intent.getBooleanExtra(EXTRA_REQUEST_MIC_PERMISSION, false)) {
                intent.removeExtra(EXTRA_REQUEST_MIC_PERMISSION)
                if (granted) finish()
            }
        }

    private val wallpaperPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ok = WallpaperFrostManager.saveFromUri(this, uri)
            if (ok) {
                prefs.wallpaperRevision = System.currentTimeMillis()
                refreshSmartStatus()
                Toast.makeText(this, "Đã áp dụng ảnh nền kính mờ!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Không thể xử lý ảnh đã chọn", Toast.LENGTH_SHORT).show()
            }
        }

    private val exportJsonLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(SettingsBackupManager.exportToJson(prefs).toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Đã xuất cấu hình JSON thành công", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Không thể xuất file cấu hình", Toast.LENGTH_SHORT).show()
            }
        }

    private val importJsonLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val content = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (SettingsBackupManager.importFromJson(prefs, content)) {
                    Toast.makeText(this, "Đã khôi phục cấu hình JSON thành công", Toast.LENGTH_SHORT).show()
                    recreate()
                } else {
                    Toast.makeText(this, "File JSON không hợp lệ", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Không thể đọc file cấu hình", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = KeyboardPrefs(this)
        BentoTile.skin = { c -> TileSkin({ ContextCompat.getDrawable(c, R.drawable.glass_card_light)!! }, Color.BLACK, Color.DKGRAY, Color.parseColor("#1874F8"), false) }
        setContentView(R.layout.activity_settings)
        AutoUpdate.start(this)
        window.decorView.postDelayed({ askAutoUpdate() }, 1800L)
        haptics = HapticFeedbackEngine(this)
        soundEngine = GlassSoundEngine()
        tvSmartStatus = findViewById(R.id.tv_smart_status)
        settingsScroll = findViewById(R.id.settings_scroll)

        val topBar = findViewById<LinearLayout>(R.id.settings_top_bar)
        val d = resources.displayMetrics.density
        val padH = (16 * d).toInt()
        val padTopV = (10 * d).toInt()
        dock = findViewById(R.id.settings_dock)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.settings_frame)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            topBar.setPadding(padH, bars.top + padTopV, padH, (8 * d).toInt())
            // Đang gõ thì ẩn dock, nhường chỗ cho ô nhập và bàn phím
            val typing = insets.isVisible(WindowInsetsCompat.Type.ime())
            dock.visibility = if (typing) View.GONE else View.VISIBLE
            settingsScroll.setPadding(padH, (8 * d).toInt(), padH, padH + bars.bottom + if (typing) 0 else (74 * d).toInt())
            (dock.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin = bars.bottom + (if (bars.bottom > 0) 6 * d else 12 * d).toInt(); dock.layoutParams = this }
            insets
        }

        setupTabs()
        setupButtons()
        setupThemeAndPresets()
        setupSliders()
        setupSwitches()
        setupShortcutsAndBackup()
        setupUpdaterAndInsights()
        selectTab(savedInstanceState?.getInt("active_tab", 0) ?: 0)
        applyLiquidGlassTheme()

        if (intent.getBooleanExtra(EXTRA_REQUEST_MIC_PERMISSION, false)) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        openGlassIfAsked(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openGlassIfAsked(intent)
    }

    /** Nút Thêm trên bảng chỉnh kính của bàn phím mở thẳng vào đây. */
    private fun openGlassIfAsked(from: Intent) {
        if (!from.getBooleanExtra(EXTRA_OPEN_GLASS, false)) return
        from.removeExtra(EXTRA_OPEN_GLASS)
        selectTab(1)
        val tile = findViewById<BentoTile>(R.id.tile_blur)
        tile.post { tile.toggle(true) }
        // Chờ ô mở hết rồi cuộn để hai thanh kéo nằm ngay dưới mặt phím mẫu
        tile.postDelayed({
            val at = android.graphics.Rect(0, 0, tile.width, tile.height)
            settingsScroll.offsetDescendantRectToMyCoords(tile, at)
            settingsScroll.smoothScrollTo(0, (at.top - 24 * resources.displayMetrics.density).toInt().coerceAtLeast(0))
        }, 420L)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("active_tab", activeTabIndex)
    }

    override fun onResume() {
        super.onResume()
        applyLiquidGlassTheme()
        refreshSmartStatus()
    }

    override fun onDestroy() {
        soundEngine.release()
        super.onDestroy()
    }

    private val typingTiles = mapOf(
        R.id.tile_viet to listOf(R.id.sw_new_style_tone, R.id.sw_telex_extended, R.id.sw_auto_restore_en),
        R.id.tile_lang to listOf(R.id.sw_dual_language, R.id.sw_per_app_lang),
        R.id.tile_smart to listOf(R.id.sw_glide_typing, R.id.sw_inline_calc, R.id.sw_clipboard_suggestion),
        R.id.tile_fix to listOf(R.id.sw_dynamic_hitbox, R.id.sw_recompose_backspace, R.id.sw_autocorrect_space),
        R.id.tile_rows to listOf(R.id.sw_two_rows, R.id.sw_number_row, R.id.sw_quick_action_row, R.id.sw_landscape_number_row, R.id.sw_landscape_split),
        R.id.tile_keys to listOf(R.id.sw_sub_hints, R.id.sw_flick_up_hint, R.id.sw_key_preview),
        R.id.tile_auto to listOf(R.id.sw_auto_cap, R.id.sw_double_space, R.id.sw_auto_abc_space),
        R.id.tile_private to listOf(R.id.sw_incognito_mode)
    )
    private val tabTitles = listOf("Bàn phím", "Giao diện", "Bộ gõ", "Tiện ích")

    private fun setupTabs() {
        dock.source = findViewById<LiquidBackdrop>(R.id.settings_backdrop)
        dock.setTabs(listOf(
            R.drawable.ic_tab_home to "Tổng quan", R.drawable.ic_tab_look to "Giao diện",
            R.drawable.ic_tab_typing to "Bộ gõ", R.drawable.vec_ic_tools to "Tiện ích"
        ).map { (icon, label) -> LiquidDockView.Tab(label, ContextCompat.getDrawable(this, icon)) }, activeTabIndex)
        dock.onSelect = ::selectTab
        dock.onReselect = { settingsScroll.smoothScrollTo(0, 0) }
    }

    /**
     * Màu nhấn cho màn hình cài đặt. Màu phím người dùng chọn có thể là xám hoặc gần đen (Graphite, Obsidian);
     * dùng thẳng thì mục đang chọn và công tắc đang bật trông như bị tắt, nên các màu đó chuyển về xanh của ứng dụng.
     */
    private fun uiAccent(): Int {
        val picked = GlassThemeEngine.resolvePrimaryAccentColor(this, prefs)
        val hsv = FloatArray(3).also { Color.colorToHSV(picked, it) }
        return if (hsv[1] < 0.45f || hsv[2] < 0.5f) Color.parseColor("#1874F8") else picked
    }

    private fun selectTab(index: Int) {
        activeTabIndex = index.coerceIn(0, pageIds.lastIndex)
        pageIds.forEachIndexed { idx, pageId ->
            findViewById<View>(pageId).visibility = if (idx == activeTabIndex) View.VISIBLE else View.GONE
        }
        findViewById<View>(R.id.preview_host).visibility = if (activeTabIndex == 1) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.tv_top_bar_title).text = tabTitles[activeTabIndex]
        settingsScroll.scrollTo(0, 0)
        updateTabStyles(GlassThemeEngine.isDarkEffective(this, prefs))
        if (::tvSmartStatus.isInitialized) refreshSmartStatus()
    }

    private var themeSegment: LiquidDockView? = null
    private var keyStyleSegment: LiquidDockView? = null
    private var appliedScene: List<Any>? = null

    private fun segmentStyle(dark: Boolean): LiquidStyle =
        LiquidStyle.of(dark, readableAccent(dark), if (dark) Color.WHITE else Color.parseColor("#141C2B")).inline()

    /** Đẩy sáng trên nền tối, đẩy đậm trên nền sáng để chữ nhỏ của mục đang chọn luôn rõ. */
    private fun readableAccent(dark: Boolean): Int {
        val accent = uiAccent()
        return when {
            dark && Color.luminance(accent) < 0.40f -> LiquidStyle.mix(accent, Color.WHITE, 0.45f)
            !dark && Color.luminance(accent) > 0.22f -> LiquidStyle.mix(accent, Color.BLACK, 0.38f)
            else -> accent
        }
    }

    private fun updateTabStyles(dark: Boolean) {
        dock.select(activeTabIndex)
        val accent = uiAccent()
        val ink = readableAccent(dark)
        themeSegment?.setStyle(segmentStyle(dark))
        keyStyleSegment?.setStyle(segmentStyle(dark))
        dock.setStyle(LiquidStyle.of(dark, ink, if (dark) Color.WHITE else Color.parseColor("#141C2B"), accent))
    }

    private fun setupButtons() {
        findViewById<Button>(R.id.btn_enable_ime).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<Button>(R.id.btn_choose_ime).setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
        findViewById<Button>(R.id.btn_grant_mic).setOnClickListener {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        findViewById<Button>(R.id.btn_pick_wallpaper).setOnClickListener {
            wallpaperPickerLauncher.launch(arrayOf("image/*"))
        }
        findViewById<Button>(R.id.btn_clear_wallpaper).setOnClickListener {
            WallpaperFrostManager.clearWallpaper(this)
            prefs.wallpaperRevision = System.currentTimeMillis()
            refreshSmartStatus()
            Toast.makeText(this, "Đã xóa ảnh nền bàn phím", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupThemeAndPresets() {
        // Giọt kính trượt thay cho ba nút tròn; nhóm cũ vẫn giữ phần lưu lựa chọn
        val modes = listOf(R.id.rb_theme_auto, R.id.rb_theme_light, R.id.rb_theme_dark)
        findViewById<FrameLayout>(R.id.seg_theme).post {
            val dark = GlassThemeEngine.isDarkEffective(this, prefs)
            val now = modes.indexOfFirst { findViewById<RadioButton>(it).isChecked }.coerceAtLeast(0)
            themeSegment = liquidSegment(this, listOf("Tự động", "Kính sáng", "Kính tối"), now, segmentStyle(dark), 46f, 14f) { i ->
                findViewById<RadioButton>(modes[i]).isChecked = true
            }.also { findViewById<FrameLayout>(R.id.seg_theme).addView(it) }
            keyStyleSegment = liquidSegment(this, listOf("Liền khối", "Phím rời", "Viền mảnh"), prefs.keyStyle, segmentStyle(dark), 46f, 14f) { i ->
                prefs.keyStyle = i
                updateGlassLivePreview()
            }.also { findViewById<FrameLayout>(R.id.seg_key_style).addView(it) }
        }
        val rgTheme = findViewById<RadioGroup>(R.id.rg_theme_mode)
        when (prefs.themeMode) {
            1 -> findViewById<RadioButton>(R.id.rb_theme_light).isChecked = true
            2 -> findViewById<RadioButton>(R.id.rb_theme_dark).isChecked = true
            else -> findViewById<RadioButton>(R.id.rb_theme_auto).isChecked = true
        }
        rgTheme.setOnCheckedChangeListener { _, checkedId ->
            prefs.themeMode = when (checkedId) {
                R.id.rb_theme_light -> 1
                R.id.rb_theme_dark -> 2
                else -> 0
            }
            if (prefs.glassPreset != 0) prefs.glassPreset = 0
            applyLiquidGlassTheme()
        }

        presetButtonIds.forEachIndexed { idx, btnId ->
            findViewById<Button>(btnId).setOnClickListener {
                prefs.glassPreset = idx
                applyLiquidGlassTheme()
            }
        }
        fontButtonIds.forEachIndexed { idx, btnId ->
            findViewById<Button>(btnId).setOnClickListener {
                prefs.keyFontStyle = idx
                applyLiquidGlassTheme()
            }
        }

        val etHex = findViewById<EditText>(R.id.et_custom_accent_hex)
        etHex.setText(prefs.customAccentHex)
        findViewById<Button>(R.id.btn_apply_custom_accent).setOnClickListener {
            try {
                val raw = etHex.text.toString().trim()
                val formatted = if (raw.startsWith("#")) raw else "#$raw"
                if (GlassColorMath.parseHexColorOrNull(formatted) != null) {
                    isSyncingUi = true
                    prefs.useDynamicColor = false
                    findViewById<LiquidSwitch>(R.id.sw_dynamic_color).isChecked = false
                    isSyncingUi = false
                    prefs.customAccentHex = formatted.uppercase()
                    prefs.accentPresetIndex = -1
                    etHex.setText(prefs.customAccentHex)
                    applyLiquidGlassTheme()
                    Toast.makeText(this, "Đã áp dụng màu nhấn ${prefs.customAccentHex}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Mã màu không hợp lệ (ví dụ: #2B3548)", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Throwable) {
                isSyncingUi = false
            }
        }
        initAccentSwatchRowOnce()
    }

    /**
     * Creates accent swatch chips ONCE and updates them in-place on clicks.
     * Eliminates synchronous removeAllViews() inside a child's OnClickListener (which crashed on click).
     */
    private fun initAccentSwatchRowOnce() {
        val row = findViewById<LinearLayout>(R.id.accent_swatch_row)
        val swDynamic = findViewById<LiquidSwitch>(R.id.sw_dynamic_color)
        val etHex = findViewById<EditText>(R.id.et_custom_accent_hex)
        val tvAccentLabel = findViewById<TextView>(R.id.tv_accent_picker_label)
        row.removeAllViews()
        accentChipViews.clear()
        val d = resources.displayMetrics.density

        // Also allow tapping the label "Màu nhấn phím Enter / Shift" to cycle swatches quickly
        tvAccentLabel.setOnClickListener {
            val nextIdx = (prefs.accentPresetIndex + 1) % GlassThemeEngine.accentSwatches.size
            selectAccentSwatch(nextIdx, swDynamic, etHex)
        }

        GlassThemeEngine.accentSwatches.forEachIndexed { idx, _ ->
            val chip = TextView(this).apply {
                textSize = 11.5f
                setPadding((11 * d).toInt(), (7 * d).toInt(), (11 * d).toInt(), (7 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (6 * d).toInt() }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    this@SettingsActivity.selectAccentSwatch(idx, swDynamic, etHex)
                }
            }
            accentChipViews.add(chip)
            row.addView(chip)
        }
    }

    private fun selectAccentSwatch(idx: Int, swDynamic: LiquidSwitch, etHex: EditText) {
        val swatch = GlassThemeEngine.accentSwatches.getOrNull(idx) ?: return
        isSyncingUi = true
        prefs.useDynamicColor = false
        swDynamic.isChecked = false
        isSyncingUi = false

        prefs.accentPresetIndex = idx
        prefs.customAccentHex = swatch.startHex
        etHex.setText(swatch.startHex)
        applyLiquidGlassTheme()
    }

    private fun refreshAccentSwatchStates(dark: Boolean) {
        if (accentChipViews.size != GlassThemeEngine.accentSwatches.size) {
            initAccentSwatchRowOnce()
        }
        val d = resources.displayMetrics.density
        GlassThemeEngine.accentSwatches.forEachIndexed { idx, swatch ->
            val chip = accentChipViews.getOrNull(idx) ?: return@forEachIndexed
            val selected = !prefs.useDynamicColor && prefs.accentPresetIndex == idx
            val baseColor = Color.parseColor(swatch.startHex)
            val endColor = Color.parseColor(swatch.endHex)
            val txtColor = if (GlassColorMath.isLightColor(baseColor)) Color.parseColor("#111928") else Color.WHITE

            chip.text = if (selected) "✓ ${swatch.name}" else swatch.name
            chip.setTextColor(txtColor)
            chip.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(baseColor, endColor)
            ).apply {
                cornerRadius = 14f * d
                val strokeW = if (selected) (2.2f * d).toInt().coerceAtLeast(2) else (1f * d).toInt().coerceAtLeast(1)
                val strokeC = if (selected) {
                    if (dark) Color.WHITE else Color.parseColor("#111928")
                } else {
                    Color.argb(120, 255, 255, 255)
                }
                setStroke(strokeW, strokeC)
            }
        }
    }

    private fun setupSliders() {
        bindSeekBar(R.id.sb_glass_blur, R.id.tv_blur_label, prefs.glassBlurPct) { p, fromUser ->
            prefs.glassBlurPct = p
            if (fromUser) updateGlassLivePreview()
            "Độ mờ: $p%"
        }
        bindSeekBar(R.id.sb_panel_opacity, R.id.tv_panel_opacity_label, prefs.glassClarityPct) { p, fromUser ->
            prefs.glassClarityPct = p
            if (fromUser) updateGlassLivePreview()
            "Độ trong: $p%"
        }
        bindSeekBar(R.id.sb_key_opacity, R.id.tv_opacity_label, prefs.keyClarityPct) { p, fromUser ->
            prefs.keyClarityPct = p
            if (fromUser) updateGlassLivePreview()
            "Độ trong của phím: $p%"
        }
        bindSeekBar(R.id.sb_border_glow, R.id.tv_border_glow_label, prefs.borderGlowPct) { p, fromUser ->
            prefs.borderGlowPct = p
            if (fromUser) updateGlassLivePreview()
            "Độ sáng của viền: $p%"
        }
        findViewById<Button>(R.id.btn_glass_reset).setOnClickListener {
            prefs.resetGlass()
            listOf(
                R.id.sb_glass_blur to prefs.glassBlurPct, R.id.sb_panel_opacity to prefs.glassClarityPct,
                R.id.sb_key_opacity to prefs.keyClarityPct, R.id.sb_border_glow to prefs.borderGlowPct
            ).forEach { (id, v) -> findViewById<SeekBar>(id).progress = v }
            updateGlassLivePreview()
        }
        bindSeekBar(R.id.sb_key_height, R.id.tv_height_label, prefs.keyHeightDp - 40) { p, fromUser ->
            val v = 40 + p
            prefs.keyHeightDp = v
            if (fromUser) updateGlassLivePreview()
            "Chiều cao phím: $v dp"
        }
        bindSeekBar(R.id.sb_key_corner, R.id.tv_corner_label, prefs.keyCornerDp - 6) { p, fromUser ->
            val v = 6 + p
            prefs.keyCornerDp = v
            if (fromUser) updateGlassLivePreview()
            "Bo góc phím: $v dp"
        }
        bindSeekBar(R.id.sb_key_font, R.id.tv_font_label, prefs.keyFontSp - 16) { p, fromUser ->
            val v = 16 + p
            prefs.keyFontSp = v
            if (fromUser) updateGlassLivePreview()
            "Cỡ chữ phím: $v sp"
        }
        bindSeekBar(R.id.sb_bottom_spacer, R.id.tv_bottom_spacer_label, prefs.bottomSpacerDp - 12) { p, _ ->
            val v = 12 + p
            prefs.bottomSpacerDp = v
            "Đệm đáy: $v dp"
        }
        bindSeekBar(R.id.sb_landscape_height, R.id.tv_landscape_height_label, prefs.landscapeHeightPct - 40) { p, _ ->
            val v = 40 + p
            prefs.landscapeHeightPct = v
            "Khi xoay ngang: cao tối đa $v% màn hình"
        }
        bindSeekBar(R.id.sb_longpress_delay, R.id.tv_longpress_label, (prefs.longPressDelayMs - 180) / 10) { p, _ ->
            val v = 180 + p * 10
            prefs.longPressDelayMs = v
            "Độ trễ nhấn giữ phím: $v ms"
        }
        bindSeekBar(R.id.sb_vibrate, R.id.tv_vibrate_label, prefs.vibrateMs) { p, fromUser ->
            prefs.vibrateMs = p
            if (fromUser && p > 0) haptics.perform(p, HapticFeedbackEngine.Intensity.LETTER)
            "Độ rung: $p ms"
        }
        bindSeekBar(R.id.sb_sound_volume, R.id.tv_sound_label, prefs.soundVolumePct) { p, fromUser ->
            prefs.soundVolumePct = p
            if (fromUser && p > 0) soundEngine.play(p, GlassSoundEngine.ToneType.LETTER)
            "Tiếng gõ: $p%"
        }
    }

    private fun bindSeekBar(
        seekBarId: Int,
        labelId: Int,
        initialProgress: Int,
        onValue: (Int, Boolean) -> String
    ) {
        val sb = findViewById<SeekBar>(seekBarId)
        sb.thumb = LiquidThumb(resources.displayMetrics.density)
        sb.splitTrack = false
        val tv = findViewById<TextView>(labelId)
        sb.progress = initialProgress.coerceIn(0, sb.max)
        tv.text = onValue(sb.progress, false)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                tv.text = onValue(progress, fromUser)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
    }

    private fun setupSwitches() {
        bindSwitch(R.id.sw_dynamic_color, prefs.useDynamicColor) { checked ->
            if (isSyncingUi) return@bindSwitch
            try {
                prefs.useDynamicColor = checked
                applyLiquidGlassTheme()
            } catch (_: Throwable) {
            }
        }
        bindSwitch(R.id.sw_legibility_guard, prefs.legibilityGuard) {
            prefs.legibilityGuard = it
            updateGlassLivePreview()
        }
        bindSwitch(R.id.sw_landscape_number_row, prefs.landscapeNumberRow) { prefs.landscapeNumberRow = it }
        bindSwitch(R.id.sw_landscape_split, prefs.landscapeSplit) { prefs.landscapeSplit = it }
        bindSwitch(R.id.sw_glide_typing, prefs.glideTypingEnabled) { prefs.glideTypingEnabled = it }
        bindSwitch(R.id.sw_dual_language, prefs.dualLanguageSuggestions) { prefs.dualLanguageSuggestions = it }
        bindSwitch(R.id.sw_inline_calc, prefs.inlineCalculatorEnabled) { prefs.inlineCalculatorEnabled = it }
        bindSwitch(R.id.sw_per_app_lang, prefs.perAppLanguage) { prefs.perAppLanguage = it }
        bindSwitch(R.id.sw_sub_hints, prefs.showSubHints) { prefs.showSubHints = it; updateGlassLivePreview() }
        bindSwitch(R.id.sw_flick_up_hint, prefs.flickUpSubHintEnabled) { prefs.flickUpSubHintEnabled = it }
        bindSwitch(R.id.sw_two_rows, prefs.separateSuggestionRow) { prefs.separateSuggestionRow = it }
        bindSwitch(R.id.sw_number_row, prefs.showNumberRow) { prefs.showNumberRow = it; updateGlassLivePreview() }
        bindSwitch(R.id.sw_quick_action_row, prefs.showQuickActionRow) { prefs.showQuickActionRow = it }
        bindSwitch(R.id.sw_auto_cap, prefs.autoCap) { prefs.autoCap = it }
        bindSwitch(R.id.sw_double_space, prefs.doubleSpacePeriod) { prefs.doubleSpacePeriod = it }
        bindSwitch(R.id.sw_auto_abc_space, prefs.autoSwitchAbcOnSpace) { prefs.autoSwitchAbcOnSpace = it }
        bindSwitch(R.id.sw_key_preview, prefs.showKeyPreview) { prefs.showKeyPreview = it }
        bindSwitch(R.id.sw_new_style_tone, prefs.newStyleTone) { prefs.newStyleTone = it }
        bindSwitch(R.id.sw_telex_extended, prefs.telexExtended) { prefs.telexExtended = it }
        bindSwitch(R.id.sw_auto_restore_en, prefs.autoRestoreEnglish) { prefs.autoRestoreEnglish = it }
        bindSwitch(R.id.sw_dynamic_hitbox, prefs.dynamicHitbox) { prefs.dynamicHitbox = it }
        bindSwitch(R.id.sw_clipboard_suggestion, prefs.clipboardSuggestionEnabled) { prefs.clipboardSuggestionEnabled = it }
        bindSwitch(R.id.sw_recompose_backspace, prefs.recomposeOnBackspace) { prefs.recomposeOnBackspace = it }
        bindSwitch(R.id.sw_autocorrect_space, prefs.autoCorrectOnSpace) { prefs.autoCorrectOnSpace = it }
        bindSwitch(R.id.sw_ai_sentence_fix, prefs.aiSentenceFix) { prefs.aiSentenceFix = it }
        bindSwitch(R.id.sw_ai_cloud_clip, prefs.aiCloudClipboard) { prefs.aiCloudClipboard = it }
        bindSwitch(R.id.sw_ai_auto_style, prefs.aiAutoSuggestStyle) { prefs.aiAutoSuggestStyle = it }
        bindSwitch(R.id.sw_ai_gemini_translate, prefs.aiGeminiTranslate) { prefs.aiGeminiTranslate = it }
        bindSwitch(R.id.sw_incognito_mode, prefs.incognitoMode) { prefs.incognitoMode = it }
    }

    private fun bindSwitch(id: Int, initial: Boolean, onChange: (Boolean) -> Unit) {
        findViewById<LiquidSwitch>(id).apply {
            isChecked = initial
            setOnCheckedChangeListener { _, checked -> onChange(checked); refreshTileSummaries() }
        }
    }

    private fun setupShortcutsAndBackup() {
        val etShortcuts = findViewById<EditText>(R.id.et_shortcuts)
        val etQuickPhrases = findViewById<EditText>(R.id.et_quick_phrases)
        etShortcuts.setText(prefs.shortcutsRaw)
        etQuickPhrases.setText(prefs.quickPhrasesRaw)

        findViewById<Button>(R.id.btn_save_shortcuts).setOnClickListener {
            prefs.shortcutsRaw = etShortcuts.text.toString()
            prefs.quickPhrasesRaw = etQuickPhrases.text.toString()
            refreshSmartStatus()
            Toast.makeText(this, "Đã lưu gõ tắt & Mẫu câu nhanh", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btn_export_json).setOnClickListener {
            exportJsonLauncher.launch("ColorOS17Keyboard-backup.json")
        }
        findViewById<Button>(R.id.btn_import_json).setOnClickListener {
            importJsonLauncher.launch(arrayOf("application/json", "text/plain"))
        }
        findViewById<Button>(R.id.btn_clear_learned).setOnClickListener {
            prefs.clearLearnedWords()
            refreshSmartStatus()
            Toast.makeText(this, "Đã xóa từ vựng & thói quen ghép từ đã học", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupUpdaterAndInsights() {
        val tvVer = findViewById<TextView>(R.id.tv_updater_version)
        val etGemini = findViewById<EditText>(R.id.et_gemini_key)
        etGemini.setText(prefs.geminiApiKey)

        findViewById<LiquidSwitch>(R.id.sw_auto_update).apply {
            isChecked = AutoUpdate.enabled(this@SettingsActivity)
            setOnCheckedChangeListener { _, on -> AutoUpdate.setEnabled(this@SettingsActivity, on); refreshUpdateTile() }
        }
        val btnNow = findViewById<Button>(R.id.btn_check_github_update)
        btnNow.setOnClickListener {
            if (!AutoUpdate.canInstall(this)) { AutoUpdate.openPermission(this); return@setOnClickListener }
            btnNow.isEnabled = false
            AutoUpdate.checkNow(this) { state, _, text ->
                tvVer.text = text
                if (state == AutoUpdate.LATEST || state == AutoUpdate.FAILED || state == AutoUpdate.NEED_PERMISSION) { btnNow.isEnabled = true; refreshUpdateTile() }
            }
        }

        findViewById<Button>(R.id.btn_install_local_apk).setOnClickListener {
            localApkPickerLauncher.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
        }

        val status = findViewById<TextView>(R.id.tv_gemini_status)
        fun idle() { status.text = if (prefs.geminiApiKey.isBlank()) "Chưa có khóa nên AI chạy ngay trong máy, không cần mạng. Lấy khóa ở aistudio.google.com." else "Đã lưu khóa. Bấm Lưu và thử để kiểm tra lại." }
        idle()
        findViewById<Button>(R.id.btn_save_gemini_key).setOnClickListener { button ->
            prefs.geminiApiKey = etGemini.text.toString().trim()
            SmartRewriteEngine.clearCache()
            refreshTileSummaries()
            if (prefs.geminiApiKey.isBlank()) { idle(); return@setOnClickListener }
            button.isEnabled = false
            status.text = "Đang hỏi thử Gemini…"
            kotlin.concurrent.thread(name = "thu-khoa") {
                val answer = try { SmartRewriteEngine.testKey(prefs.geminiApiKey) } catch (_: Throwable) { "Không thử được khóa lúc này" }
                runOnUiThread { if (!isDestroyed) { status.text = answer; button.isEnabled = true } }
            }
        }

        findViewById<Button>(R.id.btn_reset_insights).setOnClickListener {
            prefs.resetTypingStats()
            refreshSmartStatus()
            Toast.makeText(this, "Đã đặt lại thống kê gõ phím", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshSmartStatus() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val isEnabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val isSelected = defaultIme.startsWith("$packageName/")

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        setStep(R.id.btn_enable_ime, R.id.tv_step1, isEnabled, "Đã bật bàn phím", "Bật bàn phím", "Bật")
        setStep(R.id.btn_choose_ime, R.id.tv_step2, isSelected, "Đang là bàn phím chính", "Chọn làm bàn phím chính", "Chọn")
        setStep(R.id.btn_grant_mic, R.id.tv_step3, hasMic, "Micro sẵn sàng", "Cho phép micro", "Cho phép")

        val hasWp = WallpaperFrostManager.hasWallpaper(this)
        findViewById<Button>(R.id.btn_pick_wallpaper).text = if (hasWp) "Đổi ảnh nền" else "Chọn ảnh nền"

        val (verName, _) = InAppUpdateManager.getCurrentVersionInfo(this)
        tvSmartStatus.text = when (activeTabIndex) {
            0 -> "Phiên bản $verName"
            1 -> if (GlassThemeEngine.isDarkEffective(this, prefs)) "Kính tối" else "Kính sáng"
            2 -> if (prefs.inputMode == 2) "Tiếng Anh" else if (prefs.vietnameseMethod == 1) "VNI, tiếng Việt và tiếng Anh" else "Telex, tiếng Việt và tiếng Anh"
            else -> AutoUpdate.status(this)
        }
        findViewById<TextView>(R.id.tv_stat_speed).text = prefs.averageWpm.toString()
        findViewById<TextView>(R.id.tv_stat_learned).text = prefs.getLearnedWords().size.toString()
        findViewById<TextView>(R.id.tv_stat_total).text = "%,d".format(prefs.totalWordsTyped).replace(',', '.')
        findViewById<TextView>(R.id.tv_top_bar_version).text = "v$verName"
        findViewById<TextView>(R.id.tv_updater_version).text = "Đang dùng bản $verName. Cài đặt, từ đã học và gõ tắt luôn được giữ nguyên."
        refreshUpdateTile()
        refreshTileSummaries()

        findViewById<TextView>(R.id.tv_insights_summary).text =
            "⚡ TB: ${prefs.averageWpm} WPM · Cao nhất: ${prefs.peakWpm} WPM\n" +
            "📝 Tổng từ: ${prefs.totalWordsTyped} · Phím bấm: ${prefs.totalKeystrokes} · Gõ lướt: ${prefs.totalGlideWords}"
    }

    /** Một bước thiết lập: xong thì nút chuyển thành chữ Xong. */
    private fun setStep(button: Int, title: Int, done: Boolean, doneText: String, todoText: String, action: String) {
        val dark = GlassThemeEngine.isDarkEffective(this, prefs)
        findViewById<TextView>(title).text = if (done) doneText else todoText
        findViewById<Button>(button).apply {
            text = if (done) "Xong" else action
            setTextColor(if (done) readableAccent(dark) else Color.WHITE)
            background = if (done) pageGlass(dark).touch() else pageGlass(dark).accent()
        }
    }

    private fun pageGlass(dark: Boolean): KeyGlass {
        val p = GlassThemeEngine.buildPalette(this, prefs, hardwareBlurActive = false)
        val accent = uiAccent()
        return KeyGlass(p.copy(isDark = dark, keyAccentStart = accent, keyAccentEnd = LiquidStyle.mix(accent, Color.BLACK, 0.14f), keyAccentPressed = LiquidStyle.mix(accent, Color.BLACK, 0.3f)), 0.3f, resources.displayMetrics.density)
    }

    private fun refreshUpdateTile() {
        findViewById<BentoTile>(R.id.tile_update).summary = AutoUpdate.status(this)
        findViewById<Button>(R.id.btn_check_github_update).text = if (AutoUpdate.canInstall(this)) "Cập nhật ngay" else "Cho phép cài"
    }

    /** Dòng phụ trên mỗi ô nói ngay đang bật gì, khỏi phải mở ra xem. */
    private fun refreshTileSummaries() {
        for ((tile, switches) in typingTiles) {
            val on = switches.count { findViewById<LiquidSwitch>(it).isChecked }
            findViewById<BentoTile>(tile).summary = if (switches.size == 1) (if (on == 1) "Đang bật" else "Đang tắt") else "Đang bật $on/${switches.size}"
        }
        findViewById<BentoTile>(R.id.tile_speed).summary = if (prefs.averageWpm > 0) "${prefs.averageWpm} từ mỗi phút" else "Chưa có số liệu"
        findViewById<BentoTile>(R.id.tile_learned).summary = "${prefs.getLearnedWords().size} từ"
        findViewById<BentoTile>(R.id.tile_short).summary = "${prefs.getShortcutMap().size} gõ tắt"
        findViewById<BentoTile>(R.id.tile_ai).summary = if (prefs.geminiApiKey.isBlank()) "Chạy trong máy" else "Dùng Gemini"
        findViewById<BentoTile>(R.id.tile_size).summary = "Cao ${prefs.keyHeightDp} dp, bo ${prefs.keyCornerDp}"
    }

    private fun askAutoUpdate() {
        if (isFinishing || isDestroyed || !AutoUpdate.shouldAsk(this)) return
        AutoUpdate.markAsked(this)
        val dark = GlassThemeEngine.isDarkEffective(this, prefs)
        val ink = Color.parseColor(if (dark) "#F3F6FF" else "#141C2B")
        val dialog = AlertDialog.Builder(this, if (dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle("Để bàn phím tự lên bản mới")
            .setMessage("Bật “Cho phép cài ứng dụng từ nguồn này” một lần. Từ đó bàn phím tự tải và tự cài lúc bạn tắt màn hình, không mất dữ liệu.")
            .setPositiveButton("Mở cài đặt") { _, _ -> AutoUpdate.openPermission(this) }.setNegativeButton("Để sau", null).create()
        val d = resources.displayMetrics.density
        val sheet = LiquidSurfaceDrawable(
            Color.parseColor(if (dark) "#F22A3448" else "#FAFFFFFF"), Color.parseColor(if (dark) "#F21E2636" else "#F4EEF4FC"),
            Color.argb(if (dark) 110 else 255, 255, 255, 255), Color.argb(if (dark) 24 else 90, 255, 255, 255), 28f * d, d, 0.9f
        )
        dialog.window?.setBackgroundDrawable(InsetDrawable(sheet, (22 * d).toInt()))
        dialog.show()
        dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(LiquidStyle.alpha(ink, 0.78f))
        listOf(AlertDialog.BUTTON_POSITIVE to uiAccent(), AlertDialog.BUTTON_NEGATIVE to ink).forEach { (which, color) ->
            dialog.getButton(which)?.apply { isAllCaps = false; textSize = 15.5f; setTextColor(color) }
        }
    }

    private fun applyLiquidGlassTheme() {
        val dark = GlassThemeEngine.isDarkEffective(this, prefs)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }

        val bgColor = if (dark) Color.parseColor("#0B101D") else Color.parseColor("#E6EEF9")
        val sceneKey = listOf(dark, uiAccent())
        if (sceneKey != appliedScene) {
            appliedScene = sceneKey
            val c = if (dark) listOf("#2C62D6", "#12808F", "#5B3FC4") else listOf("#A9C4FF", "#A6EBDD", "#CDBBFF")
            LiquidScene.attach(findViewById(R.id.settings_root), LiquidSceneDrawable(aurora(bgColor, dark), LiquidRibbons(dark, Color.parseColor(c[0]), Color.parseColor(c[1]), Color.parseColor(c[2]))))
        }
        findViewById<LinearLayout>(R.id.settings_top_bar).background = null

        val cardBg = if (dark) R.drawable.glass_card_dark else R.drawable.glass_card_light
        listOf(R.id.card_setup, R.id.card_stats).forEach { findViewById<LinearLayout>(it).setBackgroundResource(cardBg) }
        BentoTile.skin = { c -> TileSkin({ ContextCompat.getDrawable(c, cardBg)!! }, if (dark) Color.parseColor("#F3F6FF") else Color.parseColor("#141C2B"), if (dark) Color.parseColor("#9FB0D2") else Color.parseColor("#4B5B78"), uiAccent(), dark) }
        pageIds.forEach { page -> findViewById<ViewGroup>(page).let { g -> for (i in 0 until g.childCount) (g.getChildAt(i) as? BentoTile)?.restyle(); (g as? BentoLayout)?.restyleGroups() } }

        findViewById<ImageView>(R.id.img_hero_icon).setImageResource(R.mipmap.ic_launcher)

        val primaryText = if (dark) Color.parseColor("#F3F6FF") else Color.parseColor("#141C2B")
        val secondaryText = if (dark) Color.parseColor("#9FB0D2") else Color.parseColor("#4B5B78")
        val chipBg = if (dark) R.drawable.key_special_dark else R.drawable.key_special_light
        val inputBg = if (dark) R.drawable.toolbar_pill_dark else R.drawable.key_special_light

        tvSmartStatus.setTextColor(secondaryText)
        findViewById<TextView>(R.id.tv_top_bar_version).setTextColor(secondaryText)
        findViewById<TextView>(R.id.tv_updater_version).setTextColor(secondaryText)
        findViewById<TextView>(R.id.tv_blur_status_badge).setTextColor(secondaryText)
        findViewById<TextView>(R.id.tv_gemini_status).setTextColor(secondaryText)
        styleHome(dark, primaryText, secondaryText)

        listOf(
            R.id.tv_top_bar_title, R.id.tv_sandbox_label, R.id.tv_insights_summary,
            R.id.tv_preset_label, R.id.tv_key_style_label, R.id.tv_font_style_label, 
            R.id.tv_accent_picker_label, R.id.tv_panel_opacity_label, R.id.tv_opacity_label, R.id.tv_blur_label, R.id.tv_border_glow_label, R.id.tv_height_label, R.id.tv_corner_label, R.id.tv_font_label,
            R.id.tv_bottom_spacer_label, R.id.tv_landscape_height_label, R.id.tv_vibrate_label, R.id.tv_sound_label,
            R.id.tv_longpress_label,
            R.id.tv_quick_phrases_label, R.id.tv_gemini_key_label
        ).forEach { findViewById<TextView>(it).setTextColor(primaryText) }

        listOf(R.id.rb_theme_auto, R.id.rb_theme_light, R.id.rb_theme_dark)
            .forEach { findViewById<RadioButton>(it).setTextColor(primaryText) }

        val switchOn = uiAccent()
        listOf(
            R.id.sw_dynamic_color, R.id.sw_glide_typing, R.id.sw_dual_language,
            R.id.sw_inline_calc, R.id.sw_per_app_lang, R.id.sw_sub_hints, R.id.sw_flick_up_hint,
            R.id.sw_legibility_guard, R.id.sw_landscape_number_row, R.id.sw_landscape_split,
            R.id.sw_number_row, R.id.sw_two_rows, R.id.sw_ai_sentence_fix, R.id.sw_ai_cloud_clip, R.id.sw_auto_update, R.id.sw_quick_action_row, R.id.sw_auto_cap,
            R.id.sw_double_space, R.id.sw_auto_abc_space, R.id.sw_key_preview,
            R.id.sw_new_style_tone, R.id.sw_telex_extended, R.id.sw_auto_restore_en,
            R.id.sw_dynamic_hitbox, R.id.sw_clipboard_suggestion, R.id.sw_recompose_backspace, R.id.sw_autocorrect_space, R.id.sw_ai_auto_style, R.id.sw_ai_gemini_translate, R.id.sw_incognito_mode
        ).forEach { id ->
            findViewById<LiquidSwitch>(id).apply {
                setTextColor(primaryText)
                setColors(if (dark) 0x806B7A8F.toInt() else 0x665A6E8C, switchOn)
            }
        }

        listOf(
            R.id.btn_reset_insights,
            R.id.btn_apply_custom_accent, R.id.btn_pick_wallpaper, R.id.btn_clear_wallpaper, R.id.btn_install_local_apk,
            R.id.btn_save_shortcuts, R.id.btn_save_gemini_key, R.id.btn_export_json,
            R.id.btn_import_json, R.id.btn_clear_learned, R.id.btn_glass_reset
        ).forEach { id ->
            findViewById<Button>(id).apply {
                setBackgroundResource(chipBg)
                setTextColor(primaryText)
            }
        }

        presetButtonIds.forEachIndexed { idx, btnId ->
            val selected = idx == prefs.glassPreset
            findViewById<Button>(btnId).apply {
                setBackgroundResource(if (selected) R.drawable.key_enter else chipBg)
                setTextColor(if (selected) Color.WHITE else primaryText)
            }
        }
        fontButtonIds.forEachIndexed { idx, btnId ->
            val selected = idx == prefs.keyFontStyle
            findViewById<Button>(btnId).apply {
                setBackgroundResource(if (selected) R.drawable.key_enter else chipBg)
                setTextColor(if (selected) Color.WHITE else primaryText)
            }
        }

        listOf(
            R.id.et_test_area, R.id.et_test_number, R.id.et_live_preview_appearance, R.id.et_custom_accent_hex,
            R.id.et_shortcuts, R.id.et_quick_phrases, R.id.et_gemini_key
        ).forEach { id ->
            findViewById<EditText>(id).apply {
                setBackgroundResource(inputBg)
                setTextColor(primaryText)
                setHintTextColor(secondaryText)
            }
        }

        val accentName = when {
            prefs.useDynamicColor -> "Dynamic Color"
            prefs.accentPresetIndex == -1 -> prefs.customAccentHex
            else -> GlassThemeEngine.accentSwatches.getOrNull(prefs.accentPresetIndex)?.name ?: "Tối Graphite"
        }
        findViewById<TextView>(R.id.tv_accent_picker_label).text = "Màu nhấn phím Enter / Shift: $accentName"

        val activeAccent = GlassThemeEngine.resolvePrimaryAccentColor(this, prefs)
        val onAccent = if (GlassColorMath.isLightColor(activeAccent)) Color.parseColor("#111928") else Color.WHITE
        val d = resources.displayMetrics.density
        val makeActiveChipBg = {
            glassPill(activeAccent, Color.argb(190, 255, 255, 255), 15f * d, d)
        }
        presetButtonIds.forEachIndexed { idx, btnId ->
            val selected = idx == prefs.glassPreset
            findViewById<Button>(btnId).apply {
                if (selected) { background = makeActiveChipBg(); setTextColor(onAccent) }
            }
        }
        fontButtonIds.forEachIndexed { idx, btnId ->
            val selected = idx == prefs.keyFontStyle
            findViewById<Button>(btnId).apply {
                if (selected) { background = makeActiveChipBg(); setTextColor(onAccent) }
            }
        }

        refreshAccentSwatchStates(dark)
        updateTabStyles(dark)
        updateGlassLivePreview()
    }

    private fun styleHome(dark: Boolean, primary: Int, secondary: Int) {
        val ink = readableAccent(dark)
        fun walk(v: View) {
            when (v.tag) {
                "orb" -> {
                    (v as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(ink)
                    v.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(LiquidStyle.alpha(ink, if (dark) 0.17f else 0.13f)) }
                }
                "line" -> v.setBackgroundColor(LiquidStyle.alpha(primary, if (dark) 0.14f else 0.11f))
                "sub" -> (v as TextView).setTextColor(secondary)
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(findViewById(R.id.page_home))
        listOf(R.id.tv_step1, R.id.tv_step2, R.id.tv_step3).forEach { findViewById<TextView>(it).setTextColor(primary) }
        listOf(R.id.tv_step1_sub, R.id.tv_step2_sub, R.id.tv_step3_sub).forEach { findViewById<TextView>(it).setTextColor(secondary) }
        listOf(R.id.tv_stat_speed, R.id.tv_stat_learned, R.id.tv_stat_total).forEach { findViewById<TextView>(it).setTextColor(ink) }
        refreshSmartStatus()
    }

    /** Nền có hai quầng màu nhẹ để các tấm kính phía trên có cái mà bắt sáng. */
    private fun aurora(base: Int, dark: Boolean): android.graphics.drawable.Drawable {
        fun glow(c: Int, x: Float, y: Float) = android.graphics.drawable.GradientDrawable().apply {
            gradientType = android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT
            gradientRadius = 420f * resources.displayMetrics.density
            setGradientCenter(x, y)
            colors = intArrayOf(c, c and 0xFFFFFF)
        }
        return android.graphics.drawable.LayerDrawable(arrayOf(
            android.graphics.drawable.ColorDrawable(base),
            glow(LiquidStyle.alpha(uiAccent(), if (dark) 0.30f else 0.20f), 0.05f, 0f),
            glow(if (dark) 0x3D2FBFA6 else 0x3322C7A9, 1f, 0.72f)
        ))
    }

    /** Xem trước bằng chính mặt phím thật, nên đổi gì ở dưới là thấy ngay. Chạm thử được. */
    private fun updateGlassLivePreview() {
        val wallpaper = WallpaperFrostManager.hasWallpaper(this)
        // Mẫu luôn vẽ như lúc máy làm mờ được, để hai thanh kéo có kết quả nhìn thấy ngay cả khi đang tiết kiệm pin
        val sample = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !wallpaper
        val palette = GlassThemeEngine.buildPalette(this, prefs, hasWallpaper = wallpaper, hardwareBlurActive = sample)
        findViewById<GlassPreviewFrame>(R.id.preview_frame).show(palette, GlassThemeEngine.surfaceBlurPx(prefs.glassBlurRadius), prefs.glassBlurRadius)
        val metrics = KeyboardMetrics.compute(
            windowHeightDp = 900f, isLandscape = false, preferredKeyHeightDp = (prefs.keyHeightDp * 0.72f).toInt(), preferredBottomSpacerDp = 0,
            wantNumberRow = prefs.showNumberRow, wantNumberRowLandscape = false, wantQuickRow = false, landscapeSharePct = 55, oneSlab = prefs.keyStyle == 0
        ).copy(rowGapDp = 4f, columnGapDp = 4f, homeRowInsetDp = 12f)
        findViewById<LiquidGlassKeyboardView>(R.id.preview_keys).configure(KeyboardViewState(
            palette = palette, metrics = metrics, mode = KeyboardMode.QWERTY, showSubHints = prefs.showSubHints, glideTypingEnabled = false, showKeyPreview = false,
            spaceLabel = "Tiếng Việt", keyCornerDp = (prefs.keyCornerDp * 0.8f).toInt(), keyFontSp = (prefs.keyFontSp * 0.86f).toInt(), keyFontStyle = prefs.keyFontStyle,
            keyStyle = prefs.keyStyle, fillNorm = OverlayPanelController.fillNorm(prefs)
        ))
        findViewById<TextView>(R.id.tv_blur_status_badge).text = when {
            wallpaper -> "Đang dùng ảnh nền riêng, Độ mờ áp dụng cho ảnh"
            !GlassThemeEngine.isHardwareWindowBlurSupported(this) ->
                if (prefs.legibilityGuard) "Máy đang tắt làm mờ, thường do Tiết kiệm pin, nên bàn phím tạm dùng nền đặc" else "Máy đang tắt làm mờ, thường do Tiết kiệm pin"
            prefs.legibilityGuard && prefs.glassBlurPct < 20 -> "Độ mờ thấp nên nền được giữ đậm cho dễ đọc"
            else -> "Mẫu trên nền tin nhắn. Bàn phím thật đổi theo ngay"
        }
    }

    companion object {
        /** Mở thẳng ô Độ mờ, độ trong. */
        const val EXTRA_OPEN_GLASS = "extra_open_glass"
        const val EXTRA_REQUEST_MIC_PERMISSION = "extra_request_mic_permission"
    }
}
