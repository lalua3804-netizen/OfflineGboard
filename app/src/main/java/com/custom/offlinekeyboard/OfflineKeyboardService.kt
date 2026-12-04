package com.custom.offlinekeyboard

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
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

    private var keyPopup: PopupWindow? = null
    private var keyPopupText: TextView? = null

    private val currentWord = StringBuilder()
    private val undoStack = ArrayDeque<String>()

    private var isShifted = false
    private var isGujarati = false
    private var isSymbolMode = false
    private var isSymbolPage2 = false

    private data class ThemeColors(
        val bg: Int,
        val keyBg: Int,
        val actionBg: Int,
        val enterBg: Int,
        val text: Int,
        val hintText: Int,
        val popupBg: Int
    )

    private val gujaratiChars = listOf(
        "ક", "ખ", "ગ", "ઘ", "ચ", "છ", "જ", "ઝ", "ટ", "ઠ",
        "ડ", "ઢ", "ણ", "ત", "થ", "દ", "ધ", "ન", "પ", "ફ",
        "બ", "ભ", "મ", "ય", "ર", "લ", "વ", "શ", "ષ", "સ",
        "હ", "ળ", "ા", "િ", "ી", "ુ", "ૂ", "ે", "ૈ", "ો", "ૌ", "ં"
    )

    private val emojiList = listOf(
        "😀", "😂", "🥰", "😎", "🙏", "👍", "❤️", "🔥",
        "🎉", "😭", "🤔", "👌", "🙌", "💯", "✨", "😊",
        "🤣", "😍", "🥳", "🤝", "👏", "💪", "🌟", "🎶",
        "😅", "😇", "😉", "😌", "😋", "😜", "🤩", "🫶"
    )

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            if (!text.isNullOrBlank() && ::dictManager.isInitialized) {
                dictManager.addClipboardItem(text)
            }
        } catch (_: Exception) {
        }
    }

    override fun onCreate() {
        super.onCreate()
        dictManager = OfflineDictionaryManager(this)
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.addPrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        dismissKeyPopup()
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.removePrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        if (!::dictManager.isInitialized) {
            dictManager = OfflineDictionaryManager(this)
        }
        initKeyPopup()
        rootView = buildRootKeyboardView()
        applyThemeAndHeight()
        renderMainKeyboard()
        refreshSuggestions()
        return rootView
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentWord.clear()
        if (::rootView.isInitialized) {
            applyThemeAndHeight()
            renderMainKeyboard()
            refreshSuggestions()
        }
    }

    private fun currentTheme(): ThemeColors {
        return when (dictManager.getThemeIndex()) {
            1 -> ThemeColors(
                bg = Color.parseColor("#000000"),
                keyBg = Color.parseColor("#1C1C1C"),
                actionBg = Color.parseColor("#2A2A2A"),
                enterBg = Color.parseColor("#1A73E8"),
                text = Color.WHITE,
                hintText = Color.parseColor("#888888"),
                popupBg = Color.parseColor("#333333")
            )
            2 -> ThemeColors(
                bg = Color.parseColor("#131C2B"),
                keyBg = Color.parseColor("#223047"),
                actionBg = Color.parseColor("#1B283C"),
                enterBg = Color.parseColor("#2E7D32"),
                text = Color.WHITE,
                hintText = Color.parseColor("#9EB0C9"),
                popupBg = Color.parseColor("#314666")
            )
            3 -> ThemeColors(
                bg = Color.parseColor("#E8ECEA"),
                keyBg = Color.parseColor("#FFFFFF"),
                actionBg = Color.parseColor("#D5DDD9"),
                enterBg = Color.parseColor("#1A73E8"),
                text = Color.parseColor("#1B1F1D"),
                hintText = Color.parseColor("#66706B"),
                popupBg = Color.parseColor("#FFFFFF")
            )
            else -> ThemeColors(
                bg = Color.parseColor("#1B201D"),
                keyBg = Color.parseColor("#313834"),
                actionBg = Color.parseColor("#26352D"),
                enterBg = Color.parseColor("#2C5E46"),
                text = Color.parseColor("#F1F5F3"),
                hintText = Color.parseColor("#9AA69F"),
                popupBg = Color.parseColor("#444E48")
            )
        }
    }
    private fun buildRootKeyboardView(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, 4.dp(), 0, 6.dp())
        }

        // 1. Suggestion Strip + Top Toolbar
        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                44.dp()
            )
            setPadding(6.dp(), 2.dp(), 6.dp(), 2.dp())
        }

        val btnTiles = createStripIcon("⊞") {
            tilesPanel.visibility = if (tilesPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        suggLeft = createSuggestionText(false)
        suggCenter = createSuggestionText(true)
        suggRight = createSuggestionText(false)
        val btnSettings = createStripIcon("⚙") {
            try {
                val intent = Intent(this, KeyboardSettingsActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            } catch (_: Exception) {
            }
        }

        strip.addView(btnTiles)
        strip.addView(suggLeft)
        strip.addView(suggCenter)
        strip.addView(suggRight)
        strip.addView(btnSettings)
        root.addView(strip)

        // 2. Expandable Tiles Panel (Gboard Style)
        tilesPanel = GridLayout(this).apply {
            columnCount = 3
            visibility = View.GONE
            setPadding(8.dp(), 4.dp(), 8.dp(), 6.dp())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val tileItems = listOf(
            "↩ Undo" to { performUndo() },
            "⤢ Resize" to {
                val next = when (dictManager.getKeyboardHeightDp()) {
                    in 180..205 -> 230
                    in 206..250 -> 270
                    in 251..290 -> 305
                    else -> 195
                }
                dictManager.setKeyboardHeightDp(next)
                applyThemeAndHeight()
            },
            "🌐 Lang" to {
                isGujarati = !isGujarati
                isSymbolMode = false
                tilesPanel.visibility = View.GONE
                renderMainKeyboard()
            },
            "🎨 Theme" to {
                val next = (dictManager.getThemeIndex() + 1) % 4
                dictManager.setThemeIndex(next)
                applyThemeAndHeight()
                renderMainKeyboard()
            },
            "📋 Clip" to {
                tilesPanel.visibility = View.GONE
                showClipboardPanel()
            },
            "😀 Emoji" to {
                tilesPanel.visibility = View.GONE
                showEmojiPanel()
            }
        )
        tileItems.forEach { (label, action) ->
            val tv = TextView(this).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = makeKeyDrawable(Color.parseColor("#2E3531"), 16f)
                setPadding(8.dp(), 10.dp(), 8.dp(), 10.dp())
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(4.dp(), 4.dp(), 4.dp(), 4.dp())
                }
                setOnClickListener {
                    vibrateKey()
                    action()
                }
            }
            tilesPanel.addView(tv)
        }
        root.addView(tilesPanel)

        // 3. Keys Container
        keysContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dictManager.getKeyboardHeightDp().dp()
            )
            setPadding(3.dp(), 2.dp(), 3.dp(), 2.dp())
        }
        root.addView(keysContainer)

        return root
    }

    private fun createStripIcon(symbol: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = symbol
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#DCE5E0"))
            layoutParams = LinearLayout.LayoutParams(40.dp(), 36.dp())
            setOnClickListener {
                vibrateKey()
                onClick()
            }
        }
    }

    private fun createSuggestionText(isBold: Boolean): TextView {
        return TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = if (isBold) 16f else 15f
            if (isBold) setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener {
                val chosen = text.toString()
                if (chosen.isNotEmpty()) {
                    vibrateKey()
                    commitSuggestion(chosen)
                }
            }
        }
    }

    private fun renderMainKeyboard() {
        keysContainer.removeAllViews()
        when {
            isSymbolMode -> showSymbolsLayout()
            isGujarati -> showGujaratiLayout()
            else -> showQwertyLayout()
        }
    }

    private fun showQwertyLayout() {
        val wrapper = verticalContainer()
        val row1 = listOf("q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5", "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0")
        val row2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
        val row3 = listOf("z", "x", "c", "v", "b", "n", "m")

        // Row 1 with number hints & long press
        val r1 = horizontalRow()
        row1.forEach { (letter, num) ->
            val display = if (isShifted) letter.uppercase() else letter
            r1.addView(createGboardKey(display, hint = num, showPopup = true, onLongPress = {
                commitCharacter(num)
            }) {
                commitCharacter(display)
                if (isShifted) {
                    isShifted = false
                    renderMainKeyboard()
                }
            })
        }
        wrapper.addView(r1)

        // Row 2
        val r2 = horizontalRow().apply { setPadding(14.dp(), 0, 14.dp(), 0) }
        row2.forEach { letter ->
            val display = if (isShifted) letter.uppercase() else letter
            r2.addView(createGboardKey(display, showPopup = true) {
                commitCharacter(display)
                if (isShifted) {
                    isShifted = false
                    renderMainKeyboard()
                }
            })
        }
        wrapper.addView(r2)

        // Row 3
        val r3 = horizontalRow()
        r3.addView(createGboardKey(if (isShifted) "⬆" else "⇧", weight = 1.45f, isAction = true) {
            isShifted = !isShifted
            renderMainKeyboard()
        })
        row3.forEach { letter ->
            val display = if (isShifted) letter.uppercase() else letter
            r3.addView(createGboardKey(display, showPopup = true) {
                commitCharacter(display)
                if (isShifted) {
                    isShifted = false
                    renderMainKeyboard()
                }
            })
        }
        r3.addView(createGboardKey("⌫", weight = 1.45f, isAction = true, onLongPress = {
            currentInputConnection?.deleteSurroundingText(10, 0)
            currentWord.clear()
            refreshSuggestions()
        }) {
            handleBackspace()
        })
        wrapper.addView(r3)

        // Row 4
        val r4 = horizontalRow()
        r4.addView(createGboardKey("?123", weight = 1.4f, isAction = true) {
            isSymbolMode = true
            isSymbolPage2 = false
            renderMainKeyboard()
        })
        r4.addView(createGboardKey("😀", weight = 1.1f, isAction = true) {
            showEmojiPanel()
        })
        r4.addView(createGboardKey("🌐", weight = 1.1f, isAction = true) {
            isGujarati = true
            renderMainKeyboard()
        })
        r4.addView(createGboardKey("GU • EN", weight = 3.8f) {
            handleSpaceWithAutoCorrect()
        })
        r4.addView(createGboardKey(".", weight = 1.0f, isAction = true) {
            commitCharacter(".")
        })
        r4.addView(createGboardKey("↵", weight = 1.6f, isEnter = true) {
            flushCurrentWordToHistory()
            currentInputConnection?.commitText("\n", 1)
        })
        wrapper.addView(r4)

        keysContainer.addView(wrapper)
    }
    private fun showGujaratiLayout() {
        val wrapper = verticalContainer()
        gujaratiChars.chunked(11).forEach { rowChars ->
            val rowLayout = horizontalRow()
            rowChars.forEach { ch ->
                rowLayout.addView(createGboardKey(ch, showPopup = true) {
                    commitCharacter(ch)
                })
            }
            wrapper.addView(rowLayout)
        }

        val bottomRow = horizontalRow()
        bottomRow.addView(createGboardKey("?૧૨૩", weight = 1.3f, isAction = true) {
            isSymbolMode = true
            renderMainKeyboard()
        })
        bottomRow.addView(createGboardKey("ABC", weight = 1.3f, isAction = true) {
            isGujarati = false
            renderMainKeyboard()
        })
        bottomRow.addView(createGboardKey("ગુજરાતી", weight = 3.8f) {
            handleSpaceWithAutoCorrect()
        })
        bottomRow.addView(createGboardKey("⌫", weight = 1.4f, isAction = true) {
            handleBackspace()
        })
        bottomRow.addView(createGboardKey("↵", weight = 1.5f, isEnter = true) {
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
        val rows = if (isSymbolPage2) page2 else page1
        val wrapper = verticalContainer()

        rows.forEach { row ->
            val rowLayout = horizontalRow()
            row.forEach { label ->
                val isSpecial = label == "=\\<" || label == "?123" || label == "⌫"
                rowLayout.addView(createGboardKey(label, isAction = isSpecial, showPopup = !isSpecial) {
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

        val bottomRow = horizontalRow()
        bottomRow.addView(createGboardKey("ABC", weight = 1.5f, isAction = true) {
            isSymbolMode = false
            renderMainKeyboard()
        })
        bottomRow.addView(createGboardKey(",", weight = 1.0f, isAction = true) { commitCharacter(",") })
        bottomRow.addView(createGboardKey("Space", weight = 4.0f) { handleSpaceWithAutoCorrect() })
        bottomRow.addView(createGboardKey(".", weight = 1.0f, isAction = true) { commitCharacter(".") })
        bottomRow.addView(createGboardKey("↵", weight = 1.5f, isEnter = true) {
            currentInputConnection?.commitText("\n", 1)
        })
        wrapper.addView(bottomRow)
        keysContainer.addView(wrapper)
    }

    private fun showEmojiPanel() {
        keysContainer.removeAllViews()
        val wrapper = verticalContainer()
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val grid = GridLayout(this).apply { columnCount = 8 }
        emojiList.forEach { emoji ->
            val tv = TextView(this).apply {
                text = emoji
                textSize = 24f
                gravity = Gravity.CENTER
                setPadding(6.dp(), 8.dp(), 6.dp(), 8.dp())
                setOnClickListener {
                    vibrateKey()
                    undoStack.push(emoji)
                    currentInputConnection?.commitText(emoji, 1)
                }
            }
            grid.addView(tv)
        }
        scroll.addView(grid)
        wrapper.addView(scroll)

        val backBtn = TextView(this).apply {
            text = "ABC  •  Back to Keyboard"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(currentTheme().text)
            background = makeKeyDrawable(currentTheme().actionBg, 8f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40.dp()).apply {
                setMargins(4.dp(), 4.dp(), 4.dp(), 2.dp())
            }
            setOnClickListener {
                vibrateKey()
                renderMainKeyboard()
            }
        }
        wrapper.addView(backBtn)
        keysContainer.addView(wrapper)
    }

    private fun showClipboardPanel() {
        keysContainer.removeAllViews()
        val wrapper = verticalContainer()
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val theme = currentTheme()

        dictManager.getClipboardHistory().forEach { item ->
            val tv = TextView(this).apply {
                text = item
                textSize = 14f
                setTextColor(theme.text)
                background = makeKeyDrawable(theme.keyBg, 10f)
                setPadding(14.dp(), 12.dp(), 14.dp(), 12.dp())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(4.dp(), 4.dp(), 4.dp(), 4.dp()) }
                setOnClickListener {
                    vibrateKey()
                    undoStack.push(item)
                    currentInputConnection?.commitText(item, 1)
                }
            }
            listLayout.addView(tv)
        }
        scroll.addView(listLayout)
        wrapper.addView(scroll)

        val backBtn = TextView(this).apply {
            text = "ABC  •  Back to Keyboard"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(theme.text)
            background = makeKeyDrawable(theme.actionBg, 8f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40.dp()).apply {
                setMargins(4.dp(), 4.dp(), 4.dp(), 2.dp())
            }
            setOnClickListener {
                vibrateKey()
                renderMainKeyboard()
            }
        }
        wrapper.addView(backBtn)
        keysContainer.addView(wrapper)
    }
    @SuppressLint("ClickableViewAccessibility")
    private fun createGboardKey(
        label: String,
        weight: Float = 1f,
        hint: String? = null,
        isAction: Boolean = false,
        isEnter: Boolean = false,
        showPopup: Boolean = false,
        onLongPress: (() -> Unit)? = null,
        onClick: () -> Unit
    ): View {
        val theme = currentTheme()
        val bgColor = when {
            isEnter -> theme.enterBg
            isAction -> theme.actionBg
            else -> theme.keyBg
        }

        val cell = FrameLayout(this).apply {
            background = if (dictManager.isKeyBordersEnabled() || isAction || isEnter) {
                makeKeyDrawable(bgColor, if (isEnter) 22f else 8f)
            } else {
                makeKeyDrawable(Color.TRANSPARENT, 8f)
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(2.dp(), 4.dp(), 2.dp(), 4.dp())
            }
        }

        val mainText = TextView(this).apply {
            text = label
            textSize = if (label.length > 2) 13f else 19f
            setTextColor(if (isEnter) Color.WHITE else theme.text)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        cell.addView(mainText)

        if (hint != null) {
            val hintView = TextView(this).apply {
                text = hint
                textSize = 9f
                setTextColor(theme.hintText)
                setPadding(0, 2.dp(), 4.dp(), 0)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                )
            }
            cell.addView(hintView)
        }

        cell.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    vibrateKey()
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(35).start()
                    if (showPopup && dictManager.isPopupEnabled()) {
                        showKeyPopup(v, label)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(35).start()
                    dismissKeyPopup()
                }
            }
            false
        }

        cell.setOnClickListener { onClick() }
        if (onLongPress != null) {
            cell.setOnLongClickListener {
                dismissKeyPopup()
                vibrateKey()
                onLongPress()
                true
            }
        }
        return cell
    }

    private fun initKeyPopup() {
        val tv = TextView(this).apply {
            textSize = 28f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        keyPopupText = tv
        keyPopup = PopupWindow(tv, 48.dp(), 58.dp(), false).apply {
            isTouchable = false
            elevation = 12f
        }
    }

    private fun showKeyPopup(anchor: View, label: String) {
        try {
            val popup = keyPopup ?: return
            val tv = keyPopupText ?: return
            val theme = currentTheme()
            tv.text = label
            tv.setTextColor(theme.text)
            tv.background = makeKeyDrawable(theme.popupBg, 12f)

            val loc = IntArray(2)
            anchor.getLocationInWindow(loc)
            val x = loc[0] + (anchor.width - 48.dp()) / 2
            val y = loc[1] - 62.dp()

            if (popup.isShowing) {
                popup.update(x, y, 48.dp(), 58.dp())
            } else {
                popup.showAtLocation(rootView, Gravity.NO_GRAVITY, x, y)
            }
        } catch (_: Exception) {
        }
    }

    private fun dismissKeyPopup() {
        try {
            if (keyPopup?.isShowing == true) {
                keyPopup?.dismiss()
            }
        } catch (_: Exception) {
        }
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

    private fun applyThemeAndHeight() {
        val theme = currentTheme()
        rootView.setBackgroundColor(theme.bg)
        suggLeft.setTextColor(theme.text)
        suggCenter.setTextColor(theme.text)
        suggRight.setTextColor(theme.text)

        val params = keysContainer.layoutParams
        params.height = dictManager.getKeyboardHeightDp().dp()
        keysContainer.layoutParams = params
    }

    private fun verticalContainer(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
    }

    private fun horizontalRow(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
    }

    private fun makeKeyDrawable(color: Int, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * resources.displayMetrics.density
        }
    }

    private fun vibrateKey() {
        if (!dictManager.isVibrateEnabled()) return
        val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(16, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(16)
        }
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()
}
