package com.apexbrwser.ui

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.isVisible
import com.apexbrwser.BuildConfig
import com.apexbrwser.R
import com.apexbrwser.data.BrowserStore
import com.apexbrwser.data.SettingsStore
import com.apexbrwser.databinding.ActivitySettingsBinding
import com.apexbrwser.databinding.ItemSettingRowBinding
import com.apexbrwser.databinding.ItemSettingSwitchBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var settings: SettingsStore
    private lateinit var store: BrowserStore
    private lateinit var engineRow: ItemSettingRowBinding
    private lateinit var themeRow: ItemSettingRowBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }

        settings = SettingsStore(this)
        store = BrowserStore(this)
        buildRows()
    }

    private fun buildRows() {
        addSection(R.string.search_engine)
        engineRow = addRow(
            title = getString(R.string.search_engine),
            subtitle = getString(R.string.search_engine_summary),
            value = settings.engineName
        ) { showSearchEngineDialog() }

        addSection(R.string.appearance)
        themeRow = addRow(
            title = getString(R.string.appearance),
            subtitle = getString(R.string.appearance_summary),
            value = getString(themeLabel())
        ) { showThemeDialog() }

        addSection(R.string.privacy)
        addSwitch(
            title = getString(R.string.ad_blocking),
            subtitle = getString(R.string.ad_blocking_summary),
            checked = settings.adBlockEnabled
        ) { settings.adBlockEnabled = it }
        addSwitch(
            title = getString(R.string.javascript),
            subtitle = getString(R.string.javascript_summary),
            checked = settings.javaScriptEnabled
        ) { settings.javaScriptEnabled = it }
        addSwitch(
            title = getString(R.string.load_images),
            subtitle = getString(R.string.load_images_summary),
            checked = settings.loadImages
        ) { settings.loadImages = it }
        addSwitch(
            title = getString(R.string.desktop_site),
            subtitle = getString(R.string.desktop_site_summary),
            checked = settings.desktopMode
        ) { settings.desktopMode = it }
        addSwitch(
            title = getString(R.string.save_history),
            subtitle = getString(R.string.save_history_summary),
            checked = settings.saveHistory
        ) { settings.saveHistory = it }

        addSection(R.string.data_section)
        addRow(
            title = getString(R.string.clear_browsing_data),
            subtitle = getString(R.string.clear_browsing_data_summary),
            value = ""
        ) { confirmClearBrowsingData() }

        addSection(R.string.about)
        addRow(
            title = getString(R.string.about),
            subtitle = getString(R.string.about_summary, BuildConfig.VERSION_NAME),
            value = ""
        ) { showAbout() }
    }

    private fun addSection(titleRes: Int) {
        val label = TextView(this).apply {
            setText(titleRes)
            setPadding(dp(20), dp(20), dp(20), dp(6))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(
                MaterialColors.getColor(
                    binding.root,
                    com.google.android.material.R.attr.colorPrimary
                )
            )
        }
        binding.settingsContainer.addView(label)
    }

    private fun addSwitch(
        title: String,
        subtitle: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): ItemSettingSwitchBinding {
        val row = ItemSettingSwitchBinding.inflate(
            layoutInflater,
            binding.settingsContainer,
            false
        )
        row.settingTitle.text = title
        row.settingSubtitle.text = subtitle
        row.settingSwitch.isChecked = checked
        row.settingSwitch.setOnCheckedChangeListener { _, value -> onChange(value) }
        binding.settingsContainer.addView(
            row.root,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return row
    }

    private fun addRow(
        title: String,
        subtitle: String,
        value: String,
        onClick: () -> Unit
    ): ItemSettingRowBinding {
        val row = ItemSettingRowBinding.inflate(
            layoutInflater,
            binding.settingsContainer,
            false
        )
        row.settingTitle.text = title
        row.settingSubtitle.text = subtitle
        row.settingSubtitle.isVisible = subtitle.isNotBlank()
        row.settingValue.text = value
        row.settingValue.isVisible = value.isNotBlank()
        row.root.setOnClickListener { onClick() }
        binding.settingsContainer.addView(
            row.root,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return row
    }

    private fun showSearchEngineDialog() {
        val labels = arrayOf(
            "Google",
            "DuckDuckGo",
            "Bing",
            "Brave Search"
        )
        val values = arrayOf(
            SettingsStore.ENGINE_GOOGLE,
            SettingsStore.ENGINE_DUCKDUCKGO,
            SettingsStore.ENGINE_BING,
            SettingsStore.ENGINE_BRAVE
        )
        val checked = values.indexOf(settings.searchEngine).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.search_engine)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                settings.searchEngine = values[which]
                engineRow.settingValue.text = settings.engineName
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showThemeDialog() {
        val labels = arrayOf(
            getString(R.string.appearance_system),
            getString(R.string.appearance_light),
            getString(R.string.appearance_dark)
        )
        val modes = intArrayOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES
        )
        val checked = modes.indexOf(settings.themeMode).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.appearance)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                settings.themeMode = modes[which]
                AppCompatDelegate.setDefaultNightMode(modes[which])
                themeRow.settingValue.text = getString(themeLabel())
                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun themeLabel(): Int = when (settings.themeMode) {
        AppCompatDelegate.MODE_NIGHT_NO -> R.string.appearance_light
        AppCompatDelegate.MODE_NIGHT_YES -> R.string.appearance_dark
        else -> R.string.appearance_system
    }

    private fun confirmClearBrowsingData() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.clear_browsing_data)
            .setMessage(R.string.clear_browsing_data_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ -> clearBrowsingData() }
            .show()
    }

    private fun clearBrowsingData() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        val webView = WebView(this)
        webView.clearCache(true)
        webView.clearHistory()
        webView.destroy()
        store.clearHistory()
        Toast.makeText(this, R.string.browsing_data_cleared, Toast.LENGTH_SHORT).show()
    }

    private fun showAbout() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.about)
            .setMessage(getString(R.string.about_message, BuildConfig.VERSION_NAME))
            .setNegativeButton(android.R.string.ok, null)
            .setNeutralButton(R.string.source_code) { _, _ ->
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/git2320/apex-browser")
                    )
                )
            }
            .show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
