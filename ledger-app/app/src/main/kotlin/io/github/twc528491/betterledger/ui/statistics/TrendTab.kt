package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.calc.MonthlyCategoryCalculator
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.DeltaMeaning
import io.github.twc528491.betterledger.ui.common.DeltaText
import io.github.twc528491.betterledger.ui.common.FIGURE_TRANSITION_MS
import io.github.twc528491.betterledger.ui.common.ListCaption
import io.github.twc528491.betterledger.ui.common.OtherCategoryColor
import io.github.twc528491.betterledger.ui.common.ShrinkingAmount
import io.github.twc528491.betterledger.ui.common.SummaryFigure
import io.github.twc528491.betterledger.ui.common.TonalIconBadge
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.animatedMinor
import io.github.twc528491.betterledger.ui.common.badgeTones
import io.github.twc528491.betterledger.ui.common.canScrollHorizontally
import io.github.twc528491.betterledger.ui.common.categoryColor
import io.github.twc528491.betterledger.ui.common.charts.AxisScale
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.floatingBarClearance
import io.github.twc528491.betterledger.ui.common.keepHorizontalDrag
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.StatisticsUiState
import java.time.YearMonth

/** 一屏显示的月数；图可以横向滑动，最多看到十二个月。 */
private const val VISIBLE_MONTHS = 6
private val PlotHeight = 184.dp

/** 结余：柱子上段的浅绿色。 */
@Composable
private fun surplusColor(): Color = if (LocalLedgerDarkTheme.current) Color(0xFF2F5C40) else Color(0xFFC0E2CD)

