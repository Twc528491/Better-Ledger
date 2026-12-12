package io.github.twc528491.betterledger.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateRulesTest {

    private val validSha = "a".repeat(64)
    private val validApkUrl =
        "https://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0-beta.2/BetterLedger-v0.7.0-beta.2.apk"
    private val validManifestUrl =
        "https://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0-beta.2/update-manifest.json"

    private fun candidate(
        versionCode: Int = 19,
        versionName: String = "0.7.0-beta.2",
        tagName: String = "v0.7.0-beta.2",
        minSdk: Int = 26,
        apkName: String = "BetterLedger-v0.7.0-beta.2.apk",
        apkDownloadUrl: String = validApkUrl,
        sha256: String = validSha,
        sizeBytes: Long = 10_000_000L,
        releaseNotes: String = "Beta improvements",
        htmlUrl: String = "https://github.com/Twc528491/Better-Ledger/releases/tag/v0.7.0-beta.2",
        isPrerelease: Boolean = true,
    ) = UpdateCandidate(
        versionCode = versionCode,
        versionName = versionName,
        tagName = tagName,
        minSdk = minSdk,
        apkName = apkName,
        apkDownloadUrl = apkDownloadUrl,
        sha256 = sha256,
        sizeBytes = sizeBytes,
        releaseNotes = releaseNotes,
        htmlUrl = htmlUrl,
        isPrerelease = isPrerelease,
    )

    @Test
    fun `debug build completely disables updates`() {
        assertFalse(UpdateRules.isUpdateEnabled(isDebugBuild = true))
        assertTrue(UpdateRules.isUpdateEnabled(isDebugBuild = false))

        val decision = UpdateRules.selectBestUpdate(
            candidates = listOf(candidate(versionCode = 99)),
            currentVersionCode = 18,
            deviceSdk = 35,
            ignoredVersionCode = null,
            isDebugBuild = true,
            respectIgnored = false,
        )
        assertEquals(UpdateCheckDecision.DisabledInDebug, decision)
    }

    @Test
    fun `auto check obeys debug flag, opt-in default false, and 24h interval`() {
        val now = 1_700_000_000_000L
        assertFalse(
            UpdateRules.shouldRunAutoCheck(
                isDebugBuild = true,
                autoCheckEnabled = true,
                lastCheckedAtMillis = null,
                nowMillis = now,
            ),
        )
        assertFalse(
            UpdateRules.shouldRunAutoCheck(
                isDebugBuild = false,
                autoCheckEnabled = false,
                lastCheckedAtMillis = null,
                nowMillis = now,
            ),
        )
        assertTrue(
            UpdateRules.shouldRunAutoCheck(
                isDebugBuild = false,
                autoCheckEnabled = true,
                lastCheckedAtMillis = null,
                nowMillis = now,
            ),
        )
        assertFalse(
            UpdateRules.shouldRunAutoCheck(
                isDebugBuild = false,
                autoCheckEnabled = true,
                lastCheckedAtMillis = now - UpdateRules.AUTO_CHECK_INTERVAL_MS + 1_000L,
                nowMillis = now,
            ),
        )
        assertTrue(
            UpdateRules.shouldRunAutoCheck(
                isDebugBuild = false,
                autoCheckEnabled = true,
                lastCheckedAtMillis = now - UpdateRules.AUTO_CHECK_INTERVAL_MS,
                nowMillis = now,
            ),
        )
    }

    @Test
    fun `filterEligibleReleases drops drafts and keeps prereleases with official manifest`() {
        val releases = listOf(
            ReleaseEntry(
                tagName = "v0.7.0-draft",
                isDraft = true,
                isPrerelease = true,
                htmlUrl = UpdateRules.RELEASES_PAGE_URL,
                manifestUrl = validManifestUrl,
                assetDownloadUrls = mapOf(UpdateRules.MANIFEST_ASSET_NAME to validManifestUrl),
            ),
            ReleaseEntry(
                tagName = "v0.7.0-beta.2",
                isDraft = false,
                isPrerelease = true,
                htmlUrl = UpdateRules.RELEASES_PAGE_URL,
                manifestUrl = validManifestUrl,
                assetDownloadUrls = mapOf(UpdateRules.MANIFEST_ASSET_NAME to validManifestUrl),
            ),
            ReleaseEntry(
                tagName = "v0.7.0-no-manifest",
                isDraft = false,
                isPrerelease = false,
                htmlUrl = UpdateRules.RELEASES_PAGE_URL,
                manifestUrl = null,
                assetDownloadUrls = emptyMap(),
            ),
            ReleaseEntry(
                tagName = "v0.7.0-mirror",
                isDraft = false,
                isPrerelease = false,
                htmlUrl = UpdateRules.RELEASES_PAGE_URL,
                manifestUrl = "https://ghproxy.com/https://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0/update-manifest.json",
                assetDownloadUrls = emptyMap(),
            ),
        )

        val eligible = UpdateRules.filterEligibleReleases(releases)
        assertEquals(listOf("v0.7.0-beta.2"), eligible.map { it.tagName })
    }

    @Test
    fun `selectBestUpdate recognizes prerelease and picks highest versionCode`() {
        val beta1 = candidate(versionCode = 18, versionName = "0.7.0-beta.1", isPrerelease = true)
        val beta2 = candidate(versionCode = 19, versionName = "0.7.0-beta.2", isPrerelease = true)
        val stable = candidate(versionCode = 20, versionName = "0.7.0", isPrerelease = false)

        val betaDecision = UpdateRules.selectBestUpdate(
            candidates = listOf(beta1, beta2),
            currentVersionCode = 18,
            deviceSdk = 34,
            ignoredVersionCode = null,
            isDebugBuild = false,
            respectIgnored = true,
        )
        assertEquals(UpdateCheckDecision.UpdateAvailable(beta2), betaDecision)

        val highestDecision = UpdateRules.selectBestUpdate(
            candidates = listOf(beta2, stable),
            currentVersionCode = 18,
            deviceSdk = 34,
            ignoredVersionCode = null,
            isDebugBuild = false,
            respectIgnored = true,
        )
        assertEquals(UpdateCheckDecision.UpdateAvailable(stable), highestDecision)
    }

    @Test
    fun `selectBestUpdate returns UpToDate when versionCode is equal or older`() {
        val decision = UpdateRules.selectBestUpdate(
            candidates = listOf(candidate(versionCode = 18), candidate(versionCode = 17)),
            currentVersionCode = 18,
            deviceSdk = 34,
            ignoredVersionCode = null,
            isDebugBuild = false,
            respectIgnored = false,
        )
        assertEquals(UpdateCheckDecision.UpToDate, decision)
    }

    @Test
    fun `selectBestUpdate respects ignored version on auto check but not manual check`() {
        val beta2 = candidate(versionCode = 19)
        val beta3 = candidate(versionCode = 20, versionName = "0.7.0-beta.3")

        val autoIgnored = UpdateRules.selectBestUpdate(
            candidates = listOf(beta2),
            currentVersionCode = 18,
            deviceSdk = 34,
            ignoredVersionCode = 19,
            isDebugBuild = false,
            respectIgnored = true,
        )
        assertEquals(UpdateCheckDecision.IgnoredVersion(beta2), autoIgnored)

        val manualCheck = UpdateRules.selectBestUpdate(
            candidates = listOf(beta2),
            currentVersionCode = 18,
            deviceSdk = 34,
            ignoredVersionCode = 19,
            isDebugBuild = false,
            respectIgnored = false,
        )
        assertEquals(UpdateCheckDecision.UpdateAvailable(beta2), manualCheck)

        val newerThanIgnored = UpdateRules.selectBestUpdate(
            candidates = listOf(beta2, beta3),
            currentVersionCode = 18,
            deviceSdk = 34,
            ignoredVersionCode = 19,
            isDebugBuild = false,
            respectIgnored = true,
        )
        assertEquals(UpdateCheckDecision.UpdateAvailable(beta3), newerThanIgnored)
    }

    @Test
    fun `selectBestUpdate checks minSdk and falls back to compatible version when available`() {
        val requiresApi35 = candidate(versionCode = 20, minSdk = 35)
        val requiresApi26 = candidate(versionCode = 19, minSdk = 26)

        val unsupportedOnly = UpdateRules.selectBestUpdate(
            candidates = listOf(requiresApi35),
            currentVersionCode = 18,
            deviceSdk = 33,
            ignoredVersionCode = null,
            isDebugBuild = false,
            respectIgnored = false,
        )
        assertEquals(UpdateCheckDecision.UnsupportedSdk(requiresApi35, 33), unsupportedOnly)

        val fallbackCompatible = UpdateRules.selectBestUpdate(
            candidates = listOf(requiresApi35, requiresApi26),
            currentVersionCode = 18,
            deviceSdk = 33,
            ignoredVersionCode = null,
            isDebugBuild = false,
            respectIgnored = false,
        )
        assertEquals(UpdateCheckDecision.UpdateAvailable(requiresApi26), fallbackCompatible)
    }

    @Test
    fun `isAllowedGitHubUrl allows official GitHub URLs and rejects HTTP or third-party mirrors`() {
        assertTrue(UpdateRules.isAllowedGitHubUrl(UpdateRules.RELEASES_API_URL))
        assertTrue(UpdateRules.isAllowedGitHubUrl(validApkUrl))
        assertTrue(UpdateRules.isAllowedGitHubUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))
        assertTrue(UpdateRules.isAllowedGitHubUrl("https://release-assets.githubusercontent.com/github-production-release-asset/456"))

        // Reject HTTP, third-party mirrors, spoofed hostnames, and other repositories
        assertFalse(UpdateRules.isAllowedGitHubUrl("http://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0/app.apk"))
        assertFalse(UpdateRules.isAllowedGitHubUrl("https://ghproxy.com/https://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0/app.apk"))
        assertFalse(UpdateRules.isAllowedGitHubUrl("https://github.com.evil.example/Twc528491/Better-Ledger/releases/download/v0.7.0/app.apk"))
        assertFalse(UpdateRules.isAllowedGitHubUrl("https://github.com/OtherOwner/OtherRepo/releases/download/v1.0/app.apk"))
        assertFalse(UpdateRules.isAllowedGitHubUrl("https://user@github.com/Twc528491/Better-Ledger/releases/download/v0.7.0/app.apk"))
    }

    @Test
    fun `selectBestUpdate ignores candidates with invalid sha256 or mirror download URL`() {
        val mirrorCandidate = candidate(
            versionCode = 19,
            apkDownloadUrl = "https://mirror.example.com/BetterLedger.apk",
        )
        val badHashCandidate = candidate(
            versionCode = 20,
            sha256 = "not-a-valid-sha256",
        )

        val decision = UpdateRules.selectBestUpdate(
            candidates = listOf(mirrorCandidate, badHashCandidate),
            currentVersionCode = 18,
            deviceSdk = 35,
            ignoredVersionCode = null,
            isDebugBuild = false,
            respectIgnored = false,
        )
        assertEquals(UpdateCheckDecision.UpToDate, decision)
    }
}
