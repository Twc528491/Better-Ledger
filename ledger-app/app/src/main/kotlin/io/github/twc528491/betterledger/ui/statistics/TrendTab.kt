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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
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
import io.github.twc528491.betterledger.data.settings.ColorPalette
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
import io.github.twc528491.betterledger.ui.common.SegmentedControl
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
import io.github.twc528491.betterledger.ui.common.floatingBarClearance
import io.github.twc528491.betterledger.ui.common.keepHorizontalDrag
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LocalColorPalette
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

/**
 * 支出超过收入的部分：红色。柿橙、玫瑰与通用的红色太接近（柿橙的 OKLab 色差只有 4），
 * 这两种主题色下换一种分得清的红，不改主题色。
 */
internal fun overIncomeColor(palette: ColorPalette, dark: Boolean): Color = when {
    dark && palette == ColorPalette.CLAY -> Color(0xFFD93A3A)
    dark -> Color(0xFFE5645E)
    palette == ColorPalette.CLAY -> Color(0xFF8C0F2B)
    palette == ColorPalette.ROSE -> Color(0xFFE5392B)
    else -> Color(0xFFD3342F)
}

@Composable
private fun overIncomeColor(): Color = overIncomeColor(LocalColorPalette.current, LocalLedgerDarkTheme.current)

@Composable
internal fun TrendTab(state: StatisticsUiState) {
    // 两种看法互不混在一起：“每月 1–22 日”只看支出快慢，“整月”看每个月的收支。已经结束的月份只有整月。
    var firstDaysChosen by rememberSaveable { mutableStateOf(true) }
    val firstDays = firstDaysChosen && state.trendSamePeriod != null
    val all = if (firstDays) state.trendSamePeriod!! else state.trendWhole
    // 开始记账前的空月份不占位置，但至少显示六个月；两种看法显示的月份相同。
    val firstUsed = state.trendWhole.drop(1).indexOfFirst { !it.isEmpty }
    if (firstUsed < 0) {
        EmptyNote(stringResource(R.string.stats_empty_trend))
        return
    }
    val months = remember(all) { all.drop(1).let { it.drop(minOf(firstUsed, it.size - VISIBLE_MONTHS)) } }
    val currentMonth = YearMonth.from(state.today)
    // 点某个月只换这一页的数字与走势，顶部所选月份不变；换了月份或看法后回到默认的那个月。
    var pickedMonth by rememberSaveable(state.month.toString(), firstDays) { mutableStateOf<String?>(null) }
    // 整月里本月还没过完，没有可比的数：默认停在最近一个已经结束的月份。
    val initialMonth = remember(months, firstDays, currentMonth) {
        if (firstDays) months.last().month
        else (months.lastOrNull { it.month < currentMonth && !it.isEmpty } ?: months.last()).month
    }
    val shown = months.firstOrNull { it.month.toString() == pickedMonth } ?: months.first { it.month == initialMonth }
    val index = months.indexOf(shown)
    val previous = all[all.indexOf(shown) - 1]
    val unfinished = !firstDays && shown.month == currentMonth
    val comparable = !unfinished && !previous.isEmpty
    val comparedTo = stringResource(if (firstDays) R.string.home_previous_period else R.string.stats_previous_month)
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = (months.size - VISIBLE_MONTHS).coerceAtLeast(0))
    val hapticLight = rememberHapticLight()
    val average = remember(state.trendSamePeriod, state.trendWhole, firstDays) {
        if (firstDays) MonthlyCategoryCalculator.previousAverage(state.trendSamePeriod!!, state.trendWhole) else null
    }
    val lastDay = state.today.dayOfMonth

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = floatingBarClearance())) {
        if (state.trendSamePeriod != null) {
            item(key = "mode") {
                SegmentedControl(
                    listOf(
                        if (lastDay == 1) stringResource(R.string.stats_first_day) else stringResource(R.string.stats_first_days, lastDay),
                        stringResource(R.string.stats_whole_month),
                    ),
                    selected = if (firstDays) 0 else 1,
                    modifier = Modifier.padding(start = PageMargin, end = PageMargin, top = 6.dp),
                    visualHeight = 40.dp,
                ) {
                    hapticLight()
                    firstDaysChosen = it == 0
                }
            }
        }
        item(key = "figures") {
            TrendFigures(state, shown, previous.expense.takeIf { comparable }, comparedTo, firstDays, unfinished, average)
        }
        item(key = "chart") {
            MonthBars(
                months, shown.month, average?.amount, rowState, state.baseCurrency,
                expenseOnly = firstDays, unfinishedMonth = currentMonth.takeIf { !firstDays },
            ) {
                hapticLight()
                pickedMonth = it.toString()
            }
        }
        item(key = "caption") {
            ListCaption(
                when {
                    !comparable -> stringResource(R.string.stats_category_trend)
                    !firstDays -> stringResource(R.string.stats_category_trend_whole)
                    // 上个月可能较短：只到它的最后一天。
                    else -> minOf(lastDay, previous.month.lengthOfMonth()).let {
                        if (it == 1) stringResource(R.string.stats_category_trend_first_day) else stringResource(R.string.stats_category_trend_days, it)
                    }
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
                lastIsPartial = !firstDays && window.last().month == currentMonth,
            )
        }
    }
}

