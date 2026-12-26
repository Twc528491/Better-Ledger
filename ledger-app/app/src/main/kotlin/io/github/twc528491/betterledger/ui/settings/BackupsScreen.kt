package io.github.twc528491.betterledger.ui.settings

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.LedgerApplication
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.backup.BackupConstants
import io.github.twc528491.betterledger.data.backup.BackupListing
import io.github.twc528491.betterledger.data.backup.BackupScheduler
import io.github.twc528491.betterledger.data.backup.BackupStoreKind
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.ActionSheet
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.LedgerConfirmDialog
import io.github.twc528491.betterledger.ui.common.LedgerGroupLabel
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.PageSwitchRow
import io.github.twc528491.betterledger.ui.common.PrimaryButton
import io.github.twc528491.betterledger.ui.common.SheetAction
import io.github.twc528491.betterledger.ui.common.isLargeFont
import io.github.twc528491.betterledger.ui.common.recentTimeText
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.userMessage
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 备份与恢复：上次备份和“立即备份”、自动备份、保存位置、备份文件、导出、从文件恢复。 */
@Composable
fun BackupsScreen(container: AppContainer, navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = container.backupRepository
    val undo = rememberUndoRunner()
    // 没读到之前为 null；读到后 first 为上次备份时间。
    val lastBackup by remember { container.settings.lastBackupAt.map { Result.success(it) } }.collectAsStateWithLifecycle(initialValue = null)
    val backupDirUri by container.settings.backupDirUri.collectAsStateWithLifecycle(initialValue = null)
    val autoBackup by container.settings.autoBackupEnabled.collectAsStateWithLifecycle(initialValue = true)
    val warning by container.settings.lastBackupWarning.collectAsStateWithLifecycle(initialValue = null)
    var listing by remember { mutableStateOf<BackupListing?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var backingUp by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var choosingLocation by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf<RestoreRequest?>(null) }

    LaunchedEffect(reloadKey, backupDirUri) { listing = repository.listBackups() }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch {
            repository.useCustomFolder(uri)
                .onSuccess { undo.show(context.getString(R.string.set_backup_custom_folder_set)) }
                .onFailure { problem = context.getString(R.string.set_backup_folder_unusable, it.userMessage(context)) }
            reloadKey++
        }
    }
    val export = { done: Int, failed: Int, write: suspend (Uri) -> Unit ->
        { uri: Uri? ->
            if (uri != null) scope.launchSurviving(context, { write(uri) }) { result ->
                undo.show(context.getString(if (result.isSuccess) done else failed))
            }
            Unit
        }
    }
    val csvExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BackupConstants.MIME_CSV),
        export(R.string.set_export_csv_done, R.string.set_export_csv_failed) { context.writeTo(it, repository.buildCsv()) },
    )
    val jsonExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BackupConstants.MIME_JSON),
        export(R.string.set_export_json_done, R.string.set_export_json_failed) { context.writeTo(it, repository.buildBackupJson()) },
    )
    val databaseExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BackupConstants.MIME_SQLITE),
        export(R.string.set_export_sqlite_done, R.string.set_export_sqlite_failed) { uri ->
            val copy = File(context.cacheDir, "ledger-export-${System.currentTimeMillis()}.db")
            try {
                repository.copyDatabaseFileTo(copy).getOrThrow()
                context.writeTo(uri, withContext(Dispatchers.IO) { copy.readBytes() })
            } finally {
                copy.delete()
            }
        },
    )
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restoring = RestoreRequest(uri)
    }
    val backUp = {
        if (!backingUp) {
            backingUp = true
            scope.launch {
                repository.backupNow()
                    .onSuccess {
                        if (it.fellBackToDefault) problem = context.getString(R.string.set_backup_fell_back, it.locationLabel)
                        else undo.show(context.getString(R.string.set_backup_done, it.locationLabel))
                    }
                    .onFailure { problem = context.getString(R.string.set_backup_failed, it.userMessage(context)) }
                backingUp = false
                reloadKey++
            }
        }
        Unit
    }
    val location = listing?.location

    LedgerSubPage(
        title = stringResource(R.string.set_backups_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = lastBackup != null,
    ) {
        item(key = "backup") {
            LastBackup(lastBackup?.getOrNull(), backingUp, backUp)
            GroupDivider()
            PageSwitchRow(
                title = stringResource(R.string.set_auto_backup),
                subtitle = stringResource(R.string.set_auto_backup_subtitle),
                icon = LedgerIcons.Repeat,
                checked = autoBackup,
                onCheckedChange = { enabled ->
                    scope.launch {
                        container.settings.setAutoBackupEnabled(enabled)
                        if (enabled) BackupScheduler.enable(context) else BackupScheduler.disable(context)
                    }
                },
            )
            PageRow(
                title = stringResource(R.string.set_backup_location),
                icon = LedgerIcons.Folder,
                subtitle = if (location?.customUnavailable == true) stringResource(R.string.set_backup_custom_unavailable_note) else warning,
                subtitleColor = MaterialTheme.colorScheme.error,
                value = location?.store?.describe()?.trimEnd('/')?.substringAfterLast('/'),
                chevron = true,
                onClick = { if (location != null) choosingLocation = true },
            )
            val count = listing?.takeIf { it.listError == null }?.let { it.entries.size + it.internalEntries.size }
            PageRow(
                title = stringResource(R.string.set_backup_files),
                icon = LedgerIcons.Clock,
                value = count?.let { pluralStringResource(R.plurals.set_backup_file_count, it, it) },
                chevron = true,
                onClick = { navController.navigate(Routes.BACKUP_FILES) },
            )
            GroupDivider()
        }
        item(key = "export") {
            LedgerGroupLabel(stringResource(R.string.set_group_export))
            val month = TimeUtils.currentMonthKey()
            PageRow(
                title = stringResource(R.string.set_export_csv),
                subtitle = stringResource(R.string.set_export_csv_subtitle),
                icon = LedgerIcons.Chart,
                chevron = true,
                onClick = { csvExport.launch("ledger-export-$month.csv") },
            )
            PageRow(
                title = stringResource(R.string.set_export_json),
                subtitle = stringResource(R.string.set_export_json_subtitle),
                icon = LedgerIcons.Document,
                chevron = true,
                onClick = { jsonExport.launch("ledger-backup-$month.json") },
            )
            PageRow(
                title = stringResource(R.string.set_export_sqlite),
                subtitle = stringResource(R.string.set_export_sqlite_subtitle),
                icon = LedgerIcons.Download,
                chevron = true,
                onClick = { databaseExport.launch("ledger-export-$month.db") },
            )
            GroupDivider()
        }
        item(key = "restore") {
            LedgerGroupLabel(stringResource(R.string.set_group_restore))
            PageRow(
                title = stringResource(R.string.set_restore_from_file),
                subtitle = stringResource(R.string.set_restore_from_file_subtitle),
                icon = LedgerIcons.Restore,
                chevron = true,
                onClick = { restorePicker.launch(arrayOf(BackupConstants.MIME_JSON, BackupConstants.MIME_SQLITE, "*/*")) },
            )
        }
    }

    if (choosingLocation && location != null) {
        ActionSheet(
            title = stringResource(R.string.set_backup_location),
            subtitle = location.store.describe(),
            footer = when (location.store.kind) {
                BackupStoreKind.DEFAULT_SHARED -> stringResource(R.string.set_backup_default_shared_note)
                BackupStoreKind.DEFAULT_APP_FILES -> stringResource(R.string.set_backup_default_app_files_note)
                else -> null
            },
            actions = buildList {
                add(
                    SheetAction(LedgerIcons.Folder, stringResource(R.string.set_backup_pick_folder), chevron = true) { folderPicker.launch(null) },
                )
                if (location.isCustom) {
                    add(SheetAction(LedgerIcons.Restore, stringResource(R.string.set_backup_reset_folder)) { confirmReset = true })
                }
            },
            onDismiss = { choosingLocation = false },
        )
    }
    if (confirmReset) {
        LedgerConfirmDialog(
            title = stringResource(R.string.set_backup_reset_title),
            text = stringResource(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) R.string.set_backup_reset_message_shared
                else R.string.set_backup_reset_message_app,
            ),
            confirmLabel = stringResource(R.string.set_backup_reset_confirm),
            danger = false,
            onConfirm = {
                confirmReset = false
                scope.launch {
                    repository.useDefaultFolder()
                    reloadKey++
                }
            },
            onDismiss = { confirmReset = false },
        )
    }
    problem?.let { LedgerConfirmDialog(title = stringResource(R.string.dialog_notice), text = it, onDismiss = { problem = null }) }
    RestoreConfirmDialog(
        container = container,
        request = restoring,
        onDismiss = { restoring = null },
        onRestored = {
            restoring = null
            reloadKey++
            undo.show(context.getString(R.string.set_restore_success))
        },
        onFailed = {
            restoring = null
            reloadKey++
            problem = it
        },
    )
}

