package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.FIGURE_TRANSITION_MS
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.ListCaption
import io.github.twc528491.betterledger.ui.common.OtherCategoryColor
import io.github.twc528491.betterledger.ui.common.ShrinkingAmount
import io.github.twc528491.betterledger.ui.common.TonalIconBadge
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.animatedMinor
import io.github.twc528491.betterledger.ui.common.badgeTones
import io.github.twc528491.betterledger.ui.common.categoryColor
import io.github.twc528491.betterledger.ui.common.floatingBarClearance
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import io.github.twc528491.betterledger.ui.theme.LocalUiStyle
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.ui.theme.readableOn
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.CategoryGroupStat
import io.github.twc528491.betterledger.viewmodel.StatisticsUiState

/** 圆环的一段，同时是列表的一行。 */
internal data class BreakdownSlice(
    val key: String,
    val amount: Long,
    val count: Int,
    /** 单个一级分类；并在一起的“其他”为 null。 */
    val group: CategoryGroupStat?,
    /** 并入“其他”的一级分类。 */
    val merged: List<CategoryGroupStat> = emptyList(),
    val uncategorized: Long = 0L,
) {
    val isOther: Boolean get() = key == OTHER

    companion object {
        const val OTHER = "other"
        private const val TOP = 5

        /**
         * 前五个一级分类加“其他”，各段之和等于总额。用户自己的“其他”分类（名称与 [otherName] 相同）
         * 也并入最后一段，不会出现两个“其他”。
         */
        fun build(groups: List<CategoryGroupStat>, uncategorized: Long, uncategorizedCount: Int, otherName: String): List<BreakdownSlice> {
            val top = groups.filter { it.category.name != otherName }.take(TOP)
            val merged = groups - top.toSet()
            val rest = merged.sumOf { it.amount } + uncategorized
            val slices = top.map { BreakdownSlice(it.category.id, it.amount, it.count, it) }
            if (rest <= 0L) return slices
            // 只有用户自己的“其他”分类时，它就是这一段，照常展开子分类。
            val only = merged.singleOrNull()?.takeIf { uncategorized == 0L && it.category.name == otherName }
            return slices + BreakdownSlice(
                OTHER, rest, merged.sumOf { it.count } + uncategorizedCount, only,
                merged = if (only == null) merged else emptyList(), uncategorized = uncategorized,
            )
        }
    }
}

/** 展开后的一行；[group] 不为 null 时是并入“其他”的一级分类，还可以再展开。 */
internal data class SubItem(val key: String, val name: String, val amount: Long, val group: CategoryGroupStat? = null)

@Composable
internal fun BreakdownTab(state: StatisticsUiState) {
    if (state.expense <= 0L) {
        EmptyNote(stringResource(R.string.stats_empty_month_expense))
        return
    }
    val otherName = stringResource(R.string.label_other)
    val slices = remember(state.expenseGroups, state.uncategorized, otherName) {
        BreakdownSlice.build(state.expenseGroups, state.uncategorized, state.uncategorizedCount, otherName)
    }
    // 切换月份时保留：同一个分类在其他月份仍保持选中。
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = slices.firstOrNull { it.key == selectedKey }
    val hapticLight = rememberHapticLight()
    fun toggle(key: String) {
        hapticLight()
        selectedKey = if (selectedKey == key) null else key
    }
    /** 点到空白处：恢复显示全部。 */
    fun clear() {
        if (selectedKey == null) return
        hapticLight()
        selectedKey = null
    }
    if (LocalUiStyle.current == UiStyle.PLANE) {
        BreakdownPlane(state, slices, selected, ::toggle, ::clear)
        return
    }
    LazyColumn(Modifier.fillMaxSize().onBlankTap(::clear), contentPadding = PaddingValues(bottom = floatingBarClearance())) {
        item(key = "ring") {
            Ring(state, slices, selected, ::toggle, ::clear, Modifier.padding(top = 4.dp, bottom = 10.dp))
        }
        item(key = "caption") {
            ListCaption(stringResource(R.string.stats_category_details), Modifier.padding(horizontal = PageMargin))
        }
        items(slices, key = { it.key }) { slice ->
            SliceRow(slice, expanded = slice.key == selected?.key, onClick = { toggle(slice.key) })
        }
    }
}

