package com.example.ui.screens

import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.WebViewManager
import com.example.data.model.PageErrorType
import com.example.data.model.TabState
import com.example.ui.components.AddressEditBar
import com.example.ui.components.BrowserProgressBar
import com.example.ui.components.FindInPageBar
import com.example.ui.components.PageErrorOverlay
import com.example.ui.components.PhoneBottomToolbar
import com.example.ui.components.TabletTopToolbar

@Composable
fun BrowserScreen(
    tab: TabState,
    tabCount: Int,
    isBookmarked: Boolean,
    isAddressEditing: Boolean,
    isInPipMode: Boolean,
    webViewManager: WebViewManager,
    onAddressTap: () -> Unit,
    onAddressCancel: () -> Unit,
    onSubmitAddress: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onTabsClick: () -> Unit,
    onMenuClick: () -> Unit,
    onRetry: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onFindPrev: () -> Unit,
    onFindNext: () -> Unit,
    onFindClose: () -> Unit,
    onToggleVideoPlayback: () -> Unit,
    onEnterPip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useTopToolbar = maxWidth >= 600.dp

        Column(modifier = Modifier.fillMaxSize()) {
            if (!isInPipMode && useTopToolbar) {
                if (isAddressEditing) {
                    AddressEditBar(
                        currentUrl = tab.url,
                        onSubmit = onSubmitAddress,
                        onCancel = onAddressCancel,
                    )
                } else {
                    TabletTopToolbar(
                        tab = tab,
                        tabCount = tabCount,
                        isBookmarked = isBookmarked,
                        onBack = onBack,
                        onForward = onForward,
                        onReloadOrStop = onReloadOrStop,
                        onHome = onHome,
                        onAddressTap = onAddressTap,
                        onToggleBookmark = onToggleBookmark,
                        onTabsClick = onTabsClick,
                        onMenuClick = onMenuClick,
                    )
                }
                BrowserProgressBar(isLoading = tab.isLoading, progress = tab.progress)
                AnimatedVisibility(visible = tab.isFindActive) {
                    FindInPageBar(
                        query = tab.findQuery,
                        currentMatch = tab.findCurrentMatch,
                        totalMatches = tab.findTotalMatches,
                        onQueryChange = onFindQueryChange,
                        onPrev = onFindPrev,
                        onNext = onFindNext,
                        onClose = onFindClose,
                    )
                }
            }

            // Full-height WebView container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                AndroidView(
                    factory = { context ->
                        FrameLayout(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                    update = { container ->
                        val wv: WebView = webViewManager.getOrCreateWebView(
                            tabId = tab.id,
                            isPrivate = tab.isPrivate,
                            isDesktopMode = tab.isDesktopMode,
                            initialUrl = tab.url,
                        )
                        val currentChild = if (container.childCount > 0) container.getChildAt(0) else null
                        if (currentChild !== wv) {
                            container.removeAllViews()
                            (wv.parent as? ViewGroup)?.removeView(wv)
                            container.addView(
                                wv,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                if (tab.errorType != PageErrorType.NONE) {
                    PageErrorOverlay(
                        errorType = tab.errorType,
                        detailMessage = tab.errorMessage,
                        onRetry = onRetry,
                        onGoHome = onHome,
                    )
                }

                // Video Play/Pause & PiP controls shown ONLY when an active HTML5 video is playing
                if (!isInPipMode && tab.canEnterPip && tab.errorType == PageErrorType.NONE) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SmallFloatingActionButton(
                            onClick = onToggleVideoPlayback,
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            contentColor = MaterialTheme.colorScheme.primary,
                            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("video_play_pause_fab"),
                        ) {
                            Icon(
                                imageVector = if (tab.isVideoPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (tab.isVideoPlaying) "Pause video" else "Play video",
                            )
                        }
                        SmallFloatingActionButton(
                            onClick = onEnterPip,
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("video_pip_fab"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.pip_enter),
                            )
                        }
                    }
                }
            }

            if (!isInPipMode && !useTopToolbar) {
                AnimatedVisibility(visible = tab.isFindActive) {
                    FindInPageBar(
                        query = tab.findQuery,
                        currentMatch = tab.findCurrentMatch,
                        totalMatches = tab.findTotalMatches,
                        onQueryChange = onFindQueryChange,
                        onPrev = onFindPrev,
                        onNext = onFindNext,
                        onClose = onFindClose,
                    )
                }
                BrowserProgressBar(isLoading = tab.isLoading, progress = tab.progress)
                if (isAddressEditing) {
                    AddressEditBar(
                        currentUrl = tab.url,
                        onSubmit = onSubmitAddress,
                        onCancel = onAddressCancel,
                    )
                } else {
                    PhoneBottomToolbar(
                        tab = tab,
                        tabCount = tabCount,
                        isBookmarked = isBookmarked,
                        onBack = onBack,
                        onForward = onForward,
                        onHome = onHome,
                        onAddressTap = onAddressTap,
                        onToggleBookmark = onToggleBookmark,
                        onTabsClick = onTabsClick,
                        onMenuClick = onMenuClick,
                    )
                }
            }
        }
    }
}
