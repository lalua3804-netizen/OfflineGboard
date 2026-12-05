package com.custom.offlinekeyboard

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.text.BreakIterator
import java.util.ArrayDeque
import kotlin.math.abs

class OfflineKeyboardService : InputMethodService() {

    private lateinit var dictManager: OfflineDictionaryManager
    private lateinit var rootView: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var keysContainer: FrameLayout

    private var keyPopup: PopupWindow? = null
    private var keyPopupText: TextView? = null
    private val dismissPopupRunnable = Runnable { dismissKeyPopup() }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val currentWord = StringBuilder()
    private var previousWord: String = ""
    private val undoStack = ArrayDeque<String>()

    private var lastAutoCorrectedFrom: String? = null
    private var lastAutoCorrectedTo: String? = null

    // Shift state: 0 = off, 1 = single shift, 2 = caps lock (double tap)
    private var shiftState = 0
    private var lastShiftTapTime = 0L

    private var isSymbolMode = false
    private var isSymbolPage2 = false
    private var isNumpadMode = false
    private var isSearchAction = false
    private var activeOverlayPanel: String? = null // "tiles", "emoji", "clipboard", "resize", "lang"
    private var selectedEmojiTab: String = "recent" // "recent", sectionId, or "add_new"

    private data class ThemeColors(
        val bg: Int,
        val keyBg: Int,
        val actionBg: Int,
        val enterBg: Int,
        val text: Int,
        val hintText: Int,
        val popupBg: Int,
        val chipBg: Int
    )

    private val gujaratiChars = listOf(
        "ક", "ખ", "ગ", "ઘ", "ચ", "છ", "જ", "ઝ", "ટ", "ઠ",
        "ડ", "ઢ", "ણ", "ત", "થ", "દ", "ધ", "ન", "પ", "ફ",
        "બ", "ભ", "મ", "ય", "ર", "લ", "વ", "શ", "ષ", "સ",
        "હ", "ળ", "ા", "િ", "ી", "ુ", "ૂ", "ે", "ૈ", "ો", "ૌ", "ં"
    )

