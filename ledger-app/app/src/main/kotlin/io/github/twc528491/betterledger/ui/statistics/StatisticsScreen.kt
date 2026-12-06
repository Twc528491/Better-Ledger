package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.twc528491.betterledger.ui.common.insetColor
import io.github.twc528491.betterledger.viewmodel.CategoryGroupStat
import io.github.twc528491.betterledger.viewmodel.CategorySubStat
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.MonthPickerSheet
import io.github.twc528491.betterledger.ui.common.MonthSwitcher
import io.github.twc528491.betterledger.ui.common.SettingsActionButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.BudgetProgress
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.HeroFigure
import io.github.twc528491.betterledger.ui.common.HeroTone
import io.github.twc528491.betterledger.ui.common.LedgerGroupItem
import io.github.twc528491.betterledger.ui.common.LedgerHeroCard
import io.github.twc528491.betterledger.ui.common.LedgerProgressBar
import io.github.twc528491.betterledger.ui.common.LedgerSectionHeader
import io.github.twc528491.betterledger.ui.common.budgetColor
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.categoryChartColor
import io.github.twc528491.betterledger.ui.common.charts.CategoryChangeChart
import io.github.twc528491.betterledger.ui.common.charts.CategoryChangeRow
import io.github.twc528491.betterledger.ui.common.charts.ChartPageHeight
import io.github.twc528491.betterledger.ui.common.charts.ChartSlice
import io.github.twc528491.betterledger.ui.common.charts.DailySpendingChart
import io.github.twc528491.betterledger.ui.common.charts.IncomeExpenseTrendChart
import io.github.twc528491.betterledger.ui.common.charts.RingChartWithLegend
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.signedMoney
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.StatisticsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(container: AppContainer, navController: NavHostController) {
    val vm: StatisticsViewModel = viewModel {
        StatisticsViewModel(
            container.ledgerRepository,
            container.transactionRepository,
            container.categoryRepository,
            container.budgetRepository,
        )
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val hapticLight = rememberHapticLight()
    val hapticNavigation = rememberHapticNavigation()
    val selectedMonth by vm.selectedMonth.collectAsStateWithLifecycle()
    var showMonthPicker by remember { mutableStateOf(false) }
    // 分类明细中已展开的一级分类 ID；切换月份时保留，同一分类在其他月份仍保持展开。
    var expandedGroups by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val pagerState = rememberPagerState(pageCount = { STATISTICS_CHART_TABS.size })
    val coroutineScope = rememberCoroutineScope()
    // 分类占比按一级分类（含子分类）取前五，其余并入“其他”。
    val topCategories = state.expenseGroups.take(5)
    // 「其他」使用中性色，避免与任一分类色相混淆。
    val remainderColor = MaterialTheme.colorScheme.outline
    val remainderLabel = stringResource(if (topCategories.isEmpty()) R.string.label_uncategorized else R.string.label_other)
    val monthLabel = DateLabels.yearMonth(state.month, LocalConfiguration.current.locales[0])
    val chartSlices = buildList {
        topCategories.forEach { group ->
            add(ChartSlice(group.category.name, group.amount, categoryChartColor(group.category.id)))
        }
        val represented = topCategories.sumOf { it.amount }
        val remainder = (state.expense - represented).coerceAtLeast(0L)
        if (remainder > 0L) {
            add(
                ChartSlice(
                    label = remainderLabel,
                    value = remainder,
                    color = remainderColor,
                ),
            )
        }
    }
    val changeRows = state.categoryChanges.map { stat ->
        CategoryChangeRow(
            label = stat.category.name,
            color = categoryChartColor(stat.category.id),
            current = stat.change.current,
            previous = stat.change.previous,
            percent = stat.change.percent,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stats_title)) },
                actions = {
                    SettingsActionButton {
                        hapticNavigation()
                        navController.navigate(Routes.SETTINGS)
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = LedgerSpacing.xl),
        ) {
            item {
                Box(Modifier.fillMaxWidth().padding(bottom = LedgerSpacing.xs), contentAlignment = Alignment.Center) {
                    MonthSwitcher(
                        label = monthLabel,
                        onPrevious = {
                            hapticLight()
                            vm.previousMonth()
                        },
                        onNext = {
                            hapticLight()
                            vm.nextMonth()
                        },
                        onOpenPicker = {
                            hapticLight()
                            showMonthPicker = true
                        },
                    )
                }
            }
            // 概览主卡片：支出为主数字；收入 / 结余仅用内容色 + 显式正负号。
            item {
                val expenseText = Money.formatWithCurrency(state.expense, state.baseCurrency)
                val balance = state.income - state.expense
                val expenseDescription = stringResource(R.string.stats_month_expense_cd, monthLabel, expenseText)
                val incomeDescription = stringResource(
                    R.string.stats_income_cd, Money.formatWithCurrency(state.income, state.baseCurrency),
                )
                val balanceDescription = stringResource(
                    R.string.stats_balance_cd, Money.formatWithCurrency(balance, state.baseCurrency),
                )
                LedgerHeroCard(modifier = Modifier.padding(horizontal = LedgerSpacing.md)) {
                    HeroFigure(
                        label = stringResource(R.string.stats_month_expense, monthLabel),
                        value = expenseText,
                        large = true,
                        modifier = Modifier.clearAndSetSemantics {
                            contentDescription = expenseDescription
                        },
                    )
                    Spacer(Modifier.height(LedgerSpacing.md))
                    Row(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.sm)) {
                        HeroFigure(
                            label = stringResource(R.string.type_income),
                            value = signedMoney(state.income, state.baseCurrency),
                            tone = HeroTone.INCOME,
                            modifier = Modifier
                                .weight(1f)
                                .clearAndSetSemantics {
                                    contentDescription = incomeDescription
                                },
                        )
                        HeroFigure(
                            label = stringResource(R.string.label_balance),
                            value = signedMoney(balance, state.baseCurrency),
                            tone = if (balance < 0) HeroTone.NEGATIVE else HeroTone.BALANCE,
                            divider = true,
                            modifier = Modifier
                                .weight(1f)
                                .clearAndSetSemantics {
                                    contentDescription = balanceDescription
                                },
                        )
                    }
                }
            }

            item {
                SectionHeader(stringResource(R.string.stats_charts), Modifier.padding(top = LedgerSpacing.lg))
            }
            item {
                ScrollableTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    edgePadding = LedgerSpacing.xs,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    divider = {},
                ) {
                    STATISTICS_CHART_TABS.forEachIndexed { index, title ->
                        val selected = pagerState.currentPage == index
                        Tab(
                            selected = selected,
                            onClick = { coroutineScope.launch { pagerState.animateScrollToPage(index) } },
                            selectedContentColor = MaterialTheme.colorScheme.primary,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            text = {
                                Text(
                                    stringResource(title),
                                    maxLines = 1,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                        )
                    }
                }
            }
            item {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LedgerSpacing.sm),
                    contentPadding = PaddingValues(horizontal = LedgerSpacing.md),
                    pageSpacing = LedgerSpacing.sm,
                    verticalAlignment = Alignment.Top,
                ) { page ->
                    // 所有分页同一高度，左右切换时页面不跳动。
                    val pageModifier = Modifier.fillMaxWidth().height(ChartPageHeight)
                    when (page) {
                        0 -> if (chartSlices.isEmpty()) {
                            EmptyChartPanel(
                                icon = Icons.Outlined.DonutLarge,
                                title = stringResource(R.string.stats_empty_month_expense),
                                subtitle = stringResource(R.string.stats_empty_breakdown_hint),
                            )
                        } else {
                            RingChartWithLegend(
                                slices = chartSlices,
                                total = state.expense,
                                currency = state.baseCurrency,
                                revealKey = state.month,
                                modifier = pageModifier,
                            )
                        }
                        1 -> if (state.trend.all { it.income == 0L && it.expense == 0L }) {
                            EmptyChartPanel(
                                icon = Icons.Outlined.BarChart,
                                title = stringResource(R.string.stats_empty_trend),
                                subtitle = stringResource(R.string.stats_empty_trend_hint),
                            )
                        } else {
                            IncomeExpenseTrendChart(
                                trend = state.trend,
                                viewedMonth = state.month,
                                currency = state.baseCurrency,
                                modifier = pageModifier,
                            )
                        }
                        2 -> {
                            val daily = state.dailyComparison
                            when {
                                daily == null || daily.elapsedDays <= 0 -> EmptyChartPanel(
                                    icon = Icons.AutoMirrored.Outlined.ShowChart,
                                    title = stringResource(R.string.stats_month_not_started),
                                    subtitle = stringResource(R.string.stats_month_not_started_hint),
                                )
                                daily.total == 0L && daily.previousTotal == 0L -> EmptyChartPanel(
                                    icon = Icons.AutoMirrored.Outlined.ShowChart,
                                    title = stringResource(R.string.stats_empty_month_expense),
                                    subtitle = stringResource(R.string.stats_empty_daily_hint),
                                )
                                else -> DailySpendingChart(
                                    comparison = daily,
                                    currency = state.baseCurrency,
                                    modifier = pageModifier,
                                )
                            }
                        }
                        else -> if (state.expense == 0L && state.previousExpense == 0L) {
                            EmptyChartPanel(
                                icon = Icons.Outlined.SwapVert,
                                title = stringResource(R.string.stats_empty_changes),
                                subtitle = stringResource(R.string.stats_empty_changes_hint),
                            )
                        } else {
                            CategoryChangeChart(
                                rows = changeRows,
                                currentTotal = state.expense,
                                previousTotal = state.previousExpense,
                                currency = state.baseCurrency,
                                revealKey = state.month,
                                modifier = pageModifier,
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    "${pagerState.currentPage + 1} / ${STATISTICS_CHART_TABS.size}",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LedgerSpacing.xs),
                    style = LedgerNumerals.of(MaterialTheme.typography.labelSmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            item { SectionHeader(stringResource(R.string.stats_category_details), Modifier.padding(top = LedgerSpacing.md)) }
            if (state.expenseGroups.isEmpty()) {
                item {
                    PlainNoteCard(
                        stringResource(
                            if (state.expense > 0L) R.string.stats_expense_unlinked else R.string.stats_no_category_expense,
                        ),
                    )
                }
            } else {
                // 只列一级分类；点按有子分类的一级分类，在其下方展开子分类明细。
                val count = state.expenseGroups.size
                val reserveChevron = state.expenseGroups.any { it.children.isNotEmpty() }
                itemsIndexed(state.expenseGroups, key = { _, group -> group.category.id }) { index, group ->
                    val id = group.category.id
                    val expanded = id in expandedGroups
                    LedgerGroupItem(
                        index = index,
                        count = count,
                        modifier = Modifier.padding(horizontal = LedgerSpacing.md),
                    ) {
                        CategoryGroupRow(
                            group = group,
                            currency = state.baseCurrency,
                            expanded = expanded,
                            reserveChevron = reserveChevron,
                            onToggle = {
                                hapticLight()
                                expandedGroups = if (expanded) expandedGroups - id else expandedGroups + id
                            },
                        )
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.stats_budgets), Modifier.padding(top = LedgerSpacing.lg)) }
            if (state.budgets.isEmpty()) {
                item { PlainNoteCard(stringResource(R.string.stats_no_budget)) }
            } else {
                val count = state.budgets.size
                itemsIndexed(state.budgets, key = { _, b -> b.budget.id }) { index, b ->
                    LedgerGroupItem(
                        index = index,
                        count = count,
                        modifier = Modifier.padding(horizontal = LedgerSpacing.md),
                    ) {
                        BudgetRow(
                            b = b,
                            categoryName = b.budget.categoryId?.let { state.categoryNames[it] },
                            currency = state.baseCurrency,
                        )
                    }
                }
            }
        }
    }

    if (showMonthPicker) {
        MonthPickerSheet(
            current = selectedMonth,
            onPick = { ym ->
                vm.setMonth(ym)
                showMonthPicker = false
            },
            onDismiss = { showMonthPicker = false },
        )
    }
}

private val STATISTICS_CHART_TABS = listOf(
    R.string.stats_tab_breakdown,
    R.string.stats_tab_trend,
    R.string.stats_tab_daily,
    R.string.stats_tab_changes,
)

@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    LedgerSectionHeader(
        title = title,
        modifier = modifier.padding(start = LedgerSpacing.lg, end = LedgerSpacing.md, bottom = LedgerSpacing.xxs),
    )
}

@Composable
private fun PlainNoteCard(text: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LedgerSpacing.md),
        shape = MaterialTheme.shapes.large,
        color = cardColor(),
    ) {
        Text(
            text,
            modifier = Modifier.padding(LedgerSpacing.md),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyChartPanel(icon: ImageVector, title: String, subtitle: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(ChartPageHeight),
        shape = MaterialTheme.shapes.large,
        color = cardColor(),
        tonalElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            EmptyState(icon = icon, title = title, subtitle = subtitle)
        }
    }
}

