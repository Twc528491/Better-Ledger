package io.github.twc528491.betterledger.data.update

import io.github.twc528491.betterledger.domain.update.ReleaseEntry
import io.github.twc528491.betterledger.domain.update.UpdateCandidate
import io.github.twc528491.betterledger.domain.update.UpdateRules
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * GitHub Release 附件 `update-manifest.json` 数据模型。
 */
@Serializable
data class UpdateManifest(
    val schemaVersion: Int = 1,
    val versionCode: Int,
    val versionName: String,
    val tagName: String,
    val minSdk: Int = 26,
    val apkName: String,
    val sha256: String,
    val sizeBytes: Long,
    val releaseNotes: String = "",
)

/**
 * GitHub API `/releases?per_page=10` 返回的 Release 条目。
 */
@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String = "",
    val body: String? = null,
    val assets: List<GitHubAssetDto> = emptyList(),
)

/**
 * GitHub Release 资产条目。
 */
@Serializable
data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
)

/**
 * `update-manifest.json` 与 GitHub Releases API 响应解析器。
 */
object UpdateManifestParser {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    fun parseReleases(rawJson: String): List<GitHubReleaseDto> =
        json.decodeFromString<List<GitHubReleaseDto>>(rawJson)

    fun parseManifest(rawJson: String): UpdateManifest {
        val manifest = json.decodeFromString<UpdateManifest>(rawJson)
        require(manifest.versionCode > 0) { "Invalid versionCode: ${manifest.versionCode}" }
        require(manifest.versionName.isNotBlank()) { "versionName must not be blank" }
        require(manifest.tagName.isNotBlank()) { "tagName must not be blank" }
        require(manifest.minSdk > 0) { "Invalid minSdk: ${manifest.minSdk}" }
        require(manifest.apkName.isNotBlank()) { "apkName must not be blank" }
        require(!manifest.apkName.contains('/') && !manifest.apkName.contains('\\') && !manifest.apkName.contains("..")) {
            "Unsafe apkName: ${manifest.apkName}"
        }
        require(manifest.sizeBytes > 0L) { "Invalid sizeBytes: ${manifest.sizeBytes}" }
        require(UpdateRules.isValidSha256Hex(manifest.sha256)) { "Invalid sha256 digest" }
        return manifest.copy(sha256 = manifest.sha256.trim().lowercase())
    }

    fun toReleaseEntry(dto: GitHubReleaseDto): ReleaseEntry {
        val assetMap = dto.assets
            .filter { it.name.isNotBlank() && it.browserDownloadUrl.isNotBlank() }
            .associate { it.name to it.browserDownloadUrl }
        return ReleaseEntry(
            tagName = dto.tagName,
            isDraft = dto.draft,
            isPrerelease = dto.prerelease,
            htmlUrl = dto.htmlUrl.ifBlank { UpdateRules.RELEASES_PAGE_URL },
            manifestUrl = assetMap[UpdateRules.MANIFEST_ASSET_NAME],
            assetDownloadUrls = assetMap,
        )
    }

    fun toCandidate(entry: ReleaseEntry, manifest: UpdateManifest): UpdateCandidate? {
        val apkUrl = entry.assetDownloadUrls[manifest.apkName] ?: return null
        if (!UpdateRules.isAllowedGitHubUrl(apkUrl)) return null
        return UpdateCandidate(
            versionCode = manifest.versionCode,
            versionName = manifest.versionName,
            tagName = manifest.tagName,
            minSdk = manifest.minSdk,
            apkName = manifest.apkName,
            apkDownloadUrl = apkUrl,
            sha256 = manifest.sha256,
            sizeBytes = manifest.sizeBytes,
            releaseNotes = manifest.releaseNotes,
            htmlUrl = entry.htmlUrl,
            isPrerelease = entry.isPrerelease,
        )
    }
}
