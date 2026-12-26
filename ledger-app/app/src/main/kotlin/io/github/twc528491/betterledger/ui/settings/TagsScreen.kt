package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.domain.model.Tag
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.RemovedRow
import io.github.twc528491.betterledger.ui.common.RowIcon
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.removedGroup
import io.github.twc528491.betterledger.util.UserFacingException
import kotlinx.coroutines.flow.emptyFlow

/** 标签：点开改名、删除；已删除的收在页尾。 */
@Composable
fun TagsScreen(container: AppContainer, navController: NavHostController) {
    val repository = container.tagRepository
    val ledger by container.ledgerRepository.currentLedger.collectAsStateWithLifecycle(initialValue = null)
    val ledgerId = ledger?.id
    val tags by remember(ledgerId) { ledgerId?.let(repository::observeByLedger) ?: emptyFlow<List<Tag>>() }
        .collectAsStateWithLifecycle(initialValue = null)
    val undo = rememberUndoRunner()
    val context = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Tag?>(null) }
    var purging by remember { mutableStateOf<Tag?>(null) }
    var showDeleted by rememberSaveable { mutableStateOf(false) }

    LedgerSubPage(
        title = stringResource(R.string.set_tags_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = tags != null,
        actions = { PageAction(LedgerIcons.Add, stringResource(R.string.set_tag_new)) { creating = true } },
    ) {
        val active = tags.orEmpty().filterNot { it.isArchived }
        val deleted = tags.orEmpty().filter { it.isArchived }
        if (active.isEmpty()) {
            item(key = "empty") {
                EmptyState(LedgerIcons.Tag, stringResource(R.string.set_tag_empty), stringResource(R.string.set_tag_empty_hint))
            }
        }
        items(active, key = { it.id }) { tag ->
            PageRow(
                title = tag.name, icon = LedgerIcons.Tag, minHeight = 54.dp,
                onClickLabel = stringResource(R.string.action_edit), onClick = { editing = tag },
            )
        }
        removedGroup(
            titleRes = R.string.group_deleted,
            items = deleted,
            expanded = showDeleted,
            onToggle = { showDeleted = !showDeleted },
            key = { it.id },
        ) { tag ->
            RemovedRow(
                name = tag.name,
                leading = { RowIcon(LedgerIcons.Tag) },
                onRestore = {
                    undo.run(
                        action = { repository.setArchived(tag.id, false) },
                        undo = { repository.setArchived(tag.id, true) },
                        message = { context.getString(R.string.undo_restored, tag.name) },
                        failed = R.string.restore_failed,
                    )
                },
                onPurge = { purging = tag },
            )
        }
    }

    if (creating) {
        NameSheet(
            title = stringResource(R.string.set_tag_new),
            initial = null,
            onDismiss = { creating = false },
            save = { name -> ledgerId?.let { repository.addTag(it, name) } ?: ledgerUnavailable<Unit>() },
        )
    }
    editing?.let { tag ->
        val sheet = rememberEditSheetState(tag.id)
        var actionError by remember(tag.id) { mutableStateOf<String?>(null) }
        NameSheet(
            title = stringResource(R.string.set_tag_edit),
            initial = tag.name,
            onDismiss = { editing = null },
            save = { repository.rename(tag.id, it) },
            state = sheet,
            actionError = actionError,
            action = SheetHeaderAction(stringResource(R.string.action_delete), danger = true) {
                undo.run(
                    action = { repository.setArchived(tag.id, true) },
                    undo = { repository.setArchived(tag.id, false) },
                    message = { context.getString(R.string.undo_deleted, tag.name) },
                    failed = R.string.set_delete_failed,
                    onDone = sheet::close,
                    onFailed = { actionError = it },
                )
            },
        )
    }
    purging?.let { tag ->
        var usage by remember(tag.id) { mutableStateOf<Int?>(null) }
        LaunchedEffect(tag.id) { usage = container.purgeRepository.tagUsage(tag.id) }
        PurgeDialog(
            container = container,
            name = tag.name,
            impact = usage?.let { pluralStringResource(R.plurals.set_tag_purge_impact, it, it) },
            onDismiss = { purging = null },
            purge = { container.purgeRepository.purgeTag(tag.id) },
        )
    }
}

internal fun <T> ledgerUnavailable(): Result<T> = Result.failure(UserFacingException(R.string.set_ledger_unavailable))
