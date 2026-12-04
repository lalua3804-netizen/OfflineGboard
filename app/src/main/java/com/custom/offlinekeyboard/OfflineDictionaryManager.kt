package com.custom.offlinekeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ClipItem(val text: String, val pinned: Boolean = false)

class OfflineDictionaryManager(context: Context) {

    private val prefs = context.getSharedPreferences("offline_keyboard_prefs", Context.MODE_PRIVATE)

    companion object {
        const val LANG_EN = 0
        const val LANG_EN_TO_GU = 1
        const val LANG_GU = 2
    }

    // Common English words (offline base)
    private val baseEnglishWords = listOf(
        "the", "and", "you", "that", "for", "with", "have", "this", "from", "they",
        "what", "when", "where", "which", "there", "their", "about", "would", "could",
        "should", "please", "thank", "thanks", "hello", "good", "morning", "night",
        "evening", "today", "tomorrow", "yesterday", "happy", "birthday", "sorry",
        "welcome", "friend", "family", "mobile", "phone", "message", "call", "number",
        "photo", "video", "keyboard", "offline", "settings", "language", "search",
        "update", "install", "download", "working", "problem", "solution", "change",
        "delete", "select", "copy", "paste", "space", "enter", "emoji", "theme",
        "height", "size", "border", "white", "black", "color", "fast", "slow"
    )

    // Common English -> Gujarati transliteration dictionary (offline base)
    private val baseEnToGu = mapOf(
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
        "ke" to listOf("કે"),
        "ma" to listOf("માં"),
        "thi" to listOf("થી"),
        "par" to listOf("પર"),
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

    // Remember words whose auto-correction the user undid/edited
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

    // Returns empty list when nothing is typed (so toolbar icons show instead)
    fun getSuggestions(currentWord: String, langMode: Int): List<String> {
        val query = currentWord.trim()
        if (query.isEmpty()) return emptyList()

        val lower = query.lowercase()
        val results = LinkedHashSet<String>()
        val shortcuts = getShortcuts()
        val learned = getLearnedWords()

        // 1. Custom shortcut always first
        shortcuts[lower]?.let { results.add(it) }

        when (langMode) {
            LANG_EN_TO_GU -> {
                // Exact English -> Gujarati matches
                baseEnToGu[lower]?.forEach { results.add(it) }
                // Prefix matches in English -> Gujarati
                baseEnToGu.entries.forEach { (k, vList) ->
                    if (k.startsWith(lower) && k != lower) {
                        vList.forEach { results.add(it) }
                    }
                }
                // Learned Gujarati words
                learned.filter { it.startsWith(query, ignoreCase = true) }.forEach { results.add(it) }
                // Keep typed English word as fallback option
                results.add(query)
            }
            LANG_GU -> {
                learned.filter { it.startsWith(query) }.forEach { results.add(it) }
                baseEnToGu.values.flatten().filter { it.startsWith(query) }.forEach { results.add(it) }
                results.add(query)
            }
            else -> {
                // English mode: learned words + base English prefix & fuzzy matches
                learned.filter { it.startsWith(query, ignoreCase = true) }.forEach { results.add(it) }
                baseEnglishWords.filter { it.startsWith(lower) }.forEach { results.add(it) }
                if (results.size < 3 && lower.length >= 3) {
                    (learned + baseEnglishWords).firstOrNull { isSimilar(lower, it.lowercase()) }
                        ?.let { results.add(it) }
                }
                results.add(query)
            }
        }

        return results.take(3)
    }

    fun getAutoCorrection(typedWord: String, langMode: Int): String? {
        if (!isAutoCorrectEnabled()) return null
        val lower = typedWord.trim().lowercase()
        if (lower.isEmpty() || isAutoCorrectRejected(lower)) return null

        val shortcuts = getShortcuts()
        shortcuts[lower]?.let { return it }

        if (langMode == LANG_EN_TO_GU) {
            baseEnToGu[lower]?.firstOrNull()?.let { return it }
        }

        if (langMode == LANG_EN && lower.length >= 3) {
            val allWords = getLearnedWords() + baseEnglishWords
            if (allWords.any { it.equals(lower, ignoreCase = true) }) return null
            return allWords.firstOrNull { candidate ->
                val cLower = candidate.lowercase()
                cLower != lower && isSimilar(lower, cLower)
            }
        }
        return null
    }

    private fun isSimilar(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var diffs = 0
        val minLen = minOf(a.length, b.length)
        for (i in 0 until minLen) {
            if (a[i] != b[i]) diffs++
            if (diffs > 1) return false
        }
        diffs += kotlin.math.abs(a.length - b.length)
        return diffs == 1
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

    fun getThemeIndex(): Int = prefs.getInt("theme_index", 0)
    fun setThemeIndex(index: Int) = prefs.edit().putInt("theme_index", index).apply()
}
