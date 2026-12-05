package com.apexbrwser

import android.app.Application
import com.apexbrwser.data.SettingsStore
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

class ApexApp : Application() {

    lateinit var geckoRuntime: GeckoRuntime
        private set

    override fun onCreate() {
        super.onCreate()
        val settings = SettingsStore(this)
        settings.applyTheme()

        val contentBlocking = ContentBlocking.Settings.Builder()
            .antiTracking(antiTrackingFor(settings))
            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY)
            .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_NONE)
            .build()

        val runtimeSettings = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(settings.javaScriptEnabled)
            .webFontsEnabled(true)
            .globalPrivacyControlEnabled(true)
            .aboutConfigEnabled(false)
            .remoteDebuggingEnabled(BuildConfig.DEBUG)
            .consoleOutput(BuildConfig.DEBUG)
            .contentBlocking(contentBlocking)
            .build()

        geckoRuntime = GeckoRuntime.create(this, runtimeSettings)
    }

    fun applyPrivacySettings(settings: SettingsStore) {
        geckoRuntime.settings.setJavaScriptEnabled(settings.javaScriptEnabled)
        geckoRuntime.settings.contentBlocking.setAntiTracking(antiTrackingFor(settings))
    }

    private fun antiTrackingFor(settings: SettingsStore): Int =
        if (settings.adBlockEnabled) {
            ContentBlocking.AntiTracking.DEFAULT
        } else {
            ContentBlocking.AntiTracking.NONE
        }
}
