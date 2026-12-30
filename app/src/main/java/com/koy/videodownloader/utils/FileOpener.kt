package com.koy.videodownloader.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object FileOpener {

    const val KOY_SHARE_PACKAGE = "com.koyshare.app"

    private fun resolveUri(context: Context, contentUriString: String, filePath: String): Uri? {
        if (contentUriString.isNotBlank()) {
            val parsed = Uri.parse(contentUriString)
            if (parsed.scheme == "content") return parsed
        }
        if (filePath.isNotBlank()) {
            val file = File(filePath)
            if (file.exists()) {
                return runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull()
            }
        }
        return null
    }

    fun isAppInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)
    }

    /**
     * Shares one or more downloaded files (videos/MP3s) directly to KOY SHARE (`com.koyshare.app`)
     * when installed and [preferKoyShare] is true, or falls back to the Android Sharesheet.
     * Includes relative-path hints so KOY SHARE can sync files to matching folders across devices.
     */
    fun shareMultipleFiles(
        context: Context,
        files: List<Triple<String, String, String>>, // (contentUri, filePath, relativePath)
        preferKoyShare: Boolean = true,
    ): Result<Boolean> {
        val uris = ArrayList<Uri>()
        val relPaths = ArrayList<String>()
        for ((contentUri, filePath, relPath) in files) {
            val uri = resolveUri(context, contentUri, filePath) ?: continue
            uris.add(uri)
            relPaths.add(relPath.ifBlank { filePath })
        }
        if (uris.isEmpty()) {
            return Result.failure(IllegalStateException("No readable files found for the selected items."))
        }

        val baseIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }.apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("koy_sync_source", "koy_video_downloader")
            putStringArrayListExtra("koy_sync_relative_paths", relPaths)
        }

        val sendToKoyShare = preferKoyShare && isAppInstalled(context, KOY_SHARE_PACKAGE)
        val launchIntent = if (sendToKoyShare) {
            baseIntent.apply {
                setPackage(KOY_SHARE_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent.createChooser(baseIntent, "Share ${uris.size} file${if (uris.size == 1) "" else "s"}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        return try {
            context.startActivity(launchIntent)
            Result.success(sendToKoyShare)
        } catch (exc: Exception) {
            if (sendToKoyShare) {
                runCatching {
                    val fallback = Intent.createChooser(baseIntent.apply { setPackage(null) }, "Share files").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallback)
                }.fold(
                    onSuccess = { Result.success(false) },
                    onFailure = { Result.failure(it) },
                )
            } else {
                Result.failure(exc)
            }
        }
    }

    fun openFile(context: Context, contentUriString: String, filePath: String, mimeType: String): Result<Unit> {
        val uri = resolveUri(context, contentUriString, filePath)
            ?: return Result.failure(IllegalStateException("File not found on device."))
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            Result.success(Unit)
        } catch (_: ActivityNotFoundException) {
            Result.failure(IllegalStateException("No app installed to open this file type."))
        } catch (exc: Exception) {
            Result.failure(exc)
        }
    }

    fun shareFile(context: Context, contentUriString: String, filePath: String, mimeType: String, title: String): Result<Unit> {
        val uri = resolveUri(context, contentUriString, filePath)
            ?: return Result.failure(IllegalStateException("File not found on device."))
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share $title").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (exc: Exception) {
            Result.failure(exc)
        }
    }
}
