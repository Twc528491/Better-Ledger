package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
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
import io.github.twc528491.betterledger.data.repository.BudgetProgress
import io.github.twc528491.betterledger.domain.calc.BudgetCarryOver
import io.github.twc528491.betterledger.domain.calc.CategoryTree
import io.github.twc528491.betterledger.domain.model.Budget
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.ui.common.AmountDraft
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.CategoryChipBadge
import io.github.twc528491.betterledger.ui.common.ChipRole
import io.github.twc528491.betterledger.ui.common.ChoiceChip
import io.github.twc528491.betterledger.ui.common.EditSheet
import io.github.twc528491.betterledger.ui.common.EditSheetState
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.LedgerGroupLabel
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerProgressBar
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.MonthPickerSheet
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.SheetAmountField
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.budgetColor
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.wholeAmountText
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.userMessage
import io.github.twc528491.betterledger.viewmodel.BudgetsViewModel
import java.time.YearMonth
import kotlin.math.abs
import kotlinx.coroutines.launch

/** “添加分类预算”先列出的一级分类个数，其余点“更多”。 */
private const val SHORT_ADD_COUNT = 10

/** 正在编辑的一项预算；账本、月份、币种以打开面板时为准。[category] 为 null 是总预算。 */
private class BudgetEdit(val ledgerId: String, val month: String, val currency: String, val category: Category?, val budget: Budget?)

