package io.github.twc528491.betterledger.ui.transaction

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.DayExpenseText
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.FIGURE_TRANSITION_MS
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.MonthPickerSheet
import io.github.twc528491.betterledger.ui.common.MultiSelection
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageTitle
import io.github.twc528491.betterledger.ui.common.PageTopBar
import io.github.twc528491.betterledger.ui.common.SelectionCheckCircle
import io.github.twc528491.betterledger.ui.common.SelectionTopBar
import io.github.twc528491.betterledger.ui.common.ShrinkingAmount
import io.github.twc528491.betterledger.ui.common.SummaryFigure
import io.github.twc528491.betterledger.ui.common.TabSnackbarHost
import io.github.twc528491.betterledger.ui.common.TransactionRow
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.animatedMinor
import io.github.twc528491.betterledger.ui.common.canScrollHorizontally
import io.github.twc528491.betterledger.ui.common.dayLabel
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.floatingBarClearance
import io.github.twc528491.betterledger.ui.common.incomeColor
import io.github.twc528491.betterledger.ui.common.keepHorizontalDrag
import io.github.twc528491.betterledger.ui.common.rememberHapticDelete
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticLongPress
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.rememberMultiSelection
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.viewmodel.TransactionsUiState
import io.github.twc528491.betterledger.viewmodel.TransactionsViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun TransactionsScreen(
    container: AppContainer,
    navController: NavHostController,
    isCurrent: () -> Boolean,
    onBusyChange: (Boolean) -> Unit,
) {
    val vm: TransactionsViewModel = viewModel {
        TransactionsViewModel(
            container.ledgerRepository,
            container.transactionRepository,
            container.accountRepository,
            container.categoryRepository,
            container.tagRepository,
            container.merchantRepository,
            container.database.transactionTagDao(),
        )
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val pendingPaymentCount by container.sensingCoordinator.pendingPaymentCount
        .collectAsStateWithLifecycle(initialValue = 0)
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    // 输入框内容由界面持有：列表在后台线程过滤后才更新，直接回显会丢字或打断输入法组词。
    var searchText by rememberSaveable { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    var showMonthPicker by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selection by rememberMultiSelection()
    var confirmBatchDelete by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalContext.current.resources
    val locale = LocalConfiguration.current.locales[0]
    val hapticLight = rememberHapticLight()
    val hapticLongPress = rememberHapticLongPress()
    val hapticNavigation = rememberHapticNavigation()
    val hapticDelete = rememberHapticDelete()

    // 多选只针对当前月份、当前筛选下可见的账单；不再可见的 id 自动移出选择。
    val visibleIds = remember(state.transactions) { state.transactions.map { it.id } }
    LaunchedEffect(visibleIds) { selection = selection.retain(visibleIds) }

    fun setSearch(text: String) {
        searchText = text
        vm.setQuery(text)
    }

    // 系统回收进程后只有输入框内容会恢复，重新交给 ViewModel，避免框里有词、列表却没有搜索。
    LaunchedEffect(Unit) { vm.setQuery(searchText) }

    fun closeSearch() {
        setSearch("")
        searchOpen = false
    }
    // 正在搜索或多选时，不能左右滑到其他主页面。
    val busy = searchOpen || selection.active
    LaunchedEffect(busy) { onBusyChange(busy) }
    // 滑到其他主页面时账单页仍在，返回键只归当前页。
    if (searchOpen) PageBackHandler(isCurrent) { closeSearch() }
    // 后注册的优先：多选时返回键先退出多选。
    if (selection.active) PageBackHandler(isCurrent) { selection = MultiSelection.None }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { TabSnackbarHost(snackbarHostState) },
        topBar = {
          if (selection.active) {
            SelectionTopBar(
                count = selection.count,
                allSelected = selection.allSelected(visibleIds),
                onClose = { selection = MultiSelection.None },
                onToggleAll = {
                    hapticLight()
                    selection = selection.toggleAll(visibleIds)
                },
                // 与平时的顶栏同高，进入多选时列表不跳动。
                height = 56.dp,
            ) {
                IconButton(
                    onClick = { confirmBatchDelete = true },
                    enabled = selection.count > 0,
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.tx_delete_selected))
                }
            }
          } else {
            PageTopBar(
                title = {
                    PageTitle(
                        stringResource(R.string.core_year, state.selectedMonth.year),
                        onClickLabel = stringResource(R.string.core_choose_month),
                        onClick = {
                            hapticLight()
                            showMonthPicker = true
                        },
                    )
                },
                actions = {
                    PageAction(
                        if (searchOpen) LedgerIcons.Close else LedgerIcons.Search,
                        stringResource(if (searchOpen) R.string.tx_close_search else R.string.action_search),
                    ) {
                        hapticLight()
                        if (searchOpen) closeSearch() else searchOpen = true
                    }
                    Box {
                        PageAction(LedgerIcons.Filter, stringResource(R.string.action_filter)) {
                            hapticLight()
                            showFilterSheet = true
                        }
                        if (state.filter.hasConditions) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 10.dp, end = 10.dp)
                                    .size(8.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                            )
                        }
                    }
                    PageAction(LedgerIcons.Trash, stringResource(R.string.tx_recycle_title)) {
                        hapticNavigation()
                        navController.navigate(Routes.RECYCLE)
                    }
                    PageAction(LedgerIcons.Settings, stringResource(R.string.action_settings)) {
                        hapticNavigation()
                        navController.navigate(Routes.SETTINGS)
                    }
                },
            )
          }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (searchOpen) {
                SearchField(searchText, ::setSearch, searchFocus)
                // 只在打开搜索时弹出键盘；从账单详情返回（仍有搜索词）时不抢焦点。
                LaunchedEffect(Unit) { if (isCurrent() && searchText.isEmpty()) searchFocus.requestFocus() }
            }

            // 搜索覆盖全部月份，此时不显示月份条。
            if (state.filter.isSearching) {
                val count = state.transactions.size
                Text(
                    pluralStringResource(R.plurals.tx_search_scope, count, count),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = PageMargin, vertical = 8.dp),
                )
            } else {
                MonthStrip(state.months, state.selectedMonth, locale) {
                    hapticLight()
                    vm.setMonth(it)
                }
            }

            // 筛选状态条
            if (state.filter.hasConditions) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = PageMargin, end = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        filterSummary(state),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(onClick = {
                        hapticLight()
                        vm.clearConditions()
                    }) { Text(stringResource(R.string.tx_clear_filters), maxLines = 1) }
                }
            }

            MonthSummary(state)

            // 换月时列表整体横移。
            AnimatedContent(
                targetState = state,
                modifier = Modifier.fillMaxSize(),
                contentKey = { it.selectedMonth to it.filter.isSearching },
                transitionSpec = {
                    val forward = targetState.selectedMonth > initialState.selectedMonth
                    if (targetState.selectedMonth == initialState.selectedMonth) {
                        fadeIn(tween(120)) togetherWith fadeOut(tween(90))
                    } else {
                        (slideInHorizontally(tween(FIGURE_TRANSITION_MS)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(FIGURE_TRANSITION_MS)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(140)))
                    }
                },
                label = "month-list",
            ) { shown ->
                TransactionList(
                    state = shown,
                    pendingCount = if (selection.active) 0 else pendingPaymentCount,
                    selection = selection,
                    onSelectionChange = { selection = it },
                    onOpenPending = {
                        hapticNavigation()
                        navController.navigate(Routes.PENDING_PAYMENTS)
                    },
                    onOpen = {
                        hapticNavigation()
                        navController.navigate(Routes.add(it.id))
                    },
                )
            }
        }
    }

    if (showMonthPicker) {
        MonthPickerSheet(
            current = state.selectedMonth,
            onPick = { ym ->
                hapticLight()
                vm.setMonth(ym)
                showMonthPicker = false
            },
            onDismiss = { showMonthPicker = false },
        )
    }

    if (showFilterSheet) {
        TransactionFilterSheet(
            state = state,
            onType = vm::setType,
            onCategory = vm::setCategory,
            onAccount = vm::setAccount,
            onTag = vm::setTag,
            onClear = {
                hapticLight()
                vm.clearConditions()
            },
            onDismiss = { showFilterSheet = false },
        )
    }

    if (confirmBatchDelete) {
        val ids = selection.selectedIn(visibleIds)
        val n = ids.size
        AlertDialog(
            onDismissRequest = { confirmBatchDelete = false },
            title = { Text(pluralStringResource(R.plurals.tx_delete_title, n, n)) },
            text = { Text(stringResource(R.string.tx_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        hapticDelete()
                        confirmBatchDelete = false
                        vm.deleteAll(ids) { result ->
                            scope.launch {
                                result.onSuccess { deleted ->
                                    selection = MultiSelection.None
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val action = snackbarHostState.showSnackbar(
                                        message = resources.getQuantityString(R.plurals.tx_deleted, deleted.size, deleted.size),
                                        actionLabel = resources.getString(R.string.action_undo),
                                        duration = SnackbarDuration.Long,
                                    )
                                    if (action == SnackbarResult.ActionPerformed) vm.restoreAll(deleted)
                                }.onFailure {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(resources.getString(R.string.tx_delete_failed))
                                }
                            }
                        }
                    },
                    enabled = n > 0,
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/** 只在本页是当前页时处理返回键；单独一个函数，换页时不重组整页。 */
@Composable
private fun PageBackHandler(isCurrent: () -> Boolean, onBack: () -> Unit) = BackHandler(enabled = isCurrent(), onBack = onBack)

@Composable
private fun SearchField(text: String, onChange: (String) -> Unit, focus: FocusRequester) {
    OutlinedTextField(
        value = text,
        onValueChange = onChange,
        // 限一行：否则大字体或英文提示换行，开始输入时输入框会变矮、列表跳动。
        placeholder = { Text(stringResource(R.string.tx_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(LedgerIcons.Search, contentDescription = null, Modifier.size(20.dp)) },
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = fillColor(),
            focusedContainerColor = fillColor(),
            unfocusedBorderColor = Color.Transparent,
        ),
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(LedgerIcons.Close, contentDescription = stringResource(R.string.tx_clear_search), Modifier.size(20.dp))
                }
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 4.dp).focusRequester(focus),
    )
}

/** 可以横向滑动的月份条，选中的月份下面有一小段主题色；一屏六个月。 */
@Composable
private fun MonthStrip(months: List<YearMonth>, selected: YearMonth, locale: Locale, onSelect: (YearMonth) -> Unit) {
    val index = months.indexOf(selected)
    if (index < 0) {
        Spacer(Modifier.height(48.dp))
        return
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (index - STRIP_VISIBLE + 1).coerceAtLeast(0))
    LaunchedEffect(index, months.size) {
        val visible = listState.layoutInfo.visibleItemsInfo
        val info = visible.firstOrNull { it.index == index }
        val viewport = listState.layoutInfo.viewportEndOffset
        // 选中的月份已经完整可见时不滚动。
        if (info == null || info.offset < 0 || info.offset + info.size > viewport) {
            listState.animateScrollToItem((index - STRIP_VISIBLE / 2).coerceAtLeast(0))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
        val width = maxWidth / STRIP_VISIBLE
        LazyRow(
            state = listState,
            modifier = Modifier.selectableGroup().keepHorizontalDrag(),
            userScrollEnabled = listState.canScrollHorizontally(),
        ) {
            items(months, key = { it.toString() }) { month ->
                val isSelected = month == selected
                val description = DateLabels.yearMonth(month, locale)
                Column(
                    Modifier
                        .width(width)
                        .clip(MaterialTheme.shapes.small)
                        .selectable(selected = isSelected, role = Role.Tab) { onSelect(month) }
                        .height(48.dp)
                        .clearAndSetSemantics { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    ShrinkingAmount(
                        DateLabels.month(month.monthValue, locale),
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        weight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Box(
                        Modifier
                            .padding(top = 4.dp)
                            .size(18.dp, 3.dp)
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
                    )
                }
            }
        }
    }
}

private const val STRIP_VISIBLE = 6

/** 支出 / 收入 / 结余，只计列表中的账单；有筛选条件或在搜索时，结余没有意义，不显示。 */
@Composable
private fun MonthSummary(state: TransactionsUiState) {
    Row(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 10.dp, bottom = 6.dp)) {
        SummaryFigure(
            stringResource(R.string.type_expense), amountText(animatedMinor(state.expenseTotal)), Modifier.weight(1f).padding(end = 8.dp),
        )
        SummaryFigure(
            stringResource(R.string.type_income), amountText(animatedMinor(state.incomeTotal)), Modifier.weight(1f).padding(end = 8.dp),
            valueColor = incomeColor(),
        )
        if (state.filter.isActive) {
            Spacer(Modifier.weight(1f))
        } else {
            SummaryFigure(
                stringResource(R.string.label_balance), amountText(animatedMinor(state.incomeTotal - state.expenseTotal)), Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TransactionList(
    state: TransactionsUiState,
    pendingCount: Int,
    selection: MultiSelection,
    onSelectionChange: (MultiSelection) -> Unit,
    onOpenPending: () -> Unit,
    onOpen: (Transaction) -> Unit,
) {
    val hapticLight = rememberHapticLight()
    val hapticLongPress = rememberHapticLongPress()
    val days = remember(state.transactions) {
        state.transactions.groupBy { TimeUtils.localDateOf(it.transactionTime) }
            .toSortedMap(compareByDescending { it })
            .map { (date, list) -> DayGroup(date, list) }
    }
    val maxExpense = remember(days) { days.maxOfOrNull { it.expense } ?: 0L }
    // 换月或条件变化后回到顶部：列表默认停在原来那条账单，较新的会被留在上方看不到；从详情返回时位置不变。
    val listState = rememberSaveable(state.filter, state.selectedMonth.toString(), saver = LazyListState.Saver) { LazyListState() }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = floatingBarClearance()),
    ) {
        if (pendingCount > 0) {
            item(key = "pending") { PendingPaymentsBanner(pendingCount, onOpenPending, Modifier.padding(vertical = 6.dp)) }
        }
        if (days.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = if (state.filter.isActive) LedgerIcons.Search else LedgerIcons.Bills,
                    title = stringResource(if (state.filter.isActive) R.string.tx_empty_filtered else R.string.tx_empty_month),
                    subtitle = if (state.filter.isActive) stringResource(R.string.tx_empty_filtered_hint) else "",
                    modifier = Modifier.padding(PageMargin),
                )
            }
        }
        days.forEach { day ->
            item(key = "header-${day.date}", contentType = "day-header") {
                DayHeader(day, state.today, maxExpense, selection) {
                    hapticLight()
                    onSelectionChange(selection.toggleAll(day.ids))
                }
            }
            items(day.transactions, key = { it.id }, contentType = { "transaction" }) { tx ->
                TransactionRow(
                    tx = tx,
                    names = state.names,
                    selected = if (selection.active) tx.id in selection else null,
                    onClick = {
                        if (selection.active) {
                            hapticLight()
                            onSelectionChange(selection.toggle(tx.id))
                        } else {
                            onOpen(tx)
                        }
                    },
                    onLongClickLabel = if (selection.active) null else stringResource(R.string.tx_multi_select),
                    onLongClick = {
                        // 长按进入多选并选中该笔；已在多选中则切换选择。
                        if (!selection.active) hapticLongPress() else hapticLight()
                        onSelectionChange(selection.longPress(tx.id))
                    },
                )
            }
        }
    }
}

private class DayGroup(val date: LocalDate, val transactions: List<Transaction>) {
    val ids: List<String> = transactions.map { it.id }
    val expense: Long = transactions.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
}

/** 日期、表示当天支出多少的一小段横条（与列表里最高的一天比）、当天支出合计。多选时点整行选中当天。 */
@Composable
private fun DayHeader(day: DayGroup, today: LocalDate, maxExpense: Long, selection: MultiSelection, onToggleDay: () -> Unit) {
    val allSelected = selection.active && selection.allSelected(day.ids)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selection.active) {
                    Modifier
                        .clickable(
                            onClickLabel = stringResource(if (allSelected) R.string.tx_deselect_day else R.string.tx_select_day),
                            onClick = onToggleDay,
                        )
                        .semantics { selected = allSelected }
                } else {
                    Modifier
                },
            )
            .heightIn(min = if (selection.active) 48.dp else 40.dp)
            .padding(start = PageMargin, end = PageMargin, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selection.active) SelectionCheckCircle(allSelected, Modifier.padding(end = 8.dp), sizeDp = 18)
        Text(
            dayLabel(day.date, today),
            style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium).copy(fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            if (day.expense > 0L && maxExpense > 0L) {
                Box(
                    Modifier
                        .widthIn(max = 120.dp)
                        .fillMaxWidth((day.expense.toDouble() / maxExpense).toFloat())
                        .widthIn(min = 4.dp)
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                )
            }
        }
        DayExpenseText(day.expense)
    }
}
