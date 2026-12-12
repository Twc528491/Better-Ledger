package io.github.twc528491.betterledger.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import io.github.twc528491.betterledger.BuildConfig
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.update.ApkInstaller
import io.github.twc528491.betterledger.data.update.UpdateErrorKind
import io.github.twc528491.betterledger.data.update.UpdateRepository
import io.github.twc528491.betterledger.data.update.UpdateState
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing

/**
 * 应用内更新交互对话框集合（检查中、已是最新、发现新版本、下载进度、校验中、安装权限/安装、错误与浏览器兜底）。
 * Debug 包（[BuildConfig.DEBUG] == true）下直接不渲染任何提示。
 */
@Composable
fun UpdateDialogs(
    updateRepository: UpdateRepository,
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

    when (val current = state) {
        UpdateState.Idle -> Unit

        UpdateState.Checking -> {
            if (!showManualFeedback) return
            AlertDialog(
                onDismissRequest = { updateRepository.dismiss() },
                title = { Text(stringResource(R.string.set_update_checking_title)) },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(LedgerSpacing.md))
                        Text(
                            stringResource(R.string.set_update_checking_message),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { updateRepository.dismiss() }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }

        UpdateState.UpToDate -> {
            if (!showManualFeedback) return
            AlertDialog(
                onDismissRequest = { updateRepository.dismiss() },
                title = { Text(stringResource(R.string.set_update_up_to_date_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.set_update_up_to_date_message,
                            BuildConfig.VERSION_NAME,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(onClick = { updateRepository.dismiss() }) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }

        is UpdateState.Available -> {
            val candidate = current.candidate
            val sizeLabel = Formatter.formatShortFileSize(context, candidate.sizeBytes)
            AlertDialog(
                onDismissRequest = { updateRepository.dismiss() },
                title = { Text(stringResource(R.string.set_update_available_title, candidate.versionName)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
                        Text(
                            stringResource(R.string.set_update_available_size, sizeLabel),
                            style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (candidate.releaseNotes.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                Text(
                                    text = candidate.releaseNotes,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        Spacer(Modifier.height(LedgerSpacing.xxs))
                        TextButton(
                            onClick = { updateRepository.ignoreVersion(candidate.versionCode) },
                        ) {
                            Text(stringResource(R.string.set_update_action_skip))
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { updateRepository.downloadAndVerify(candidate) }) {
                        Text(stringResource(R.string.set_update_action_download))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updateRepository.dismiss() }) {
                        Text(stringResource(R.string.set_update_action_later))
                    }
                },
            )
        }

        is UpdateState.Downloading -> {
            val total = current.totalBytes
            val downloaded = current.downloadedBytes
            val downloadedText = Formatter.formatShortFileSize(context, downloaded)
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.set_update_downloading_title, current.candidate.versionName)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.sm)) {
                        if (total > 0L) {
                            val fraction = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            val percent = (fraction * 100f).toInt().coerceIn(0, 100)
                            val totalText = Formatter.formatShortFileSize(context, total)
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                stringResource(
                                    R.string.set_update_downloading_progress,
                                    downloadedText,
                                    totalText,
                                    percent,
                                ),
                                style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                stringResource(R.string.set_update_downloading_indeterminate, downloadedText),
                                style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { updateRepository.dismiss() }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }

        is UpdateState.Verifying -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.set_update_verifying_title)) },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(LedgerSpacing.md))
                        Text(
                            stringResource(R.string.set_update_verifying_message),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                },
                confirmButton = {},
            )
        }

        is UpdateState.ReadyToInstall -> {
            if (current.needsInstallPermission) {
                AlertDialog(
                    onDismissRequest = { updateRepository.dismiss() },
                    title = { Text(stringResource(R.string.set_update_permission_title)) },
                    text = {
                        Text(
                            stringResource(
                                R.string.set_update_permission_message,
                                current.candidate.versionName,
                            ),
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                updateRepository.installer.launchInstallPermissionSettings(context)
                            },
                        ) {
                            Text(stringResource(R.string.set_update_action_grant_permission))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { updateRepository.dismiss() }) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    },
                )
            } else {
                AlertDialog(
                    onDismissRequest = { updateRepository.dismiss() },
                    title = { Text(stringResource(R.string.set_update_ready_title)) },
                    text = {
                        Text(
                            stringResource(
                                R.string.set_update_ready_message,
                                current.candidate.versionName,
                            ),
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                if (updateRepository.installReadyApk(context)) {
                                    updateRepository.dismiss()
                                }
                            },
                        ) {
                            Text(stringResource(R.string.set_update_action_install))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { updateRepository.dismiss() }) {
                            Text(stringResource(R.string.set_update_action_later))
                        }
                    },
                )
            }
        }

        is UpdateState.Error -> {
            val message = when (current.kind) {
                UpdateErrorKind.NETWORK_CHECK_FAILED ->
                    stringResource(R.string.set_update_error_check_network)
                UpdateErrorKind.NETWORK_DOWNLOAD_FAILED ->
                    stringResource(R.string.set_update_error_download_network)
                UpdateErrorKind.VERIFICATION_FAILED ->
                    stringResource(R.string.set_update_error_verification)
                UpdateErrorKind.UNSUPPORTED_SDK -> stringResource(
                    R.string.set_update_error_unsupported_sdk,
                    current.candidate?.versionName.orEmpty(),
                    current.candidate?.minSdk ?: 0,
                )
                UpdateErrorKind.INSTALL_LAUNCH_FAILED ->
                    stringResource(R.string.set_update_error_install_launch)
            }
            AlertDialog(
                onDismissRequest = { updateRepository.dismiss() },
                title = { Text(stringResource(R.string.set_update_error_title)) },
                text = { Text(message) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            ApkInstaller.openReleasesPage(context)
                            updateRepository.dismiss()
                        },
                    ) {
                        Text(stringResource(R.string.set_update_open_releases))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updateRepository.dismiss() }) {
                        Text(stringResource(R.string.action_close))
                    }
                },
            )
        }
    }
}
