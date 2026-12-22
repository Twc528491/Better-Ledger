package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.DeltaMeaning
import io.github.twc528491.betterledger.ui.common.DeltaText
import io.github.twc528491.betterledger.ui.common.FIGURE_TRANSITION_MS
import io.github.twc528491.betterledger.ui.common.Hairline
import io.github.twc528491.betterledger.ui.common.ShrinkingAmount
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.animatedMinor
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.floatingBarClearance
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LocalPlaneTones
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.ui.theme.PlaneTones
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.StatisticsUiState
import kotlin.math.roundToInt

private val TREEMAP_HEIGHT = 330.dp

/** “面”风格的“构成”：大数字、按金额大小铺满的色块、分类列表。选中一块时其余变灰，大数字换成该分类。 */
@Composable
internal fun BreakdownPlane(
    state: StatisticsUiState,
    slices: List<BreakdownSlice>,
    selected: BreakdownSlice?,
    onSelect: (String) -> Unit,
    onClear: () -> Unit,
) {
    val percents = remember(slices) { RingLayout.percentages(slices.map { it.amount }) }
    LazyColumn(Modifier.fillMaxSize().onBlankTap(onClear), contentPadding = PaddingValues(bottom = floatingBarClearance())) {
        item(key = "figures") { PlaneFigures(state, slices, selected, percents) }
        item(key = "treemap") { Treemap(slices, selected, percents, onSelect) }
        item(key = "gap") { Box(Modifier.height(8.dp)) }
        items(slices, key = { it.key }) { slice ->
            PlaneRow(slice, selected = slice.key == selected?.key) { onSelect(slice.key) }
        }
    }
}

@Composable
private fun PlaneFigures(state: StatisticsUiState, slices: List<BreakdownSlice>, selected: BreakdownSlice?, percents: List<Int>) {
    val amount = selected?.amount ?: state.expense
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 4.dp, bottom = 16.dp)) {
        Text(
            if (selected == null) stringResource(R.string.type_expense)
            else stringResource(R.string.stats_share_of_expense, sliceName(selected), percents[slices.indexOf(selected)]),
            style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        BigAmount(
            animatedMinor(amount), state.baseCurrency, fontSize = 56.sp, weight = FontWeight.Medium,
            spoken = Money.formatWithCurrency(amount, state.baseCurrency),
        )
        Box(Modifier.padding(top = 2.dp).heightIn(min = 20.dp), contentAlignment = Alignment.CenterStart) {
            if (selected == null) {
                val income = state.daily?.let { state.trendWhole.lastOrNull()?.income } ?: 0L
                Text(
                    stringResource(R.string.stats_income_and_net, amountText(income), amountText(income - state.expense)),
                    style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium), color = muted,
                )
            } else {
                PreviousDelta(state, slices, selected)
            }
        }
    }
}

/** 与上月（本月未结束时为上月同期）相比；“其他”按同样的一组分类比较。 */
@Composable
private fun PreviousDelta(state: StatisticsUiState, slices: List<BreakdownSlice>, selected: BreakdownSlice) {
    val months = state.trendSamePeriod ?: state.trendWhole
    val current = months.lastOrNull() ?: return
    val previous = months.getOrNull(months.lastIndex - 1)?.takeIf { !it.isEmpty }
    val shown = slices.filter { !it.isOther }.map { it.key }.toSet()
    fun of(byRoot: Map<String?, Long>) =
        if (selected.isOther) byRoot.filterKeys { it !in shown }.values.sum() else byRoot[selected.key] ?: 0L
    DeltaText(
        of(current.expenseByRoot), previous?.let { of(it.expenseByRoot) }, DeltaMeaning.SPENDING,
        stringResource(if (state.trendSamePeriod != null) R.string.home_previous_period else R.string.stats_previous_month),
    )
}

@Composable
private fun Treemap(slices: List<BreakdownSlice>, selected: BreakdownSlice?, percents: List<Int>, onSelect: (String) -> Unit) {
    val density = LocalDensity.current
    val tones = LocalPlaneTones.current
    val dimmed = fillColor()
    BoxWithConstraints(Modifier.fillMaxWidth().height(TREEMAP_HEIGHT).clipToBounds()) {
        val rects = remember(slices, constraints, density) {
            PlaneTreemap.layout(
                slices.map { it.amount }, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), with(density) { 2.dp.toPx() },
            )
        }
        slices.forEachIndexed { index, slice ->
            val rect by animateRectAsState(rects[index], tween(FIGURE_TRANSITION_MS), label = "tile")
            val isSelected = slice.key == selected?.key
            val target = when {
                selected == null -> tones.shade(index)
                isSelected -> tones.fill
                else -> dimmed
            }
            val color by animateColorAsState(target, tween(FIGURE_TRANSITION_MS), label = "tile-color")
            val textColor = if (selected != null && !isSelected) MaterialTheme.colorScheme.onSurface else PlaneTones.textOn(target)
            Tile(sliceName(slice), percents[index], rect, color, textColor, isSelected) { onSelect(slice.key) }
        }
    }
}

