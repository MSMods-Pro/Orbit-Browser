package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.http.SslError
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.model.LinkContextMenuRequest
import com.example.data.model.PageErrorType
import com.example.data.model.PendingDownload
import java.util.concurrent.ConcurrentHashMap

interface WebViewCallbacks {
    fun onPageStarted(tabId: String, url: String)
    fun onPageFinished(tabId: String, url: String, title: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onProgressChanged(tabId: String, progress: Int)
    fun onTitleReceived(tabId: String, title: String)
    fun onHistoryStateChanged(tabId: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onPageError(tabId: String, errorType: PageErrorType, message: String)
    fun onPopupBlocked(tabId: String, url: String)
    fun onOpenUrlInNewTab(url: String, isPrivate: Boolean)
    fun onLinkLongPress(request: LinkContextMenuRequest)
    fun onDownloadRequested(pending: PendingDownload)
    fun onFindResult(tabId: String, activeMatchOrdinal: Int, numberOfMatches: Int)
    fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback)
    fun onHideCustomView()
    fun onVideoStateChanged(tabId: String, isPlaying: Boolean)
    fun isPopupBlockingEnabled(): Boolean
    fun isNetworkOnline(): Boolean
}

class WebViewManager(
    private val context: Context,
    private val callbacks: WebViewCallbacks,
) {
    private val webViews = ConcurrentHashMap<String, WebView>()
    private val privateTabIds = mutableSetOf<String>()
    private var defaultUserAgents = ConcurrentHashMap<String, String>()
    private var isDarkMode: Boolean = false

    val isMultiProfileSupported: Boolean by lazy {
        runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
    }

    val webViewVersion: String by lazy {
        runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.versionName ?: "Unknown" }
            .getOrDefault("Unknown")
    }

    fun getOrCreateWebView(
        tabId: String,
        isPrivate: Boolean,
        isDesktopMode: Boolean,
        initialUrl: String = "",
    ): WebView {
        webViews[tabId]?.let { existing ->
            applyDarkMode(existing)
            return existing
        }

        val webView = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        if (isPrivate) {
            if (isMultiProfileSupported) {
                runCatching {
                    ProfileStore.getInstance().getOrCreateProfile(PRIVATE_PROFILE_NAME)
                    WebViewCompat.setProfile(webView, PRIVATE_PROFILE_NAME)
                }
            }
            privateTabIds.add(tabId)
        }

        configureWebView(webView, tabId, isPrivate, isDesktopMode)
        webViews[tabId] = webView

        if (initialUrl.isNotBlank() && UrlResolver.isSafeNavigationScheme(initialUrl)) {
            webView.loadUrl(initialUrl)
        }

        return webView
    }

    fun getExisting(tabId: String): WebView? = webViews[tabId]

    fun setDarkMode(dark: Boolean) {
        if (isDarkMode == dark) return
        isDarkMode = dark
        webViews.values.forEach { applyDarkMode(it) }
    }

