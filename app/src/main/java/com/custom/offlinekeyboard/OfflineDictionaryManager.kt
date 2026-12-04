package com.custom.offlinekeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class OfflineDictionaryManager(context: Context) {

    private val prefs = context.getSharedPreferences("offline_keyboard_prefs", Context.MODE_PRIVATE)

    private val defaultShortcuts = mapOf(
        "kem" to "Kem chho",
        "km" to "Kem chho",
        "vadal" to "વાદળ",
        "badal" to "વાદળ",
        "majama" to "મજામાં",
        "su" to "શું",
        "shu" to "શું",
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
        val map = defaultShortcuts.toMutableMap()
        try {
            val raw = prefs.getString("shortcuts_json", null)
            if (raw != null) {
                val obj = JSONObject(raw)
                obj.keys().forEach { key ->
                    map[key.lowercase()] = obj.getString(key)
                }
            }
        } catch (_: Exception) {
        }
        return map
    }

    fun saveShortcut(trigger: String, expansion: String) {
        try {
            val current = JSONObject(prefs.getString("shortcuts_json", "{}") ?: "{}")
            current.put(trigger.trim().lowercase(), expansion.trim())
            prefs.edit().putString("shortcuts_json", current.toString()).apply()
            learnWord(expansion.trim())
        } catch (_: Exception) {
        }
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

    fun getSuggestions(currentWord: String): Triple<String, String, String> {
        val query = currentWord.trim()
        if (query.isEmpty()) {
            return Triple("Kem", "Kem chho", "કેમ છો")
        }

        val lower = query.lowercase()
        val shortcuts = getShortcuts()
        val learned = getLearnedWords()

        val exactShortcut = shortcuts[lower]
        val prefixMatch = learned.firstOrNull {
            it.lowercase().startsWith(lower) && !it.equals(query, ignoreCase = true)
        } ?: learned.firstOrNull {
            isSimilar(lower, it.lowercase())
        }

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

    fun addClipboardItem(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val list = getClipboardHistory().toMutableList()
        list.remove(clean)
        list.add(0, clean)
        if (list.size > 25) list.subList(25, list.size).clear()
        prefs.edit().putString("clipboard_json", JSONArray(list).toString()).apply()
    }

    fun getClipboardHistory(): List<String> {
        return try {
            val raw = prefs.getString("clipboard_json", null) ?: return listOf("Kem chho", "કેમ છો")
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getString(it) }
        } catch (_: Exception) {
            listOf("Kem chho", "કેમ છો")
        }
    }

    fun isAutoCorrectEnabled(): Boolean = prefs.getBoolean("auto_correct", true)
    fun setAutoCorrectEnabled(enabled: Boolean) = prefs.edit().putBoolean("auto_correct", enabled).apply()

    fun isPopupEnabled(): Boolean = prefs.getBoolean("key_popup", true)
    fun setPopupEnabled(enabled: Boolean) = prefs.edit().putBoolean("key_popup", enabled).apply()

    fun isVibrateEnabled(): Boolean = prefs.getBoolean("key_vibrate", true)
    fun setVibrateEnabled(enabled: Boolean) = prefs.edit().putBoolean("key_vibrate", enabled).apply()

    fun isKeyBordersEnabled(): Boolean = prefs.getBoolean("key_borders", true)
    fun setKeyBordersEnabled(enabled: Boolean) = prefs.edit().putBoolean("key_borders", enabled).apply()

    fun getKeyboardHeightDp(): Int = prefs.getInt("kb_height_dp", 230)
    fun setKeyboardHeightDp(dp: Int) = prefs.edit().putInt("kb_height_dp", dp.coerceIn(180, 320)).apply()

    fun getThemeIndex(): Int = prefs.getInt("theme_index", 0)
    fun setThemeIndex(index: Int) = prefs.edit().putInt("theme_index", index).apply()
}