@Composable
private fun Tile(name: String, percent: Int, rect: Rect, color: Color, textColor: Color, selected: Boolean, onClick: () -> Unit) {
    val density = LocalDensity.current
    val description = "$name $percent%"
    Box(
        Modifier
            .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
            .size(with(density) { (rect.right.roundToInt() - rect.left.roundToInt()).toDp() }, with(density) { (rect.bottom.roundToInt() - rect.top.roundToInt()).toDp() })
            .background(color)
            .selectable(selected, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        val measurer = rememberTextMeasurer()
        val base = MaterialTheme.typography.bodyMedium
        val label = remember(name, percent, rect.size, base, density) { fitTile(name, percent, rect, base, density.density) { text, style -> measurer.measure(text, style, maxLines = 1, softWrap = false).size } }
        if (label != null) {
            Column(Modifier.padding(start = label.padding.dp, top = 12.dp).clearAndSetSemantics {}) {
                if (label.showName) Text(name, style = base, color = textColor, maxLines = 1, softWrap = false)
                Text("$percent%", style = label.percentStyle, color = textColor, maxLines = 1, softWrap = false)
            }
        }
    }
}

private class TileLabel(val showName: Boolean, val percentStyle: TextStyle, val padding: Int)

/** 块越大占比字号越大；放不下名称时只写占比，再放不下就都不写，下面的列表里仍有。 */
private fun fitTile(
    name: String,
    percent: Int,
    rect: Rect,
    base: TextStyle,
    dp: Float,
    measure: (String, TextStyle) -> androidx.compose.ui.unit.IntSize,
): TileLabel? {
    val nameSize = measure(name, base)
    listOf(28, 20, 16, 13).forEach { size ->
        val style = LedgerNumerals.of(base).copy(fontSize = size.sp, lineHeight = (size * 1.3f).sp, fontWeight = FontWeight.Medium)
        val padding = if (size >= 20) 16 else 9
        val text = measure("$percent%", style)
        val width = rect.width - (padding + 6) * dp
        val height = rect.height - 18 * dp
        // 大字号只用在足够大的块上，避免小块里数字顶满。
        val roomy = size < 20 || rect.width >= size * 3.6f * dp && rect.height >= size * 3.4f * dp
        if (roomy && maxOf(text.width, nameSize.width) <= width && text.height + nameSize.height <= height) return TileLabel(true, style, padding)
        if (size == 13 && text.width <= width && text.height <= height) return TileLabel(false, style, padding)
    }
    return null
}

/** 分类与金额；选中时加粗并展开子分类。 */
@Composable
private fun PlaneRow(slice: BreakdownSlice, selected: Boolean, onClick: () -> Unit) {
    val items = rememberSubItems(slice)
    val expandable = isExpandable(items)
    val directName = stringResource(R.string.add_direct_root)
    val stateLabel = stringResource(if (selected) R.string.stats_state_expanded else R.string.stats_state_collapsed)
    val weight = if (selected) FontWeight.SemiBold else FontWeight.Normal
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .selectable(selected, role = Role.Button, onClick = onClick)
                .semantics { if (expandable) stateDescription = stateLabel }
                .heightIn(min = 52.dp)
                .padding(horizontal = PageMargin, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                sliceName(slice), Modifier.weight(1f).padding(end = 10.dp),
                style = MaterialTheme.typography.bodyLarge, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Column(horizontalAlignment = Alignment.End) {
                ShrinkingAmount(amountText(slice.amount), MaterialTheme.colorScheme.onSurface, weight = weight)
                slice.group?.takeIf { it.showsBudget }?.let { BudgetNote(it) }
            }
        }
        AnimatedVisibility(
            visible = selected && expandable,
            enter = expandVertically(tween(FIGURE_TRANSITION_MS), expandFrom = Alignment.Top) + fadeIn(tween(FIGURE_TRANSITION_MS)),
            exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Top) + fadeOut(tween(200)),
        ) {
            Column(Modifier.padding(bottom = 10.dp)) { items.forEach { SubItemRow(it, directName, startPadding = PageMargin + 16.dp) } }
        }
        Hairline(Modifier.padding(horizontal = PageMargin))
    }
}
