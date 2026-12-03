package com.custom.offlinekeyboard

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.ArrayDeque

class OfflineKeyboardService : InputMethodService() {

    private lateinit var dictManager: OfflineDictionaryManager
    private lateinit var rootView: LinearLayout
    private lateinit var keysContainer: FrameLayout
    private lateinit var tilesPanel: GridLayout
    private lateinit var suggLeft: TextView
    private lateinit var suggCenter: TextView
    private lateinit var suggRight: TextView

    private val currentWord = StringBuilder()
    private val undoStack = ArrayDeque<String>()

    private var isShifted = false
    private var isGujarati = false
    private var isSymbolMode = false
    private var isSymbolPage2 = false

    private val gujaratiChars = listOf(
        "ક", "ખ", "ગ", "ઘ", "ચ", "છ", "જ", "ઝ", "ટ", "ઠ",
        "ડ", "ઢ", "ણ", "ત", "થ", "દ", "ધ", "ન", "પ", "ફ",
        "બ", "ભ", "મ", "ય", "ર", "લ", "વ", "શ", "ષ", "સ",
        "હ", "ળ", "ા", "િ", "ી", "ુ", "ૂ", "ે", "ૈ", "ો", "ૌ", "ં"
    )

    private val emojiList = listOf(
        "😀", "😂", "🥰", "😎", "🙏", "👍", "❤️", "🔥",
        "🎉", "😭", "🤔", "👌", "🙌", "💯", "✨", "😊",
        "🤣", "😍", "🥳", "🤝", "👏", "💪", "🌟", "🎶"
    )

    override fun onCreate() {
        super.onCreate()
        dictManager = OfflineDictionaryManager(this)

        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.addPrimaryClipChangedListener {
            val text = cm.primaryClip?.getItemAt(0)?.text?.toString()
            if (!text.isNullOrBlank()) {
                dictManager.addClipboardItem(text)
            }
        }
    }

    override fun onCreateInputView(): View {
        rootView = layoutInflater.inflate(R.layout.keyboard_view, null) as LinearLayout
        keysContainer = rootView.findViewById(R.id.keysContainer)
        tilesPanel = rootView.findViewById(R.id.tilesPanel)
        suggLeft = rootView.findViewById(R.id.suggLeft)
        suggCenter = rootView.findViewById(R.id.suggCenter)
        suggRight = rootView.findViewById(R.id.suggRight)

        applySavedHeight()
        applyTheme(dictManager.getThemeIndex())
        setupTopBarAndTiles()
        renderMainKeyboard()
        refreshSuggestions()

        return rootView
    }

