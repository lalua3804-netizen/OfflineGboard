package com.custom.offlinekeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ClipItem(val text: String, val pinned: Boolean = false)
data class EmojiSection(val id: String, val title: String, val emojis: List<String>)

class OfflineDictionaryManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("offline_keyboard_prefs", Context.MODE_PRIVATE)

    companion object {
        const val LANG_EN = 0
        const val LANG_EN_TO_GU = 1
        const val LANG_GU = 2
    }

    // Fast prefix index: first 2 letters -> list of English words (loaded from assets/en_words.txt)
    private val enPrefixIndex = HashMap<String, MutableList<String>>()
    private val enWordSet = HashSet<String>()
    private var isDictLoaded = false

    private val nextWordMap = mapOf(
        "i" to listOf("am", "have", "will", "want", "think"),
        "am" to listOf("fine", "ok", "good", "going", "ready"),
        "how" to listOf("are", "is", "to", "much", "many"),
        "are" to listOf("you", "we", "they", "going", "fine"),
        "good" to listOf("morning", "night", "evening", "luck", "job"),
        "thank" to listOf("you", "god"),
        "what" to listOf("is", "are", "happened", "about"),
        "where" to listOf("are", "is", "to"),
        "please" to listOf("send", "call", "check", "help", "wait"),
        "happy" to listOf("birthday", "new", "diwali", "holi")
    )

    private val baseEnToGu = mapOf(
        "k" to listOf("ક", "કે", "કર"),
        "ka" to listOf("ક", "કા", "કામ", "કાલે"),
        "ke" to listOf("કે", "કેમ", "કેવી"),
        "kem" to listOf("કેમ", "કેમ છો"),
        "chho" to listOf("છો"), "cho" to listOf("છો"),
        "chhe" to listOf("છે"), "che" to listOf("છે"),
        "shu" to listOf("શું"), "su" to listOf("શું"),
        "majama" to listOf("મજામાં"), "maja" to listOf("મજા", "મજામાં"),
        "namaste" to listOf("નમસ્તે"), "aavjo" to listOf("આવજો"), "aavo" to listOf("આવો"),
        "maru" to listOf("મારું"), "tamaru" to listOf("તમારું"), "tamne" to listOf("તમને"),
        "mane" to listOf("મને"), "tame" to listOf("તમે"), "hu" to listOf("હું"),
        "ame" to listOf("અમે"), "apne" to listOf("આપણે"), "nathi" to listOf("નથી"),
        "hatu" to listOf("હતું"), "hata" to listOf("હતા"), "hase" to listOf("હશે"),
        "karo" to listOf("કરો"), "karvu" to listOf("કરવું"), "karyu" to listOf("કર્યું"),
        "thay" to listOf("થાય"), "thai" to listOf("થઈ", "થાય"), "gayu" to listOf("ગયું"),
        "jay" to listOf("જાય"), "javu" to listOf("જવું"), "aave" to listOf("આવે"),
        "saru" to listOf("સારું"), "saras" to listOf("સરસ"), "vadal" to listOf("વાદળ"),
        "badal" to listOf("વાદળ", "બદલ"), "gujarati" to listOf("ગુજરાતી"), "guj" to listOf("ગુજરાતી"),
        "bharat" to listOf("ભારત"), "aaje" to listOf("આજે"), "kale" to listOf("કાલે"),
        "atyare" to listOf("અત્યારે"), "pachi" to listOf("પછી"), "pahela" to listOf("પહેલા"),
        "badhu" to listOf("બધું"), "badha" to listOf("બધા"), "koi" to listOf("કોઈ"),
        "pan" to listOf("પણ"), "ane" to listOf("અને"), "ma" to listOf("માં"), "thi" to listOf("થી"),
        "par" to listOf("પર", "પરિવાર", "પરીક્ષા", "પરિણામ", "પરવાનગી", "પરિસ્થિતિ", "પરંપરા", "પરિચય"),
        "parivar" to listOf("પરિવાર"), "pariksha" to listOf("પરીક્ષા"), "parinam" to listOf("પરિણામ"),
        "parvangi" to listOf("પરવાનગી"), "paristhiti" to listOf("પરિસ્થિતિ"),
        "parampara" to listOf("પરંપરા"), "parichay" to listOf("પરિચય"),
        "samantar" to listOf("સમાંતર"), "nagar" to listOf("નગર"), "pani" to listOf("પાણી"),
        "ghar" to listOf("ઘર"), "vasti" to listOf("વસ્તી"), "mate" to listOf("માટે"),
        "sathe" to listOf("સાથે"), "vagar" to listOf("વગર"), "ha" to listOf("હા"), "na" to listOf("ના")
    )

    private var pendingClipboard: String? = null

    init {
        Thread { loadEnglishDictionary() }.start()
    }

    private fun loadEnglishDictionary() {
        if (isDictLoaded) return
        try {
            context.assets.open("en_words.txt").bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val w = raw.trim().lowercase()
                    if (w.length >= 2 && w.all { it in 'a'..'z' }) {
                        enWordSet.add(w)
                        val key = w.substring(0, 2)
                        enPrefixIndex.getOrPut(key) { mutableListOf() }.add(w)
                    }
                }
            }
            isDictLoaded = true
        } catch (_: Exception) {
        }
    }

    fun getLanguageMode(): Int = prefs.getInt("lang_mode", LANG_EN)
    fun setLanguageMode(mode: Int) = prefs.edit().putInt("lang_mode", mode.coerceIn(0, 2)).apply()

    fun getShortcuts(): MutableMap<String, String> {
        val map = mutableMapOf<String, String>()
        try {
            val raw = prefs.getString("shortcuts_json", null)
            if (raw != null) {
                val obj = JSONObject(raw)
                obj.keys().forEach { key -> map[key.lowercase()] = obj.getString(key) }
            }
        } catch (_: Exception) {
        }
        return map
    }

    fun saveShortcut(trigger: String, expansion: String) {
        try {
            val t = trigger.trim().lowercase()
            val e = expansion.trim()
            if (t.isEmpty() || e.isEmpty()) return
            val current = JSONObject(prefs.getString("shortcuts_json", "{}") ?: "{}")
            current.put(t, e)
            prefs.edit().putString("shortcuts_json", current.toString()).apply()
            learnWord(e)
        } catch (_: Exception) {
        }
    }

    fun learnWord(word: String) {
        val clean = word.trim()
        if (clean.length < 2) return
        val set = (prefs.getStringSet("learned_words", emptySet()) ?: emptySet()).toMutableSet()
        set.add(clean)
        prefs.edit().putStringSet("learned_words", set).apply()
    }

    fun getLearnedWords(): Set<String> = prefs.getStringSet("learned_words", emptySet()) ?: emptySet()

    fun markAutoCorrectRejected(trigger: String) {
        val clean = trigger.trim().lowercase()
        if (clean.isEmpty()) return
        val set = (prefs.getStringSet("rejected_ac", emptySet()) ?: emptySet()).toMutableSet()
        set.add(clean)
        prefs.edit().putStringSet("rejected_ac", set).apply()
    }

    private fun isAutoCorrectRejected(trigger: String): Boolean {
        val set = prefs.getStringSet("rejected_ac", emptySet()) ?: emptySet()
        return set.contains(trigger.trim().lowercase())
    }

    fun getNextWordSuggestions(previousWord: String, langMode: Int): List<String> {
        if (langMode != LANG_EN) return emptyList()
        return nextWordMap[previousWord.trim().lowercase()]?.take(3) ?: emptyList()
    }

    fun getSuggestions(currentWord: String, langMode: Int): List<String> {
        val query = currentWord.trim()
        if (query.isEmpty()) return emptyList()

        val lower = query.lowercase()
        val results = LinkedHashSet<String>()
        val shortcuts = getShortcuts()
        val learned = getLearnedWords()

        shortcuts[lower]?.let { results.add(it) }

        when (langMode) {
            LANG_EN_TO_GU -> {
                baseEnToGu[lower]?.forEach { results.add(it) }
                baseEnToGu.entries.forEach { (k, vList) ->
                    if (k.startsWith(lower) && k != lower) vList.forEach { results.add(it) }
                }
                val phonetic = transliterateToGujarati(lower)
                if (phonetic.isNotEmpty()) results.add(phonetic)
                if (lower.length >= 3) {
                    baseEnToGu.entries.forEach { (k, vList) ->
                        if (editDistance(lower, k) <= if (lower.length >= 6) 2 else 1) {
                            vList.forEach { results.add(it) }
                        }
                    }
                }
                learned.filter { it.startsWith(query, ignoreCase = true) }.forEach { results.add(it) }
                results.add(query)
            }
            LANG_GU -> {
                learned.filter { it.startsWith(query) }.forEach { results.add(it) }
                baseEnToGu.values.flatten().filter { it.startsWith(query) }.forEach { results.add(it) }
                results.add(query)
            }
            else -> {
                learned.filter { it.startsWith(query, ignoreCase = true) }.take(3).forEach { results.add(it) }
                if (lower.length >= 2) {
                    val bucket = enPrefixIndex[lower.substring(0, 2)]
                    bucket?.filter { it.startsWith(lower) }?.take(5)?.forEach { results.add(it) }
                    if (results.size < 3 && lower.length >= 3) {
                        bucket?.filter { editDistance(lower, it) == 1 }?.take(3)?.forEach { results.add(it) }
                    }
                }
                results.add(query)
            }
        }
        return results.take(5)
    }

    fun getAutoCorrection(typedWord: String, langMode: Int): String? {
        if (!isAutoCorrectEnabled()) return null
        val lower = typedWord.trim().lowercase()
        if (lower.isEmpty() || isAutoCorrectRejected(lower)) return null

        getShortcuts()[lower]?.let { return it }

        if (langMode == LANG_EN_TO_GU) {
            baseEnToGu[lower]?.firstOrNull()?.let { return it }
            if (lower.length >= 3) {
                val maxDist = if (lower.length >= 6) 2 else 1
                val bestKey = baseEnToGu.keys
                    .filter { editDistance(lower, it) <= maxDist }
                    .minByOrNull { editDistance(lower, it) }
                if (bestKey != null) return baseEnToGu[bestKey]?.firstOrNull()
            }
            val phonetic = transliterateToGujarati(lower)
            if (phonetic.isNotEmpty()) return phonetic
        }

        if (langMode == LANG_EN && lower.length >= 3) {
            if (enWordSet.contains(lower) || getLearnedWords().any { it.equals(lower, ignoreCase = true) }) {
                return null
            }
            val bucket = enPrefixIndex[lower.substring(0, 2)] ?: return null
            return bucket.firstOrNull { editDistance(lower, it) == 1 }
        }
        return null
    }

    fun transliterateToGujarati(input: String): String {
        val consonants = mapOf(
            "kh" to "ખ", "gh" to "ઘ", "chh" to "છ", "ch" to "ચ", "jh" to "ઝ",
            "th" to "થ", "dh" to "ધ", "ph" to "ફ", "bh" to "ભ", "sh" to "શ",
            "k" to "ક", "g" to "ગ", "c" to "ક", "j" to "જ", "t" to "ત",
            "d" to "દ", "n" to "ન", "p" to "પ", "f" to "ફ", "b" to "બ",
            "m" to "મ", "y" to "ય", "r" to "ર", "l" to "લ", "v" to "વ",
            "w" to "વ", "s" to "સ", "h" to "હ", "z" to "ઝ"
        )
        val matras = mapOf(
            "aa" to "ા", "ee" to "ી", "oo" to "ૂ", "ai" to "ૈ", "au" to "ૌ",
            "a" to "", "i" to "િ", "u" to "ુ", "e" to "ે", "o" to "ો"
        )
        val vowels = mapOf(
            "aa" to "આ", "ee" to "ઈ", "oo" to "ઊ", "ai" to "ઐ", "au" to "ઔ",
            "a" to "અ", "i" to "ઇ", "u" to "ઉ", "e" to "એ", "o" to "ઓ"
        )
        val sb = StringBuilder()
        var i = 0
        val s = input.lowercase()
        while (i < s.length) {
            var matched = false
            for (len in 3 downTo 1) {
                if (i + len <= s.length) {
                    val gujC = consonants[s.substring(i, i + len)]
                    if (gujC != null) {
                        sb.append(gujC)
                        i += len
                        for (vLen in 2 downTo 1) {
                            if (i + vLen <= s.length) {
                                val m = matras[s.substring(i, i + vLen)]
                                if (m != null) {
                                    sb.append(m)
                                    i += vLen
                                    break
                                }
                            }
                        }
                        matched = true
                        break
                    }
                }
            }
            if (!matched) {
                for (vLen in 2 downTo 1) {
                    if (i + vLen <= s.length) {
                        val gujV = vowels[s.substring(i, i + vLen)]
                        if (gujV != null) {
                            sb.append(gujV)
                            i += vLen
                            matched = true
                            break
                        }
                    }
                }
            }
            if (!matched) {
                sb.append(s[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun editDistance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 3
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

    // Recent Emojis (max 30)
    fun addRecentEmoji(emoji: String) {
        val list = getRecentEmojis().toMutableList()
        list.remove(emoji)
        list.add(0, emoji)
        prefs.edit().putString("recent_emojis", JSONArray(list.take(30)).toString()).apply()
    }

    fun getRecentEmojis(): List<String> {
        return try {
            val raw = prefs.getString("recent_emojis", null) ?: return emptyList()
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // Custom Emoji Sections
    fun getEmojiSections(): List<EmojiSection> {
        return try {
            val raw = prefs.getString("custom_emoji_sections", null) ?: return emptyList()
            val arr = JSONArray(raw)
            val list = mutableListOf<EmojiSection>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val eArr = obj.getJSONArray("e")
                val emojis = List(eArr.length()) { eArr.getString(it) }
                list.add(EmojiSection(obj.getString("id"), obj.getString("t"), emojis))
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun createEmojiSection(title: String, emojis: List<String>): EmojiSection {
        val list = getEmojiSections().toMutableList()
        val sec = EmojiSection("sec_${System.currentTimeMillis()}", title, emojis.distinct())
        list.add(sec)
        saveEmojiSections(list)
        return sec
    }

    fun deleteEmojiSection(sectionId: String) {
        saveEmojiSections(getEmojiSections().filterNot { it.id == sectionId })
    }

    private fun saveEmojiSections(sections: List<EmojiSection>) {
        val arr = JSONArray()
        sections.forEach { sec ->
            val obj = JSONObject()
            obj.put("id", sec.id)
            obj.put("t", sec.title)
            obj.put("e", JSONArray(sec.emojis))
            arr.put(obj)
        }
        prefs.edit().putString("custom_emoji_sections", arr.toString()).apply()
    }

    // Clipboard
    fun addClipboardItem(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        pendingClipboard = clean
        val list = getClipboardItems().toMutableList()
        val wasPinned = list.firstOrNull { it.text == clean }?.pinned ?: false
        list.removeAll { it.text == clean }
        list.add(0, ClipItem(clean, wasPinned))
        saveClipboardItems(list.take(30))
    }

    fun getPendingClipboard(): String? = pendingClipboard
    fun consumePendingClipboard() { pendingClipboard = null }

    fun getClipboardItems(): List<ClipItem> {
        return try {
            val raw = prefs.getString("clipboard_items_v2", null) ?: return emptyList()
            val arr = JSONArray(raw)
            List(arr.length()) {
                val obj = arr.getJSONObject(it)
                ClipItem(obj.getString("t"), obj.optBoolean("p", false))
            }.sortedByDescending { it.pinned }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun togglePinClipboard(text: String) {
        saveClipboardItems(getClipboardItems().map { if (it.text == text) it.copy(pinned = !it.pinned) else it })
    }

    fun deleteClipboardItem(text: String) {
        if (pendingClipboard == text) pendingClipboard = null
        saveClipboardItems(getClipboardItems().filterNot { it.text == text })
    }

    private fun saveClipboardItems(items: List<ClipItem>) {
        val arr = JSONArray()
        items.forEach {
            val obj = JSONObject()
            obj.put("t", it.text)
            obj.put("p", it.pinned)
            arr.put(obj)
        }
        prefs.edit().putString("clipboard_items_v2", arr.toString()).apply()
    }

    // Settings
    fun isAutoCorrectEnabled(): Boolean = prefs.getBoolean("auto_correct", true)
    fun setAutoCorrectEnabled(enabled: Boolean) = prefs.edit().putBoolean("auto_correct", enabled).apply()

    fun isPopupEnabled(): Boolean = prefs.getBoolean("key_popup", true)
    fun setPopupEnabled(enabled: Boolean) = prefs.edit().putBoolean("key_popup", enabled).apply()

    fun getPopupDurationMs(): Int = prefs.getInt("popup_duration_ms", 60)
    fun setPopupDurationMs(ms: Int) = prefs.edit().putInt("popup_duration_ms", ms.coerceIn(0, 300)).apply()

    fun isVibrateEnabled(): Boolean = prefs.getBoolean("key_vibrate", true)
    fun setVibrateEnabled(enabled: Boolean) = prefs.edit().putBoolean("key_vibrate", enabled).apply()

    fun isKeyBordersEnabled(): Boolean = prefs.getBoolean("key_borders", true)
    fun setKeyBordersEnabled(enabled: Boolean) = prefs.edit().putBoolean("key_borders", enabled).apply()

    fun getKeyboardHeightDp(): Int = prefs.getInt("kb_height_dp", 215)
    fun setKeyboardHeightDp(dp: Int) = prefs.edit().putInt("kb_height_dp", dp.coerceIn(170, 310)).apply()

    fun getKeyTextSizeSp(): Int = prefs.getInt("key_text_size_sp", 18)
    fun setKeyTextSizeSp(sp: Int) = prefs.edit().putInt("key_text_size_sp", sp.coerceIn(14, 26)).apply()

    fun getKeyTextBoldLevel(): Int = prefs.getInt("key_text_bold_level", 0)
    fun setKeyTextBoldLevel(level: Int) = prefs.edit().putInt("key_text_bold_level", level.coerceIn(0, 4)).apply()

    // 0 = Auto (System Dark/Light), 1 = Dark Green, 2 = AMOLED Black, 3 = Light
    fun getThemeIndex(): Int = prefs.getInt("theme_index", 0)
    fun setThemeIndex(index: Int) = prefs.edit().putInt("theme_index", index).apply()
}
