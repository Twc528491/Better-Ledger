package io.github.twc528491.betterledger.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.ui.common.AccountBadge
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.LedgerGroupItem
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.rememberHapticConfirm
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.rememberHapticReject
import io.github.twc528491.betterledger.ui.common.signedMoney
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import io.github.twc528491.betterledger.util.asString
import io.github.twc528491.betterledger.viewmodel.CalibrationListViewModel
import io.github.twc528491.betterledger.viewmodel.CalibrationRow
import kotlinx.coroutines.launch

/** 逐个校准：所有账户一页，依次填实际余额，没填的不动。适合每月对一次账。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalibrationListScreen(container: AppContainer, navController: NavHostController) {
    val vm: CalibrationListViewModel = viewModel {
        CalibrationListViewModel(
            container.accountRepository,
            container.ledgerRepository,
            container.balanceCheckpointRepository,
        )
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    // 正在为哪一行的利息选分类（按账户 id）。
    var pickingFor by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val fieldFocus = remember(state.rows.size) { List(state.rows.size) { FocusRequester() } }
    val hapticNavigation = rememberHapticNavigation()
    val hapticConfirm = rememberHapticConfirm()
    val hapticReject = rememberHapticReject()

    LaunchedEffect(state.saved) {
        if (state.saved) {
            hapticConfirm()
            navController.popBackStack()
        }
    }
    LaunchedEffect(state.error) { if (state.error != null) hapticReject() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.account_calibrate_all)) },
                navigationIcon = {
                    IconButton(onClick = {
                        hapticNavigation()
                        navController.popBackStack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        bottomBar = {
            Column(Modifier.imePadding().navigationBarsPadding()) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                state.error?.let {
                    Text(
                        it.asString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = LedgerSpacing.md).padding(top = LedgerSpacing.xs),
                    )
                }
                val count = state.filledCount
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        val missing = state.missingCategory
                        if (missing != null) pickingFor = missing.account.id else vm.save()
                    },
                    enabled = count > 0 && !state.isSaving,
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = LedgerSpacing.md, vertical = 10.dp).heightIn(min = 48.dp),
                ) {
                    Text(
                        if (count == 0) stringResource(R.string.account_calibrate_nothing)
                        else pluralStringResource(R.plurals.account_calibrate_count, count, count),
                    )
                }
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                start = LedgerSpacing.md, top = LedgerSpacing.xs, end = LedgerSpacing.md, bottom = LedgerSpacing.lg,
            ),
        ) {
            item {
                Text(
                    stringResource(R.string.account_calibrate_all_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = LedgerSpacing.xxs, bottom = LedgerSpacing.sm),
                )
            }
            if (state.isLoaded && state.rows.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.AccountBalanceWallet,
                        title = stringResource(R.string.account_no_assets),
                        subtitle = stringResource(R.string.account_no_assets_hint),
                    )
                }
            }
            val count = state.rows.size
            itemsIndexed(state.rows, key = { _, row -> row.account.id }) { index, row ->
                LedgerGroupItem(index = index, count = count) {
                    CalibrationRowView(
                        row = row,
                        isLast = index == count - 1,
                        onInput = { vm.setInput(row.account.id, it) },
                        focusRequester = fieldFocus[index],
                        // 键盘上的“下一个”只在各账户的输入框之间走；下一行还没显示出来时先滚动过去。
                        onNext = {
                            scope.launch {
                                val next = fieldFocus.getOrNull(index + 1) ?: return@launch
                                if (listState.layoutInfo.visibleItemsInfo.none { it.key == state.rows[index + 1].account.id }) {
                                    listState.animateScrollToItem(index + 1)
                                }
                                runCatching { next.requestFocus() }
                            }
                        },
                        onDone = { focusManager.clearFocus() },
                        onAsInterest = { vm.setAsInterest(row.account.id, it) },
                        onPickCategory = { pickingFor = row.account.id },
                    )
                }
            }
        }
    }

    val picking = state.rows.firstOrNull { it.account.id == pickingFor }
    val destination = picking?.destination
    if (picking != null && destination != null) {
        InterestCategoryPicker(
            categories = destination.categories,
            selectedId = picking.interestCategoryId,
            onPick = {
                vm.setInterestCategory(picking.account.currency, it)
                pickingFor = null
            },
            onDismiss = { pickingFor = null },
        )
    }
}

@Composable
private fun CalibrationRowView(
    row: CalibrationRow,
    isLast: Boolean,
    focusRequester: FocusRequester,
    onInput: (BalanceInput) -> Unit,
    onNext: () -> Unit,
    onDone: () -> Unit,
    onAsInterest: (Boolean) -> Unit,
    onPickCategory: () -> Unit,
) {
    val account = row.account
    val hapticLight = rememberHapticLight()
    Column(Modifier.fillMaxWidth().padding(horizontal = LedgerSpacing.md, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccountBadge(type = account.type, sizeDp = 36)
            Column(Modifier.weight(1f).padding(horizontal = LedgerSpacing.sm)) {
                Text(
                    account.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        R.string.account_calibrate_book_short,
                        signedMoney(row.bookBalance, account.currency, explicitPlus = false),
                    ),
                    style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BalanceField(
                input = row.input,
                onChange = onInput,
                currency = account.currency,
                description = stringResource(R.string.account_calibrate_input, account.name),
                modifier = Modifier.width(172.dp).balanceFieldBackground().focusRequester(focusRequester),
                style = MaterialTheme.typography.bodyLarge,
                blankHint = stringResource(R.string.account_calibrate_blank),
                imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
                keyboardActions = KeyboardActions(onNext = { onNext() }, onDone = { onDone() }),
            )
        }
        val difference = row.difference
        if (difference != null) {
            Text(
                differenceLabel(difference, account.currency),
                style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
                color = differenceColor(difference),
                modifier = Modifier.padding(start = 48.dp, top = 6.dp),
            )
        }
        if (row.canBeInterest) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(value = row.asInterest, role = Role.Switch) {
                        hapticLight()
                        onAsInterest(it)
                    }
                    .heightIn(min = 48.dp).padding(start = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.account_calibrate_interest),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = row.asInterest, onCheckedChange = null)
            }
            val destination = row.destination
            if (row.asInterest && destination != null) {
                InterestDetails(
                    destination, row.interestCategoryId, showLedger = !row.isCurrentLedger,
                    modifier = Modifier.padding(start = 48.dp), onPickCategory = onPickCategory,
                )
            }
        }
    }
}
