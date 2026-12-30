package com.example.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.SearchEngine
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.orbitDataStore: DataStore<Preferences> by preferencesDataStore(name = "orbit_settings")

data class BrowserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val searchEngine: SearchEngine = SearchEngine.DEFAULT,
    val popupBlocking: Boolean = true,
    val activeTabId: String = "",
    val seededShortcuts: Boolean = false,
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SEARCH_ENGINE_ID = stringPreferencesKey("search_engine_id")
        val POPUP_BLOCKING = booleanPreferencesKey("popup_blocking")
        val ACTIVE_TAB_ID = stringPreferencesKey("active_tab_id")
        val SEEDED_SHORTCUTS = booleanPreferencesKey("seeded_shortcuts")
    }

    val preferences: Flow<BrowserPreferences> = context.orbitDataStore.data.map { prefs ->
        BrowserPreferences(
            themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
            searchEngine = SearchEngine.fromId(prefs[Keys.SEARCH_ENGINE_ID]),
            popupBlocking = prefs[Keys.POPUP_BLOCKING] ?: true,
            activeTabId = prefs[Keys.ACTIVE_TAB_ID] ?: "",
            seededShortcuts = prefs[Keys.SEEDED_SHORTCUTS] ?: false,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.orbitDataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.orbitDataStore.edit { it[Keys.SEARCH_ENGINE_ID] = engine.id }
    }

    suspend fun setPopupBlocking(enabled: Boolean) {
        context.orbitDataStore.edit { it[Keys.POPUP_BLOCKING] = enabled }
    }

    suspend fun setActiveTabId(tabId: String) {
        context.orbitDataStore.edit { it[Keys.ACTIVE_TAB_ID] = tabId }
    }

    suspend fun markShortcutsSeeded() {
        context.orbitDataStore.edit { it[Keys.SEEDED_SHORTCUTS] = true }
    }
}
