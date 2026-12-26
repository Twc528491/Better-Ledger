package io.github.twc528491.betterledger.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Merchant
import io.github.twc528491.betterledger.ui.common.BackAction
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.CategoryChipBadge
import io.github.twc528491.betterledger.ui.common.ChipRole
import io.github.twc528491.betterledger.ui.common.ChoiceChip
import io.github.twc528491.betterledger.ui.common.EditSheet
import io.github.twc528491.betterledger.ui.common.EditSheetState
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.PageTopBar
import io.github.twc528491.betterledger.ui.common.RemovedRow
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.SheetLabel
import io.github.twc528491.betterledger.ui.common.SheetTextField
import io.github.twc528491.betterledger.ui.common.SubPageBarStart
import io.github.twc528491.betterledger.ui.common.TonalIconBadge
import io.github.twc528491.betterledger.ui.common.categoryTypeLabel
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.common.rememberHideKeyboard
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.removedGroup
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.userMessage
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** 筛选条里的“未分类”。 */
private const val UNLINKED = "unlinked"

/** 编辑面板先列出的支出分类个数，其余点“更多”。 */
private const val SHORT_CATEGORY_COUNT = 11

/** 商家：按分类筛选、搜索；点开编辑名称和所属分类；已删除的收在页尾。 */
@Composable
fun MerchantsScreen(container: AppContainer, navController: NavHostController) {
    val repository = container.merchantRepository
    val ledger by container.ledgerRepository.currentLedger.collectAsStateWithLifecycle(initialValue = null)
    val ledgerId = ledger?.id
    val data by remember(ledgerId) {
        if (ledgerId == null) emptyFlow() else combine(
            repository.observeByLedger(ledgerId),
            container.categoryRepository.observeByLedger(ledgerId),
            repository.observeLinksByLedger(ledgerId),
            MerchantLibrary::of,
        )
    }.collectAsStateWithLifecycle(initialValue = null)
    val library = data ?: MerchantLibrary()
    val undo = rememberUndoRunner()
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Merchant?>(null) }
    var purging by remember { mutableStateOf<Merchant?>(null) }
    var showDeleted by rememberSaveable { mutableStateOf(false) }
    val searching = query != null
    // 选中的分类没有商家了就回到“全部”。
    val validFilter = filter?.takeIf { id -> if (id == UNLINKED) library.hasUnlinked else library.filters.any { it.id == id } }
    LaunchedEffect(data, validFilter) { if (data != null && validFilter != filter) filter = null }
    val shown = library.shown(validFilter, query)
    BackHandler(enabled = searching) { query = null }

    LedgerSubPage(
        title = stringResource(R.string.set_merchants_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = data != null,
        actions = {
            PageAction(LedgerIcons.Search, stringResource(R.string.action_search)) { query = "" }
            PageAction(LedgerIcons.Add, stringResource(R.string.set_merchant_new)) { creating = true }
        },
        topBar = query?.let { text -> { SearchTopBar(text, stringResource(R.string.set_merchant_search), { query = it }, onClose = { query = null }) } },
        header = if (searching || (library.filters.isEmpty() && !library.hasUnlinked)) null else {
            { MerchantFilters(library, validFilter) { filter = it } }
        },
    ) {
        if (shown.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    LedgerIcons.Merchant,
                    stringResource(if (searching && !query.isNullOrBlank()) R.string.set_merchant_not_found else R.string.set_merchant_empty),
                    if (searching) "" else stringResource(R.string.set_merchant_empty_hint),
                )
            }
        }
        items(shown, key = { it.id }) { merchant ->
            PageRow(
                title = merchant.name,
                subtitle = merchantCategoryText(library.linksOf(merchant)),
                leading = { MerchantBadge(library.mainCategoryOf(merchant)) },
                minHeight = 58.dp,
                onClickLabel = stringResource(R.string.action_edit),
                onClick = { editing = merchant },
            )
        }
        if (validFilter == null && !searching) {
            removedGroup(
                titleRes = R.string.group_deleted,
                items = library.deleted,
                expanded = showDeleted,
                onToggle = { showDeleted = !showDeleted },
                key = { it.id },
            ) { merchant ->
                RemovedRow(
                    name = merchant.name,
                    leading = { MerchantBadge(library.mainCategoryOf(merchant)) },
                    onRestore = {
                        undo.run(
                            action = { repository.setArchived(merchant.id, false) },
                            undo = { repository.setArchived(merchant.id, true) },
                            message = { context.getString(R.string.undo_restored, merchant.name) },
                            failed = R.string.restore_failed,
                        )
                    },
                    onPurge = { purging = merchant },
                )
            }
        }
    }

    if (creating) {
        MerchantSheet(
            title = stringResource(R.string.set_merchant_new),
            initialName = "",
            initialCategories = setOfNotNull(validFilter?.takeIf { it != UNLINKED && !searching }),
            isNew = true,
            library = library,
            onDismiss = { creating = false },
            save = { name, categories -> ledgerId?.let { repository.addMerchant(it, name, categories) } ?: ledgerUnavailable<Unit>() },
        )
    }
    editing?.let { merchant ->
        val sheet = rememberEditSheetState(merchant.id)
        MerchantSheet(
            title = stringResource(R.string.set_merchant_edit),
            initialName = merchant.name,
            initialCategories = remember(merchant.id) { library.linksOf(merchant).filterNot { it.isArchived }.map { it.id }.toSet() },
            isNew = false,
            library = library,
            onDismiss = { editing = null },
            save = { name, categories -> repository.save(merchant.id, name, categories) },
            state = sheet,
            onDelete = { onFailed ->
                undo.run(
                    action = { repository.delete(merchant.id) },
                    undo = { repository.setArchived(merchant.id, false) },
                    message = { context.getString(R.string.undo_deleted, merchant.name) },
                    failed = R.string.set_delete_failed,
                    onDone = sheet::close,
                    onFailed = onFailed,
                )
            },
        )
    }
    purging?.let { merchant ->
        var usage by remember(merchant.id) { mutableStateOf<Int?>(null) }
        LaunchedEffect(merchant.id) { usage = container.purgeRepository.merchantUsage(merchant.id) }
        PurgeDialog(
            container = container,
            name = merchant.name,
            impact = usage?.let { pluralStringResource(R.plurals.set_merchant_purge_impact, it, it) },
            onDismiss = { purging = null },
            purge = { container.purgeRepository.purgeMerchant(merchant.id) },
        )
    }
}

