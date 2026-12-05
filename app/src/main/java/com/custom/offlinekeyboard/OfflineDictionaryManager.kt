package com.custom.offlinekeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ClipItem(val text: String, val pinned: Boolean = false)
data class EmojiSection(val id: String, val title: String, val emojis: List<String>)

class OfflineDictionaryManager(context: Context) {

    private val prefs = context.getSharedPreferences("offline_keyboard_prefs", Context.MODE_PRIVATE)

    companion object {
        const val LANG_EN = 0
        const val LANG_EN_TO_GU = 1
        const val LANG_GU = 2
    }

    private val baseEnglishWords = listOf(
        "the", "and", "you", "that", "for", "with", "have", "this", "from", "they",
        "what", "when", "where", "which", "there", "their", "about", "would", "could",
        "should", "please", "thank", "thanks", "hello", "good", "morning", "night",
        "evening", "today", "tomorrow", "yesterday", "happy", "birthday", "sorry",
        "welcome", "friend", "family", "mobile", "phone", "message", "call", "number",
        "photo", "video", "keyboard", "offline", "settings", "language", "search",
        "update", "install", "download", "working", "problem", "solution", "change",
        "delete", "select", "copy", "paste", "space", "enter", "emoji", "theme",
        "height", "size", "border", "white", "black", "color", "fast", "slow",
        "come", "computer", "company", "comment", "comments", "commerce", "commission",
        "commodity", "comfort", "common", "complete", "compare", "communication",
        "fine", "human", "okay", "doctor", "student", "teacher", "engineer", "going",
        "coming", "doing", "ready", "busy", "free", "here", "home", "school", "college",
        "chemistry", "science", "project", "android", "github", "application", "system"
    )

    private val nextWordMap = mapOf(
        "i" to listOf("am", "have", "will", "want", "think"),
        "am" to listOf("fine", "ok", "good", "going", "ready", "human", "doctor"),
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
        "chho" to listOf("છો"),
        "cho" to listOf("છો"),
        "chhe" to listOf("છે"),
        "che" to listOf("છે"),
        "shu" to listOf("શું"),
        "su" to listOf("શું"),
        "majama" to listOf("મજામાં"),
        "maja" to listOf("મજા", "મજામાં"),
        "namaste" to listOf("નમસ્તે"),
        "aavjo" to listOf("આવજો"),
        "aavo" to listOf("આવો"),
        "maru" to listOf("મારું"),
        "tamaru" to listOf("તમારું"),
        "tamne" to listOf("તમને"),
        "mane" to listOf("મને"),
        "tame" to listOf("તમે"),
        "hu" to listOf("હું"),
        "ame" to listOf("અમે"),
        "apne" to listOf("આપણે"),
        "nathi" to listOf("નથી"),
        "hatu" to listOf("હતું"),
        "hata" to listOf("હતા"),
        "hase" to listOf("હશે"),
        "hashe" to listOf("હશે"),
        "karo" to listOf("કરો"),
        "karvu" to listOf("કરવું"),
        "karyu" to listOf("કર્યું"),
        "thay" to listOf("થાય"),
        "thai" to listOf("થઈ", "થાય"),
        "gayu" to listOf("ગયું"),
        "jay" to listOf("જાય"),
        "javu" to listOf("જવું"),
        "aave" to listOf("આવે"),
        "aavyu" to listOf("આવ્યું"),
        "saru" to listOf("સારું"),
        "saras" to listOf("સરસ"),
        "vadal" to listOf("વાદળ"),
        "badal" to listOf("વાદળ", "બદલ"),
        "gujarati" to listOf("ગુજરાતી"),
        "guj" to listOf("ગુજરાતી"),
        "bharat" to listOf("ભારત"),
        "aaje" to listOf("આજે"),
        "kale" to listOf("કાલે"),
        "atyare" to listOf("અત્યારે"),
        "pachi" to listOf("પછી"),
        "pahela" to listOf("પહેલા"),
        "badhu" to listOf("બધું"),
        "badha" to listOf("બધા"),
        "koi" to listOf("કોઈ"),
        "pan" to listOf("પણ"),
        "ane" to listOf("અને"),
        "ma" to listOf("માં"),
        "thi" to listOf("થી"),
        "par" to listOf("પર", "પરિવાર", "પરીક્ષા", "પરિણામ", "પરવાનગી", "પરિસ્થિતિ", "પરંપરા", "પરિચય"),
        "parivar" to listOf("પરિવાર"),
        "pariksha" to listOf("પરીક્ષા"),
        "parinam" to listOf("પરિણામ"),
        "parvangi" to listOf("પરવાનગી"),
        "paristhiti" to listOf("પરિસ્થિતિ"),
        "parampara" to listOf("પરંપરા"),
        "parichay" to listOf("પરિચય"),
        "samantar" to listOf("સમાંતર"),
        "nagar" to listOf("નગર"),
        "pani" to listOf("પાણી"),
        "ghar" to listOf("ઘર"),
        "vasti" to listOf("વસ્તી"),
        "mate" to listOf("માટે"),
        "sathe" to listOf("સાથે"),
        "vagar" to listOf("વગર"),
        "ha" to listOf("હા"),
        "na" to listOf("ના")
    )

