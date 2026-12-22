package io.github.twc528491.betterledger.ui.transaction

import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.LedgerButton
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.calc.CategoryTree
import io.github.twc528491.betterledger.domain.calc.TransactionFilter
import io.github.twc528491.betterledger.domain.calc.transactionType
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.amountColor
import io.github.twc528491.betterledger.ui.common.categoryIconColor
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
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
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = LedgerSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.action_filter),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (filter.hasConditions) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.tx_filter_clear_all)) }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = LedgerSpacing.xs, bottom = LedgerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.lg),
        ) {
            TypeFilterSwitcher(filter.type, onType)
            if (filter.type != TransactionType.TRANSFER) {
                CategoryFilterSection(state, onCategory)
            }
            val accounts = state.accounts.filter {
                !it.isArchived || it.id in state.usedAccountIds || it.id == filter.accountId
            }
            if (accounts.size > 1) {
                FilterSection(stringResource(R.string.tx_filter_account)) {
                    ChoiceChips(accounts.map { it.id to it.name }, filter.accountId, onAccount)
                }
            }
            val tags = state.tags.filter { !it.isArchived || it.id == filter.tagId }
            if (tags.isNotEmpty()) {
                FilterSection(stringResource(R.string.tx_filter_tag)) {
                    ChoiceChips(tags.map { it.id to it.name }, filter.tagId, onTag)
                }
            }
        }
        val count = state.transactions.size
        LedgerButton(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = LedgerSpacing.xs, bottom = LedgerSpacing.md)
                .height(48.dp),
        ) {
            Text(pluralStringResource(R.plurals.tx_filter_show, count, count))
        }
    }
}

@Composable
private fun FilterSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = LedgerSpacing.xxs),
        )
        content()
    }
}

/** 单选条件：再次点按已选项即取消，不另设“全部”。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(options: List<Pair<String, String>>, selectedId: String?, onSelect: (String?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
        options.forEach { (id, label) -> ChoiceChip(label, id == selectedId) { onSelect(id.takeIf { it != selectedId }) } }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    leadingIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val hapticLight = rememberHapticLight()
    FilterChip(
        selected = selected,
        onClick = {
            hapticLight()
            onClick()
        },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = leadingIcon,
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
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
            TextButton(onClick = { showAll = !showAll }) {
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
            ChoiceChip(
                label = node.root.name,
                selected = selected,
                leadingIcon = { CategoryChipIcon(node.root) },
            ) { onCategory(node.root.id.takeIf { !selected }) }
        }
    }
    if (selectedNode != null && selectedNode.children.isNotEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = LedgerSpacing.xs)
                .background(fillColor(), MaterialTheme.shapes.medium)
                .padding(horizontal = LedgerSpacing.sm, vertical = LedgerSpacing.xs),
        ) {
            Text(
                stringResource(R.string.tx_filter_subcategory, selectedNode.root.name),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
                ChoiceChip(
                    label = stringResource(R.string.tx_filter_all),
                    selected = selectedId == selectedNode.root.id,
                ) { onCategory(selectedNode.root.id) }
                selectedNode.children.forEach { child ->
                    ChoiceChip(label = child.name, selected = selectedId == child.id) { onCategory(child.id) }
                }
            }
        }
    }
}

@Composable
private fun CategoryChipIcon(category: Category) {
    Icon(
        CategoryVisuals.iconFor(category.name, category.type, category.iconKey),
        contentDescription = null,
        tint = categoryIconColor(category.id),
        modifier = Modifier.size(FilterChipDefaults.IconSize),
    )
}

/** 全部 / 支出 / 收入 / 转账：等宽胶囊切换，与记一笔顶栏的类型切换同一样式。 */
@Composable
private fun TypeFilterSwitcher(selected: TransactionType?, onSelect: (TransactionType?) -> Unit) {
    val hapticLight = rememberHapticLight()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(fillColor(), CircleShape)
            .padding(3.dp)
            .selectableGroup(),
    ) {
        (listOf(null) + TransactionType.entries).forEach { type ->
            val isSelected = type == selected
            val container by animateColorAsState(
                if (isSelected) MaterialTheme.colorScheme.surfaceContainerLowest else Color.Transparent,
                animationSpec = tween(160),
                label = "filter-type-bg",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .background(container, CircleShape)
                    .selectable(selected = isSelected, role = Role.Tab) {
                        hapticLight()
                        onSelect(type)
                    },
                contentAlignment = Alignment.Center,
            ) {
                val style = MaterialTheme.typography.labelLarge
                // 英文加大字体时四等分放不下，自动缩小字号而不是截断。
                BasicText(
                    type?.let { transactionTypeLabel(it) } ?: stringResource(R.string.tx_filter_all),
                    modifier = Modifier.padding(horizontal = LedgerSpacing.xxs),
                    style = style.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = when {
                            !isSelected -> MaterialTheme.colorScheme.onSurfaceVariant
                            type == null -> MaterialTheme.colorScheme.onSurface
                            else -> amountColor(type)
                        },
                    ),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                )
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
