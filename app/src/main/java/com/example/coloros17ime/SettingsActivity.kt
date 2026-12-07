package com.example.coloros17ime

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val prefs = KeyboardPrefs(this)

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
            Toast.makeText(this, "Đã lưu gõ tắt cá nhân", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btn_clear_learned).setOnClickListener {
            prefs.clearLearnedWords()
            Toast.makeText(this, "Đã xóa từ vựng cá nhân đã học", Toast.LENGTH_SHORT).show()
        }
    }
}
