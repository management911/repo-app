package com.example.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import com.example.domain.GitHubUrlParser

object ApkDownloadHelper {

    fun enqueueDownload(
        context: Context,
        url: String,
        suggestedFileName: String,
        title: String,
        bearerToken: String? = null
    ): Result<Long> {
        if (!GitHubUrlParser.isSafeDownloadUrl(url)) {
            return Result.failure(IllegalArgumentException("رابط التحميل غير موثوق أو غير مدعوم"))
        }

        val safeName = sanitizeFileName(suggestedFileName)
        val uri = Uri.parse(url)
        val request = DownloadManager.Request(uri)
            .setTitle(title)
            .setDescription(safeName)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)

        val host = uri.host?.lowercase().orEmpty()
        if (!bearerToken.isNullOrBlank() && host == "api.github.com") {
            request.addRequestHeader("Authorization", "Bearer ${bearerToken.trim()}")
            request.addRequestHeader("Accept", "application/vnd.github+json")
            request.addRequestHeader("X-GitHub-Api-Version", "2022-11-28")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
        } else {
            request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeName)
        }

        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return Result.failure(IllegalStateException("مدير التنزيلات غير متوفر على هذا الجهاز"))

        return runCatching { manager.enqueue(request) }
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(80)
        return cleaned.ifBlank { "repo2apk_package.apk" }
    }
}
