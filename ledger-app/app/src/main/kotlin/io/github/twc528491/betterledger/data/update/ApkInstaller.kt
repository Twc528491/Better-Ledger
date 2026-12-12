package io.github.twc528491.betterledger.data.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.twc528491.betterledger.domain.update.UpdateRules
import java.io.File

/**
 * APK 缓存目录管理、系统安装器唤起及浏览器 Releases 兜底跳转。
 */
class ApkInstaller(private val context: Context) {

    fun updatesDir(): File = File(context.cacheDir, UPDATES_SUBDIR).apply {
        if (!exists()) mkdirs()
    }

    fun targetApkFile(apkName: String): File {
        val safeName = File(apkName).name
        require(safeName.isNotBlank() && safeName.endsWith(".apk", ignoreCase = true)) {
            "Invalid APK file name: $apkName"
        }
        return File(updatesDir(), safeName)
    }

    fun cleanupCache(keepFileName: String? = null) {
        val dir = File(context.cacheDir, UPDATES_SUBDIR)
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { file ->
            if (keepFileName == null || file.name != keepFileName) {
                file.delete()
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun buildInstallPermissionIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        )

    fun buildInstallIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun launchInstaller(activityOrContext: Context, apkFile: File): Boolean = runCatching {
        val intent = buildInstallIntent(apkFile).apply {
            if (activityOrContext !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        activityOrContext.startActivity(intent)
        true
    }.getOrDefault(false)

    fun launchInstallPermissionSettings(activityOrContext: Context): Boolean = runCatching {
        val intent = buildInstallPermissionIntent().apply {
            if (activityOrContext !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        activityOrContext.startActivity(intent)
        true
    }.getOrDefault(false)

    companion object {
        const val UPDATES_SUBDIR = "updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

        /**
         * 兜底入口：在系统浏览器打开 GitHub Releases 官方页面。
         */
        fun openReleasesPage(context: Context): Boolean = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(UpdateRules.RELEASES_PAGE_URL)).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