@Composable
internal fun TrendTab(state: StatisticsUiState) {
    // “同期”只在查看本月时有；已经结束的月份直接按整月。
    var samePeriodChosen by rememberSaveable { mutableStateOf(true) }
    val samePeriod = samePeriodChosen && state.trendSamePeriod != null
    val all = if (samePeriod) state.trendSamePeriod!! else state.trendWhole
    // 开始记账前的空月份不占位置，但至少显示六个月。
    val firstUsed = all.drop(1).indexOfFirst { !it.isEmpty }
    if (firstUsed < 0) {
        EmptyNote(stringResource(R.string.stats_empty_trend))
        return
    }
    val months = remember(all) { all.drop(1).let { it.drop(minOf(firstUsed, it.size - VISIBLE_MONTHS)) } }
    val currentMonth = YearMonth.from(state.today)
    // 点某个月只换这一页的数字与走势，顶部所选月份不变；换了月份后回到最后一个月。
    var pickedMonth by rememberSaveable(state.month.toString()) { mutableStateOf(state.month.toString()) }
    val index = months.indexOfFirst { it.month.toString() == pickedMonth }.takeIf { it >= 0 } ?: months.lastIndex
    val shown = months[index]
    val previous = all[all.indexOf(shown) - 1]
    // 整月模式下，没过完的本月和完整的上月没有可比性。
    val unfinished = !samePeriod && shown.month == currentMonth
    val comparable = !unfinished && !previous.isEmpty
    val locale = LocalConfiguration.current.locales[0]
    val comparedTo = stringResource(if (samePeriod) R.string.home_previous_period else R.string.stats_previous_month)
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = (months.size - VISIBLE_MONTHS).coerceAtLeast(0))
    val hapticLight = rememberHapticLight()

    val visible by remember(months) {
        derivedStateOf {
            val width = rowState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
            val first = rowState.firstVisibleItemIndex + if (width > 0 && rowState.firstVisibleItemScrollOffset * 2 > width) 1 else 0
            months.subList(first.coerceIn(0, months.size - 1), (first + VISIBLE_MONTHS).coerceAtMost(months.size))
        }
    }
    val average = MonthlyCategoryCalculator.averageExpense(visible.filter { samePeriod || it.month != currentMonth })

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = floatingBarClearance())) {
        item(key = "figures") {
            Row(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 14.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    val monthName = DateLabels.month(shown.month.monthValue, locale)
                    LegendLabel(
                        MaterialTheme.colorScheme.primary,
                        if (samePeriod) {
                            val lastDay = minOf(state.today.dayOfMonth, shown.month.lengthOfMonth())
                            if (lastDay == 1) stringResource(R.string.stats_first_day_expense, monthName)
                            else stringResource(R.string.stats_days_expense, monthName, lastDay)
                        } else {
                            stringResource(R.string.home_month_expense, monthName)
                        },
                        14,
                    )
                    BigAmount(
                        animatedMinor(shown.expense), state.baseCurrency, fontSize = 46.sp,
                        spoken = Money.formatWithCurrency(shown.expense, state.baseCurrency),
                    )
                    Box(Modifier.padding(top = 4.dp).heightIn(min = 20.dp)) {
                        DeltaText(shown.expense, previous.expense.takeIf { comparable }, DeltaMeaning.SPENDING, comparedTo)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    LegendLabel(surplusColor(), stringResource(R.string.label_balance), 12)
                    ShrinkingAmount(amountText(shown.income - shown.expense), MaterialTheme.colorScheme.onSurface, 15.sp)
                    Spacer(Modifier.height(6.dp))
                    SummaryFigure(stringResource(R.string.type_income), amountText(shown.income), alignment = Alignment.End, valueSize = 15.sp)
                }
            }
        }
        item(key = "mode") {
            Row(
                Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 8.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.trendSamePeriod != null) {
                    Row(Modifier.selectableGroup()) {
                        ModeChip(stringResource(R.string.stats_same_period), samePeriod) {
                            hapticLight()
                            samePeriodChosen = true
                        }
                        ModeChip(stringResource(R.string.stats_whole_month), !samePeriod) {
                            hapticLight()
                            samePeriodChosen = false
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (average > 0L) {
                    Text(
                        stringResource(R.string.stats_average_line, Money.formatMinor((average + 50) / 100 * 100).removeSuffix(".00")),
                        style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        item(key = "chart") {
            MonthBars(months, shown.month, average, rowState, state.baseCurrency) {
                hapticLight()
                pickedMonth = it.toString()
            }
        }
        item(key = "caption") {
            ListCaption(
                when {
                    !comparable -> stringResource(R.string.stats_category_trend)
                    samePeriod -> stringResource(R.string.stats_category_trend_same_period)
                    else -> stringResource(R.string.stats_category_trend_previous)
                },
                Modifier.padding(start = PageMargin, end = PageMargin, top = 18.dp),
            )
        }
        // 走势线为六个月：默认是截至所选月份的六个月，看更早的月份时跟着往前移。
        val end = maxOf(index, months.lastIndex - (months.lastIndex - index) / VISIBLE_MONTHS * VISIBLE_MONTHS)
        val window = months.subList((end - VISIBLE_MONTHS + 1).coerceAtLeast(0), end + 1)
        val roots = (shown.expenseByRoot.keys + if (comparable) previous.expenseByRoot.keys else emptySet())
            .sortedWith(compareByDescending<String?> { shown.expenseByRoot[it] ?: 0L }.thenBy { it.orEmpty() })
        items(roots, key = { it ?: "uncategorized" }) { root ->
            CategoryTrendRow(
                state = state,
                root = root,
                amount = shown.expenseByRoot[root] ?: 0L,
                previousAmount = (previous.expenseByRoot[root] ?: 0L).takeIf { comparable },
                comparedTo = comparedTo,
                values = window.map { it.expenseByRoot[root] ?: 0L },
                selected = window.indexOf(shown),
                lastIsPartial = !samePeriod && window.last().month == currentMonth,
            )
        }
    }
}

@Composable
private fun LegendLabel(color: Color, text: String, size: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(3.dp)))
        Text(
            text,
            Modifier.padding(start = 6.dp),
            style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium).copy(fontSize = size.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier
                .background(if (selected) fillColor() else Color.Transparent, CircleShape)
                .padding(horizontal = 13.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 每月一根柱：下段支出、上段结余，合起来是收入；支出超过收入时只有支出。虚线为所示月份的月均支出。 */
@Composable
private fun MonthBars(
    months: List<MonthlyCategoryCalculator.Month>,
    selected: YearMonth,
    average: Long,
    rowState: androidx.compose.foundation.lazy.LazyListState,
    currency: String,
    onSelect: (YearMonth) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer()
    val axisStyle = LedgerNumerals.of(MaterialTheme.typography.labelSmall)
        .copy(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val ticks = remember(months) { AxisScale.fromZero(months.maxOf { maxOf(it.income, it.expense) }) }
    val labels = remember(ticks, locale, axisStyle) { AxisScale.labels(ticks, locale).map { measurer.measure(it, axisStyle) } }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val averageY by animateFloatAsState(
        if (ticks.last() > 0) (average.toDouble() / ticks.last()).toFloat() else 0f, tween(FIGURE_TRANSITION_MS), label = "average",
    )
    val top = 8.dp
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = PageMargin).height(PlotHeight + 40.dp)) {
        val labelWidth = with(LocalDensity.current) { labels.maxOf { it.size.width }.toDp() } + 10.dp
        val plotWidth = maxWidth - labelWidth
        Canvas(Modifier.fillMaxWidth().height(PlotHeight + top * 2)) {
            ticks.forEachIndexed { i, tick ->
                val y = top.toPx() + PlotHeight.toPx() * (1f - tick.toFloat() / ticks.last().coerceAtLeast(1))
                drawLine(grid, Offset(0f, y), Offset(plotWidth.toPx(), y), 1.dp.toPx())
                drawText(labels[i], topLeft = Offset(size.width - labels[i].size.width, y - labels[i].size.height / 2f))
            }
        }
        LazyRow(
            state = rowState,
            modifier = Modifier.width(plotWidth).fillMaxSize().keepHorizontalDrag(),
            userScrollEnabled = rowState.canScrollHorizontally(),
            flingBehavior = rememberSnapFlingBehavior(rowState, SnapPosition.Start),
        ) {
            itemsIndexed(months, key = { _, m -> m.month.toString() }) { _, month ->
                val isSelected = month.month == selected
                val label = DateLabels.month(month.month.monthValue, locale)
                val description = stringResource(
                    R.string.stats_month_bar_cd, DateLabels.yearMonth(month.month, locale),
                    Money.formatWithCurrency(month.income, currency), Money.formatWithCurrency(month.expense, currency),
                )
                Column(
                    Modifier
                        .width(plotWidth / VISIBLE_MONTHS)
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(selected = isSelected, role = Role.Tab) { onSelect(month.month) }
                        .semantics(mergeDescendants = true) { contentDescription = description }
                        .padding(top = top),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MonthBar(month, ticks.last(), isSelected, PlotHeight)
                    Text(
                        label,
                        Modifier.padding(top = 9.dp),
                        style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium).copy(fontSize = 13.sp),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) ink else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        if (average > 0L) {
            Canvas(Modifier.width(plotWidth).height(PlotHeight + top)) {
                val y = top.toPx() + PlotHeight.toPx() * (1f - averageY)
                drawLine(
                    ink, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())),
                )
            }
        }
    }
}

@Composable
private fun MonthBar(month: MonthlyCategoryCalculator.Month, max: Long, selected: Boolean, height: Dp) {
    fun fraction(value: Long) = if (max <= 0L) 0f else (value.toDouble() / max).toFloat()
    val expense by animateFloatAsState(fraction(month.expense), tween(FIGURE_TRANSITION_MS), label = "expense")
    val income by animateFloatAsState(fraction(month.income), tween(FIGURE_TRANSITION_MS), label = "income")
    val strength by animateFloatAsState(if (selected) 1f else 0f, tween(200), label = "selected")
    val accent = MaterialTheme.colorScheme.primary
    val surplus = surplusColor()
    val background = MaterialTheme.colorScheme.background
    Canvas(Modifier.width(30.dp).height(height)) {
        val expenseTop = size.height * (1f - expense)
        val incomeTop = size.height * (1f - income)
        val gap = 2.dp.toPx()
        fun bar(top: Float, bottom: Float, color: Color, rounded: Boolean) {
            if (bottom - top <= 0f) return
            val radius = CornerRadius(if (rounded) minOf(8.dp.toPx(), bottom - top) else 0f)
            drawPath(
                Path().apply { addRoundRect(RoundRect(Rect(Offset(0f, top), Size(size.width, bottom - top)), topLeft = radius, topRight = radius)) },
                color,
            )
        }
        val hasSurplus = incomeTop < expenseTop - gap
        // 先盖住网格线，半透明的柱子里不会透出横线。
        bar(minOf(incomeTop, expenseTop), size.height, background, rounded = true)
        if (hasSurplus) bar(incomeTop, expenseTop - gap, surplus.copy(alpha = 0.5f + 0.5f * strength), rounded = true)
        bar(expenseTop, size.height, accent.copy(alpha = 0.34f + 0.66f * strength), rounded = !hasSurplus)
    }
}

@Composable
private fun CategoryTrendRow(
    state: StatisticsUiState,
    root: String?,
    amount: Long,
    previousAmount: Long?,
    comparedTo: String,
    values: List<Long>,
    selected: Int,
    lastIsPartial: Boolean,
) {
    val category = state.names.categories[root]
    val name = category?.name ?: stringResource(R.string.label_uncategorized)
    val color = if (category == null) OtherCategoryColor else categoryColor(category.id)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = PageMargin).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (category != null) {
            CategoryBadge(category.name, category.type, sizeDp = 38, visualKey = category.id, iconKey = category.iconKey)
        } else {
            val (container, tint) = badgeTones(OtherCategoryColor, LocalLedgerDarkTheme.current)
            TonalIconBadge(CategoryVisuals.iconFor(name, CategoryType.EXPENSE), container, tint, null, sizeDp = 38)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DeltaText(amount, previousAmount, DeltaMeaning.SPENDING, comparedTo, compact = true)
        }
        Sparkline(values, selected, lastIsPartial, color)
        Box(Modifier.width(86.dp).padding(start = 8.dp), contentAlignment = Alignment.CenterEnd) {
            ShrinkingAmount(amountText(amount), MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** 六个月小曲线，圆点为所看的月份。[lastIsPartial] 时最后一个月还没过完，不与前面连线。 */
@Composable
private fun Sparkline(values: List<Long>, selected: Int, lastIsPartial: Boolean, color: Color) {
    Canvas(Modifier.width(90.dp).height(32.dp)) {
        val low = values.min()
        val span = (values.max() - low).coerceAtLeast(1L)
        val flat = values.max() == low
        val step = (size.width - 8.dp.toPx()) / (values.size - 1).coerceAtLeast(1)
        val points = values.mapIndexed { i, v ->
            val y = if (flat) size.height / 2f else 26.dp.toPx() - ((v - low).toDouble() / span).toFloat() * 20.dp.toPx()
            Offset(4.dp.toPx() + i * step, y)
        }
        val line = if (lastIsPartial) points.dropLast(1) else points
        if (line.size > 1) drawPath(ChartGeometry.smoothPath(line), color, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
        points.getOrNull(selected)?.let { drawCircle(color, 3.dp.toPx(), it) }
    }
}
