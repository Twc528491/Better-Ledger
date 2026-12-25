package io.github.twc528491.betterledger.ui.quickadd

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositing
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.sensing.PaymentChannelLabels
import io.github.twc528491.betterledger.ui.common.CategoryDot
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.categoryTone
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.incomeColor
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.transaction.AccountOptions
import io.github.twc528491.betterledger.ui.transaction.AmountKeypad
import io.github.twc528491.betterledger.ui.transaction.CategorySelection
import io.github.twc528491.betterledger.ui.transaction.DateOptions
import io.github.twc528491.betterledger.ui.transaction.DatePickerSelection
import io.github.twc528491.betterledger.ui.transaction.EntryField
import io.github.twc528491.betterledger.ui.transaction.LabelColumn
import io.github.twc528491.betterledger.ui.transaction.MerchantChoices
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.asString
import io.github.twc528491.betterledger.util.toUiText
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Compose 界面测试用的节点标记。 */
internal object QuickAddTestTags {
    const val CARD = "quick_add_card"
    const val EXPAND_TOGGLE = "quick_add_expand_toggle"
    const val ADVANCED = "quick_add_advanced"
    const val SAVE = "quick_add_save"
    const val DISMISS = "quick_add_dismiss"
    const val AMOUNT = "quick_add_amount"
    const val RESTORE = "quick_add_restore"
    const val LEDGER = "quick_add_ledger"
    const val CLOSE = "quick_add_close"
    const val ALL_CATEGORIES = "quick_add_all_categories"
    const val SWAP = "quick_add_swap"
    const val MESSAGE = "quick_add_message"
    fun quickPick(categoryId: String) = "quick_add_pick_$categoryId"
    fun category(categoryId: String) = "quick_add_category_$categoryId"
}

/** 面板所在窗口给它的条件；悬浮窗和小窗用同一个面板，只有这些不同。 */
internal class PanelSurroundings(
    val width: Dp,
    val screenHeight: Dp,
    /** 导航栏高度；面板底边贴着屏幕，内容避开它。 */
    val navigationBar: Dp,
    /** 系统键盘升起后的高度。 */
    val keyboard: Dp = 0.dp,
    /** 排在后面的付款数。 */
    val waiting: Int = 0,
    /** 悬浮窗拿不到输入焦点，不能打字。 */
    val canType: Boolean = true,
    /** 系统没有让记账小窗弹出来：要打字的地方改为说明怎么允许。 */
    val isTypingBlocked: Boolean = false,
    val onClose: () -> Unit = {},
    /** 从简版换到全版，或要打字。 */
    val onNeedsWindow: () -> Unit = {},
    val onOpenPermission: () -> Unit = {},
    val onAddAccount: () -> Unit = {},
    val onReload: () -> Unit = {},
) {
    /** 手机横过来：先保证按键和正在打字的那一栏看得见。 */
    val isTiny: Boolean get() = screenHeight < 480.dp

    /** 按键上方是标题 48 和金额 68，键盘自己上下留白 28。 */
    val keyHeight: Dp
        get() = when {
            isTiny -> ((screenHeight - 24.dp - 144.dp - (navigationBar - 24.dp).coerceAtLeast(0.dp)) / 4).coerceIn(40.dp, 48.dp)
            screenHeight < 740.dp -> 48.dp
            else -> 54.dp
        }
}

/** 付款面板：简版五个候选和账户，全版再加类型、日期、商家、备注和标签；其余都在同一张面板里替换。 */
@Composable
internal fun PaymentPanel(
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    around: PanelSurroundings,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.panel_title)
    val isTyping = view.page == PanelPage.TEXT
    val isShort = around.screenHeight < 740.dp
    val isTiny = around.isTiny
    val maxHeight = around.screenHeight - when {
        isTiny && isTyping -> 0.dp
        isTiny -> 24.dp
        isTyping && isShort -> 44.dp
        else -> 64.dp
    }
    Column(
        modifier
            .width(around.width)
            .heightIn(max = maxHeight)
            .onGloballyPositioned { stage.panelRect = it.restBounds() }
            .testTag(QuickAddTestTags.CARD)
            .semantics { paneTitle = title },
    ) {
        val problem = panelProblem(state)
        when {
            state.loading -> PanelLoading(stage)
            problem != null -> PanelMessage(state, problem, stage, around)
            else -> PanelBody(state, view, actions, stage, around, isShort)
        }
        // 手势条的 24 已经算在按钮下面的留白里。
        val below = if (isTyping) max(around.keyboard, around.navigationBar - 12.dp) else around.navigationBar - 24.dp
        Spacer(Modifier.height(below.coerceAtLeast(0.dp)))
    }
}

private fun max(a: Dp, b: Dp): Dp = if (a > b) a else b

private enum class PanelProblem { HANDLED, NOT_FOUND, FAILED }

private fun panelProblem(state: QuickAddUiState): PanelProblem? = when {
    state.loading -> null
    state.alreadyHandled -> PanelProblem.HANDLED
    state.notFound -> PanelProblem.NOT_FOUND
    state.payment == null || state.ledgerId == null -> PanelProblem.FAILED
    else -> null
}

@Composable
private fun PanelMessage(state: QuickAddUiState, problem: PanelProblem, stage: PanelStage, around: PanelSurroundings) {
    val text = when (problem) {
        PanelProblem.HANDLED -> stringResource(
            R.string.panel_handled, Money.formatWithCurrency(state.payment?.amount ?: 0L, state.payment?.currency ?: "CNY"),
        )
        PanelProblem.NOT_FOUND -> stringResource(R.string.panel_not_found)
        PanelProblem.FAILED -> state.error?.asString() ?: stringResource(R.string.add_error_load_failed)
    }
    Column(Modifier.stageBlock(stage, "problem", BlockArea.TOP).padding(start = 24.dp, end = 24.dp, top = 30.dp, bottom = 28.dp)) {
        Text(text, Modifier.testTag(QuickAddTestTags.MESSAGE).semantics { liveRegion = LiveRegionMode.Polite }, style = panelText(17, FontWeight.SemiBold))
        Spacer(Modifier.height(26.dp))
        val isFailed = problem == PanelProblem.FAILED
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (isFailed) {
                PlainButton(stringResource(R.string.action_close), isMain = false, around.onClose, Modifier.weight(1f))
            }
            PlainButton(
                stringResource(if (isFailed) R.string.panel_retry else R.string.panel_got_it), isMain = true,
                if (isFailed) around.onReload else around.onClose, Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PlainButton(label: String, isMain: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .height(scaledDp(40f, 12f))
            .background(if (isMain) colors.inverseSurface else fillColor(), RoundedCornerShape(33.dp))
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = panelText(17, FontWeight.SemiBold, if (isMain) colors.inverseOnSurface else colors.onSurface), maxLines = 1)
    }
}

@Composable
private fun PanelLoading(stage: PanelStage) {
    val label = stringResource(R.string.panel_loading)
    val fill = fillColor()
    @Composable fun Bone(width: Dp, height: Dp) = Box(Modifier.size(width, height).background(fill, RoundedCornerShape(10.dp)))
    Column(
        Modifier.stageBlock(stage, "loading", BlockArea.TOP).semantics { contentDescription = label }.padding(horizontal = 24.dp),
    ) {
        Box(Modifier.height(56.dp), contentAlignment = Alignment.BottomStart) { Bone(150.dp, 16.dp) }
        Box(Modifier.height(68.dp), contentAlignment = Alignment.CenterStart) { Bone(136.dp, 42.dp) }
        Box(Modifier.height(scaledDp(24f, 12f)), contentAlignment = Alignment.CenterStart) { Bone(180.dp, 16.dp) }
        Row(Modifier.fillMaxWidth().height(scaledDp(60f, 18f)), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            repeat(6) { Box(Modifier.size(44.dp).background(fill, RoundedCornerShape(22.dp))) }
        }
        Box(Modifier.height(100.dp), contentAlignment = Alignment.CenterStart) { Bone(240.dp, 15.dp) }
        Row(Modifier.padding(top = 16.dp, bottom = 28.dp), Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(scaledDp(72f, 24f)).height(scaledDp(40f, 12f)).background(fill, RoundedCornerShape(33.dp)))
            Box(Modifier.weight(1f).height(scaledDp(40f, 12f)).background(fill, RoundedCornerShape(33.dp)))
        }
    }
}

