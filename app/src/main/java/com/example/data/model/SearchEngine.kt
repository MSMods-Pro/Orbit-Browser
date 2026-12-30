package com.example.data.model

import android.net.Uri

data class SearchEngine(
    val id: String,
    val name: String,
    val searchUrlPrefix: String,
    val homeUrl: String,
) {
    fun buildSearchUrl(query: String): String = searchUrlPrefix + Uri.encode(query)

    companion object {
        val ALL = listOf(
            SearchEngine(
                id = "duckduckgo",
                name = "DuckDuckGo",
                searchUrlPrefix = "https://duckduckgo.com/?q=",
                homeUrl = "https://duckduckgo.com",
            ),
            SearchEngine(
                id = "google",
                name = "Google",
                searchUrlPrefix = "https://www.google.com/search?q=",
                homeUrl = "https://www.google.com",
            ),
            SearchEngine(
                id = "bing",
                name = "Bing",
                searchUrlPrefix = "https://www.bing.com/search?q=",
                homeUrl = "https://www.bing.com",
            ),
            SearchEngine(
                id = "brave",
                name = "Brave Search",
                searchUrlPrefix = "https://search.brave.com/search?q=",
                homeUrl = "https://search.brave.com",
            ),
            SearchEngine(
                id = "ecosia",
                name = "Ecosia",
                searchUrlPrefix = "https://www.ecosia.org/search?q=",
                homeUrl = "https://www.ecosia.org",
            ),
        )

        val DEFAULT = ALL.first()

        fun fromId(id: String?): SearchEngine =
            ALL.firstOrNull { it.id == id } ?: DEFAULT
    }
}
