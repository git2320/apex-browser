package com.apexbrwser.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class UrlEntry(
    val title: String,
    val url: String,
    val time: Long
)

data class TabState(
    val url: String,
    val title: String,
    val incognito: Boolean
)

data class SavedTabs(
    val tabs: List<TabState>,
    val currentIndex: Int
)

/**
 * Small, local-only persistence layer. Apex Browser does not create an account
 * and does not upload history or bookmarks anywhere.
 */
class BrowserStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("apex_browser_store", Context.MODE_PRIVATE)

    fun history(): List<UrlEntry> = readEntries(KEY_HISTORY)

    fun bookmarks(): List<UrlEntry> = readEntries(KEY_BOOKMARKS)

    fun isBookmarked(url: String): Boolean =
        bookmarks().any { it.url == url }

    fun addHistory(title: String, url: String) {
        if (url.isBlank()) return
        val cleanTitle = title.ifBlank { url }
        val entries = history()
            .filterNot { it.url == url }
            .toMutableList()
        entries.add(0, UrlEntry(cleanTitle, url, System.currentTimeMillis()))
        writeEntries(KEY_HISTORY, entries.take(MAX_HISTORY))
    }

    fun removeHistory(url: String, time: Long) {
        val entries = history()
            .filterNot { it.url == url && it.time == time }
        writeEntries(KEY_HISTORY, entries)
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    /**
     * Adds the page if it is not bookmarked, removes it otherwise.
     * Returns true when the page is bookmarked after the call.
     */
    fun toggleBookmark(title: String, url: String): Boolean {
        if (url.isBlank()) return false
        val entries = bookmarks().toMutableList()
        val existing = entries.indexOfFirst { it.url == url }
        return if (existing >= 0) {
            entries.removeAt(existing)
            writeEntries(KEY_BOOKMARKS, entries)
            false
        } else {
            entries.add(0, UrlEntry(title.ifBlank { url }, url, System.currentTimeMillis()))
            writeEntries(KEY_BOOKMARKS, entries)
            true
        }
    }

    fun removeBookmark(url: String) {
        val entries = bookmarks().filterNot { it.url == url }
        writeEntries(KEY_BOOKMARKS, entries)
    }

    fun saveTabs(tabs: List<TabState>, currentIndex: Int) {
        val array = JSONArray()
        tabs.forEach { tab ->
            array.put(
                JSONObject()
                    .put("url", tab.url)
                    .put("title", tab.title)
                    .put("incognito", tab.incognito)
            )
        }
        prefs.edit()
            .putString(KEY_TABS, array.toString())
            .putInt(KEY_TAB_INDEX, currentIndex)
            .apply()
    }

    fun loadTabs(): SavedTabs {
        val raw = prefs.getString(KEY_TABS, null)
        if (raw.isNullOrBlank()) return SavedTabs(emptyList(), 0)
        return try {
            val array = JSONArray(raw)
            val tabs = buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val url = item.optString("url")
                    if (url.isBlank()) continue
                    add(
                        TabState(
                            url = url,
                            title = item.optString("title"),
                            incognito = item.optBoolean("incognito", false)
                        )
                    )
                }
            }
            SavedTabs(tabs, prefs.getInt(KEY_TAB_INDEX, 0))
        } catch (_: Exception) {
            SavedTabs(emptyList(), 0)
        }
    }

    private fun readEntries(key: String): List<UrlEntry> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val url = item.optString("url")
                    if (url.isBlank()) continue
                    add(
                        UrlEntry(
                            title = item.optString("title"),
                            url = url,
                            time = item.optLong("time", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeEntries(key: String, entries: List<UrlEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("title", entry.title)
                    .put("url", entry.url)
                    .put("time", entry.time)
            )
        }
        prefs.edit().putString(key, array.toString()).apply()
    }

    companion object {
        private const val KEY_HISTORY = "history_v1"
        private const val KEY_BOOKMARKS = "bookmarks_v1"
        private const val KEY_TABS = "tabs_v1"
        private const val KEY_TAB_INDEX = "tab_index_v1"
        private const val MAX_HISTORY = 1000
    }
}
