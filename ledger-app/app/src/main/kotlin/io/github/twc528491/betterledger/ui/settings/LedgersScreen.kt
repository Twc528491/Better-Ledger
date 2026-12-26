package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.local.dao.LedgerPurgeCounts
import io.github.twc528491.betterledger.data.repository.runRepo
import io.github.twc528491.betterledger.domain.calc.PurgeRules
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.RemovedRow
import io.github.twc528491.betterledger.ui.common.RowIcon
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.SheetTextAction
import io.github.twc528491.betterledger.ui.common.SheetTextField
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.removedGroup
import kotlinx.coroutines.launch

/** 账本：点开改名、切换、归档；已归档的收在页尾。当前账本以 [LedgerRepository.currentLedger] 给出的 ID 为准。 */
@Composable
fun LedgersScreen(container: AppContainer, navController: NavHostController) {
    val repository = container.ledgerRepository
    val current by repository.currentLedger.collectAsStateWithLifecycle(initialValue = null)
    val ledgers by repository.ledgers.collectAsStateWithLifecycle(initialValue = null)
    val undo = rememberUndoRunner()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Ledger?>(null) }
    var purging by remember { mutableStateOf<Ledger?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    // 旧版本可能把已归档的账本存成了当前账本。
    LaunchedEffect(Unit) { repository.fallbackCurrentLedgerIfInvalid() }

    LedgerSubPage(
        title = stringResource(R.string.set_ledgers_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = ledgers != null && current != null,
        actions = { PageAction(LedgerIcons.Add, stringResource(R.string.set_ledger_new_title)) { creating = true } },
    ) {
        val active = ledgers.orEmpty().filterNot { it.isArchived }
        val archived = ledgers.orEmpty().filter { it.isArchived }
        items(active, key = { it.id }) { ledger ->
            PageRow(
                title = ledger.name,
                icon = LedgerIcons.Book,
                minHeight = 54.dp,
                trailing = if (ledger.id != current?.id) null else {
                    {
                        Text(
                            stringResource(R.string.set_ledger_is_current),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                onClickLabel = stringResource(R.string.action_edit),
                onClick = { editing = ledger },
            )
        }
        removedGroup(
            titleRes = R.string.group_archived,
            items = archived,
            expanded = showArchived,
            onToggle = { showArchived = !showArchived },
            key = { it.id },
        ) { ledger ->
            RemovedRow(
                name = ledger.name,
                leading = { RowIcon(LedgerIcons.Book) },
                onRestore = {
                    undo.run(
                        action = { repository.setLedgerArchived(ledger.id, false) },
                        undo = { repository.setLedgerArchived(ledger.id, true) },
                        message = { context.getString(R.string.undo_restored, ledger.name) },
                        failed = R.string.restore_failed,
                    )
                },
                onPurge = { purging = ledger },
            )
        }
    }

    if (creating) {
        NameSheet(
            title = stringResource(R.string.set_ledger_new_title),
            initial = null,
            onDismiss = { creating = false },
            save = { name -> runRepo { repository.setCurrentLedger(repository.createLedger(name).id) } },
        )
    }
    editing?.let { ledger ->
        val sheet = rememberEditSheetState(ledger.id)
        var actionError by remember(ledger.id) { mutableStateOf<String?>(null) }
        val isCurrent = ledger.id == current?.id
        NameSheet(
            title = stringResource(R.string.set_ledger_edit),
            initial = ledger.name,
            onDismiss = { editing = null },
            save = { repository.renameLedger(ledger.id, it) },
            state = sheet,
            actionError = actionError,
            action = if (isCurrent) null else SheetHeaderAction(stringResource(R.string.action_archive), danger = false) {
                undo.run(
                    action = { repository.setLedgerArchived(ledger.id, true) },
                    undo = { repository.setLedgerArchived(ledger.id, false) },
                    message = { context.getString(R.string.undo_archived, ledger.name) },
                    failed = R.string.archive_failed,
                    onDone = sheet::close,
                    onFailed = { actionError = it },
                )
            },
        ) {
            if (!isCurrent) {
                SheetTextAction(stringResource(R.string.set_ledger_switch)) {
                    sheet.leave {
                        scope.launch {
                            repository.setCurrentLedger(ledger.id)
                            sheet.close()
                        }
                    }
                }
            }
        }
    }
    purging?.let { ledger -> LedgerPurgeDialog(container, ledger, onDismiss = { purging = null }) }
}

/** 彻底删除已归档账本：列出数据量，并要求输入账本名称确认。 */
@Composable
private fun LedgerPurgeDialog(
    container: AppContainer,
    ledger: Ledger,
    onDismiss: () -> Unit,
) {
    var counts by remember(ledger.id) { mutableStateOf<LedgerPurgeCounts?>(null) }
    var typedName by remember(ledger.id) { mutableStateOf("") }
    LaunchedEffect(ledger.id) { counts = container.purgeRepository.ledgerCounts(ledger.id) }
    val c = counts
    PurgeDialog(
        container = container,
        name = ledger.name,
        impact = if (c == null) {
            null
        } else {
            val parts = listOf(
                pluralStringResource(R.plurals.set_count_transactions_incl_bin, c.transactions, c.transactions),
                pluralStringResource(R.plurals.set_count_categories, c.categories, c.categories),
                pluralStringResource(R.plurals.set_count_merchants, c.merchants, c.merchants),
                pluralStringResource(R.plurals.set_count_tags, c.tags, c.tags),
                pluralStringResource(R.plurals.set_count_budgets, c.budgets, c.budgets),
                pluralStringResource(R.plurals.set_count_recurring, c.recurringCharges, c.recurringCharges),
            )
            val summary = stringResource(
                R.string.set_ledger_purge_impact,
                parts.joinToString(stringResource(R.string.set_list_separator)),
            )
            // 账户全局共享，不随账本删除；说明哪些账户的余额会因此变化。
            val accountsNote = if (c.affectedAccounts > 0) {
                pluralStringResource(R.plurals.set_ledger_purge_accounts_affected, c.affectedAccounts, c.affectedAccounts)
            } else {
                stringResource(R.string.set_ledger_purge_accounts_kept)
            }
            "$summary\n$accountsNote"
        },
        confirmEnabled = PurgeRules.ledgerNameConfirmed(typedName, ledger.name),
        onDismiss = onDismiss,
        purge = {
            container.purgeRepository.purgeLedger(ledger.id)
                .onSuccess { container.ledgerRepository.fallbackCurrentLedgerIfInvalid() }
        },
    ) {
        SheetTextField(
            label = stringResource(R.string.set_ledger_purge_confirm_label, ledger.name),
            value = typedName,
            onValueChange = { typedName = it },
        )
    }
}
