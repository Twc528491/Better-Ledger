package io.github.twc528491.betterledger.domain.update

import java.net.URI

/**
 * 可安装的更新候选版本（由 GitHub Releases 与 `update-manifest.json` 组装而成）。
 */
data class UpdateCandidate(
    val versionCode: Int,
    val versionName: String,
    val tagName: String,
    val minSdk: Int,
    val apkName: String,
    val apkDownloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val releaseNotes: String,
    val htmlUrl: String,
    val isPrerelease: Boolean,
)

/**
 * GitHub `/releases?per_page=10` 返回的单条发布摘要（纯领域结构，便于单测）。
 */
data class ReleaseEntry(
    val tagName: String,
    val isDraft: Boolean,
    val isPrerelease: Boolean,
    val htmlUrl: String,
    val manifestUrl: String?,
    val assetDownloadUrls: Map<String, String>,
)

/**
 * 更新检查决策结果。
 */
sealed interface UpdateCheckDecision {
    /** Debug 构建完全禁用更新检查与提示。 */
    data object DisabledInDebug : UpdateCheckDecision

    /** 已是最新兼容版本。 */
    data object UpToDate : UpdateCheckDecision

    /** 发现可安装的新版本。 */
    data class UpdateAvailable(val candidate: UpdateCandidate) : UpdateCheckDecision

    /** 发现新版本，但该版本已被用户跳过（仅自动检查时生效）。 */
    data class IgnoredVersion(val candidate: UpdateCandidate) : UpdateCheckDecision

    /** 仅存在高于当前设备 Android 版本的更新。 */
    data class UnsupportedSdk(
        val candidate: UpdateCandidate,
        val deviceSdk: Int,
    ) : UpdateCheckDecision
}

/**
 * 应用内更新纯业务规则（不依赖 Android Framework，全量 JVM 单测覆盖）。
 */
object UpdateRules {

    const val GITHUB_OWNER = "Twc528491"
    const val GITHUB_REPO = "Better-Ledger"
    const val RELEASES_PAGE_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"
    const val RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=10"
    const val MANIFEST_ASSET_NAME = "update-manifest.json"
    const val AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    private val ALLOWED_CDN_HOSTS = setOf(
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

    /**
     * 仅非 debug 构建允许更新检查与更新入口展示。
     */
    fun isUpdateEnabled(isDebugBuild: Boolean): Boolean = !isDebugBuild

    /**
     * 判断当前是否应触发周期自动检查：
     * - Debug 构建一律不检查；
     * - `autoCheckEnabled` 默认关闭，关闭时绝不联网；
     * - 开启后按 [intervalMillis]（默认 24 小时）节流。
     */
    fun shouldRunAutoCheck(
        isDebugBuild: Boolean,
        autoCheckEnabled: Boolean,
        lastCheckedAtMillis: Long?,
        nowMillis: Long,
        intervalMillis: Long = AUTO_CHECK_INTERVAL_MS,
    ): Boolean {
        if (isDebugBuild || !autoCheckEnabled) return false
        if (lastCheckedAtMillis == null) return true
        return nowMillis - lastCheckedAtMillis >= intervalMillis
    }

    /**
     * 过滤 `/releases?per_page=10` 列表：
     * - 丢弃 `draft == true`；
     * - 保留 `prerelease == true` 与正式版；
     * - 要求附带官方 GitHub 来源的 `update-manifest.json`。
     */
    fun filterEligibleReleases(releases: List<ReleaseEntry>): List<ReleaseEntry> =
        releases.filter { entry ->
            !entry.isDraft &&
                entry.manifestUrl != null &&
                isAllowedGitHubUrl(entry.manifestUrl)
        }

    /**
     * 从已解析的候选版本中严格按 `versionCode > currentVersionCode` 选择最佳更新。
     */
    fun selectBestUpdate(
        candidates: List<UpdateCandidate>,
        currentVersionCode: Int,
        deviceSdk: Int,
        ignoredVersionCode: Int?,
        isDebugBuild: Boolean,
        respectIgnored: Boolean,
    ): UpdateCheckDecision {
        if (isDebugBuild) return UpdateCheckDecision.DisabledInDebug

        val validNewer = candidates.filter { candidate ->
            candidate.versionCode > currentVersionCode &&
                candidate.versionName.isNotBlank() &&
                candidate.apkName.isNotBlank() &&
                candidate.sizeBytes > 0L &&
                isValidSha256Hex(candidate.sha256) &&
                isAllowedGitHubUrl(candidate.apkDownloadUrl)
        }

        if (validNewer.isEmpty()) return UpdateCheckDecision.UpToDate

        val bestCompatible = validNewer
            .filter { it.minSdk <= deviceSdk }
            .maxByOrNull { it.versionCode }

        if (bestCompatible != null) {
            if (respectIgnored && ignoredVersionCode != null && bestCompatible.versionCode <= ignoredVersionCode) {
                return UpdateCheckDecision.IgnoredVersion(bestCompatible)
            }
            return UpdateCheckDecision.UpdateAvailable(bestCompatible)
        }

        val highestIncompatible = validNewer.maxBy { it.versionCode }
        return UpdateCheckDecision.UnsupportedSdk(
            candidate = highestIncompatible,
            deviceSdk = deviceSdk,
        )
    }

    /**
     * 校验链接必须为 GitHub 官方 HTTPS 地址，禁止 HTTP 与任何第三方加速镜像。
     */
    fun isAllowedGitHubUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        val host = uri.host?.lowercase() ?: return false
        val path = uri.rawPath.orEmpty()

        return when (host) {
            "api.github.com" -> path.startsWith("/repos/$GITHUB_OWNER/$GITHUB_REPO/", ignoreCase = true)
            "github.com" -> path.startsWith("/$GITHUB_OWNER/$GITHUB_REPO/", ignoreCase = true)
            in ALLOWED_CDN_HOSTS -> path.isNotBlank()
            else -> false
        }
    }

    fun isValidSha256Hex(value: String): Boolean = SHA256_REGEX.matches(value.trim())
}
