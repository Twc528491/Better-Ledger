package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.RecurringChargeDraft
import io.github.twc528491.betterledger.data.storedMessageText
import io.github.twc528491.betterledger.domain.calc.CategoryTree
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.domain.model.RecurrenceFrequency
import io.github.twc528491.betterledger.domain.model.RecurringCharge
import io.github.twc528491.betterledger.ui.common.AccountBadge
import io.github.twc528491.betterledger.ui.common.AmountDraft
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.EditSheet
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.FieldError
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.InlineTextButton
import io.github.twc528491.betterledger.ui.common.LedgerGroupLabel
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageHint
import io.github.twc528491.betterledger.ui.common.SegmentedControl
import io.github.twc528491.betterledger.ui.common.SheetAmountField
import io.github.twc528491.betterledger.ui.common.SheetFieldDivider
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.SheetLabel
import io.github.twc528491.betterledger.ui.common.SheetPickerRow
import io.github.twc528491.betterledger.ui.common.SheetSwitchRow
import io.github.twc528491.betterledger.ui.common.SheetTextField
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.dateTimeText
import io.github.twc528491.betterledger.ui.common.isLargeFont
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.ui.transaction.DateWheelSheet
import io.github.twc528491.betterledger.ui.transaction.EntryPickerOption
import io.github.twc528491.betterledger.ui.transaction.EntryPickerSheet
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.UserFacingException
import io.github.twc528491.betterledger.util.userMessage
import io.github.twc528491.betterledger.viewmodel.RecurringChargesViewModel
import io.github.twc528491.betterledger.worker.RecurringChargeScheduler
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

