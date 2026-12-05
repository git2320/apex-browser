package com.apexbrwser

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.KeyEvent
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.URLUtil
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.apexbrwser.browser.BrowserTab
import com.apexbrwser.browser.UrlUtils
import com.apexbrwser.data.BrowserStore
import com.apexbrwser.data.SettingsStore
import com.apexbrwser.data.TabState
import com.apexbrwser.databinding.ActivityMainBinding
import com.apexbrwser.databinding.SheetTabsBinding
import com.apexbrwser.ui.DownloadsActivity
import com.apexbrwser.ui.ReaderActivity
import com.apexbrwser.ui.SettingsActivity
import com.apexbrwser.ui.TabAdapter
import com.apexbrwser.ui.UrlListActivity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PageExtractionController
import org.mozilla.geckoview.WebResponse
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: BrowserStore
    private lateinit var settings: SettingsStore
    private lateinit var geckoRuntime: GeckoRuntime
    private lateinit var geckoView: GeckoView
    private lateinit var defaultUserAgent: String

    private val tabs = mutableListOf<BrowserTab>()
    private var currentIndex = -1
    private var nextTabId = 1L
    private var pendingFilePrompt: FilePrompt? = null
    private var pendingFileResult: GeckoResult<PromptResponse>? = null
    private var fullscreen = false

    private var lastJavaScript = true
    private var lastDesktop = false

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val prompt = pendingFilePrompt
        val pending = pendingFileResult
        pendingFilePrompt = null
        pendingFileResult = null
        if (prompt == null || pending == null) return@registerForActivityResult

        if (result.resultCode != RESULT_OK || result.data == null) {
            pending.complete(prompt.dismiss())
            return@registerForActivityResult
        }

        val data = result.data
        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index)?.uri?.let { uris.add(it) }
            }
        }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }
        if (uris.isEmpty()) {
            pending.complete(prompt.dismiss())
        } else if (prompt.type == FilePrompt.Type.MULTIPLE) {
            pending.complete(prompt.confirm(this, uris.toTypedArray()))
        } else {
            pending.complete(prompt.confirm(this, uris.first()))
        }
    }

    private val urlListLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.getStringExtra(UrlListActivity.EXTRA_URL)?.let { loadUrl(it) }
        }
    }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (binding.addressBar.hasFocus()) {
                binding.addressBar.clearFocus()
                hideKeyboard()
                return
            }
            if (binding.findBar.isVisible) {
                hideFindBar()
                return
            }
            val tab = currentTab()
            when {
                tab?.canGoBack == true -> tab.session.goBack()
                tabs.size > 1 -> closeTab(tab ?: return)
                else -> moveTaskToBack(true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        store = BrowserStore(this)
        settings = SettingsStore(this)
        geckoRuntime = (application as ApexApp).geckoRuntime
        defaultUserAgent = runCatching {
            GeckoSession.getDefaultUserAgent()
        }.getOrDefault("")

        geckoView = GeckoView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.surface))
        }
        binding.webContainer.addView(geckoView)

        lastJavaScript = settings.javaScriptEnabled
        lastDesktop = settings.desktopMode

        applyWindowInsets()
        bindActions()
        setupFindBar()
        onBackPressedDispatcher.addCallback(this, backCallback)
        restoreState()
    }

    override fun onResume() {
        super.onResume()
        currentTab()?.session?.setActive(true)

        val settingsChanged = lastJavaScript != settings.javaScriptEnabled ||
            lastDesktop != settings.desktopMode
        lastJavaScript = settings.javaScriptEnabled
        lastDesktop = settings.desktopMode
        applySettingsToAllTabs()
        if (settingsChanged) {
            currentTab()?.session?.reload()
        }
    }

    override fun onPause() {
        saveState()
        currentTab()?.session?.setActive(false)
        super.onPause()
    }

    override fun onDestroy() {
        geckoView.releaseSession()
        tabs.forEach { tab ->
            runCatching { tab.session.setActive(false) }
            runCatching { tab.session.close() }
        }
        tabs.clear()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val url = intent.data?.toString()
        val shared = UrlUtils.fromShareIntent(intent.getStringExtra(Intent.EXTRA_TEXT))
        when {
            !url.isNullOrBlank() -> createTab(false, url, switchTo = true)
            !shared.isNullOrBlank() -> createTab(
                false,
                UrlUtils.normalize(shared, settings),
                switchTo = true
            )
        }
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.topBar.updatePadding(top = bars.top + dp(8))
            binding.root.updatePadding(
                left = bars.left,
                right = bars.right,
                bottom = max(bars.bottom, ime.bottom)
            )
            binding.bottomBar.updatePadding(bottom = 0)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun bindActions() {
        binding.addressBar.setOnEditorActionListener { _, actionId, event ->
            val isGo = actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER &&
                    event.action == KeyEvent.ACTION_DOWN)
            if (isGo) {
                navigateFromAddress()
                true
            } else {
                false
            }
        }
        binding.addressBar.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) binding.addressBar.selectAll()
        }
        binding.refreshButton.setOnClickListener {
            val tab = currentTab() ?: return@setOnClickListener
            if (tab.progress < 100) tab.session.stop() else tab.session.reload()
        }
        binding.securityIcon.setOnClickListener { showSiteInfo() }
        binding.tabCountCard.setOnClickListener { showTabs() }
        binding.tabsButton.setOnClickListener { showTabs() }
        binding.backButton.setOnClickListener {
            currentTab()?.takeIf { it.canGoBack }?.session?.goBack()
        }
        binding.forwardButton.setOnClickListener {
            currentTab()?.takeIf { it.canGoForward }?.session?.goForward()
        }
        binding.homeButton.setOnClickListener { loadHome() }
        binding.moreButton.setOnClickListener { showMenu() }
    }

    private fun setupFindBar() {
        binding.findInput.doAfterTextChanged { text ->
            findInPage(text?.toString().orEmpty(), backwards = false)
        }
        binding.findInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                findInPage(binding.findInput.text.toString(), backwards = false)
                true
            } else {
                false
            }
        }
        binding.findPrev.setOnClickListener {
            findInPage(binding.findInput.text.toString(), backwards = true)
        }
        binding.findNext.setOnClickListener {
            findInPage(binding.findInput.text.toString(), backwards = false)
        }
        binding.findClose.setOnClickListener { hideFindBar() }
    }

    private fun restoreState() {
        val startUrl = intent?.data?.toString()
        val shared = UrlUtils.fromShareIntent(intent?.getStringExtra(Intent.EXTRA_TEXT))

        if (!startUrl.isNullOrBlank()) {
            createTab(false, startUrl, switchTo = true)
        } else if (!shared.isNullOrBlank()) {
            createTab(
                false,
                UrlUtils.normalize(shared, settings),
                switchTo = true
            )
        } else {
            val saved = store.loadTabs()
            if (saved.tabs.isEmpty()) {
                createTab(false, UrlUtils.HOME_URL, switchTo = true)
            } else {
                saved.tabs.take(MAX_RESTORED_TABS).forEach {
                    createTab(it.incognito, it.url, switchTo = false)
                }
                showTab(saved.currentIndex.coerceIn(0, tabs.lastIndex))
            }
        }
    }

    private fun saveState() {
        val persistent = tabs.filter {
            !it.incognito && !UrlUtils.isHome(it.url) && it.url.isNotBlank()
        }
        val current = currentTab()
        val index = if (current == null) {
            0
        } else {
            persistent.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        }
        store.saveTabs(
            persistent.map { TabState(it.url, it.title, false) },
            index
        )
    }

    private fun createTab(
        incognito: Boolean,
        url: String,
        switchTo: Boolean
    ): BrowserTab {
        val sessionSettings = GeckoSessionSettings.Builder()
            .usePrivateMode(incognito)
            .useTrackingProtection(settings.adBlockEnabled)
            .allowJavascript(settings.javaScriptEnabled)
            .userAgentMode(
                if (settings.desktopMode) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
            )
            .viewportMode(
                if (settings.desktopMode) {
                    GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                }
            )
            .suspendMediaWhenInactive(false)
            .build()

        val session = GeckoSession(sessionSettings)
        val tab = BrowserTab(nextTabId++, incognito, session)
        tabs.add(tab)
        configureTab(tab)
        val initialUrl = if (url.isBlank()) UrlUtils.HOME_URL else url
        session.open(geckoRuntime)
        session.setActive(false)
        session.loadUri(initialUrl)
        if (switchTo) showTab(tabs.lastIndex)
        return tab
    }

    private fun configureTab(tab: BrowserTab) {
        val session = tab.session

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String,
                perms: MutableList<PermissionDelegate.ContentPermission>?,
                hasUserGesture: Boolean
            ) {
                tab.url = url
                if (currentTab() === tab) updateUi()
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                tab.canGoBack = canGoBack
                if (currentTab() === tab) updateUi()
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                tab.canGoForward = canGoForward
                if (currentTab() === tab) updateUi()
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                if (handleSpecialUrl(request.uri, tab)) {
                    return GeckoResult.deny()
                }
                return GeckoResult.allow()
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String
            ): GeckoResult<GeckoSession> {
                val newTab = createTab(tab.incognito, "about:blank", switchTo = false)
                showTab(tabs.indexOf(newTab))
                return GeckoResult.fromValue(newTab.session)
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String,
                error: org.mozilla.geckoview.WebRequestError
            ): GeckoResult<String>? {
                return null
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                tab.url = url
                tab.progress = 0
                if (currentTab() === tab) {
                    binding.progressBar.isVisible = true
                    binding.progressBar.progress = 0
                    binding.findStatus.text = ""
                    updateUi()
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                tab.progress = 100
                if (success) {
                    recordHistory(tab)
                }
                if (currentTab() === tab) {
                    binding.progressBar.isVisible = false
                    updateUi()
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                tab.progress = progress
                if (currentTab() === tab) {
                    binding.progressBar.isVisible = progress < 100
                    binding.progressBar.progress = progress
                }
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                tab.isSecure = securityInfo.isSecure
                if (currentTab() === tab) updateUi()
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                tab.title = title.orEmpty()
                if (currentTab() === tab) updateUi()
            }

            override fun onExternalResponse(
                session: GeckoSession,
                response: WebResponse
            ) {
                startDownload(response)
            }

            override fun onCloseRequest(session: GeckoSession) {
                closeTab(tab)
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                setFullscreen(fullScreen)
            }

            override fun onCrash(session: GeckoSession) {
                Toast.makeText(
                    this@MainActivity,
                    R.string.page_crashed,
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onFilePrompt(
                session: GeckoSession,
                prompt: FilePrompt
            ): GeckoResult<PromptResponse> {
                pendingFilePrompt?.let { old ->
                    pendingFileResult?.complete(old.dismiss())
                }
                val result = GeckoResult<PromptResponse>()
                pendingFilePrompt = prompt
                pendingFileResult = result
                return try {
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = if (prompt.mimeTypes.isNotEmpty()) {
                            prompt.mimeTypes[0]
                        } else {
                            "*/*"
                        }
                        if (prompt.mimeTypes.size > 1) {
                            putExtra(Intent.EXTRA_MIME_TYPES, prompt.mimeTypes)
                        }
                        if (prompt.type == FilePrompt.Type.MULTIPLE) {
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                    }
                    fileChooserLauncher.launch(intent)
                    result
                } catch (_: Exception) {
                    pendingFilePrompt = null
                    pendingFileResult = null
                    GeckoResult.fromValue(prompt.dismiss())
                }
            }

            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: PromptDelegate.AlertPrompt
            ): GeckoResult<PromptResponse> {
                val result = GeckoResult<PromptResponse>()
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle(prompt.title)
                    .setMessage(prompt.message)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        result.complete(prompt.dismiss())
                    }
                    .setOnCancelListener { result.complete(prompt.dismiss()) }
                    .show()
                return result
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: PromptDelegate.ButtonPrompt
            ): GeckoResult<PromptResponse> {
                val result = GeckoResult<PromptResponse>()
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle(prompt.title)
                    .setMessage(prompt.message)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        result.complete(prompt.confirm(0))
                    }
                    .setNegativeButton(android.R.string.cancel) { _, _ ->
                        result.complete(prompt.confirm(1))
                    }
                    .setOnCancelListener { result.complete(prompt.dismiss()) }
                    .show()
                return result
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: PromptDelegate.TextPrompt
            ): GeckoResult<PromptResponse> {
                val result = GeckoResult<PromptResponse>()
                val input = android.widget.EditText(this@MainActivity).apply {
                    setText(prompt.defaultValue.orEmpty())
                    setSingleLine()
                }
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle(prompt.title)
                    .setMessage(prompt.message)
                    .setView(input)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        result.complete(prompt.confirm(input.text.toString()))
                    }
                    .setNegativeButton(android.R.string.cancel) { _, _ ->
                        result.complete(prompt.dismiss())
                    }
                    .setOnCancelListener { result.complete(prompt.dismiss()) }
                    .show()
                return result
            }

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: PromptDelegate.ChoicePrompt
            ): GeckoResult<PromptResponse> {
                val result = GeckoResult<PromptResponse>()
                val choices = prompt.choices
                val labels = choices.map { it.label ?: it.id }.toTypedArray()
                val builder = MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle(prompt.title)
                    .setMessage(prompt.message)
                    .setNegativeButton(android.R.string.cancel) { _, _ ->
                        result.complete(prompt.dismiss())
                    }
                    .setOnCancelListener { result.complete(prompt.dismiss()) }

                if (prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE) {
                    val checked = BooleanArray(choices.size) { choices[it].selected }
                    builder.setMultiChoiceItems(labels, checked) { _, which, value ->
                        checked[which] = value
                    }
                    builder.setPositiveButton(android.R.string.ok) { _, _ ->
                        val ids = choices.indices
                            .filter { checked[it] }
                            .map { choices[it].id }
                            .toTypedArray()
                        result.complete(prompt.confirm(ids))
                    }
                } else {
                    val selected = choices.indexOfFirst { it.selected }.coerceAtLeast(0)
                    builder.setSingleChoiceItems(labels, selected) { _, which ->
                        result.complete(prompt.confirm(choices[which]))
                    }
                }
                builder.show()
                return result
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                permission: ContentPermission
            ): GeckoResult<Int> {
                return GeckoResult.fromValue(ContentPermission.VALUE_DENY)
            }

            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                callback.reject()
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                callback.reject()
            }
        }
    }

    private fun recordHistory(tab: BrowserTab) {
        if (!settings.saveHistory || tab.incognito) return
        if (!UrlUtils.isWebUrl(tab.url) || UrlUtils.isHome(tab.url)) return
        store.addHistory(tab.title, tab.url)
    }

    private fun currentTab(): BrowserTab? = tabs.getOrNull(currentIndex)

    private fun showTab(index: Int) {
        if (index !in tabs.indices) return
        currentTab()?.session?.setActive(false)
        currentIndex = index
        val tab = tabs[index]
        attachSession(tab)
        binding.findBar.isVisible = false
        binding.findInput.setText("")
        updateUi()
    }

    private fun attachSession(tab: BrowserTab) {
        geckoView.releaseSession()
        geckoView.setSession(tab.session)
        tab.session.setActive(true)
        tab.session.setFocused(true)
        geckoView.requestFocus()
    }

    private fun closeTab(tab: BrowserTab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        val wasCurrent = index == currentIndex
        val previousCurrent = currentTab()

        if (wasCurrent) {
            geckoView.releaseSession()
            runCatching { tab.session.setActive(false) }
        }
        tabs.removeAt(index)
        runCatching { tab.session.close() }

        if (tabs.isEmpty()) {
            currentIndex = -1
            createTab(false, UrlUtils.HOME_URL, switchTo = true)
            return
        }

        if (wasCurrent) {
            currentIndex = index.coerceAtMost(tabs.lastIndex)
            attachSession(tabs[currentIndex])
        } else {
            currentIndex = previousCurrent?.let { tabs.indexOf(it) } ?: 0
            if (currentIndex < 0) currentIndex = 0
            if (geckoView.session == null) {
                attachSession(tabs[currentIndex])
            }
        }
        updateUi()
    }

    private fun updateUi() {
        val tab = currentTab()
        val url = tab?.url.orEmpty()
        val isHome = UrlUtils.isHome(url) || url == "about:blank"

        if (!binding.addressBar.hasFocus()) {
            binding.addressBar.setText(if (isHome) "" else UrlUtils.displayUrl(url))
        }

        val icon = when {
            isHome -> R.drawable.ic_search
            url.startsWith("https://") -> R.drawable.ic_lock
            else -> R.drawable.ic_warning
        }
        binding.securityIcon.setImageResource(icon)
        val tint = when {
            isHome -> MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorOnSurfaceVariant
            )
            url.startsWith("https://") -> ContextCompat.getColor(this, R.color.apex_green)
            else -> ContextCompat.getColor(this, R.color.apex_amber)
        }
        binding.securityIcon.imageTintList = ColorStateList.valueOf(tint)
        binding.tabCount.text = tabs.size.toString()

        val canGoBack = tab?.canGoBack == true
        val canGoForward = tab?.canGoForward == true
        binding.backButton.isEnabled = canGoBack
        binding.backButton.alpha = if (canGoBack) 1f else 0.35f
        binding.forwardButton.isEnabled = canGoForward
        binding.forwardButton.alpha = if (canGoForward) 1f else 0.35f

        val loading = tab != null && tab.progress < 100 && !isHome
        binding.progressBar.isVisible = loading
        if (tab != null) binding.progressBar.progress = tab.progress
    }

    private fun navigateFromAddress() {
        val text = binding.addressBar.text.toString()
        binding.addressBar.clearFocus()
        hideKeyboard()
        if (text.isBlank()) {
            loadHome()
        } else {
            loadUrl(text)
        }
    }

    private fun loadUrl(input: String) {
        val tab = currentTab() ?: createTab(false, UrlUtils.HOME_URL, true)
        val url = UrlUtils.normalize(input, settings)
        if (handleSpecialUrl(url, tab)) return
        tab.session.loadUri(url)
        binding.addressBar.clearFocus()
        hideKeyboard()
    }

    private fun loadHome() {
        val tab = currentTab() ?: createTab(false, UrlUtils.HOME_URL, true)
        tab.session.loadUri(UrlUtils.HOME_URL)
        binding.addressBar.clearFocus()
        hideKeyboard()
    }

    private fun handleSpecialUrl(url: String, tab: BrowserTab? = currentTab()): Boolean {
        val lower = url.lowercase()
        return when {
            lower.startsWith("apex://search") -> {
                val query = Uri.parse(url).getQueryParameter("q").orEmpty()
                if (query.isBlank()) {
                    tab?.session?.loadUri(UrlUtils.HOME_URL)
                } else {
                    tab?.session?.loadUri(settings.searchUrl(query))
                }
                true
            }
            lower.startsWith("apex://settings") -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            lower.startsWith("apex://bookmarks") -> {
                openUrlList(UrlListActivity.MODE_BOOKMARKS)
                true
            }
            lower.startsWith("apex://history") -> {
                openUrlList(UrlListActivity.MODE_HISTORY)
                true
            }
            lower.startsWith("apex://downloads") -> {
                startActivity(Intent(this, DownloadsActivity::class.java))
                true
            }
            lower.startsWith("apex://") -> {
                tab?.session?.loadUri(UrlUtils.HOME_URL)
                true
            }
            lower.startsWith("intent:") -> {
                openExternal(url)
                true
            }
            lower.startsWith("mailto:") ||
                lower.startsWith("tel:") ||
                lower.startsWith("sms:") ||
                lower.startsWith("market:") -> {
                openExternal(url)
                true
            }
            else -> false
        }
    }

    private fun openUrlList(mode: String) {
        urlListLauncher.launch(
            Intent(this, UrlListActivity::class.java)
                .putExtra(UrlListActivity.EXTRA_MODE, mode)
        )
    }

    private fun showTabs() {
        val sheet = SheetTabsBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(this)
        dialog.setContentView(sheet.root)
        sheet.tabList.layoutManager = LinearLayoutManager(this)

        lateinit var adapter: TabAdapter
        adapter = TabAdapter(
            tabs = tabs,
            onSelect = { index ->
                showTab(index)
                dialog.dismiss()
            },
            onClose = { tab ->
                closeTab(tab)
                adapter.refresh(currentIndex)
                sheet.emptyTabs.isVisible = tabs.isEmpty()
                sheet.tabList.isVisible = tabs.isNotEmpty()
            }
        )
        adapter.currentIndex = currentIndex
        sheet.tabList.adapter = adapter

        sheet.newTabButton.setOnClickListener {
            createTab(false, UrlUtils.HOME_URL, switchTo = true)
            dialog.dismiss()
        }
        sheet.newPrivateTabButton.setOnClickListener {
            createTab(true, UrlUtils.HOME_URL, switchTo = true)
            Toast.makeText(this, R.string.private_tab_note, Toast.LENGTH_LONG).show()
            dialog.dismiss()
        }

        dialog.behavior.peekHeight =
            (resources.displayMetrics.heightPixels * 0.75).toInt()
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.setOnShowListener {
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
    }

    private fun showMenu() {
        val tab = currentTab()
        val url = tab?.url.orEmpty()
        val isPage = tab != null && UrlUtils.isWebUrl(url) && !UrlUtils.isHome(url)
        val popup = PopupMenu(this, binding.moreButton)
        val menu = popup.menu

        menu.add(Menu.NONE, MENU_NEW_TAB, 0, R.string.new_tab)
        menu.add(Menu.NONE, MENU_NEW_PRIVATE, 1, R.string.new_private_tab)
        menu.add(Menu.NONE, MENU_BOOKMARKS, 2, R.string.bookmarks)
        menu.add(Menu.NONE, MENU_HISTORY, 3, R.string.history)
        menu.add(Menu.NONE, MENU_DOWNLOADS, 4, R.string.downloads)
        menu.add(Menu.NONE, MENU_READER, 5, R.string.reader_mode)
        menu.add(Menu.NONE, MENU_FIND, 6, R.string.find_in_page)
        menu.add(
            Menu.NONE,
            MENU_BOOKMARK,
            7,
            if (store.isBookmarked(url)) R.string.remove_bookmark else R.string.add_bookmark
        )
        menu.add(Menu.NONE, MENU_SHARE, 8, R.string.share)
        menu.add(Menu.NONE, MENU_COPY, 9, R.string.copy_link)
        menu.add(Menu.NONE, MENU_OPEN_EXTERNAL, 10, R.string.open_in_browser)
        menu.add(
            Menu.NONE,
            MENU_DESKTOP,
            11,
            if (settings.desktopMode) R.string.desktop_site_on else R.string.desktop_site_off
        )
        menu.add(Menu.NONE, MENU_SETTINGS, 12, R.string.settings)

        menu.findItem(MENU_READER).isVisible = isPage
        menu.findItem(MENU_BOOKMARK).isVisible = isPage
        menu.findItem(MENU_SHARE).isVisible = isPage
        menu.findItem(MENU_COPY).isVisible = isPage
        menu.findItem(MENU_OPEN_EXTERNAL).isVisible = isPage

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_NEW_TAB -> {
                    createTab(false, UrlUtils.HOME_URL, switchTo = true)
                    true
                }
                MENU_NEW_PRIVATE -> {
                    createTab(true, UrlUtils.HOME_URL, switchTo = true)
                    Toast.makeText(this, R.string.private_tab_note, Toast.LENGTH_LONG).show()
                    true
                }
                MENU_BOOKMARKS -> {
                    openUrlList(UrlListActivity.MODE_BOOKMARKS)
                    true
                }
                MENU_HISTORY -> {
                    openUrlList(UrlListActivity.MODE_HISTORY)
                    true
                }
                MENU_DOWNLOADS -> {
                    startActivity(Intent(this, DownloadsActivity::class.java))
                    true
                }
                MENU_READER -> {
                    openReaderMode()
                    true
                }
                MENU_FIND -> {
                    showFindBar()
                    true
                }
                MENU_BOOKMARK -> {
                    toggleBookmark()
                    true
                }
                MENU_SHARE -> {
                    shareCurrent()
                    true
                }
                MENU_COPY -> {
                    copyCurrent()
                    true
                }
                MENU_OPEN_EXTERNAL -> {
                    currentTab()?.url?.let { openExternal(it) }
                    true
                }
                MENU_DESKTOP -> {
                    toggleDesktopMode()
                    true
                }
                MENU_SETTINGS -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun showSiteInfo() {
        val tab = currentTab()
        val url = tab?.url.orEmpty()
        val message = when {
            UrlUtils.isHome(url) -> getString(R.string.site_info_internal)
            tab?.isSecure == true -> getString(R.string.site_info_secure)
            else -> getString(R.string.site_info_insecure)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.site_info)
            .setMessage(if (url.isBlank()) message else "$url\n\n$message")
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showFindBar() {
        binding.findBar.isVisible = true
        binding.findInput.setText("")
        binding.findInput.requestFocus()
        currentTab()?.session?.finder?.clear()
        binding.findInput.post { showKeyboard(binding.findInput) }
    }

    private fun hideFindBar() {
        binding.findBar.isVisible = false
        binding.findInput.clearFocus()
        currentTab()?.session?.finder?.clear()
        binding.findStatus.text = ""
        hideKeyboard()
    }

    private fun findInPage(query: String, backwards: Boolean) {
        val tab = currentTab() ?: return
        if (query.isBlank()) {
            tab.session.finder.clear()
            binding.findStatus.text = ""
            return
        }
        val flags = if (backwards) {
            GeckoSession.FINDER_FIND_BACKWARDS
        } else {
            GeckoSession.FINDER_FIND_FORWARD
        }
        tab.session.finder.find(query, flags).accept(
            { result ->
                if (currentTab() === tab) {
                    binding.findStatus.text = if (result.total > 0) {
                        "${result.current}/${result.total}"
                    } else {
                        "0/0"
                    }
                }
            },
            {
                if (currentTab() === tab) binding.findStatus.text = "0/0"
            }
        )
    }

    private fun openReaderMode() {
        val tab = currentTab() ?: return
        if (!UrlUtils.isWebUrl(tab.url) || UrlUtils.isHome(tab.url)) {
            Toast.makeText(this, R.string.reader_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val extractor = tab.session.sessionPageExtractor
        extractor.getPageMetadata().accept(
            { metadata ->
                if (!metadata.isReaderable) {
                    Toast.makeText(
                        this,
                        R.string.reader_unavailable,
                        Toast.LENGTH_SHORT
                    ).show()
                    return@accept
                }
                extractor.getPageContent(
                    PageExtractionController.ContentParams(true, false)
                ).accept(
                    { html ->
                        if (html.isBlank()) {
                            Toast.makeText(
                                this,
                                R.string.reader_unavailable,
                                Toast.LENGTH_SHORT
                            ).show()
                            return@accept
                        }
                        startActivity(
                            Intent(this, ReaderActivity::class.java)
                                .putExtra(
                                    ReaderActivity.EXTRA_TITLE,
                                    tab.title.ifBlank { tab.url }
                                )
                                .putExtra(ReaderActivity.EXTRA_HTML, html)
                                .putExtra(ReaderActivity.EXTRA_URL, tab.url)
                        )
                    },
                    {
                        Toast.makeText(
                            this,
                            R.string.reader_unavailable,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            },
            {
                Toast.makeText(
                    this,
                    R.string.reader_unavailable,
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    private fun toggleBookmark() {
        val tab = currentTab() ?: return
        if (!UrlUtils.isWebUrl(tab.url)) return
        val bookmarked = store.toggleBookmark(
            tab.title.ifBlank { tab.url },
            tab.url
        )
        Toast.makeText(
            this,
            if (bookmarked) R.string.bookmark_added else R.string.bookmark_removed,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun shareCurrent() {
        val url = currentTab()?.url ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }

    private fun copyCurrent() {
        val url = currentTab()?.url ?: return
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("url", url))
        Toast.makeText(this, R.string.link_copied, Toast.LENGTH_SHORT).show()
    }

    private fun toggleDesktopMode() {
        settings.desktopMode = !settings.desktopMode
        lastDesktop = settings.desktopMode
        applySettingsToAllTabs()
        currentTab()?.session?.reload()
    }

    private fun applySettingsToAllTabs() {
        (application as ApexApp).applyPrivacySettings(settings)
        tabs.forEach { tab ->
            tab.session.settings.allowJavascript = settings.javaScriptEnabled
            tab.session.settings.userAgentMode =
                if (settings.desktopMode) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
            tab.session.settings.viewportMode =
                if (settings.desktopMode) {
                    GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                }
            tab.session.settings.useTrackingProtection = settings.adBlockEnabled
        }
    }

    private fun setFullscreen(enabled: Boolean) {
        fullscreen = enabled
        binding.topBar.isVisible = !enabled
        binding.bottomBar.isVisible = !enabled
        if (enabled) {
            binding.findBar.isVisible = false
        }
    }

    private fun startDownload(response: WebResponse) {
        val url = response.uri
        if (url.isBlank()) return
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            Toast.makeText(
                this,
                R.string.blob_download_unsupported,
                Toast.LENGTH_LONG
            ).show()
            return
        }
        try {
            val contentType = response.headers.entries
                .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
                ?.value
            val contentDisposition = response.headers.entries
                .firstOrNull { it.key.equals("content-disposition", ignoreCase = true) }
                ?.value
            val request = DownloadManager.Request(Uri.parse(url))
            if (!contentType.isNullOrBlank()) request.setMimeType(contentType)
            request.addRequestHeader(
                "User-Agent",
                defaultUserAgent.ifBlank { GeckoSession.getDefaultUserAgent() }
            )
            val fileName = URLUtil.guessFileName(url, contentDisposition, contentType)
            request.setTitle(fileName)
            request.setDescription(getString(R.string.download_running))
            request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            )
            request.setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                fileName
            )
            request.allowScanningByMediaScanner()
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openExternal(url: String) {
        try {
            val intent = if (url.startsWith("intent:")) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showKeyboard(view: View) {
        val manager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        manager.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val manager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        manager.hideSoftInputFromWindow(binding.root.windowToken, 0)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MENU_NEW_TAB = 100
        private const val MENU_NEW_PRIVATE = 101
        private const val MENU_BOOKMARKS = 102
        private const val MENU_HISTORY = 103
        private const val MENU_DOWNLOADS = 104
        private const val MENU_READER = 105
        private const val MENU_FIND = 106
        private const val MENU_BOOKMARK = 107
        private const val MENU_SHARE = 108
        private const val MENU_COPY = 109
        private const val MENU_OPEN_EXTERNAL = 110
        private const val MENU_DESKTOP = 111
        private const val MENU_SETTINGS = 112
        private const val MAX_RESTORED_TABS = 8
    }
}
