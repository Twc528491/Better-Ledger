package io.github.twc528491.betterledger.ui.transaction

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.calc.CategoryTree
import io.github.twc528491.betterledger.domain.calc.TransactionFilter
import io.github.twc528491.betterledger.domain.calc.transactionType
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.CategoryChipBadge
import io.github.twc528491.betterledger.ui.common.ChoiceChip
import io.github.twc528491.betterledger.ui.common.PrimaryButton
import io.github.twc528491.betterledger.ui.common.SegmentedControl
import io.github.twc528491.betterledger.ui.common.SheetDragHandle
import io.github.twc528491.betterledger.ui.common.SheetTitle
import io.github.twc528491.betterledger.ui.common.transactionTypeLabel
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import io.github.twc528491.betterledger.viewmodel.TransactionsUiState

/**
 * 账单筛选面板。分类分两步选：先列一级分类（收入 / 支出分组，默认只列当前范围内有账单的），
 * 选中后才在其下列出子分类；只选一级分类时包含全部子分类。条件即时生效，底部按钮显示结果笔数。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionFilterSheet(
    state: TransactionsUiState,
    onType: (TransactionType?) -> Unit,
    onCategory: (String?) -> Unit,
    onAccount: (String?) -> Unit,
    onTag: (String?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val filter = state.filter
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { SheetDragHandle() },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SheetTitle(stringResource(R.string.action_filter), Modifier.weight(1f))
            if (filter.hasConditions) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.tx_filter_clear_all)) }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = LedgerSpacing.xs, bottom = LedgerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.lg),
        ) {
            val types = listOf(null) + TransactionType.entries
            SegmentedControl(
                types.map { type -> type?.let { transactionTypeLabel(it) } ?: stringResource(R.string.tx_filter_all) },
                selected = types.indexOf(filter.type),
            ) { onType(types[it]) }
            if (filter.type != TransactionType.TRANSFER) {
                CategoryFilterSection(state, onCategory)
            }
            val accounts = state.accounts.filter {
                !it.isArchived || it.id in state.usedAccountIds || it.id == filter.accountId
            }
            if (accounts.size > 1) {
                FilterSection(stringResource(R.string.tx_filter_account)) {
                    OptionChips(accounts.map { it.id to it.name }, filter.accountId, onAccount)
                }
            }
            val tags = state.tags.filter { !it.isArchived || it.id == filter.tagId }
            if (tags.isNotEmpty()) {
                FilterSection(stringResource(R.string.tx_filter_tag)) {
                    OptionChips(tags.map { it.id to it.name }, filter.tagId, onTag)
                }
            }
        }
        val count = state.transactions.size
        PrimaryButton(
            pluralStringResource(R.plurals.tx_filter_show, count, count),
            onDismiss,
            Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp).fillMaxWidth().heightIn(min = 52.dp),
        )
    }
}

@Composable
private fun FilterSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            Modifier.padding(bottom = 2.dp).semantics { heading() },
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

/** 单选条件：再次点按已选项即取消，不另设“全部”。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionChips(options: List<Pair<String, String>>, selectedId: String?, onSelect: (String?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
        options.forEach { (id, label) -> ChoiceChip(label, { onSelect(id.takeIf { it != selectedId }) }, selected = id == selectedId) }
    }
}

@Composable
private fun CategoryFilterSection(state: TransactionsUiState, onCategory: (String?) -> Unit) {
    val filter = state.filter
    var showAll by rememberSaveable { mutableStateOf(false) }
    val keepIds = remember(state.usedCategoryIds, filter.categoryId) {
        state.usedCategoryIds + setOfNotNull(filter.categoryId)
    }
    val groups = remember(state.categories, filter.type, keepIds) {
        CategoryType.entries
            .filter { filter.type == null || it.transactionType == filter.type }
            .associateWith { CategoryTree.build(state.categories, it, keepIds) }
    }
    // 默认只列当前范围内有账单的一级分类；其余收在“更多分类”里。
    fun CategoryTree.Node.isUsed() = root.id in keepIds || children.any { it.id in keepIds }
    val hasHidden = groups.values.any { nodes -> nodes.any { !it.isUsed() } }

    Column(modifier = Modifier.animateContentSize(tween(200))) {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.md)) {
            groups.forEach { (type, nodes) ->
                val shown = if (showAll) nodes else nodes.filter { it.isUsed() }
                if (shown.isNotEmpty()) {
                    FilterSection(
                        stringResource(
                            if (type == CategoryType.EXPENSE) R.string.tx_filter_expense_category
                            else R.string.tx_filter_income_category,
                        ),
                    ) {
                        CategoryGroupChips(shown, filter.categoryId, onCategory)
                    }
                }
            }
        }
        if (hasHidden) {
            TextButton(onClick = { showAll = !showAll }, modifier = Modifier.offset(x = (-12).dp)) {
                Text(stringResource(if (showAll) R.string.tx_filter_fewer_categories else R.string.tx_filter_more_categories))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryGroupChips(
    nodes: List<CategoryTree.Node>,
    selectedId: String?,
    onCategory: (String?) -> Unit,
) {
    val selectedNode = nodes.firstOrNull { node ->
        node.root.id == selectedId || node.children.any { it.id == selectedId }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
        nodes.forEach { node ->
            val selected = node === selectedNode
            val root = node.root
            ChoiceChip(
                root.name,
                onClick = { onCategory(root.id.takeIf { !selected }) },
                selected = selected,
                leading = { CategoryChipBadge(root.name, root.type, root.id, root.iconKey) },
            )
        }
    }
    if (selectedNode != null && selectedNode.children.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Text(
                stringResource(R.string.tx_filter_subcategory, selectedNode.root.name),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
                ChoiceChip(
                    stringResource(R.string.tx_filter_all),
                    onClick = { onCategory(selectedNode.root.id) },
                    selected = selectedId == selectedNode.root.id,
                )
                selectedNode.children.forEach { child ->
                    ChoiceChip(child.name, onClick = { onCategory(child.id) }, selected = selectedId == child.id)
                }
            }
        }
    }
}

/** 列表上方的条件摘要，如“餐饮 / 早餐 · 支付宝”。 */
@Composable
internal fun filterSummary(state: TransactionsUiState): String {
    val filter: TransactionFilter = state.filter
    return listOfNotNull(
        // 分类已经说明了收支类型，不再重复。
        filter.type?.takeIf { filter.categoryId == null }?.let { transactionTypeLabel(it) },
        CategorySelection.label(state.categories, filter.categoryId),
        state.accounts.firstOrNull { it.id == filter.accountId }?.name,
        state.tags.firstOrNull { it.id == filter.tagId }?.name,
    ).joinToString(" · ")
}