/** 定时扣款：进行中和已暂停两组；点一行编辑，生成失败的原因和“重新检查”直接写在行内。 */
@Composable
fun RecurringChargesScreen(container: AppContainer, navController: NavHostController) {
    val vm: RecurringChargesViewModel = viewModel {
        RecurringChargesViewModel(
            container.ledgerRepository,
            container.accountRepository,
            container.categoryRepository,
            container.recurringChargeRepository,
        )
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val repository = container.recurringChargeRepository
    val context = LocalContext.current
    val undo = rememberUndoRunner()
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    val catchUp = { RecurringChargeScheduler.enqueueCatchUp(context.applicationContext) }
    val (paused, active) = state.charges.partition { it.isPaused }

    LedgerSubPage(
        title = stringResource(R.string.set_recurring_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = state.ledger != null,
        actions = { PageAction(LedgerIcons.Add, stringResource(R.string.set_recurring_new)) { creating = true } },
    ) {
        if (state.charges.isEmpty()) {
            item(key = "empty") {
                EmptyState(LedgerIcons.Repeat, stringResource(R.string.set_recurring_empty), stringResource(R.string.set_recurring_info))
            }
        }
        val row: @Composable (RecurringCharge) -> Unit = { charge ->
            RecurringRow(
                charge = charge,
                account = state.accounts.firstOrNull { it.id == charge.accountId },
                category = state.expenseCategories.firstOrNull { it.id == charge.categoryId },
                onClick = { editingId = charge.id },
                onRetry = {
                    scope.launch {
                        repository.retry(charge.id).onSuccess { catchUp() }
                            .onFailure { undo.show(it.userMessage(context, R.string.set_save_failed)) }
                    }
                },
            )
        }
        if (active.isNotEmpty()) {
            item(key = "active") { LedgerGroupLabel(stringResource(R.string.set_recurring_group_active)) }
            items(active, key = { it.id }) { row(it) }
        }
        if (paused.isNotEmpty()) {
            item(key = "paused") {
                if (active.isNotEmpty()) GroupDivider()
                LedgerGroupLabel(stringResource(R.string.set_recurring_group_paused))
            }
            items(paused, key = { it.id }) { row(it) }
        }
        if (state.charges.isNotEmpty()) {
            item(key = "hint") {
                GroupDivider()
                PageHint(stringResource(R.string.set_recurring_info), Modifier.padding(top = 4.dp))
            }
        }
    }

    val editing = editingId?.let { id -> state.charges.firstOrNull { it.id == id } }
    state.ledger?.takeIf { creating || editing != null }?.let { ledger ->
        key(editingId) {
            RecurringSheet(
                charge = editing,
                ledger = ledger,
                accounts = state.accounts,
                categories = state.expenseCategories,
                save = { draft -> repository.save(editing?.id, draft).onSuccess { catchUp() } },
                setPaused = { value ->
                    repository.setPaused(editing!!.id, value).onSuccess { if (!value) catchUp() }
                },
                delete = { repository.delete(editing!!.id) },
                onDismiss = {
                    creating = false
                    editingId = null
                },
            )
        }
    }
}

@Composable
private fun RecurringRow(charge: RecurringCharge, account: Account?, category: Category?, onClick: () -> Unit, onRetry: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accountName = account?.let { if (it.isArchived) stringResource(R.string.name_archived, it.name) else it.name }
        ?: stringResource(R.string.set_recurring_account_unavailable)
    val next = if (charge.isPaused || charge.lastError != null) null else {
        stringResource(R.string.set_recurring_next, dateTimeText(Instant.ofEpochMilli(charge.nextDueAt).atZone(charge.zoneId), withTime = false))
    }
    // 要写出时区时放不进右侧，换到名称下面。
    val nextBelow = charge.zoneId != ZoneId.systemDefault()
    val figures: @Composable (Alignment.Horizontal) -> Unit = { align ->
        Column(horizontalAlignment = align) {
            Text(
                amountText(charge.amount),
                style = LedgerNumerals.of(MaterialTheme.typography.bodyLarge),
                fontWeight = if (charge.isPaused) FontWeight.Normal else FontWeight.SemiBold,
                color = if (charge.isPaused) muted else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (next != null && !nextBelow) Text(next, style = LedgerNumerals.of(MaterialTheme.typography.bodySmall), color = muted)
        }
    }
    val large = isLargeFont()
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = PageMargin, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.alpha(if (charge.isPaused) 0.5f else 1f)) {
                CategoryBadge(
                    category?.name.orEmpty(), CategoryType.EXPENSE, visualKey = category?.id ?: charge.categoryId, iconKey = category?.iconKey,
                )
            }
            Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) {
                Text(
                    charge.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (charge.isPaused) muted else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.set_recurring_summary, scheduleText(charge.frequency, charge.startDate), accountName),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
                if (next != null && nextBelow) Text(next, style = LedgerNumerals.of(MaterialTheme.typography.bodySmall), color = muted)
                if (large) figures(Alignment.Start)
            }
            if (!large) figures(Alignment.End)
        }
        charge.lastError?.takeIf { !charge.isPaused }?.let { reason ->
            Row(Modifier.padding(start = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.set_recurring_generate_failed, storedMessageText(reason)),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Box(Modifier.offset(x = 8.dp)) { InlineTextButton(stringResource(R.string.set_recurring_retry), charge.name, onClick = onRetry) }
            }
        }
    }
}

/** “每月 15 日”“每年 3月1日”“每周三”。 */
@Composable
private fun scheduleText(frequency: RecurrenceFrequency, start: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (frequency) {
        RecurrenceFrequency.DAILY -> stringResource(R.string.set_freq_daily)
        RecurrenceFrequency.WEEKLY -> stringResource(R.string.set_schedule_weekly, DateLabels.weekday(start.dayOfWeek, locale))
        RecurrenceFrequency.MONTHLY -> stringResource(R.string.set_schedule_monthly, start.dayOfMonth)
        RecurrenceFrequency.YEARLY -> stringResource(R.string.set_schedule_yearly, DateLabels.monthDay(start, locale))
    }
}

@Composable
private fun frequencyLabel(frequency: RecurrenceFrequency): String = stringResource(
    when (frequency) {
        RecurrenceFrequency.DAILY -> R.string.set_freq_daily
        RecurrenceFrequency.WEEKLY -> R.string.set_freq_weekly
        RecurrenceFrequency.MONTHLY -> R.string.set_freq_monthly
        RecurrenceFrequency.YEARLY -> R.string.set_freq_yearly
    },
)

private enum class RecurringField { AMOUNT, NAME, CATEGORY, ACCOUNT, START }

/** 保存被拒绝时，原因写在哪个字段下面。 */
private fun fieldOf(error: Throwable): RecurringField = when ((error as? UserFacingException)?.messageRes) {
    R.string.err_amount_positive -> RecurringField.AMOUNT
    R.string.err_account_not_found, R.string.err_account_archived_unusable, R.string.err_account_currency_mismatch -> RecurringField.ACCOUNT
    R.string.err_expense_category_not_found, R.string.err_category_not_in_ledger, R.string.err_select_expense_category,
    R.string.err_category_archived_unusable,
    -> RecurringField.CATEGORY
    R.string.err_select_valid_time -> RecurringField.START
    else -> RecurringField.NAME
}