/**
 * 写文件不跟着页面走：从系统的文件选择器回来时安全锁可能刚好锁上，页面随后离开，
 * 半途取消会留下一个空文件。页面还在时才用 [done] 报告结果。
 */
internal fun <T> CoroutineScope.launchSurviving(context: Context, work: suspend () -> T, done: (Result<T>) -> Unit) {
    val result = CompletableDeferred<Result<T>>()
    (context.applicationContext as LedgerApplication).launchBackground { result.complete(runCatching { work() }) }
    launch { done(result.await()) }
}

/** 写入用户选的位置；打不开时抛出异常。 */
private suspend fun Context.writeTo(uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
    val stream = contentResolver.openOutputStream(uri) ?: throw IOException()
    stream.use { it.write(bytes) }
}

@Composable
private fun LastBackup(at: Long?, working: Boolean, onBackUp: () -> Unit) {
    val time: @Composable () -> Unit = {
        Column {
            Text(
                stringResource(R.string.set_backup_last_label),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                at?.let { recentTimeText(it) } ?: stringResource(R.string.set_backup_never),
                style = LedgerNumerals.of(MaterialTheme.typography.headlineSmall).copy(fontSize = 26.sp, lineHeight = 34.sp),
                fontWeight = FontWeight.Light,
            )
        }
    }
    val label = stringResource(if (working) R.string.set_backup_working else R.string.set_backup_now)
    val padding = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 8.dp)
    if (isLargeFont()) {
        Column(padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            time()
            PrimaryButton(label, onBackUp, Modifier.fillMaxWidth(), enabled = !working)
        }
    } else {
        Row(padding, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(end = 12.dp)) { time() }
            PrimaryButton(label, onBackUp, enabled = !working)
        }
    }
}