    private val emojiList = listOf(
        "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂",
        "🙂", "🙃", "😉", "😊", "😇", "🥰", "😍", "🤩",
        "😘", "😗", "😚", "😙", "😋", "😛", "😜", "🤪",
        "😝", "🤑", "🤗", "🤭", "🤫", "🤔", "🤐", "🤨",
        "😐", "😑", "😶", "😏", "😒", "🙄", "😬", "😌",
        "😔", "😪", "🤤", "😴", "😷", "🤒", "🤕", "🤢",
        "🤮", "🤧", "🥵", "🥶", "🥴", "😵", "🤯", "🤠",
        "🥳", "😎", "🤓", "🧐", "😕", "😟", "🙁", "😮",
        "😯", "😲", "😳", "🥺", "😦", "😧", "😨", "😰",
        "😥", "😢", "😭", "😱", "😖", "😣", "😞", "😓",
        "👍", "👎", "👌", "✌️", "🤞", "🤟", "🤘", "🤙",
        "👏", "🙌", "👐", "🤲", "🤝", "🙏", "💪", "🫶",
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
        "💔", "❣️", "💕", "💞", "💓", "💗", "💖", "💘",
        "🔥", "✨", "🌟", "💫", "🎉", "🎊", "💯", "🎶"
    )

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            if (!text.isNullOrBlank() && ::dictManager.isInitialized) {
                dictManager.addClipboardItem(text)
                if (::topBar.isInitialized) {
                    mainHandler.post { refreshTopBar() }
                }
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
        mainHandler.removeCallbacksAndMessages(null)
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.removePrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::rootView.isInitialized) {
            applyThemeAndHeight()
            renderActiveView()
            refreshTopBar()
        }
    }

    override fun onCreateInputView(): View {
        if (!::dictManager.isInitialized) {
            dictManager = OfflineDictionaryManager(this)
        }
        initKeyPopup()
        rootView = buildRootKeyboardView()
        applyThemeAndHeight()
        renderActiveView()
        refreshTopBar()
        return rootView
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentWord.clear()
        previousWord = ""
        lastAutoCorrectedFrom = null
        lastAutoCorrectedTo = null
        activeOverlayPanel = null
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        isSearchAction = (action == EditorInfo.IME_ACTION_SEARCH)

        if (::rootView.isInitialized) {
            applyThemeAndHeight()
            renderActiveView()
            refreshTopBar()
        }
    }

    private fun isSystemDarkMode(): Boolean {
        val uiMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun currentTheme(): ThemeColors {
        val idx = dictManager.getThemeIndex()
        val effective = if (idx == 0) {
            if (isSystemDarkMode()) 1 else 3
        } else idx

        return when (effective) {
            2 -> ThemeColors(
                bg = Color.parseColor("#000000"),
                keyBg = Color.parseColor("#1D1D1D"),
                actionBg = Color.parseColor("#2B2B2B"),
                enterBg = Color.parseColor("#1A73E8"),
                text = Color.WHITE,
                hintText = Color.parseColor("#888888"),
                popupBg = Color.parseColor("#353535"),
                chipBg = Color.parseColor("#242424")
            )
            3 -> ThemeColors(
                bg = Color.parseColor("#ECEFF1"),
                keyBg = Color.parseColor("#FFFFFF"),
                actionBg = Color.parseColor("#D5DCE0"),
                enterBg = Color.parseColor("#1A73E8"),
                text = Color.parseColor("#111111"),
                hintText = Color.parseColor("#555555"),
                popupBg = Color.parseColor("#FFFFFF"),
                chipBg = Color.parseColor("#DCE2E6")
            )
            else -> ThemeColors(
                bg = Color.parseColor("#1B201D"),
                keyBg = Color.parseColor("#313834"),
                actionBg = Color.parseColor("#26352D"),
                enterBg = Color.parseColor("#2C5E46"),
                text = Color.parseColor("#F1F5F3"),
                hintText = Color.parseColor("#9AA69F"),
                popupBg = Color.parseColor("#444E48"),
                chipBg = Color.parseColor("#28302C")
            )
        }
    }

    private fun getKeyTypeface(): Typeface {
        val level = dictManager.getKeyTextBoldLevel()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val weight = when (level) {
                1 -> 500
                2 -> 600
                3 -> 700
                4 -> 800
                else -> 400
            }
            Typeface.create(Typeface.DEFAULT, weight, false)
        } else {
            if (level >= 2) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }
    private fun buildRootKeyboardView(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, 2.dp(), 0, 4.dp())
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                40.dp()
            )
            setPadding(4.dp(), 2.dp(), 4.dp(), 2.dp())
        }
        root.addView(topBar)

        keysContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dictManager.getKeyboardHeightDp().dp()
            )
            setPadding(2.dp(), 2.dp(), 2.dp(), 2.dp())
        }
        root.addView(keysContainer)

        return root
    }

    private fun refreshTopBar() {
        topBar.removeAllViews()
        val theme = currentTheme()

        topBar.addView(createTopIcon(if (activeOverlayPanel == "tiles") "✕" else "⊞", theme.text) {
            activeOverlayPanel = if (activeOverlayPanel == "tiles") null else "tiles"
            renderActiveView()
            refreshTopBar()
        })

        val typed = currentWord.toString()
        val pendingClip = dictManager.getPendingClipboard()
        val nextWords = if (typed.isEmpty() && previousWord.isNotEmpty()) {
            dictManager.getNextWordSuggestions(previousWord, dictManager.getLanguageMode())
        } else emptyList()

        when {
            typed.isNotEmpty() -> {
                val suggestions = dictManager.getSuggestions(typed, dictManager.getLanguageMode())
                val scroll = HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                suggestions.forEachIndexed { idx, word ->
                    val tv = TextView(this).apply {
                        text = word
                        textSize = if (idx == 0) 15.5f else 14.5f
                        if (idx == 0) setTypeface(null, Typeface.BOLD)
                        setTextColor(theme.text)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        setPadding(14.dp(), 0, 14.dp(), 0)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setOnClickListener {
                            vibrateKey()
                            commitSuggestion(word)
                        }
                    }
                    row.addView(tv)
                }
                scroll.addView(row)
                topBar.addView(scroll)
            }
            !pendingClip.isNullOrBlank() -> {
                val preview = if (pendingClip.length > 26) pendingClip.take(26) + "…" else pendingClip
                val clipChip = TextView(this).apply {
                    text = "📋 $preview"
                    textSize = 13.5f
                    setTextColor(theme.text)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    background = makeKeyDrawable(theme.chipBg, 14f)
                    setPadding(12.dp(), 4.dp(), 12.dp(), 4.dp())
                    layoutParams = LinearLayout.LayoutParams(0, 32.dp(), 1f).apply {
                        setMargins(6.dp(), 0, 6.dp(), 0)
                    }
                    setOnClickListener {
                        vibrateKey()
                        currentInputConnection?.commitText(pendingClip, 1)
                        undoStack.push(pendingClip)
                        dictManager.consumePendingClipboard()
                        refreshTopBar()
                    }
                }
                topBar.addView(clipChip)
            }
            nextWords.isNotEmpty() -> {
                nextWords.forEachIndexed { idx, word ->
                    val tv = TextView(this).apply {
                        text = word
                        textSize = if (idx == 0) 15.5f else 14.5f
                        if (idx == 0) setTypeface(null, Typeface.BOLD)
                        setTextColor(theme.text)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                        setOnClickListener {
                            vibrateKey()
                            commitSuggestion(word)
                        }
                    }
                    topBar.addView(tv)
                }
            }
            else -> {
                topBar.addView(createTopIcon("😀", theme.text, 1f) {
                    activeOverlayPanel = if (activeOverlayPanel == "emoji") null else "emoji"
                    selectedEmojiTab = "recent"
                    renderActiveView()
                    refreshTopBar()
                })
                topBar.addView(createTopIcon("📋", theme.text, 1f) {
                    activeOverlayPanel = if (activeOverlayPanel == "clipboard") null else "clipboard"
                    renderActiveView()
                    refreshTopBar()
                })
                topBar.addView(createTopIcon("↩", theme.text, 1f) {
                    performUndo()
                })
                topBar.addView(createTopIcon("⤢", theme.text, 1f) {
                    activeOverlayPanel = if (activeOverlayPanel == "resize") null else "resize"
                    renderActiveView()
                    refreshTopBar()
                })
            }
        }

        topBar.addView(createTopIcon("⚙", theme.text) {
            try {
                val intent = Intent(this, KeyboardSettingsActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            } catch (_: Exception) {
            }
        })
    }

    private fun createTopIcon(symbol: String, color: Int, weight: Float = 0f, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = symbol
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(color)
            layoutParams = if (weight > 0f) {
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
            } else {
                LinearLayout.LayoutParams(38.dp(), ViewGroup.LayoutParams.MATCH_PARENT)
            }
            setOnClickListener {
                vibrateKey()
                onClick()
            }
        }
    }

    private fun renderActiveView() {
        keysContainer.removeAllViews()
        when (activeOverlayPanel) {
            "tiles" -> showTilesInsidePanel()
            "emoji" -> showEmojiPanel()
            "clipboard" -> showClipboardPanel()
            "resize" -> showResizePanel()
            "lang" -> showLanguagePickerPanel()
            else -> {
                when {
                    isNumpadMode -> showNumpadLayout()
                    isSymbolMode -> showSymbolsLayout()
                    dictManager.getLanguageMode() == OfflineDictionaryManager.LANG_GU -> showGujaratiLayout()
                    else -> showQwertyLayout()
                }
            }
        }
    }
    private fun showQwertyLayout() {
        val wrapper = verticalContainer()
        val row1 = listOf("q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5", "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0")
        val row2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
        val row3 = listOf("z", "x", "c", "v", "b", "n", "m")
        val upper = shiftState > 0

        val r1 = horizontalRow()
        row1.forEach { (letter, num) ->
            val display = if (upper) letter.uppercase() else letter
            r1.addView(createGboardKey(display, hint = num, showPopup = true, onLongPress = {
                commitCharacter(num)
            }) {
                commitLetter(display)
            })
        }
        wrapper.addView(r1)

        val r2 = horizontalRow().apply { setPadding(14.dp(), 0, 14.dp(), 0) }
        row2.forEach { letter ->
            val display = if (upper) letter.uppercase() else letter
            r2.addView(createGboardKey(display, showPopup = true) {
                commitLetter(display)
            })
        }
        wrapper.addView(r2)

        val r3 = horizontalRow()
        val shiftIcon = when (shiftState) {
            2 -> "⇪"
            1 -> "⬆"
            else -> "⇧"
        }
        r3.addView(createGboardKey(shiftIcon, weight = 1.45f, isAction = true) {
            val now = System.currentTimeMillis()
            if (now - lastShiftTapTime < 350 && shiftState == 1) {
                shiftState = 2
            } else {
                shiftState = if (shiftState == 0) 1 else 0
            }
            lastShiftTapTime = now
            renderActiveView()
        })
        row3.forEach { letter ->
            val display = if (upper) letter.uppercase() else letter
            r3.addView(createGboardKey(display, showPopup = true) {
                commitLetter(display)
            })
        }
        r3.addView(createBackspaceKey(1.45f))
        wrapper.addView(r3)

        val r4 = horizontalRow()
        r4.addView(createGboardKey("?123", weight = 1.35f, isAction = true) {
            isSymbolMode = true
            isSymbolPage2 = false
            isNumpadMode = false
            renderActiveView()
        })
        r4.addView(createGboardKey(",", weight = 1.05f, hint = "☺", isAction = true, onLongPress = {
            activeOverlayPanel = "emoji"
            selectedEmojiTab = "recent"
            renderActiveView()
            refreshTopBar()
        }) {
            commitCharacter(",")
        })
        r4.addView(createGboardKey("🌐", weight = 1.05f, isAction = true) {
            cycleLanguage()
        })
        r4.addView(createSpacebarKey(3.9f))
        r4.addView(createGboardKey(".", weight = 1.0f, isAction = true) {
            commitCharacter(".")
        })
        r4.addView(createEnterOrSearchKey(1.65f))
        wrapper.addView(r4)

        keysContainer.addView(wrapper)
    }

    private fun commitLetter(display: String) {
        commitCharacter(display)
        if (shiftState == 1) {
            shiftState = 0
            renderActiveView()
        }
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
            isSymbolPage2 = false
            isNumpadMode = false
            renderActiveView()
        })
        bottomRow.addView(createGboardKey(",", weight = 1.0f, hint = "☺", isAction = true, onLongPress = {
            activeOverlayPanel = "emoji"
            selectedEmojiTab = "recent"
            renderActiveView()
            refreshTopBar()
        }) {
            commitCharacter(",")
        })
        bottomRow.addView(createGboardKey("🌐", weight = 1.0f, isAction = true) {
            cycleLanguage()
        })
        bottomRow.addView(createSpacebarKey(3.5f))
        bottomRow.addView(createBackspaceKey(1.3f))
        bottomRow.addView(createEnterOrSearchKey(1.4f))
        wrapper.addView(bottomRow)
        keysContainer.addView(wrapper)
    }

    private fun showSymbolsLayout() {
        val page1 = listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("@", "#", "₹", "_", "&", "-", "+", "(", ")", "/"),
            listOf("=\\<", "*", "\"", "'", ":", ";", "!", "?")
        )
        val page2 = listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ"),
            listOf("€", "¥", "$", "¢", "^", "°", "=", "{", "}", "\\"),
            listOf("?123", "%", "©", "®", "™", "✓", "[", "]")
        )
        val rows = if (isSymbolPage2) page2 else page1
        val wrapper = verticalContainer()

        rows.forEachIndexed { rowIdx, row ->
            val rowLayout = horizontalRow()
            row.forEach { label ->
                val isSpecial = label == "=\\<" || label == "?123"
                val w = if (isSpecial) 1.4f else 1f
                rowLayout.addView(createGboardKey(label, weight = w, isAction = isSpecial, showPopup = !isSpecial) {
                    if (isSpecial) {
                        isSymbolPage2 = !isSymbolPage2
                        renderActiveView()
                    } else {
                        commitCharacter(label)
                    }
                })
            }
            if (rowIdx == 2) {
                rowLayout.addView(createBackspaceKey(1.4f))
            }
            wrapper.addView(rowLayout)
        }

        val bottomRow = horizontalRow()
        bottomRow.addView(createGboardKey("ABC", weight = 1.3f, isAction = true) {
            isSymbolMode = false
            isNumpadMode = false
            renderActiveView()
        })
        if (isSymbolPage2) {
            bottomRow.addView(createGboardKey("<", weight = 0.9f, isAction = true, showPopup = true) { commitCharacter("<") })
            bottomRow.addView(createGboardKey("1234", weight = 1.1f, isAction = true) {
                isNumpadMode = true
                renderActiveView()
            })
            bottomRow.addView(createSpacebarKey(3.2f))
            bottomRow.addView(createGboardKey(">", weight = 0.9f, isAction = true, showPopup = true) { commitCharacter(">") })
        } else {
            bottomRow.addView(createGboardKey(",", weight = 0.9f, isAction = true) { commitCharacter(",") })
            bottomRow.addView(createGboardKey("1234", weight = 1.1f, isAction = true) {
                isNumpadMode = true
                renderActiveView()
            })
            bottomRow.addView(createSpacebarKey(3.2f))
            bottomRow.addView(createGboardKey(".", weight = 0.9f, isAction = true) { commitCharacter(".") })
        }
        bottomRow.addView(createEnterOrSearchKey(1.5f))
        wrapper.addView(bottomRow)
        keysContainer.addView(wrapper)
    }
    private fun showNumpadLayout() {
        val wrapper = verticalContainer()

        val r1 = horizontalRow()
        r1.addView(createGboardKey("+", weight = 1f, isAction = true, showPopup = true) { commitCharacter("+") })
        r1.addView(createGboardKey("1", weight = 1.3f, showPopup = true) { commitCharacter("1") })
        r1.addView(createGboardKey("2", weight = 1.3f, showPopup = true) { commitCharacter("2") })
        r1.addView(createGboardKey("3", weight = 1.3f, showPopup = true) { commitCharacter("3") })
        r1.addView(createGboardKey("%", weight = 1f, isAction = true, showPopup = true) { commitCharacter("%") })
        wrapper.addView(r1)

        val r2 = horizontalRow()
        r2.addView(createGboardKey("-", weight = 1f, isAction = true, showPopup = true) { commitCharacter("-") })
        r2.addView(createGboardKey("4", weight = 1.3f, showPopup = true) { commitCharacter("4") })
        r2.addView(createGboardKey("5", weight = 1.3f, showPopup = true) { commitCharacter("5") })
        r2.addView(createGboardKey("6", weight = 1.3f, showPopup = true) { commitCharacter("6") })
        r2.addView(createGboardKey("␣", weight = 1f, isAction = true) { handleSpaceWithAutoCorrect() })
        wrapper.addView(r2)

        val r3 = horizontalRow()
        r3.addView(createGboardKey("*", weight = 1f, isAction = true, showPopup = true) { commitCharacter("*") })
        r3.addView(createGboardKey("7", weight = 1.3f, showPopup = true) { commitCharacter("7") })
        r3.addView(createGboardKey("8", weight = 1.3f, showPopup = true) { commitCharacter("8") })
        r3.addView(createGboardKey("9", weight = 1.3f, showPopup = true) { commitCharacter("9") })
        r3.addView(createBackspaceKey(1f))
        wrapper.addView(r3)

        val r4 = horizontalRow()
        r4.addView(createGboardKey("ABC", weight = 1f, isAction = true) {
            isNumpadMode = false
            isSymbolMode = false
            renderActiveView()
        })
        r4.addView(createGboardKey(",", weight = 1f, isAction = true, showPopup = true) { commitCharacter(",") })
        r4.addView(createGboardKey("0", weight = 1.3f, showPopup = true) { commitCharacter("0") })
        r4.addView(createGboardKey(".", weight = 1f, isAction = true, showPopup = true) { commitCharacter(".") })
        r4.addView(createGboardKey("/", weight = 0.7f, isAction = true, showPopup = true) { commitCharacter("/") })
        r4.addView(createEnterOrSearchKey(1.2f))
        wrapper.addView(r4)

        keysContainer.addView(wrapper)
    }

    private fun showTilesInsidePanel() {
        val theme = currentTheme()
        val wrapper = verticalContainer().apply { setPadding(8.dp(), 8.dp(), 8.dp(), 4.dp()) }
        val grid = GridLayout(this).apply {
            columnCount = 2
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val themeNames = listOf("Auto", "Dark", "AMOLED", "Light")
        val currentThemeName = themeNames.getOrElse(dictManager.getThemeIndex()) { "Auto" }

        val items = listOf(
            "↩  Undo" to {
                performUndo()
                activeOverlayPanel = null
                renderActiveView()
                refreshTopBar()
            },
            "⤢  Resize & Popup" to {
                activeOverlayPanel = "resize"
                renderActiveView()
                refreshTopBar()
            },
            "🌐  Language" to {
                activeOverlayPanel = "lang"
                renderActiveView()
                refreshTopBar()
            },
            "🎨  Theme ($currentThemeName)" to {
                val next = (dictManager.getThemeIndex() + 1) % 4
                dictManager.setThemeIndex(next)
                applyThemeAndHeight()
                renderActiveView()
                refreshTopBar()
            },
            "📋  Clipboard" to {
                activeOverlayPanel = "clipboard"
                renderActiveView()
                refreshTopBar()
            },
            "😀  Emoji" to {
                activeOverlayPanel = "emoji"
                selectedEmojiTab = "recent"
                renderActiveView()
                refreshTopBar()
            }
        )
        items.forEach { (label, action) ->
            val tv = TextView(this).apply {
                text = label
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(theme.text)
                background = makeKeyDrawable(theme.keyBg, 14f)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(5.dp(), 5.dp(), 5.dp(), 5.dp())
                }
                setOnClickListener {
                    vibrateKey()
                    action()
                }
            }
            grid.addView(tv)
        }
        wrapper.addView(grid)
        keysContainer.addView(wrapper)
    }

    private fun showResizePanel() {
        val theme = currentTheme()
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(16.dp(), 6.dp(), 16.dp(), 8.dp())
        }

        val hLabel = TextView(this).apply {
            text = "Height: ${dictManager.getKeyboardHeightDp()} dp"
            textSize = 13f
            setTextColor(theme.text)
        }
        val hSeek = SeekBar(this).apply {
            max = 140
            progress = dictManager.getKeyboardHeightDp() - 170
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    val dp = 170 + p
                    dictManager.setKeyboardHeightDp(dp)
                    hLabel.text = "Height: $dp dp"
                    applyThemeAndHeight()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        val sLabel = TextView(this).apply {
            text = "Text Size: ${dictManager.getKeyTextSizeSp()} sp"
            textSize = 13f
            setTextColor(theme.text)
            setPadding(0, 6.dp(), 0, 0)
        }
        val sSeek = SeekBar(this).apply {
            max = 12
            progress = dictManager.getKeyTextSizeSp() - 14
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    val sp = 14 + p
                    dictManager.setKeyTextSizeSp(sp)
                    sLabel.text = "Text Size: $sp sp"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        val boldNames = listOf("Normal", "Medium", "Semi-Bold", "Bold", "Extra Bold")
        val bLabel = TextView(this).apply {
            text = "Boldness: ${boldNames.getOrElse(dictManager.getKeyTextBoldLevel()) { "Normal" }}"
            textSize = 13f
            setTextColor(theme.text)
            setPadding(0, 6.dp(), 0, 0)
        }
        val bSeek = SeekBar(this).apply {
            max = 4
            progress = dictManager.getKeyTextBoldLevel()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    dictManager.setKeyTextBoldLevel(p)
                    bLabel.text = "Boldness: ${boldNames[p]}"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        val pLabel = TextView(this).apply {
            text = "Popup Time: ${dictManager.getPopupDurationMs()} ms"
            textSize = 13f
            setTextColor(theme.text)
            setPadding(0, 6.dp(), 0, 0)
        }
        val pSeek = SeekBar(this).apply {
            max = 300
            progress = dictManager.getPopupDurationMs()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    dictManager.setPopupDurationMs(p)
                    pLabel.text = "Popup Time: $p ms"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        val doneBtn = TextView(this).apply {
            text = "✓  Done"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = makeKeyDrawable(theme.enterBg, 14f)
            layoutParams = LinearLayout.LayoutParams(120.dp(), 34.dp()).apply { topMargin = 8.dp() }
            setOnClickListener {
                vibrateKey()
                activeOverlayPanel = null
                renderActiveView()
                refreshTopBar()
            }
        }

        wrapper.addView(hLabel)
        wrapper.addView(hSeek)
        wrapper.addView(sLabel)
        wrapper.addView(sSeek)
        wrapper.addView(bLabel)
        wrapper.addView(bSeek)
        wrapper.addView(pLabel)
        wrapper.addView(pSeek)
        wrapper.addView(doneBtn)
        scroll.addView(wrapper)
        keysContainer.addView(scroll)
    }

    private fun showLanguagePickerPanel() {
        val theme = currentTheme()
        val wrapper = verticalContainer().apply {
            gravity = Gravity.CENTER
            setPadding(16.dp(), 10.dp(), 16.dp(), 10.dp())
        }
        val langs = listOf(
            OfflineDictionaryManager.LANG_EN to "English",
            OfflineDictionaryManager.LANG_EN_TO_GU to "English ➜ ગુજરાતી",
            OfflineDictionaryManager.LANG_GU to "ગુજરાતી"
        )
        langs.forEach { (mode, title) ->
            val selected = dictManager.getLanguageMode() == mode
            val tv = TextView(this).apply {
                text = if (selected) "✓  $title" else title
                textSize = 15.5f
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.WHITE else theme.text)
                background = makeKeyDrawable(if (selected) theme.enterBg else theme.keyBg, 14f)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 44.dp()).apply {
                    setMargins(0, 5.dp(), 0, 5.dp())
                }
                setOnClickListener {
                    vibrateKey()
                    dictManager.setLanguageMode(mode)
                    isSymbolMode = false
                    isNumpadMode = false
                    activeOverlayPanel = null
                    renderActiveView()
                    refreshTopBar()
                }
            }
            wrapper.addView(tv)
        }
        keysContainer.addView(wrapper)
    }
    private fun showEmojiPanel() {
        val theme = currentTheme()
        val wrapper = verticalContainer()

        // Top Horizontal Bar: 🕒 (Recent) -> Saved Sections (1st, 2nd...) -> '+' Icon
        val tabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 34.dp())
        }
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4.dp(), 2.dp(), 4.dp(), 2.dp())
        }

        val sections = dictManager.getEmojiSections()
        tabRow.addView(createEmojiTab("🕒", selectedEmojiTab == "recent", onLongPress = null) {
            selectedEmojiTab = "recent"
            showEmojiPanel()
        })
        sections.forEach { sec ->
            val tabIcon = sec.emojis.firstOrNull() ?: sec.title
            tabRow.addView(createEmojiTab(tabIcon, selectedEmojiTab == sec.id, onLongPress = {
                dictManager.deleteEmojiSection(sec.id)
                if (selectedEmojiTab == sec.id) selectedEmojiTab = "recent"
                Toast.makeText(this, "Deleted ${sec.title}", Toast.LENGTH_SHORT).show()
                showEmojiPanel()
            }) {
                selectedEmojiTab = sec.id
                showEmojiPanel()
            })
        }
        tabRow.addView(createEmojiTab("+", selectedEmojiTab == "add_new", onLongPress = null) {
            selectedEmojiTab = "add_new"
            showEmojiPanel()
        })
        tabScroll.addView(tabRow)
        wrapper.addView(tabScroll)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4.dp(), 2.dp(), 4.dp(), 4.dp())
        }

        when (selectedEmojiTab) {
            "add_new" -> {
                val infoTv = TextView(this).apply {
                    text = "New Emoji Section #${sections.size + 1}\nCopy emojis first, then tap below to save:"
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(theme.text)
                    setPadding(8.dp(), 14.dp(), 8.dp(), 10.dp())
                }
                val saveBtn = TextView(this).apply {
                    text = "📋  Paste & Save Section ${sections.size + 1}"
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    background = makeKeyDrawable(theme.enterBg, 12f)
                    setPadding(12.dp(), 12.dp(), 12.dp(), 12.dp())
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(12.dp(), 6.dp(), 12.dp(), 6.dp())
                    }
                    setOnClickListener {
                        vibrateKey()
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(this@OfflineKeyboardService)?.toString().orEmpty()
                        val extracted = splitGraphemes(clipText).filter { it.isNotBlank() }
                        if (extracted.isNotEmpty()) {
                            val sec = dictManager.createEmojiSection("Section ${sections.size + 1}", extracted)
                            selectedEmojiTab = sec.id
                            showEmojiPanel()
                        } else {
                            Toast.makeText(this@OfflineKeyboardService, "Copy emojis first!", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                content.addView(infoTv)
                content.addView(saveBtn)
            }
            "recent" -> {
                val recent = dictManager.getRecentEmojis()
                if (recent.isNotEmpty()) {
                    content.addView(emojiHeader("Recent (${recent.size}/30)", theme))
                    content.addView(buildEmojiGrid(recent))
                }
                sections.forEach { sec ->
                    if (sec.emojis.isNotEmpty()) {
                        content.addView(emojiHeader(sec.title, theme))
                        content.addView(buildEmojiGrid(sec.emojis))
                    }
                }
                content.addView(emojiHeader("All Emojis", theme))
                content.addView(buildEmojiGrid(emojiList))
            }
            else -> {
                val activeSec = sections.firstOrNull { it.id == selectedEmojiTab }
                if (activeSec != null) {
                    content.addView(emojiHeader("${activeSec.title} (Long-press tab to delete)", theme))
                    content.addView(buildEmojiGrid(activeSec.emojis))
                }
            }
        }

        scroll.addView(content)
        wrapper.addView(scroll)

        val bottomBar = horizontalRow().apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 36.dp())
        }
        bottomBar.addView(createGboardKey("ABC", weight = 2f, isAction = true) {
            activeOverlayPanel = null
            renderActiveView()
            refreshTopBar()
        })
        bottomBar.addView(createBackspaceKey(1.2f))
        wrapper.addView(bottomBar)
        keysContainer.addView(wrapper)
    }

    private fun createEmojiTab(label: String, selected: Boolean, onLongPress: (() -> Unit)?, onClick: () -> Unit): TextView {
        val theme = currentTheme()
        return TextView(this).apply {
            text = label
            textSize = 14.5f
            gravity = Gravity.CENTER
            setTextColor(if (selected) Color.WHITE else theme.text)
            background = makeKeyDrawable(if (selected) theme.enterBg else theme.keyBg, 10f)
            setPadding(12.dp(), 2.dp(), 12.dp(), 2.dp())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 28.dp()).apply {
                setMargins(3.dp(), 0, 3.dp(), 0)
            }
            setOnClickListener {
                vibrateKey()
                onClick()
            }
            if (onLongPress != null) {
                setOnLongClickListener {
                    vibrateKey()
                    onLongPress()
                    true
                }
            }
        }
    }

    private fun emojiHeader(title: String, theme: ThemeColors): TextView {
        return TextView(this).apply {
            text = title
            textSize = 11.5f
            setTextColor(theme.hintText)
            setPadding(6.dp(), 6.dp(), 6.dp(), 2.dp())
        }
    }

    private fun buildEmojiGrid(list: List<String>): GridLayout {
        val grid = GridLayout(this).apply { columnCount = 8 }
        list.forEach { emoji ->
            val tv = TextView(this).apply {
                text = emoji
                textSize = 22f
                gravity = Gravity.CENTER
                setPadding(5.dp(), 6.dp(), 5.dp(), 6.dp())
                setOnClickListener {
                    vibrateKey()
                    dictManager.addRecentEmoji(emoji)
                    undoStack.push(emoji)
                    currentInputConnection?.commitText(emoji, 1)
                }
            }
            grid.addView(tv)
        }
        return grid
    }

    private fun showClipboardPanel() {
        val theme = currentTheme()
        val wrapper = verticalContainer()
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val items = dictManager.getClipboardItems()

        if (items.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Clipboard is empty"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(theme.hintText)
                setPadding(0, 40.dp(), 0, 0)
            }
            listLayout.addView(emptyTv)
        } else {
            items.forEach { item ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = makeKeyDrawable(theme.keyBg, 10f)
                    setPadding(10.dp(), 8.dp(), 6.dp(), 8.dp())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(4.dp(), 4.dp(), 4.dp(), 4.dp()) }
                }
                val textTv = TextView(this).apply {
                    text = item.text
                    textSize = 14f
                    maxLines = 2
                    setTextColor(theme.text)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        vibrateKey()
                        undoStack.push(item.text)
                        currentInputConnection?.commitText(item.text, 1)
                    }
                }
                val pinBtn = TextView(this).apply {
                    text = if (item.pinned) "📌" else "📍"
                    textSize = 16f
                    setPadding(8.dp(), 4.dp(), 8.dp(), 4.dp())
                    setOnClickListener {
                        vibrateKey()
                        dictManager.togglePinClipboard(item.text)
                        showClipboardPanel()
                    }
                }
                val delBtn = TextView(this).apply {
                    text = "🗑"
                    textSize = 16f
                    setPadding(8.dp(), 4.dp(), 8.dp(), 4.dp())
                    setOnClickListener {
                        vibrateKey()
                        dictManager.deleteClipboardItem(item.text)
                        showClipboardPanel()
                    }
                }
                row.addView(textTv)
                row.addView(pinBtn)
                row.addView(delBtn)
                listLayout.addView(row)
            }
        }
        scroll.addView(listLayout)
        wrapper.addView(scroll)

        val backBtn = TextView(this).apply {
            text = "ABC  •  Back"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(theme.text)
            background = makeKeyDrawable(theme.actionBg, 8f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 36.dp()).apply {
                setMargins(4.dp(), 4.dp(), 4.dp(), 2.dp())
            }
            setOnClickListener {
                vibrateKey()
                activeOverlayPanel = null
                renderActiveView()
                refreshTopBar()
            }
        }
        wrapper.addView(backBtn)
        keysContainer.addView(wrapper)
    }
    @SuppressLint("ClickableViewAccessibility")
    private fun createSpacebarKey(weight: Float): View {
        val theme = currentTheme()
        val label = when (dictManager.getLanguageMode()) {
            OfflineDictionaryManager.LANG_EN_TO_GU -> "EN ➜ ગુજ"
            OfflineDictionaryManager.LANG_GU -> "ગુજરાતી"
            else -> "English"
        }

        val cell = FrameLayout(this).apply {
            background = makeKeyDrawable(theme.keyBg, 7f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(2.dp(), 4.dp(), 2.dp(), 4.dp())
            }
        }
        val tv = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(theme.hintText)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        cell.addView(tv)

        var downX = 0f
        var lastMoveX = 0f
        var swiping = false
        var longPressed = false
        val stepPx = 18.dp().toFloat()

        val longPressRunnable = Runnable {
            if (!swiping) {
                longPressed = true
                vibrateKey()
                activeOverlayPanel = "lang"
                renderActiveView()
                refreshTopBar()
            }
        }

        cell.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    lastMoveX = event.rawX
                    swiping = false
                    longPressed = false
                    mainHandler.postDelayed(longPressRunnable, 420)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val totalDx = event.rawX - downX
                    if (!swiping && abs(totalDx) > stepPx) {
                        swiping = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (swiping) {
                        val delta = event.rawX - lastMoveX
                        if (abs(delta) >= stepPx) {
                            val steps = (delta / stepPx).toInt()
                            moveCursorBy(steps)
                            lastMoveX += steps * stepPx
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (!swiping && !longPressed && event.action == MotionEvent.ACTION_UP) {
                        vibrateKey()
                        handleSpaceWithAutoCorrect()
                    }
                    true
                }
                else -> false
            }
        }
        return cell
    }

    // Gboard-style smooth cursor slide using setSelection() (cursor '|' never disappears)
    private fun moveCursorBy(delta: Int) {
        val ic = currentInputConnection ?: return
        try {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
            if (extracted != null && extracted.text != null) {
                val len = extracted.text.length
                val currentPos = extracted.selectionEnd.coerceIn(0, len)
                val newPos = (currentPos + delta).coerceIn(0, len)
                if (newPos != currentPos) {
                    ic.setSelection(newPos, newPos)
                    currentWord.clear()
                }
            }
        } catch (_: Exception) {
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBackspaceKey(weight: Float): View {
        val theme = currentTheme()
        val cell = FrameLayout(this).apply {
            background = makeKeyDrawable(theme.actionBg, 7f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(2.dp(), 4.dp(), 2.dp(), 4.dp())
            }
        }
        val tv = TextView(this).apply {
            text = "⌫"
            textSize = 18f
            setTextColor(theme.text)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        cell.addView(tv)

        val repeatRunnable = object : Runnable {
            override fun run() {
                handleBackspace()
                mainHandler.postDelayed(this, 70)
            }
        }

        cell.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    vibrateKey()
                    handleBackspace()
                    mainHandler.postDelayed(repeatRunnable, 360)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(repeatRunnable)
                    true
                }
                else -> false
            }
        }
        return cell
    }

    private fun createEnterOrSearchKey(weight: Float): View {
        val label = if (isSearchAction) "🔍" else "↵"
        return createGboardKey(label, weight = weight, isEnter = true) {
            flushCurrentWordToHistory()
            val ic = currentInputConnection ?: return@createGboardKey
            if (isSearchAction) {
                ic.performEditorAction(EditorInfo.IME_ACTION_SEARCH)
            } else {
                ic.commitText("\n", 1)
            }
        }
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
                makeKeyDrawable(bgColor, if (isEnter) 20f else 6f)
            } else {
                makeKeyDrawable(Color.TRANSPARENT, 6f)
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(2.dp(), 4.dp(), 2.dp(), 4.dp())
            }
        }

        val baseSp = dictManager.getKeyTextSizeSp().toFloat()
        val mainText = TextView(this).apply {
            text = label
            textSize = if (label.length > 2) (baseSp - 5f).coerceAtLeast(11f) else baseSp
            typeface = getKeyTypeface()
            setTextColor(if (isEnter) Color.WHITE else theme.text)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        cell.addView(mainText)

        if (hint != null) {
            val hintView = TextView(this).apply {
                text = hint
                textSize = 9f
                setTextColor(theme.hintText)
                setPadding(0, 1.dp(), 3.dp(), 0)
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
                    if (showPopup && dictManager.isPopupEnabled()) {
                        mainHandler.removeCallbacks(dismissPopupRunnable)
                        showKeyPopup(v, label)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val delay = dictManager.getPopupDurationMs().toLong()
                    if (delay <= 0L) {
                        dismissKeyPopup()
                    } else {
                        mainHandler.removeCallbacks(dismissPopupRunnable)
                        mainHandler.postDelayed(dismissPopupRunnable, delay)
                    }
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
            textSize = 26f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
        }
        keyPopupText = tv
        keyPopup = PopupWindow(tv, 44.dp(), 54.dp(), false).apply {
            isTouchable = false
            elevation = 10f
            animationStyle = 0
        }
    }

    private fun showKeyPopup(anchor: View, label: String) {
        try {
            val popup = keyPopup ?: return
            val tv = keyPopupText ?: return
            val theme = currentTheme()
            tv.text = label
            tv.setTextColor(theme.text)
            tv.background = makeKeyDrawable(theme.popupBg, 10f)

            val loc = IntArray(2)
            anchor.getLocationInWindow(loc)
            val x = loc[0] + (anchor.width - 44.dp()) / 2
            val y = loc[1] - 58.dp()

            if (popup.isShowing) {
                popup.update(x, y, 44.dp(), 54.dp())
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

    private fun cycleLanguage() {
        val next = (dictManager.getLanguageMode() + 1) % 3
        dictManager.setLanguageMode(next)
        isSymbolMode = false
        isNumpadMode = false
        renderActiveView()
        refreshTopBar()
    }

    private fun commitCharacter(ch: String) {
        val ic = currentInputConnection ?: return
        lastAutoCorrectedFrom = null
        lastAutoCorrectedTo = null
        ic.commitText(ch, 1)
        undoStack.push(ch)
        if (ch.length == 1 && (ch[0].isLetter() || ch[0] in '\u0A80'..'\u0AFF')) {
            currentWord.append(ch)
        } else {
            flushCurrentWordToHistory()
        }
        refreshTopBar()
    }

    private fun handleSpaceWithAutoCorrect() {
        val ic = currentInputConnection ?: return
        val typed = currentWord.toString()
        if (typed.isNotEmpty()) {
            val correction = dictManager.getAutoCorrection(typed, dictManager.getLanguageMode())
            if (correction != null && correction != typed) {
                ic.deleteSurroundingText(typed.length, 0)
                ic.commitText("$correction ", 1)
                undoStack.push("$correction ")
                lastAutoCorrectedFrom = typed
                lastAutoCorrectedTo = correction
                previousWord = correction
            } else {
                dictManager.learnWord(typed)
                ic.commitText(" ", 1)
                undoStack.push(" ")
                lastAutoCorrectedFrom = null
                lastAutoCorrectedTo = null
                previousWord = typed
            }
            currentWord.clear()
        } else {
            ic.commitText(" ", 1)
            undoStack.push(" ")
        }
        refreshTopBar()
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
        previousWord = suggestion
        refreshTopBar()
    }

    private fun handleBackspace() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            currentWord.clear()
            refreshTopBar()
            return
        }

        if (lastAutoCorrectedFrom != null) {
            dictManager.markAutoCorrectRejected(lastAutoCorrectedFrom!!)
            lastAutoCorrectedFrom = null
            lastAutoCorrectedTo = null
        }

        val before = ic.getTextBeforeCursor(12, 0)?.toString().orEmpty()
        val deleteLen = if (before.isNotEmpty()) {
            val bi = BreakIterator.getCharacterInstance()
            bi.setText(before)
            val end = bi.last()
            val prev = bi.previous()
            if (prev != BreakIterator.DONE) (end - prev).coerceAtLeast(1) else 1
        } else 1

        ic.deleteSurroundingText(deleteLen, 0)
        if (currentWord.isNotEmpty()) {
            val removeCount = deleteLen.coerceAtMost(currentWord.length)
            currentWord.delete(currentWord.length - removeCount, currentWord.length)
        }
        refreshTopBar()
    }

    private fun splitGraphemes(text: String): List<String> {
        val result = mutableListOf<String>()
        val bi = BreakIterator.getCharacterInstance()
        bi.setText(text)
        var start = bi.first()
        var end = bi.next()
        while (end != BreakIterator.DONE) {
            result.add(text.substring(start, end))
            start = end
            end = bi.next()
        }
        return result
    }

    private fun performUndo() {
        val ic = currentInputConnection ?: return
        if (undoStack.isNotEmpty()) {
            val last = undoStack.pop()
            ic.deleteSurroundingText(last.length, 0)
            currentWord.clear()
            refreshTopBar()
        }
    }

    private fun flushCurrentWordToHistory() {
        if (currentWord.isNotEmpty()) {
            previousWord = currentWord.toString()
            dictManager.learnWord(previousWord)
            currentWord.clear()
        }
    }

    private fun applyThemeAndHeight() {
        val theme = currentTheme()
        rootView.setBackgroundColor(theme.bg)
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
            v.vibrate(VibrationEffect.createOneShot(14, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(14)
        }
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()
}
