package com.example.data.model

import android.graphics.Bitmap

enum class PageErrorType {
    NONE,
    OFFLINE,
    SSL,
    GENERAL,
}

data class TabState(
    val id: String,
    val url: String = "",
    val title: String = "New Tab",
    val isPrivate: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val errorType: PageErrorType = PageErrorType.NONE,
    val errorMessage: String = "",
    val isFindActive: Boolean = false,
    val findQuery: String = "",
    val findCurrentMatch: Int = 0,
    val findTotalMatches: Int = 0,
    val isVideoPlaying: Boolean = false,
    val canEnterPip: Boolean = false,
    val previewBitmap: Bitmap? = null,
    val lastActiveAt: Long = System.currentTimeMillis(),
) {
    val isBlank: Boolean get() = url.isBlank()
    val isSecure: Boolean get() = url.startsWith("https://", ignoreCase = true)
}

data class LinkContextMenuRequest(
    val url: String,
    val title: String = "",
)

data class PendingDownload(
    val url: String,
    val userAgent: String,
    val contentDisposition: String,
    val mimeType: String,
    val contentLength: Long,
)
