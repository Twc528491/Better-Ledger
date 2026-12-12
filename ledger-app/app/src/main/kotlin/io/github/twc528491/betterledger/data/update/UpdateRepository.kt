package io.github.twc528491.betterledger.data.update

import android.content.Context
import android.os.Build
import io.github.twc528491.betterledger.BuildConfig
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.domain.update.UpdateCandidate
import io.github.twc528491.betterledger.domain.update.UpdateCheckDecision
import io.github.twc528491.betterledger.domain.update.UpdateRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

enum class UpdateErrorKind {
    NETWORK_CHECK_FAILED,
    NETWORK_DOWNLOAD_FAILED,
    VERIFICATION_FAILED,
    UNSUPPORTED_SDK,
    INSTALL_LAUNCH_FAILED,
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(
        val candidate: UpdateCandidate,
        val fromAutoCheck: Boolean,
    ) : UpdateState

    data class Downloading(
        val candidate: UpdateCandidate,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateState

    data class Verifying(val candidate: UpdateCandidate) : UpdateState
    data class ReadyToInstall(
        val candidate: UpdateCandidate,
        val apkFile: File,
        val needsInstallPermission: Boolean,
    ) : UpdateState

    data class Error(
        val kind: UpdateErrorKind,
        val candidate: UpdateCandidate? = null,
        val verificationFailure: ApkVerificationFailure? = null,
    ) : UpdateState
}

/**
 * 应用内自动更新仓库：
 * - Debug 包（[BuildConfig.DEBUG] == true）完全禁用检查、下载与提示；
 * - 默认关闭自动检查（零静默联网），仅在用户手动触发或主动开启自动检查开关后联网；
 * - 仅请求 GitHub Releases 官方接口 `/releases?per_page=10`，校验包名、签名证书指纹、SHA-256 与文件大小。
 */
class UpdateRepository(
    context: Context,
    private val settings: SettingsRepository,
    private val client: GitHubUpdateClient = GitHubUpdateClient(),
    private val verifier: ApkVerifier = ApkVerifier(context.applicationContext),
    val installer: ApkInstaller = ApkInstaller(context.applicationContext),
    private val isDebugBuild: Boolean = BuildConfig.DEBUG,
    private val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    private val deviceSdk: Int = Build.VERSION.SDK_INT,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    val isEnabled: Boolean
        get() = UpdateRules.isUpdateEnabled(isDebugBuild)

    /**
     * 首页可选周期自动检查入口：
     * 严格遵守 Debug 禁用 + 默认关闭（零静默联网）+ 24 小时节流；
     * 静默检查失败不弹错误框，避免断网环境干扰日常记账。
     */
    fun checkAutomaticallyIfDue() {
        if (!isEnabled) return
        if (_state.value !is UpdateState.Idle) return

        synchronized(this) {
            if (activeJob?.isActive == true) return
            activeJob = scope.launch {
                val autoEnabled = settings.autoUpdateCheckEnabled.first()
                val lastChecked = settings.lastUpdateCheckAt.first()
                val now = nowProvider()
                if (!UpdateRules.shouldRunAutoCheck(
                        isDebugBuild = isDebugBuild,
                        autoCheckEnabled = autoEnabled,
                        lastCheckedAtMillis = lastChecked,
                        nowMillis = now,
                    )
                ) {
                    return@launch
                }
                performCheck(manual = false)
            }
        }
    }

    /**
     * 设置页手动点击「检查更新」。
     */
    fun checkForUpdatesManual() {
        if (!isEnabled) return
        synchronized(this) {
            if (_state.value is UpdateState.Downloading || _state.value is UpdateState.Verifying) return
            activeJob?.cancel()
            _state.value = UpdateState.Checking
            activeJob = scope.launch {
                performCheck(manual = true)
            }
        }
    }

    /**
     * 下载并校验新版本 APK（先完整性校验，再包名 + 签名证书 SHA-256 校验）。
     */
    fun downloadAndVerify(candidate: UpdateCandidate) {
        if (!isEnabled) return
        synchronized(this) {
            activeJob?.cancel()
            _state.value = UpdateState.Downloading(
                candidate = candidate,
                downloadedBytes = 0L,
                totalBytes = candidate.sizeBytes,
            )
            activeJob = scope.launch {
                val targetFile = runCatching { installer.targetApkFile(candidate.apkName) }
                    .getOrElse {
                        _state.value = UpdateState.Error(
                            kind = UpdateErrorKind.VERIFICATION_FAILED,
                            candidate = candidate,
                            verificationFailure = ApkVerificationFailure.INVALID_APK,
                        )
                        return@launch
                    }

                try {
                    installer.cleanupCache()
                    client.downloadApk(
                        downloadUrl = candidate.apkDownloadUrl,
                        destination = targetFile,
                        expectedSizeBytes = candidate.sizeBytes,
                    ) { downloaded, total ->
                        _state.value = UpdateState.Downloading(
                            candidate = candidate,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                        )
                    }
                } catch (e: CancellationException) {
                    targetFile.delete()
                    throw e
                } catch (_: Throwable) {
                    targetFile.delete()
                    _state.value = UpdateState.Error(
                        kind = UpdateErrorKind.NETWORK_DOWNLOAD_FAILED,
                        candidate = candidate,
                    )
                    return@launch
                }

                _state.value = UpdateState.Verifying(candidate)
                val verification = verifier.verify(
                    apkFile = targetFile,
                    expectedSha256 = candidate.sha256,
                    expectedSizeBytes = candidate.sizeBytes,
                    expectedVersionCode = candidate.versionCode,
                )
                when (verification) {
                    is ApkVerificationResult.Valid -> {
                        _state.value = UpdateState.ReadyToInstall(
                            candidate = candidate,
                            apkFile = targetFile,
                            needsInstallPermission = !installer.canRequestPackageInstalls(),
                        )
                    }
                    is ApkVerificationResult.Invalid -> {
                        targetFile.delete()
                        _state.value = UpdateState.Error(
                            kind = UpdateErrorKind.VERIFICATION_FAILED,
                            candidate = candidate,
                            verificationFailure = verification.reason,
                        )
                    }
                }
            }
        }
    }

    /**
     * 从系统「允许安装未知应用」页面返回后刷新安装权限状态。
     */
    fun refreshInstallPermission() {
        val current = _state.value
        if (current is UpdateState.ReadyToInstall) {
            _state.value = current.copy(
                needsInstallPermission = !installer.canRequestPackageInstalls(),
            )
        }
    }

    /**
     * 唤起系统安装器安装已校验通过的 APK。
     */
    fun installReadyApk(activityOrContext: Context): Boolean {
        val current = _state.value
        if (current !is UpdateState.ReadyToInstall) return false
        if (!installer.canRequestPackageInstalls()) {
            _state.value = current.copy(needsInstallPermission = true)
            return false
        }
        val launched = installer.launchInstaller(activityOrContext, current.apkFile)
        if (!launched) {
            _state.value = UpdateState.Error(
                kind = UpdateErrorKind.INSTALL_LAUNCH_FAILED,
                candidate = current.candidate,
            )
        }
        return launched
    }

    /**
     * 用户选择「跳过此版本」：仅跳过该 versionCode，后续更高版本仍会提示。
     */
    fun ignoreVersion(versionCode: Int) {
        scope.launch {
            settings.setIgnoredUpdateVersionCode(versionCode)
        }
        dismiss()
    }

    fun dismiss() {
        synchronized(this) {
            activeJob?.cancel()
            activeJob = null
            _state.value = UpdateState.Idle
        }
    }

    private suspend fun performCheck(manual: Boolean) {
        try {
            val releases = client.fetchReleases().map(UpdateManifestParser::toReleaseEntry)
            val eligible = UpdateRules.filterEligibleReleases(releases)
            var fetchedManifestCount = 0
            var lastManifestError: Throwable? = null
            val candidates = buildList {
                for (entry in eligible) {
                    val manifestUrl = entry.manifestUrl ?: continue
                    val manifestResult = runCatching { client.fetchManifest(manifestUrl) }
                    val manifest = manifestResult.getOrNull()
                    if (manifest == null) {
                        val err = manifestResult.exceptionOrNull()
                        if (err is CancellationException) throw err
                        lastManifestError = err
                        continue
                    }
                    fetchedManifestCount++
                    UpdateManifestParser.toCandidate(entry, manifest)?.let(::add)
                }
            }
            if (eligible.isNotEmpty() && fetchedManifestCount == 0 && lastManifestError != null) {
                throw lastManifestError
            }

            settings.setLastUpdateCheckAt(nowProvider())
            val ignoredCode = settings.ignoredUpdateVersionCode.first()
            val decision = UpdateRules.selectBestUpdate(
                candidates = candidates,
                currentVersionCode = currentVersionCode,
                deviceSdk = deviceSdk,
                ignoredVersionCode = ignoredCode,
                isDebugBuild = isDebugBuild,
                respectIgnored = !manual,
            )

            _state.value = when (decision) {
                UpdateCheckDecision.DisabledInDebug -> UpdateState.Idle
                UpdateCheckDecision.UpToDate -> if (manual) UpdateState.UpToDate else UpdateState.Idle
                is UpdateCheckDecision.IgnoredVersion -> UpdateState.Idle
                is UpdateCheckDecision.UpdateAvailable -> UpdateState.Available(
                    candidate = decision.candidate,
                    fromAutoCheck = !manual,
                )
                is UpdateCheckDecision.UnsupportedSdk -> if (manual) {
                    UpdateState.Error(
                        kind = UpdateErrorKind.UNSUPPORTED_SDK,
                        candidate = decision.candidate,
                    )
                } else {
                    UpdateState.Idle
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            if (manual) {
                _state.value = UpdateState.Error(kind = UpdateErrorKind.NETWORK_CHECK_FAILED)
            } else {
                _state.value = UpdateState.Idle
            }
        }
    }
}