@Composable
private fun sliceColor(slice: BreakdownSlice): Color =
    if (slice.isOther) OtherCategoryColor else categoryColor(slice.key)

@Composable
internal fun sliceName(slice: BreakdownSlice): String = when {
    !slice.isOther -> slice.group!!.category.name
    slice.group == null && slice.merged.isEmpty() -> stringResource(R.string.label_uncategorized)
    else -> stringResource(R.string.label_other)
}

/** 分类圆环：环外直接标注名称与占比，中间是总额与笔数；选中一段时其余变淡，中间换成该分类。 */
@Composable
private fun Ring(
    state: StatisticsUiState,
    slices: List<BreakdownSlice>,
    selected: BreakdownSlice?,
    onSelect: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val background = MaterialTheme.colorScheme.background
    val names = slices.map { sliceName(it) }
    val colors = slices.map { sliceColor(it) }
    val percents = remember(slices) { RingLayout.percentages(slices.map { it.amount }) }
    val labelStyle = LedgerNumerals.of(MaterialTheme.typography.labelSmall).copy(fontSize = 11.sp, fontWeight = FontWeight.Medium)
    val alphas = slices.map { slice ->
        animateFloatAsState(if (selected == null || selected.key == slice.key) 1f else 0f, tween(200), label = "slice")
    }
    val description = stringResource(
        R.string.stats_ring_cd,
        names.zip(percents) { name, percent -> "$name $percent%" }.joinToString(stringResource(R.string.chart_list_separator)),
    )
    val latestSelect by rememberUpdatedState(onSelect)
    val latestClear by rememberUpdatedState(onClear)
    BoxWithConstraints(modifier.fillMaxWidth().height(258.dp), contentAlignment = Alignment.Center) {
        val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val layout = remember(slices, size) { RingLayout(slices.map { it.amount }, size, density.density) }
        val labels = remember(names, percents, colors, labelStyle, background) {
            val maxWidth = with(density) { 96.dp.roundToPx() }
            slices.indices.map { i ->
                measurer.measure(
                    buildAnnotatedString {
                        append(names[i])
                        append(" ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("${percents[i]}%") }
                    },
                    labelStyle.copy(color = colors[i].readableOn(background)),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    constraints = Constraints(maxWidth = maxWidth),
                )
            }
        }
        val positions = remember(layout, labels) {
            layout.labelPositions(labels.map { Size(it.size.width.toFloat(), it.size.height.toFloat()) })
        }
        val arcs = animatedArcs(layout.arcs)
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(layout, slices, positions) {
                    detectStillTaps { tap ->
                        val onLabel = positions.indexOfFirst { at ->
                            at != null && run {
                                val label = labels[positions.indexOf(at)]
                                tap.x in at.x - 16f..at.x + label.size.width + 16f && tap.y in at.y - 24f..at.y + label.size.height + 24f
                            }
                        }
                        val index = onLabel.takeIf { it >= 0 } ?: layout.indexAt(tap)
                        if (index != null) latestSelect(slices[index].key) else latestClear()
                    }
                },
        ) {
            val topLeft = layout.center - Offset(layout.radius, layout.radius)
            val arcSize = Size(layout.radius * 2, layout.radius * 2)
            arcs.forEachIndexed { index, arc ->
                val color = colors.getOrNull(index) ?: return@forEachIndexed
                val sweep = if (layout.arcs.size > 1) (arc.sweep - layout.gapDegrees).coerceAtLeast(0.6f) else arc.sweep
                drawArc(
                    color.copy(alpha = 0.18f + 0.82f * alphas[index].value), arc.start + (arc.sweep - sweep) / 2f, sweep,
                    useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(layout.stroke),
                )
            }
            positions.forEachIndexed { index, at ->
                if (at != null) drawText(labels[index], topLeft = at, alpha = 0.35f + 0.65f * alphas[index].value)
            }
        }
        Column(Modifier.width(150.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val amount = selected?.amount ?: state.expense
            val count = selected?.count ?: state.expenseCount
            Text(
                selected?.let { sliceName(it) } ?: stringResource(R.string.type_expense),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BigAmount(
                animatedMinor(amount), state.baseCurrency, fontSize = 38.sp, centered = true,
                spoken = Money.formatWithCurrency(amount, state.baseCurrency),
            )
            Text(
                pluralStringResource(R.plurals.stats_bill_count, count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 切换月份时各段从原来的角度过渡到新的角度；多出来的段从末尾展开。 */
@Composable
private fun animatedArcs(target: List<RingLayout.Arc>): List<RingLayout.Arc> {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    fun between(a: List<RingLayout.Arc>, b: List<RingLayout.Arc>, f: Float): List<RingLayout.Arc> =
        if (f >= 1f) b else b.mapIndexed { i, arc ->
            val old = a.getOrNull(i) ?: RingLayout.Arc(a.lastOrNull()?.let { it.start + it.sweep } ?: arc.start, 0f)
            RingLayout.Arc(old.start + (arc.start - old.start) * f, old.sweep + (arc.sweep - old.sweep) * f)
        }
    LaunchedEffect(target) {
        if (target === to) return@LaunchedEffect
        from = between(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(FIGURE_TRANSITION_MS))
    }
    return between(from, to, progress.value)
}

@Composable
private fun SliceRow(slice: BreakdownSlice, expanded: Boolean, onClick: () -> Unit) {
    val directName = stringResource(R.string.add_direct_root)
    val items = rememberSubItems(slice)
    val expandable = isExpandable(items)
    val name = sliceName(slice)
    val separator = stringResource(R.string.stats_name_separator)
    val firstTwo = items.take(2).joinToString(separator) { it.name }
    val summary = when {
        items.isEmpty() || items.size == 1 && items[0].name == name -> null
        items.size <= 2 -> firstTwo
        else -> stringResource(R.string.stats_items_more, firstTwo, items.size, items.size - 2)
    }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(FIGURE_TRANSITION_MS), label = "chevron")
    val stateLabel = stringResource(if (expanded) R.string.stats_state_expanded else R.string.stats_state_collapsed)
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { if (expandable) stateDescription = stateLabel }
                .heightIn(min = 66.dp)
                .padding(horizontal = PageMargin, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (slice.isOther) {
                val (container, tint) = badgeTones(OtherCategoryColor, LocalLedgerDarkTheme.current)
                TonalIconBadge(
                    CategoryVisuals.iconFor(name, io.github.twc528491.betterledger.domain.model.CategoryType.EXPENSE, slice.group?.category?.iconKey),
                    container, tint, null, sizeDp = 38,
                )
            } else {
                val category = slice.group!!.category
                CategoryBadge(category.name, category.type, sizeDp = 38, visualKey = category.id, iconKey = category.iconKey)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (summary != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            summary,
                            Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (expandable) {
                            Icon(
                                LedgerIcons.ChevronDown, null,
                                Modifier.padding(start = 2.dp).size(14.dp).rotate(rotation),
                                tint = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                ShrinkingAmount(amountText(slice.amount), MaterialTheme.colorScheme.onSurface)
                slice.group?.takeIf { it.showsBudget }?.let { BudgetNote(it) }
            }
        }
        AnimatedVisibility(
            visible = expanded && expandable,
            enter = expandVertically(tween(FIGURE_TRANSITION_MS), expandFrom = Alignment.Top) + fadeIn(tween(FIGURE_TRANSITION_MS)),
            exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Top) + fadeOut(tween(200)),
        ) {
            Column(Modifier.padding(bottom = 10.dp)) { items.forEach { SubItemRow(it, directName) } }
        }
    }
}

/** 点按没有被里面的按钮、列表行接走时调用 [onTap]；滑动不算点按。 */
@Composable
internal fun Modifier.onBlankTap(onTap: () -> Unit): Modifier {
    val latest by rememberUpdatedState(onTap)
    return pointerInput(Unit) { detectStillTaps { latest() } }
}

/** 点按：手指移动超过系统的滑动界限就不算，哪怕没有别的手势接走。 */
private suspend fun PointerInputScope.detectStillTaps(onTap: (Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown()
    down.consume()
    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
    if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
    up.consume()
    onTap(up.position)
}

/** 选中一段后列出的子项。 */
@Composable
internal fun rememberSubItems(slice: BreakdownSlice): List<SubItem> {
    val uncategorizedName = stringResource(R.string.label_uncategorized)
    val directName = stringResource(R.string.add_direct_root)
    return remember(slice, uncategorizedName, directName) {
        val group = slice.group
        if (group != null) {
            subItemsOf(group, directName)
        } else {
            slice.merged.map { SubItem(it.category.id, it.category.name, it.amount, it) } +
                if (slice.uncategorized > 0L) listOf(SubItem("none", uncategorizedName, slice.uncategorized)) else emptyList()
        }
    }
}

internal fun isExpandable(items: List<SubItem>): Boolean = items.size > 1 || items.any { (it.group?.children?.size ?: 0) > 1 }

private fun subItemsOf(group: CategoryGroupStat, directName: String): List<SubItem> =
    group.children.map { SubItem(it.category.id, if (it.isDirect) directName else it.category.name, it.amount) }

/** 展开后的子项。并入“其他”的一级分类如果还有子分类，点按再展开一层。 */
@Composable
internal fun SubItemRow(item: SubItem, directName: String, indent: Int = 0, startPadding: Dp = PageMargin + 52.dp) {
    val children = remember(item) { item.group?.let { subItemsOf(it, directName) }.orEmpty() }
    val expandable = children.size > 1
    var expanded by rememberSaveable(item.key) { mutableStateOf(false) }
    val stateLabel = stringResource(if (expanded) R.string.stats_state_expanded else R.string.stats_state_collapsed)
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (expandable) {
                        Modifier.clickable(role = Role.Button) { expanded = !expanded }.semantics { stateDescription = stateLabel }
                    } else {
                        Modifier
                    },
                )
                .heightIn(min = if (item.group != null) 48.dp else 34.dp)
                .padding(start = startPadding + (indent * 16).dp, end = PageMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.name,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (expandable) {
                    Icon(
                        LedgerIcons.ChevronDown, null, Modifier.padding(start = 2.dp).size(14.dp).rotate(if (expanded) 180f else 0f),
                        tint = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                ShrinkingAmount(
                    amountText(item.amount), MaterialTheme.colorScheme.onSurfaceVariant, 14.sp, weight = FontWeight.Normal,
                )
                item.group?.takeIf { it.showsBudget }?.let { BudgetNote(it) }
            }
        }
        AnimatedVisibility(expanded && expandable) {
            Column { children.forEach { SubItemRow(it, directName, indent + 1, startPadding) } }
        }
    }
}

/** 预算用到八成以上时，金额下面的一句提示。 */
@Composable
internal fun BudgetNote(group: CategoryGroupStat) {
    val left = (group.budget ?: return) - group.amount
    Text(
        if (left >= 0) stringResource(R.string.stats_budget_left, amountText(left))
        else stringResource(R.string.stats_budget_over, amountText(-left)),
        style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
        color = if (left >= 0) overspendColor() else MaterialTheme.colorScheme.error,
        maxLines = 1,
    )
}
