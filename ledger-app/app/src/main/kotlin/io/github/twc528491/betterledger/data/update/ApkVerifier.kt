package io.github.twc528491.betterledger.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class ApkVerificationFailure {
    FILE_MISSING,
    SIZE_MISMATCH,
    SHA256_MISMATCH,
    INVALID_APK,
    PACKAGE_NAME_MISMATCH,
    VERSION_CODE_MISMATCH,
    SIGNATURE_MISMATCH,
}

sealed interface ApkVerificationResult {
    data object Valid : ApkVerificationResult
    data class Invalid(val reason: ApkVerificationFailure) : ApkVerificationResult
}

/**
 * APK 双重安全校验：
 * 1. 文件完整性校验：文件大小 `sizeBytes` 与文件 `SHA-256`；
 * 2. 安装包身份与签名校验：包名、版本号以及签名证书 SHA-256 指纹集合与当前已安装应用一致
 *    （兼容 API 28+ `GET_SIGNING_CERTIFICATES` 与 API 26–27 `GET_SIGNATURES`）。
 */
class ApkVerifier(private val context: Context) {

    fun verify(
        apkFile: File,
        expectedSha256: String,
        expectedSizeBytes: Long,
        expectedVersionCode: Int? = null,
    ): ApkVerificationResult {
        val integrity = verifyFileIntegrity(apkFile, expectedSha256, expectedSizeBytes)
        if (integrity !is ApkVerificationResult.Valid) return integrity

        val pm = context.packageManager
        val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Invalid(ApkVerificationFailure.INVALID_APK)

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult.Invalid(ApkVerificationFailure.PACKAGE_NAME_MISMATCH)
        }

        if (expectedVersionCode != null && extractVersionCode(archiveInfo) != expectedVersionCode.toLong()) {
            return ApkVerificationResult.Invalid(ApkVerificationFailure.VERSION_CODE_MISMATCH)
        }

        val installedInfo = runCatching { getInstalledPackageInfo(pm, context.packageName) }.getOrNull()
            ?: return ApkVerificationResult.Invalid(ApkVerificationFailure.SIGNATURE_MISMATCH)

        val installedFingerprints = extractSigningFingerprints(installedInfo)
        val candidateFingerprints = extractSigningFingerprints(archiveInfo)
        if (!matchesSignatureSet(installedFingerprints, candidateFingerprints)) {
            return ApkVerificationResult.Invalid(ApkVerificationFailure.SIGNATURE_MISMATCH)
        }

        return ApkVerificationResult.Valid
    }

    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkPath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }

    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }

    private fun extractVersionCode(packageInfo: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

    private fun extractSigningFingerprints(packageInfo: PackageInfo): Set<String> {
        val signatures: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo ?: return emptySet()
            val signers = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.apkContentsSigners ?: signingInfo.signingCertificateHistory
            }
            signers ?: emptyArray()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures ?: emptyArray()
        }
        return signatures.mapTo(HashSet()) { sha256Hex(it.toByteArray()) }
    }

    companion object {
        fun verifyFileIntegrity(
            file: File,
            expectedSha256: String,
            expectedSizeBytes: Long,
        ): ApkVerificationResult {
            if (!file.isFile) {
                return ApkVerificationResult.Invalid(ApkVerificationFailure.FILE_MISSING)
            }
            if (expectedSizeBytes <= 0L || file.length() != expectedSizeBytes) {
                return ApkVerificationResult.Invalid(ApkVerificationFailure.SIZE_MISMATCH)
            }
            val actualSha256 = computeFileSha256(file)
            if (!actualSha256.equals(expectedSha256.trim(), ignoreCase = true)) {
                return ApkVerificationResult.Invalid(ApkVerificationFailure.SHA256_MISMATCH)
            }
            return ApkVerificationResult.Valid
        }

        fun matchesSignatureSet(
            installedFingerprints: Set<String>,
            candidateFingerprints: Set<String>,
        ): Boolean {
            val normalizedInstalled = installedFingerprints
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()
            val normalizedCandidate = candidateFingerprints
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()
            if (normalizedInstalled.isEmpty() || normalizedCandidate.isEmpty()) return false
            return normalizedInstalled == normalizedCandidate
        }

        fun computeFileSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            return bytesToHex(digest.digest())
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return bytesToHex(digest)
        }

        private fun bytesToHex(bytes: ByteArray): String =
            buildString(bytes.size * 2) {
                for (b in bytes) {
                    val v = b.toInt() and 0xFF
                    append(HEX_CHARS[v ushr 4])
                    append(HEX_CHARS[v and 0x0F])
                }
            }

        private const val HEX_CHARS = "0123456789abcdef"
    }
}
