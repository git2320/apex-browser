package com.apexbrwser.browser

import android.net.Uri
import android.util.Patterns
import com.apexbrwser.data.SettingsStore

object UrlUtils {
    const val HOME_URL = "resource://android/assets/home.html"

    private val WEB_SCHEMES = setOf(
        "http",
        "https",
        "file",
        "content",
        "resource",
        "about",
        "data",
        "blob"
    )

    fun normalize(input: String, settings: SettingsStore): String {
        val value = input.trim()
        if (value.isEmpty()) return HOME_URL
        if (value.startsWith("apex://", ignoreCase = true)) return value
        if (hasExplicitScheme(value)) return value
        if (looksLikeHost(value)) return "https://$value"
        return settings.searchUrl(value)
    }

    private fun hasExplicitScheme(value: String): Boolean {
        val scheme = runCatching { Uri.parse(value).scheme?.lowercase() }.getOrNull()
            ?: return false
        return scheme in WEB_SCHEMES ||
            scheme == "mailto" ||
            scheme == "tel" ||
            scheme == "sms" ||
            scheme == "intent" ||
            scheme == "market" ||
            value.contains("://")
    }

    fun looksLikeHost(value: String): Boolean {
        if (value.contains(' ')) return false
        val hostPart = value
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
        if (hostPart == "localhost") return true
        if (Patterns.IP_ADDRESS.matcher(hostPart).matches()) return true
        return hostPart.contains('.') &&
            !hostPart.startsWith('.') &&
            !hostPart.endsWith('.')
    }

    fun isHome(url: String?): Boolean =
        url.isNullOrBlank() || url == HOME_URL

    fun isWebUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        return scheme == "http" || scheme == "https"
    }

    fun displayUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        var value = url
        value = value.removePrefix("https://")
            .removePrefix("http://")
        if (value.endsWith("/") && value.length > 1) {
            value = value.dropLast(1)
        }
        return value
    }

    fun host(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
    }

    fun initial(url: String?): String {
        val host = host(url)
        return host.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    }

    fun fromShareIntent(text: String?): String? {
        val value = text?.trim().orEmpty()
        if (value.isEmpty()) return null
        val url = Regex("https?://\\S+").find(value)?.value
        return url ?: value
    }
}
