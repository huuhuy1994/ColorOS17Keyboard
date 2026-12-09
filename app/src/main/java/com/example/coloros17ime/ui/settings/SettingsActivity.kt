package com.example.coloros17ime.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17ime.KeyboardPrefs
import com.example.coloros17ime.R
import com.example.coloros17ime.core.backup.SettingsBackupManager
import com.example.coloros17ime.core.haptic.HapticFeedbackEngine
import com.example.coloros17ime.core.sound.GlassSoundEngine
import com.example.coloros17ime.ui.theme.GlassThemeEngine

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: KeyboardPrefs
    private lateinit var haptics: HapticFeedbackEngine
    private lateinit var soundEngine: GlassSoundEngine
    private lateinit var tvSmartStatus: TextView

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
        setContentView(R.layout.activity_settings)

        prefs = KeyboardPrefs(this)
        haptics = HapticFeedbackEngine(this)
        soundEngine = GlassSoundEngine()
        tvSmartStatus = findViewById(R.id.tv_smart_status)

        val scroll = findViewById<ScrollView>(R.id.settings_scroll)
        val padBase = (16 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(padBase, padBase + bars.top, padBase, padBase + bars.bottom)
            insets
        }

        setupButtons()
        setupThemeControls()
        setupSliders()
        setupSwitches()
        setupShortcutsAndBackup()
        applyLiquidGlassTheme()

        if (intent.getBooleanExtra(EXTRA_REQUEST_MIC_PERMISSION, false)) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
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
    }

    private fun setupThemeControls() {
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
            applyLiquidGlassTheme()
        }
    }

    private fun setupSliders() {
        bindSeekBar(R.id.sb_key_opacity, R.id.tv_opacity_label, prefs.keyOpacityPct - 25) { p, _ ->
            val v = 25 + p
            prefs.keyOpacityPct = v
            "Độ phủ kính phím: $v%"
        }
        bindSeekBar(R.id.sb_key_height, R.id.tv_height_label, prefs.keyHeightDp - 40) { p, _ ->
            val v = 40 + p
            prefs.keyHeightDp = v
            "Chiều cao phím: $v dp"
        }
        bindSeekBar(R.id.sb_key_corner, R.id.tv_corner_label, prefs.keyCornerDp - 6) { p, _ ->
            val v = 6 + p
            prefs.keyCornerDp = v
            "Bo góc phím: $v dp"
        }
        bindSeekBar(R.id.sb_vibrate, R.id.tv_vibrate_label, prefs.vibrateMs) { p, fromUser ->
            prefs.vibrateMs = p
            if (fromUser && p > 0) haptics.perform(p, HapticFeedbackEngine.Intensity.LETTER)
            "Độ rung phản hồi (Haptic): $p ms"
        }
        bindSeekBar(R.id.sb_sound_volume, R.id.tv_sound_label, prefs.soundVolumePct) { p, fromUser ->
            prefs.soundVolumePct = p
            if (fromUser && p > 0) soundEngine.play(p, GlassSoundEngine.ToneType.LETTER)
            "Âm thanh kính chạm (Glass Sound): $p%"
        }
    }

    private fun bindSeekBar(
        seekBarId: Int,
        labelId: Int,
        initialProgress: Int,
        onValue: (Int, Boolean) -> String
    ) {
        val sb = findViewById<SeekBar>(seekBarId)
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
        bindSwitch(R.id.sw_dynamic_color, prefs.useDynamicColor) { prefs.useDynamicColor = it }
        bindSwitch(R.id.sw_number_row, prefs.showNumberRow) { prefs.showNumberRow = it }
        bindSwitch(R.id.sw_quick_action_row, prefs.showQuickActionRow) { prefs.showQuickActionRow = it }
        bindSwitch(R.id.sw_auto_cap, prefs.autoCap) { prefs.autoCap = it }
        bindSwitch(R.id.sw_double_space, prefs.doubleSpacePeriod) { prefs.doubleSpacePeriod = it }
        bindSwitch(R.id.sw_key_preview, prefs.showKeyPreview) { prefs.showKeyPreview = it }
        bindSwitch(R.id.sw_new_style_tone, prefs.newStyleTone) { prefs.newStyleTone = it }
        bindSwitch(R.id.sw_telex_extended, prefs.telexExtended) { prefs.telexExtended = it }
        bindSwitch(R.id.sw_auto_restore_en, prefs.autoRestoreEnglish) { prefs.autoRestoreEnglish = it }
        bindSwitch(R.id.sw_dynamic_hitbox, prefs.dynamicHitbox) { prefs.dynamicHitbox = it }
        bindSwitch(R.id.sw_incognito_mode, prefs.incognitoMode) { prefs.incognitoMode = it }
    }

    private fun bindSwitch(id: Int, initial: Boolean, onChange: (Boolean) -> Unit) {
        findViewById<Switch>(id).apply {
            isChecked = initial
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
    }

    private fun setupShortcutsAndBackup() {
        val etShortcuts = findViewById<EditText>(R.id.et_shortcuts)
        etShortcuts.setText(prefs.shortcutsRaw)

        findViewById<Button>(R.id.btn_save_shortcuts).setOnClickListener {
            prefs.shortcutsRaw = etShortcuts.text.toString()
            refreshSmartStatus()
            Toast.makeText(this, "Đã lưu gõ tắt cá nhân", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(this, "Đã xóa từ vựng cá nhân đã học", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshSmartStatus() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val isEnabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val isSelected = defaultIme.startsWith("$packageName/")

        val badge = findViewById<TextView>(R.id.tv_ime_state_badge)
        badge.text = when {
            isEnabled && isSelected -> "● Đã kích hoạt & đang là bàn phím mặc định"
            isEnabled -> "● Đã bật trong hệ thống · Bấm Bước 2 để chọn mặc định"
            else -> "● Chưa bật · Bấm Bước 1 để gạt bật ColorOS 17 Keyboard"
        }

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        findViewById<Button>(R.id.btn_grant_mic).text = if (hasMic) {
            "✓ Micro đã sẵn sàng (chạm nút Mic để nói trực tiếp)"
        } else {
            "3. Cấp quyền Micro để nói trực tiếp trên bàn phím"
        }

        val learnedCount = prefs.getLearnedWords().size
        val shortcutCount = prefs.getShortcutMap().size
        val pinnedCount = prefs.getPinnedClips().size
        val micLabel = if (hasMic) "Mic sẵn sàng" else "Chưa cấp Mic"
        tvSmartStatus.text = "✦ Thông minh: $learnedCount từ đã học · $shortcutCount gõ tắt · $pinnedCount ghim · $micLabel"
    }

    private fun applyLiquidGlassTheme() {
        val dark = GlassThemeEngine.isDarkEffective(this, prefs)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }

        findViewById<ScrollView>(R.id.settings_scroll)
            .setBackgroundColor(if (dark) Color.parseColor("#0B0F1A") else Color.parseColor("#E8EFFA"))

        val cardBg = if (dark) R.drawable.glass_card_dark else R.drawable.glass_card_light
        listOf(
            R.id.card_hero, R.id.card_setup, R.id.card_theme,
            R.id.card_smart_typing, R.id.card_dictionary, R.id.card_sandbox
        ).forEach { findViewById<LinearLayout>(it).setBackgroundResource(cardBg) }

        findViewById<ImageView>(R.id.img_hero_icon).setImageResource(R.mipmap.ic_launcher)

        val primaryText = if (dark) Color.parseColor("#F3F6FF") else Color.parseColor("#141C2B")
        val secondaryText = if (dark) Color.parseColor("#9FB0D2") else Color.parseColor("#4B5B78")
        val chipBg = if (dark) R.drawable.key_special_dark else R.drawable.key_special_light
        val inputBg = if (dark) R.drawable.toolbar_pill_dark else R.drawable.key_special_light

        tvSmartStatus.setTextColor(primaryText)
        findViewById<TextView>(R.id.tv_ime_state_badge)
            .setTextColor(if (dark) Color.parseColor("#7CC4FF") else Color.parseColor("#0A56D0"))

        listOf(
            R.id.tv_hero_title, R.id.tv_theme_title, R.id.tv_smart_typing_title,
            R.id.tv_opacity_label, R.id.tv_height_label, R.id.tv_corner_label,
            R.id.tv_vibrate_label, R.id.tv_sound_label, R.id.tv_shortcuts_title, R.id.tv_sandbox_label
        ).forEach { findViewById<TextView>(it).setTextColor(primaryText) }

        findViewById<TextView>(R.id.tv_hero_subtitle).setTextColor(secondaryText)
        listOf(R.id.rb_theme_auto, R.id.rb_theme_light, R.id.rb_theme_dark)
            .forEach { findViewById<RadioButton>(it).setTextColor(primaryText) }

        listOf(
            R.id.sw_dynamic_color, R.id.sw_number_row, R.id.sw_quick_action_row,
            R.id.sw_auto_cap, R.id.sw_double_space, R.id.sw_key_preview,
            R.id.sw_new_style_tone, R.id.sw_telex_extended, R.id.sw_auto_restore_en,
            R.id.sw_dynamic_hitbox, R.id.sw_incognito_mode
        ).forEach { findViewById<Switch>(it).setTextColor(primaryText) }

        listOf(
            R.id.btn_enable_ime, R.id.btn_grant_mic, R.id.btn_save_shortcuts,
            R.id.btn_export_json, R.id.btn_import_json, R.id.btn_clear_learned
        ).forEach { id ->
            findViewById<Button>(id).apply {
                setBackgroundResource(chipBg)
                setTextColor(primaryText)
            }
        }
        listOf(R.id.et_shortcuts, R.id.et_test_area, R.id.et_test_number).forEach { id ->
            findViewById<EditText>(id).apply {
                setBackgroundResource(inputBg)
                setTextColor(primaryText)
                setHintTextColor(secondaryText)
            }
        }
    }

    companion object {
        const val EXTRA_REQUEST_MIC_PERMISSION = "extra_request_mic_permission"
    }
}
