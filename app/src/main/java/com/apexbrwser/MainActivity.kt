package com.apexbrwser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.view.KeyEvent
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.webkit.WebViewAssetLoader
import com.apexbrwser.browser.AdBlocker
import com.apexbrwser.browser.BrowserTab
import com.apexbrwser.browser.ReaderExtractor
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
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: BrowserStore
    private lateinit var settings: SettingsStore
    private lateinit var adBlocker: AdBlocker
    private lateinit var assetLoader: WebViewAssetLoader
    private lateinit var defaultUserAgent: String

    private val tabs = mutableListOf<BrowserTab>()
    private var currentIndex = -1
    private var nextTabId = 1L
    private var pendingFileChooser: ValueCallback<Array<Uri>>? = null

    private var lastJavaScript = true
    private var lastImages = true
    private var lastDesktop = false

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileChooser
        pendingFileChooser = null
        callback?.onReceiveValue(
            WebChromeClient.FileChooserParams.parseResult(
                result.resultCode,
                result.data
            )
        )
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
            val webView = currentTab()?.webView
            when {
                webView?.canGoBack() == true -> webView.goBack()
                tabs.size > 1 -> closeTab(currentTab() ?: return)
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
        adBlocker = AdBlocker(this)
        assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        defaultUserAgent = WebSettings.getDefaultUserAgent(this)

        lastJavaScript = settings.javaScriptEnabled
        lastImages = settings.loadImages
        lastDesktop = settings.desktopMode

        applyWindowInsets()
        bindActions()
        setupFindBar()
        onBackPressedDispatcher.addCallback(this, backCallback)
        restoreState()
    }

    override fun onResume() {
        super.onResume()
        currentTab()?.webView?.onResume()

        val settingsChanged = lastJavaScript != settings.javaScriptEnabled ||
            lastImages != settings.loadImages ||
            lastDesktop != settings.desktopMode
        lastJavaScript = settings.javaScriptEnabled
        lastImages = settings.loadImages
        lastDesktop = settings.desktopMode
        applySettingsToAllTabs()
        if (settingsChanged) {
            currentTab()?.webView?.reload()
        }
    }

    override fun onPause() {
        saveState()
        tabs.forEach { it.webView.onPause() }
        super.onPause()
    }

    override fun onDestroy() {
        tabs.forEach { tab ->
            tab.webView.removeAllViews()
            tab.webView.destroy()
        }
        tabs.clear()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent == null) return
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
            val webView = currentTab()?.webView ?: return@setOnClickListener
            if (webView.progress < 100) webView.stopLoading() else webView.reload()
        }
        binding.securityIcon.setOnClickListener { showSiteInfo() }
        binding.tabCountCard.setOnClickListener { showTabs() }
        binding.tabsButton.setOnClickListener { showTabs() }
        binding.backButton.setOnClickListener {
            currentTab()?.webView?.takeIf { it.canGoBack() }?.goBack()
        }
        binding.forwardButton.setOnClickListener {
            currentTab()?.webView?.takeIf { it.canGoForward() }?.goForward()
        }
        binding.homeButton.setOnClickListener { loadHome() }
        binding.moreButton.setOnClickListener { showMenu() }
    }

    private fun setupFindBar() {
        binding.findInput.doAfterTextChanged { text ->
            findInPage(text?.toString().orEmpty())
        }
        binding.findInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                findInPage(binding.findInput.text.toString())
                true
            } else {
                false
            }
        }
        binding.findPrev.setOnClickListener {
            currentTab()?.webView?.findNext(false)
        }
        binding.findNext.setOnClickListener {
            currentTab()?.webView?.findNext(true)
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
        val tab = BrowserTab(nextTabId++, incognito, WebView(this))
        tabs.add(tab)
        configureTab(tab)
        val initialUrl = if (url.isBlank()) UrlUtils.HOME_URL else url
        tab.webView.loadUrl(initialUrl)
        if (switchTo) showTab(tabs.lastIndex)
        return tab
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureTab(tab: BrowserTab) {
        val webView = tab.webView
        with(webView.settings) {
            javaScriptEnabled = settings.javaScriptEnabled
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = settings.loadImages
            blockNetworkImage = !settings.loadImages
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            userAgentString = if (settings.desktopMode) {
                DESKTOP_USER_AGENT
            } else {
                defaultUserAgent
            }
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = if (tab.incognito) {
                WebSettings.LOAD_NO_CACHE
            } else {
                WebSettings.LOAD_DEFAULT
            }
            safeBrowsingEnabled = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                isAlgorithmicDarkeningAllowed = true
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                this.forceDark = WebSettings.FORCE_DARK_AUTO
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, !tab.incognito)
        webView.setBackgroundColor(ContextCompat.getColor(this, R.color.surface))

        webView.setFindListener { active, total, _ ->
            if (currentTab() === tab) {
                binding.findStatus.text = if (total > 0) "$active/$total" else "0/0"
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                val asset = assetLoader.shouldInterceptRequest(request.url)
                if (asset != null) return asset
                if (settings.adBlockEnabled &&
                    adBlocker.shouldBlock(request.url.toString())
                ) {
                    return WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        ByteArrayInputStream(ByteArray(0))
                    )
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean = handleSpecialUrl(request.url.toString())

            override fun onPageStarted(
                view: WebView,
                url: String,
                favicon: android.graphics.Bitmap?
            ) {
                tab.url = url
                if (currentTab() === tab) {
                    binding.progressBar.isVisible = true
                    binding.progressBar.progress = 0
                    binding.findStatus.text = ""
                }
                updateUi()
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!tabs.contains(tab)) return
                tab.url = view.url ?: url
                tab.title = view.title.orEmpty()
                if (settings.adBlockEnabled) injectAdBlockCss(view)
                if (settings.saveHistory &&
                    !tab.incognito &&
                    UrlUtils.isWebUrl(tab.url) &&
                    !UrlUtils.isHome(tab.url)
                ) {
                    store.addHistory(tab.title, tab.url)
                }
                if (currentTab() === tab) {
                    binding.progressBar.isVisible = false
                }
                updateUi()
            }

            override fun doUpdateVisitedHistory(
                view: WebView,
                url: String,
                isReload: Boolean
            ) {
                tab.url = url
                updateUi()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (currentTab()?.webView === view) {
                    binding.progressBar.isVisible = newProgress < 100
                    binding.progressBar.progress = newProgress
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (view == null) return
                val target = tabs.firstOrNull { it.webView === view } ?: return
                target.title = title.orEmpty()
                if (currentTab() === target) updateUi()
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message
            ): Boolean {
                val parent = tabs.firstOrNull { it.webView === view } ?: return false
                val newTab = createTab(
                    parent.incognito,
                    "about:blank",
                    switchTo = false
                )
                val transport = resultMsg.obj as? WebView.WebViewTransport
                    ?: return false
                transport.webView = newTab.webView
                resultMsg.sendToTarget()
                showTab(tabs.indexOf(newTab))
                return true
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null) return false
                pendingFileChooser?.onReceiveValue(null)
                pendingFileChooser = filePathCallback
                return try {
                    val intent = fileChooserParams?.createIntent()
                        ?: Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*" }
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    pendingFileChooser = null
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.deny()
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, false, false)
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        }
    }

    private fun currentTab(): BrowserTab? = tabs.getOrNull(currentIndex)

    private fun showTab(index: Int) {
        if (index !in tabs.indices) return
        currentTab()?.let { old ->
            old.webView.onPause()
            if (old.webView.parent === binding.webContainer) {
                binding.webContainer.removeView(old.webView)
            }
        }
        currentIndex = index
        val tab = tabs[index]
        binding.webContainer.removeAllViews()
        binding.webContainer.addView(
            tab.webView,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        tab.webView.onResume()
        tab.webView.requestFocus()
        binding.findBar.isVisible = false
        binding.findInput.setText("")
        updateUi()
    }

    private fun attachTab(tab: BrowserTab) {
        binding.webContainer.removeAllViews()
        binding.webContainer.addView(
            tab.webView,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        tab.webView.onResume()
        tab.webView.requestFocus()
    }

    private fun closeTab(tab: BrowserTab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        val wasCurrent = index == currentIndex
        val previousCurrent = currentTab()
        tabs.removeAt(index)

        if (tab.webView.parent === binding.webContainer) {
            binding.webContainer.removeView(tab.webView)
        }
        tab.webView.stopLoading()
        tab.webView.loadUrl("about:blank")
        tab.webView.clearHistory()
        tab.webView.clearCache(true)
        tab.webView.removeAllViews()
        tab.webView.destroy()

        if (tabs.isEmpty()) {
            currentIndex = -1
            createTab(false, UrlUtils.HOME_URL, switchTo = true)
            return
        }

        if (wasCurrent) {
            currentIndex = index.coerceAtMost(tabs.lastIndex)
            attachTab(tabs[currentIndex])
        } else {
            currentIndex = previousCurrent?.let { tabs.indexOf(it) } ?: 0
            if (currentIndex < 0) currentIndex = 0
            if (binding.webContainer.childCount == 0) {
                attachTab(tabs[currentIndex])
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

        val canGoBack = tab?.webView?.canGoBack() == true
        val canGoForward = tab?.webView?.canGoForward() == true
        binding.backButton.isEnabled = canGoBack
        binding.backButton.alpha = if (canGoBack) 1f else 0.35f
        binding.forwardButton.isEnabled = canGoForward
        binding.forwardButton.alpha = if (canGoForward) 1f else 0.35f

        val loading = tab != null && tab.webView.progress < 100 && !isHome
        binding.progressBar.isVisible = loading
        if (tab != null) binding.progressBar.progress = tab.webView.progress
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
        if (handleSpecialUrl(url)) return
        tab.webView.loadUrl(url)
        binding.addressBar.clearFocus()
        hideKeyboard()
    }

    private fun loadHome() {
        val tab = currentTab() ?: createTab(false, UrlUtils.HOME_URL, true)
        tab.webView.loadUrl(UrlUtils.HOME_URL)
        binding.addressBar.clearFocus()
        hideKeyboard()
    }

    private fun handleSpecialUrl(url: String): Boolean {
        val lower = url.lowercase()
        return when {
            lower.startsWith("apex://search") -> {
                val query = Uri.parse(url).getQueryParameter("q").orEmpty()
                if (query.isBlank()) {
                    loadHome()
                } else {
                    currentTab()?.webView?.loadUrl(settings.searchUrl(query))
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
                    Toast.makeText(
                        this,
                        R.string.private_tab_note,
                        Toast.LENGTH_LONG
                    ).show()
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
            url.startsWith("https://") -> getString(R.string.site_info_secure)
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
        currentTab()?.webView?.clearMatches()
        binding.findInput.post { showKeyboard(binding.findInput) }
    }

    private fun hideFindBar() {
        binding.findBar.isVisible = false
        binding.findInput.clearFocus()
        currentTab()?.webView?.clearMatches()
        binding.findStatus.text = ""
        hideKeyboard()
    }

    private fun findInPage(query: String) {
        val webView = currentTab()?.webView ?: return
        if (query.isBlank()) {
            webView.clearMatches()
            binding.findStatus.text = ""
            return
        }
        webView.findAllAsync(query)
    }

    private fun openReaderMode() {
        val tab = currentTab() ?: return
        if (!UrlUtils.isWebUrl(tab.url) || UrlUtils.isHome(tab.url)) {
            Toast.makeText(this, R.string.reader_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        tab.webView.evaluateJavascript(ReaderExtractor.SCRIPT) { raw ->
            val decoded = decodeJavaScriptResult(raw)
            if (decoded == null) {
                Toast.makeText(
                    this,
                    R.string.reader_unavailable,
                    Toast.LENGTH_SHORT
                ).show()
                return@evaluateJavascript
            }
            try {
                val json = JSONObject(decoded)
                if (!json.optBoolean("ok")) {
                    Toast.makeText(
                        this,
                        R.string.reader_unavailable,
                        Toast.LENGTH_SHORT
                    ).show()
                    return@evaluateJavascript
                }
                val title = json.optString("title").ifBlank { tab.title }
                val html = json.optString("html")
                startActivity(
                    Intent(this, ReaderActivity::class.java)
                        .putExtra(ReaderActivity.EXTRA_TITLE, title)
                        .putExtra(ReaderActivity.EXTRA_HTML, html)
                        .putExtra(ReaderActivity.EXTRA_URL, tab.url)
                )
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    R.string.reader_unavailable,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun decodeJavaScriptResult(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return try {
            when (val value = JSONTokener(raw).nextValue()) {
                is String -> value
                else -> raw
            }
        } catch (_: Exception) {
            raw
        }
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
        currentTab()?.webView?.reload()
    }

    private fun applySettingsToAllTabs() {
        tabs.forEach { tab ->
            with(tab.webView.settings) {
                javaScriptEnabled = settings.javaScriptEnabled
                loadsImagesAutomatically = settings.loadImages
                blockNetworkImage = !settings.loadImages
                userAgentString = if (settings.desktopMode) {
                    DESKTOP_USER_AGENT
                } else {
                    defaultUserAgent
                }
            }
        }
    }

    private fun startDownload(
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimeType: String?
    ) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            Toast.makeText(
                this,
                R.string.blob_download_unsupported,
                Toast.LENGTH_LONG
            ).show()
            return
        }
        try {
            val request = DownloadManager.Request(Uri.parse(url))
            if (!mimeType.isNullOrBlank()) request.setMimeType(mimeType)
            request.addRequestHeader("User-Agent", userAgent)
            CookieManager.getInstance().getCookie(url)?.let { cookie ->
                request.addRequestHeader("Cookie", cookie)
            }
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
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

    private fun injectAdBlockCss(view: WebView) {
        val css = """
            [class*='ad-'], [class*='ads-'], [class*='advert'],
            [class*='sponsored'], [class*='tracking-pixel'],
            [id^='google_ads'], [id*='-ad-'],
            iframe[src*='doubleclick.net'] {
                display: none !important;
            }
        """.trimIndent()
        val script = "(function(){var id='apex-adblock-style';" +
            "var s=document.getElementById(id);" +
            "if(!s){s=document.createElement('style');s.id=id;" +
            "(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=${JSONObject.quote(css)};})();"
        view.evaluateJavascript(script, null)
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
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
