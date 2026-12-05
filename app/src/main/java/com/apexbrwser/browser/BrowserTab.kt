package com.apexbrwser.browser

import android.webkit.WebView

class BrowserTab(
    val id: Long,
    val incognito: Boolean,
    val webView: WebView
) {
    var title: String = ""
    var url: String = ""
}