/**
 * 分类明细中的一级分类行。有子分类支出时整行可点按，右侧箭头随展开旋转，
 * 子分类明细以展开 / 收起动画出现在下方的浅色分区中。
 */
@Composable
private fun CategoryGroupRow(
    group: CategoryGroupStat,
    currency: String,
    expanded: Boolean,
    reserveChevron: Boolean,
    onToggle: () -> Unit,
) {
    val expandable = group.children.isNotEmpty()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded && expandable) 180f else 0f,
        animationSpec = tween(EXPAND_DURATION_MS),
        label = "categoryChevron",
    )
    val actionLabel = stringResource(
        if (expanded) R.string.stats_collapse_subcategories else R.string.stats_expand_subcategories,
    )
    val stateLabel = stringResource(if (expanded) R.string.stats_state_expanded else R.string.stats_state_collapsed)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (expandable) {
                        Modifier
                            .clickable(onClickLabel = actionLabel, role = Role.Button, onClick = onToggle)
                            .semantics { stateDescription = stateLabel }
                    } else {
                        Modifier
                    },
                )
                .heightIn(min = 60.dp)
                .padding(
                    start = LedgerSpacing.md,
                    end = if (reserveChevron) LedgerSpacing.xs else LedgerSpacing.md,
                    top = 10.dp,
                    bottom = 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryBadge(
                name = group.category.name,
                type = group.category.type,
                sizeDp = 36,
                visualKey = group.category.id,
                iconKey = group.category.iconKey,
            )
            CategoryAmountColumn(
                name = group.category.name,
                amount = group.amount,
                fraction = group.fraction,
                barColor = categoryChartColor(group.category.id),
                currency = currency,
                emphasized = true,
                modifier = Modifier.weight(1f).padding(start = LedgerSpacing.sm),
            )
            if (reserveChevron) {
                Box(Modifier.width(32.dp), contentAlignment = Alignment.CenterEnd) {
                    if (expandable) {
                        Icon(
                            Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp).rotate(chevronRotation),
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = expanded && expandable,
            enter = expandVertically(tween(EXPAND_DURATION_MS), expandFrom = Alignment.Top) +
                fadeIn(tween(EXPAND_DURATION_MS)),
            exit = shrinkVertically(tween(COLLAPSE_DURATION_MS), shrinkTowards = Alignment.Top) +
                fadeOut(tween(COLLAPSE_DURATION_MS)),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = LedgerSpacing.md, end = LedgerSpacing.md, bottom = LedgerSpacing.xs),
                shape = MaterialTheme.shapes.medium,
                color = insetColor(),
            ) {
                Column(Modifier.padding(vertical = LedgerSpacing.xxs)) {
                    group.children.forEach { child ->
                        SubCategoryRow(child, parentName = group.category.name, currency = currency)
                    }
                }
            }
        }
    }
}