@Composable
private fun ColumnScope.PanelBody(
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    around: PanelSurroundings,
    isShort: Boolean,
) {
    val page = view.page
    val scope = rememberCoroutineScope()
    val isForm = page == PanelPage.HOME || page == PanelPage.AMOUNT
    val today = LocalDate.now()

    fun enlarge() {
        leaveAmount(view, actions)
        view.isFull = true
        around.onNeedsWindow()
    }

    fun write(field: PanelText) {
        if (around.canType || around.isTypingBlocked) return view.openText(field)
        view.pendingText = field
        around.onNeedsWindow()
    }

    /** 新标签只在“完成”和“记账”时加上并选中；重名就直接选中已有的那个。没加成就留在这一页说明原因。 */
    fun commitTag(then: () -> Unit) {
        val name = view.newTag.trim()
        if (view.isAddingTag) return
        if (view.page != PanelPage.TEXT || view.text != PanelText.NEW_TAG || name.isEmpty()) return then()
        val existing = actions.current.tags.firstOrNull { it.name == name }
        if (existing != null) {
            actions.setSelectedTagIds(actions.current.selectedTagIds + existing.id)
            return then()
        }
        view.isAddingTag = true
        actions.addTag(name) { result ->
            // 等的时候已经离开这一页，就不再接着做。
            if (!view.isAddingTag) return@addTag
            view.isAddingTag = false
            result.onSuccess { then() }.onFailure { view.newTagError = it.toUiText(R.string.add_picker_add_failed) }
        }
    }

    /** 返回：没加成的标签再按一次就放弃。 */
    fun leavePage() = if (view.newTagError != null) view.back() else commitTag { view.back() }

    val form = rememberScrollState(view.formScroll)
    val other = remember(page) { ScrollState(view.pageScroll) }
    // 每个窗口各滚一次；换窗口后接着显示的不再滚。
    val isSelectionShown = remember(page) { booleanArrayOf(view.isSelectedShown) }
    val scroll = if (isForm) form else other
    LaunchedEffect(form) { snapshotFlow { form.value }.collect { view.formScroll = it } }
    LaunchedEffect(other) { snapshotFlow { other.value }.collect { if (view.page == page) view.pageScroll = it } }

    fun record() {
        // 按键之后可能还没重新组合，缺不缺内容以现在的为准。
        val need = PanelNeed.of(actions.current)
        if (need != null) {
            if (view.page != PanelPage.HOME && need != PanelNeed.AMOUNT) {
                leaveAmount(view, actions)
                view.openPage(PanelPage.HOME)
            }
            stage.blink(need.block)
            stage.visibleBottoms[need.block]?.let { bottom ->
                val hidden = bottom - stage.middleRect.bottom + 12 * stage.density
                if (hidden > 0) scope.launch { form.animateScrollTo((form.value + hidden).toInt()) }
            }
            return
        }
        commitTag {
            leaveAmount(view, actions)
            // 只有按下时写着的账户和日期没有再变，才算同意提前起始日期；变了就由编辑器重新问。
            val now = actions.current
            val isAgreed = state.accountsToMoveStart.isNotEmpty() && now.time == state.time &&
                now.accountsToMoveStart.map { it.id } == state.accountsToMoveStart.map { it.id }
            actions.save(moveAccountStart = isAgreed)
        }
    }

    PanelHeader(state, view, actions, stage, around, ::enlarge)
    // 横屏打字时键盘上面只剩一条：只留标题和正在写的那一栏，按“完成”回到主面板再记账。
    val isWritingOnly = around.isTiny && page == PanelPage.TEXT && around.canType
    if (!isWritingOnly) PanelAmountRow(state, view, actions, stage, around.width)
    PanelNotice.of(state)?.takeIf { !(around.isTiny && page == PanelPage.AMOUNT) && state.error == null && !(page == PanelPage.TEXT && (isShort || LocalDensity.current.fontScale > 1.1f)) }
        ?.let { NoticeRow(it, isShortText = !isForm || page == PanelPage.AMOUNT, stage) }
    if (!isForm && !(page == PanelPage.TEXT && view.text != PanelText.NEW_TAG)) {
        PageTitle(state, view, actions, stage, around.width, today, onBack = ::leavePage)
    }

    Box(
        Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .onGloballyPositioned { stage.middleRect = it.restBounds() }
            .middleLayer(stage, scroll),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .onGloballyPositioned { stage.scrolled = scroll.value.toFloat() },
        ) {
            when (page) {
                PanelPage.HOME, PanelPage.AMOUNT ->
                    PanelForm(state, view, actions, stage, around, today, ::enlarge, ::write)
                PanelPage.CATEGORIES -> Column(Modifier.stageBlock(stage, "page-categories", BlockArea.MIDDLE)) {
                    AllCategories(
                        state.categories, state.categoryId,
                        onPick = { id ->
                            pickCategory(state, actions, id)
                            view.back()
                        },
                        onSelectedPlaced = { center ->
                            // 选中的分类在下面时，打开就滚到它；只滚一次，之后由用户自己滑。
                            if (isSelectionShown[0]) return@AllCategories
                            isSelectionShown[0] = true
                            view.isSelectedShown = true
                            val visible = stage.middleRect
                            if (center > visible.bottom - 52 * stage.density) {
                                scope.launch { other.scrollTo((center - visible.center.y).toInt()) }
                            }
                        },
                    )
                }
                PanelPage.CALENDAR -> Column(Modifier.stageBlock(stage, "page-calendar", BlockArea.MIDDLE)) {
                    MonthCalendar(view.month, TimeUtils.localDateOf(state.time), today, onPick = { date ->
                        actions.setTime(withDate(actions.current.time, date))
                        view.back()
                    })
                }
                PanelPage.TAGS -> TagsPage(state, actions, stage) { write(PanelText.NEW_TAG) }
                PanelPage.LEDGERS -> LedgersPage(state, view, actions, stage)
                PanelPage.TEXT -> TextPage(state, view, actions, stage, around, isShort, today, ::leavePage)
            }
        }
    }

    val need = PanelNeed.of(state)
    val toMove = state.accountsToMoveStart
    val message = when {
        view.newTagError != null -> view.newTagError?.asString()
        state.error != null -> state.error.asString()
        // 横屏打字或按数字时没有地方写，按钮上仍写着“提前并记账”，回到主面板再说明。
        toMove.isNotEmpty() && !(around.isTiny && (page == PanelPage.AMOUNT || isWritingOnly)) -> startsLaterText(state)
        else -> null
    }
    if (message != null) {
        Text(
            message,
            Modifier
                .stageBlock(stage, "message", BlockArea.BOTTOM)
                .testTag(QuickAddTestTags.MESSAGE)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(start = 24.dp, end = 24.dp, top = 12.dp),
            style = panelText(14, color = overspendColor()),
        )
    }

    val isSaving = rememberSlowSaving(state.isSaving)
    val label = when {
        isSaving -> R.string.panel_saving
        need != null -> need.label
        state.error != null && state.isSaveError -> R.string.panel_retry
        toMove.isNotEmpty() -> R.string.panel_start_later_record
        else -> R.string.panel_record
    }
    val canPress = !state.isSaving && !state.isSwitchingLedger
    // 一般几十毫秒就存好：按钮先不变色，免得闪一下。
    val look = if (need != null || isSaving || state.isSwitchingLedger) ButtonLook.WAITING else ButtonLook.MAIN
    if (page == PanelPage.AMOUNT) {
        Keypad(view, actions, stage, stringResource(label), look, canPress, around.keyHeight, ::record)
    } else if (!isWritingOnly) {
        PanelButtons(state, view, actions, stage, around, label, look, canPress, need, ::record)
    }
}

