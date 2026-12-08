package com.example.coloros17ime

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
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
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: KeyboardPrefs
    private lateinit var tvSmartStatus: TextView

    private fun isDarkEffective(): Boolean {
        return when (prefs.themeMode) {
            1 -> false
            2 -> true
            else -> {
                val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMode == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        prefs = KeyboardPrefs(this)
        tvSmartStatus = findViewById(R.id.tv_smart_status)
        applyLiquidGlassTheme()

        findViewById<Button>(R.id.btn_enable_ime).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        findViewById<Button>(R.id.btn_choose_ime).setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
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
            applyLiquidGlassTheme()
        }

        findViewById<Switch>(R.id.sw_number_row).apply {
            isChecked = prefs.showNumberRow
            setOnCheckedChangeListener { _, checked -> prefs.showNumberRow = checked }
        }

        findViewById<Switch>(R.id.sw_quick_action_row).apply {
            isChecked = prefs.showQuickActionRow
            setOnCheckedChangeListener { _, checked -> prefs.showQuickActionRow = checked }
        }

        findViewById<Switch>(R.id.sw_auto_cap).apply {
            isChecked = prefs.autoCap
            setOnCheckedChangeListener { _, checked -> prefs.autoCap = checked }
        }

        findViewById<Switch>(R.id.sw_double_space).apply {
            isChecked = prefs.doubleSpacePeriod
            setOnCheckedChangeListener { _, checked -> prefs.doubleSpacePeriod = checked }
        }

        findViewById<Switch>(R.id.sw_key_preview).apply {
            isChecked = prefs.showKeyPreview
            setOnCheckedChangeListener { _, checked -> prefs.showKeyPreview = checked }
        }

        val tvOpacity = findViewById<TextView>(R.id.tv_opacity_label)
        val sbOpacity = findViewById<SeekBar>(R.id.sb_key_opacity)
        sbOpacity.progress = (prefs.keyOpacityPct - 25).coerceIn(0, 70)
        tvOpacity.text = "Độ phủ kính phím: ${prefs.keyOpacityPct}%"
        sbOpacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = 25 + progress
                prefs.keyOpacityPct = pct
                tvOpacity.text = "Độ phủ kính phím: $pct%"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val tvHeight = findViewById<TextView>(R.id.tv_height_label)
        val sbHeight = findViewById<SeekBar>(R.id.sb_key_height)
        sbHeight.progress = (prefs.keyHeightDp - 40).coerceIn(0, 16)
        tvHeight.text = "Chiều cao phím: ${prefs.keyHeightDp} dp"
        sbHeight.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val dp = 40 + progress
                prefs.keyHeightDp = dp
                tvHeight.text = "Chiều cao phím: $dp dp"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val tvCorner = findViewById<TextView>(R.id.tv_corner_label)
        val sbCorner = findViewById<SeekBar>(R.id.sb_key_corner)
        sbCorner.progress = (prefs.keyCornerDp - 8).coerceIn(0, 10)
        tvCorner.text = "Bo góc phím: ${prefs.keyCornerDp} dp"
        sbCorner.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val dp = 8 + progress
                prefs.keyCornerDp = dp
                tvCorner.text = "Bo góc phím: $dp dp"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val tvVibrate = findViewById<TextView>(R.id.tv_vibrate_label)
        val sbVibrate = findViewById<SeekBar>(R.id.sb_vibrate)
        sbVibrate.progress = prefs.vibrateMs.coerceIn(0, 35)
        tvVibrate.text = "Độ rung phản hồi: ${prefs.vibrateMs} ms"
        sbVibrate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                prefs.vibrateMs = progress
                tvVibrate.text = "Độ rung phản hồi: $progress ms"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val etShortcuts = findViewById<EditText>(R.id.et_shortcuts)
        etShortcuts.setText(prefs.shortcutsRaw)

        findViewById<Button>(R.id.btn_save_shortcuts).setOnClickListener {
            prefs.shortcutsRaw = etShortcuts.text.toString()
            refreshSmartStatus()
            Toast.makeText(this, "Đã lưu gõ tắt cá nhân", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btn_clear_learned).setOnClickListener {
            prefs.clearLearnedWords()
            refreshSmartStatus()
            Toast.makeText(this, "Đã xóa từ vựng cá nhân đã học", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        applyLiquidGlassTheme()
        refreshSmartStatus()
    }

    private fun refreshSmartStatus() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val isEnabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val isSelected = defaultIme.startsWith("$packageName/")

        val badge = findViewById<TextView>(R.id.tv_ime_state_badge)
        badge.text = when {
            isEnabled && isSelected -> "● Đã kích hoạt & đang là bàn phím mặc định"
            isEnabled -> "● Đã bật trong hệ thống · Hãy bấm Bước 2 để chọn mặc định"
            else -> "● Chưa bật · Bấm Bước 1 để gạt bật ColorOS 17 Keyboard"
        }

        val learnedCount = prefs.getLearnedWords().size
        val shortcutCount = prefs.getShortcutMap().size
        tvSmartStatus.text = "✦ Thông minh: $learnedCount từ đã học · $shortcutCount gõ tắt · Sẵn sàng OTP"
    }

    private fun applyLiquidGlassTheme() {
        val dark = isDarkEffective()
        val scroll = findViewById<ScrollView>(R.id.settings_scroll)
        scroll.setBackgroundColor(if (dark) Color.parseColor("#0D1018") else Color.parseColor("#E4ECF8"))

        val cardBg = if (dark) R.drawable.glass_card_dark else R.drawable.glass_card_light
        listOf(
            R.id.card_hero,
            R.id.card_setup,
            R.id.card_theme,
            R.id.card_dictionary,
            R.id.card_sandbox
        ).forEach { id ->
            findViewById<LinearLayout>(id).setBackgroundResource(cardBg)
        }

        findViewById<ImageView>(R.id.img_hero_icon).setImageResource(R.mipmap.ic_launcher)

        val primaryText = if (dark) Color.parseColor("#F2F5FC") else Color.parseColor("#161B26")
        val secondaryText = if (dark) Color.parseColor("#A7B6D4") else Color.parseColor("#4B5563")
        val chipBg = if (dark) R.drawable.key_special_dark else R.drawable.key_special_light
        val inputBg = if (dark) R.drawable.key_normal_dark else R.drawable.key_special_light

        tvSmartStatus = findViewById(R.id.tv_smart_status)
        tvSmartStatus.setTextColor(primaryText)
        findViewById<TextView>(R.id.tv_ime_state_badge).setTextColor(if (dark) Color.parseColor("#7CC4FF") else Color.parseColor("#0A56D0"))

        listOf(
            R.id.tv_hero_title,
            R.id.tv_theme_title,
            R.id.tv_opacity_label,
            R.id.tv_height_label,
            R.id.tv_corner_label,
            R.id.tv_vibrate_label,
            R.id.tv_shortcuts_title,
            R.id.tv_sandbox_label
        ).forEach { id ->
            findViewById<TextView>(id).setTextColor(primaryText)
        }

        findViewById<TextView>(R.id.tv_hero_subtitle).setTextColor(secondaryText)

        listOf(R.id.rb_theme_auto, R.id.rb_theme_light, R.id.rb_theme_dark).forEach { id ->
            findViewById<RadioButton>(id).setTextColor(primaryText)
        }

        listOf(
            R.id.sw_number_row,
            R.id.sw_quick_action_row,
            R.id.sw_auto_cap,
            R.id.sw_double_space,
            R.id.sw_key_preview
        ).forEach { id ->
            findViewById<Switch>(id).setTextColor(primaryText)
        }

        listOf(R.id.btn_enable_ime, R.id.btn_save_shortcuts).forEach { id ->
            findViewById<Button>(id).apply {
                setBackgroundResource(chipBg)
                setTextColor(primaryText)
            }
        }

        findViewById<Button>(R.id.btn_clear_learned).apply {
            setBackgroundResource(if (dark) R.drawable.key_special_dark else R.drawable.key_normal_light)
            setTextColor(primaryText)
        }

        listOf(R.id.et_shortcuts, R.id.et_test_area).forEach { id ->
            findViewById<EditText>(id).apply {
                setBackgroundResource(inputBg)
                setTextColor(primaryText)
                setHintTextColor(secondaryText)
            }
        }
    }
}
