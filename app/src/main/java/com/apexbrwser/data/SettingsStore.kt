package com.apexbrwser.data

import android.content.Context
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate

/**
 * User preferences. Values are kept in SharedPreferences so the browser starts
 * instantly and works completely offline.
 */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("apex_browser_settings", Context.MODE_PRIVATE)

    var searchEngine: String
        get() = prefs.getString(KEY_SEARCH_ENGINE, ENGINE_GOOGLE) ?: ENGINE_GOOGLE
        set(value) = prefs.edit().putString(KEY_SEARCH_ENGINE, value).apply()

    var adBlockEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADBLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_ADBLOCK, value).apply()

    var javaScriptEnabled: Boolean
        get() = prefs.getBoolean(KEY_JAVASCRIPT, true)
        set(value) = prefs.edit().putBoolean(KEY_JAVASCRIPT, value).apply()

    var loadImages: Boolean
        get() = prefs.getBoolean(KEY_IMAGES, true)
        set(value) = prefs.edit().putBoolean(KEY_IMAGES, value).apply()

    var desktopMode: Boolean
        get() = prefs.getBoolean(KEY_DESKTOP, false)
        set(value) = prefs.edit().putBoolean(KEY_DESKTOP, value).apply()

    var saveHistory: Boolean
        get() = prefs.getBoolean(KEY_HISTORY, true)
        set(value) = prefs.edit().putBoolean(KEY_HISTORY, value).apply()

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        set(value) = prefs.edit().putInt(KEY_THEME, value).apply()

    val engineName: String
        get() = when (searchEngine) {
            ENGINE_DUCKDUCKGO -> "DuckDuckGo"
            ENGINE_BING -> "Bing"
            ENGINE_BRAVE -> "Brave Search"
            else -> "Google"
        }

    fun searchUrl(query: String): String {
        val encoded = Uri.encode(query.trim())
        return when (searchEngine) {
            ENGINE_DUCKDUCKGO -> "https://duckduckgo.com/?q=$encoded"
            ENGINE_BING -> "https://www.bing.com/search?q=$encoded"
            ENGINE_BRAVE -> "https://search.brave.com/search?q=$encoded"
            else -> "https://www.google.com/search?q=$encoded"
        }
    }

    fun applyTheme() {
        AppCompatDelegate.setDefaultNightMode(themeMode)
    }

    companion object {
        const val ENGINE_GOOGLE = "google"
        const val ENGINE_DUCKDUCKGO = "duckduckgo"
        const val ENGINE_BING = "bing"
        const val ENGINE_BRAVE = "brave"

        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_ADBLOCK = "adblock"
        private const val KEY_JAVASCRIPT = "javascript"
        private const val KEY_IMAGES = "images"
        private const val KEY_DESKTOP = "desktop"
        private const val KEY_HISTORY = "save_history"
        private const val KEY_THEME = "theme"
    }
}
