package io.github.twc528491.betterledger.ui.account

import io.github.twc528491.betterledger.ui.common.LedgerButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.CalibrationRequest
import io.github.twc528491.betterledger.data.repository.InterestDestination
import io.github.twc528491.betterledger.data.repository.InterestTarget
import io.github.twc528491.betterledger.domain.calc.CalibrationChoice
import io.github.twc528491.betterledger.domain.calc.CalibrationRules
import io.github.twc528491.betterledger.domain.model.AccountWithBalance
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.navigation.AddPrefill
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.rememberHapticConfirm
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticReject
import io.github.twc528491.betterledger.ui.common.signedMoney
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.transaction.CategorySelection
import io.github.twc528491.betterledger.ui.transaction.EntryPickerOption
import io.github.twc528491.betterledger.ui.transaction.EntryPickerSheet
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.util.userMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 校准单个账户的余额：填实际余额，差额由用户决定算什么（见 V0.7.1 计划 2.1）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalibrateBalanceSheet(
    container: AppContainer,
    target: AccountWithBalance,
    onAddBill: (AddPrefill) -> Unit,
    onDismiss: () -> Unit,
) {
    val account = target.account
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val hapticConfirm = rememberHapticConfirm()
    val hapticReject = rememberHapticReject()
    val hapticLight = rememberHapticLight()

    var bookBalance by remember { mutableStateOf(target.balance) }
    // 面板开着时若有新账单入账，账面余额与差额随之更新。
    LaunchedEffect(target.balance) {
        container.balanceCheckpointRepository.bookBalance(account.id)?.let { bookBalance = it }
    }
    var destination by remember { mutableStateOf<InterestDestination?>(null) }
    var destinationLoaded by remember { mutableStateOf(false) }
    var isCurrentLedger by remember { mutableStateOf(true) }
    var categoryId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(account.currency) {
        val currentId = container.ledgerRepository.currentLedger.first()?.id
        val loaded = container.balanceCheckpointRepository.interestDestination(account.currency, currentId)
        destination = loaded
        isCurrentLedger = loaded == null || loaded.ledger.id == currentId
        categoryId = loaded?.defaultCategoryId
        destinationLoaded = true
    }

    var input by remember { mutableStateOf(BalanceInput.startingFrom(target.balance)) }
    var picked by remember { mutableStateOf<CalibrationChoice?>(null) }
    var pickingCategory by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val difference = input.minor?.let { it - bookBalance }
    val canRecord = destination != null
    val choices = difference?.let { CalibrationRules.choices(it, account.isInterestBearing) }.orEmpty()
        .filter { canRecord || it == CalibrationChoice.BALANCE_ONLY }
    val choice = picked?.takeIf { it in choices } ?: choices.firstOrNull() ?: CalibrationChoice.BALANCE_ONLY

    fun submit() {
        val actual = input.minor
        val diff = difference
        if (saving) return
        if (actual == null || diff == null) {
            hapticReject()
            return
        }
        val dest = destination
        when (choice) {
            CalibrationChoice.ADD_BILL -> {
                focusManager.clearFocus()
                onAddBill(
                    AddPrefill(
                        type = if (diff < 0) TransactionType.EXPENSE else TransactionType.INCOME,
                        amount = kotlin.math.abs(diff),
                        accountId = account.id,
                        ledgerId = dest?.ledger?.id,
                    ),
                )
                return
            }
            CalibrationChoice.INTEREST -> if (dest == null || categoryId == null) {
                pickingCategory = true
                return
            }
            CalibrationChoice.BALANCE_ONLY -> Unit
        }
        saving = true
        error = null
        scope.launch {
            val interest = categoryId?.takeIf { choice == CalibrationChoice.INTEREST }
                ?.let { id -> dest?.let { InterestTarget(it.ledger.id, id) } }
            container.balanceCheckpointRepository.calibrate(CalibrationRequest(account.id, actual, interest))
                .onSuccess {
                    hapticConfirm()
                    onDismiss()
                }.onFailure {
                    hapticReject()
                    saving = false
                    error = it.userMessage(context, R.string.account_calibrate_failed)
                }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
        ) {
            Text(
                stringResource(R.string.account_calibrate),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(
                    R.string.account_calibrate_book,
                    account.name,
                    signedMoney(bookBalance, account.currency, explicitPlus = false),
                ),
                style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 3.dp, bottom = 14.dp),
            )
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            Column(Modifier.fillMaxWidth().balanceFieldBackground().padding(top = 10.dp, bottom = 6.dp)) {
                Text(
                    stringResource(R.string.account_calibrate_actual),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BalanceField(
                    input = input,
                    onChange = { input = it; error = null },
                    currency = account.currency,
                    description = stringResource(R.string.account_calibrate_input, account.name),
                    modifier = Modifier.focusRequester(focusRequester),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                )
            }
            if (difference != null) {
                Text(
                    differenceLabel(difference, account.currency),
                    style = LedgerNumerals.of(MaterialTheme.typography.titleSmall),
                    color = differenceColor(difference),
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (choices.isNotEmpty()) {
                Column(Modifier.selectableGroup().padding(top = 8.dp)) {
                    choices.forEach { option ->
                        ChoiceRow(option, selected = option == choice) {
                            hapticLight()
                            picked = option
                        }
                        val dest = destination
                        if (option == CalibrationChoice.INTEREST && choice == option && dest != null) {
                            InterestDetails(
                                dest, categoryId, showLedger = !isCurrentLedger,
                                modifier = Modifier.padding(start = 36.dp),
                            ) { pickingCategory = true }
                        }
                    }
                }
            }
            if (destinationLoaded && !canRecord && difference != null && difference != 0L) {
                Text(
                    stringResource(R.string.account_calibrate_no_ledger, account.currency),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
                LedgerButton(
                    onClick = ::submit,
                    enabled = difference != null && !saving,
                    modifier = Modifier.weight(2f).heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(
                            if (choice == CalibrationChoice.ADD_BILL) R.string.account_calibrate_open_add
                            else R.string.account_calibrate_confirm,
                        ),
                    )
                }
            }
        }
    }

    val dest = destination
    if (pickingCategory && dest != null) {
        InterestCategoryPicker(
            categories = dest.categories,
            selectedId = categoryId,
            onPick = { categoryId = it; pickingCategory = false },
            onDismiss = { pickingCategory = false },
        )
    }
}

@Composable
private fun ChoiceRow(choice: CalibrationChoice, selected: Boolean, onClick: () -> Unit) {
    val (title, hint) = when (choice) {
        CalibrationChoice.INTEREST -> R.string.account_calibrate_interest to R.string.account_calibrate_interest_hint
        CalibrationChoice.BALANCE_ONLY -> R.string.account_calibrate_only to R.string.account_calibrate_only_hint
        CalibrationChoice.ADD_BILL -> R.string.account_calibrate_add_bill to R.string.account_calibrate_add_bill_hint
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 利息记到哪个分类；账本不是当前账本时一并写明。 */
@Composable
internal fun InterestDetails(
    destination: InterestDestination,
    categoryId: String?,
    showLedger: Boolean,
    modifier: Modifier = Modifier,
    onPickCategory: () -> Unit,
) {
    val label = CategorySelection.label(destination.categories, categoryId)
    Column(modifier.padding(bottom = 4.dp)) {
        Text(
            if (label == null) stringResource(R.string.account_calibrate_category_pick)
            else stringResource(R.string.account_calibrate_category, label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClick = onPickCategory)
                .padding(vertical = 8.dp),
        )
        if (showLedger) {
            Text(
                stringResource(R.string.account_calibrate_ledger, destination.ledger.name),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun InterestCategoryPicker(
    categories: List<Category>,
    selectedId: String?,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    EntryPickerSheet(
        title = stringResource(R.string.account_calibrate_category_pick),
        options = CategorySelection.roots(categories)
            .flatMap { listOf(it) + CategorySelection.children(categories, it.id) }
            .map { category ->
                EntryPickerOption(
                    id = category.id,
                    title = CategorySelection.label(categories, category.id) ?: category.name,
                    selected = category.id == selectedId,
                    leading = {
                        CategoryBadge(
                            category.name, category.type, sizeDp = 36,
                            visualKey = category.id, iconKey = category.iconKey,
                        )
                    },
                )
            },
        onPick = onPick,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun differenceLabel(difference: Long, currency: String): String {
    val amount = Money.formatWithCurrency(kotlin.math.abs(difference), currency)
    return when {
        difference > 0 -> stringResource(R.string.account_calibrate_more, amount)
        difference < 0 -> stringResource(R.string.account_calibrate_less, amount)
        else -> stringResource(R.string.account_calibrate_equal)
    }
}

@Composable
internal fun differenceColor(difference: Long): Color = when {
    difference > 0 -> MaterialTheme.colorScheme.primary
    difference < 0 -> overspendColor()
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}