    private fun setupTopBarAndTiles() {
        rootView.findViewById<ImageButton>(R.id.btnToggleTiles).setOnClickListener {
            vibrateKey()
            tilesPanel.visibility = if (tilesPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        rootView.findViewById<ImageButton>(R.id.btnOpenSettings).setOnClickListener {
            vibrateKey()
            val intent = Intent(this, KeyboardSettingsActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }

        val onSuggestionClick = View.OnClickListener { v ->
            val chosen = (v as TextView).text.toString()
            if (chosen.isNotEmpty()) {
                commitSuggestion(chosen)
            }
        }
        suggLeft.setOnClickListener(onSuggestionClick)
        suggCenter.setOnClickListener(onSuggestionClick)
        suggRight.setOnClickListener(onSuggestionClick)

        rootView.findViewById<Button>(R.id.tileUndo).setOnClickListener {
            vibrateKey()
            performUndo()
        }

        rootView.findViewById<Button>(R.id.tileResize).setOnClickListener {
            vibrateKey()
            val nextHeight = when (dictManager.getKeyboardHeightDp()) {
                in 170..195 -> 220
                in 196..235 -> 260
                in 236..280 -> 300
                else -> 185
            }
            dictManager.setKeyboardHeightDp(nextHeight)
            applySavedHeight()
        }

        rootView.findViewById<Button>(R.id.tileLanguage).setOnClickListener {
            vibrateKey()
            isGujarati = !isGujarati
            isSymbolMode = false
            tilesPanel.visibility = View.GONE
            renderMainKeyboard()
        }

        rootView.findViewById<Button>(R.id.tileTheme).setOnClickListener {
            vibrateKey()
            val nextTheme = (dictManager.getThemeIndex() + 1) % 4
            dictManager.setThemeIndex(nextTheme)
            applyTheme(nextTheme)
        }

        rootView.findViewById<Button>(R.id.tileClipboard).setOnClickListener {
            vibrateKey()
            tilesPanel.visibility = View.GONE
            showClipboardPanel()
        }

        rootView.findViewById<Button>(R.id.tileEmoji).setOnClickListener {
            vibrateKey()
            tilesPanel.visibility = View.GONE
            showEmojiPanel()
        }
    }
    private fun renderMainKeyboard() {
        keysContainer.removeAllViews()
        when {
            isSymbolMode -> showSymbolsLayout()
            isGujarati -> showGujaratiLayout()
            else -> {
                val qwertyView = layoutInflater.inflate(R.layout.layout_qwerty_base, keysContainer, false)
                keysContainer.addView(qwertyView)
                bindQwertyButtons(qwertyView)
            }
        }
    }

    private fun bindQwertyButtons(container: View) {
        traverseButtons(container) { btn ->
            when (btn.id) {
                R.id.keyShift -> btn.setOnClickListener {
                    vibrateKey()
                    isShifted = !isShifted
                    renderMainKeyboard()
                }
                R.id.keyBackspace -> btn.setOnClickListener {
                    vibrateKey()
                    handleBackspace()
                }
                R.id.keySymbols -> btn.setOnClickListener {
                    vibrateKey()
                    isSymbolMode = true
                    isSymbolPage2 = false
                    renderMainKeyboard()
                }
                R.id.keyLangSwitch -> btn.setOnClickListener {
                    vibrateKey()
                    isGujarati = !isGujarati
                    renderMainKeyboard()
                }
                R.id.keySpace -> {
                    btn.text = if (isGujarati) "ગુજરાતી" else "GU • EN"
                    btn.setOnClickListener {
                        vibrateKey()
                        handleSpaceWithAutoCorrect()
                    }
                }
                R.id.keyEnter -> btn.setOnClickListener {
                    vibrateKey()
                    flushCurrentWordToHistory()
                    currentInputConnection?.commitText("\n", 1)
                }
                else -> {
                    val raw = btn.text.toString()
                    val display = if (isShifted) raw.uppercase() else raw.lowercase()
                    btn.text = display
                    btn.setOnClickListener {
                        vibrateKey()
                        animateKeyPress(btn)
                        commitCharacter(display)
                    }
                }
            }
        }
    }

    private fun showGujaratiLayout() {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val rows = gujaratiChars.chunked(11)
        rows.forEach { rowChars ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            rowChars.forEach { ch ->
                rowLayout.addView(createKeyButton(ch) {
                    commitCharacter(ch)
                })
            }
            wrapper.addView(rowLayout)
        }

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        bottomRow.addView(createKeyButton("?૧૨૩", 1.3f) {
            isSymbolMode = true
            renderMainKeyboard()
        })
        bottomRow.addView(createKeyButton("ABC", 1.3f) {
            isGujarati = false
            renderMainKeyboard()
        })
        bottomRow.addView(createKeyButton("ગુજરાતી", 4f) {
            handleSpaceWithAutoCorrect()
        })
        bottomRow.addView(createKeyButton("⌫", 1.4f) {
            handleBackspace()
        })
        bottomRow.addView(createKeyButton("↵", 1.4f) {
            flushCurrentWordToHistory()
            currentInputConnection?.commitText("\n", 1)
        })
        wrapper.addView(bottomRow)
        keysContainer.addView(wrapper)
    }

    private fun showSymbolsLayout() {
        val page1 = listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("@", "#", "₹", "_", "&", "-", "+", "(", ")", "/"),
            listOf("=\\<", "*", "\"", "'", ":", ";", "!", "?", "⌫")
        )
        val page2 = listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ"),
            listOf("€", "¥", "$", "¢", "^", "°", "=", "{", "}", "\\"),
            listOf("?123", "%", "©", "®", "™", "✓", "[", "]", "⌫")
        )

        val activeRows = if (isSymbolPage2) page2 else page1
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        activeRows.forEach { row ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            row.forEach { label ->
                rowLayout.addView(createKeyButton(label) {
                    when (label) {
                        "=\\<", "?123" -> {
                            isSymbolPage2 = !isSymbolPage2
                            renderMainKeyboard()
                        }
                        "⌫" -> handleBackspace()
                        else -> commitCharacter(label)
                    }
                })
            }
            wrapper.addView(rowLayout)
        }

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        bottomRow.addView(createKeyButton("ABC", 1.5f) {
            isSymbolMode = false
            renderMainKeyboard()
        })
        bottomRow.addView(createKeyButton(",", 1f) { commitCharacter(",") })
        bottomRow.addView(createKeyButton("Space", 4f) { handleSpaceWithAutoCorrect() })
        bottomRow.addView(createKeyButton(".", 1f) { commitCharacter(".") })
        bottomRow.addView(createKeyButton("↵", 1.5f) {
            currentInputConnection?.commitText("\n", 1)
        })
        wrapper.addView(bottomRow)
        keysContainer.addView(wrapper)
    }

    private fun showEmojiPanel() {
        keysContainer.removeAllViews()
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val grid = GridLayout(this).apply {
            columnCount = 8
        }
        emojiList.forEach { emoji ->
            val btn = Button(this).apply {
                text = emoji
                textSize = 20f
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener {
                    vibrateKey()
                    undoStack.push(emoji)
                    currentInputConnection?.commitText(emoji, 1)
                }
            }
            grid.addView(btn)
        }
        scroll.addView(grid)
        wrapper.addView(scroll)

        wrapper.addView(createKeyButton("ABC (Back to Keyboard)", 1f) {
            renderMainKeyboard()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 44.dpToPx())
        })
        keysContainer.addView(wrapper)
    }