    private fun applyDarkMode(webView: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            runCatching {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, isDarkMode)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(
        webView: WebView,
        tabId: String,
        isPrivate: Boolean,
        isDesktopMode: Boolean,
    ) {
        val settings = webView.settings
        defaultUserAgents[tabId] = settings.userAgentString

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            // Strictly disable local file and content URI access
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            mediaPlaybackRequiresUserGesture = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            loadWithOverviewMode = true
            useWideViewPort = true
            if (isPrivate) {
                cacheMode = WebSettings.LOAD_NO_CACHE
                @Suppress("DEPRECATION")
                databaseEnabled = false
                @Suppress("DEPRECATION")
                saveFormData = false
            } else {
                cacheMode = WebSettings.LOAD_DEFAULT
            }
        }

        applyDesktopModeInternal(webView, tabId, isDesktopMode)
        applyDarkMode(webView)

        webView.addJavascriptInterface(
            VideoStateBridge(tabId, callbacks),
            VIDEO_BRIDGE_NAME,
        )

        webView.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            if (isDoneCounting) {
                callbacks.onFindResult(tabId, activeMatchOrdinal, numberOfMatches)
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
            callbacks.onDownloadRequested(
                PendingDownload(
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                    contentLength = contentLength,
                ),
            )
        }

        webView.setOnLongClickListener { view ->
            val hit = (view as WebView).hitTestResult
            val url = when (hit.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE,
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE,
                -> hit.extra
                else -> null
            }
            if (!url.isNullOrBlank() && UrlResolver.isSafeNavigationScheme(url)) {
                callbacks.onLinkLongPress(LinkContextMenuRequest(url = url))
                true
            } else {
                false
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString() ?: return false
                // Block unsafe schemes inside WebView
                if (!UrlResolver.isSafeNavigationScheme(url)) {
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val resolvedUrl = url.orEmpty()
                callbacks.onPageStarted(tabId, resolvedUrl)
                callbacks.onVideoStateChanged(tabId, false)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val wv = view ?: return
                val resolvedUrl = url.orEmpty()
                callbacks.onPageFinished(
                    tabId = tabId,
                    url = resolvedUrl,
                    title = wv.title.orEmpty().ifBlank { UrlResolver.displayHost(resolvedUrl) },
                    canGoBack = wv.canGoBack(),
                    canGoForward = wv.canGoForward(),
                )
                injectVideoObserver(wv)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                val wv = view ?: return
                callbacks.onHistoryStateChanged(tabId, wv.canGoBack(), wv.canGoForward())
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    val isOffline = !callbacks.isNetworkOnline() ||
                        error?.errorCode == ERROR_HOST_LOOKUP ||
                        error?.errorCode == ERROR_CONNECT ||
                        error?.errorCode == ERROR_TIMEOUT
                    callbacks.onPageError(
                        tabId = tabId,
                        errorType = if (isOffline) PageErrorType.OFFLINE else PageErrorType.GENERAL,
                        message = error?.description?.toString().orEmpty(),
                    )
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?,
            ) {
                // Never bypass SSL errors
                handler?.cancel()
                callbacks.onPageError(
                    tabId = tabId,
                    errorType = PageErrorType.SSL,
                    message = "Certificate verification failed",
                )
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                callbacks.onProgressChanged(tabId, newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                if (!title.isNullOrBlank()) {
                    callbacks.onTitleReceived(tabId, title)
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                val srcView = view ?: return false
                val hit = srcView.hitTestResult
                val targetUrl = hit.extra
                if (callbacks.isPopupBlockingEnabled()) {
                    if (!targetUrl.isNullOrBlank() && UrlResolver.isSafeNavigationScheme(targetUrl)) {
                        callbacks.onPopupBlocked(tabId, targetUrl)
                    }
                    return false
                }
                if (!targetUrl.isNullOrBlank() && UrlResolver.isSafeNavigationScheme(targetUrl)) {
                    callbacks.onOpenUrlInNewTab(targetUrl, isPrivate)
                    return false
                }
                return false
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view != null && callback != null) {
                    callbacks.onShowCustomView(view, callback)
                }
            }

            override fun onHideCustomView() {
                callbacks.onHideCustomView()
            }
        }
    }

    private fun injectVideoObserver(webView: WebView) {
        // Only reports HTML5 <video> play/pause state so the PiP button appears where supported.
        // Does not modify ads, playback policies, or enable background playback/downloading.
        val script = """
            (function() {
              if (window.__orbitVideoBound) return;
              window.__orbitVideoBound = true;
              function notify() {
                var videos = document.getElementsByTagName('video');
                var playing = false;
                for (var i = 0; i < videos.length; i++) {
                  if (!videos[i].paused && !videos[i].ended && videos[i].readyState >= 2) {
                    playing = true;
                    break;
                  }
                }
                if (window.$VIDEO_BRIDGE_NAME && window.$VIDEO_BRIDGE_NAME.onState) {
                  window.$VIDEO_BRIDGE_NAME.onState(playing);
                }
              }
              document.addEventListener('play', notify, true);
              document.addEventListener('pause', notify, true);
              document.addEventListener('ended', notify, true);
              setTimeout(notify, 800);
            })();
        """.trimIndent()
        runCatching { webView.evaluateJavascript(script, null) }
    }

    fun setDesktopMode(tabId: String, enabled: Boolean) {
        val wv = webViews[tabId] ?: return
        applyDesktopModeInternal(wv, tabId, enabled)
        wv.reload()
    }

    private fun applyDesktopModeInternal(webView: WebView, tabId: String, enabled: Boolean) {
        val defaultUa = defaultUserAgents[tabId] ?: webView.settings.userAgentString
        webView.settings.userAgentString = if (enabled) DESKTOP_USER_AGENT else defaultUa
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
    }

    fun loadUrl(tabId: String, url: String) {
        if (!UrlResolver.isSafeNavigationScheme(url)) return
        webViews[tabId]?.loadUrl(url)
    }

    fun goBack(tabId: String): Boolean {
        val wv = webViews[tabId] ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            true
        } else {
            false
        }
    }

    fun goForward(tabId: String) {
        val wv = webViews[tabId] ?: return
        if (wv.canGoForward()) wv.goForward()
    }

    fun reload(tabId: String) {
        webViews[tabId]?.reload()
    }

    fun stopLoading(tabId: String) {
        webViews[tabId]?.stopLoading()
    }

    fun findAll(tabId: String, query: String) {
        val wv = webViews[tabId] ?: return
        if (query.isBlank()) {
            wv.clearMatches()
            callbacks.onFindResult(tabId, 0, 0)
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        webViews[tabId]?.findNext(forward)
    }

    fun clearFind(tabId: String) {
        webViews[tabId]?.clearMatches()
        callbacks.onFindResult(tabId, 0, 0)
    }

    fun toggleVideoPlayback(tabId: String) {
        val js = """
            (function() {
              var videos = document.getElementsByTagName('video');
              for (var i = 0; i < videos.length; i++) {
                if (videos[i].paused) { videos[i].play(); } else { videos[i].pause(); }
                break;
              }
            })();
        """.trimIndent()
        webViews[tabId]?.evaluateJavascript(js, null)
    }

    fun capturePreview(tabId: String): Bitmap? {
        val wv = webViews[tabId] ?: return null
        if (wv.width <= 0 || wv.height <= 0) return null
        return runCatching {
            val scale = 0.25f
            val bmpWidth = (wv.width * scale).toInt().coerceAtLeast(120)
            val bmpHeight = (wv.height * scale).toInt().coerceAtLeast(160)
            val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.RGB_565)
            val canvas = Canvas(bitmap)
            canvas.scale(bmpWidth.toFloat() / wv.width, bmpHeight.toFloat() / wv.height)
            wv.draw(canvas)
            bitmap
        }.getOrNull()
    }

    fun destroyTab(tabId: String) {
        val wv = webViews.remove(tabId)
        val wasPrivate = privateTabIds.remove(tabId)
        if (wv != null) {
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.removeJavascriptInterface(VIDEO_BRIDGE_NAME)
            if (wasPrivate) {
                wv.clearHistory()
                wv.clearCache(true)
            }
            wv.destroy()
        }
        defaultUserAgents.remove(tabId)
        if (wasPrivate && privateTabIds.isEmpty()) {
            deletePrivateProfile()
        }
    }

    fun deletePrivateProfile() {
        if (!isMultiProfileSupported) return
        runCatching {
            val store = ProfileStore.getInstance()
            if (store.allProfileNames.contains(PRIVATE_PROFILE_NAME)) {
                store.deleteProfile(PRIVATE_PROFILE_NAME)
            }
        }
    }

    fun clearBrowsingData(clearCache: Boolean, clearCookies: Boolean) {
        if (clearCache) {
            webViews.values.forEach { it.clearCache(true) }
            runCatching { WebStorage.getInstance().deleteAllData() }
        }
        if (clearCookies) {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
        }
    }

    fun onPauseAll() {
        webViews.values.forEach { it.onPause() }
    }

    fun onResumeAll() {
        webViews.values.forEach { it.onResume() }
    }

    fun destroyAll() {
        val hadPrivate = privateTabIds.isNotEmpty()
        webViews.values.forEach { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.removeJavascriptInterface(VIDEO_BRIDGE_NAME)
            wv.destroy()
        }
        webViews.clear()
        privateTabIds.clear()
        defaultUserAgents.clear()
        if (hadPrivate) {
            deletePrivateProfile()
        }
    }

    private class VideoStateBridge(
        private val tabId: String,
        private val callbacks: WebViewCallbacks,
    ) {
        @JavascriptInterface
        fun onState(isPlaying: Boolean) {
            callbacks.onVideoStateChanged(tabId, isPlaying)
        }
    }

    companion object {
        const val PRIVATE_PROFILE_NAME = "orbit_private_profile"
        private const val VIDEO_BRIDGE_NAME = "OrbitVideoState"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
