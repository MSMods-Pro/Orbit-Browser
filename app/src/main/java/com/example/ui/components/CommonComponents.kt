package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.browser.UrlResolver
import com.example.data.model.LinkContextMenuRequest
import com.example.data.model.PageErrorType
import kotlin.math.abs

@Composable
fun SiteMonogram(
    title: String,
    url: String,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val palette = listOf(
        Color(0xFF4F46E5),
        Color(0xFF0D9488),
        Color(0xFF2563EB),
        Color(0xFF7C3AED),
        Color(0xFF0891B2),
        Color(0xFF4338CA),
        Color(0xFF0F766E),
        Color(0xFF6366F1),
    )
    val host = UrlResolver.displayHost(url).ifBlank { title }
    val bgColor = palette[abs(host.hashCode()) % palette.size]
    val letter = UrlResolver.firstLetter(title, url)

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = bgColor,
            ),
        )
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onAction,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun PageErrorOverlay(
    errorType: PageErrorType,
    detailMessage: String,
    onRetry: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val icon: ImageVector
    val title: String
    val message: String
    val iconTint: Color
    val iconBg: Color

    when (errorType) {
        PageErrorType.SSL -> {
            icon = Icons.Outlined.Lock
            title = stringResource(R.string.ssl_error_title)
            message = stringResource(R.string.ssl_error_message)
            iconTint = MaterialTheme.colorScheme.error
            iconBg = MaterialTheme.colorScheme.errorContainer
        }
        PageErrorType.OFFLINE -> {
            icon = Icons.Outlined.CloudOff
            title = stringResource(R.string.offline_title)
            message = stringResource(R.string.offline_message)
            iconTint = MaterialTheme.colorScheme.primary
            iconBg = MaterialTheme.colorScheme.primaryContainer
        }
        else -> {
            icon = Icons.Outlined.ErrorOutline
            title = stringResource(R.string.load_error_title)
            message = detailMessage.ifBlank { stringResource(R.string.offline_message) }
            iconTint = MaterialTheme.colorScheme.error
            iconBg = MaterialTheme.colorScheme.errorContainer
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(34.dp),
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onGoHome,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("error_home_button"),
                ) {
                    Text(stringResource(R.string.action_home))
                }
                if (errorType != PageErrorType.SSL) {
                    Button(
                        onClick = onRetry,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("error_retry_button"),
                    ) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
            }
        }
    }
}

@Composable
fun UrlEntryDialog(
    dialogTitle: String,
    initialTitle: String = "",
    initialUrl: String = "",
    showDelete: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (title: String, normalizedUrl: String) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val invalidUrlMsg = stringResource(R.string.validation_invalid_url)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.shortcut_name_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("url_dialog_title_input"),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.shortcut_url_label)) },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("url_dialog_url_input"),
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showDelete && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("url_dialog_delete_button"),
                    ) {
                        Text(
                            stringResource(R.string.action_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalized = UrlResolver.normalizeUserUrl(url)
                    if (normalized == null) {
                        errorText = invalidUrlMsg
                    } else {
                        val finalTitle = title.trim().ifBlank { UrlResolver.displayHost(normalized) }
                        onSave(finalTitle, normalized)
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("url_dialog_save_button"),
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrbitMenuSheet(
    hasActivePage: Boolean,
    isDesktopMode: Boolean,
    isPrivateSupported: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onOpenTabs: () -> Unit,
    onBookmarks: () -> Unit,
    onHistory: () -> Unit,
    onDownloads: () -> Unit,
    onSharePage: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onSettings: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            // 3x2 quick action tile grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MenuGridTile(
                    icon = Icons.Outlined.Add,
                    label = stringResource(R.string.menu_new_tab),
                    onClick = onNewTab,
                    testTag = "menu_new_tab",
                    modifier = Modifier.weight(1f),
                )
                MenuGridTile(
                    icon = Icons.Outlined.Shield,
                    label = stringResource(R.string.menu_private_tab),
                    enabled = true,
                    badgeMuted = !isPrivateSupported,
                    onClick = onNewPrivateTab,
                    testTag = "menu_private_tab",
                    modifier = Modifier.weight(1f),
                )
                MenuGridTile(
                    icon = Icons.Outlined.FilterNone,
                    label = stringResource(R.string.menu_open_tabs),
                    onClick = onOpenTabs,
                    testTag = "menu_open_tabs",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MenuGridTile(
                    icon = Icons.Outlined.BookmarkBorder,
                    label = stringResource(R.string.menu_bookmarks),
                    onClick = onBookmarks,
                    testTag = "menu_bookmarks",
                    modifier = Modifier.weight(1f),
                )
                MenuGridTile(
                    icon = Icons.Outlined.History,
                    label = stringResource(R.string.menu_history),
                    onClick = onHistory,
                    testTag = "menu_history",
                    modifier = Modifier.weight(1f),
                )
                MenuGridTile(
                    icon = Icons.Outlined.Download,
                    label = stringResource(R.string.menu_downloads),
                    onClick = onDownloads,
                    testTag = "menu_downloads",
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            if (hasActivePage) {
                MenuListRow(
                    icon = Icons.Outlined.Share,
                    label = stringResource(R.string.menu_share_page),
                    onClick = onSharePage,
                    testTag = "menu_share_page",
                )
                MenuListRow(
                    icon = Icons.Outlined.Search,
                    label = stringResource(R.string.menu_find_in_page),
                    onClick = onFindInPage,
                    testTag = "menu_find_in_page",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleDesktopSite)
                        .padding(horizontal = 12.dp)
                        .testTag("menu_desktop_site"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DesktopWindows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = stringResource(R.string.menu_desktop_site),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = isDesktopMode,
                        onCheckedChange = { onToggleDesktopSite() },
                    )
                }
            }

            MenuListRow(
                icon = Icons.Outlined.Settings,
                label = stringResource(R.string.menu_settings),
                onClick = onSettings,
                testTag = "menu_settings",
            )
        }
    }
}

@Composable
private fun MenuGridTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    badgeMuted: Boolean = false,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (badgeMuted) 0.45f else 0.75f),
        modifier = modifier
            .heightIn(min = 76.dp)
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (badgeMuted) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (badgeMuted) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MenuListRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun LinkContextDialog(
    request: LinkContextMenuRequest,
    isPrivateSupported: Boolean,
    onDismiss: () -> Unit,
    onOpenNewTab: () -> Unit,
    onOpenPrivateTab: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = UrlResolver.displayHost(request.url).ifBlank { "Link" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = request.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                MenuListRow(
                    icon = Icons.Outlined.OpenInNew,
                    label = stringResource(R.string.open_in_new_tab),
                    onClick = onOpenNewTab,
                    testTag = "link_open_new_tab",
                )
                if (isPrivateSupported) {
                    MenuListRow(
                        icon = Icons.Outlined.Shield,
                        label = stringResource(R.string.open_in_private_tab),
                        onClick = onOpenPrivateTab,
                        testTag = "link_open_private_tab",
                    )
                }
                MenuListRow(
                    icon = Icons.Outlined.ContentCopy,
                    label = stringResource(R.string.action_copy),
                    onClick = onCopy,
                    testTag = "link_copy",
                )
                MenuListRow(
                    icon = Icons.Outlined.Share,
                    label = stringResource(R.string.action_share),
                    onClick = onShare,
                    testTag = "link_share",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