private fun pickCategory(state: QuickAddUiState, actions: QuickAddActions, id: String) {
    val category = state.categories.firstOrNull { it.id == id } ?: return
    if (category.parentId == null) actions.selectPrimaryCategory(id) else actions.selectSecondaryCategory(id)
}

/** 保存超过 100ms 才写“正在保存”，一般一闪而过不用提示。 */
@Composable
private fun rememberSlowSaving(isSaving: Boolean): Boolean {
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(isSaving) {
        if (isSaving) delay(100)
        isSlow = isSaving
    }
    return isSlow
}

// ---- 上半部分 ----

@Composable
private fun PanelHeader(
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    around: PanelSurroundings,
    onEnlarge: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val isFull = view.isFull
    val payment = state.payment
    val channel = payment?.let { PaymentChannelLabels.displayName(context, it.channelKey) }.orEmpty()
    // 简版写商家；全版下面有商家一格，不重复。
    val merchant = state.merchantText.takeIf { !isFull && it.isNotBlank() && state.type != TransactionType.TRANSFER }
    val wasFull = remember { isFull }
    val firstType = remember { state.type }
    val fit = if (isFull) typeTabsFit(around.width - (13 + 6 + 48).dp) else 1f
    Row(
        Modifier
            .stageBlock(stage, "header", BlockArea.TOP)
            .fillMaxWidth()
            .height(48.dp)
            .padding(start = 13.dp, end = 6.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 先留出关闭按钮的位置，字号再大它也在。
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Row(if (isFull) Modifier.selectableGroup() else Modifier) {
                val types = if (isFull) TransactionType.entries else listOf(state.type)
                types.forEach { type ->
                    val isSelected = type == state.type
                    androidx.compose.runtime.key(type) {
                        Box(
                            Modifier
                                .height(48.dp)
                                .widthIn(min = 44.dp)
                                .fadeInWhen(!wasFull && type != firstType)
                                .then(
                                    if (isFull) {
                                        Modifier.selectable(isSelected, remember { MutableInteractionSource() }, null, role = Role.Tab) {
                                            leaveAmount(view, actions)
                                            if (view.page != PanelPage.HOME) view.openPage(PanelPage.HOME)
                                            actions.setType(type)
                                        }
                                    } else {
                                        Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onEnlarge)
                                    },
                                )
                                .padding(horizontal = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(typeName(type)), maxLines = 1,
                                style = panelText(
                                    16, if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    when {
                                        !isSelected -> colors.onSurfaceVariant
                                        type == TransactionType.INCOME -> incomeColor()
                                        else -> colors.onSurface
                                    },
                                ).scaled(fit),
                            )
                        }
                    }
                }
            }
            // 只剩一两个字的位置时不写，免得只看到一个省略号。
            val isCutShort = remember { booleanArrayOf(false) }
            androidx.compose.runtime.key(isFull) {
                Text(
                    listOfNotNull(channel, merchant).joinToString(" · "),
                    Modifier.weight(1f).fadeInWhen(isFull != wasFull).drawWithContent { if (!isCutShort[0]) drawContent() },
                    onTextLayout = { isCutShort[0] = it.hasVisualOverflow && it.size.width < with(it.layoutInput.density) { 42.sp.toPx() } },
                    style = panelText(14, color = colors.onSurfaceVariant),
                    textAlign = if (isFull) TextAlign.End else TextAlign.Start,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (!isFull && around.waiting > 0) {
                Text(
                    pluralStringResource(R.plurals.panel_waiting, around.waiting, around.waiting),
                    Modifier.padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = panelText(13, color = colors.onSurfaceVariant),
                )
            }
        }
        IconTap(LedgerIcons.Close, stringResource(R.string.panel_close), 48.dp, 22.dp, Modifier.testTag(QuickAddTestTags.CLOSE), around.onClose)
    }
}

@StringRes
internal fun typeName(type: TransactionType): Int = when (type) {
    TransactionType.EXPENSE -> R.string.type_expense
    TransactionType.INCOME -> R.string.type_income
    TransactionType.TRANSFER -> R.string.type_transfer
}

/** 三个类型标签在 [available] 里要把字缩到几成才放得下；放得下时为 1。 */
@Composable
private fun typeTabsFit(available: Dp): Float {
    val names = TransactionType.entries.map { stringResource(typeName(it)) }
    val style = panelText(16, FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(names, style, density, available) {
        fitScale(available) { k -> names.fold(0.dp) { sum, name -> sum + (measurer.width(name, style.scaled(k), density) + 22.dp).coerceAtLeast(44.dp) } }
    }
}

private fun TextMeasurer.width(text: String, style: TextStyle, density: Density): Dp =
    with(density) { (measure(text, style, maxLines = 1, softWrap = false, density = density).size.width + 1).toDp() }

/** 字要缩到几成，[widthAt] 才不超过 [available]。系统放大字号时大小字的倍数不同，所以缩完要再量。 */
private fun fitScale(available: Dp, widthAt: (Float) -> Dp): Float {
    var k = 1f
    repeat(8) {
        val width = widthAt(k)
        if (width <= available) return k
        k *= (available / width).coerceIn(0.5f, 0.98f)
    }
    return k
}

private fun TextStyle.scaled(k: Float): TextStyle = if (k == 1f) this else copy(fontSize = fontSize * k, lineHeight = lineHeight * k)

/** 换成全版时才出现的文字淡入；打开时就有的不动。 */
@Composable
private fun Modifier.fadeInWhen(isNew: Boolean): Modifier {
    val alpha = remember { Animatable(if (isNew) 0f else 1f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, tween(160, delayMillis = 70)) }
    return graphicsLayer { this.alpha = alpha.value }
}

@Composable
private fun IconTap(icon: ImageVector, label: String, size: Dp, iconSize: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(size).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(iconSize)) }
}

