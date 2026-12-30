package com.example.browser

import android.net.Uri
import android.util.Patterns
import com.example.data.model.SearchEngine

object UrlResolver {
    private val blockedSchemes = setOf("file", "content", "javascript", "data", "blob")
    private val domainPattern = Regex(
        """^([a-zA-Z0-9]([a-zA-Z0-9\-]{0,61}[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}(:\d{1,5})?(/.*)?$""",
    )
    private val ipv4Pattern = Regex(
        """^(\d{1,3}\.){3}\d{1,3}(:\d{1,5})?(/.*)?$""",
    )

    /**
     * Resolves user omnibox input into a safe HTTPS URL (preferred) or a search query URL.
     * Blocks local file/content/javascript schemes from being loaded directly.
     */
    fun resolve(rawInput: String, searchEngine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""

        val lower = trimmed.lowercase()
        val explicitScheme = trimmed.substringBefore("://", missingDelimiterValue = "").lowercase()
        if (blockedSchemes.any { lower.startsWith("$it:") }) {
            return searchEngine.buildSearchUrl(trimmed)
        }

        if (explicitScheme == "https") {
            return trimmed
        }
        if (explicitScheme == "http") {
            // Prefer HTTPS when user explicitly types http://
            return "https://" + trimmed.removePrefix(trimmed.substringBefore("://") + "://")
        }

        val hasWhitespace = trimmed.any { it.isWhitespace() }
        if (!hasWhitespace) {
            if (domainPattern.matches(trimmed) ||
                ipv4Pattern.matches(trimmed) ||
                Patterns.WEB_URL.matcher(trimmed).matches()
            ) {
                return "https://$trimmed"
            }
        }

        return searchEngine.buildSearchUrl(trimmed)
    }

    /**
     * Validates a manually entered shortcut or bookmark URL.
     * Returns a normalized HTTPS URL, or null if invalid.
     */
    fun normalizeUserUrl(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val lower = trimmed.lowercase()
        if (blockedSchemes.any { lower.startsWith("$it:") }) return null

        val candidate = when {
            lower.startsWith("https://") -> trimmed
            lower.startsWith("http://") -> "https://" + trimmed.substring(7)
            else -> "https://$trimmed"
        }

        val uri = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        if (!host.contains('.')) return null
        return candidate
    }

    fun isSafeNavigationScheme(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://") || lower == "about:blank"
    }

    fun displayHost(url: String): String {
        if (url.isBlank()) return ""
        return runCatching {
            val host = Uri.parse(url).host.orEmpty()
            host.removePrefix("www.")
        }.getOrDefault(url)
    }

    fun firstLetter(title: String, url: String): String {
        val source = title.trim().ifBlank { displayHost(url) }
        return source.firstOrNull()?.uppercaseChar()?.toString() ?: "O"
    }
}
