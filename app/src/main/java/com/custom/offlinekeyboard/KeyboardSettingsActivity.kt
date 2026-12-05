package com.custom.offlinekeyboard

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class KeyboardSettingsActivity : AppCompatActivity() {

    private lateinit var dictManager: OfflineDictionaryManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dictManager = OfflineDictionaryManager(this)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121513"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 56, 44, 64)
        }

        val title = TextView(this).apply {
            text = "Offline Gboard Settings"
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 8)
        }
        val subtitle = TextView(this).apply {
            text = "100% Offline • Gujarati & English"
            textSize = 13f
            setTextColor(Color.parseColor("#9AA59F"))
            setPadding(0, 0, 0, 32)
        }
        root.addView(title)
        root.addView(subtitle)

        // Setup Card
        root.addView(sectionHeader("Quick Setup"))
        root.addView(styledButton("1. Enable Offline Gboard in Settings", "#2A3A32") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        root.addView(styledButton("2. Select Offline Gboard Now", "#1A73E8") {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        })

        // Live Test Box
        val testBox = EditText(this).apply {
            hint = "Ahiya tap kari ne keyboard test karo..."
            setHintTextColor(Color.parseColor("#88948E"))
            setTextColor(Color.WHITE)
            background = roundedBox("#1E2421", 16f)
            setPadding(32, 28, 32, 28)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 12, 0, 28) }
        }
        root.addView(testBox)

        // Preferences
        root.addView(sectionHeader("Preferences"))
        root.addView(styledSwitch("Key Press Popup (Fast)", dictManager.isPopupEnabled()) {
            dictManager.setPopupEnabled(it)
        })
        root.addView(styledSwitch("Haptic Feedback (Vibration)", dictManager.isVibrateEnabled()) {
            dictManager.setVibrateEnabled(it)
        })
        root.addView(styledSwitch("Key Borders", dictManager.isKeyBordersEnabled()) {
            dictManager.setKeyBordersEnabled(it)
        })
        root.addView(styledSwitch("Auto-Correction & Shortcuts", dictManager.isAutoCorrectEnabled()) {
            dictManager.setAutoCorrectEnabled(it)
        })

        // Theme Selector
        root.addView(sectionHeader("Theme"))
        val themeNames = listOf("Gboard Dark Green", "AMOLED Black", "Midnight Blue", "Soft Light")
        val themeLabel = TextView(this).apply {
            text = "Current Theme: ${themeNames.getOrElse(dictManager.getThemeIndex()) { themeNames[0] }}"
            setTextColor(Color.parseColor("#D5DDD9"))
            textSize = 15f
            setPadding(0, 4, 0, 12)
        }
        root.addView(themeLabel)
        root.addView(styledButton("Change Theme", "#2E3531") {
            val next = (dictManager.getThemeIndex() + 1) % themeNames.size
            dictManager.setThemeIndex(next)
            themeLabel.text = "Current Theme: ${themeNames[next]}"
            Toast.makeText(this, "Theme: ${themeNames[next]}", Toast.LENGTH_SHORT).show()
        })

        // Keyboard Height
        root.addView(sectionHeader("Size & Text Style"))
        val heightLabel = TextView(this).apply {
            text = "Keyboard Height: ${dictManager.getKeyboardHeightDp()} dp"
            setTextColor(Color.parseColor("#D5DDD9"))
            textSize = 15f
        }
        val heightSeek = SeekBar(this).apply {
            max = 140
            progress = dictManager.getKeyboardHeightDp() - 170
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val dp = 170 + progress
                    dictManager.setKeyboardHeightDp(dp)
                    heightLabel.text = "Keyboard Height: $dp dp"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(heightLabel)
        root.addView(heightSeek)

        // Key Text Size
        val textSizeLabel = TextView(this).apply {
            text = "Key Text Size: ${dictManager.getKeyTextSizeSp()} sp"
            setTextColor(Color.parseColor("#D5DDD9"))
            textSize = 15f
            setPadding(0, 18, 0, 0)
        }
        val textSizeSeek = SeekBar(this).apply {
            max = 12 // 14sp to 26sp
            progress = dictManager.getKeyTextSizeSp() - 14
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val sp = 14 + progress
                    dictManager.setKeyTextSizeSp(sp)
                    textSizeLabel.text = "Key Text Size: $sp sp"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(textSizeLabel)
        root.addView(textSizeSeek)

        // Key Text Boldness
        val boldNames = listOf("Normal (400)", "Medium (500)", "Semi-Bold (600)", "Bold (700)", "Extra Bold (800)")
        val boldLabel = TextView(this).apply {
            text = "Key Text Boldness: ${boldNames.getOrElse(dictManager.getKeyTextBoldLevel()) { boldNames[0] }}"
            setTextColor(Color.parseColor("#D5DDD9"))
            textSize = 15f
            setPadding(0, 18, 0, 0)
        }
        val boldSeek = SeekBar(this).apply {
            max = 4
            progress = dictManager.getKeyTextBoldLevel()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    dictManager.setKeyTextBoldLevel(progress)
                    boldLabel.text = "Key Text Boldness: ${boldNames[progress]}"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(boldLabel)
        root.addView(boldSeek)

        // Offline Dictionary & Shortcuts
        root.addView(sectionHeader("Offline Dictionary & Custom Shortcuts"))
        val inputTrigger = EditText(this).apply {
            hint = "Short word (e.g. kem)"
            setHintTextColor(Color.parseColor("#88948E"))
            setTextColor(Color.WHITE)
            background = roundedBox("#1E2421", 14f)
            setPadding(28, 24, 28, 24)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 8, 0, 12) }
        }
        val inputExpansion = EditText(this).apply {
            hint = "Full word / Gujarati (e.g. Kem chho / કેમ છો)"
            setHintTextColor(Color.parseColor("#88948E"))
            setTextColor(Color.WHITE)
            background = roundedBox("#1E2421", 14f)
            setPadding(28, 24, 28, 24)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 16) }
        }
        root.addView(inputTrigger)
        root.addView(inputExpansion)
        root.addView(styledButton("Save to Offline Dictionary", "#2A3A32") {
            val t = inputTrigger.text.toString()
            val e = inputExpansion.text.toString()
            if (t.isNotBlank() && e.isNotBlank()) {
                dictManager.saveShortcut(t, e)
                inputTrigger.text.clear()
                inputExpansion.text.clear()
                Toast.makeText(this, "Saved: $t → $e", Toast.LENGTH_SHORT).show()
            }
        })

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun sectionHeader(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(Color.parseColor("#8AB4F8"))
            setPadding(0, 28, 0, 10)
        }
    }

    private fun styledSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit): Switch {
        return Switch(this).apply {
            text = label
            isChecked = checked
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(0, 14, 0, 14)
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        }
    }

    private fun styledButton(label: String, colorHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 15f
            background = roundedBox(colorHex, 20f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 8, 0, 10) }
            setOnClickListener { onClick() }
        }
    }

    private fun roundedBox(colorHex: String, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = radiusDp * resources.displayMetrics.density
        }
    }
}