/** 顶栏换成输入框：返回键或返回箭头退出搜索。 */
@Composable
internal fun SearchTopBar(text: String, hint: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val hideKeyboard = rememberHideKeyboard()
    LaunchedEffect(Unit) { focus.requestFocus() }
    val style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    PageTopBar(
        startPadding = SubPageBarStart,
        title = {
            Box(Modifier.padding(end = 4.dp)) { BackAction(onClose) }
            BasicTextField(
                value = text,
                onValueChange = onChange,
                singleLine = true,
                textStyle = style,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { hideKeyboard() }),
                modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = hint },
                decorationBox = { inner ->
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) Text(hint, style = style, color = MaterialTheme.colorScheme.outline, maxLines = 1)
                        inner()
                    }
                },
            )
        },
        actions = {
            if (text.isNotEmpty()) PageAction(LedgerIcons.Close, stringResource(R.string.action_clear)) { onChange("") }
        },
    )
}

@Composable
private fun MerchantFilters(library: MerchantLibrary, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        contentPadding = PaddingValues(horizontal = PageMargin),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all") { ChoiceChip(stringResource(R.string.filter_all), { onSelect(null) }, selected = selected == null) }
        items(library.filters, key = { it.id }) { category ->
            ChoiceChip(category.name, { onSelect(category.id) }, selected = selected == category.id)
        }
        if (library.hasUnlinked) {
            item(key = UNLINKED) {
                ChoiceChip(stringResource(R.string.set_merchant_unlinked), { onSelect(UNLINKED) }, selected = selected == UNLINKED)
            }
        }
    }
}