@Composable
private fun NoticeRow(notice: PanelNotice, isShortText: Boolean, stage: PanelStage) {
    val style = panelText(14, color = if (notice == PanelNotice.DUPLICATE) overspendColor() else MaterialTheme.colorScheme.onSurfaceVariant)
    val top = with(LocalDensity.current) { 2.dp.toPx() + (style.lineHeight.toPx() - style.fontSize.toPx()) / 2 }
    Text(
        stringResource(if (isShortText) notice.short else notice.full),
        Modifier
            .stageBlock(stage, "notice", BlockArea.TOP)
            .registerLine(stage, "notice", top)
            .padding(start = 24.dp, end = 24.dp, top = 2.dp, bottom = 8.dp),
        style = style,
    )
}

/** 记下这块第一行字的上沿，金额经过时淡出它。 */
@Composable
private fun Modifier.registerLine(stage: PanelStage, id: String, textTop: Float, isRowOnly: Boolean = false): Modifier {
    DisposableEffect(stage, id) { onDispose { stage.lines.remove(id) } }
    return onGloballyPositioned { stage.lines[id] = (it.restBounds().top + textTop) to isRowOnly }
}

@Composable
private fun PageTitle(
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    width: Dp,
    today: LocalDate,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val title = when (view.page) {
        PanelPage.CATEGORIES -> R.string.quick_add_all_categories
        PanelPage.CALENDAR -> R.string.add_field_date
        PanelPage.TAGS -> R.string.add_field_tags
        PanelPage.LEDGERS -> R.string.quick_add_ledger_label
        else -> R.string.panel_new_tag_title
    }
    val id = "title-${view.page}"
    val top = with(LocalDensity.current) { 22.dp.toPx() - 7.5f * fontScale * density }
    val back = stringResource(R.string.action_back)
    Row(
        Modifier
            .stageBlock(stage, id, BlockArea.TOP)
            .registerLine(stage, id, top)
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val name = stringResource(title)
        val fit = if (view.page == PanelPage.CALENDAR) calendarTitleFit(name, view.month, width) else TitleFit(true, 1f)
        Row(
            Modifier
                .offset(x = (-7).dp)
                .height(44.dp)
                .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClickLabel = back, onClick = onBack)
                .semantics(mergeDescendants = true) { contentDescription = "$back，$name" }
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(LedgerIcons.ChevronLeft, null, Modifier.size(20.dp))
            if (fit.showsName) Text(name, Modifier.semantics { heading() }, style = panelText(15, FontWeight.SemiBold), maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        if (view.page == PanelPage.TAGS && state.tags.isNotEmpty()) {
            Text(stringResource(R.string.panel_multiple), style = panelText(12, color = colors.onSurfaceVariant))
        }
        if (view.page == PanelPage.CALENDAR) {
            val locale = LocalConfiguration.current.locales[0]
            if (TimeUtils.localDateOf(state.time) != today || view.month != YearMonth.from(today)) {
                Box(
                    Modifier
                        .height(44.dp)
                        .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) {
                            actions.setTime(withDate(actions.current.time, today))
                            view.back()
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.label_today), maxLines = 1,
                        style = panelText(14, FontWeight.SemiBold, colors.primary).scaled(fit.scale),
                    )
                }
            }
            IconTap(LedgerIcons.ChevronLeft, stringResource(R.string.panel_previous_month), 44.dp, 20.dp) { view.month = view.month.minusMonths(1) }
            Text(DateLabels.yearMonth(view.month, locale), style = panelText(14).scaled(fit.scale), maxLines = 1)
            IconTap(LedgerIcons.ChevronRight, stringResource(R.string.panel_next_month), 44.dp, 20.dp, Modifier.offset(x = 19.dp)) {
                view.month = view.month.plusMonths(1)
            }
        }
    }
}

private class TitleFit(val showsName: Boolean, val scale: Float)

/**
 * 日期页标题这一行：字号很大时先不写“日期”，只留返回箭头，仍放不下再缩小“今天”和月份；两边的箭头始终是 44dp。
 * 按一年里最宽的月份算，也总给“今天”留位置，翻月时不会忽大忽小。
 */
@Composable
private fun calendarTitleFit(name: String, month: YearMonth, width: Dp): TitleFit {
    val locale = LocalConfiguration.current.locales[0]
    val today = stringResource(R.string.label_today)
    val titleStyle = panelText(15, FontWeight.SemiBold)
    val todayStyle = panelText(14, FontWeight.SemiBold)
    val style = panelText(14)
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val density = LocalDensity.current
    return remember(name, today, month.year, width, locale, titleStyle, todayStyle, style, density) {
        fun needed(k: Float) = measurer.width(today, todayStyle.scaled(k), density) +
            (1..12).maxOf { measurer.width(DateLabels.yearMonth(month.withMonth(it), locale), style.scaled(k), density) }
        // 左右留白 48，返回箭头 34，“今天”左右 20，两个箭头 88；多留 2 给取整。
        val available = width - (48 + 34 + 20 + 88 + 2).dp
        TitleFit(measurer.width(name, titleStyle, density) + needed(1f) <= available, fitScale(available, ::needed))
    }
}

// ---- 主面板 ----

@Composable
private fun PanelForm(
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    around: PanelSurroundings,
    today: LocalDate,
    onEnlarge: () -> Unit,
    onWrite: (PanelText) -> Unit,
) {
    val isTransfer = state.type == TransactionType.TRANSFER
    if (!isTransfer) {
        CategoryBlock(state, view, actions, stage, around.width)
        Spacer(Modifier.height(4.dp))
    } else {
        Spacer(Modifier.height(6.dp))
    }

    val need = PanelNeed.of(state)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val warn = overspendColor()
    if (state.accounts.isEmpty()) {
        NoAccounts(stage, around.onAddAccount)
    } else {
        val needsAccount = need == PanelNeed.ACCOUNT || need == PanelNeed.FROM
        AccountRow(
            stage, view, "account", stringResource(if (isTransfer) R.string.add_transfer_from else R.string.add_field_account),
            state.accounts, state.accountId, if (needsAccount || state.isAccountGuessed) warn else muted, needsAccount,
            actions::setAccountId,
        )
        if (isTransfer) {
            Row(
                Modifier
                    .stageBlock(stage, "swap", BlockArea.MIDDLE)
                    .testTag(QuickAddTestTags.SWAP)
                    .padding(start = LabelColumn + 7.dp)
                    .height(44.dp)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) {
                        if (state.targetAccountId == null) stage.blink("to") else actions.swapAccounts()
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(LedgerIcons.Swap, null, Modifier.size(18.dp), tint = muted)
                Text(stringResource(R.string.add_swap_accounts), style = panelText(13, color = muted), maxLines = 1)
            }
            AccountRow(
                stage, view, "to", stringResource(R.string.add_transfer_to), state.accounts.filter { it.id != state.accountId },
                state.targetAccountId, if (need == PanelNeed.TO) warn else muted, need == PanelNeed.TO, actions::setTargetAccountId,
            )
        }
    }

    if (view.page == PanelPage.AMOUNT) return
    if (view.isFull) {
        DetailsBlock(state, view, actions, stage, today, onWrite)
    } else {
        MoreRow(state, stage, today, onEnlarge)
    }
}

