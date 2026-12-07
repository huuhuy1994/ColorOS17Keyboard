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
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: KeyboardPrefs
    private lateinit var tvSmartStatus: TextView

    private fun isDarkTheme(): Boolean {
        val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMode == Configuration.UI_MODE_NIGHT_YES
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        prefs = KeyboardPrefs(this)
        applyLiquidGlassTheme()

        findViewById<Button>(R.id.btn_enable_ime).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        findViewById<Button>(R.id.btn_choose_ime).setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        findViewById<Switch>(R.id.sw_number_row).apply {
            isChecked = prefs.showNumberRow
            setOnCheckedChangeListener { _, checked -> prefs.showNumberRow = checked }
        }

        findViewById<Switch>(R.id.sw_auto_cap).apply {
            isChecked = prefs.autoCap
            setOnCheckedChangeListener { _, checked -> prefs.autoCap = checked }
        }

        findViewById<Switch>(R.id.sw_double_space).apply {
            isChecked = prefs.doubleSpacePeriod
            setOnCheckedChangeListener { _, checked -> prefs.doubleSpacePeriod = checked }
        }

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
        val learnedCount = prefs.getLearnedWords().size
        val shortcutCount = prefs.getShortcutMap().size
        tvSmartStatus.text = "✦ Thông minh: $learnedCount từ đã học · $shortcutCount gõ tắt · Sẵn sàng OTP"
    }

    private fun applyLiquidGlassTheme() {
        val dark = isDarkTheme()
        val scroll = findViewById<ScrollView>(R.id.settings_scroll)
        scroll.setBackgroundColor(if (dark) Color.parseColor("#0B0E18") else Color.parseColor("#E8F0FF"))

        val cardBg = if (dark) R.drawable.glass_card_dark else R.drawable.glass_card_light
        listOf(
            R.id.card_hero,
            R.id.card_setup,
            R.id.card_typing,
            R.id.card_dictionary,
            R.id.card_sandbox
        ).forEach { id ->
            findViewById<LinearLayout>(id).setBackgroundResource(cardBg)
        }

        findViewById<ImageView>(R.id.img_hero_icon).setImageResource(R.mipmap.ic_launcher)

        val primaryText = if (dark) Color.parseColor("#F1F5FF") else Color.parseColor("#111827")
        val secondaryText = if (dark) Color.parseColor("#A7B6D4") else Color.parseColor("#4B5563")
        val chipBg = if (dark) R.drawable.key_special_dark else R.drawable.key_special_light
        val inputBg = if (dark) R.drawable.key_normal_dark else R.drawable.key_special_light

        tvSmartStatus = findViewById(R.id.tv_smart_status)
        tvSmartStatus.setTextColor(if (dark) Color.parseColor("#7CC4FF") else Color.parseColor("#0A56D0"))

        listOf(
            R.id.tv_hero_title,
            R.id.tv_height_label,
            R.id.tv_vibrate_label,
            R.id.tv_shortcuts_title,
            R.id.tv_sandbox_label
        ).forEach { id ->
            findViewById<TextView>(id).setTextColor(primaryText)
        }

        findViewById<TextView>(R.id.tv_hero_subtitle).setTextColor(secondaryText)

        listOf(R.id.sw_number_row, R.id.sw_auto_cap, R.id.sw_double_space).forEach { id ->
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
