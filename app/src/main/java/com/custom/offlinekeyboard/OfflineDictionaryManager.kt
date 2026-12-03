package com.custom.offlinekeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class OfflineDictionaryManager(context: Context) {

    private val prefs = context.getSharedPreferences("offline_keyboard_prefs", Context.MODE_PRIVATE)

    // Default English, Gujarati & Custom Shortcuts
    private val defaultShortcuts = mapOf(
        "kem" to "Kem chho",
        "km" to "Kem chho",
        "vadal" to "વાદળ",
        "badal" to "વાદળ",
        "majama" to "મજામાં",
        "su" to "શું",
        "chhe" to "છે",
        "nathi" to "નથી",
        "aavjo" to "આવજો",
        "namaste" to "નમસ્તે",
        "guj" to "ગુજરાતી",
        "thx" to "Thanks"
    )

    private val defaultWords = listOf(
        "Kem chho", "વાદળ", "મજામાં", "ગુજરાતી", "તમારું", "સ્વાગત",
        "Hello", "Thanks", "Keyboard", "Offline", "Setting", "Gujarati"
    )

    fun getShortcuts(): MutableMap<String, String> {
        val raw = prefs.getString("shortcuts_json", null)
        val map = defaultShortcuts.toMutableMap()
        if (raw != null) {
            val obj = JSONObject(raw)
            obj.keys().forEach { key ->
                map[key.lowercase()] = obj.getString(key)
            }
        }
        return map
    }

    fun saveShortcut(trigger: String, expansion: String) {
        val current = JSONObject(prefs.getString("shortcuts_json", "{}") ?: "{}")
        current.put(trigger.trim().lowercase(), expansion.trim())
        prefs.edit().putString("shortcuts_json", current.toString()).apply()
        learnWord(expansion.trim())
    }

    fun learnWord(word: String) {
        val clean = word.trim()
        if (clean.length < 2) return
        val set = getLearnedWords().toMutableSet()
        set.add(clean)
        prefs.edit().putStringSet("learned_words", set).apply()
    }

    fun getLearnedWords(): Set<String> {
        val saved = prefs.getStringSet("learned_words", emptySet()) ?: emptySet()
        return defaultWords.toSet() + saved
    }

    // Current word parthi 3 suggestions (Left, Center Auto-Correct, Right Gujarati/Match) aape chhe
    fun getSuggestions(currentWord: String): Triple<String, String, String> {
        val query = currentWord.trim()
        if (query.isEmpty()) {
            return Triple("Kem", "Kem chho", "કેમ છો")
        }

        val lower = query.lowercase()
        val shortcuts = getShortcuts()
        val learned = getLearnedWords()

        // 1. Exact shortcut match (e.g., "kem" -> "Kem chho")
        val exactShortcut = shortcuts[lower]

        // 2. Prefix or similar fuzzy match (1-2 letter typo tolerance)
        val prefixMatch = learned.firstOrNull {
            it.lowercase().startsWith(lower) && !it.equals(query, ignoreCase = true)
        } ?: learned.firstOrNull {
            isSimilar(lower, it.lowercase())
        }

        // 3. Gujarati match if available
        val gujaratiMatch = shortcuts.entries.firstOrNull {
            it.key.startsWith(lower) && it.value.any { ch -> ch in '\u0A80'..'\u0AFF' }
        }?.value ?: learned.firstOrNull {
            it.any { ch -> ch in '\u0A80'..'\u0AFF' }
        } ?: "ગુજરાતી"

        val centerCandidate = exactShortcut ?: prefixMatch ?: query
        return Triple(query, centerCandidate, gujaratiMatch)
    }

    fun getAutoCorrection(typedWord: String): String? {
        if (!isAutoCorrectEnabled()) return null
        val lower = typedWord.trim().lowercase()
        if (lower.isEmpty()) return null

        val shortcuts = getShortcuts()
        shortcuts[lower]?.let { return it }

        val learned = getLearnedWords()
        return learned.firstOrNull { candidate ->
            val cLower = candidate.lowercase()
            cLower != lower && cLower.length >= 3 && isSimilar(lower, cLower)
        }
    }

    // Simple offline Levenshtein-1 similarity check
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

    // Offline Clipboard History
    fun addClipboardItem(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val list = getClipboardHistory().toMutableList()
        list.remove(clean)
        list.add(0, clean)
        if (list.size > 20) list.subList(20, list.size).clear()
        prefs.edit().putString("clipboard_json", JSONArray(list).toString()).apply()
    }

    fun getClipboardHistory(): List<String> {
        val raw = prefs.getString("clipboard_json", null) ?: return listOf("Kem chho", "કેમ છો")
        val arr = JSONArray(raw)
        return List(arr.length()) { arr.getString(it) }
    }

    // Settings Preferences
    var isAutoCorrectEnabled: () -> Boolean = { prefs.getBoolean("auto_correct", true) }
    fun setAutoCorrectEnabled(enabled: Boolean) = prefs.edit().putBoolean("auto_correct", enabled).apply()

    fun getKeyboardHeightDp(): Int = prefs.getInt("kb_height_dp", 220)
    fun setKeyboardHeightDp(dp: Int) = prefs.edit().putInt("kb_height_dp", dp.coerceIn(170, 320)).apply()

    fun getThemeIndex(): Int = prefs.getInt("theme_index", 0)
    fun setThemeIndex(index: Int) = prefs.edit().putInt("theme_index", index).apply()
}