/** 关联分类的彩色圆标；没有时用中性色的商家图标。 */
@Composable
private fun MerchantBadge(category: Category?) {
    if (category == null) {
        TonalIconBadge(LedgerIcons.Merchant, fillColor(), MaterialTheme.colorScheme.onSurfaceVariant, contentDescription = null)
    } else {
        CategoryBadge(category.name, category.type, visualKey = category.id, iconKey = category.iconKey)
    }
}

/** “餐饮、日用”；有收入分类时才注明收入，已删除的分类注明已删除。 */
@Composable
private fun merchantCategoryText(links: List<Category>): String {
    if (links.isEmpty()) return stringResource(R.string.set_merchant_unlinked)
    val names = links.map { category ->
        when {
            category.isArchived -> stringResource(R.string.name_deleted, category.name)
            category.type == CategoryType.INCOME -> stringResource(R.string.set_merchant_income_category, category.name)
            else -> category.name
        }
    }
    return names.joinToString(stringResource(R.string.set_list_separator))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MerchantSheet(
    title: String,
    initialName: String,
    initialCategories: Set<String>,
    isNew: Boolean,
    library: MerchantLibrary,
    onDismiss: () -> Unit,
    save: suspend (String, Set<String>) -> Result<*>,
    state: EditSheetState = rememberEditSheetState(),
    onDelete: ((onFailed: (String) -> Unit) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val original = remember { initialCategories }
    var name by remember { mutableStateOf(initialName) }
    var selected by remember { mutableStateOf(original) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    EditSheet(
        title = title,
        dirty = name.trim() != initialName.trim() || selected != original,
        busy = busy,
        canSave = name.isNotBlank(),
        saveLabel = stringResource(if (isNew) R.string.action_create else R.string.action_save),
        state = state,
        onDismiss = onDismiss,
        action = onDelete?.let { delete ->
            SheetHeaderAction(stringResource(R.string.action_delete), danger = true) { delete { error = it } }
        },
        onSave = {
            busy = true
            scope.launch {
                save(name, selected).onSuccess { state.close() }.onFailure {
                    error = it.userMessage(context, if (isNew) R.string.set_create_failed else R.string.set_save_failed)
                    busy = false
                }
            }
        },
    ) {
        SheetTextField(
            label = stringResource(R.string.field_name),
            value = name,
            onValueChange = {
                name = it
                error = null
            },
            error = error,
            autoFocus = isNew,
            enabled = !busy,
        )
        val chips: @Composable (List<Category>, Boolean) -> Unit = { categories, more ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { category ->
                    ChoiceChip(
                        category.name,
                        onClick = { selected = if (category.id in selected) selected - category.id else selected + category.id },
                        selected = category.id in selected,
                        role = ChipRole.MULTI,
                        leading = { CategoryChipBadge(category.name, category.type, category.id, category.iconKey) },
                    )
                }
                if (more) ChoiceChip(stringResource(R.string.action_more), { showAll = true }, role = ChipRole.BUTTON)
            }
        }
        SheetLabel(stringResource(R.string.set_merchant_categories), trailing = stringResource(R.string.set_choose_several))
        if (showAll) {
            CategoryType.entries.sortedBy { it != CategoryType.EXPENSE }.forEach { type ->
                val categories = library.roots.filter { it.type == type }
                if (categories.isNotEmpty()) {
                    SheetLabel(categoryTypeLabel(type))
                    chips(categories, false)
                }
            }
        } else {
            // 按打开时已选的决定列哪些，取消勾选后不会突然消失。
            val short = remember(library.roots) { library.shortList(original, SHORT_CATEGORY_COUNT) }
            chips(short, short.size < library.roots.size)
        }
    }
}
