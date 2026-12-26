package io.github.twc528491.betterledger.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.update.ApkInstaller
import io.github.twc528491.betterledger.data.update.UpdateErrorKind
import io.github.twc528491.betterledger.data.update.UpdateRepository
import io.github.twc528491.betterledger.data.update.UpdateState
import io.github.twc528491.betterledger.ui.common.LedgerConfirmDialog
import io.github.twc528491.betterledger.ui.common.SheetTextAction
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals

/** 应用内更新的对话框：发现新版本、下载、校验、安装、失败。Debug 包不显示。 */
@Composable
fun UpdateDialogs(
    updateRepository: UpdateRepository,
    /** 手动检查的页面：检查失败也要说明原因。“正在检查”和“已是最新版本”由页面自己显示。 */
    showManualFeedback: Boolean = true,
) {
    if (!updateRepository.isEnabled) return

    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return

    val state by updateRepository.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        updateRepository.refreshInstallPermission()
    }

    val dismiss = updateRepository::dismiss
    when (val current = state) {
        UpdateState.Idle, UpdateState.Checking, UpdateState.UpToDate -> Unit

        is UpdateState.Available -> {
            val candidate = current.candidate
            LedgerConfirmDialog(
                title = stringResource(R.string.set_update_available_title, candidate.versionName),
                text = stringResource(R.string.set_update_available_size, Formatter.formatShortFileSize(context, candidate.sizeBytes)),
                confirmLabel = stringResource(R.string.set_update_action_download),
                dismissLabel = stringResource(R.string.set_update_action_later),
                danger = false,
                onConfirm = { updateRepository.downloadAndVerify(candidate) },
                onDismiss = dismiss,
            ) {
                if (candidate.releaseNotes.isNotBlank()) {
                    Text(candidate.releaseNotes, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
                }
                SheetTextAction(stringResource(R.string.set_update_action_skip)) {
                    updateRepository.ignoreVersion(candidate.versionCode)
                }
            }
        }

        is UpdateState.Downloading -> {
            val total = current.totalBytes
            val downloaded = Formatter.formatShortFileSize(context, current.downloadedBytes)
            LedgerConfirmDialog(
                title = stringResource(R.string.set_update_downloading_title, current.candidate.versionName),
                dismissLabel = stringResource(R.string.action_cancel),
                closeOnOutside = false,
                onDismiss = dismiss,
            ) {
                val fraction = if (total > 0L) (current.downloadedBytes.toFloat() / total).coerceIn(0f, 1f) else null
                val bar = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp)
                if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = bar) else LinearProgressIndicator(bar)
                Text(
                    if (fraction != null) {
                        stringResource(
                            R.string.set_update_downloading_progress,
                            downloaded, Formatter.formatShortFileSize(context, total), (fraction * 100f).toInt(),
                        )
                    } else {
                        stringResource(R.string.set_update_downloading_indeterminate, downloaded)
                    },
                    style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        is UpdateState.Verifying -> LedgerConfirmDialog(
            title = stringResource(R.string.set_update_verifying_title),
            text = stringResource(R.string.set_update_verifying_message),
            dismissLabel = null,
            closeOnOutside = false,
            onDismiss = {},
        ) { LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp)) }

        is UpdateState.ReadyToInstall -> if (current.needsInstallPermission) {
            LedgerConfirmDialog(
                title = stringResource(R.string.set_update_permission_title),
                text = stringResource(R.string.set_update_permission_message, current.candidate.versionName),
                confirmLabel = stringResource(R.string.set_update_action_grant_permission),
                danger = false,
                onConfirm = { updateRepository.installer.launchInstallPermissionSettings(context) },
                onDismiss = dismiss,
            )
        } else {
            LedgerConfirmDialog(
                title = stringResource(R.string.set_update_ready_title),
                text = stringResource(R.string.set_update_ready_message, current.candidate.versionName),
                confirmLabel = stringResource(R.string.set_update_action_install),
                dismissLabel = stringResource(R.string.set_update_action_later),
                danger = false,
                onConfirm = { if (updateRepository.installReadyApk(context)) updateRepository.dismiss() },
                onDismiss = dismiss,
            )
        }

        is UpdateState.Error -> {
            if (current.kind == UpdateErrorKind.NETWORK_CHECK_FAILED && !showManualFeedback) return
            val candidate = current.candidate
            // 断网时可以直接重试；其他情况只能去网页手动下载。
            val retry: (() -> Unit)? = when {
                current.kind == UpdateErrorKind.NETWORK_CHECK_FAILED -> updateRepository::checkForUpdatesManual
                current.kind == UpdateErrorKind.NETWORK_DOWNLOAD_FAILED && candidate != null -> {
                    { updateRepository.downloadAndVerify(candidate) }
                }
                else -> null
            }
            val openReleases = {
                ApkInstaller.openReleasesPage(context)
                updateRepository.dismiss()
            }
            LedgerConfirmDialog(
                title = stringResource(R.string.set_update_error_title),
                text = when (current.kind) {
                    UpdateErrorKind.NETWORK_CHECK_FAILED -> stringResource(R.string.set_update_error_check_network)
                    UpdateErrorKind.NETWORK_DOWNLOAD_FAILED -> stringResource(R.string.set_update_error_download_network)
                    UpdateErrorKind.VERIFICATION_FAILED -> stringResource(R.string.set_update_error_verification)
                    UpdateErrorKind.UNSUPPORTED_SDK -> stringResource(
                        R.string.set_update_error_unsupported_sdk, candidate?.versionName.orEmpty(), candidate?.minSdk ?: 0,
                    )
                    UpdateErrorKind.INSTALL_LAUNCH_FAILED -> stringResource(R.string.set_update_error_install_launch)
                },
                confirmLabel = stringResource(if (retry != null) R.string.action_retry else R.string.set_update_open_releases),
                dismissLabel = stringResource(R.string.action_close),
                danger = false,
                onConfirm = retry ?: openReleases,
                onDismiss = dismiss,
            ) {
                if (retry != null) SheetTextAction(stringResource(R.string.set_update_open_releases), onClick = openReleases)
            }
        }
    }
}
