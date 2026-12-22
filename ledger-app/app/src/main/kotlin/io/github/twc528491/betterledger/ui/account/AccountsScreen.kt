package io.github.twc528491.betterledger.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.AccountWithBalance
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.AccountBadge
import io.github.twc528491.betterledger.ui.common.AccountVisuals
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.DeltaMeaning
import io.github.twc528491.betterledger.ui.common.DeltaText
import io.github.twc528491.betterledger.ui.common.LedgerButton
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerProgressBar
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageTitle
import io.github.twc528491.betterledger.ui.common.PageTopBar
import io.github.twc528491.betterledger.ui.common.accountTypeLabel
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.animatedMinor
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.floatingBarClearance
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.rememberHapticConfirm
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.rememberHapticReject
import io.github.twc528491.betterledger.ui.common.signedMoney
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LocalUiStyle
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.AccountsUiState
import io.github.twc528491.betterledger.viewmodel.AccountsViewModel

@Composable
fun AccountsScreen(container: AppContainer, navController: NavHostController) {
    val vm: AccountsViewModel = viewModel {
        AccountsViewModel(container.ledgerRepository, container.accountRepository)
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    val hapticLight = rememberHapticLight()
    val hapticNavigation = rememberHapticNavigation()
    val hapticConfirm = rememberHapticConfirm()
    val hapticReject = rememberHapticReject()

    // 按住曲线时选中的月份；松手后为 null，回到现在。
    var scrubIndex by remember(state.history) { mutableStateOf<Int?>(null) }
    val openAccount: (AccountWithBalance) -> Unit = {
        hapticLight()
        navController.navigate(Routes.accountDetail(it.account.id))
    }

    val isPlane = LocalUiStyle.current == UiStyle.PLANE

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            PageTopBar(
                title = { PageTitle(stringResource(R.string.account_title)) },
                actions = {
                    PageAction(LedgerIcons.Add, stringResource(R.string.account_new)) {
                        hapticNavigation()
                        showAddDialog = true
                    }
                    PageAction(LedgerIcons.Settings, stringResource(R.string.action_settings)) {
                        hapticNavigation()
                        navController.navigate(Routes.SETTINGS)
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = floatingBarClearance()),
        ) {
            if (isPlane) item(key = "net_worth_plane") {
                PlaneNetWorth(state) {
                    hapticNavigation()
                    navController.navigate(Routes.CALIBRATION)
                }
            } else item(key = "net_worth") {
                NetWorthFigures(state, scrubIndex)
                // 不足两个月时没有走势可看，只显示数字。
                if (state.history.size >= 2) {
                    NetWorthChart(state.history, state.currency, scrubIndex, { scrubIndex = it }, Modifier.padding(top = 10.dp))
                }
            }
            val assetTotal = state.assets.sumOf { it.balance }
            if (!isPlane) item(key = "assets") {
                GroupHeader(stringResource(R.string.account_assets), amountText(assetTotal), Modifier.padding(top = 10.dp)) {
                    if (state.hasActiveAccounts) {
                        TextButton(onClick = {
                            hapticNavigation()
                            navController.navigate(Routes.CALIBRATION)
                        }) { Text(stringResource(R.string.account_calibrate)) }
                    }
                }
            }
            if (state.assets.isEmpty()) {
                item(key = "no_assets") {
                    Text(
                        stringResource(R.string.account_no_assets_hint),
                        Modifier.padding(horizontal = PageMargin, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (isPlane) {
                accountBlocks(state.assets, state.liabilities, openAccount)
            } else items(state.assets, key = { it.account.id }) { awb ->
                AccountRow(awb, amountText(awb.balance), share(awb.balance, assetTotal), MaterialTheme.colorScheme.primary) { openAccount(awb) }
            }
            if (!isPlane && state.liabilities.isNotEmpty()) {
                val liabilityTotal = state.liabilities.sumOf { it.balance }
                // 负债写正数：分组名已经说明它是欠款。
                item(key = "liabilities") {
                    GroupHeader(stringResource(R.string.account_liabilities), amountText(-liabilityTotal), Modifier.padding(top = 6.dp))
                }
                items(state.liabilities, key = { it.account.id }) { awb ->
                    AccountRow(awb, amountText(-awb.balance), share(awb.balance, liabilityTotal), overspendColor()) { openAccount(awb) }
                }
            }
            // 其他币种账户：单独列出（显示币种），不计入净资产
            if (state.otherCurrencies.isNotEmpty()) {
                item(key = "other_currencies") {
                    GroupHeader(stringResource(R.string.account_other_currencies), null, Modifier.padding(top = 6.dp))
                }
                items(state.otherCurrencies, key = { "currency_" + it.account.id }) { awb ->
                    AccountRow(awb, "${awb.account.currency} ${amountText(awb.balance)}", null, Color.Unspecified) { openAccount(awb) }
                }
            }
            // 已归档账户（全局归档，所有账本都不再提供）：点击进入详情，可恢复或彻底删除
            if (state.archived.isNotEmpty()) {
                item(key = "archived") { GroupHeader(stringResource(R.string.account_archived), null, Modifier.padding(top = 6.dp)) }
                items(state.archived, key = { "archived_" + it.account.id }) { awb ->
                    val prefix = if (awb.account.currency != state.currency) awb.account.currency + " " else ""
                    AccountRow(awb, prefix + amountText(awb.balance), null, Color.Unspecified, muted = true) { openAccount(awb) }
                }
            }
        }
    }

    if (showAddDialog) {
        AddAccountDialog(
            onConfirm = { name, type, initialMinor ->
                vm.addAccount(name, type, initialMinor) { result ->
                    result.onSuccess {
                        hapticConfirm()
                        showAddDialog = false
                    }.onFailure { hapticReject() }
                }
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

private fun share(balance: Long, total: Long): Float =
    if (total == 0L) 0f else (balance.toDouble() / total).toFloat().coerceIn(0f, 1f)

/** 净资产大数字与比上月末的变化；按住曲线时换成那个月末。账户全局共享，只计当前账本本位币的账户。 */
@Composable
private fun NetWorthFigures(state: AccountsUiState, scrubIndex: Int?) {
    val point = state.history.getOrNull(scrubIndex ?: state.history.lastIndex)
    val isPast = scrubIndex != null && scrubIndex < state.history.lastIndex
    val amount = if (isPast) point!!.amount else state.netWorth
    Column(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 4.dp)) {
        Text(
            when {
                isPast -> stringResource(
                    R.string.account_net_worth_month_end,
                    DateLabels.month(point!!.month.monthValue, LocalConfiguration.current.locales[0]),
                )
                state.otherCurrencies.isEmpty() -> stringResource(R.string.account_net_worth)
                else -> stringResource(R.string.account_net_worth_in, state.currency)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BigAmount(
            animatedMinor(amount, animate = scrubIndex == null), state.currency, fontSize = 56.sp,
            spoken = signedMoney(amount, state.currency, explicitPlus = false),
        )
        Box(Modifier.padding(top = 4.dp).heightIn(min = 20.dp)) {
            DeltaText(amount, point?.previous, DeltaMeaning.WEALTH, stringResource(R.string.account_previous_month_end))
        }
    }
}

/** “面”风格的净资产：大数字，下面一行资产、负债合计与校准入口。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaneNetWorth(state: AccountsUiState, onCalibrate: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(start = PageMargin, top = 4.dp, bottom = 12.dp)) {
        Text(
            if (state.otherCurrencies.isEmpty()) stringResource(R.string.account_net_worth)
            else stringResource(R.string.account_net_worth_in, state.currency),
            style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        BigAmount(
            animatedMinor(state.netWorth), state.currency, Modifier.padding(end = PageMargin), fontSize = 52.sp, weight = FontWeight.Medium,
            spoken = signedMoney(state.netWorth, state.currency, explicitPlus = false),
        )
        Row(Modifier.heightIn(min = 48.dp).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                listOf(
                    stringResource(R.string.account_assets) to state.assets.sumOf { it.balance },
                    stringResource(R.string.account_liabilities) to -state.liabilities.sumOf { it.balance },
                ).forEach { (name, total) ->
                    Text(
                        "$name ${amountText(total)}", style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium),
                        color = muted, maxLines = 1,
                    )
                }
            }
            if (state.hasActiveAccounts) {
                TextButton(onClick = onCalibrate) { Text(stringResource(R.string.account_calibrate_short)) }
            }
        }
    }
}

@Composable
private fun GroupHeader(title: String, total: String?, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = PageMargin, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (total != null) {
                Text(
                    total, Modifier.padding(start = 6.dp),
                    style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium), fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        action()
    }
}

/** 图标、名称、余额，下面一条细条表示占本组合计的比例；账户类型只给读屏读出。 */
@Composable
private fun AccountRow(
    awb: AccountWithBalance,
    amount: String,
    share: Float?,
    barColor: Color,
    muted: Boolean = false,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.account_row_cd, awb.account.name, accountTypeLabel(awb.account.type), amount) +
        if (share != null) stringResource(R.string.account_row_share_cd, Math.round(share * 100)) else ""
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = if (share != null) 66.dp else 56.dp)
            .padding(horizontal = PageMargin)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            AccountVisuals.iconFor(awb.account.type), null, Modifier.size(22.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    awb.account.name, Modifier.weight(1f).padding(end = 10.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    amount, style = LedgerNumerals.of(MaterialTheme.typography.bodyLarge), fontWeight = FontWeight.Medium,
                    color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified, maxLines = 1,
                )
            }
            if (share != null) LedgerProgressBar(share, barColor, Modifier.padding(top = 8.dp), height = 3.dp)
        }
    }
}

@Composable
private fun AddAccountDialog(
    onConfirm: (name: String, type: AccountType, initialMinor: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var initialText by remember { mutableStateOf("0") }
    var type by remember { mutableStateOf(AccountType.CASH) }
    val hapticLight = rememberHapticLight()
    val hapticReject = rememberHapticReject()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_new)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.account_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = initialText,
                    onValueChange = { initialText = it },
                    label = { Text(stringResource(R.string.account_initial_balance)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.account_type),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                AccountTypeGrid(
                    selected = type,
                    onSelect = { t ->
                        hapticLight()
                        type = t
                    },
                )
            }
        },
        confirmButton = {
            LedgerButton(onClick = {
                val minor = Money.parseToMinor(initialText, allowNegative = true)
                if (name.isNotBlank() && minor != null) {
                    onConfirm(name.trim(), type, minor)
                } else {
                    hapticReject()
                }
            }) { Text(stringResource(R.string.account_create)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** 账户类型 3 列网格（新建 / 编辑账户共用）。 */
@Composable
internal fun AccountTypeGrid(
    selected: AccountType,
    onSelect: (AccountType) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AccountType.entries.chunked(3).forEach { rowTypes ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowTypes.forEach { t ->
                    AccountTypeOptionCard(
                        type = t,
                        selected = selected == t,
                        onClick = { onSelect(t) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** 账户类型选择块（emoji + 名称；选中为浅品牌色底，不加粗边框）。 */
@Composable
private fun AccountTypeOptionCard(
    type: AccountType,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        selected = selected,
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else fillColor(),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AccountBadge(type = type, sizeDp = 32, modifier = Modifier.padding(bottom = 4.dp))
            Text(
                accountTypeLabel(type),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