@Composable
private fun RecurringSheet(
    charge: RecurringCharge?,
    ledger: Ledger,
    accounts: List<Account>,
    categories: List<Category>,
    save: suspend (RecurringChargeDraft) -> Result<*>,
    setPaused: suspend (Boolean) -> Result<Unit>,
    delete: suspend () -> Result<Unit>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheet = rememberEditSheetState()
    // 页面数据之后的变化（暂停、下次日期）不改动正在编辑的内容。
    val original = remember { charge }
    val zone = original?.zoneId ?: ZoneId.systemDefault()
    val firstStart = remember {
        original?.let { it.startDate.atTime(it.minuteOfDay / 60, it.minuteOfDay % 60).atZone(zone) }
            ?: ZonedDateTime.now(zone).truncatedTo(ChronoUnit.MINUTES)
    }
    val usableAccounts = accounts.filter { !it.isArchived || it.id == original?.accountId }
    val tree = CategoryTree.build(categories, CategoryType.EXPENSE, setOfNotNull(original?.categoryId))
    val firstAccount = remember { original?.accountId ?: usableAccounts.firstOrNull()?.id }
    val firstCategory = remember { original?.categoryId }
    val firstAmount = remember { AmountDraft.of(original?.amount) }
    var amount by remember { mutableStateOf(firstAmount) }
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    var frequency by remember { mutableStateOf(original?.frequency ?: RecurrenceFrequency.MONTHLY) }
    var accountId by remember { mutableStateOf(firstAccount) }
    var categoryId by remember { mutableStateOf(firstCategory) }
    var start by remember { mutableStateOf(firstStart) }
    var error by remember { mutableStateOf<Pair<RecurringField, String>?>(null) }
    var pauseError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<RecurringField?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val minor = AmountDraft.minorOf(amount)
    val errorAt = { field: RecurringField -> error?.takeIf { it.first == field }?.second }
    val account = usableAccounts.firstOrNull { it.id == accountId }
    val category = categories.firstOrNull { it.id == categoryId }

    EditSheet(
        title = stringResource(if (original == null) R.string.set_recurring_new else R.string.set_recurring_edit_title),
        dirty = amount != firstAmount || name.trim() != original?.name.orEmpty() || accountId != firstAccount || categoryId != firstCategory ||
            start != firstStart || frequency != (original?.frequency ?: RecurrenceFrequency.MONTHLY),
        busy = busy,
        canSave = name.isNotBlank() && minor != null && minor > 0,
        saveLabel = stringResource(if (original == null) R.string.action_create else R.string.action_save),
        state = sheet,
        onDismiss = onDismiss,
        action = original?.let { SheetHeaderAction(stringResource(R.string.action_delete), danger = true) { confirmDelete = true } },
        onSave = {
            val account = accountId
            val category = categoryId
            when {
                category == null -> error = RecurringField.CATEGORY to context.getString(R.string.set_recurring_error_category)
                account == null -> error = RecurringField.ACCOUNT to context.getString(R.string.set_recurring_error_account)
                minor != null -> {
                    busy = true
                    error = null
                    scope.launch {
                        save(
                            RecurringChargeDraft(
                                ledgerId = original?.ledgerId ?: ledger.id,
                                name = name,
                                amount = minor,
                                accountId = account,
                                categoryId = category,
                                frequency = frequency,
                                startDate = start.toLocalDate(),
                                minuteOfDay = start.hour * 60 + start.minute,
                                zoneId = zone,
                            ),
                        ).onSuccess { sheet.close() }.onFailure {
                            error = fieldOf(it) to it.userMessage(context, R.string.set_save_failed)
                            busy = false
                        }
                    }
                }
            }
        },
    ) {
        SheetAmountField(
            label = stringResource(R.string.field_amount),
            value = amount,
            onValueChange = {
                amount = it
                error = null
            },
            currency = original?.currency ?: ledger.baseCurrency,
            error = errorAt(RecurringField.AMOUNT),
            autoFocus = original == null,
            enabled = !busy,
        )
        SheetTextField(
            label = stringResource(R.string.field_name),
            value = name,
            onValueChange = {
                name = it
                error = null
            },
            error = errorAt(RecurringField.NAME),
            enabled = !busy,
        )
        SheetLabel(stringResource(R.string.set_recurring_repeat))
        val frequencies = RecurrenceFrequency.entries
        SegmentedControl(frequencies.map { frequencyLabel(it) }, frequencies.indexOf(frequency), Modifier.padding(bottom = 6.dp), visualHeight = 40.dp) {
            frequency = frequencies[it]
        }
        SheetPickerRow(
            label = stringResource(R.string.field_category),
            value = category?.let { if (it.isArchived) stringResource(R.string.name_deleted, it.name) else it.name }
                ?: stringResource(R.string.set_please_choose),
            valueColor = if (category == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
            leading = category?.let { { CategoryBadge(it.name, it.type, sizeDp = 26, visualKey = it.id, iconKey = it.iconKey) } },
            error = errorAt(RecurringField.CATEGORY),
            onClick = { picking = RecurringField.CATEGORY },
        )
        SheetFieldDivider()
        SheetPickerRow(
            label = stringResource(R.string.field_account),
            value = account?.let { if (it.isArchived) stringResource(R.string.name_archived, it.name) else it.name }
                ?: stringResource(R.string.set_please_choose),
            valueColor = if (account == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
            error = errorAt(RecurringField.ACCOUNT),
            onClick = { picking = RecurringField.ACCOUNT },
        )
        SheetFieldDivider()
        SheetPickerRow(
            label = stringResource(R.string.set_recurring_start),
            value = dateTimeText(start),
            error = errorAt(RecurringField.START),
            onClick = { picking = RecurringField.START },
        )
        if (original == null && start < ZonedDateTime.now(zone).truncatedTo(ChronoUnit.MINUTES)) {
            Text(
                stringResource(R.string.set_recurring_backfill_note),
                Modifier.padding(bottom = 6.dp),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (charge != null) {
            SheetFieldDivider()
            SheetSwitchRow(stringResource(R.string.set_recurring_pause), charge.isPaused, enabled = !busy) { value ->
                pauseError = null
                scope.launch { setPaused(value).onFailure { pauseError = it.userMessage(context, R.string.set_save_failed) } }
            }
            FieldError(pauseError)
        }
    }

    when (picking) {
        RecurringField.CATEGORY -> EntryPickerSheet(
            title = stringResource(R.string.field_category),
            options = tree.flatMap { node -> listOf(node.root) + node.children }.map { option ->
                EntryPickerOption(
                    id = option.id,
                    title = if (option.isArchived) stringResource(R.string.name_deleted, option.name) else option.name,
                    detail = tree.firstOrNull { it.root.id == option.parentId }?.root?.name,
                    selected = option.id == categoryId,
                    leading = { CategoryBadge(option.name, option.type, visualKey = option.id, iconKey = option.iconKey) },
                )
            },
            onPick = {
                categoryId = it
                error = null
                picking = null
            },
            onDismiss = { picking = null },
        )
        RecurringField.ACCOUNT -> EntryPickerSheet(
            title = stringResource(R.string.field_account),
            options = usableAccounts.map { option ->
                EntryPickerOption(
                    id = option.id,
                    title = if (option.isArchived) stringResource(R.string.name_archived, option.name) else option.name,
                    selected = option.id == accountId,
                    leading = { AccountBadge(option.type) },
                )
            },
            onPick = {
                accountId = it
                error = null
                picking = null
            },
            onDismiss = { picking = null },
        )
        RecurringField.START -> DateWheelSheet(
            initialTime = start.toInstant().toEpochMilli(),
            zone = zone,
            withTime = true,
            onConfirm = {
                start = Instant.ofEpochMilli(it).atZone(zone)
                error = null
                picking = null
            },
            onDismiss = { picking = null },
        )
        else -> Unit
    }
    if (confirmDelete && original != null) {
        DeleteDialog(
            title = stringResource(R.string.set_recurring_delete_title, original.name),
            text = stringResource(R.string.set_recurring_delete_message),
            onDismiss = { confirmDelete = false },
            delete = delete,
            onDeleted = {
                confirmDelete = false
                sheet.close()
            },
        )
    }
}