@Composable
private fun CategoryBlock(state: QuickAddUiState, view: PanelView, actions: QuickAddActions, stage: PanelStage, width: Dp) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val titleStyle = panelText(15, FontWeight.SemiBold)
    val reasonStyle = panelText(13, color = colors.onSurfaceVariant)
    val selected = state.categories.firstOrNull { it.id == state.categoryId }
    val full = selected?.let { CategorySelection.label(state.categories, it.id) } ?: selected?.name
    val reason = shortReason(state.predictionReason)?.takeIf { selected != null && state.isCategoryPredicted }?.let { stringResource(it) }
    val room = with(density) { (width - 48.dp).toPx() }
    fun wide(text: String, style: androidx.compose.ui.text.TextStyle) = measurer.measure(text, style, maxLines = 1).size.width.toFloat()
    val title = when {
        selected == null -> stringResource(R.string.panel_choose_category)
        full != null && wide(full, titleStyle) <= room -> full
        else -> selected.name
    }
    // 放不下时先省略依据。
    val showsReason = reason != null && wide(title, titleStyle) + with(density) { 8.dp.toPx() } + wide(reason, reasonStyle) <= room
    val titleTop = with(density) { (scaledDp(24f, 12f).toPx() - 15.sp.toPx()) / 2 }
    Column(Modifier.stageBlock(stage, "category", BlockArea.MIDDLE).registerBottom(stage, "category")) {
        Row(
            Modifier
                .registerLine(stage, "category", titleTop, isRowOnly = true)
                .drawnAlpha(stage) { it.nextLineAlpha }
                .fillMaxWidth()
                .height(scaledDp(24f, 12f))
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f, fill = false), style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showsReason) Text(reason!!, style = reasonStyle, maxLines = 1)
        }
        val choices = QuickAddCategories.firstRow(state.categories, state.candidateCategories, state.pinnedCategoryId, state.categoryId)
        val index = choices.indexOfFirst { it.category.id == state.categoryId }
        SideEffect { stage.selectedTile = index }
        DisposableEffect(stage) {
            onDispose {
                stage.tiles.clear()
                stage.selectedTile = -1
            }
        }
        val cell = (width - 48.dp - 44.dp * 6) / 5 + 44.dp
        val margin = 24.dp - (cell - 44.dp) / 2
        Row(Modifier.padding(horizontal = margin).selectableGroup()) {
            repeat(5) { i ->
                val choice = choices.getOrNull(i)
                if (choice == null) {
                    SideEffect { stage.tiles.remove(i) }
                    Spacer(Modifier.weight(1f))
                } else {
                    val category = choice.category
                    val tone = categoryTone(category.id)
                    CategoryTile(
                        stage, i, CategoryVisuals.iconFor(category.name, category.type, category.iconKey), tone.badge, tone.icon,
                        choice.label, category.id == state.categoryId, cell,
                        Modifier.weight(1f).testTag(QuickAddTestTags.quickPick(category.id)),
                    ) { pickCategory(state, actions, category.id) }
                }
            }
            CategoryTile(
                stage, 5, LedgerIcons.AllCategories, fillColor(), colors.onSurface, stringResource(R.string.panel_all), null, cell,
                Modifier.weight(1f).testTag(QuickAddTestTags.ALL_CATEGORIES),
            ) {
                leaveAmount(view, actions)
                view.openPage(PanelPage.CATEGORIES)
            }
        }
    }
}

