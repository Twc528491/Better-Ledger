package io.github.twc528491.betterledger.data.update

import io.github.twc528491.betterledger.domain.update.UpdateRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateManifestTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sampleSha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    @Test
    fun `parseManifest parses valid JSON and ignores unknown future keys`() {
        val raw = """
            {
              "schemaVersion": 1,
              "versionCode": 19,
              "versionName": "0.7.0-beta.2",
              "tagName": "v0.7.0-beta.2",
              "minSdk": 26,
              "apkName": "BetterLedger-v0.7.0-beta.2.apk",
              "sha256": "${sampleSha256.uppercase()}",
              "sizeBytes": 12345678,
              "releaseNotes": "- 修复若干问题\n- 优化体验",
              "futureExtraField": "ignored"
            }
        """.trimIndent()

        val manifest = UpdateManifestParser.parseManifest(raw)
        assertEquals(1, manifest.schemaVersion)
        assertEquals(19, manifest.versionCode)
        assertEquals("0.7.0-beta.2", manifest.versionName)
        assertEquals("v0.7.0-beta.2", manifest.tagName)
        assertEquals(26, manifest.minSdk)
        assertEquals("BetterLedger-v0.7.0-beta.2.apk", manifest.apkName)
        assertEquals(sampleSha256, manifest.sha256)
        assertEquals(12345678L, manifest.sizeBytes)
        assertEquals("- 修复若干问题\n- 优化体验", manifest.releaseNotes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parseManifest rejects invalid sha256`() {
        val raw = """
            {
              "versionCode": 19,
              "versionName": "0.7.0-beta.2",
              "tagName": "v0.7.0-beta.2",
              "minSdk": 26,
              "apkName": "BetterLedger-v0.7.0-beta.2.apk",
              "sha256": "1234",
              "sizeBytes": 100
            }
        """.trimIndent()
        UpdateManifestParser.parseManifest(raw)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parseManifest rejects path traversal in apkName`() {
        val raw = """
            {
              "versionCode": 19,
              "versionName": "0.7.0-beta.2",
              "tagName": "v0.7.0-beta.2",
              "minSdk": 26,
              "apkName": "../evil.apk",
              "sha256": "$sampleSha256",
              "sizeBytes": 100
            }
        """.trimIndent()
        UpdateManifestParser.parseManifest(raw)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parseManifest rejects non-positive sizeBytes`() {
        val raw = """
            {
              "versionCode": 19,
              "versionName": "0.7.0-beta.2",
              "tagName": "v0.7.0-beta.2",
              "minSdk": 26,
              "apkName": "BetterLedger-v0.7.0-beta.2.apk",
              "sha256": "$sampleSha256",
              "sizeBytes": 0
            }
        """.trimIndent()
        UpdateManifestParser.parseManifest(raw)
    }

    @Test
    fun `parseReleases and toCandidate assemble prerelease candidate from GitHub API payload`() {
        val releasesJson = """
            [
              {
                "tag_name": "v0.7.0-draft",
                "draft": true,
                "prerelease": true,
                "html_url": "https://github.com/Twc528491/Better-Ledger/releases/tag/v0.7.0-draft",
                "assets": [
                  {
                    "name": "update-manifest.json",
                    "browser_download_url": "https://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0-draft/update-manifest.json",
                    "size": 256
                  }
                ]
              },
              {
                "tag_name": "v0.7.0-beta.2",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/Twc528491/Better-Ledger/releases/tag/v0.7.0-beta.2",
                "assets": [
                  {
                    "name": "update-manifest.json",
                    "browser_download_url": "https://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0-beta.2/update-manifest.json",
                    "size": 312
                  },
                  {
                    "name": "BetterLedger-v0.7.0-beta.2.apk",
                    "browser_download_url": "https://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0-beta.2/BetterLedger-v0.7.0-beta.2.apk",
                    "size": 8888888
                  }
                ]
              }
            ]
        """.trimIndent()

        val entries = UpdateManifestParser.parseReleases(releasesJson)
            .map(UpdateManifestParser::toReleaseEntry)
        val eligible = UpdateRules.filterEligibleReleases(entries)
        assertEquals(1, eligible.size)
        assertEquals("v0.7.0-beta.2", eligible.first().tagName)
        assertTrue(eligible.first().isPrerelease)

        val manifest = UpdateManifest(
            versionCode = 19,
            versionName = "0.7.0-beta.2",
            tagName = "v0.7.0-beta.2",
            minSdk = 26,
            apkName = "BetterLedger-v0.7.0-beta.2.apk",
            sha256 = sampleSha256,
            sizeBytes = 8888888L,
            releaseNotes = "Notes",
        )
        val candidate = UpdateManifestParser.toCandidate(eligible.first(), manifest)
        assertNotNull(candidate)
        assertEquals(19, candidate!!.versionCode)
        assertEquals(
            "https://github.com/Twc528491/Better-Ledger/releases/download/v0.7.0-beta.2/BetterLedger-v0.7.0-beta.2.apk",
            candidate.apkDownloadUrl,
        )

        val missingApkManifest = manifest.copy(apkName = "missing.apk")
        assertNull(UpdateManifestParser.toCandidate(eligible.first(), missingApkManifest))
    }

    @Test
    fun `verifyFileIntegrity validates existence, sizeBytes, and sha256`() {
        val missing = tempFolder.newFile("deleted.apk").apply { delete() }
        assertEquals(
            ApkVerificationResult.Invalid(ApkVerificationFailure.FILE_MISSING),
            ApkVerifier.verifyFileIntegrity(missing, sampleSha256, 10L),
        )

        val file = tempFolder.newFile("test.apk")
        val content = "better-ledger-apk-payload".toByteArray()
        file.writeBytes(content)
        val expectedSha = ApkVerifier.computeFileSha256(file)

        assertEquals(
            ApkVerificationResult.Valid,
            ApkVerifier.verifyFileIntegrity(file, expectedSha.uppercase(), content.size.toLong()),
        )
        assertEquals(
            ApkVerificationResult.Invalid(ApkVerificationFailure.SIZE_MISMATCH),
            ApkVerifier.verifyFileIntegrity(file, expectedSha, content.size.toLong() + 1),
        )
        assertEquals(
            ApkVerificationResult.Invalid(ApkVerificationFailure.SHA256_MISMATCH),
            ApkVerifier.verifyFileIntegrity(file, "f".repeat(64), content.size.toLong()),
        )
    }

    @Test
    fun `matchesSignatureSet enforces exact non-empty SHA-256 certificate set match`() {
        val fpA = "a".repeat(64)
        val fpB = "b".repeat(64)

        assertTrue(ApkVerifier.matchesSignatureSet(setOf(fpA), setOf(fpA.uppercase())))
        assertTrue(ApkVerifier.matchesSignatureSet(setOf(fpA, fpB), setOf(fpB, fpA)))
        assertFalse(ApkVerifier.matchesSignatureSet(setOf(fpA), setOf(fpB)))
        assertFalse(ApkVerifier.matchesSignatureSet(setOf(fpA), setOf(fpA, fpB)))
        assertFalse(ApkVerifier.matchesSignatureSet(emptySet(), emptySet()))
        assertFalse(ApkVerifier.matchesSignatureSet(setOf(fpA), emptySet()))
    }
}
