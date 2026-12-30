package com.example.browser

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import com.example.data.local.db.DownloadEntity
import com.example.data.model.PendingDownload

class DownloadHelper(private val context: Context) {
    private val downloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    fun enqueueDownload(pending: PendingDownload): DownloadEntity? {
        val uri = runCatching { Uri.parse(pending.url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null

        val fileName = URLUtil.guessFileName(
            pending.url,
            pending.contentDisposition,
            pending.mimeType,
        ).ifBlank { "download_${System.currentTimeMillis()}" }

        val safeMime = pending.mimeType.ifBlank { "application/octet-stream" }

        val request = DownloadManager.Request(uri).apply {
            setTitle(fileName)
            setDescription("Orbit Browser download")
            setMimeType(safeMime)
            if (pending.userAgent.isNotBlank()) {
                addRequestHeader("User-Agent", pending.userAgent)
            }
            val cookies = runCatching { CookieManager.getInstance().getCookie(pending.url) }.getOrNull()
            if (!cookies.isNullOrBlank()) {
                addRequestHeader("Cookie", cookies)
            }
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
        }

        val systemId = runCatching { downloadManager.enqueue(request) }.getOrElse { return null }
        return DownloadEntity(
            systemDownloadId = systemId,
            fileName = fileName,
            url = pending.url,
            mimeType = safeMime,
            totalBytes = pending.contentLength,
            status = DownloadEntity.STATUS_PENDING,
            createdAt = System.currentTimeMillis(),
        )
    }

    fun queryStatus(entity: DownloadEntity): DownloadEntity {
        val query = DownloadManager.Query().setFilterById(entity.systemDownloadId)
        downloadManager.query(query)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val downloadedCol = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val totalCol = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val mimeCol = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)

                val mappedStatus = if (statusCol >= 0) {
                    when (cursor.getInt(statusCol)) {
                        DownloadManager.STATUS_PENDING -> DownloadEntity.STATUS_PENDING
                        DownloadManager.STATUS_RUNNING -> DownloadEntity.STATUS_RUNNING
                        DownloadManager.STATUS_PAUSED -> DownloadEntity.STATUS_PAUSED
                        DownloadManager.STATUS_SUCCESSFUL -> DownloadEntity.STATUS_SUCCESSFUL
                        DownloadManager.STATUS_FAILED -> DownloadEntity.STATUS_FAILED
                        else -> entity.status
                    }
                } else {
                    entity.status
                }

                val downloaded = if (downloadedCol >= 0) cursor.getLong(downloadedCol) else entity.bytesDownloaded
                val total = if (totalCol >= 0) cursor.getLong(totalCol) else entity.totalBytes
                val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty().ifBlank { entity.mimeType } else entity.mimeType
                val localUri = if (mappedStatus == DownloadEntity.STATUS_SUCCESSFUL) {
                    runCatching {
                        downloadManager.getUriForDownloadedFile(entity.systemDownloadId)?.toString().orEmpty()
                    }.getOrDefault(entity.localUri)
                } else {
                    entity.localUri
                }

                return entity.copy(
                    status = mappedStatus,
                    bytesDownloaded = downloaded,
                    totalBytes = total,
                    mimeType = mime,
                    localUri = localUri,
                )
            }
        }
        return entity
    }

    fun openDownload(entity: DownloadEntity): Boolean {
        val uri = getShareableUri(entity) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entity.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun shareDownload(entity: DownloadEntity): Boolean {
        val uri = getShareableUri(entity) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = entity.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, entity.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, entity.fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun removeSystemDownload(systemDownloadId: Long) {
        runCatching { downloadManager.remove(systemDownloadId) }
    }

    private fun getShareableUri(entity: DownloadEntity): Uri? {
        if (entity.localUri.isNotBlank()) {
            return Uri.parse(entity.localUri)
        }
        return runCatching {
            downloadManager.getUriForDownloadedFile(entity.systemDownloadId)
        }.getOrNull()
    }
}