@Composable
private fun CategoryTile(
    stage: PanelStage,
    index: Int,
    icon: ImageVector,
    background: Color,
    tint: Color,
    label: String,
    /** “全部”不是选项，为 null。 */
    isSelected: Boolean?,
    cell: Dp,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(120), label = "tile")
    val click = if (isSelected == null) Modifier.clickable(interaction, null, role = Role.Button, onClick = onClick)
        else Modifier.selectable(isSelected, interaction, null, role = Role.RadioButton, onClick = onClick)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val color = if (isSelected == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val style = panelText(13, if (isSelected == true) FontWeight.SemiBold else FontWeight.Normal, color)
    val nameWidth = min((if (density.fontScale > 1f) 52f else 48f), cell.value - 5)
    // 名称稍长时缩小一点，最多小两号，再长就省略。
    val size = remember(label, style, nameWidth, density) {
        val natural = measurer.measure(label, style, maxLines = 1).size.width / density.density
        (13f * (nameWidth / natural)).coerceIn(13f - 2f / density.fontScale, 13f)
    }
    Column(
        modifier.height(scaledDp(60f, 18f)).then(click),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CategoryDot(
            icon, background, tint, isSelected == true, 44.dp,
            Modifier
                .onGloballyPositioned { stage.tiles[index] = it.restBounds().center }
                .drawWithContent {
                    stage.tick.longValue
                    // 图标正从胶囊飞来，到了再显示。
                    val frame = stage.frame
                    if (!(index == 0 && frame?.isDotHidden == true)) drawContent()
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            iconSize = 24.dp,
        )
        Text(
            label, Modifier.widthIn(max = nameWidth.dp), style = style.copy(fontSize = size.sp, lineHeight = 17.sp),
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 记下这块看得见的下沿，移动中按钮不会压到它。 */
@Composable
private fun Modifier.registerBottom(stage: PanelStage, id: String, height: Float? = null): Modifier {
    DisposableEffect(stage, id) { onDispose { stage.visibleBottoms.remove(id) } }
    return onGloballyPositioned {
        val r = it.restBounds()
        stage.visibleBottoms[id] = if (height == null) r.bottom else r.center.y + height / 2
    }
}

@Composable
private fun AccountRow(
    stage: PanelStage,
    view: PanelView,
    id: String,
    label: String,
    accounts: List<io.github.twc528491.betterledger.domain.model.Account>,
    selectedId: String?,
    labelColor: Color,
    isMissing: Boolean,
    onSelect: (String) -> Unit,
) {
    val pill = with(LocalDensity.current) { scaledDp(16f, 18f).toPx() }
    val top = with(LocalDensity.current) { 24.dp.toPx() - 7.5.sp.toPx() }
    AccountOptions(
        label, accounts, selectedId, onSelect,
        Modifier.stageBlock(stage, id, BlockArea.MIDDLE).registerBottom(stage, id, pill).registerLine(stage, id, top),
        labelColor = labelColor,
        labelWeight = if (isMissing) FontWeight.SemiBold else FontWeight.Normal,
        listState = rememberPanelList(view, id),
    )
}

/** 横滑位置记在草稿里，换窗口时不跳。 */
@Composable
private fun rememberPanelList(view: PanelView, id: String): LazyListState {
    val state = remember(view, id) {
        val (index, offset) = view.listPositions[id] ?: (0 to 0)
        LazyListState(index, offset)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }.collect { view.listPositions[id] = it }
    }
    return state
}

@Composable
private fun NoAccounts(stage: PanelStage, onAdd: () -> Unit) {
    Row(
        Modifier.stageBlock(stage, "account", BlockArea.MIDDLE).registerBottom(stage, "account").fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.panel_no_accounts), Modifier.weight(1f), style = panelText(15, color = overspendColor()))
        Text(
            stringResource(R.string.panel_new_account),
            Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onAdd).padding(vertical = 14.dp),
            style = panelText(15, FontWeight.SemiBold, MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun MoreRow(state: QuickAddUiState, stage: PanelStage, today: LocalDate, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val date = TimeUtils.localDateOf(state.time)
    val changed = listOfNotNull(
        state.ledgers.firstOrNull { it.id == state.ledgerId }?.name?.takeIf { state.ledgerId != state.payment?.ledgerId },
        dayName(date, today).takeIf { date != TimeUtils.localDateOf(state.payment?.occurredAt ?: state.time) },
        state.note.takeIf { it.isNotBlank() },
        state.tags.filter { it.id in state.selectedTagIds }.joinToString(stringResource(R.string.add_tag_separator)) { it.name }.ifEmpty { null },
    )
    val text = with(LocalDensity.current) { 14.sp.toPx() }
    Row(
        Modifier
            .stageBlock(stage, "more", BlockArea.MIDDLE)
            .registerBottom(stage, "more", text)
            .testTag(QuickAddTestTags.EXPAND_TOGGLE)
            .padding(top = 4.dp)
            .fillMaxWidth()
            .height(44.dp)
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            changed.joinToString(" · ").ifEmpty { stringResource(R.string.panel_details) },
            Modifier.weight(1f, fill = false), style = panelText(14, color = muted), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Icon(LedgerIcons.ChevronDown, null, Modifier.size(16.dp), tint = muted)
    }
}

@Composable
private fun dayName(date: LocalDate, today: LocalDate): String = when (date) {
    today -> stringResource(R.string.label_today)
    today.minusDays(1) -> stringResource(R.string.label_yesterday)
    else -> DateLabels.shortDate(date, today, LocalConfiguration.current.locales[0])
}

@Composable
private fun DetailsBlock(
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    today: LocalDate,
    onWrite: (PanelText) -> Unit,
) {
    Column(Modifier.stageBlock(stage, "details", BlockArea.MIDDLE).registerBottom(stage, "details").testTag(QuickAddTestTags.ADVANCED)) {
        val date = TimeUtils.localDateOf(state.time)
        DateOptions(
            selected = date, today = today,
            onSelect = { actions.setTime(withDate(actions.current.time, it)) },
            onOpenPicker = {
                view.month = YearMonth.from(date)
                view.openPage(PanelPage.CALENDAR)
            },
            modifier = Modifier.padding(top = 10.dp),
            firstDate = view.firstDate,
            onScrolled = { view.firstDate = it },
        )
        val optional = stringResource(R.string.add_placeholder_optional)
        val separator = stringResource(R.string.add_tag_separator)
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp), Arrangement.spacedBy(8.dp)) {
            if (state.type != TransactionType.TRANSFER) {
                EntryField(stringResource(R.string.add_field_merchant), state.merchantText.ifBlank { null }, optional, Modifier.weight(1f)) {
                    onWrite(PanelText.MERCHANT)
                }
            }
            EntryField(stringResource(R.string.add_field_note), state.note.ifBlank { null }, optional, Modifier.weight(1f)) {
                onWrite(PanelText.NOTE)
            }
            val names = state.tags.filter { it.id in state.selectedTagIds }.map { it.name }
            BoxWithConstraints(Modifier.weight(1f)) {
                // 放不下时写个数，不留半个顿号。
                val measurer = rememberTextMeasurer()
                val style = panelText(14, FontWeight.Medium)
                val room = with(LocalDensity.current) { (maxWidth - 24.dp).toPx() }
                val more = if (names.size > 1) stringResource(R.string.panel_tag_more, names.first(), names.size - 1) else ""
                val count = stringResource(R.string.panel_tag_count, names.size)
                val shown = when {
                    names.isEmpty() -> null
                    names.size == 1 -> names.first()
                    else -> listOf(names.joinToString(separator), more).firstOrNull { measurer.measure(it, style, maxLines = 1).size.width <= room } ?: count
                }
                EntryField(stringResource(R.string.add_field_tags), shown, optional, Modifier.fillMaxWidth()) { view.openPage(PanelPage.TAGS) }
            }
        }
    }
}

// ---- 其他页 ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsPage(state: QuickAddUiState, actions: QuickAddActions, stage: PanelStage, onNew: () -> Unit) {
    FlowRow(
        Modifier.stageBlock(stage, "page-tags", BlockArea.MIDDLE).fillMaxWidth().padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.tags.forEach { tag ->
            val isSelected = tag.id in state.selectedTagIds
            ChoicePill(
                tag.name, isSelected,
                {
                    val selected = actions.current.selectedTagIds
                    actions.setSelectedTagIds(if (tag.id in selected) selected - tag.id else selected + tag.id)
                },
                padding = 16.dp, filled = true, multiple = true,
            )
        }
        Row(
            Modifier
                .height(48.dp)
                .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onNew)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val accent = MaterialTheme.colorScheme.primary
            Icon(LedgerIcons.Add, null, Modifier.size(18.dp), tint = accent)
            Text(stringResource(R.string.panel_new_tag), style = panelText(15, FontWeight.SemiBold, accent), maxLines = 1)
        }
    }
}

@Composable
private fun LedgersPage(state: QuickAddUiState, view: PanelView, actions: QuickAddActions, stage: PanelStage) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.stageBlock(stage, "page-ledgers", BlockArea.MIDDLE).selectableGroup()) {
        state.ledgers.forEach { ledger ->
            val isSelected = ledger.id == state.ledgerId
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .selectable(isSelected, remember { MutableInteractionSource() }, null, role = Role.RadioButton) {
                        actions.selectLedger(ledger.id)
                        view.back()
                    }
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    ledger.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = panelText(
                        16, if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        if (isSelected) colors.primary else colors.onSurface,
                    ),
                )
                if (isSelected) Icon(LedgerIcons.Check, null, Modifier.size(20.dp), tint = colors.primary)
            }
        }
    }
}

