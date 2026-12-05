package com.apexbrwser.browser

import org.mozilla.geckoview.GeckoSession

class BrowserTab(
    val id: Long,
    val incognito: Boolean,
    val session: GeckoSession
) {
    var title: String = ""
    var url: String = ""
    var progress: Int = 100
    var canGoBack: Boolean = false
    var canGoForward: Boolean = false
    var isSecure: Boolean = false
}