/** 所选月份的支出与变化量；右侧在“每月 1–22 日”里只有平均，在“整月”里是收入和结余（或超出收入的部分）。 */
@Composable
private fun TrendFigures(
    state: StatisticsUiState,
    shown: MonthlyCategoryCalculator.Month,
    previousExpense: Long?,
    comparedTo: String,
    firstDays: Boolean,
    unfinished: Boolean,
    average: MonthlyCategoryCalculator.PreviousAverage?,
) {
    val monthName = DateLabels.month(shown.month.monthValue, LocalConfiguration.current.locales[0])
    Row(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 14.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            LegendLabel(
                MaterialTheme.colorScheme.primary,
                when {
                    unfinished -> stringResource(R.string.stats_expense_so_far, monthName)
                    !firstDays -> stringResource(R.string.home_month_expense, monthName)
                    else -> minOf(state.today.dayOfMonth, shown.month.lengthOfMonth()).let {
                        if (it == 1) stringResource(R.string.stats_first_day_expense, monthName)
                        else stringResource(R.string.stats_days_expense, monthName, it)
                    }
                },
                14,
            )
            BigAmount(
                animatedMinor(shown.expense), state.baseCurrency, fontSize = 46.sp,
                spoken = Money.formatWithCurrency(shown.expense, state.baseCurrency),
            )
            Box(Modifier.padding(top = 4.dp).heightIn(min = 20.dp)) {
                DeltaText(shown.expense, previousExpense, DeltaMeaning.SPENDING, comparedTo)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (firstDays) {
                if (average != null) {
                    val ink = MaterialTheme.colorScheme.onSurface
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.width(15.dp).height(8.dp)) {
                            drawLine(
                                ink, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.4.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.5.dp.toPx())),
                            )
                        }
                        Text(
                            pluralStringResource(R.plurals.stats_previous_average, average.months, average.months),
                            Modifier.padding(start = 5.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    ShrinkingAmount(amountText(average.amount), ink, 15.sp)
                }
            } else {
                SummaryFigure(stringResource(R.string.type_income), amountText(shown.income), alignment = Alignment.End, valueSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                val over = MonthlyCategoryCalculator.barParts(shown.income, shown.expense).over
                if (over > 0L) {
                    LegendLabel(overIncomeColor(), stringResource(R.string.stats_over_income), 12)
                    ShrinkingAmount(amountText(over), MaterialTheme.colorScheme.error, 15.sp)
                } else {
                    LegendLabel(surplusColor(), stringResource(R.string.label_balance), 12)
                    ShrinkingAmount(amountText(shown.income - shown.expense), MaterialTheme.colorScheme.onSurface, 15.sp)
                }
            }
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

/**
 * 每月一根柱。[expenseOnly] 时只画支出，刻度也按支出取；否则下段支出、上段结余，合起来是收入，
 * 支出超过收入的部分为红色。[average] 不为空时画虚线。[unfinishedMonth] 是还没过完的本月，画得更淡并加虚线边框。
 */
@Composable
private fun MonthBars(
    months: List<MonthlyCategoryCalculator.Month>,
    selected: YearMonth,
    average: Long?,
    rowState: androidx.compose.foundation.lazy.LazyListState,
    currency: String,
    expenseOnly: Boolean,
    unfinishedMonth: YearMonth?,
    onSelect: (YearMonth) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer()
    val axisStyle = LedgerNumerals.of(MaterialTheme.typography.labelSmall)
        .copy(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val ticks = remember(months, expenseOnly) {
        if (expenseOnly) AxisScale.fromZero(months.maxOf { it.expense }, maxSteps = 2)
        else AxisScale.fromZero(months.maxOf { maxOf(it.income, it.expense) })
    }
    val labels = remember(ticks, axisStyle) { AxisScale.labels(ticks).map { measurer.measure(it, axisStyle) } }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val top = 8.dp
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 14.dp).height(PlotHeight + 40.dp)) {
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
                val name = DateLabels.yearMonth(month.month, locale)
                val expense = Money.formatWithCurrency(month.expense, currency)
                val description = if (expenseOnly) stringResource(R.string.stats_month_expense_cd, name, expense)
                else stringResource(R.string.stats_month_bar_cd, name, Money.formatWithCurrency(month.income, currency), expense)
                Column(
                    Modifier
                        .width(plotWidth / VISIBLE_MONTHS)
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(selected = isSelected, role = Role.Tab) { onSelect(month.month) }
                        .semantics(mergeDescendants = true) { contentDescription = description }
                        .padding(top = top),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val parts = remember(month, expenseOnly) { MonthlyCategoryCalculator.barParts(if (expenseOnly) 0L else month.income, month.expense) }
                    MonthBar(parts, ticks.last(), isSelected, isUnfinished = month.month == unfinishedMonth, PlotHeight)
                    Text(
                        DateLabels.month(month.month.monthValue, locale),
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
        if (average != null && ticks.last() > 0L) {
            Canvas(Modifier.width(plotWidth).height(PlotHeight + top)) {
                val y = top.toPx() + PlotHeight.toPx() * (1f - (average.toDouble() / ticks.last()).toFloat())
                drawLine(
                    ink, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())),
                )
            }
        }
    }
}

@Composable
private fun MonthBar(parts: MonthlyCategoryCalculator.BarParts, max: Long, selected: Boolean, isUnfinished: Boolean, height: Dp) {
    @Composable
    fun fraction(value: Long, label: String): Float =
        animateFloatAsState(if (max <= 0L) 0f else (value.toDouble() / max).toFloat(), tween(FIGURE_TRANSITION_MS), label = label).value
    val within = fraction(parts.within, "within")
    // 超出收入的红色或结余的绿色，都接在支出上面；同一个月只会有一种。
    val upper = fraction(parts.over + parts.surplus, "upper")
    val strength by animateFloatAsState(if (selected) 1f else 0f, tween(200), label = "selected")
    val accent = MaterialTheme.colorScheme.primary
    val upperColor = if (parts.over > 0L) overIncomeColor() else surplusColor()
    val background = MaterialTheme.colorScheme.background
    val restingAccent = if (isUnfinished) 0.18f else 0.34f
    val restingUpper = if (isUnfinished) 0.3f else 0.5f
    Canvas(Modifier.width(30.dp).height(height)) {
        val withinTop = size.height * (1f - within)
        val top = size.height * (1f - within - upper)
        val gap = 2.dp.toPx()
        fun shape(top: Float, bottom: Float, rounded: Boolean) = Path().apply {
            val radius = CornerRadius(if (rounded) minOf(8.dp.toPx(), bottom - top) else 0f)
            addRoundRect(RoundRect(Rect(Offset(0f, top), Size(size.width, bottom - top)), topLeft = radius, topRight = radius))
        }
        fun bar(top: Float, bottom: Float, color: Color, rounded: Boolean) {
            if (bottom - top > 0f) drawPath(shape(top, bottom, rounded), color)
        }
        val hasUpper = top < withinTop - gap
        // 先盖住网格线，半透明的柱子里不会透出横线。
        bar(top, size.height, background, rounded = true)
        if (hasUpper) bar(top, withinTop - gap, upperColor.copy(alpha = restingUpper + (1f - restingUpper) * strength), rounded = true)
        bar(withinTop, size.height, accent.copy(alpha = restingAccent + (1f - restingAccent) * strength), rounded = !hasUpper)
        if (isUnfinished && size.height - top > gap) {
            // 底边不画：让它看起来还在往上长。
            clipRect(-gap, 0f, size.width + gap, size.height - 0.5.dp.toPx()) {
                drawPath(
                    shape(top, size.height + gap, rounded = true), accent.copy(alpha = 0.55f),
                    style = Stroke(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
                )
            }
        }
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