@Composable
private fun TextPage(
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    around: PanelSurroundings,
    isShort: Boolean,
    today: LocalDate,
    onDone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.stageBlock(stage, "page-text", BlockArea.MIDDLE)) {
        if (!around.canType) {
            TypingBlocked(around.onOpenPermission, onDone)
            return@Column
        }
        val isTag = view.text == PanelText.NEW_TAG
        if (!isTag && !around.isTiny) {
            Text(
                billSummary(state, today),
                Modifier.padding(horizontal = 24.dp).height(scaledDp(18f, 14f)).padding(top = 6.dp),
                style = panelText(14, color = colors.onSurfaceVariant), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val fields = when {
            isTag -> listOf(PanelText.NEW_TAG)
            state.type == TransactionType.TRANSFER -> listOf(PanelText.NOTE)
            else -> listOf(PanelText.MERCHANT, PanelText.NOTE)
        }
        val content: @Composable (Modifier) -> Unit = { each ->
            fields.forEach { field ->
                androidx.compose.runtime.key(field) {
                    TypedField(
                        label = stringResource(
                            when (field) {
                                PanelText.MERCHANT -> R.string.add_field_merchant
                                PanelText.NOTE -> R.string.add_field_note
                                PanelText.NEW_TAG -> R.string.add_picker_name
                            },
                        ),
                        value = when (field) {
                            PanelText.MERCHANT -> state.merchantText
                            PanelText.NOTE -> state.note
                            PanelText.NEW_TAG -> view.newTag
                        },
                        isActive = view.text == field,
                        onActivate = { view.text = field },
                        onChange = {
                            when (field) {
                                PanelText.MERCHANT -> actions.setMerchantText(it)
                                PanelText.NOTE -> actions.setNote(it)
                                PanelText.NEW_TAG -> {
                                    view.newTag = it
                                    view.newTagError = null
                                }
                            }
                        },
                        onDone = onDone,
                        modifier = each,
                    )
                }
            }
        }
        if (isShort) {
            Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp), Arrangement.spacedBy(8.dp)) { content(Modifier.weight(1f)) }
        } else {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp), Arrangement.spacedBy(8.dp)) { content(Modifier.fillMaxWidth()) }
        }
        if (view.text == PanelText.MERCHANT) UsedMerchants(state, actions)
    }
}

@Composable
private fun billSummary(state: QuickAddUiState, today: LocalDate): String {
    fun account(id: String?) = state.accounts.firstOrNull { it.id == id }?.name
    val what = if (state.type == TransactionType.TRANSFER) stringResource(R.string.type_transfer)
        else CategorySelection.label(state.categories, state.categoryId) ?: stringResource(R.string.panel_need_category)
    val from = account(state.accountId) ?: stringResource(R.string.panel_need_account)
    val accounts = if (state.type != TransactionType.TRANSFER) from
        else stringResource(R.string.panel_transfer_summary, from, account(state.targetAccountId) ?: stringResource(R.string.label_not_selected))
    return listOf(what, accounts, dayName(TimeUtils.localDateOf(state.time), today)).joinToString(" · ")
}

/** 安全锁开启时没有已有商家可选，只说明原因。 */
@Composable
private fun UsedMerchants(state: QuickAddUiState, actions: QuickAddActions) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (state.blindMode) {
        Text(
            stringResource(R.string.quick_add_blind_mode_merchant_hint),
            Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp), style = panelText(12, color = muted),
        )
        return
    }
    val merchants = MerchantChoices.distinctByName(state.merchantOptions.ifEmpty { state.merchants }, state.merchantId).take(30)
    if (merchants.isEmpty()) return
    Row(Modifier.padding(top = 6.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.panel_used_merchants),
            Modifier.width(LabelColumn).padding(start = 24.dp), style = panelText(12, color = muted), maxLines = 1,
        )
        Box(Modifier.size(1.dp, 14.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)))
        LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(start = 6.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            items(merchants, key = { it.id }) { merchant ->
                ChoicePill(merchant.name, merchant.id == state.merchantId || merchant.name == state.merchantText, { actions.pickExistingMerchant(merchant.id) })
            }
        }
    }
}

@Composable
private fun TypingBlocked(onOpen: () -> Unit, onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth().heightIn(min = 52.dp)
            .background(fillColor(), RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.panel_blocked), Modifier.weight(1f), style = panelText(15))
        listOf(R.string.action_back to onBack, R.string.panel_blocked_action to onOpen).forEach { (label, onClick) ->
            Text(
                stringResource(label),
                Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
                    .padding(horizontal = 10.dp, vertical = 14.dp),
                style = panelText(15, FontWeight.SemiBold, colors.primary), maxLines = 1,
            )
        }
    }
}

@Composable
private fun TypedField(
    label: String,
    value: String,
    isActive: Boolean,
    onActivate: () -> Unit,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(isActive) { if (isActive) runCatching { focus.requestFocus() } }
    val background by animateColorAsState(if (isActive) colors.primaryContainer else fillColor(), tween(160), label = "field")
    Row(
        modifier
            .heightIn(min = scaledDp(24f, 28f))
            .background(background, RoundedCornerShape(14.dp))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onActivate),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = 14.dp, top = 7.dp, bottom = 7.dp, end = 4.dp)) {
            Text(label, style = panelText(12, color = if (isActive) colors.primary else colors.onSurfaceVariant), maxLines = 1)
            BasicTextField(
                value, onChange,
                Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { if (it.isFocused) onActivate() }.semantics { contentDescription = label },
                textStyle = panelText(15),
                singleLine = true,
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                decorationBox = { inner ->
                    if (value.isEmpty() && !isActive) {
                        Text(stringResource(R.string.add_placeholder_optional), style = panelText(15, color = colors.onSurfaceVariant), maxLines = 1)
                    }
                    inner()
                },
            )
        }
        if (isActive && value.isNotEmpty()) {
            IconTap(LedgerIcons.Close, stringResource(R.string.action_clear), 44.dp, 16.dp) { onChange("") }
        }
    }
}

// ---- 下半部分 ----

@Composable
private fun startsLaterText(state: QuickAddUiState): String {
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    val accounts = state.accountsToMoveStart
    val account = accounts.first()
    return stringResource(
        R.string.panel_start_later,
        accounts.joinToString(stringResource(R.string.add_tag_separator)) { it.name },
        DateLabels.shortDate(TimeUtils.localDateOf(account.initialBalanceTime), today, locale),
        DateLabels.shortDate(TimeUtils.localDateOf(state.time), today, locale),
    )
}

private enum class ButtonLook { MAIN, WAITING, QUIET }

