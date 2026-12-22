package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.BudgetProgress
import io.github.twc528491.betterledger.domain.calc.BudgetCarryOver
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.LedgerGroupItem
import io.github.twc528491.betterledger.ui.common.LedgerListRow
import io.github.twc528491.betterledger.ui.common.LedgerSectionHeader
import io.github.twc528491.betterledger.ui.common.MoneyText
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.budgetColor
import io.github.twc528491.betterledger.ui.common.rememberHapticConfirm
import io.github.twc528491.betterledger.ui.common.rememberHapticDelete
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.rememberHapticReject
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.BudgetsViewModel
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsScreen(container: AppContainer, navController: NavHostController) {
    val vm: BudgetsViewModel = viewModel {
        BudgetsViewModel(container.ledgerRepository, container.budgetRepository, container.categoryRepository)
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    var editingCategoryId by remember { mutableStateOf<String?>(null) }
    var editingTotal by remember { mutableStateOf(false) }
    val hapticLight = rememberHapticLight()
    val hapticNavigation = rememberHapticNavigation()
    val hapticConfirm = rememberHapticConfirm()
    val hapticDelete = rememberHapticDelete()
    val hapticReject = rememberHapticReject()

    // 一级分类后紧跟其子分类，子分类缩进显示。
    val rows = remember(state.categories) {
        state.categories.flatMap { node -> listOf(node.root to false) + node.children.map { it to true } }
    }
    val categoryNames = remember(rows) { rows.associate { (category, _) -> category.id to category.name } }

    // 各预算本月已用多少；预算 ID → 执行情况。
    val usage by produceState(emptyMap<String, BudgetProgress>(), state.budgets) {
        value = state.budgets.firstOrNull()?.let { any ->
            container.budgetRepository.progressForMonth(any.ledgerId, YearMonth.parse(any.month)).associateBy { it.budget.id }
        }.orEmpty()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val locale = LocalConfiguration.current.locales[0]
                    val monthLabel = runCatching { java.time.YearMonth.parse(state.month) }.getOrNull()
                        ?.let { DateLabels.yearMonth(it, locale) }
                    Text(
                        if (monthLabel != null) {
                            stringResource(R.string.set_budgets_title_month, monthLabel)
                        } else {
                            stringResource(R.string.set_budgets_title)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        hapticNavigation()
                        navController.popBackStack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = {
                        hapticLight()
                        vm.previousMonth()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.set_budget_prev_month))
                    }
                    IconButton(onClick = {
                        hapticLight()
                        vm.nextMonth()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.set_budget_next_month))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                start = LedgerSpacing.md,
                top = LedgerSpacing.xs,
                end = LedgerSpacing.md,
                bottom = LedgerSpacing.xl,
            ),
        ) {
            item {
                val total = state.budgets.firstOrNull { it.categoryId == null }
                Surface(
                    onClick = {
                        hapticNavigation()
                        editingTotal = true
                    },
                    shape = MaterialTheme.shapes.large,
                    color = Color.Transparent,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = LedgerSpacing.xs, vertical = LedgerSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.set_budget_monthly_total),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (total != null) {
                                BigAmount(total.amount, total.currency, fontSize = 40.sp)
                                BudgetUsage(usage[total.id], Modifier.padding(top = LedgerSpacing.xxs))
                            } else {
                                Text(
                                    stringResource(R.string.set_budget_not_set),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
            state.carryOver?.let { source ->
                item {
                    CarryOverCard(source) {
                        vm.carryOver { result ->
                            result.onSuccess { hapticConfirm() }.onFailure { hapticReject() }
                        }
                    }
                }
            }
            item {
                LedgerSectionHeader(
                    title = stringResource(R.string.set_budget_category_section),
                    modifier = Modifier.padding(start = LedgerSpacing.xxs, top = LedgerSpacing.lg, bottom = LedgerSpacing.xxs),
                )
            }
            val count = rows.size
            itemsIndexed(rows, key = { _, (cat, _) -> cat.id }) { index, (cat, isChild) ->
                val budget = state.budgets.firstOrNull { it.categoryId == cat.id }
                LedgerGroupItem(index = index, count = count) {
                    LedgerListRow(
                        title = cat.name,
                        modifier = Modifier.padding(start = if (isChild) LedgerSpacing.xl else 0.dp),
                        leading = {
                            CategoryBadge(
                                name = cat.name,
                                type = cat.type,
                                sizeDp = if (isChild) 28 else 36,
                                visualKey = cat.id,
                                iconKey = cat.iconKey,
                            )
                        },
                        trailing = {
                            if (budget != null) {
                                Column(horizontalAlignment = Alignment.End) {
                                    MoneyText(text = Money.formatMinor(budget.amount))
                                    BudgetUsage(usage[budget.id])
                                }
                            } else {
                                Text(
                                    stringResource(R.string.set_budget_not_set),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            hapticNavigation()
                            editingCategoryId = cat.id
                        },
                    )
                }
            }
        }
    }

    if (editingTotal) {
        BudgetAmountDialog(
            title = stringResource(R.string.set_budget_monthly_total),
            initial = state.budgets.firstOrNull { it.categoryId == null }?.amount,
            onConfirm = { minor ->
                vm.setBudget(null, minor) { result ->
                    result.onSuccess {
                        hapticConfirm()
                        editingTotal = false
                    }.onFailure { hapticReject() }
                }
            },
            onDelete = {
                vm.deleteBudget(null) { result ->
                    result.onSuccess {
                        hapticDelete()
                        editingTotal = false
                    }.onFailure { hapticReject() }
                }
            },
            onDismiss = {
                editingTotal = false
            },
        )
    }

    editingCategoryId?.let { catId ->
        if (catId.isNotEmpty()) {
            BudgetAmountDialog(
                title = stringResource(R.string.set_budget_category_title, categoryNames[catId] ?: ""),
                initial = state.budgets.firstOrNull { it.categoryId == catId }?.amount,
                onConfirm = { minor ->
                    vm.setBudget(catId, minor) { result ->
                        result.onSuccess {
                            hapticConfirm()
                            editingCategoryId = null
                        }.onFailure { hapticReject() }
                    }
                },
                onDelete = {
                vm.deleteBudget(catId) { result ->
                    result.onSuccess {
                        hapticDelete()
                        editingCategoryId = null
                        }.onFailure { hapticReject() }
                    }
                },
                onDismiss = {
                    editingCategoryId = null
                },
            )
        }
    }
}

/** 本月已用的金额与百分比；统计页只提示快用完的分类，完整的执行情况在这里看。 */
@Composable
private fun BudgetUsage(progress: BudgetProgress?, modifier: Modifier = Modifier) {
    val permille = progress?.permille ?: return
    Text(
        stringResource(R.string.set_budget_used, amountText(progress.spent), permille / 10),
        modifier,
        style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
        color = budgetColor(permille, MaterialTheme.colorScheme.onSurfaceVariant),
        maxLines = 1,
    )
}

/** 本月还没有预算时提供：一次复制最近一个设置过预算的月份，之后仍可单独修改。 */
@Composable
private fun CarryOverCard(source: BudgetCarryOver.Source, onClick: () -> Unit) {
    val month = DateLabels.yearMonth(java.time.YearMonth.parse(source.month), LocalConfiguration.current.locales[0])
    val total = source.budgets.firstOrNull { it.categoryId == null }
    val categoryCount = source.budgets.count { it.categoryId != null }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().padding(top = LedgerSpacing.sm),
    ) {
        Column(Modifier.padding(horizontal = LedgerSpacing.md, vertical = LedgerSpacing.sm)) {
            Text(stringResource(R.string.set_budget_carry_over, month), style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(
                    total?.let { stringResource(R.string.set_budget_carry_over_total, Money.formatWithCurrency(it.amount, it.currency)) },
                    if (categoryCount > 0) {
                        pluralStringResource(R.plurals.set_budget_carry_over_categories, categoryCount, categoryCount)
                    } else {
                        null
                    },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun BudgetAmountDialog(
    title: String,
    initial: Long?,
    onConfirm: (Long) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial?.let { Money.formatMinor(it) } ?: "") }
    val hapticReject = rememberHapticReject()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.set_budget_amount)) },
                    singleLine = true,
                )
                if (initial != null) {
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.set_budget_delete)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val minor = Money.parseToMinor(text)
                if (minor != null && minor > 0) {
                    onConfirm(minor)
                } else {
                    hapticReject()
                }
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
