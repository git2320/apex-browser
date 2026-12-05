package com.apexbrwser.browser

import android.content.Context
import android.net.Uri

/**
 * Lightweight host-based blocker. It ships with a small, maintainable list of
 * advertising and tracking hosts and can be turned off in Settings.
 */
class AdBlocker(private val context: Context) {
    private val domains: Set<String> by lazy { loadDomains() }

    val size: Int
        get() = domains.size

    fun shouldBlock(url: String): Boolean {
        if (url.isBlank()) return false
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull()
            ?: return false
        if (host.isBlank()) return false
        if (host in domains) return true
        var suffix = host
        while (suffix.contains('.')) {
            suffix = suffix.substringAfter('.')
            if (suffix in domains) return true
        }
        return false
    }

    private fun loadDomains(): Set<String> {
        return try {
            context.assets.open("adblock.txt").bufferedReader().useLines { lines ->
                lines.map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .toSet()
            }
        } catch (_: Exception) {
            emptySet()
        }
    }
}
