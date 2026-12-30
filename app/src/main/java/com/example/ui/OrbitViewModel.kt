package com.example.ui

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.browser.DownloadHelper
import com.example.browser.NetworkMonitor
import com.example.browser.UrlResolver
import com.example.data.local.db.BookmarkEntity
import com.example.data.local.db.DownloadEntity
import com.example.data.local.db.HistoryEntity
import com.example.data.local.db.SavedTabEntity
import com.example.data.local.db.ShortcutEntity
import com.example.data.model.BrowserRoute
import com.example.data.model.LinkContextMenuRequest
import com.example.data.model.PageErrorType
import com.example.data.model.PendingDownload
import com.example.data.model.SearchEngine
import com.example.data.model.TabState
import com.example.data.model.ThemeMode
import com.example.data.repository.OrbitRepository
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OrbitUiState(
    val route: BrowserRoute = BrowserRoute.Home,
    val tabs: List<TabState> = emptyList(),
    val activeTabId: String = "",
    val tabsShowingPrivate: Boolean = false,
    val isMultiProfileSupported: Boolean = false,
    val webViewVersion: String = "Unknown",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val searchEngine: SearchEngine = SearchEngine.DEFAULT,
    val popupBlocking: Boolean = true,
    val isOnline: Boolean = true,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val shortcuts: List<ShortcutEntity> = emptyList(),
    val downloads: List<DownloadEntity> = emptyList(),
    val isMenuOpen: Boolean = false,
    val isAddressEditing: Boolean = false,
    val linkContextRequest: LinkContextMenuRequest? = null,
    val pendingPopupUrl: String? = null,
    val showPrivateUnsupportedDialog: Boolean = false,
    val isInitialized: Boolean = false,
) {
    val activeTab: TabState? get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
    val normalTabs: List<TabState> get() = tabs.filter { !it.isPrivate }
    val privateTabs: List<TabState> get() = tabs.filter { it.isPrivate }
    val currentBookmarked: Boolean
        get() {
            val url = activeTab?.url ?: return false
            return url.isNotBlank() && bookmarks.any { it.url == url }
        }
}

sealed interface OrbitEvent {
    data class ShowMessage(val message: String, val actionLabel: String? = null, val actionUrl: String? = null) : OrbitEvent
    data class DestroyTabWebView(val tabId: String) : OrbitEvent
    data class LoadUrlInWebView(val tabId: String, val url: String) : OrbitEvent
    data class ReloadTabWebView(val tabId: String) : OrbitEvent
    data class StopTabWebView(val tabId: String) : OrbitEvent
    data class ToggleDesktopWebView(val tabId: String, val enabled: Boolean) : OrbitEvent
    data class ClearWebViewData(val clearCache: Boolean, val clearCookies: Boolean) : OrbitEvent
    data class ShareText(val text: String, val title: String) : OrbitEvent
    data class CopyText(val text: String) : OrbitEvent
    data class RequestDownload(val pending: PendingDownload) : OrbitEvent
    data class FindInTab(val tabId: String, val query: String) : OrbitEvent
    data class FindNextInTab(val tabId: String, val forward: Boolean) : OrbitEvent
    data class ClearFindInTab(val tabId: String) : OrbitEvent
    data class ToggleVideoInTab(val tabId: String) : OrbitEvent
    data object EnterPip : OrbitEvent
}

