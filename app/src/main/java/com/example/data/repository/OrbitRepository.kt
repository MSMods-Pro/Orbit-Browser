package com.example.data.repository

import com.example.data.local.db.BookmarkDao
import com.example.data.local.db.BookmarkEntity
import com.example.data.local.db.DownloadDao
import com.example.data.local.db.DownloadEntity
import com.example.data.local.db.HistoryDao
import com.example.data.local.db.HistoryEntity
import com.example.data.local.db.SavedTabDao
import com.example.data.local.db.SavedTabEntity
import com.example.data.local.db.ShortcutDao
import com.example.data.local.db.ShortcutEntity
import com.example.data.local.prefs.BrowserPreferences
import com.example.data.local.prefs.SettingsDataStore
import com.example.data.model.SearchEngine
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class OrbitRepository(
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao,
    private val shortcutDao: ShortcutDao,
    private val downloadDao: DownloadDao,
    private val savedTabDao: SavedTabDao,
    private val settingsDataStore: SettingsDataStore,
) {
    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
    val history: Flow<List<HistoryEntity>> = historyDao.observeAll()
    val shortcuts: Flow<List<ShortcutEntity>> = shortcutDao.observeAll()
    val downloads: Flow<List<DownloadEntity>> = downloadDao.observeAll()
    val preferences: Flow<BrowserPreferences> = settingsDataStore.preferences

    suspend fun seedDefaultShortcutsIfNeeded() {
        val prefs = settingsDataStore.preferences.first()
        if (prefs.seededShortcuts) return
        if (shortcutDao.count() == 0) {
            shortcutDao.insertAll(defaultShortcuts())
        }
        settingsDataStore.markShortcutsSeeded()
    }

    suspend fun addBookmark(title: String, url: String) {
        bookmarkDao.insert(
            BookmarkEntity(
                title = title.ifBlank { url },
                url = url,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun updateBookmark(bookmark: BookmarkEntity) = bookmarkDao.update(bookmark)

    suspend fun deleteBookmark(id: Long) = bookmarkDao.deleteById(id)

    suspend fun toggleBookmark(title: String, url: String): Boolean {
        val existing = bookmarkDao.findByUrl(url)
        return if (existing != null) {
            bookmarkDao.deleteById(existing.id)
            false
        } else {
            addBookmark(title, url)
            true
        }
    }

    suspend fun addHistory(title: String, url: String) {
        if (url.isBlank() || url.startsWith("about:")) return
        historyDao.insert(
            HistoryEntity(
                title = title.ifBlank { url },
                url = url,
                visitedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteHistoryItem(id: Long) = historyDao.deleteById(id)

    suspend fun clearHistory() = historyDao.clearAll()

    suspend fun addShortcut(title: String, url: String) {
        val order = shortcutDao.count()
        shortcutDao.insert(
            ShortcutEntity(
                title = title.ifBlank { url },
                url = url,
                sortOrder = order,
            ),
        )
    }

    suspend fun updateShortcut(shortcut: ShortcutEntity) = shortcutDao.update(shortcut)

    suspend fun deleteShortcut(id: Long) = shortcutDao.deleteById(id)

    suspend fun insertDownload(download: DownloadEntity): Long = downloadDao.insert(download)

    suspend fun updateDownload(download: DownloadEntity) = downloadDao.update(download)

    suspend fun deleteDownload(id: Long) = downloadDao.deleteById(id)

    suspend fun getActiveDownloads(): List<DownloadEntity> = downloadDao.getActiveDownloads()

    suspend fun getSavedTabs(): List<SavedTabEntity> = savedTabDao.getAll()

    suspend fun saveNormalTabs(tabs: List<SavedTabEntity>) {
        savedTabDao.clearAll()
        if (tabs.isNotEmpty()) {
            savedTabDao.upsertAll(tabs)
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) = settingsDataStore.setThemeMode(mode)

    suspend fun setSearchEngine(engine: SearchEngine) = settingsDataStore.setSearchEngine(engine)

    suspend fun setPopupBlocking(enabled: Boolean) = settingsDataStore.setPopupBlocking(enabled)

    suspend fun setActiveTabId(tabId: String) = settingsDataStore.setActiveTabId(tabId)

    private fun defaultShortcuts(): List<ShortcutEntity> = listOf(
        ShortcutEntity(title = "Wikipedia", url = "https://www.wikipedia.org", sortOrder = 0),
        ShortcutEntity(title = "MDN Docs", url = "https://developer.mozilla.org", sortOrder = 1),
        ShortcutEntity(title = "Archive", url = "https://archive.org", sortOrder = 2),
        ShortcutEntity(title = "W3C", url = "https://www.w3.org", sortOrder = 3),
        ShortcutEntity(title = "Maps", url = "https://www.openstreetmap.org", sortOrder = 4),
        ShortcutEntity(title = "Learn", url = "https://www.khanacademy.org", sortOrder = 5),
        ShortcutEntity(title = "Weather", url = "https://www.timeanddate.com/weather/", sortOrder = 6),
    )
}
