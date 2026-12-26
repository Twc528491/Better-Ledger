package io.github.twc528491.betterledger.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.AccountMergePlan
import io.github.twc528491.betterledger.data.repository.AccountPurgeImpact
import io.github.twc528491.betterledger.domain.calc.AccountRules
import io.github.twc528491.betterledger.domain.calc.InterestEstimate
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountWithBalance
import io.github.twc528491.betterledger.domain.model.BalanceCheckpoint
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.AccountBadge
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.DayExpenseText
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PairedButtons
import io.github.twc528491.betterledger.ui.common.SecondaryButton
import io.github.twc528491.betterledger.ui.common.SegmentedControl
import io.github.twc528491.betterledger.ui.common.TonalIconBadge
import io.github.twc528491.betterledger.ui.common.TransactionNames
import io.github.twc528491.betterledger.ui.common.TransactionRow
import io.github.twc528491.betterledger.ui.common.accountMoney
import io.github.twc528491.betterledger.ui.common.accountTypeLabel
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.dayLabel
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.signedMoney
import io.github.twc528491.betterledger.ui.settings.DeleteDialog
import io.github.twc528491.betterledger.ui.settings.IrreversibleActionDialog
import io.github.twc528491.betterledger.ui.settings.IrreversibleActionTexts
import io.github.twc528491.betterledger.ui.settings.PurgeDialog
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.ui.transaction.EntryPickerOption
import io.github.twc528491.betterledger.ui.transaction.EntryPickerSheet
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.userMessage
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 账户详情：余额与校准，下面是涉及这个账户的账单和校准记录，按天分组。编辑、归档、合并都在右上角的编辑面板里。 */
@Composable
fun AccountDetailScreen(container: AppContainer, navController: NavHostController, accountId: String) {
    val repository = container.accountRepository
    val context = LocalContext.current
    val undo = rememberUndoRunner()
    val accountWithBalance by remember(accountId) { repository.observeWithBalance(accountId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val account = accountWithBalance?.account
    val accounts by remember { repository.observeAll() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val bills by remember(accountId) { repository.observeAccountTransactions(accountId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val checkpoints by remember(accountId) { container.balanceCheckpointRepository.observeForAccount(accountId) }
        .collectAsStateWithLifecycle(initialValue = null)
    // 名称包含已删除、已归档的，旧账单仍显示原来的名称。
    val categories by remember { container.categoryRepository.observeAll() }.collectAsStateWithLifecycle(initialValue = null)
    val merchants by remember { container.merchantRepository.observeAll() }.collectAsStateWithLifecycle(initialValue = null)
    val ledgers by container.ledgerRepository.ledgers.collectAsStateWithLifecycle(initialValue = emptyList())
    val currentLedger by container.ledgerRepository.currentLedger.collectAsStateWithLifecycle(initialValue = null)

    var editing by remember { mutableStateOf(false) }
    var calibrating by remember { mutableStateOf(false) }
    var checkpointToDelete by remember { mutableStateOf<BalanceCheckpoint?>(null) }
    // 合并 / 彻底删除会删除当前账户：对话框用打开时的账户，避免账户先变为 null，对话框和它的协程提前退出。
    var merging by remember { mutableStateOf<Account?>(null) }
    var mergeRequest by remember { mutableStateOf<Pair<Account, String>?>(null) }
    var purging by remember { mutableStateOf<Account?>(null) }
    var onlyCurrentLedger by rememberSaveable { mutableStateOf(false) }

    val currentLedgerId = currentLedger?.id
    // 只有一个账本时没有可筛选的。
    val filterable = ledgers.size > 1
    val currentOnly = onlyCurrentLedger && filterable
    val names = remember(categories, merchants, accounts) {
        TransactionNames.of(categories.orEmpty(), merchants.orEmpty(), accounts)
    }
    val ledgerNames = remember(ledgers) { ledgers.associate { it.id to it.name } }
    // 校准属于账户而不是某个账本，只在“全部账本”下与账单按时间排在一起。
    val days = remember(bills, checkpoints, currentOnly, currentLedgerId) {
        AccountEntry.byDay(
            if (currentOnly) bills.orEmpty().filter { it.ledgerId == currentLedgerId }.map(AccountEntry::Bill)
            else AccountEntry.merge(bills.orEmpty(), checkpoints.orEmpty()),
        )
    }
    val today = LocalDate.now()

    LedgerSubPage(
        title = account?.name.orEmpty(),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = account != null && bills != null && checkpoints != null && categories != null && merchants != null,
        actions = { PageAction(LedgerIcons.Edit, stringResource(R.string.action_edit)) { editing = account != null } },
    ) {
        val target = accountWithBalance ?: return@LedgerSubPage
        val currency = target.account.currency
        item(key = "balance") {
            BalanceHeader(
                target,
                today,
                currentLedger?.baseCurrency,
                onCalibrate = { calibrating = true },
                onRestore = {
                    undo.run(
                        action = { repository.setArchived(accountId, false) },
                        undo = { repository.setArchived(accountId, true) },
                        message = { context.getString(R.string.undo_restored, target.account.name) },
                        failed = R.string.restore_failed,
                    )
                },
                onPurge = { purging = target.account },
            )
            GroupDivider(Modifier.padding(top = 8.dp))
        }
        if (filterable) item(key = "filter") {
            SegmentedControl(
                listOf(stringResource(R.string.account_filter_all_ledgers), stringResource(R.string.account_filter_current_ledger)),
                selected = if (currentOnly) 1 else 0,
                modifier = Modifier.padding(start = PageMargin, end = PageMargin, top = 10.dp),
                visualHeight = 40.dp,
            ) { onlyCurrentLedger = it == 1 }
        }
        if (days.isEmpty()) item(key = "empty") {
            val hidden = currentOnly && !bills.isNullOrEmpty()
            EmptyState(
                icon = LedgerIcons.Bills,
                title = stringResource(if (hidden) R.string.account_no_transactions_in_ledger else R.string.account_no_transactions),
                subtitle = stringResource(
                    if (hidden) R.string.account_no_transactions_in_ledger_hint else R.string.account_no_transactions_hint,
                ),
            )
        }
        days.forEach { day ->
            item(key = "day-${day.date}", contentType = "day") {
                Row(
                    Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 14.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        dayLabel(day.date, today),
                        Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DayExpenseText(day.expense) { accountMoney(it, currency, currentLedger?.baseCurrency) }
                }
            }
            items(day.entries, key = { it.key }, contentType = { it is AccountEntry.Checkpoint }) { entry ->
                when (entry) {
                    is AccountEntry.Checkpoint ->
                        CheckpointRow(entry.checkpoint, currency, currentLedger?.baseCurrency) { checkpointToDelete = entry.checkpoint }
                    is AccountEntry.Bill -> {
                        val tx = entry.transaction
                        // 转账带正负号：看得出是转入还是转出。
                        val signed = when {
                            tx.type == TransactionType.INCOME || (tx.type == TransactionType.TRANSFER && tx.accountId != accountId) -> tx.amount
                            else -> -tx.amount
                        }
                        TransactionRow(
                            tx = tx,
                            names = names,
                            onClick = { navController.navigate(Routes.add(tx.id)) },
                            // 点击可直接编辑（按账单所属账本加载分类等）。
                            showAccount = false,
                            detail = ledgerNames[tx.ledgerId].takeIf { tx.ledgerId != currentLedgerId },
                            amountText = accountMoney(signed, currency, currentLedger?.baseCurrency, explicitPlus = true),
                        )
                    }
                }
            }
        }
    }

    if (editing && account != null) {
        val sheet = rememberEditSheetState(accountId)
        AccountSheet(
            account = account,
            currency = account.currency,
            base = currentLedger?.baseCurrency,
            isCalibrated = accountWithBalance?.lastCheckpointTime != null,
            state = sheet,
            save = { form ->
                repository.updateAccount(
                    account, form.name, form.type, form.initialBalance, form.startTime ?: account.initialBalanceTime,
                    form.isInterestBearing, form.annualRateBps,
                )
            },
            onDismiss = { editing = false },
            onArchive = if (account.isArchived) null else { onFailed ->
                undo.run(
                    action = { repository.setArchived(accountId, true) },
                    undo = { repository.setArchived(accountId, false) },
                    message = { context.getString(R.string.undo_archived, account.name) },
                    failed = R.string.archive_failed,
                    onDone = sheet::close,
                    onFailed = onFailed,
                )
            },
            // 编辑面板留在下面，取消选择时回到它；合并成功后整页离开。
            onMerge = { merging = account },
        )
    }

    val calibrated = accountWithBalance
    if (calibrating && calibrated != null) {
        CalibrateBalanceSheet(
            container = container,
            target = calibrated,
            onAddBill = {
                calibrating = false
                navController.navigate(Routes.add(it))
            },
            onDismiss = { calibrating = false },
        )
    }

    checkpointToDelete?.let { checkpoint ->
        DeleteDialog(
            title = stringResource(R.string.account_checkpoint_delete),
            text = stringResource(R.string.account_checkpoint_delete_hint),
            onDismiss = { checkpointToDelete = null },
            delete = { container.balanceCheckpointRepository.delete(checkpoint.id) },
            onDeleted = { checkpointToDelete = null },
        )
    }

    merging?.let { source ->
        val candidates = remember(source, accounts) { AccountRules.mergeCandidates(source, accounts) }
        EntryPickerSheet(
            title = stringResource(R.string.account_merge),
            subtitle = stringResource(R.string.account_merge_pick_subtitle, source.name),
            hint = if (candidates.isEmpty()) stringResource(R.string.account_merge_no_candidates) else null,
            options = candidates.map { target ->
                EntryPickerOption(
                    id = target.id,
                    title = target.name,
                    detail = "${accountTypeLabel(target.type)} · ${target.currency}",
                    leading = { AccountBadge(target.type, sizeDp = 36) },
                )
            },
            onPick = { id ->
                merging = null
                mergeRequest = source to id
            },
            onDismiss = { merging = null },
        )
    }

    mergeRequest?.let { (source, targetId) ->
        AccountMergeDialog(
            container = container,
            source = source,
            targetId = targetId,
            onDismiss = { mergeRequest = null },
            onMerged = {
                mergeRequest = null
                // 编辑面板有自己的窗口，不会跟着页面一起淡出，先关掉。
                editing = false
                // 源账户已删除：返回并打开合并后的目标账户。
                navController.popBackStack()
                navController.navigate(Routes.accountDetail(targetId))
            },
        )
    }

    purging?.let { target ->
        AccountPurgeDialog(container, target, onDismiss = { purging = null }) {
            purging = null
            navController.popBackStack()
        }
    }
}

/** 当前余额、估算收益、上次校准、类型与初始余额；右侧“校准”。已归档的账户换成“恢复”和“彻底删除”。 */
@Composable
private fun BalanceHeader(
    target: AccountWithBalance,
    today: LocalDate,
    base: String?,
    onCalibrate: () -> Unit,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    val account = target.account
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = LedgerNumerals.of(MaterialTheme.typography.bodySmall).copy(fontSize = 13.sp)
    Column(Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 8.dp)) {
        Text(stringResource(R.string.account_current_balance), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            BigAmount(target.balance, account.currency, Modifier.weight(1f), fontSize = 44.sp)
            if (!account.isArchived) {
                SecondaryButton(
                    stringResource(R.string.account_calibrate_short), onCalibrate,
                    Modifier.padding(start = 12.dp),
                )
            }
        }
        target.accruedInterest(today)?.let { accrued ->
            Text(
                stringResource(
                    R.string.account_estimate,
                    accountMoney(target.balance + accrued, account.currency, base),
                    accountMoney(accrued, account.currency, base),
                ),
                style = small,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        target.lastCheckpointTime?.let { time ->
            Text(
                stringResource(
                    R.string.account_last_calibrated,
                    DateLabels.shortDate(TimeUtils.localDateOf(time), today, LocalConfiguration.current.locales[0]),
                ),
                style = small,
                color = muted,
            )
        }
        Text(
            stringResource(
                R.string.account_detail_summary,
                accountTypeLabel(account.type),
                accountMoney(account.initialBalance, account.currency, base),
            ),
            style = small,
            color = muted,
        )
        if (account.isArchived) {
            PairedButtons(
                Modifier.padding(top = 14.dp),
                secondary = { SecondaryButton(stringResource(R.string.action_purge), onPurge, Modifier.fillMaxWidth(), danger = true) },
                primary = { SecondaryButton(stringResource(R.string.action_restore), onRestore, Modifier.fillMaxWidth()) },
            )
        }
    }
}

/** 校准记录：行本身不可点，只有垃圾桶能删。 */
@Composable
private fun CheckpointRow(checkpoint: BalanceCheckpoint, currency: String, base: String?, onDelete: () -> Unit) {
    val title = stringResource(R.string.account_checkpoint, accountMoney(checkpoint.balance, currency, base))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = PageMargin, end = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TonalIconBadge(LedgerIcons.Check, fillColor(), MaterialTheme.colorScheme.onSurfaceVariant, null)
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (checkpoint.difference == 0L) stringResource(R.string.account_checkpoint_no_difference)
                else stringResource(
                    R.string.account_checkpoint_difference,
                    accountMoney(checkpoint.difference, currency, base, explicitPlus = true),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        PageAction(LedgerIcons.Trash, stringResource(R.string.action_on_target_cd, stringResource(R.string.action_delete), title), onClick = onDelete)
    }
}

@Composable
private fun AccountPurgeDialog(container: AppContainer, account: Account, onDismiss: () -> Unit, onPurged: () -> Unit) {
    var impact by remember(account.id) { mutableStateOf<AccountPurgeImpact?>(null) }
    LaunchedEffect(account.id) { impact = container.purgeRepository.accountImpact(account.id) }
    PurgeDialog(
        container = container,
        name = account.name,
        impact = impact?.let { i ->
            val notes = buildList {
                add(
                    stringResource(
                        R.string.account_purge_impact,
                        pluralStringResource(R.plurals.account_purge_tx_count, i.transactionCount, i.transactionCount, i.transferCount),
                        pluralStringResource(R.plurals.account_purge_recurring_count, i.recurringCount, i.recurringCount),
                    ),
                )
                if (i.ledgerCount > 1) add(pluralStringResource(R.plurals.account_purge_ledgers_note, i.ledgerCount, i.ledgerCount))
                if (i.transferCount > 0) add(stringResource(R.string.account_purge_transfer_note))
            }
            notes.reduce { joined, note -> stringResource(R.string.account_purge_impact_with_note, joined, note) }
        },
        onDismiss = onDismiss,
        onPurged = onPurged,
        purge = { container.purgeRepository.purgeAccount(account.id) },
    )
}

/**
 * 合并确认：先计算影响（账单 / 定时扣款数、将删除的互转笔数、合并后的初始余额与时间），
 * 再以不可撤销确认框执行，默认勾选“合并前先立即备份”。
 */
@Composable
private fun AccountMergeDialog(
    container: AppContainer,
    source: Account,
    targetId: String,
    onDismiss: () -> Unit,
    onMerged: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var plan by remember(source.id, targetId) { mutableStateOf<AccountMergePlan?>(null) }
    var planError by remember(source.id, targetId) { mutableStateOf<String?>(null) }
    LaunchedEffect(source.id, targetId) {
        runCatching { container.accountMergeRepository.plan(source.id, targetId) }
            .onSuccess { plan = it }
            .onFailure { planError = it.userMessage(context, R.string.account_merge_failed) }
    }
    val p = plan
    IrreversibleActionDialog(
        container = container,
        title = stringResource(R.string.account_merge_title),
        blockedReason = planError,
        impact = when {
            p == null -> null
            else -> stringResource(
                R.string.account_merge_impact,
                p.source.name,
                p.target.name,
                pluralStringResource(R.plurals.account_merge_tx_count, p.movedTransactions, p.movedTransactions),
                pluralStringResource(R.plurals.account_merge_recurring_count, p.recurringCharges, p.recurringCharges),
                signedMoney(p.mergedInitialBalance, p.target.currency),
                DateLabels.fullDate(TimeUtils.localDateOf(p.mergedInitialTime), locale),
            )
        },
        texts = IrreversibleActionTexts.MERGE_ACCOUNT,
        confirmEnabled = p != null,
        onDismiss = onDismiss,
        onDone = onMerged,
        action = { container.accountMergeRepository.merge(source.id, targetId).map { } },
        extra = {
            if (p != null) {
                val notes = buildList {
                    if (p.selfTransfers > 0) {
                        add(pluralStringResource(R.plurals.account_merge_self_transfers, p.selfTransfers, p.selfTransfers))
                    }
                    add(stringResource(R.string.account_merge_balance_note))
                    if (p.removedCheckpoints > 0) {
                        add(pluralStringResource(R.plurals.account_merge_checkpoints, p.removedCheckpoints, p.removedCheckpoints))
                    }
                }
                notes.forEach {
                    Text(
                        it, Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

/** 账户详情列表的一行：账单，或一次余额校准。 */
internal sealed interface AccountEntry {
    val time: Long
    val key: String

    data class Bill(val transaction: Transaction) : AccountEntry {
        override val time get() = transaction.transactionTime
        override val key get() = transaction.id
    }

    data class Checkpoint(val checkpoint: BalanceCheckpoint) : AccountEntry {
        override val time get() = checkpoint.time
        override val key get() = "checkpoint_" + checkpoint.id
    }

    companion object {
        /** 合并两个按时间倒序的列表；同一时刻的账单算在校准之前，因此排在校准下面。 */
        fun merge(bills: List<Transaction>, checkpoints: List<BalanceCheckpoint>): List<AccountEntry> =
            (checkpoints.map(::Checkpoint) + bills.map(::Bill)).sortedByDescending { it.time }

        /** 按天分组，从新到旧；每天的合计只计支出，写法与账单页相同。 */
        fun byDay(entries: List<AccountEntry>): List<AccountDay> =
            entries.groupBy { TimeUtils.localDateOf(it.time) }.map { (date, list) ->
                AccountDay(
                    date, list,
                    list.sumOf { (it as? Bill)?.transaction?.takeIf { tx -> tx.type == TransactionType.EXPENSE }?.amount ?: 0L },
                )
            }
    }
}

internal data class AccountDay(val date: LocalDate, val entries: List<AccountEntry>, val expense: Long)

/** 距上次校准的未入账收益估算；没有利率、没校准过或当天刚校准时为 null。只用于显示。 */
private fun AccountWithBalance.accruedInterest(today: LocalDate): Long? {
    val since = lastCheckpointTime ?: return null
    if (!account.isInterestBearing) return null
    val days = ChronoUnit.DAYS.between(TimeUtils.localDateOf(since), today)
    return InterestEstimate.accrued(balance, account.annualRateBps, days)
}