    private fun showClipboardPanel() {
        keysContainer.removeAllViews()
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        dictManager.getClipboardHistory().forEach { item ->
            val clipBtn = Button(this).apply {
                text = item
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#2E3531"))
                setOnClickListener {
                    vibrateKey()
                    undoStack.push(item)
                    currentInputConnection?.commitText(item, 1)
                }
            }
            listLayout.addView(clipBtn)
        }

        scroll.addView(listLayout)
        wrapper.addView(scroll)

        wrapper.addView(createKeyButton("ABC (Back to Keyboard)", 1f) {
            renderMainKeyboard()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 44.dpToPx())
        })
        keysContainer.addView(wrapper)
    }
    private fun commitCharacter(ch: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(ch, 1)
        undoStack.push(ch)

        if (ch.length == 1 && (ch[0].isLetter() || ch[0] in '\u0A80'..'\u0AFF')) {
            currentWord.append(ch)
        } else {
            flushCurrentWordToHistory()
        }
        refreshSuggestions()
    }

    private fun handleSpaceWithAutoCorrect() {
        val ic = currentInputConnection ?: return
        val typed = currentWord.toString()

        if (typed.isNotEmpty()) {
            val correction = dictManager.getAutoCorrection(typed)
            if (correction != null && correction != typed) {
                ic.deleteSurroundingText(typed.length, 0)
                ic.commitText("$correction ", 1)
                undoStack.push("$correction ")
            } else {
                dictManager.learnWord(typed)
                ic.commitText(" ", 1)
                undoStack.push(" ")
            }
            currentWord.clear()
        } else {
            ic.commitText(" ", 1)
            undoStack.push(" ")
        }
        refreshSuggestions()
    }

    private fun commitSuggestion(suggestion: String) {
        val ic = currentInputConnection ?: return
        if (currentWord.isNotEmpty()) {
            ic.deleteSurroundingText(currentWord.length, 0)
            currentWord.clear()
        }
        ic.commitText("$suggestion ", 1)
        dictManager.learnWord(suggestion)
        undoStack.push("$suggestion ")
        refreshSuggestions()
    }

    private fun handleBackspace() {
        val ic = currentInputConnection ?: return
        ic.deleteSurroundingText(1, 0)
        if (currentWord.isNotEmpty()) {
            currentWord.deleteCharAt(currentWord.length - 1)
        }
        refreshSuggestions()
    }

    private fun performUndo() {
        val ic = currentInputConnection ?: return
        if (undoStack.isNotEmpty()) {
            val last = undoStack.pop()
            ic.deleteSurroundingText(last.length, 0)
            currentWord.clear()
            refreshSuggestions()
        }
    }

    private fun flushCurrentWordToHistory() {
        if (currentWord.isNotEmpty()) {
            dictManager.learnWord(currentWord.toString())
            currentWord.clear()
        }
    }

    private fun refreshSuggestions() {
        val (left, center, right) = dictManager.getSuggestions(currentWord.toString())
        suggLeft.text = left
        suggCenter.text = center
        suggRight.text = right
    }

    private fun applySavedHeight() {
        val params = keysContainer.layoutParams
        params.height = dictManager.getKeyboardHeightDp().dpToPx()
        keysContainer.layoutParams = params
    }

    private fun applyTheme(themeIndex: Int) {
        val bgColor = when (themeIndex) {
            1 -> "#000000"
            2 -> "#1B263B"
            3 -> "#E6EAE8"
            else -> "#1E2320"
        }
        val textColor = if (themeIndex == 3) Color.BLACK else Color.WHITE
        rootView.setBackgroundColor(Color.parseColor(bgColor))
        suggLeft.setTextColor(textColor)
        suggCenter.setTextColor(textColor)
        suggRight.setTextColor(textColor)
    }

    private fun createKeyButton(label: String, weight: Float = 1f, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 16f
            isAllCaps = false
            setTextColor(Color.parseColor("#F1F5F3"))
            setBackgroundColor(Color.parseColor("#383E3B"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(3, 3, 3, 3)
            }
            setOnClickListener {
                vibrateKey()
                animateKeyPress(this)
                onClick()
            }
        }
    }

    private fun animateKeyPress(view: View) {
        view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(45).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(45).start()
        }.start()
    }

    private fun vibrateKey() {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(18)
        }
    }

    private fun traverseButtons(view: View, action: (Button) -> Unit) {
        if (view is Button) action(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                traverseButtons(view.getChildAt(i), action)
            }
        }
    }

    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()
}
