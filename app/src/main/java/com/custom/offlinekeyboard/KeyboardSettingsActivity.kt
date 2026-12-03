package com.custom.offlinekeyboard

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class KeyboardSettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dictManager = OfflineDictionaryManager(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 48)
        }

        val title = TextView(this).apply {
            text = "Offline Keyboard Settings"
            textSize = 22f
            setPadding(0, 0, 0, 24)
        }
        root.addView(title)

        val switchAutoCorrect = Switch(this).apply {
            text = "Auto-Correction & Shortcut Expansion"
            isChecked = dictManager.isAutoCorrectEnabled()
            setOnCheckedChangeListener { _, isChecked ->
                dictManager.setAutoCorrectEnabled(isChecked)
            }
        }
        root.addView(switchAutoCorrect)

        val shortcutHeader = TextView(this).apply {
            text = "\nAdd Custom Word / Shortcut (Offline Dictionary)"
            textSize = 16f
        }
        root.addView(shortcutHeader)

        val inputTrigger = EditText(this).apply {
            hint = "Short word (e.g. kem)"
        }
        val inputExpansion = EditText(this).apply {
            hint = "Full word / Gujarati (e.g. Kem chho / કેમ છો)"
        }
        val btnSaveShortcut = Button(this).apply {
            text = "Save to Offline Dictionary"
            setOnClickListener {
                val t = inputTrigger.text.toString()
                val e = inputExpansion.text.toString()
                if (t.isNotBlank() && e.isNotBlank()) {
                    dictManager.saveShortcut(t, e)
                    inputTrigger.text.clear()
                    inputExpansion.text.clear()
                    Toast.makeText(this@KeyboardSettingsActivity, "Saved: $t → $e", Toast.LENGTH_SHORT).show()
                }
            }
        }
        root.addView(inputTrigger)
        root.addView(inputExpansion)
        root.addView(btnSaveShortcut)

        val heightLabel = TextView(this).apply {
            text = "\nKeyboard Height: ${dictManager.getKeyboardHeightDp()} dp"
            textSize = 16f
        }
        val heightSeek = SeekBar(this).apply {
            max = 150
            progress = dictManager.getKeyboardHeightDp() - 170
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val dp = 170 + progress
                    dictManager.setKeyboardHeightDp(dp)
                    heightLabel.text = "\nKeyboard Height: $dp dp"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(heightLabel)
        root.addView(heightSeek)

        setContentView(root)
    }
}
