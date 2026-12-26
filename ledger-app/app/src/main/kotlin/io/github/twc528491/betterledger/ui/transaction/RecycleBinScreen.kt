package io.github.twc528491.betterledger.ui.transaction

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.ui.common.ActionSheet
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.FieldError
import io.github.twc528491.betterledger.ui.common.LedgerConfirmDialog
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.MultiSelection
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageTextAction
import io.github.twc528491.betterledger.ui.common.SelectionTopBar
import io.github.twc528491.betterledger.ui.common.SheetAction
import io.github.twc528491.betterledger.ui.common.TransactionNames
import io.github.twc528491.betterledger.ui.common.TransactionRow
import io.github.twc528491.betterledger.ui.common.rememberHapticDelete
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticLongPress
import io.github.twc528491.betterledger.ui.common.rememberMultiSelection
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.transactionAmountText
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.userMessage
import java.time.LocalDate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 回收站里待确认的不可撤销操作。 */
private sealed interface PurgeRequest {
    val count: Int

    data class Selected(val ids: List<String>) : PurgeRequest {
        override val count get() = ids.size
    }

    data class All(val ledgerId: String, override val count: Int) : PurgeRequest
}

/** 回收站：行尾“恢复”点一下就恢复，可撤销；点行的其余部分打开操作面板；长按多选。 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
fun RecycleBinScreen(container: AppContainer, navController: NavHostController) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val undo = rememberUndoRunner()
    val hapticLight = rememberHapticLight()
    val hapticLongPress = rememberHapticLongPress()
    val repository = container.transactionRepository
    val ledger by container.ledgerRepository.currentLedger.collectAsStateWithLifecycle(initialValue = null)
    val bills by remember {
        container.ledgerRepository.currentLedger.map { it?.id }.distinctUntilChanged()
            .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.observeRecycleBin(id) }
    }.collectAsStateWithLifecycle(initialValue = null)
    val names by remember {
        combine(
            container.categoryRepository.observeAll(),
            container.merchantRepository.observeAll(),
            container.accountRepository.observeAll(),
        ) { categories, merchants, accounts -> TransactionNames.of(categories, merchants, accounts) }
    }.collectAsStateWithLifecycle(initialValue = null)

    var selection by rememberMultiSelection()
    var opened by remember { mutableStateOf<Transaction?>(null) }
    var purging by remember { mutableStateOf<PurgeRequest?>(null) }
    var restoring by remember { mutableStateOf(false) }
    val loaded = bills
    val shownNames = names
    val visibleIds = remember(loaded) { loaded.orEmpty().map { it.id } }
    // 还没读到列表时不清空旋转屏幕前的选择。
    LaunchedEffect(loaded) { if (loaded != null) selection = selection.retain(visibleIds) }
    BackHandler(enabled = selection.active) { selection = MultiSelection.None }

    fun restore(ids: List<String>) {
        if (restoring || ids.isEmpty()) return
        restoring = true
        undo.run(
            action = { repository.restoreAll(ids).also { restoring = false } },
            undo = { restored -> repository.softDeleteAll(restored) },
            message = { restored ->
                restored.size.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.tx_recycle_restored, it, it) }
            },
            failed = R.string.restore_failed,
            onDone = { selection = MultiSelection.None },
        )
    }

    LedgerSubPage(
        title = stringResource(R.string.tx_recycle_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = loaded != null && shownNames != null,
        actions = {
            val ledgerId = ledger?.id
            if (!loaded.isNullOrEmpty() && ledgerId != null) {
                PageTextAction(stringResource(R.string.tx_recycle_empty_action)) { purging = PurgeRequest.All(ledgerId, loaded.size) }
            }
        },
        topBar = if (!selection.active) null else {
            {
                SelectionTopBar(
                    count = selection.count,
                    allSelected = selection.allSelected(visibleIds),
                    onClose = { selection = MultiSelection.None },
                    onToggleAll = {
                        hapticLight()
                        selection = selection.toggleAll(visibleIds)
                    },
                ) {
                    val any = selection.count > 0
                    IconButton(onClick = { restore(selection.selectedIn(visibleIds)) }, enabled = any && !restoring) {
                        Icon(LedgerIcons.Restore, stringResource(R.string.tx_recycle_restore_selected), Modifier.size(22.dp))
                    }
                    IconButton(onClick = { purging = PurgeRequest.Selected(selection.selectedIn(visibleIds)) }, enabled = any) {
                        Icon(LedgerIcons.Trash, stringResource(R.string.tx_recycle_purge_selected), Modifier.size(22.dp))
                    }
                }
            }
        },
    ) {
        if (loaded.isNullOrEmpty() || shownNames == null) {
            item(key = "empty") { EmptyState(icon = LedgerIcons.Trash, title = stringResource(R.string.tx_recycle_empty_state)) }
            return@LedgerSubPage
        }
        items(loaded, key = { it.id }) { tx ->
            TransactionRow(
                tx = tx,
                names = shownNames,
                detail = DateLabels.shortDate(TimeUtils.localDateOf(tx.transactionTime), LocalDate.now(), locale),
                clickLabel = stringResource(R.string.action_more),
                selected = if (selection.active) tx.id in selection else null,
                onClick = {
                    hapticLight()
                    if (selection.active) selection = selection.toggle(tx.id) else opened = tx
                },
                onLongClickLabel = stringResource(R.string.tx_multi_select),
                onLongClick = {
                    if (selection.active) hapticLight() else hapticLongPress()
                    selection = selection.longPress(tx.id)
                },
                trailing = {
                    val title = shownNames.title(tx, stringResource(R.string.type_transfer))
                    PageAction(
                        LedgerIcons.Restore,
                        stringResource(R.string.action_on_target_cd, stringResource(R.string.action_restore), title),
                    ) { restore(listOf(tx.id)) }
                },
            )
        }
    }

    opened?.let { tx ->
        ActionSheet(
            title = shownNames?.title(tx, stringResource(R.string.type_transfer)).orEmpty(),
            subtitle = transactionAmountText(tx.type, tx.amount) + " · " +
                DateLabels.shortDate(TimeUtils.localDateOf(tx.transactionTime), LocalDate.now(), locale),
            onDismiss = { opened = null },
            actions = listOf(
                SheetAction(LedgerIcons.Restore, stringResource(R.string.action_restore)) { restore(listOf(tx.id)) },
                SheetAction(LedgerIcons.Trash, stringResource(R.string.action_purge), danger = true) {
                    purging = PurgeRequest.Selected(listOf(tx.id))
                },
            ),
        )
    }

    purging?.let { request ->
        val n = request.count
        val all = request is PurgeRequest.All
        var error by remember(request) { mutableStateOf<String?>(null) }
        var working by remember(request) { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val hapticDelete = rememberHapticDelete()
        LedgerConfirmDialog(
            title = if (all) stringResource(R.string.tx_recycle_empty_title) else pluralStringResource(R.plurals.tx_recycle_purge_title, n, n),
            text = if (all) pluralStringResource(R.plurals.tx_recycle_empty_message, n, n) else stringResource(R.string.tx_recycle_purge_message),
            confirmLabel = stringResource(if (all) R.string.tx_recycle_empty_action else R.string.action_purge),
            working = working,
            onDismiss = { purging = null },
            onConfirm = {
                hapticDelete()
                working = true
                error = null
                scope.launch {
                    when (request) {
                        is PurgeRequest.Selected -> repository.purgeAll(request.ids)
                        is PurgeRequest.All -> repository.emptyRecycleBin(request.ledgerId)
                    }.onSuccess { purged ->
                        purging = null
                        selection = MultiSelection.None
                        undo.show(
                            context.resources.getQuantityString(
                                if (all) R.plurals.tx_recycle_emptied else R.plurals.tx_recycle_purged, purged, purged,
                            ),
                        )
                    }.onFailure {
                        error = it.userMessage(context, if (all) R.string.tx_recycle_empty_failed else R.string.tx_delete_failed)
                        working = false
                    }
                }
            },
        ) { FieldError(error) }
    }
}