/** 预算：总预算、已设的分类预算和还没设的分类；右上角切换月份。 */
@Composable
fun BudgetsScreen(container: AppContainer, navController: NavHostController) {
    val vm: BudgetsViewModel = viewModel {
        BudgetsViewModel(container.ledgerRepository, container.budgetRepository, container.categoryRepository)
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val repository = container.budgetRepository
    val undo = rememberUndoRunner()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<BudgetEdit?>(null) }
    var pickingMonth by remember { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var carrying by remember { mutableStateOf(false) }
    val month = remember(state.month) { runCatching { YearMonth.parse(state.month) }.getOrNull() }

    val budgets = remember(state.budgets) { state.budgets.associateBy { it.categoryId } }
    // 本月已用多少；预算 ID → 执行情况。
    val usage by produceState(emptyMap<String, BudgetProgress>(), state.budgets) {
        value = state.budgets.firstOrNull()
            ?.let { any -> repository.progressForMonth(any.ledgerId, YearMonth.parse(any.month)).associateBy { it.budget.id } }
            .orEmpty()
    }
    val open = { category: Category? ->
        state.ledger?.let { editing = BudgetEdit(it.id, state.month, it.baseCurrency, category, budgets[category?.id]) }
        Unit
    }

    LedgerSubPage(
        title = stringResource(R.string.set_budgets_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = state.ledger != null && month != null,
        actions = { if (month != null) MonthActions(month, vm::previousMonth, vm::nextMonth) { pickingMonth = true } },
    ) {
        item(key = "total") {
            val total = budgets[null]
            TotalBudget(total, total?.let { usage[it.id] }) { open(null) }
        }
        state.carryOver?.let { source ->
            item(key = "carry-over") {
                CarryOverRow(source) {
                    if (!carrying) {
                        carrying = true
                        scope.launch {
                            vm.carryOver().onFailure { undo.show(it.userMessage(context, R.string.set_budget_carry_over_failed)) }
                            carrying = false
                        }
                    }
                }
            }
        }
        val rows = state.categories.flatMap { node -> listOf(node.root to null) + node.children.map { it to node.root } }
        val set = rows.filter { (category, _) -> category.id in budgets }
        if (set.isNotEmpty()) {
            item(key = "set-label") {
                GroupDivider(Modifier.padding(top = 6.dp))
                LedgerGroupLabel(stringResource(R.string.set_budget_category_section))
            }
            items(set, key = { (category, _) -> category.id }) { (category, root) ->
                val budget = budgets.getValue(category.id)
                CategoryBudgetRow(category, root, budget, usage[budget.id]) { open(category) }
            }
        }
        val addable = addableCategories(state.categories, budgets.keys, showAll)
        // 一级分类都设过时短列表是空的，仍要留着“更多”，否则没法给二级分类设预算。
        val total = addableCategories(state.categories, budgets.keys, true).size
        if (total > 0) {
            item(key = "add") {
                GroupDivider(Modifier.padding(top = 6.dp))
                LedgerGroupLabel(stringResource(R.string.set_budget_add_section))
                AddBudgetChips(addable, hasMore = !showAll && total > addable.size, open) {
                    showAll = true
                }
            }
        }
    }

    if (pickingMonth && month != null) {
        MonthPickerSheet(
            current = month,
            onPick = {
                pickingMonth = false
                vm.setMonth(it)
            },
            onDismiss = { pickingMonth = false },
        )
    }
    editing?.let { edit ->
        val sheet = rememberEditSheetState(edit)
        val name = edit.category?.let { category ->
            state.categories.firstOrNull { it.root.id == category.parentId }?.let { categoryPath(category, it.root) } ?: category.name
        } ?: stringResource(R.string.set_budget_monthly_total)
        BudgetSheet(
            edit = edit,
            title = name,
            state = sheet,
            save = { minor -> repository.setBudget(edit.ledgerId, edit.month, edit.category?.id, minor, edit.currency) },
            onDismiss = { editing = null },
            onDelete = edit.budget?.let { budget ->
                { onFailed ->
                    undo.run(
                        action = { repository.deleteBudget(budget.ledgerId, budget.month, budget.categoryId) },
                        undo = { repository.restoreBudget(budget) },
                        message = { context.getString(R.string.undo_budget_deleted, name) },
                        failed = R.string.set_delete_failed,
                        onDone = sheet::close,
                        onFailed = onFailed,
                    )
                }
            },
        )
    }
}

/** 还没设预算的支出分类。[all] 为 false 时只有排序靠前的一级；展开后每个一级后面跟着它的二级。 */
internal fun addableCategories(nodes: List<CategoryTree.Node>, set: Set<String?>, all: Boolean): List<Pair<Category, Category?>> {
    val usable = nodes.filterNot { it.root.isArchived }
    return if (all) {
        usable.flatMap { node -> listOf(node.root to null) + node.children.filterNot { it.isArchived }.map { it to node.root } }
            .filter { (category, _) -> category.id !in set }
    } else {
        usable.filter { it.root.id !in set }.take(SHORT_ADD_COUNT).map { it.root to null }
    }
}

/** 二级分类写成“餐饮 / 午餐”。 */
@Composable
internal fun categoryPath(category: Category, root: Category?): String =
    if (root == null) category.name else stringResource(R.string.category_path, root.name, category.name)

/** “‹ 12月 ›”：三部分都可点；不是今年时带年份。 */
@Composable
private fun MonthActions(month: YearMonth, onPrevious: () -> Unit, onNext: () -> Unit, onPick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val label = if (month.year == YearMonth.now().year) DateLabels.month(month.monthValue, locale) else DateLabels.yearMonth(month, locale)
    PageAction(LedgerIcons.ChevronLeft, stringResource(R.string.set_budget_prev_month), onClick = onPrevious)
    Box(
        Modifier
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.set_budget_pick_month), onClick = onPick)
            .heightIn(min = 48.dp).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), fontWeight = FontWeight.Medium, maxLines = 1)
    }
    PageAction(LedgerIcons.ChevronRight, stringResource(R.string.set_budget_next_month), onClick = onNext)
}

@Composable
private fun TotalBudget(budget: Budget?, progress: BudgetProgress?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = PageMargin, vertical = 8.dp)) {
        Text(
            stringResource(R.string.set_budget_monthly_total),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (budget == null) {
            Text(
                stringResource(R.string.set_budget_set_total),
                Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            BigAmount(budget.amount, budget.currency, fontSize = 44.sp)
            BudgetBar(progress, Modifier.padding(top = 10.dp))
            if (progress != null) {
                FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    UsageText(stringResource(R.string.set_budget_spent, amountText(progress.spent)))
                    UsageText(leftText(budget, progress), over = progress.spent > budget.amount)
                }
            }
        }
    }
}

@Composable
private fun CategoryBudgetRow(category: Category, root: Category?, budget: Budget, progress: BudgetProgress?, onClick: () -> Unit) {
    val name = categoryPath(category, root).let { if (category.isArchived) stringResource(R.string.name_deleted, it) else it }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 66.dp)
            .padding(horizontal = PageMargin, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryBadge(category.name, category.type, visualKey = category.id, iconKey = category.iconKey)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(name, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    wholeAmountText(budget.amount),
                    style = LedgerNumerals.of(MaterialTheme.typography.bodyLarge),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            BudgetBar(progress, Modifier.padding(vertical = 4.dp))
            if (progress != null) {
                val over = progress.spent > budget.amount
                UsageText(
                    if (over) leftText(budget, progress)
                    else stringResource(R.string.set_budget_spent_left, amountText(progress.spent), amountText(budget.amount - progress.spent)),
                    over = over,
                )
            }
        }
    }
}

