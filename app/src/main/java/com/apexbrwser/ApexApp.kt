package com.apexbrwser

import android.app.Application
import android.webkit.WebView
import com.apexbrwser.data.SettingsStore

class ApexApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsStore(this).applyTheme()
        if (BuildConfig.DEBUG) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
    }
}
