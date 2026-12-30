package com.example

import android.app.Application
import com.example.browser.DownloadHelper
import com.example.browser.NetworkMonitor
import com.example.data.local.db.OrbitDatabase
import com.example.data.local.prefs.SettingsDataStore
import com.example.data.repository.OrbitRepository

class AppContainer(application: Application) {
    val database: OrbitDatabase = OrbitDatabase.getInstance(application)
    val settingsDataStore: SettingsDataStore = SettingsDataStore(application)
    val repository: OrbitRepository = OrbitRepository(
        bookmarkDao = database.bookmarkDao(),
        historyDao = database.historyDao(),
        shortcutDao = database.shortcutDao(),
        downloadDao = database.downloadDao(),
        savedTabDao = database.savedTabDao(),
        settingsDataStore = settingsDataStore,
    )
    val downloadHelper: DownloadHelper = DownloadHelper(application)
    val networkMonitor: NetworkMonitor = NetworkMonitor(application)
}

class OrbitBrowserApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