@Composable
private fun leftText(budget: Budget, progress: BudgetProgress): String {
    val left = budget.amount - progress.spent
    return stringResource(if (left < 0) R.string.set_budget_over else R.string.set_budget_left, amountText(abs(left)))
}

@Composable
private fun BudgetBar(progress: BudgetProgress?, modifier: Modifier = Modifier) = LedgerProgressBar(
    progress = (progress?.permille ?: 0) / 1000f,
    color = budgetColor(progress?.permille, MaterialTheme.colorScheme.primary),
    modifier = modifier,
    height = 4.dp,
)

@Composable
private fun UsageText(text: String, over: Boolean = false) = Text(
    text,
    style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
    color = if (over) overspendColor() else MaterialTheme.colorScheme.onSurfaceVariant,
)

/** 本月还没有预算时提供：一次复制最近一个设置过预算的月份，之后仍可单独修改。 */
@Composable
private fun CarryOverRow(source: BudgetCarryOver.Source, onClick: () -> Unit) {
    val month = YearMonth.parse(source.month)
    val locale = LocalConfiguration.current.locales[0]
    val label = if (month.year == YearMonth.now().year) DateLabels.month(month.monthValue, locale) else DateLabels.yearMonth(month, locale)
    val total = source.budgets.firstOrNull { it.categoryId == null }
    val categoryCount = source.budgets.count { it.categoryId != null }
    PageRow(
        title = stringResource(R.string.set_budget_carry_over, label),
        titleColor = MaterialTheme.colorScheme.primary,
        subtitle = listOfNotNull(
            total?.let { stringResource(R.string.set_budget_carry_over_total, wholeAmountText(it.amount)) },
            if (categoryCount > 0) pluralStringResource(R.plurals.set_budget_carry_over_categories, categoryCount, categoryCount) else null,
        ).joinToString(" · "),
        onClick = onClick,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddBudgetChips(categories: List<Pair<Category, Category?>>, hasMore: Boolean, onPick: (Category) -> Unit, onMore: () -> Unit) {
    FlowRow(Modifier.padding(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { (category, root) ->
            ChoiceChip(
                categoryPath(category, root),
                onClick = { onPick(category) },
                role = ChipRole.BUTTON,
                leading = { CategoryChipBadge(category.name, category.type, category.id, category.iconKey) },
            )
        }
        if (hasMore) ChoiceChip(stringResource(R.string.action_more), onMore, role = ChipRole.BUTTON)
    }
}

@Composable
private fun BudgetSheet(
    edit: BudgetEdit,
    title: String,
    state: EditSheetState,
    save: suspend (Long) -> Result<*>,
    onDismiss: () -> Unit,
    onDelete: ((onFailed: (String) -> Unit) -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val original = remember(edit) { AmountDraft.of(edit.budget?.amount) }
    var text by remember(edit) { mutableStateOf(original) }
    var error by remember(edit) { mutableStateOf<String?>(null) }
    var busy by remember(edit) { mutableStateOf(false) }
    val minor = AmountDraft.minorOf(text)
    EditSheet(
        title = title,
        dirty = minor != edit.budget?.amount && text != original,
        busy = busy,
        canSave = minor != null && minor > 0,
        state = state,
        onDismiss = onDismiss,
        action = onDelete?.let { delete ->
            SheetHeaderAction(stringResource(R.string.action_delete), danger = true) { delete { error = it } }
        },
        onSave = {
            if (minor != null) {
                busy = true
                scope.launch {
                    save(minor).onSuccess { state.close() }.onFailure {
                        error = it.userMessage(context, R.string.set_save_failed)
                        busy = false
                    }
                }
            }
        },
    ) {
        SheetAmountField(
            label = stringResource(R.string.set_budget_amount),
            value = text,
            onValueChange = {
                text = it
                error = null
            },
            currency = edit.currency,
            error = error,
            autoFocus = true,
            enabled = !busy,
        )
    }
}
