package com.example

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.WebViewCallbacks
import com.example.browser.WebViewManager
import com.example.data.model.BrowserRoute
import com.example.data.model.LinkContextMenuRequest
import com.example.data.model.PageErrorType
import com.example.data.model.PendingDownload
import com.example.data.model.ThemeMode
import com.example.ui.OrbitEvent
import com.example.ui.OrbitUiState
import com.example.ui.OrbitViewModel
import com.example.ui.components.LinkContextDialog
import com.example.ui.components.OrbitMenuSheet
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabsScreen
import com.example.ui.theme.OrbitBrowserTheme
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity(), WebViewCallbacks {

    private val appContainer by lazy { (application as OrbitBrowserApp).container }

    private val viewModel: OrbitViewModel by viewModels {
        OrbitViewModel.Factory(
            repository = appContainer.repository,
            downloadHelper = appContainer.downloadHelper,
            networkMonitor = appContainer.networkMonitor,
        )
    }

    private lateinit var webViewManager: WebViewManager
    private var pendingDownloadForPermission: PendingDownload? = null

    private var customVideoView by mutableStateOf<View?>(null)
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isInPipMode by mutableStateOf(false)

    private val voiceSearchLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                viewModel.submitInput(spoken)
            }
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingDownloadForPermission
        pendingDownloadForPermission = null
        if (granted && pending != null) {
            viewModel.enqueueDownload(pending)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        webViewManager = WebViewManager(context = this, callbacks = this)
        viewModel.setWebViewCapabilities(
            multiProfileSupported = webViewManager.isMultiProfileSupported,
            webViewVersion = webViewManager.webViewVersion,
        )

        handleExternalIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (uiState.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(effectiveDark) {
                webViewManager.setDarkMode(effectiveDark)
            }

            OrbitBrowserTheme(themeMode = uiState.themeMode) {
                OrbitBrowserRoot(
                    uiState = uiState,
                    webViewManager = webViewManager,
                    customVideoView = customVideoView,
                    isInPipMode = isInPipMode,
                    viewModel = viewModel,
                    onVoiceSearch = ::launchVoiceSearch,
                    onExitFullscreenVideo = ::exitFullscreenVideo,
                    onEvent = ::handleSideEffectEvent,
                    onFinishActivity = ::finish,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalIntent(intent)
    }

    private fun handleExternalIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.data?.toString() ?: return
            if (data.startsWith("https://") || data.startsWith("http://")) {
                viewModel.openUrl(data, inNewTab = true, isPrivate = false)
            }
        }
    }

    private fun handleSideEffectEvent(event: OrbitEvent, snackbarHostState: SnackbarHostState) {
        when (event) {
            is OrbitEvent.DestroyTabWebView -> webViewManager.destroyTab(event.tabId)
            is OrbitEvent.LoadUrlInWebView -> webViewManager.loadUrl(event.tabId, event.url)
            is OrbitEvent.ReloadTabWebView -> webViewManager.reload(event.tabId)
            is OrbitEvent.StopTabWebView -> webViewManager.stopLoading(event.tabId)
            is OrbitEvent.ToggleDesktopWebView -> webViewManager.setDesktopMode(event.tabId, event.enabled)
            is OrbitEvent.ClearWebViewData -> webViewManager.clearBrowsingData(event.clearCache, event.clearCookies)
            is OrbitEvent.FindInTab -> webViewManager.findAll(event.tabId, event.query)
            is OrbitEvent.FindNextInTab -> webViewManager.findNext(event.tabId, event.forward)
            is OrbitEvent.ClearFindInTab -> webViewManager.clearFind(event.tabId)
            is OrbitEvent.ToggleVideoInTab -> webViewManager.toggleVideoPlayback(event.tabId)
            is OrbitEvent.ShareText -> shareText(event.text, event.title)
            is OrbitEvent.CopyText -> copyToClipboard(event.text)
            is OrbitEvent.RequestDownload -> requestDownloadWithPermissionIfNeeded(event.pending)
            OrbitEvent.EnterPip -> enterPipModeSafely()
            is OrbitEvent.ShowMessage -> Unit
        }
    }

    private fun launchVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.search_placeholder))
        }
        runCatching { voiceSearchLauncher.launch(intent) }
            .onFailure {
                android.widget.Toast.makeText(
                    this,
                    getString(R.string.voice_not_available),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
    }

    private fun shareText(text: String, title: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(sendIntent, title))
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Orbit Browser link", text))
    }

    private fun requestDownloadWithPermissionIfNeeded(pending: PendingDownload) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.enqueueDownload(pending)
            } else {
                pendingDownloadForPermission = pending
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        } else {
            viewModel.enqueueDownload(pending)
        }
    }

    private fun enterPipModeSafely() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    private fun exitFullscreenVideo() {
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        customVideoView = null
        WindowInsetsControllerCompat(window, window.decorView).apply {
            show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // --- WebViewCallbacks (guaranteed main-thread dispatch) ---

    override fun onPageStarted(tabId: String, url: String) {
        runOnUiThread { viewModel.onPageStarted(tabId, url) }
    }

    override fun onPageFinished(
        tabId: String,
        url: String,
        title: String,
        canGoBack: Boolean,
        canGoForward: Boolean,
    ) {
        runOnUiThread { viewModel.onPageFinished(tabId, url, title, canGoBack, canGoForward) }
    }

    override fun onProgressChanged(tabId: String, progress: Int) {
        runOnUiThread { viewModel.onProgressChanged(tabId, progress) }
    }

    override fun onTitleReceived(tabId: String, title: String) {
        runOnUiThread { viewModel.onTitleReceived(tabId, title) }
    }

    override fun onHistoryStateChanged(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        runOnUiThread { viewModel.onHistoryStateChanged(tabId, canGoBack, canGoForward) }
    }

    override fun onPageError(tabId: String, errorType: PageErrorType, message: String) {
        runOnUiThread { viewModel.onPageError(tabId, errorType, message) }
    }

    override fun onPopupBlocked(tabId: String, url: String) {
        runOnUiThread { viewModel.onPopupBlocked(tabId, url) }
    }

    override fun onOpenUrlInNewTab(url: String, isPrivate: Boolean) {
        runOnUiThread { viewModel.openUrl(url, inNewTab = true, isPrivate = isPrivate) }
    }

    override fun onLinkLongPress(request: LinkContextMenuRequest) {
        runOnUiThread { viewModel.onLinkLongPress(request) }
    }

    override fun onDownloadRequested(pending: PendingDownload) {
        runOnUiThread { viewModel.onDownloadRequested(pending) }
    }

    override fun onFindResult(tabId: String, activeMatchOrdinal: Int, numberOfMatches: Int) {
        runOnUiThread { viewModel.onFindResult(tabId, activeMatchOrdinal, numberOfMatches) }
    }

    override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        runOnUiThread {
            if (customVideoView != null) {
                callback.onCustomViewHidden()
                return@runOnUiThread
            }
            customVideoView = view
            customViewCallback = callback
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    override fun onHideCustomView() {
        runOnUiThread { exitFullscreenVideo() }
    }

    override fun onVideoStateChanged(tabId: String, isPlaying: Boolean) {
        runOnUiThread { viewModel.onVideoStateChanged(tabId, isPlaying) }
    }

    override fun isPopupBlockingEnabled(): Boolean = viewModel.uiState.value.popupBlocking

    override fun isNetworkOnline(): Boolean = appContainer.networkMonitor.checkCurrentlyOnline()

    override fun onPause() {
        super.onPause()
        if (!isInPipMode) {
            webViewManager.onPauseAll()
        }
    }

    override fun onResume() {
        super.onResume()
        webViewManager.onResumeAll()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            webViewManager.destroyAll()
        }
    }
}

@Composable
private fun OrbitBrowserRoot(
    uiState: OrbitUiState,
    webViewManager: WebViewManager,
    customVideoView: View?,
    isInPipMode: Boolean,
    viewModel: OrbitViewModel,
    onVoiceSearch: () -> Unit,
    onExitFullscreenVideo: () -> Unit,
    onEvent: (OrbitEvent, SnackbarHostState) -> Unit,
    onFinishActivity: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            if (event is OrbitEvent.ShowMessage) {
                val result = snackbarHostState.showSnackbar(
                    message = event.message,
                    actionLabel = event.actionLabel,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed && event.actionUrl != null) {
                    viewModel.allowPendingPopup(event.actionUrl)
                }
            } else {
                onEvent(event, snackbarHostState)
            }
        }
    }

    val openTabsScreen: () -> Unit = {
        val active = uiState.activeTab
        if (active != null && !active.isBlank && uiState.route == BrowserRoute.Browser) {
            viewModel.updateTabPreview(active.id, webViewManager.capturePreview(active.id))
        }
        viewModel.navigateTo(BrowserRoute.Tabs)
    }

    // System Back handling: fullscreen -> overlays -> web history -> exit
    BackHandler(enabled = true) {
        when {
            customVideoView != null -> onExitFullscreenVideo()
            viewModel.navigateBackFromOverlay() -> Unit
            uiState.route == BrowserRoute.Browser -> {
                val active = uiState.activeTab
                if (active != null && webViewManager.goBack(active.id)) {
                    // Handled by WebView back history
                } else {
                    viewModel.goHome()
                }
            }
            else -> onFinishActivity()
        }
    }

    val activeTab = uiState.activeTab

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (uiState.route) {
                    BrowserRoute.Home -> {
                        HomeScreen(
                            shortcuts = uiState.shortcuts,
                            selectedEngine = uiState.searchEngine,
                            tabCount = uiState.tabs.size,
                            isPrivateTab = activeTab?.isPrivate == true,
                            isOnline = uiState.isOnline,
                            onSubmitQuery = { viewModel.submitInput(it) },
                            onVoiceSearch = onVoiceSearch,
                            onSelectEngine = viewModel::setSearchEngine,
                            onOpenShortcut = { viewModel.submitInput(it.url) },
                            onAddShortcut = viewModel::addShortcut,
                            onUpdateShortcut = viewModel::updateShortcut,
                            onDeleteShortcut = viewModel::deleteShortcut,
                            onTabsClick = openTabsScreen,
                            onMenuClick = { viewModel.setMenuOpen(true) },
                        )
                    }
                    BrowserRoute.Browser -> {
                        if (activeTab != null) {
                            BrowserScreen(
                                tab = activeTab,
                                tabCount = uiState.tabs.size,
                                isBookmarked = uiState.currentBookmarked,
                                isAddressEditing = uiState.isAddressEditing,
                                isInPipMode = isInPipMode,
                                webViewManager = webViewManager,
                                onAddressTap = { viewModel.setAddressEditing(true) },
                                onAddressCancel = { viewModel.setAddressEditing(false) },
                                onSubmitAddress = { viewModel.submitInput(it) },
                                onBack = { webViewManager.goBack(activeTab.id) },
                                onForward = { webViewManager.goForward(activeTab.id) },
                                onReloadOrStop = {
                                    if (activeTab.isLoading) viewModel.stopActiveTab()
                                    else viewModel.reloadActiveTab()
                                },
                                onHome = viewModel::goHome,
                                onToggleBookmark = viewModel::toggleBookmarkForCurrentPage,
                                onTabsClick = openTabsScreen,
                                onMenuClick = { viewModel.setMenuOpen(true) },
                                onRetry = viewModel::reloadActiveTab,
                                onFindQueryChange = viewModel::updateFindQuery,
                                onFindPrev = { viewModel.findNext(forward = false) },
                                onFindNext = { viewModel.findNext(forward = true) },
                                onFindClose = viewModel::closeFindInPage,
                                onToggleVideoPlayback = viewModel::toggleVideoPlayback,
                                onEnterPip = viewModel::requestPip,
                            )
                        }
                    }
                    BrowserRoute.Tabs -> {
                        TabsScreen(
                            normalTabs = uiState.normalTabs,
                            privateTabs = uiState.privateTabs,
                            activeTabId = uiState.activeTabId,
                            showingPrivate = uiState.tabsShowingPrivate,
                            isMultiProfileSupported = uiState.isMultiProfileSupported,
                            onToggleShowingPrivate = viewModel::setTabsShowingPrivate,
                            onSelectTab = viewModel::selectTab,
                            onCloseTab = viewModel::closeTab,
                            onCloseAll = viewModel::closeAllTabs,
                            onNewTab = { viewModel.createNewTab(isPrivate = false, openImmediately = true) },
                            onNewPrivateTab = { viewModel.createNewTab(isPrivate = true, openImmediately = true) },
                            onBack = { viewModel.navigateBackFromOverlay() },
                        )
                    }
                    BrowserRoute.Bookmarks -> {
                        BookmarksScreen(
                            bookmarks = uiState.bookmarks,
                            onOpenBookmark = { viewModel.openUrl(it.url) },
                            onAddBookmark = viewModel::addBookmark,
                            onUpdateBookmark = viewModel::updateBookmark,
                            onDeleteBookmark = viewModel::deleteBookmark,
                            onBack = { viewModel.navigateBackFromOverlay() },
                        )
                    }
                    BrowserRoute.History -> {
                        HistoryScreen(
                            history = uiState.history,
                            onOpenEntry = { viewModel.openUrl(it.url) },
                            onDeleteEntry = viewModel::deleteHistoryItem,
                            onClearAll = viewModel::clearHistory,
                            onBack = { viewModel.navigateBackFromOverlay() },
                        )
                    }
                    BrowserRoute.Downloads -> {
                        DownloadsScreen(
                            downloads = uiState.downloads,
                            onOpen = viewModel::openDownload,
                            onShare = viewModel::shareDownload,
                            onDelete = viewModel::deleteDownload,
                            onBack = { viewModel.navigateBackFromOverlay() },
                        )
                    }
                    BrowserRoute.Settings -> {
                        SettingsScreen(
                            themeMode = uiState.themeMode,
                            searchEngine = uiState.searchEngine,
                            popupBlocking = uiState.popupBlocking,
                            isMultiProfileSupported = uiState.isMultiProfileSupported,
                            webViewVersion = uiState.webViewVersion,
                            onThemeSelected = viewModel::setThemeMode,
                            onSearchEngineSelected = viewModel::setSearchEngine,
                            onPopupBlockingChanged = viewModel::setPopupBlocking,
                            onClearBrowsingData = viewModel::clearBrowsingData,
                            onBack = { viewModel.navigateBackFromOverlay() },
                        )
                    }
                }
            }
        }

        // Fullscreen HTML5 video overlay
        if (customVideoView != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                    update = { container ->
                        container.removeAllViews()
                        (customVideoView.parent as? ViewGroup)?.removeView(customVideoView)
                        container.addView(
                            customVideoView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    if (uiState.isMenuOpen) {
        OrbitMenuSheet(
            hasActivePage = uiState.route == BrowserRoute.Browser && activeTab?.isBlank == false,
            isDesktopMode = activeTab?.isDesktopMode == true,
            isPrivateSupported = uiState.isMultiProfileSupported,
            onDismiss = { viewModel.setMenuOpen(false) },
            onNewTab = { viewModel.createNewTab(isPrivate = false, openImmediately = true) },
            onNewPrivateTab = { viewModel.createNewTab(isPrivate = true, openImmediately = true) },
            onOpenTabs = openTabsScreen,
            onBookmarks = { viewModel.navigateTo(BrowserRoute.Bookmarks) },
            onHistory = { viewModel.navigateTo(BrowserRoute.History) },
            onDownloads = { viewModel.navigateTo(BrowserRoute.Downloads) },
            onSharePage = viewModel::shareCurrentPage,
            onFindInPage = viewModel::openFindInPage,
            onToggleDesktopSite = viewModel::toggleDesktopMode,
            onSettings = { viewModel.navigateTo(BrowserRoute.Settings) },
        )
    }

    uiState.linkContextRequest?.let { req ->
        LinkContextDialog(
            request = req,
            isPrivateSupported = uiState.isMultiProfileSupported,
            onDismiss = viewModel::dismissLinkContextMenu,
            onOpenNewTab = {
                viewModel.dismissLinkContextMenu()
                viewModel.openUrl(req.url, inNewTab = true, isPrivate = false)
            },
            onOpenPrivateTab = {
                viewModel.dismissLinkContextMenu()
                viewModel.openUrl(req.url, inNewTab = true, isPrivate = true)
            },
            onCopy = {
                viewModel.dismissLinkContextMenu()
                viewModel.copyLink(req.url)
            },
            onShare = {
                viewModel.dismissLinkContextMenu()
                viewModel.shareLink(req.url)
            },
        )
    }

    if (uiState.showPrivateUnsupportedDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPrivateUnsupportedDialog,
            title = { Text(stringResource(R.string.tabs_private_unsupported_title)) },
            text = { Text(stringResource(R.string.tabs_private_unsupported_message)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissPrivateUnsupportedDialog) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}
