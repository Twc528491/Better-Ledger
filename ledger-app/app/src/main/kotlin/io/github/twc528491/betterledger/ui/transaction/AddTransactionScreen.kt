package io.github.twc528491.betterledger.ui.transaction

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.navigation.AddPrefill
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.ShrinkToFit
import io.github.twc528491.betterledger.ui.common.TextTab
import io.github.twc528491.betterledger.ui.common.TonalIconBadge
import io.github.twc528491.betterledger.ui.common.bigAmountText
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.rememberHapticConfirm
import io.github.twc528491.betterledger.ui.common.rememberHapticLongPress
import io.github.twc528491.betterledger.ui.common.rememberHapticReject
import io.github.twc528491.betterledger.ui.common.rememberHapticSave
import io.github.twc528491.betterledger.ui.settings.CategoryIconSheet
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.asString
import io.github.twc528491.betterledger.util.userMessage
import io.github.twc528491.betterledger.viewmodel.AddTransactionViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionScreen(
    container: AppContainer,
    navController: NavHostController,
    txId: String?,
    prefill: AddPrefill? = null,
) {
    val vm: AddTransactionViewModel = viewModel {
        AddTransactionViewModel(
            container.ledgerRepository,
            container.accountRepository,
            container.categoryRepository,
            container.merchantRepository,
            container.tagRepository,
            container.transactionRepository,
            container.balanceCheckpointRepository,
            container.settings,
        )
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    var showDatePicker by remember { mutableStateOf(false) }
    var showMerchantPicker by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }
    var showNoteEditor by remember { mutableStateOf(false) }
    var expandedRootId by remember(state.type) { mutableStateOf<String?>(null) }
    var initialExpandDone by remember(state.type) { mutableStateOf(false) }
    // 记一笔中新建二级分类：长按一级分类弹出的菜单、新建面板所属的一级分类、创建后需滚动到的新分类。
    var rootMenuId by remember(state.type) { mutableStateOf<String?>(null) }
    var addChildRootId by remember { mutableStateOf<String?>(null) }
    var addChildError by remember { mutableStateOf<String?>(null) }
    var addChildBusy by remember { mutableStateOf(false) }
    var scrollToChildId by remember { mutableStateOf<String?>(null) }
    val pagerScope = rememberCoroutineScope()
    val hapticSave = rememberHapticSave()
    val hapticLongPress = rememberHapticLongPress()
    val hapticConfirm = rememberHapticConfirm()
    val hapticReject = rememberHapticReject()
    val context = LocalContext.current
    val fontScale = LocalDensity.current.fontScale
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    // 键盘尺寸只取决于屏幕与字号，与弹层 / 输入法无关，整页布局因此保持稳定。
    val keyboardKeyHeight = if (screenHeightDp < 720 || fontScale > 1.3f) 48.dp else 54.dp
    LaunchedEffect(txId) { vm.load(txId, prefill) }

    LaunchedEffect(state.saved) {
        if (state.saved) {
            navController.popBackStack()
        }
    }

    if (state.accountsStartingLater.isNotEmpty()) {
        MoveAccountStartDialog(
            accounts = state.accountsStartingLater,
            transactionTime = state.pendingBillTime,
            keepsBalance = state.startMoveKeepsBalance,
            onConfirm = vm::confirmMoveAccountStart,
            onDismiss = vm::dismissMoveAccountStart,
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PageAction(LedgerIcons.Back, stringResource(R.string.action_back), MaterialTheme.colorScheme.onSurface) {
                    navController.popBackStack()
                }
                Row(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.Center) {
                    TransactionType.entries.forEach { type ->
                        TextTab(typeLabel(type), selected = type == state.type) { vm.setType(type) }
                    }
                }
                Spacer(Modifier.width(48.dp))
            }
        },
        bottomBar = {
            // 金额键盘常驻：选择面板与系统输入法都以覆盖层出现，不再收起 / 展开键盘，
            // 避免正文可用高度瞬间变化导致分类网格行数跳变与闪烁。
            Column(Modifier.background(MaterialTheme.colorScheme.background)) {
              // 错误提示紧挨着“保存”，上半部分滚到哪里都看得见。
              state.error?.let {
                Text(
                    it.asString(),
                    Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
              }
              AmountKeyboard(
                saving = state.isSaving || state.isResolvingMerchant,
                keyHeight = keyboardKeyHeight,
                onKey = { vm.setAmountText(AmountEntry.press(state.amountText, it)) },
                onSave = {
                    if (!vm.uiState.value.isSaving && !vm.uiState.value.saved &&
                        !vm.uiState.value.isResolvingMerchant
                    ) {
                        hapticSave()
                        vm.save()
                    }
                },
              )
            }
        },
    ) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
          val categoryRows = 2
          val categoryColumns = if (maxWidth < 360.dp || fontScale > 1.35f) 4 else 5
          val compactCategory = maxHeight < 390.dp || fontScale > 1.4f
          val allCategories = state.expenseCategories + state.incomeCategories
          Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 12.dp),
          ) {
            AmountHeader(
                label = listOfNotNull(
                    if (state.editing != null) editingTypeLabel(state.type) else typeLabel(state.type),
                    CategorySelection.label(allCategories, state.categoryId).takeIf { state.type != TransactionType.TRANSFER },
                ).joinToString(" · "),
                amountText = state.amountText,
                currency = state.baseCurrency,
            )

            if (state.type != TransactionType.TRANSFER) {
                val categories = if (state.type == TransactionType.EXPENSE)
                    state.expenseCategories else state.incomeCategories
                val roots = remember(categories) { CategorySelection.roots(categories) }
                val selectedRootId = CategorySelection.selectedRootId(categories, state.categoryId)
                val pageSize = categoryRows * categoryColumns
                val pageCount = maxOf(1, (roots.size + pageSize - 1) / pageSize)
                val pagerState = rememberPagerState(pageCount = { pageCount })
                val childGridState = rememberLazyGridState()
                val shownPage = pagerState.currentPage.coerceIn(0, pageCount - 1)
                LaunchedEffect(state.type) { pagerState.scrollToPage(0) }
                val tileBadge = if (compactCategory) 38 else 44
                val labelLineHeight = with(LocalDensity.current) {
                    MaterialTheme.typography.labelMedium.lineHeight.toDp()
                }
                // 圆标 + 名称行高 + 上下留白，避免最底行文字被裁切。
                val tileHeight = tileBadge.dp + labelLineHeight + 16.dp
                val categoryGridHeight = tileHeight * categoryRows + 4.dp * (categoryRows - 1)
                val selectedRoot = categories.firstOrNull { it.id == expandedRootId }
                // 仅在分类数据首次就绪时（如编辑已选子类的旧账单）自动展开一次；
                // 之后用户点“返回一级分类”不得被再次展开。
                LaunchedEffect(categories) {
                    if (!initialExpandDone && categories.isNotEmpty()) {
                        initialExpandDone = true
                        val selected = categories.firstOrNull { it.id == state.categoryId }
                        if (expandedRootId == null && selected?.parentId != null) expandedRootId = selected.parentId
                    }
                }
                Column(Modifier.padding(horizontal = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val muted = MaterialTheme.colorScheme.onSurfaceVariant
                        if (expandedRootId != null && selectedRoot != null) {
                            Row(
                                Modifier
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.add_back_to_root_categories)) {
                                        expandedRootId = null
                                    }
                                    .heightIn(min = 48.dp)
                                    .padding(start = 6.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(LedgerIcons.ChevronLeft, null, Modifier.size(20.dp), tint = muted)
                                Text(stringResource(R.string.add_root_categories), Modifier.padding(start = 4.dp),
                                    style = MaterialTheme.typography.bodyMedium, color = muted)
                            }
                            Text(selectedRoot.name, modifier = Modifier.weight(1f).padding(end = 12.dp),
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Text(stringResource(R.string.add_category), style = MaterialTheme.typography.bodyMedium, color = muted,
                                modifier = Modifier.padding(start = 12.dp).weight(1f))
                            if (pageCount > 1) {
                                // 点一下到下一页，最后一页回到第一页；也可以直接左右滑动。
                                Row(
                                    Modifier
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.add_next_category_page)) {
                                            pagerScope.launch { pagerState.animateScrollToPage((shownPage + 1) % pageCount) }
                                        }
                                        .heightIn(min = 48.dp)
                                        .padding(start = 12.dp, end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("${shownPage + 1} / $pageCount",
                                        style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium), color = muted)
                                    Icon(LedgerIcons.ChevronRight, null, Modifier.size(18.dp), tint = muted)
                                }
                            }
                        }
                    }
                    AnimatedContent(
                        targetState = expandedRootId,
                        modifier = Modifier.fillMaxWidth().height(categoryGridHeight),
                        transitionSpec = {
                            (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 12 }) togetherWith
                                (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 12 })
                        },
                        label = "category-level",
                    ) { rootId ->
                        if (rootId == null) {
                            if (roots.isEmpty()) {
                                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(stringResource(R.string.add_no_categories), style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(onClick = { navController.navigate(Routes.CATEGORIES) }) {
                                        Text(stringResource(R.string.add_manage_categories))
                                    }
                                }
                            } else {
                                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { pageIndex ->
                                    Column(Modifier.selectableGroup(),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        roots.drop(pageIndex * pageSize).take(pageSize).chunked(categoryColumns).forEach { row ->
                                            Row(modifier = Modifier.fillMaxWidth()) {
                                                row.forEach { category ->
                                                    CategoryTile(category, selectedRootId == category.id, compactCategory,
                                                        Modifier.weight(1f).height(tileHeight),
                                                        onLongClick = {
                                                            hapticLongPress()
                                                            rootMenuId = category.id
                                                        },
                                                        menu = {
                                                            DropdownMenu(
                                                                expanded = rootMenuId == category.id,
                                                                onDismissRequest = { rootMenuId = null },
                                                            ) {
                                                                DropdownMenuItem(
                                                                    text = { Text(stringResource(R.string.add_add_subcategory)) },
                                                                    leadingIcon = {
                                                                        Icon(Icons.Filled.Add, contentDescription = null)
                                                                    },
                                                                    onClick = {
                                                                        rootMenuId = null
                                                                        addChildError = null
                                                                        addChildRootId = category.id
                                                                    },
                                                                )
                                                            }
                                                        },
                                                    ) {
                                                        val activeChildren = CategorySelection.children(categories, category.id)
                                                        val selectedArchivedChild = categories.any {
                                                            it.parentId == category.id && it.id == state.categoryId && it.isArchived
                                                        }
                                                        if (activeChildren.isNotEmpty() || selectedArchivedChild) {
                                                            expandedRootId = category.id
                                                            // 默认“直接记入”一级分类；已选该一级下的子类时保留原选择。
                                                            if (selectedRootId != category.id) vm.setCategoryId(category.id)
                                                        } else {
                                                            vm.setCategoryId(category.id)
                                                        }
                                                    }
                                                }
                                                repeat(categoryColumns - row.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val root = categories.firstOrNull { it.id == rootId }
                            if (root == null) {
                                Box(Modifier.fillMaxSize())
                            } else {
                                val archivedSelectedChild = categories.firstOrNull {
                                    it.id == state.categoryId && it.parentId == root.id && it.isArchived
                                }
                                val childItems = (CategorySelection.children(categories, root.id) +
                                    listOfNotNull(archivedSelectedChild)).distinctBy { it.id }
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(categoryColumns),
                                    state = childGridState,
                                    modifier = Modifier.fillMaxSize().selectableGroup(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    item(key = "direct-${root.id}", contentType = "category") {
                                        CategoryTile(root, state.categoryId == root.id, compactCategory,
                                            Modifier.fillMaxWidth().height(tileHeight),
                                            labelOverride = stringResource(R.string.add_direct_root)) { vm.setCategoryId(root.id) }
                                    }
                                    items(childItems, key = { it.id }, contentType = { "category" }) { child ->
                                        CategoryTile(child, state.categoryId == child.id, compactCategory,
                                            Modifier.fillMaxWidth().height(tileHeight)) { vm.setCategoryId(child.id) }
                                    }
                                    if (!root.isArchived) {
                                        item(key = "add-${root.id}", contentType = "category-add") {
                                            AddCategoryTile(compactCategory, Modifier.fillMaxWidth().height(tileHeight)) {
                                                addChildError = null
                                                addChildRootId = root.id
                                            }
                                        }
                                    }
                                }
                                // 新建的二级分类排在末尾，可能落在可见行之外：创建后滚动到它。
                                LaunchedEffect(scrollToChildId, childItems) {
                                    val index = childItems.indexOfFirst { it.id == scrollToChildId }
                                    if (index >= 0) {
                                        childGridState.animateScrollToItem(index + 1)
                                        scrollToChildId = null
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val tagSeparator = stringResource(R.string.add_tag_separator)
            val selectedTagText = remember(state.tags, state.selectedTagIds, tagSeparator) {
                state.tags.filter { it.id in state.selectedTagIds }.joinToString(tagSeparator) { it.name }
            }
            val merchantName = state.merchants.firstOrNull { it.id == state.merchantId }?.name
            val isTransfer = state.type == TransactionType.TRANSFER
            if (isTransfer) {
                Spacer(Modifier.height(20.dp))
                AccountOptions(stringResource(R.string.add_field_from_account), state.accounts, state.accountId, vm::setAccountId)
                Row(
                    Modifier
                        .padding(start = 76.dp)
                        .clip(CircleShape)
                        .clickable(enabled = state.targetAccountId != null, role = Role.Button, onClick = vm::swapAccounts)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (state.targetAccountId != null) 1f else 0.45f)
                    Icon(LedgerIcons.Swap, null, Modifier.size(18.dp), tint = color)
                    Text(stringResource(R.string.add_swap_accounts), Modifier.padding(start = 6.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = color)
                }
                AccountOptions(
                    stringResource(R.string.add_field_to_account), state.accounts.filter { it.id != state.accountId },
                    state.targetAccountId, vm::setTargetAccountId,
                )
                Spacer(Modifier.height(20.dp))
            } else {
                AccountOptions(
                    stringResource(R.string.add_field_account), state.accounts, state.accountId, vm::setAccountId,
                    Modifier.padding(top = 6.dp),
                )
            }
            if (state.time > 0L) {
                DateOptions(
                    selected = TimeUtils.localDateOf(state.time),
                    today = LocalDate.now(),
                    onSelect = { vm.setTime(DatePickerSelection.withPickedDate(state.time, it, ZoneId.systemDefault())) },
                    onOpenPicker = { showDatePicker = true },
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(Modifier.padding(start = PageMargin, end = PageMargin, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val optional = stringResource(R.string.add_placeholder_optional)
                // 转账不设置商家。
                if (!isTransfer) {
                    EntryField(stringResource(R.string.add_field_merchant), merchantName, optional, Modifier.weight(1f)) { showMerchantPicker = true }
                }
                EntryField(stringResource(R.string.add_field_note), state.note.ifEmpty { null }, optional, Modifier.weight(1f)) { showNoteEditor = true }
                EntryField(stringResource(R.string.add_field_tags), selectedTagText.ifEmpty { null }, optional, Modifier.weight(1f)) { showTagPicker = true }
            }
            if (state.sameDayCalibration.isVisible) {
                BeforeCalibrationSwitch(state.isBeforeCalibration, vm::setBeforeCalibration,
                    Modifier.padding(start = PageMargin, end = PageMargin, top = 10.dp))
            }
            state.merchantNotice?.let {
                Text(it.asString(), Modifier.padding(start = PageMargin, end = PageMargin, top = 8.dp),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            }
          }
        }
    }

    if (showDatePicker) {
        DateWheelSheet(
            initialTime = state.time,
            onDismiss = { showDatePicker = false },
            onConfirm = { time -> vm.setTime(time); showDatePicker = false },
        )
    }

    if (showMerchantPicker && state.type != TransactionType.TRANSFER) {
        val rootId = CategorySelection.merchantRootId(allCategoriesOf(state), state.categoryId)
        val root = allCategoriesOf(state).firstOrNull { it.id == rootId }
        val oldSelected = state.merchants.firstOrNull { it.id == state.merchantId }
        val options = state.merchantOptions
        val merchantItems = remember(options, oldSelected, state.merchantId) {
            MerchantChoices.distinctByName(
                listOfNotNull(oldSelected).filter { old -> options.none { it.id == old.id } } + options,
                state.merchantId,
            )
        }
        EntryPickerSheet(
            title = stringResource(R.string.add_choose_merchant),
            subtitle = root?.let { stringResource(R.string.add_merchants_in_category, it.name) },
            options = merchantItems.map { merchant ->
                EntryPickerOption(merchant.id, merchant.name, emoji = merchant.name.trim().take(1),
                    selected = merchant.id == state.merchantId)
            },
            hint = if (state.categoryId == null) stringResource(R.string.add_merchant_hint_choose_category) else null,
            addLabel = if (state.categoryId != null) stringResource(R.string.add_new) else null,
            clearLabel = stringResource(R.string.add_no_merchant),
            onClear = {
                vm.setMerchantId(null)
                showMerchantPicker = false
            },
            onPick = { id ->
                vm.setMerchantId(id)
                showMerchantPicker = false
            },
            onAdd = { name, done -> vm.addMerchant(name, done) },
            onDismiss = { showMerchantPicker = false },
            closeOnAddSuccess = true,
        )
    }

    if (showTagPicker) {
        EntryPickerSheet(
            title = stringResource(R.string.add_choose_tags),
            subtitle = stringResource(R.string.add_tags_hint),
            options = state.tags.map { tag ->
                EntryPickerOption(tag.id, tag.name, emoji = "#", selected = tag.id in state.selectedTagIds)
            },
            onPick = {},
            multiSelect = true,
            onDone = { ids -> vm.setSelectedTagIds(ids); showTagPicker = false },
            addLabel = stringResource(R.string.add_new),
            onAdd = { name, done -> vm.addTag(name, done) },
            onDismiss = { showTagPicker = false },
        )
    }
    if (showNoteEditor) {
        NoteEditorSheet(
            initialNote = state.note,
            onDismiss = { showNoteEditor = false },
            onConfirm = { note -> vm.setNote(note); showNoteEditor = false },
        )
    }

    val addChildRoot = addChildRootId?.let { id -> allCategoriesOf(state).firstOrNull { it.id == id } }
    if (addChildRoot != null) {
        key(addChildRoot.id) {
            // 复用分类管理中的新建面板：名称 + 图标库（默认按名称自动匹配图标）。
            CategoryIconSheet(
                title = stringResource(R.string.add_new_subcategory),
                subtitle = stringResource(R.string.add_subcategory_parent, addChildRoot.name),
                type = addChildRoot.type,
                initialName = "",
                initialIconKey = null,
                nameEditable = true,
                confirmLabel = stringResource(R.string.add_create),
                error = addChildError,
                onDismiss = {
                    addChildRootId = null
                    addChildError = null
                },
                onConfirm = { name, iconKey ->
                    if (!addChildBusy) {
                        addChildBusy = true
                        vm.addSubcategory(addChildRoot.id, name, iconKey) { result ->
                            addChildBusy = false
                            result.onSuccess { created ->
                                hapticConfirm()
                                addChildRootId = null
                                addChildError = null
                                // 展开到该一级分类的二级网格，新分类已被选中。
                                expandedRootId = addChildRoot.id
                                scrollToChildId = created.id
                            }.onFailure {
                                hapticReject()
                                addChildError = it.userMessage(context, R.string.add_error_create_failed)
                            }
                        }
                    }
                },
            )
        }
    }
}

private fun allCategoriesOf(state: io.github.twc528491.betterledger.viewmodel.AddTransactionUiState): List<Category> =
    state.expenseCategories + state.incomeCategories

@Composable
private fun typeLabel(t: TransactionType): String = stringResource(
    when (t) {
        TransactionType.EXPENSE -> R.string.type_expense
        TransactionType.INCOME -> R.string.type_income
        TransactionType.TRANSFER -> R.string.type_transfer
    },
)

@Composable
private fun editingTypeLabel(t: TransactionType): String = stringResource(
    when (t) {
        TransactionType.EXPENSE -> R.string.add_editing_expense
        TransactionType.INCOME -> R.string.add_editing_income
        TransactionType.TRANSFER -> R.string.add_editing_transfer
    },
)

/** 补记早于账户起始日期的账单：说明影响，确认后把起始日期提前并继续保存。 */
@Composable
private fun MoveAccountStartDialog(
    accounts: List<Account>,
    transactionTime: Long,
    keepsBalance: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    fun dateLabel(ms: Long) = DateLabels.shortDate(TimeUtils.localDateOf(ms), today, locale)
    val transactionDate = dateLabel(transactionTime)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_move_start_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { Text(accountStartsLaterText(it, transactionTime)) }
                Text(
                    stringResource(
                        if (keepsBalance) R.string.add_move_start_effect_calibrated else R.string.add_move_start_effect,
                        transactionDate,
                    ),
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.add_move_start_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** “X 从某日开始记账，这笔账是某日的”；同一天时改为写明时刻。 */
@Composable
internal fun accountStartsLaterText(account: Account, transactionTime: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    val startDate = TimeUtils.localDateOf(account.initialBalanceTime)
    val billDate = TimeUtils.localDateOf(transactionTime)
    val start = DateLabels.shortDate(startDate, today, locale)
    return if (startDate == billDate) {
        val time = Instant.ofEpochMilli(account.initialBalanceTime).atZone(ZoneId.systemDefault())
        stringResource(
            R.string.add_move_start_account_same_day, account.name, start,
            "%02d:%02d".format(time.hour, time.minute),
        )
    } else {
        stringResource(R.string.add_move_start_account, account.name, start, DateLabels.shortDate(billDate, today, locale))
    }
}

/** 账单日期就是校准当天时出现：记账页没有时分输入，由用户说明这笔在校准之前还是之后。 */
@Composable
internal fun BeforeCalibrationSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(fillColor())
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.add_before_calibration), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(if (checked) R.string.add_before_calibration_on else R.string.add_before_calibration_off),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** 类型与分类、大号金额和光标。金额太长时整体缩小，不截断。 */
@Composable
private fun AmountHeader(label: String, amountText: String, currency: String) {
    val draft = AmountEntry.fromStored(amountText)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val density = LocalDensity.current
    val spoken = stringResource(R.string.add_amount_cd, Money.symbolFor(currency) + draft.ifEmpty { "0" })
    Column(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val text = remember(draft, currency, muted) {
            bigAmountText(Money.symbolFor(currency), "", "", muted) +
                if (draft.isEmpty()) AnnotatedString("0", SpanStyle(color = muted)) else AnnotatedString(draft)
        }
        ShrinkToFit(
            text, 60.sp,
            Modifier.clearAndSetSemantics { contentDescription = spoken },
            reservePx = with(density) { 10.dp.roundToPx() },
        ) { size ->
            Box(
                Modifier
                    .padding(start = 6.dp)
                    .size(2.dp, with(density) { (size * 0.8f).toDp() })
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * 分类格：圆标 + 名称。平时圆标为中性填充，选中时圆标填主题色、名称变主题色。
 * 传入 [onLongClick] 时支持长按（一级分类长按菜单），[menu] 为锚定在该格上的弹出菜单。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryTile(
    category: Category,
    selected: Boolean,
    compact: Boolean,
    modifier: Modifier,
    labelOverride: String? = null,
    onLongClick: (() -> Unit)? = null,
    menu: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    val badge = if (compact) 38 else 44
    val interaction = if (onLongClick == null) {
        Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    } else {
        Modifier
            .combinedClickable(
                role = Role.RadioButton,
                onLongClickLabel = stringResource(R.string.add_more_actions),
                onLongClick = onLongClick,
                hapticFeedbackEnabled = false,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .then(interaction)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        menu()
        TonalIconBadge(
            CategoryVisuals.iconFor(category.name, category.type, category.iconKey),
            background = if (selected) MaterialTheme.colorScheme.primary else fillColor(),
            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            contentDescription = null,
            sizeDp = badge,
        )
        Text(
            labelOverride ?: category.name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** 二级网格末尾的“新建”格，尺寸与分类格一致。 */
@Composable
private fun AddCategoryTile(compact: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val badge = if (compact) 38 else 44
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.add_new_subcategory), onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TonalIconBadge(LedgerIcons.Add, fillColor(), MaterialTheme.colorScheme.onSurfaceVariant, null, sizeDp = badge)
        Text(
            stringResource(R.string.add_new),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** 字段格：小标签 + 值；未填写时以弱化占位显示。 */
@Composable
private fun EntryField(
    label: String,
    value: String?,
    placeholder: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(fillColor())
            .clickable(onClick = onClick, role = Role.Button, onClickLabel = stringResource(R.string.add_field_click_label, label))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            value ?: placeholder,
            style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium),
            color = if (value == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (value == null) FontWeight.Normal else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 数字键不画底色；“保存”是墨色大按钮，占右侧三行。 */
@Composable
private fun AmountKeyboard(
    saving: Boolean,
    keyHeight: Dp,
    onKey: (String) -> Unit,
    onSave: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)) {
        Column(modifier = Modifier.weight(3f)) {
            listOf(
                listOf("1", "2", "3"), listOf("4", "5", "6"),
                listOf("7", "8", "9"), listOf(".", "0", AmountEntry.BACKSPACE),
            ).forEach { keys ->
                Row {
                    keys.forEach { key ->
                        KeyCap(Modifier.weight(1f).height(keyHeight), onClick = { onKey(key) }) {
                            if (key == AmountEntry.BACKSPACE) {
                                Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = stringResource(R.string.add_key_backspace),
                                    modifier = Modifier.size(22.dp))
                            } else {
                                Text(key, style = LedgerNumerals.of(MaterialTheme.typography.titleLarge), fontSize = 24.sp,
                                    fontWeight = FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            KeyCap(Modifier.fillMaxWidth().height(keyHeight), onClick = { onKey(AmountEntry.CLEAR) }) {
                Text(stringResource(R.string.add_key_clear), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Surface(
                onClick = onSave,
                enabled = !saving,
                shape = RoundedCornerShape(28.dp),
                color = if (saving) fillColor() else MaterialTheme.colorScheme.inverseSurface,
                contentColor = if (saving) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.fillMaxWidth().height(keyHeight * 3).padding(4.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(if (saving) R.string.add_saving else R.string.action_save),
                        style = MaterialTheme.typography.titleMedium, fontSize = 18.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun KeyCap(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
