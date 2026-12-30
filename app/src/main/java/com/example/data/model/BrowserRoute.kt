package com.example.data.model

sealed interface BrowserRoute {
    data object Home : BrowserRoute
    data object Browser : BrowserRoute
    data object Tabs : BrowserRoute
    data object Bookmarks : BrowserRoute
    data object History : BrowserRoute
    data object Downloads : BrowserRoute
    data object Settings : BrowserRoute
}
