package io.github.twc528491.betterledger.ui.settings

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.backup.BackupRepository
import io.github.twc528491.betterledger.data.backup.RestoreOutcome
import io.github.twc528491.betterledger.ui.common.CheckRow
import io.github.twc528491.betterledger.ui.common.FieldError
import io.github.twc528491.betterledger.ui.common.LedgerConfirmDialog
import io.github.twc528491.betterledger.ui.common.rememberHapticDelete
import io.github.twc528491.betterledger.util.UserFacingException
import io.github.twc528491.betterledger.util.toUiText
import io.github.twc528491.betterledger.util.userMessage
import kotlinx.coroutines.launch

/** 待恢复的备份文件。 */
data class RestoreRequest(
    val uri: Uri,
    /** 已知文件名（用于判断 JSON / SQLite）；未知时为 null。 */
    val displayName: String? = null,
)

/**
 * 从备份恢复的确认与执行（备份与恢复、备份文件两页共用）。
 * JSON 恢复成功后回退失效的当前账本；SQLite 恢复成功后重启应用。
 */
@Composable
fun RestoreConfirmDialog(
    container: AppContainer,
    request: RestoreRequest?,
    onDismiss: () -> Unit,
    onRestored: () -> Unit,
    /** 失败的原因较长，由页面用对话框显示。 */
    onFailed: (String) -> Unit,
) {
    // 先于提前返回创建，保证恢复过程中对话框关闭也不会取消协程
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var working by remember(request) { mutableStateOf(false) }
    if (request == null) return

    LedgerConfirmDialog(
        title = stringResource(R.string.set_restore_confirm_title),
        text = stringResource(if (working) R.string.set_restore_working else R.string.set_restore_warning),
        confirmLabel = stringResource(R.string.action_restore),
        working = working,
        onDismiss = onDismiss,
        onConfirm = {
            working = true
            scope.launch {
                container.backupRepository.restoreFromUri(request.uri, request.displayName)
                    .onSuccess { outcome ->
                        when (outcome) {
                            RestoreOutcome.JSON_RESTORED -> {
                                container.ledgerRepository.fallbackCurrentLedgerIfInvalid()
                                onRestored()
                            }
                            RestoreOutcome.SQLITE_RESTART_REQUIRED -> BackupRepository.restartApp(context)
                        }
                    }
                    .onFailure { onFailed(context.getString(R.string.set_restore_failed, it.userMessage(context))) }
                working = false
            }
        },
    ) {
        request.displayName?.let {
            Text(
                it,
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 不能恢复的单项删除（定时扣款、校准记录、备份文件、通知样本）：先确认，失败原因写在框里。 */
@Composable
fun DeleteDialog(
    title: String,
    text: String?,
    onDismiss: () -> Unit,
    delete: suspend () -> Result<*>,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LedgerConfirmDialog(
        title = title,
        text = text,
        confirmLabel = stringResource(R.string.action_delete),
        working = working,
        onDismiss = onDismiss,
        onConfirm = {
            working = true
            error = null
            scope.launch {
                delete().onSuccess { onDeleted() }.onFailure { error = it.userMessage(context, R.string.set_delete_failed) }
                working = false
            }
        },
    ) { FieldError(error) }
}

/**
 * 可选地先执行“立即备份”，成功后再执行 [action]（彻底删除、合并账户等不可撤销操作）；
 * 备份失败则不执行，错误文案为 [backupFailedRes]（参数为失败原因）。
 */
suspend fun <T> runAfterOptionalBackup(
    container: AppContainer,
    backupFirst: Boolean,
    @StringRes backupFailedRes: Int,
    action: suspend () -> Result<T>,
): Result<T> {
    if (backupFirst) {
        val backup = container.backupRepository.backupNow()
        backup.exceptionOrNull()?.let {
            return Result.failure(
                UserFacingException(backupFailedRes, it.toUiText(R.string.set_error_unknown_short)),
            )
        }
    }
    return action()
}

/** 不可撤销操作确认框的文案（彻底删除 / 合并账户）。 */
data class IrreversibleActionTexts(
    @StringRes val working: Int,
    @StringRes val workingWithBackup: Int,
    @StringRes val confirm: Int,
    @StringRes val failed: Int,
    @StringRes val backupFailed: Int,
) {
    companion object {
        val PURGE = IrreversibleActionTexts(
            working = R.string.set_purge_working,
            workingWithBackup = R.string.set_purge_working_backup,
            confirm = R.string.action_purge,
            failed = R.string.set_delete_failed,
            backupFailed = R.string.set_purge_backup_failed,
        )
        val MERGE_ACCOUNT = IrreversibleActionTexts(
            working = R.string.account_merge_working,
            workingWithBackup = R.string.account_merge_working_backup,
            confirm = R.string.account_merge_confirm,
            failed = R.string.account_merge_failed,
            backupFailed = R.string.account_merge_backup_failed,
        )
    }
}

/**
 * 彻底删除确认框（分类 / 商家 / 标签 / 账户 / 账本共用）：写明影响范围，默认勾选“先备份一次”。
 * [impact] 为 null 表示还在统计，这时不能确认；[blockedReason] 非空时只显示原因和“好的”。
 */
@Composable
fun PurgeDialog(
    container: AppContainer,
    name: String,
    impact: String?,
    onDismiss: () -> Unit,
    purge: suspend () -> Result<Unit>,
    onPurged: () -> Unit = onDismiss,
    confirmEnabled: Boolean = true,
    blockedReason: String? = null,
    extra: @Composable ColumnScope.() -> Unit = {},
) = IrreversibleActionDialog(
    container = container,
    title = stringResource(R.string.set_purge_title, name),
    impact = impact,
    texts = IrreversibleActionTexts.PURGE,
    onDismiss = onDismiss,
    action = purge,
    onDone = onPurged,
    confirmEnabled = confirmEnabled,
    blockedReason = blockedReason,
    extra = extra,
)

/** 不能恢复的操作的通用确认框，默认先备份一次；备份失败就不执行。完成后关闭。 */
@Composable
fun IrreversibleActionDialog(
    container: AppContainer,
    title: String,
    impact: String?,
    texts: IrreversibleActionTexts,
    onDismiss: () -> Unit,
    action: suspend () -> Result<Unit>,
    onDone: () -> Unit = onDismiss,
    confirmEnabled: Boolean = true,
    blockedReason: String? = null,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    if (blockedReason != null) {
        LedgerConfirmDialog(title = title, text = blockedReason, onDismiss = onDismiss)
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val hapticDelete = rememberHapticDelete()
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var backupFirst by remember { mutableStateOf(true) }
    LedgerConfirmDialog(
        title = title,
        text = impact?.let { it + stringResource(R.string.set_sentence_separator) + stringResource(R.string.set_purge_irreversible) }
            ?: stringResource(R.string.set_purge_counting),
        confirmLabel = stringResource(texts.confirm),
        confirmEnabled = confirmEnabled && impact != null,
        working = working,
        onDismiss = onDismiss,
        onConfirm = {
            hapticDelete()
            working = true
            error = null
            scope.launch {
                runAfterOptionalBackup(container, backupFirst, texts.backupFailed, action)
                    .onSuccess { onDone() }
                    .onFailure { error = it.userMessage(context, texts.failed) }
                working = false
            }
        },
    ) {
        extra()
        CheckRow(stringResource(R.string.set_backup_first), backupFirst, enabled = !working) { backupFirst = it }
        if (working) {
            Text(
                stringResource(if (backupFirst) texts.workingWithBackup else texts.working),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FieldError(error)
    }
}
