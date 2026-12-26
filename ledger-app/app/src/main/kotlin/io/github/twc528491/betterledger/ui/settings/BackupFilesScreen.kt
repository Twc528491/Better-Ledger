package io.github.twc528491.betterledger.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.backup.BackupCatalog
import io.github.twc528491.betterledger.data.backup.BackupConstants
import io.github.twc528491.betterledger.data.backup.BackupEntry
import io.github.twc528491.betterledger.data.backup.BackupFileKind
import io.github.twc528491.betterledger.data.backup.BackupListing
import io.github.twc528491.betterledger.data.backup.BackupStore
import io.github.twc528491.betterledger.ui.common.ActionSheet
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.LedgerConfirmDialog
import io.github.twc528491.betterledger.ui.common.LedgerGroupLabel
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageHint
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.SheetAction
import io.github.twc528491.betterledger.ui.common.recentTimeText
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.util.UserFacingException
import io.github.twc528491.betterledger.util.userMessage
import kotlinx.coroutines.launch

/** 备份文件：保存位置里的备份，和存在应用内部的恢复前备份；点一个可以恢复、另存为或删除。 */
@Composable
fun BackupFilesScreen(container: AppContainer, navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = container.backupRepository
    val undo = rememberUndoRunner()
    var listing by remember { mutableStateOf<BackupListing?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Pair<BackupStore, BackupEntry>?>(null) }
    var deleting by remember { mutableStateOf<Pair<BackupStore, BackupEntry>?>(null) }
    var savingAs by remember { mutableStateOf<Pair<BackupStore, BackupEntry>?>(null) }
    var restoring by remember { mutableStateOf<RestoreRequest?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reloadKey) { listing = repository.listBackups() }

    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupConstants.MIME_JSON)) { uri ->
        val target = savingAs
        savingAs = null
        if (uri != null && target != null) scope.launch {
            repository.copyBackupTo(target.first, target.second, uri)
                .onSuccess { undo.show(context.getString(R.string.set_backup_saved_as)) }
                .onFailure { problem = context.getString(R.string.set_backup_save_as_failed, it.userMessage(context)) }
        }
    }

    LedgerSubPage(
        title = stringResource(R.string.set_backup_files),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = listing != null,
    ) {
        val current = listing ?: return@LedgerSubPage
        val error = current.listError
        when {
            error != null -> item(key = "error") { EmptyState(LedgerIcons.Info, stringResource(R.string.set_backup_list_error), error) }
            current.entries.isEmpty() -> item(key = "empty") {
                EmptyState(LedgerIcons.Backup, stringResource(R.string.set_backup_empty), stringResource(R.string.set_backup_empty_hint))
            }
            else -> {
                if (current.internalEntries.isNotEmpty()) item(key = "files") { LedgerGroupLabel(stringResource(R.string.set_backup_files)) }
                items(current.entries, key = { it.location }) { entry -> BackupEntryRow(entry) { selected = current.location.store to entry } }
            }
        }
        if (current.internalEntries.isNotEmpty()) {
            item(key = "internal") {
                GroupDivider()
                LedgerGroupLabel(stringResource(R.string.set_backup_internal))
            }
            items(current.internalEntries, key = { it.location }) { entry -> BackupEntryRow(entry) { selected = current.internalStore to entry } }
        }
        if (current.entries.isNotEmpty() || current.internalEntries.isNotEmpty()) {
            item(key = "hint") { PageHint(stringResource(R.string.set_backup_list_footnote)) }
        }
    }

    selected?.let { target ->
        val (_, entry) = target
        ActionSheet(
            title = backupTimeLabel(BackupCatalog.backupTimeMs(entry)),
            subtitle = entry.name,
            actions = listOf(
                SheetAction(LedgerIcons.Restore, stringResource(R.string.action_restore)) {
                    restoring = RestoreRequest(Uri.parse(entry.location), entry.name)
                },
                SheetAction(LedgerIcons.Download, stringResource(R.string.set_backup_save_as), chevron = true) {
                    savingAs = target
                    saveAs.launch(entry.name)
                },
                SheetAction(LedgerIcons.Trash, stringResource(R.string.action_delete), danger = true) { deleting = target },
            ),
            onDismiss = { selected = null },
        )
    }
    deleting?.let { (store, entry) ->
        DeleteDialog(
            title = stringResource(R.string.set_backup_delete_title),
            text = stringResource(R.string.set_backup_delete_message, entry.name),
            onDismiss = { deleting = null },
            delete = {
                if (store.delete(entry)) Result.success(Unit)
                else Result.failure<Unit>(UserFacingException(R.string.set_backup_delete_failed))
            },
            onDeleted = {
                deleting = null
                reloadKey++
            },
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

@Composable
private fun backupTimeLabel(epochMs: Long): String =
    if (epochMs <= 0L) stringResource(R.string.set_backup_time_unknown) else recentTimeText(epochMs)

@Composable
private fun BackupEntryRow(entry: BackupEntry, onClick: () -> Unit) = PageRow(
    title = backupTimeLabel(BackupCatalog.backupTimeMs(entry)),
    subtitle = stringResource(
        R.string.set_backup_entry_subtitle,
        stringResource(
            when (entry.kind) {
                BackupFileKind.BACKUP -> R.string.set_backup_kind_backup
                BackupFileKind.PRE_RESTORE -> R.string.set_backup_kind_pre_restore
                BackupFileKind.OTHER -> R.string.set_backup_kind_other
            },
        ),
        if (entry.sizeBytes < 0) stringResource(R.string.set_backup_size_unknown) else BackupCatalog.formatSize(entry.sizeBytes),
    ),
    icon = if (entry.kind == BackupFileKind.PRE_RESTORE) LedgerIcons.Clock else LedgerIcons.Document,
    onClick = onClick,
)