class OrbitViewModel(
    private val repository: OrbitRepository,
    private val downloadHelper: DownloadHelper,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OrbitUiState())
    val uiState: StateFlow<OrbitUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<OrbitEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<OrbitEvent> = _events.asSharedFlow()

    private val routeStack = ArrayDeque<BrowserRoute>()
    private var lastRecordedHistoryUrl = ""
    private var lastRecordedHistoryTime = 0L
    private var downloadPollJob: Job? = null
    private var saveTabsJob: Job? = null

    init {
        observeSources()
        initializeState()
    }

    private fun observeSources() {
        viewModelScope.launch {
            repository.preferences.collect { prefs ->
                _uiState.update {
                    it.copy(
                        themeMode = prefs.themeMode,
                        searchEngine = prefs.searchEngine,
                        popupBlocking = prefs.popupBlocking,
                    )
                }
            }
        }
        viewModelScope.launch {
            repository.bookmarks.collect { list ->
                _uiState.update { it.copy(bookmarks = list) }
            }
        }
        viewModelScope.launch {
            repository.history.collect { list ->
                _uiState.update { it.copy(history = list) }
            }
        }
        viewModelScope.launch {
            repository.shortcuts.collect { list ->
                _uiState.update { it.copy(shortcuts = list) }
            }
        }
        viewModelScope.launch {
            repository.downloads.collect { list ->
                _uiState.update { it.copy(downloads = list) }
                val hasActive = list.any {
                    it.status == DownloadEntity.STATUS_PENDING ||
                        it.status == DownloadEntity.STATUS_RUNNING ||
                        it.status == DownloadEntity.STATUS_PAUSED
                }
                if (hasActive) startDownloadPolling() else stopDownloadPolling()
            }
        }
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
    }

    private fun initializeState() {
        viewModelScope.launch {
            repository.seedDefaultShortcutsIfNeeded()
            val savedTabs = repository.getSavedTabs()
            val prefs = repository.preferences.first()
            val restoredTabs = if (savedTabs.isNotEmpty()) {
                savedTabs.map {
                    TabState(
                        id = it.id,
                        url = it.url,
                        title = it.title.ifBlank { "New Tab" },
                        isPrivate = false,
                        isDesktopMode = it.isDesktopMode,
                        lastActiveAt = it.lastActiveAt,
                    )
                }
            } else {
                listOf(TabState(id = newTabId(), title = "New Tab"))
            }
            val activeId = restoredTabs.firstOrNull { it.id == prefs.activeTabId }?.id
                ?: restoredTabs.first().id
            val activeTab = restoredTabs.first { it.id == activeId }

            _uiState.update {
                it.copy(
                    tabs = restoredTabs,
                    activeTabId = activeId,
                    route = if (activeTab.isBlank) BrowserRoute.Home else BrowserRoute.Browser,
                    isInitialized = true,
                )
            }
        }
    }

    fun setWebViewCapabilities(multiProfileSupported: Boolean, webViewVersion: String) {
        _uiState.update {
            it.copy(
                isMultiProfileSupported = multiProfileSupported,
                webViewVersion = webViewVersion,
            )
        }
    }

    // --- Navigation ---

    fun navigateTo(route: BrowserRoute) {
        val current = _uiState.value.route
        if (current == route) return
        if (route !is BrowserRoute.Home && route !is BrowserRoute.Browser) {
            routeStack.addLast(current)
        } else {
            routeStack.clear()
        }
        _uiState.update { it.copy(route = route, isMenuOpen = false, isAddressEditing = false) }
    }

    fun navigateBackFromOverlay(): Boolean {
        val state = _uiState.value
        if (state.isMenuOpen) {
            setMenuOpen(false)
            return true
        }
        if (state.isAddressEditing) {
            setAddressEditing(false)
            return true
        }
        val active = state.activeTab
        if (state.route == BrowserRoute.Browser && active?.isFindActive == true) {
            closeFindInPage()
            return true
        }
        if (state.route != BrowserRoute.Home && state.route != BrowserRoute.Browser) {
            val prev = routeStack.removeLastOrNull()
                ?: if (active != null && !active.isBlank) BrowserRoute.Browser else BrowserRoute.Home
            _uiState.update { it.copy(route = prev) }
            return true
        }
        return false
    }

    fun goHome() {
        val active = _uiState.value.activeTab
        if (active != null && active.isFindActive) {
            closeFindInPage()
        }
        routeStack.clear()
        _uiState.update { it.copy(route = BrowserRoute.Home, isMenuOpen = false, isAddressEditing = false) }
    }

    fun setMenuOpen(open: Boolean) {
        _uiState.update { it.copy(isMenuOpen = open) }
    }

    fun setAddressEditing(editing: Boolean) {
        _uiState.update { it.copy(isAddressEditing = editing) }
    }

    fun setTabsShowingPrivate(showPrivate: Boolean) {
        _uiState.update { it.copy(tabsShowingPrivate = showPrivate) }
    }

    fun dismissPrivateUnsupportedDialog() {
        _uiState.update { it.copy(showPrivateUnsupportedDialog = false) }
    }

    // --- Omnibox & Browsing ---

    fun submitInput(rawInput: String, targetTabId: String? = null) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val resolvedUrl = UrlResolver.resolve(trimmed, _uiState.value.searchEngine)
        if (resolvedUrl.isBlank()) return

        val state = _uiState.value
        val tabId = targetTabId ?: state.activeTabId.ifBlank { createNewTab(isPrivate = false, openImmediately = true) }
        val exists = state.tabs.any { it.id == tabId }
        if (!exists) {
            createNewTab(url = resolvedUrl, isPrivate = false, openImmediately = true)
            return
        }

        _uiState.update { current ->
            current.copy(
                tabs = current.tabs.map { tab ->
                    if (tab.id == tabId) {
                        tab.copy(
                            url = resolvedUrl,
                            title = UrlResolver.displayHost(resolvedUrl).ifBlank { "Loading…" },
                            isLoading = true,
                            progress = 10,
                            errorType = PageErrorType.NONE,
                            errorMessage = "",
                            lastActiveAt = System.currentTimeMillis(),
                        )
                    } else {
                        tab
                    }
                },
                activeTabId = tabId,
                route = BrowserRoute.Browser,
                isAddressEditing = false,
                isMenuOpen = false,
            )
        }
        persistNormalTabsDebounced()
        _events.tryEmit(OrbitEvent.LoadUrlInWebView(tabId, resolvedUrl))
    }

    fun openUrl(url: String, inNewTab: Boolean = false, isPrivate: Boolean = false) {
        if (isPrivate && !_uiState.value.isMultiProfileSupported) {
            _uiState.update { it.copy(showPrivateUnsupportedDialog = true, isMenuOpen = false) }
            return
        }
        if (inNewTab) {
            createNewTab(url = url, isPrivate = isPrivate, openImmediately = true)
        } else {
            val active = _uiState.value.activeTab
            if (active == null) {
                createNewTab(url = url, isPrivate = isPrivate, openImmediately = true)
            } else {
                submitInput(url, active.id)
            }
        }
    }

    fun reloadActiveTab() {
        val active = _uiState.value.activeTab ?: return
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == active.id) {
                        it.copy(errorType = PageErrorType.NONE, errorMessage = "", isLoading = true)
                    } else {
                        it
                    }
                },
            )
        }
        _events.tryEmit(OrbitEvent.ReloadTabWebView(active.id))
    }

    fun stopActiveTab() {
        val active = _uiState.value.activeTab ?: return
        _events.tryEmit(OrbitEvent.StopTabWebView(active.id))
    }

    fun toggleDesktopMode() {
        val active = _uiState.value.activeTab ?: return
        val newMode = !active.isDesktopMode
        _uiState.update { s ->
            s.copy(
                isMenuOpen = false,
                tabs = s.tabs.map {
                    if (it.id == active.id) it.copy(isDesktopMode = newMode) else it
                },
            )
        }
        persistNormalTabsDebounced()
        _events.tryEmit(OrbitEvent.ToggleDesktopWebView(active.id, newMode))
    }

    // --- Tabs ---

    fun createNewTab(
        url: String = "",
        isPrivate: Boolean = false,
        openImmediately: Boolean = true,
    ): String {
        if (isPrivate && !_uiState.value.isMultiProfileSupported) {
            _uiState.update { it.copy(showPrivateUnsupportedDialog = true, isMenuOpen = false) }
            return _uiState.value.activeTabId
        }
        val id = newTabId()
        val tab = TabState(
            id = id,
            url = url,
            title = if (url.isBlank()) "New Tab" else UrlResolver.displayHost(url),
            isPrivate = isPrivate,
            isLoading = url.isNotBlank(),
            progress = if (url.isNotBlank()) 10 else 0,
            lastActiveAt = System.currentTimeMillis(),
        )
        routeStack.clear()
        _uiState.update { s ->
            val newTabs = s.tabs + tab
            s.copy(
                tabs = newTabs,
                activeTabId = if (openImmediately) id else s.activeTabId,
                tabsShowingPrivate = if (openImmediately) isPrivate else s.tabsShowingPrivate,
                route = when {
                    !openImmediately -> s.route
                    url.isBlank() -> BrowserRoute.Home
                    else -> BrowserRoute.Browser
                },
                isMenuOpen = false,
                isAddressEditing = false,
            )
        }
        if (!isPrivate) persistNormalTabsDebounced()
        if (openImmediately) {
            viewModelScope.launch { repository.setActiveTabId(id) }
        }
        if (url.isNotBlank()) {
            _events.tryEmit(OrbitEvent.LoadUrlInWebView(id, url))
        }
        return id
    }

    fun selectTab(tabId: String) {
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        routeStack.clear()
        _uiState.update {
            it.copy(
                activeTabId = tabId,
                tabsShowingPrivate = tab.isPrivate,
                route = if (tab.isBlank) BrowserRoute.Home else BrowserRoute.Browser,
                isMenuOpen = false,
                isAddressEditing = false,
            )
        }
        viewModelScope.launch { repository.setActiveTabId(tabId) }
    }

    fun updateTabPreview(tabId: String, bitmap: Bitmap?) {
        if (bitmap == null) return
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map { if (it.id == tabId) it.copy(previewBitmap = bitmap) else it },
            )
        }
    }

    fun closeTab(tabId: String) {
        val state = _uiState.value
        val closing = state.tabs.firstOrNull { it.id == tabId } ?: return
        _events.tryEmit(OrbitEvent.DestroyTabWebView(tabId))

        val remaining = state.tabs.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = TabState(id = newTabId(), title = "New Tab", isPrivate = false)
            _uiState.update {
                it.copy(
                    tabs = listOf(fresh),
                    activeTabId = fresh.id,
                    tabsShowingPrivate = false,
                    route = if (it.route == BrowserRoute.Tabs) BrowserRoute.Tabs else BrowserRoute.Home,
                )
            }
            persistNormalTabsDebounced()
            viewModelScope.launch { repository.setActiveTabId(fresh.id) }
            return
        }

        val nextActiveId = if (state.activeTabId == tabId) {
            remaining.lastOrNull { it.isPrivate == closing.isPrivate }?.id ?: remaining.last().id
        } else {
            state.activeTabId
        }
        val nextActive = remaining.firstOrNull { it.id == nextActiveId }

        _uiState.update {
            it.copy(
                tabs = remaining,
                activeTabId = nextActiveId,
                route = if (it.route == BrowserRoute.Tabs) {
                    BrowserRoute.Tabs
                } else if (nextActive == null || nextActive.isBlank) {
                    BrowserRoute.Home
                } else {
                    BrowserRoute.Browser
                },
            )
        }
        if (!closing.isPrivate) persistNormalTabsDebounced()
        viewModelScope.launch { repository.setActiveTabId(nextActiveId) }
    }

    fun closeAllTabs(isPrivate: Boolean) {
        val state = _uiState.value
        val toClose = state.tabs.filter { it.isPrivate == isPrivate }
        toClose.forEach { _events.tryEmit(OrbitEvent.DestroyTabWebView(it.id)) }

        val remaining = state.tabs.filter { it.isPrivate != isPrivate }
        if (remaining.isEmpty()) {
            val fresh = TabState(id = newTabId(), title = "New Tab", isPrivate = false)
            _uiState.update {
                it.copy(
                    tabs = listOf(fresh),
                    activeTabId = fresh.id,
                    tabsShowingPrivate = false,
                )
            }
            persistNormalTabsDebounced()
            viewModelScope.launch { repository.setActiveTabId(fresh.id) }
        } else {
            val nextActiveId = if (remaining.any { it.id == state.activeTabId }) {
                state.activeTabId
            } else {
                remaining.last().id
            }
            _uiState.update {
                it.copy(
                    tabs = remaining,
                    activeTabId = nextActiveId,
                    tabsShowingPrivate = remaining.any { t -> t.isPrivate } && isPrivate,
                )
            }
            if (!isPrivate) persistNormalTabsDebounced()
            viewModelScope.launch { repository.setActiveTabId(nextActiveId) }
        }
    }

    // --- WebView Callbacks ---

    fun onPageStarted(tabId: String, url: String) {
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == tabId) {
                        it.copy(
                            url = url,
                            isLoading = true,
                            progress = 10,
                            errorType = PageErrorType.NONE,
                            errorMessage = "",
                        )
                    } else {
                        it
                    }
                },
            )
        }
    }

    fun onPageFinished(
        tabId: String,
        url: String,
        title: String,
        canGoBack: Boolean,
        canGoForward: Boolean,
    ) {
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId }
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == tabId) {
                        it.copy(
                            url = url.ifBlank { it.url },
                            title = title.ifBlank { it.title },
                            isLoading = false,
                            progress = 100,
                            canGoBack = canGoBack,
                            canGoForward = canGoForward,
                        )
                    } else {
                        it
                    }
                },
            )
        }

        if (tab != null && !tab.isPrivate && tab.errorType == PageErrorType.NONE) {
            persistNormalTabsDebounced()
            val now = System.currentTimeMillis()
            if (url.isNotBlank() && (url != lastRecordedHistoryUrl || now - lastRecordedHistoryTime > 4000)) {
                lastRecordedHistoryUrl = url
                lastRecordedHistoryTime = now
                viewModelScope.launch {
                    repository.addHistory(title, url)
                }
            }
        }
    }

    fun onProgressChanged(tabId: String, progress: Int) {
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == tabId) {
                        it.copy(progress = progress, isLoading = progress < 100)
                    } else {
                        it
                    }
                },
            )
        }
    }

    fun onTitleReceived(tabId: String, title: String) {
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map { if (it.id == tabId) it.copy(title = title) else it },
            )
        }
    }

    fun onHistoryStateChanged(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == tabId) it.copy(canGoBack = canGoBack, canGoForward = canGoForward) else it
                },
            )
        }
    }

    fun onPageError(tabId: String, errorType: PageErrorType, message: String) {
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == tabId) {
                        it.copy(
                            isLoading = false,
                            progress = 0,
                            errorType = errorType,
                            errorMessage = message,
                        )
                    } else {
                        it
                    }
                },
            )
        }
    }

    fun onPopupBlocked(tabId: String, url: String) {
        if (tabId == _uiState.value.activeTabId) {
            _uiState.update { it.copy(pendingPopupUrl = url) }
            _events.tryEmit(OrbitEvent.ShowMessage("Pop-up blocked", "Allow", url))
        }
    }

    fun allowPendingPopup(url: String) {
        val active = _uiState.value.activeTab
        _uiState.update { it.copy(pendingPopupUrl = null) }
        createNewTab(url = url, isPrivate = active?.isPrivate ?: false, openImmediately = true)
    }

    fun onLinkLongPress(request: LinkContextMenuRequest) {
        _uiState.update { it.copy(linkContextRequest = request) }
    }

    fun dismissLinkContextMenu() {
        _uiState.update { it.copy(linkContextRequest = null) }
    }

    fun onVideoStateChanged(tabId: String, isPlaying: Boolean) {
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == tabId) it.copy(isVideoPlaying = isPlaying, canEnterPip = isPlaying) else it
                },
            )
        }
    }

    // --- Find in page ---

    fun openFindInPage() {
        val active = _uiState.value.activeTab ?: return
        _uiState.update { s ->
            s.copy(
                isMenuOpen = false,
                tabs = s.tabs.map { if (it.id == active.id) it.copy(isFindActive = true) else it },
            )
        }
    }

    fun updateFindQuery(query: String) {
        val active = _uiState.value.activeTab ?: return
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map { if (it.id == active.id) it.copy(findQuery = query) else it },
            )
        }
        _events.tryEmit(OrbitEvent.FindInTab(active.id, query))
    }

    fun findNext(forward: Boolean) {
        val active = _uiState.value.activeTab ?: return
        _events.tryEmit(OrbitEvent.FindNextInTab(active.id, forward))
    }

    fun closeFindInPage() {
        val active = _uiState.value.activeTab ?: return
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == active.id) {
                        it.copy(
                            isFindActive = false,
                            findQuery = "",
                            findCurrentMatch = 0,
                            findTotalMatches = 0,
                        )
                    } else {
                        it
                    }
                },
            )
        }
        _events.tryEmit(OrbitEvent.ClearFindInTab(active.id))
    }

    fun onFindResult(tabId: String, activeOrdinal: Int, total: Int) {
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == tabId) {
                        it.copy(
                            findCurrentMatch = if (total > 0) activeOrdinal + 1 else 0,
                            findTotalMatches = total,
                        )
                    } else {
                        it
                    }
                },
            )
        }
    }

    // --- Video / PiP / Share / Copy ---

    fun toggleVideoPlayback() {
        val active = _uiState.value.activeTab ?: return
        _events.tryEmit(OrbitEvent.ToggleVideoInTab(active.id))
    }

    fun requestPip() {
        _events.tryEmit(OrbitEvent.EnterPip)
    }

    fun shareCurrentPage() {
        val active = _uiState.value.activeTab ?: return
        if (active.url.isBlank()) return
        _uiState.update { it.copy(isMenuOpen = false) }
        _events.tryEmit(OrbitEvent.ShareText(active.url, active.title))
    }

    fun shareLink(url: String, title: String = url) {
        _events.tryEmit(OrbitEvent.ShareText(url, title))
    }

    fun copyLink(url: String) {
        _events.tryEmit(OrbitEvent.CopyText(url))
        _events.tryEmit(OrbitEvent.ShowMessage("Link copied to clipboard"))
    }

    // --- Bookmarks ---

    fun toggleBookmarkForCurrentPage() {
        val active = _uiState.value.activeTab ?: return
        if (active.url.isBlank()) return
        viewModelScope.launch {
            val added = repository.toggleBookmark(active.title, active.url)
            _events.tryEmit(OrbitEvent.ShowMessage(if (added) "Bookmark saved" else "Bookmark removed"))
        }
    }

    fun addBookmark(title: String, url: String) {
        viewModelScope.launch { repository.addBookmark(title, url) }
    }

    fun updateBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch { repository.updateBookmark(bookmark) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { repository.deleteBookmark(id) }
    }

    // --- History ---

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { repository.deleteHistoryItem(id) }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    // --- Shortcuts ---

    fun addShortcut(title: String, url: String) {
        viewModelScope.launch { repository.addShortcut(title, url) }
    }

    fun updateShortcut(shortcut: ShortcutEntity) {
        viewModelScope.launch { repository.updateShortcut(shortcut) }
    }

    fun deleteShortcut(id: Long) {
        viewModelScope.launch { repository.deleteShortcut(id) }
    }

    // --- Downloads ---

    fun onDownloadRequested(pending: PendingDownload) {
        _events.tryEmit(OrbitEvent.RequestDownload(pending))
    }

    fun enqueueDownload(pending: PendingDownload) {
        viewModelScope.launch {
            val entity = withContext(Dispatchers.IO) { downloadHelper.enqueueDownload(pending) }
            if (entity != null) {
                repository.insertDownload(entity)
                _events.tryEmit(OrbitEvent.ShowMessage("Download started: ${entity.fileName}"))
                startDownloadPolling()
            } else {
                _events.tryEmit(OrbitEvent.ShowMessage("Download failed"))
            }
        }
    }

    fun openDownload(entity: DownloadEntity) {
        val opened = downloadHelper.openDownload(entity)
        if (!opened) {
            _events.tryEmit(OrbitEvent.ShowMessage("No app available to open this file"))
        }
    }

    fun shareDownload(entity: DownloadEntity) {
        val shared = downloadHelper.shareDownload(entity)
        if (!shared) {
            _events.tryEmit(OrbitEvent.ShowMessage("No app available to share this file"))
        }
    }

    fun deleteDownload(entity: DownloadEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                downloadHelper.removeSystemDownload(entity.systemDownloadId)
            }
            repository.deleteDownload(entity.id)
        }
    }

    private fun startDownloadPolling() {
        if (downloadPollJob?.isActive == true) return
        downloadPollJob = viewModelScope.launch {
            while (true) {
                val active = repository.getActiveDownloads()
                if (active.isEmpty()) break
                active.forEach { entity ->
                    val updated = withContext(Dispatchers.IO) { downloadHelper.queryStatus(entity) }
                    if (updated != entity) {
                        repository.updateDownload(updated)
                    }
                }
                delay(1000L)
            }
        }
    }

    private fun stopDownloadPolling() {
        downloadPollJob?.cancel()
        downloadPollJob = null
    }

    // --- Settings ---

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setSearchEngine(engine: SearchEngine) {
        viewModelScope.launch { repository.setSearchEngine(engine) }
    }

    fun setPopupBlocking(enabled: Boolean) {
        viewModelScope.launch { repository.setPopupBlocking(enabled) }
    }

    fun clearBrowsingData(clearHistory: Boolean, clearCache: Boolean, clearCookies: Boolean) {
        viewModelScope.launch {
            if (clearHistory) {
                repository.clearHistory()
            }
            _events.tryEmit(OrbitEvent.ClearWebViewData(clearCache = clearCache, clearCookies = clearCookies))
            _events.tryEmit(OrbitEvent.ShowMessage("Browsing data cleared"))
        }
    }

    private fun persistNormalTabsDebounced() {
        saveTabsJob?.cancel()
        saveTabsJob = viewModelScope.launch {
            delay(250L)
            val normal = _uiState.value.normalTabs.mapIndexed { idx, tab ->
                SavedTabEntity(
                    id = tab.id,
                    url = tab.url,
                    title = tab.title,
                    isDesktopMode = tab.isDesktopMode,
                    sortOrder = idx,
                    lastActiveAt = tab.lastActiveAt,
                )
            }
            repository.saveNormalTabs(normal)
        }
    }

    private fun newTabId(): String = UUID.randomUUID().toString()

    class Factory(
        private val repository: OrbitRepository,
        private val downloadHelper: DownloadHelper,
        private val networkMonitor: NetworkMonitor,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OrbitViewModel(repository, downloadHelper, networkMonitor) as T
        }
    }
}