/** 展开后的子分类行；百分比为占所属一级分类的比例。 */
@Composable
private fun SubCategoryRow(stat: CategorySubStat, parentName: String, currency: String) {
    val name = if (stat.isDirect) stringResource(R.string.add_direct_root) else stat.category.name
    val amountText = Money.formatWithCurrency(stat.amount, currency)
    val percent = (stat.fractionOfParent * 100).toInt()
    val description = stringResource(R.string.stats_subcategory_share_cd, name, amountText, parentName, percent)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = LedgerSpacing.sm, vertical = LedgerSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryBadge(
            name = stat.category.name,
            type = stat.category.type,
            sizeDp = 28,
            visualKey = stat.category.id,
            iconKey = stat.category.iconKey,
        )
        CategoryAmountColumn(
            name = name,
            amount = stat.amount,
            fraction = stat.fractionOfParent,
            barColor = categoryChartColor(stat.category.id),
            currency = currency,
            emphasized = false,
            modifier = Modifier.weight(1f).padding(start = 10.dp),
        )
    }
}

/** 名称 + 金额一行，下方为占比进度条与百分比。 */
@Composable
private fun CategoryAmountColumn(
    name: String,
    amount: Long,
    fraction: Float,
    barColor: Color,
    currency: String,
    emphasized: Boolean,
    modifier: Modifier = Modifier,
) {
    val percent = (fraction * 100).toInt()
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                modifier = Modifier.weight(1f),
                style = if (emphasized) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(LedgerSpacing.xs))
            Text(
                Money.formatWithCurrency(amount, currency),
                style = LedgerNumerals.of(
                    if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                ),
                fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(if (emphasized) 6.dp else 4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LedgerProgressBar(
                progress = fraction,
                color = barColor,
                modifier = Modifier.weight(1f),
                height = if (emphasized) 6.dp else 4.dp,
            )
            Text(
                "$percent%",
                modifier = Modifier.width(44.dp),
                style = LedgerNumerals.of(MaterialTheme.typography.labelMedium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
            )
        }
    }
}

private const val EXPAND_DURATION_MS = 240
private const val COLLAPSE_DURATION_MS = 200

@Composable
private fun BudgetRow(b: BudgetProgress, categoryName: String?, currency: String) {
    val pct = b.permille?.div(10) ?: 0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LedgerSpacing.md, vertical = LedgerSpacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                categoryName ?: stringResource(R.string.stats_total_budget),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$pct%",
                style = LedgerNumerals.of(MaterialTheme.typography.titleSmall),
                fontWeight = FontWeight.SemiBold,
                color = budgetColor(b.permille, MaterialTheme.colorScheme.onSurface),
            )
        }
        Spacer(Modifier.height(8.dp))
        LedgerProgressBar(
            progress = ((b.permille ?: 0).coerceAtMost(1000)) / 1000f,
            color = budgetColor(b.permille, MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "${Money.formatWithCurrency(b.spent, currency)} / ${Money.formatWithCurrency(b.budget.amount, currency)}",
            style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
