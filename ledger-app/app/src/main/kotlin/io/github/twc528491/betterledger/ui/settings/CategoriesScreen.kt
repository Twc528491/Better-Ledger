package io.github.twc528491.betterledger.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.CategoryPurgePlan
import io.github.twc528491.betterledger.domain.calc.PurgeRules
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.CategoryChipBadge
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.PageTextAction
import io.github.twc528491.betterledger.ui.common.RemovedRow
import io.github.twc528491.betterledger.ui.common.RowIcon
import io.github.twc528491.betterledger.ui.common.SegmentedControl
import io.github.twc528491.betterledger.ui.common.SheetLabel
import io.github.twc528491.betterledger.ui.common.categoryTypeLabel
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.removedGroup
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.userMessage
import io.github.twc528491.betterledger.viewmodel.CategoriesViewModel
import kotlinx.coroutines.launch

/** 分类：点开编辑名称、图标和二级分类；顶栏的排序按钮进入排序状态；已删除的收在页尾。 */
@Composable
fun CategoriesScreen(container: AppContainer, navController: NavHostController) {
    val vm: CategoriesViewModel = viewModel {
        CategoriesViewModel(container.ledgerRepository, container.categoryRepository)
    }
    val repository = container.categoryRepository
    val state by vm.uiState.collectAsStateWithLifecycle()
    val undo = rememberUndoRunner()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<CategoryDraft?>(null) }
    var addingChild by remember { mutableStateOf<CategoryDraft?>(null) }
    var purging by remember { mutableStateOf<Category?>(null) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var showDeleted by rememberSaveable { mutableStateOf(false) }
    var supplementing by remember { mutableStateOf(false) }

    val roots = remember(state.categories) {
        val active = state.categories.filterNot { it.isArchived }
        val children = active.groupBy { it.parentId }
        children[null].orEmpty().map { it to children[it.id].orEmpty() }
    }
    // 已删除的一级在前，它的二级紧随其后；一级仍在使用的已删除二级排在最后。
    val deleted = remember(state.categories) {
        val archived = state.categories.filter { it.isArchived }
        val grouped = archived.filter { it.parentId == null }.flatMap { root -> listOf(root) + archived.filter { it.parentId == root.id } }
        grouped + (archived - grouped.toSet())
    }

    val supplement = {
        if (!supplementing) {
            supplementing = true
            scope.launch {
                val ledgerId = state.ledgerId
                val result = if (ledgerId == null) ledgerUnavailable() else repository.supplementCommonCategories(ledgerId)
                supplementing = false
                undo.show(
                    result.fold(
                        { n ->
                            if (n == 0) context.getString(R.string.set_category_supplement_none)
                            else context.resources.getQuantityString(R.plurals.set_category_supplement_done, n, n)
                        },
                        { it.userMessage(context, R.string.set_category_supplement_failed) },
                    ),
                )
            }
        }
        Unit
    }
    val move = { category: Category, direction: Int ->
        scope.launch {
            repository.move(category.id, direction).onFailure { undo.show(it.userMessage(context, R.string.set_save_failed)) }
        }
        Unit
    }
    val save = { draft: CategoryDraft ->
        val action: suspend (String, String?) -> Result<*> = { name, iconKey ->
            val category = draft.category
            val ledgerId = state.ledgerId
            when {
                category != null -> repository.save(category.id, name, iconKey)
                ledgerId == null -> ledgerUnavailable<Unit>()
                else -> repository.addCategory(ledgerId, name, draft.type, draft.parent?.id, iconKey)
            }
        }
        action
    }
    BackHandler(enabled = sorting) { sorting = false }

    LedgerSubPage(
        title = stringResource(if (sorting) R.string.set_categories_sorting else R.string.set_categories_title),
        onBack = { if (sorting) sorting = false else navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = state.ledgerId != null,
        actions = {
            if (sorting) {
                PageTextAction(stringResource(R.string.action_done)) { sorting = false }
            } else {
                PageAction(LedgerIcons.Sort, stringResource(R.string.action_sort)) { sorting = true }
                PageAction(LedgerIcons.Add, stringResource(R.string.set_category_new)) {
                    editing = CategoryDraft(null, state.type, parent = null)
                }
            }
        },
        header = {
            val types = listOf(CategoryType.EXPENSE, CategoryType.INCOME)
            SegmentedControl(
                types.map { categoryTypeLabel(it) },
                types.indexOf(state.type),
                Modifier.padding(horizontal = PageMargin).padding(bottom = 4.dp),
                visualHeight = 40.dp,
            ) { vm.setType(types[it]) }
        },
    ) {
        if (roots.isEmpty()) {
            item(key = "empty") {
                EmptyState(LedgerIcons.Categories, stringResource(R.string.set_category_empty), stringResource(R.string.set_category_empty_hint))
            }
        }
        roots.forEachIndexed { rootIndex, (root, children) ->
            item(key = root.id) {
                CategoryRow(
                    root, isChild = false, sorting = sorting,
                    canMoveUp = rootIndex > 0, canMoveDown = rootIndex < roots.lastIndex,
                    onMove = { move(root, it) },
                    onClick = { editing = CategoryDraft(root, root.type, parent = null) },
                    modifier = Modifier.animateItem().padding(top = if (rootIndex == 0) 0.dp else 6.dp),
                )
            }
            itemsIndexed(children, key = { _, child -> child.id }) { index, child ->
                CategoryRow(
                    child, isChild = true, sorting = sorting,
                    canMoveUp = index > 0, canMoveDown = index < children.lastIndex,
                    onMove = { move(child, it) },
                    onClick = { editing = CategoryDraft(child, child.type, parent = root) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (!sorting) {
            item(key = "supplement") {
                PageRow(
                    title = stringResource(R.string.set_category_supplement_button),
                    titleColor = MaterialTheme.colorScheme.primary,
                    leading = {
                        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                            RowIcon(LedgerIcons.Add, MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier.padding(top = 6.dp),
                    onClick = supplement,
                )
            }
            removedGroup(
                titleRes = R.string.group_deleted,
                items = deleted,
                expanded = showDeleted,
                onToggle = { showDeleted = !showDeleted },
                key = { it.id },
            ) { category ->
                RemovedRow(
                    name = PurgeRules.displayName(category, state.categories),
                    leading = {
                        CategoryBadge(category.name, category.type, sizeDp = 28, visualKey = category.id, iconKey = category.iconKey)
                    },
                    onRestore = {
                        undo.run(
                            action = { repository.restore(category.id) },
                            undo = { repository.setArchived(it, true) },
                            // 连点两次时第二次没有可恢复的，不要顶掉第一次的“撤销”。
                            message = { ids -> context.getString(R.string.undo_restored, category.name).takeIf { ids.isNotEmpty() } },
                            failed = R.string.restore_failed,
                        )
                    },
                    onPurge = { purging = category },
                )
            }
        }
    }

    editing?.let { draft ->
        key(draft) {
            val sheet = rememberEditSheetState(draft)
            CategorySheet(
                draft = draft,
                save = save(draft),
                state = sheet,
                children = draft.category?.takeIf { it.parentId == null }
                    ?.let { root -> state.categories.filter { it.parentId == root.id && !it.isArchived } },
                onDismiss = { editing = null },
                onDelete = { category, onFailed ->
                    undo.run(
                        action = { repository.delete(category.id) },
                        undo = { repository.setArchived(it, false) },
                        // 连点两次时第二次没有可删的，不要顶掉第一次的“撤销”。
                        message = { ids -> context.getString(R.string.undo_deleted, category.name).takeIf { ids.isNotEmpty() } },
                        failed = R.string.set_delete_failed,
                        onDone = sheet::close,
                        onFailed = onFailed,
                    )
                },
                onEditChild = { child -> sheet.leave { editing = CategoryDraft(child, child.type, parent = draft.category) } },
                onAddChild = { addingChild = CategoryDraft(null, draft.type, parent = draft.category) },
            )
            CategoryIconPicker(draft)
        }
    }
    addingChild?.let { draft ->
        key(draft) { NewCategorySheet(draft, save(draft), onDismiss = { addingChild = null }) }
    }
    purging?.let { category -> CategoryPurgeDialog(container, category, onDismiss = { purging = null }) }
}

@Composable
private fun CategoryRow(
    category: Category,
    isChild: Boolean,
    sorting: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = PageRow(
    title = category.name,
    modifier = modifier,
    titleWeight = if (isChild) FontWeight.Normal else FontWeight.SemiBold,
    leading = {
        CategoryBadge(
            category.name, category.type, sizeDp = if (isChild) 28 else 36, visualKey = category.id, iconKey = category.iconKey,
        )
    },
    minHeight = if (isChild) 48.dp else 54.dp,
    contentPadding = PaddingValues(start = if (isChild) PageMargin + 50.dp else PageMargin, end = if (sorting) 10.dp else PageMargin),
    trailing = if (!sorting) null else {
        {
            Row {
                MoveButton(LedgerIcons.ChevronUp, stringResource(R.string.set_category_move_up, category.name), canMoveUp) { onMove(-1) }
                MoveButton(LedgerIcons.ChevronDown, stringResource(R.string.set_category_move_down, category.name), canMoveDown) { onMove(1) }
            }
        }
    },
    onClickLabel = stringResource(R.string.action_edit),
    onClick = if (sorting) null else onClick,
)

@Composable
private fun MoveButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        val tint = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(icon, description, Modifier.size(22.dp), tint = if (enabled) tint else tint.copy(alpha = 0.3f))
    }
}

/** 彻底删除分类：被账单 / 定时扣款引用时必须选择同类型的替代分类。 */
@Composable
private fun CategoryPurgeDialog(
    container: AppContainer,
    category: Category,
    onDismiss: () -> Unit,
) {
    var plan by remember(category.id) { mutableStateOf<CategoryPurgePlan?>(null) }
    var loadError by remember(category.id) { mutableStateOf<String?>(null) }
    var replacementId by remember(category.id) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(category.id) {
        runCatching { container.purgeRepository.categoryPlan(category.id) }
            .onSuccess { plan = it }
            .onFailure { loadError = it.userMessage(context, R.string.set_category_load_failed) }
    }
    val current = plan
    val blocked = loadError ?: current?.takeIf { it.blocked }?.let {
        pluralStringResource(
            R.plurals.set_category_purge_blocked,
            it.activeChildren.size,
            it.activeChildren.size,
            it.activeChildren.joinToString(stringResource(R.string.set_list_separator)) { child -> child.name },
        )
    }
    val impact = current?.takeIf { !it.blocked }?.let { plan ->
        val sentences = mutableListOf<String>()
        val children = plan.removed.filter { it.id != category.id }
        if (children.isNotEmpty()) {
            sentences += stringResource(
                R.string.set_category_purge_children,
                children.joinToString(stringResource(R.string.set_list_separator)) { it.name },
            )
        }
        if (plan.needsReplacement) {
            sentences += stringResource(
                R.string.set_category_purge_usage,
                pluralStringResource(R.plurals.set_count_transactions_incl_bin, plan.transactionCount, plan.transactionCount),
                pluralStringResource(R.plurals.set_count_recurring, plan.recurringCount, plan.recurringCount),
            )
        }
        if (plan.budgetCount > 0) {
            sentences += pluralStringResource(R.plurals.set_category_purge_budgets, plan.budgetCount, plan.budgetCount)
        }
        sentences += stringResource(R.string.set_category_purge_merchants)
        sentences.joinToString(stringResource(R.string.set_sentence_separator))
    }

    PurgeDialog(
        container = container,
        name = category.name,
        impact = impact,
        blockedReason = blocked,
        confirmEnabled = current != null && (!current.needsReplacement || replacementId != null),
        onDismiss = onDismiss,
        purge = { container.purgeRepository.purgeCategory(category.id, replacementId) },
    ) {
        if (current != null && !current.blocked && current.needsReplacement) {
            if (current.replacementCandidates.isEmpty()) {
                Text(
                    stringResource(R.string.set_category_no_replacement),
                    Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                SheetLabel(stringResource(R.string.set_category_replacement))
                Column(Modifier.selectableGroup()) {
                    current.replacementCandidates.forEach { candidate ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(replacementId == candidate.id, role = Role.RadioButton) { replacementId = candidate.id }
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CategoryChipBadge(candidate.name, candidate.type, candidate.id, candidate.iconKey)
                            Text(
                                PurgeRules.displayName(candidate, current.allCategories),
                                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            RadioButton(selected = replacementId == candidate.id, onClick = null)
                        }
                    }
                }
            }
        }
    }
}