    private var pendingClipboard: String? = null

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
            val cleanTrigger = trigger.trim().lowercase()
            val cleanExpansion = expansion.trim()
            if (cleanTrigger.isEmpty() || cleanExpansion.isEmpty()) return
            val current = JSONObject(prefs.getString("shortcuts_json", "{}") ?: "{}")
            current.put(cleanTrigger, cleanExpansion)
            prefs.edit().putString("shortcuts_json", current.toString()).apply()
            learnWord(cleanExpansion)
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

    fun getLearnedWords(): Set<String> {
        return prefs.getStringSet("learned_words", emptySet()) ?: emptySet()
    }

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
        val prev = previousWord.trim().lowercase()
        if (prev.isEmpty()) return emptyList()
        return nextWordMap[prev]?.take(3) ?: emptyList()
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
                    if (k.startsWith(lower) && k != lower) {
                        vList.forEach { results.add(it) }
                    }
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
                learned.filter { it.startsWith(query, ignoreCase = true) }.forEach { results.add(it) }
                baseEnglishWords.filter { it.startsWith(lower) }.forEach { results.add(it) }
                if (lower.length >= 3) {
                    val maxDist = if (lower.length >= 6) 2 else 1
                    (learned + baseEnglishWords)
                        .filter { editDistance(lower, it.lowercase()) <= maxDist }
                        .sortedBy { editDistance(lower, it.lowercase()) }
                        .forEach { results.add(it) }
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

        val shortcuts = getShortcuts()
        shortcuts[lower]?.let { return it }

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
            val allWords = getLearnedWords() + baseEnglishWords
            if (allWords.any { it.equals(lower, ignoreCase = true) }) return null
            val maxDist = if (lower.length >= 6) 2 else 1
            return allWords
                .filter { editDistance(lower, it.lowercase()) <= maxDist }
                .minByOrNull { editDistance(lower, it.lowercase()) }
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
                    val sub = s.substring(i, i + len)
                    val gujC = consonants[sub]
                    if (gujC != null) {
                        sb.append(gujC)
                        i += len
                        for (vLen in 2 downTo 1) {
                            if (i + vLen <= s.length) {
                                val vSub = s.substring(i, i + vLen)
                                val m = matras[vSub]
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
                        val vSub = s.substring(i, i + vLen)
                        val gujV = vowels[vSub]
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

    // Custom Emoji Sections (Add, Paste/Save, Delete)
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

    fun createEmojiSection(title: String): EmojiSection {
        val list = getEmojiSections().toMutableList()
        val sec = EmojiSection("sec_${System.currentTimeMillis()}", title, emptyList())
        list.add(sec)
        saveEmojiSections(list)
        return sec
    }

    fun addEmojisToSection(sectionId: String, emojisToAdd: List<String>) {
        val list = getEmojiSections().map { sec ->
            if (sec.id == sectionId) {
                val merged = (sec.emojis + emojisToAdd).distinct()
                sec.copy(emojis = merged)
            } else sec
        }
        saveEmojiSections(list)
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

    // Clipboard with One-Time Suggestion + Pin & Delete
    fun addClipboardItem(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        pendingClipboard = clean
        val list = getClipboardItems().toMutableList()
        val existing = list.firstOrNull { it.text == clean }
        val wasPinned = existing?.pinned ?: false
        list.removeAll { it.text == clean }
        list.add(0, ClipItem(clean, wasPinned))
        saveClipboardItems(list.take(30))
    }

    fun getPendingClipboard(): String? = pendingClipboard
    fun consumePendingClipboard() {
        pendingClipboard = null
    }

    fun getClipboardItems(): List<ClipItem> {
        return try {
            val raw = prefs.getString("clipboard_items_v2", null) ?: return emptyList()
            val arr = JSONArray(raw)
            val items = mutableListOf<ClipItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                items.add(ClipItem(obj.getString("t"), obj.optBoolean("p", false)))
            }
            items.sortedByDescending { it.pinned }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun togglePinClipboard(text: String) {
        val list = getClipboardItems().map {
            if (it.text == text) it.copy(pinned = !it.pinned) else it
        }
        saveClipboardItems(list)
    }

    fun deleteClipboardItem(text: String) {
        val list = getClipboardItems().filterNot { it.text == text }
        if (pendingClipboard == text) pendingClipboard = null
        saveClipboardItems(list)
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

    fun getThemeIndex(): Int = prefs.getInt("theme_index", 0)
    fun setThemeIndex(index: Int) = prefs.edit().putInt("theme_index", index).apply()
}
