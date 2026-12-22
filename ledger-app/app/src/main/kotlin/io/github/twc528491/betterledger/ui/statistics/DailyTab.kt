package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.calc.DailyExpenseComparison
import io.github.twc528491.betterledger.domain.calc.HeatLevels
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.ListCaption
import io.github.twc528491.betterledger.ui.common.SummaryFigure
import io.github.twc528491.betterledger.ui.common.TransactionRow
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.animatedMinor
import io.github.twc528491.betterledger.ui.common.charts.AxisScale
import io.github.twc528491.betterledger.ui.common.floatingBarClearance
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.ui.theme.contrastRatio
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.StatisticsUiState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val LevelAlphas = floatArrayOf(0.04f, 0.14f, 0.32f, 0.75f, 1f)

@Composable
private fun levelColor(level: Int): Color =
    MaterialTheme.colorScheme.primary.copy(alpha = LevelAlphas[level]).compositeOver(MaterialTheme.colorScheme.background)

@Composable
internal fun DailyTab(state: StatisticsUiState, onOpen: (Transaction) -> Unit) {
    val daily = state.daily ?: return
    val locale = LocalConfiguration.current.locales[0]
    val levels = remember(daily) { HeatLevels.of(daily.days.map { it.expense }) }
    // 未来的日期不能选，除非已经记了那天的账单。
    val selectable = remember(daily, state.transactionsByDay, state.today) {
        daily.days.map { !state.month.atDay(it.day).isAfter(state.today) || it.day in state.transactionsByDay }
    }
    val initial = remember(daily, state.today) { initialDay(daily, state.month, state.today) }
    var picked by rememberSaveable(state.month.toString()) { mutableIntStateOf(0) }
    val day = picked.takeIf { it in 1..daily.days.size } ?: initial
    val expense = daily.days[day - 1].expense
    val cumulative = daily.cumulativeAt(day)
    val transactions = state.transactionsByDay[day].orEmpty()
    val hapticLight = rememberHapticLight()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = floatingBarClearance())) {
        item(key = "figures") {
            Row(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 14.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        fullDayLabel(state.month.atDay(day), locale),
                        style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    BigAmount(
                        animatedMinor(expense), state.baseCurrency, fontSize = 46.sp,
                        spoken = Money.formatWithCurrency(expense, state.baseCurrency),
                    )
                    if (daily.total > 0L) {
                        Text(
                            stringResource(R.string.stats_share_of_month, String.format(Locale.US, "%.1f", expense * 100.0 / daily.total)),
                            Modifier.padding(top = 2.dp),
                            style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium).copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    SummaryFigure(
                        stringResource(R.string.stats_month_to_day), amountText(cumulative), alignment = Alignment.End, valueSize = 15.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    SummaryFigure(
                        stringResource(R.string.stats_daily_average), amountText((cumulative + day / 2) / day),
                        alignment = Alignment.End, valueSize = 15.sp,
                    )
                }
            }
        }
        item(key = "calendar") {
            MonthCalendar(state.month, daily, levels, selectable, day, state.baseCurrency, locale) {
                hapticLight()
                picked = it
            }
        }
        item(key = "caption") {
            ListCaption(
                pluralStringResource(R.plurals.stats_day_count, transactions.size, transactions.size),
                Modifier.padding(start = PageMargin, end = PageMargin, top = 14.dp),
            ) { if (levels.top > 0L) HeatLegend(levels.top, locale) }
        }
        items(transactions, key = { it.id }) { tx -> TransactionRow(tx, state.names, onClick = { onOpen(tx) }) }
    }
}

/** 本月停在今天；已经结束的月份停在最后一个有支出的日子。 */
private fun initialDay(daily: DailyExpenseComparison, month: YearMonth, today: LocalDate): Int =
    if (month == YearMonth.from(today)) today.dayOfMonth
    else daily.days.lastOrNull { it.expense > 0L }?.day ?: if (month < YearMonth.from(today)) daily.days.size else 1

private fun fullDayLabel(date: LocalDate, locale: Locale) =
    "${DateLabels.monthDay(date, locale)} ${DateLabels.weekday(date.dayOfWeek, locale)}"

/** 月历热力图，周一开头。 */
@Composable
private fun MonthCalendar(
    month: YearMonth,
    daily: DailyExpenseComparison,
    levels: HeatLevels,
    selectable: List<Boolean>,
    selectedDay: Int,
    currency: String,
    locale: Locale,
    onSelect: (Int) -> Unit,
) {
    val offset = month.atDay(1).dayOfWeek.value - 1
    // 每格四周各留 2dp，点按区域仍是整格。
    Column(Modifier.fillMaxWidth().padding(start = PageMargin - 2.dp, end = PageMargin - 2.dp, top = 18.dp)) {
        Row(Modifier.clearAndSetSemantics {}) {
            DayOfWeek.entries.forEach { weekday ->
                Text(
                    weekday.getDisplayName(TextStyle.NARROW, locale),
                    Modifier.weight(1f).heightIn(min = 22.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        val cells = List(offset) { 0 } + (1..daily.days.size)
        cells.chunked(7).forEach { week ->
            Row {
                week.forEach { day ->
                    if (day == 0) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val expense = daily.days[day - 1].expense
                        DayCell(
                            day = day,
                            color = if (selectable[day - 1]) levelColor(levels.levelOf(expense)) else null,
                            selected = day == selectedDay,
                            description = "${fullDayLabel(month.atDay(day), locale)} ${Money.formatWithCurrency(expense, currency)}",
                            onClick = { onSelect(day) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(day: Int, color: Color?, selected: Boolean, description: String, onClick: () -> Unit, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val textColor = when {
        color == null -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> listOf(ink, MaterialTheme.colorScheme.onPrimary, MaterialTheme.colorScheme.background).maxBy { contrastRatio(it, color) }
    }
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, enabled = color != null, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(if (selected) 0.dp else 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .then(if (selected) Modifier.border(2.dp, ink, RoundedCornerShape(16.dp)).padding(4.dp) else Modifier)
                .height(if (selected) 40.dp else 44.dp)
                .background(color ?: Color.Transparent, shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$day",
                style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium).copy(fontSize = 15.sp),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
            )
        }
    }
}

@Composable
private fun HeatLegend(top: Long, locale: Locale) {
    val style = LedgerNumerals.of(MaterialTheme.typography.bodySmall)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val description = stringResource(R.string.stats_heat_legend_cd, Money.formatMinor(top))
    Row(
        Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("0", Modifier.padding(end = 3.dp), style = style, color = muted)
        repeat(HeatLevels.LAST + 1) { Box(Modifier.size(12.dp).background(levelColor(it), RoundedCornerShape(4.dp))) }
        Text(AxisScale.labels(listOf(top), locale).single() + "+", Modifier.padding(start = 3.dp), style = style, color = muted)
    }
}
