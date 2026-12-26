package io.github.twc528491.betterledger.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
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
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.DayExpenseText
import io.github.twc528491.betterledger.ui.common.DeltaMeaning
import io.github.twc528491.betterledger.ui.common.DeltaText
import io.github.twc528491.betterledger.ui.common.FIGURE_TRANSITION_MS
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageTitle
import io.github.twc528491.betterledger.ui.common.PageTopBar
import io.github.twc528491.betterledger.ui.common.ShrinkingAmount
import io.github.twc528491.betterledger.ui.common.SummaryFigure
import io.github.twc528491.betterledger.ui.common.TabSnackbarHost
import io.github.twc528491.betterledger.ui.common.TransactionDeleteDialog
import io.github.twc528491.betterledger.ui.common.TransactionRow
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.animatedMinor
import io.github.twc528491.betterledger.ui.common.dayLabel
import io.github.twc528491.betterledger.ui.common.floatingBarClearance
import io.github.twc528491.betterledger.ui.common.incomeColor
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticLongPress
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.signedMoney
import io.github.twc528491.betterledger.ui.settings.UpdateDialogs
import io.github.twc528491.betterledger.ui.settings.rememberSensingPermissionStatus
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LocalPlaneTones
import io.github.twc528491.betterledger.ui.theme.LocalUiStyle
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.ui.transaction.AutoBookkeepingOffBanner
import io.github.twc528491.betterledger.ui.transaction.PendingPaymentsBanner
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.HomeUiState
import io.github.twc528491.betterledger.viewmodel.HomeViewModel
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(container: AppContainer, navController: NavHostController, isCurrent: () -> Boolean, onOpenBills: () -> Unit) {
    val vm: HomeViewModel = viewModel {
        HomeViewModel(
            container.ledgerRepository,
            container.transactionRepository,
            container.budgetRepository,
            container.categoryRepository,
            container.merchantRepository,
            container.accountRepository,
        )
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val ledgers by container.ledgerRepository.ledgers.collectAsStateWithLifecycle(initialValue = emptyList())
    val autoUpdateCheckEnabled by container.settings.autoUpdateCheckEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val pendingPaymentCount by container.sensingCoordinator.pendingPaymentCount
        .collectAsStateWithLifecycle(initialValue = 0)
    // 默认值取「不提示」，等 DataStore 读出真实值后才可能显示，避免卡片一闪而过。
    val autoBookkeepingEnabled by container.sensingCoordinator.autoBookkeepingEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    val autoHintDismissed by container.sensingCoordinator.autoBookkeepingHintDismissed
        .collectAsStateWithLifecycle(initialValue = true)
    val sensingPermissionStatus = rememberSensingPermissionStatus(container)
    var ledgerMenuOpen by remember { mutableStateOf(false) }

    // 仅非 Debug 构建且用户主动开启自动检查更新时才周期性请求 GitHub Releases（默认关闭，零静默联网）。
    if (container.updateRepository.isEnabled) {
        LaunchedEffect(autoUpdateCheckEnabled) {
            if (autoUpdateCheckEnabled) {
                container.updateRepository.checkAutomaticallyIfDue()
            }
        }
    }
    val undo = rememberUndoRunner()
    var deleteCandidate by remember { mutableStateOf<Transaction?>(null) }
    val hapticLight = rememberHapticLight()
    val hapticLongPress = rememberHapticLongPress()
    val hapticNavigation = rememberHapticNavigation()

    val listState = rememberLazyListState()
    val collapseAt = with(LocalDensity.current) { 110.dp.toPx() }
    val collapsed by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > collapseAt }
    }
    // 拖动曲线时选中的日期；松手后为 null，回到今天。
    var scrubDay by remember(state.today, state.chart) { mutableStateOf<Int?>(null) }
    val monthLabel = stringResource(
        R.string.home_month_expense,
        DateLabels.month(state.month.monthValue, LocalConfiguration.current.locales[0]),
    )

    val isPlane = LocalUiStyle.current == UiStyle.PLANE
    val tones = LocalPlaneTones.current
    val barColor = if (isPlane) tones.onFill else MaterialTheme.colorScheme.onSurface
    val barMuted = if (isPlane) tones.onFillMuted else MaterialTheme.colorScheme.onSurfaceVariant

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { TabSnackbarHost(undo.snackbar) },
        topBar = {
            PageTopBar(
                // “面”风格的顶栏与下面的色块连成一片，向上滚动后仍保留。
                modifier = if (isPlane) Modifier.background(tones.fill) else Modifier,
                title = {
                    Crossfade(collapsed, animationSpec = tween(FIGURE_TRANSITION_MS), label = "home-title") { compact ->
                        if (compact) {
                            CollapsedTotal(monthLabel, signedMoney(state.expense, state.baseCurrency), barColor, barMuted)
                        } else {
                            Box {
                                PageTitle(
                                    state.ledgerName.ifEmpty { stringResource(R.string.home_default_ledger_name) },
                                    onClickLabel = stringResource(R.string.home_switch_ledger),
                                    color = barColor,
                                    iconColor = barMuted,
                                    onClick = {
                                        hapticLight()
                                        ledgerMenuOpen = true
                                    },
                                )
                                DropdownMenu(expanded = ledgerMenuOpen, onDismissRequest = { ledgerMenuOpen = false }) {
                                    ledgers.filter { !it.isArchived }.forEach { ledger ->
                                        val isCurrent = ledger.id == state.ledgerId
                                        DropdownMenuItem(
                                            text = { Text(ledger.name, fontWeight = if (isCurrent) FontWeight.SemiBold else null) },
                                            modifier = Modifier.semantics { selected = isCurrent },
                                            trailingIcon = if (!isCurrent) null else {
                                                {
                                                    Icon(
                                                        LedgerIcons.Check, null, Modifier.size(20.dp),
                                                        tint = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                            },
                                            onClick = {
                                                ledgerMenuOpen = false
                                                vm.switchLedger(ledger.id)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                actions = {
                    PageAction(LedgerIcons.Settings, stringResource(R.string.action_settings), tint = if (isPlane) barColor else barMuted) {
                        hapticNavigation()
                        navController.navigate(Routes.SETTINGS)
                    }
                },
            )
        },
    ) { padding ->
        val chart = state.chart
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = floatingBarClearance()),
        ) {
            if (isPlane) item(key = "plane") {
                HomePlane(
                    state, monthLabel, scrubDay,
                    onSelectDay = { scrubDay = it },
                    onOpenBudgets = {
                        hapticNavigation()
                        navController.navigate(Routes.BUDGETS)
                    },
                )
                Spacer(Modifier.height(4.dp))
            } else item(key = "month") {
                MonthFigures(state, monthLabel, scrubDay)
                Spacer(Modifier.height(8.dp))
                when {
                    chart == null -> Spacer(Modifier.height(HomeChartHeight))
                    state.expense == 0L && state.income == 0L -> Column(
                        Modifier.fillMaxWidth().height(HomeChartHeight).padding(horizontal = PageMargin),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (!state.loading) {
                            Text(stringResource(R.string.home_empty_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.home_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    else -> HomeChart(chart, state.baseCurrency, scrubDay, onSelectDay = { scrubDay = it })
                }
                MonthSummary(
                    state,
                    onOpenBudgets = {
                        hapticNavigation()
                        navController.navigate(Routes.BUDGETS)
                    },
                )
                Spacer(Modifier.height(14.dp))
            }

            // 待确认付款的入口（仅当存在待确认记录时显示）
            if (pendingPaymentCount > 0) {
                item(key = "pending_payments_banner") {
                    PendingPaymentsBanner(
                        pendingCount = pendingPaymentCount,
                        onClick = {
                            hapticNavigation()
                            navController.navigate(Routes.PENDING_PAYMENTS)
                        },
                    )
                }
            }

            // 已授权通知使用权但实时记账还没开：付款通知不会被识别，给出可点掉的提示
            if (sensingPermissionStatus.hasNotificationListenerAccess && !autoBookkeepingEnabled && !autoHintDismissed) {
                item(key = "auto_bookkeeping_off_banner") {
                    val hintScope = rememberCoroutineScope()
                    AutoBookkeepingOffBanner(
                        onOpen = {
                            hapticNavigation()
                            navController.navigate(Routes.AUTO_BOOKKEEPING)
                        },
                        onDismiss = {
                            hapticLight()
                            hintScope.launch { container.sensingCoordinator.dismissAutoBookkeepingHint() }
                        },
                    )
                }
            }

            item(key = "recent_gap") { Spacer(Modifier.height(10.dp)) }

            state.recent.forEach { day ->
                item(key = "day-${day.date}", contentType = "day") {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = PageMargin),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            dayLabel(day.date, state.today),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        DayExpenseText(day.expense)
                    }
                }
                items(day.transactions, key = { it.id }, contentType = { "transaction" }) { tx ->
                    TransactionRow(
                        tx = tx,
                        names = state.names,
                        onClick = {
                            hapticNavigation()
                            navController.navigate(Routes.add(tx.id))
                        },
                        onLongClickLabel = stringResource(R.string.action_delete),
                        onLongClick = {
                            hapticLongPress()
                            deleteCandidate = tx
                        },
                    )
                }
            }
            if (state.recent.isNotEmpty()) {
                item(key = "view_all") {
                    TextButton(
                        onClick = {
                            hapticNavigation()
                            onOpenBills()
                        },
                        modifier = Modifier.padding(start = 12.dp, top = 4.dp).heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.home_view_all)) }
                }
            }
        }
    }

    deleteCandidate?.let { tx ->
        TransactionDeleteDialog(listOf(tx.id), container.transactionRepository, undo) { deleteCandidate = null }
    }

    // 滑到其他主页面时首页仍在，更新提示只在首页弹出。
    HomeUpdateDialogs(container, isCurrent)
}

@Composable
private fun HomeUpdateDialogs(container: AppContainer, isCurrent: () -> Boolean) {
    if (isCurrent()) UpdateDialogs(updateRepository = container.updateRepository, showManualFeedback = false)
}

/** 滚动后顶栏里的本月支出：“12月支出 ¥2,646.50”。 */
@Composable
private fun CollapsedTotal(label: String, amount: String, color: Color, mutedColor: Color) {
    Row(
        Modifier.heightIn(min = 48.dp).padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = mutedColor,
            maxLines = 1,
        )
        ShrinkingAmount(amount, color, 20.sp)
    }
}

/** 本月支出大数字与比上月同期的变化；拖动曲线时换成选中那天的累计。 */
@Composable
private fun MonthFigures(state: HomeUiState, monthLabel: String, scrubDay: Int?) {
    val comparison = state.chart?.comparison
    val locale = LocalConfiguration.current.locales[0]
    val day = scrubDay ?: state.chart?.restDay ?: 0
    val target = if (scrubDay == null) state.expense else comparison?.cumulativeAt(scrubDay) ?: 0L
    val label = if (scrubDay == null || comparison == null) {
        monthLabel
    } else {
        stringResource(
            R.string.home_day_expense,
            DateLabels.monthDay(comparison.month.atDay(scrubDay), locale),
            Money.formatWithCurrency(comparison.days[scrubDay - 1].expense, state.baseCurrency),
        )
    }
    Column(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 4.dp)) {
        Text(
            label,
            style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BigAmount(
            animatedMinor(target, animate = scrubDay == null),
            state.baseCurrency,
            spoken = Money.formatWithCurrency(target, state.baseCurrency),
        )
        // 没有上月数据时不显示变化量，但保留高度，曲线位置不跳动。
        Box(Modifier.padding(top = 4.dp).heightIn(min = 20.dp)) {
            DeltaText(
                current = target,
                base = comparison?.takeIf { it.previousTotal > 0L && (state.expense > 0L || state.income > 0L) }?.previousAt(day),
                meaning = DeltaMeaning.SPENDING,
                comparedTo = stringResource(R.string.home_previous_period),
            )
        }
    }
}

/** 收入 / 结余 / 预算还剩。预算一格可点，进入预算页。 */
@Composable
private fun MonthSummary(state: HomeUiState, onOpenBudgets: () -> Unit) {
    val budget = state.chart?.budget
    val left = budget?.let { it - state.expense }
    Row(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SummaryFigure(
            stringResource(R.string.type_income), amountText(state.income),
            Modifier.weight(1f).padding(end = 8.dp), valueColor = incomeColor(),
        )
        SummaryFigure(
            stringResource(R.string.label_balance), amountText(state.income - state.expense),
            Modifier.weight(1f).padding(end = 8.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.home_budget), onClick = onOpenBudgets)
                .heightIn(min = 48.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            when {
                left == null -> SummaryFigure(
                    stringResource(R.string.home_budget), stringResource(R.string.home_set_budget),
                    valueColor = MaterialTheme.colorScheme.primary,
                )
                left < 0L -> SummaryFigure(stringResource(R.string.home_budget_over), amountText(-left), valueColor = overspendColor())
                else -> SummaryFigure(stringResource(R.string.home_budget_left), amountText(left))
            }
        }
    }
}