@Composable
private fun PanelButtons(
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    around: PanelSurroundings,
    @StringRes label: Int,
    look: ButtonLook,
    canPress: Boolean,
    need: PanelNeed?,
    onRecord: () -> Unit,
) {
    val scale = LocalDensity.current.fontScale
    val isTyping = view.page == PanelPage.TEXT
    val asks = PanelNotice.of(state) == PanelNotice.DUPLICATE && !isTyping && state.error == null
    val isNarrow = (around.width - 58.dp) / 2 < 120.dp * scale
    val isStacked = asks && isNarrow && view.page == PanelPage.HOME
    val spells = asks && (!isNarrow || isStacked)
    val main = if (spells && need == null && label == R.string.panel_record) R.string.panel_record_two else label
    val size = if (spells) 15 else 16
    val ignore: @Composable (Modifier) -> Unit = { m ->
        PanelButton(
            stage, isPrimary = false, stringResource(if (spells) R.string.panel_ignore_same else R.string.panel_ignore), ButtonLook.QUIET, size,
            isTall = false, canPress, m.testTag(QuickAddTestTags.DISMISS), actions::dismissPayment,
        )
    }
    val record: @Composable (Modifier) -> Unit = { m ->
        PanelButton(
            stage, isPrimary = true, stringResource(main), look, if (main == R.string.panel_record_two) 15 else 17,
            isTall = false, canPress, m.testTag(QuickAddTestTags.SAVE), onRecord,
        )
    }
    val edge = Modifier
        .stageBlock(stage, "buttons", BlockArea.BOTTOM)
        .fillMaxWidth()
        .padding(start = 24.dp, end = 24.dp, top = if (isTyping) 12.dp else 16.dp, bottom = if (isTyping) 12.dp else 28.dp)
    if (isStacked) {
        Column(edge, Arrangement.spacedBy(10.dp)) {
            record(Modifier.fillMaxWidth())
            ignore(Modifier.fillMaxWidth())
        }
    } else {
        Row(edge, Arrangement.spacedBy(10.dp)) {
            ignore(if (spells) Modifier.weight(1f) else Modifier.width(scaledDp(72f, 24f)))
            record(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Keypad(
    view: PanelView,
    actions: QuickAddActions,
    stage: PanelStage,
    label: String,
    look: ButtonLook,
    canPress: Boolean,
    keyHeight: Dp,
    onRecord: () -> Unit,
) {
    DisposableEffect(stage) { onDispose { stage.firstKeyTop = null } }
    val textHalf = with(LocalDensity.current) { 24.sp.toPx() * 0.4f }
    val lead = with(LocalDensity.current) { (8.dp + keyHeight / 2).toPx() }
    AmountKeypad(
        keyHeight = keyHeight,
        onKey = { pressAmount(view, actions, it) },
        cornerLabel = stringResource(R.string.action_done),
        cornerColor = MaterialTheme.colorScheme.primary,
        onCorner = { leaveAmount(view, actions) },
        actionLabel = label,
        onAction = onRecord,
        modifier = Modifier
            .stageBlock(stage, "keypad", BlockArea.BOTTOM)
            .onGloballyPositioned { stage.firstKeyTop = it.restBounds().top + lead - textHalf }
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
        action = { m ->
            PanelButton(stage, isPrimary = true, label, look, 18, isTall = true, canPress, m.testTag(QuickAddTestTags.SAVE), onRecord)
        },
    )
}

/**
 * 底部的大按钮。底色和文字都登记给动画：按下后它自己变成结果胶囊，打开数字键盘时变成右侧的高按钮。
 * 缺内容时仍可点，用来提示缺哪一行。
 */
@Composable
private fun PanelButton(
    stage: PanelStage,
    isPrimary: Boolean,
    label: String,
    look: ButtonLook,
    fontSize: Int,
    isTall: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val target = when (look) {
        ButtonLook.MAIN -> colors.inverseSurface
        ButtonLook.WAITING -> if (io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme.current) Color(0xFF3F424A) else Color(0xFFD8DAE0)
        ButtonLook.QUIET -> fillColor()
    }
    val background by animateColorAsState(target, tween(160), label = "button")
    val content = if (look == ButtonLook.MAIN) colors.inverseOnSurface else colors.onSurface
    val style = panelText(fontSize, if (isPrimary) FontWeight.SemiBold else FontWeight.Normal, content).copy(textAlign = TextAlign.Center)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.98f else 1f, tween(120), label = "press")
    var width by remember { mutableStateOf(0) }
    val text: TextLayoutResult? = remember(label, style, width, density) {
        if (width == 0) return@remember null
        val limit = Constraints(maxWidth = (width - 8 * density.density).toInt().coerceAtLeast(1))
        // 放不下时缩小，不截断。
        generateSequence(1f) { it * 0.92f }.take(8)
            .map { k -> measurer.measure(label, style.copy(fontSize = style.fontSize * k, lineHeight = style.lineHeight * k), maxLines = if (isTall) 3 else 1, constraints = limit) }
            .let { all -> all.firstOrNull { !it.hasVisualOverflow } ?: all.last() }
    }
    val holder = remember { arrayOf(Rect.Zero) }
    fun publish() {
        val rect = holder[0]
        if (rect.isEmpty) return
        val button = ButtonGeometry(
            rect, min(if (isTall) 28 * density.density else rect.height / 2, rect.height / 2), target, content,
            text?.let { with(density) { it.layoutInput.style.fontSize.toPx() } } ?: 0f, text, isTall,
        )
        if (isPrimary) stage.primary = button else stage.secondary = button
    }
    SideEffect { publish() }
    DisposableEffect(stage) {
        onDispose { if (isPrimary) stage.primary = null else stage.secondary = null }
    }
    Box(
        modifier
            .then(if (isTall) Modifier else Modifier.height(scaledDp(40f, 12f)))
            .onSizeChanged { width = it.width }
            .onGloballyPositioned {
                holder[0] = it.restBounds()
                publish()
            }
            .clickable(interaction, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                this.text = AnnotatedString(label)
                if (look == ButtonLook.WAITING) disabled()
            }
            .drawnAlpha(stage) { if (isPrimary) it.primaryAlpha else it.secondaryAlpha }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val radius = if (isTall) 28.dp.toPx() else size.height / 2
                drawRoundRect(background, cornerRadius = CornerRadius(min(radius, size.height / 2)))
                text?.let { drawText(it, content, Offset((size.width - it.size.width) / 2, (size.height - it.size.height) / 2)) }
            },
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawText(layout: TextLayoutResult, color: Color, topLeft: Offset) =
    with(androidx.compose.ui.text.TextPainter) {
        drawContext.canvas.save()
        drawContext.canvas.translate(topLeft.x, topLeft.y)
        paint(drawContext.canvas, layout)
        drawContext.canvas.restore()
    }

/** 滚动区整体的位移、缩放和上下渐隐。 */
@Composable
private fun Modifier.middleLayer(stage: PanelStage, scroll: ScrollState): Modifier {
    val layer = rememberGraphicsLayer()
    return drawWithContent {
        stage.tick.longValue
        val frame = stage.frame
        val move = frame?.middle ?: BlockFrame.Rest
        val extra = frame?.middleFade
        val above = scroll.value.toFloat()
        val below = if (scroll.maxValue == Int.MAX_VALUE) 0f else (scroll.maxValue - scroll.value).toFloat()
        // 录制图层时不能换算 dp：那时的换算会绕回自己。
        val fadeAbove = min(20.dp.toPx(), above)
        val fadeBelow = min(28.dp.toPx(), below)
        layer.record {
            this@drawWithContent.drawContent()
            if (above > 2f) {
                val h = fadeAbove
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, h), size = size.copy(height = h), blendMode = BlendMode.DstIn)
            }
            if (below > 2f) {
                val h = fadeBelow
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - h, size.height),
                    Offset(0f, size.height - h), size.copy(height = h), blendMode = BlendMode.DstIn,
                )
            }
            if (extra != null) {
                val from = extra.solidUntil - stage.middleRect.top
                val to = extra.goneAt - stage.middleRect.top
                drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), from, maxOf(to, from + 1f)), blendMode = BlendMode.DstIn)
            }
        }
        // 渐隐只能作用在自己这一层上，否则会把面板也擦透。
        layer.compositingStrategy = if (above > 2f || below > 2f || extra != null) LayerCompositing.Offscreen else LayerCompositing.Auto
        layer.pivotOffset = Offset(size.width / 2, size.height / 2)
        layer.scaleX = move.scale
        layer.scaleY = move.scale
        layer.translationX = move.dx
        layer.translationY = move.dy
        drawLayer(layer)
    }
}

/** 只换日期，时刻不变。 */
private fun withDate(time: Long, date: LocalDate): Long = DatePickerSelection.withPickedDate(time, date, ZoneId.systemDefault())
