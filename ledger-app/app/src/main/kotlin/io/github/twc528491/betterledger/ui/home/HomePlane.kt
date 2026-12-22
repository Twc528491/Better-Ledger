package io.github.twc528491.betterledger.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.ui.common.ShrinkingAmount
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.animatedMinor
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.signedMoney
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LocalPlaneTones
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.viewmodel.HomeUiState
import kotlin.math.roundToInt

/** “面”风格的首页上半部分：大块主题色，下边缘是本月累计支出，右下角的空白写预算还剩。 */
@Composable
internal fun HomePlane(
    state: HomeUiState,
    monthLabel: String,
    scrubDay: Int?,
    onSelectDay: (Int?) -> Unit,
    onOpenBudgets: () -> Unit,
) {
    val tones = LocalPlaneTones.current
    val chart = state.chart
    val isEmpty = state.expense == 0L && state.income == 0L
    Column(Modifier.fillMaxWidth()) {
        PlaneFigures(state, monthLabel, scrubDay, Modifier.background(tones.fill))
        when {
            chart == null -> Row(Modifier.fillMaxWidth().background(tones.fill).heightIn(min = 160.dp)) {}
            isEmpty -> {
                Column(
                    Modifier.fillMaxWidth().background(tones.fill).heightIn(min = 160.dp).padding(horizontal = PageMargin, vertical = 28.dp),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(stringResource(R.string.home_empty_title), style = MaterialTheme.typography.bodyLarge, color = tones.onFill)
                    Text(
                        stringResource(R.string.home_empty_subtitle), Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium, color = tones.onFillMuted,
                    )
                }
                BudgetNote(state, chart, null, onOpenBudgets, Modifier.align(Alignment.End).padding(end = PageMargin - 8.dp, top = 12.dp))
            }
            else -> PlaneChart(state, chart, scrubDay, onSelectDay, onOpenBudgets)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaneFigures(state: HomeUiState, monthLabel: String, scrubDay: Int?, modifier: Modifier = Modifier) {
    val tones = LocalPlaneTones.current
    val comparison = state.chart?.comparison
    val amount = if (scrubDay == null) state.expense else comparison?.cumulativeAt(scrubDay) ?: 0L
    val label = if (scrubDay == null || comparison == null) {
        monthLabel
    } else {
        stringResource(
            R.string.home_until_day_expense,
            DateLabels.monthDay(comparison.month.atDay(scrubDay), LocalConfiguration.current.locales[0]),
        )
    }
    Column(modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 4.dp)) {
        Text(
            label, style = MaterialTheme.typography.bodyMedium, color = tones.onFillMuted,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        BigAmount(
            animatedMinor(amount, animate = scrubDay == null), state.baseCurrency, fontSize = 56.sp,
            spoken = Money.formatWithCurrency(amount, state.baseCurrency),
            weight = FontWeight.Medium, color = tones.onFill, mutedColor = tones.onFillMuted,
        )
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            listOf(R.string.type_income to state.income, R.string.label_balance to state.income - state.expense).forEach { (name, value) ->
                Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(name), style = MaterialTheme.typography.bodyMedium, color = tones.onFillMuted)
                    Text(
                        amountText(value), style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium),
                        color = tones.onFill, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 色块的下半截与预算文字。右下角放不下文字时，文字改到色块下面单独一行。 */
@Composable
private fun PlaneChart(
    state: HomeUiState,
    data: HomeChartData,
    scrubDay: Int?,
    onSelectDay: (Int?) -> Unit,
    onOpenBudgets: () -> Unit,
) {
    val tones = LocalPlaneTones.current
    val background = MaterialTheme.colorScheme.background
    val day = (scrubDay ?: data.restDay).coerceIn(1, data.restDay.coerceAtLeast(1))
    Layout(
        content = {
            Canvas(
                Modifier.dayScrubber(data, state.baseCurrency, day, onSelectDay) { x, width -> HomePlaneLayout(data, Size(width, 1f), 1f).dayAt(x) },
            ) {
                val layout = HomePlaneLayout(data, size, 1.dp.toPx())
                val edge = ChartGeometry.smoothPath(layout.current)
                edge.lineTo(layout.end.x, layout.end.y)
                // 向上多画一点，与上面的底色之间不留缝。
                edge.lineTo(size.width, -2f)
                edge.lineTo(0f, -2f)
                edge.close()
                drawPath(edge, tones.fill)
                if (layout.towardsBudget) {
                    drawLine(
                        tones.onFillMuted, layout.current.last(), layout.end, 1.5.dp.toPx(), StrokeCap.Round,
                        PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())),
                    )
                }
                val dot = Offset(layout.xOf(day), layout.yOf(data.comparison.cumulativeAt(day)))
                drawCircle(tones.fill, 7.5.dp.toPx(), dot)
                drawCircle(background, 4.5.dp.toPx(), dot)
                drawCircle(tones.fill, 6.dp.toPx(), dot, style = Stroke(3.dp.toPx()))
            }
            BudgetNote(state, data, scrubDay, onOpenBudgets)
        },
    ) { (canvas, note), constraints ->
        val width = constraints.maxWidth
        val height = HomePlaneLayout.HEIGHT_DP.dp.roundToPx()
        val margin = (PageMargin - 8.dp).roundToPx()
        val text = note.measure(Constraints(maxWidth = width - 2 * margin))
        val layout = HomePlaneLayout(data, Size(width.toFloat(), height.toFloat()), 1.dp.toPx())
        val fits = layout.fitsBelow(Size(text.width.toFloat(), text.height.toFloat()), margin.toFloat())
        val gap = 4.dp.roundToPx()
        val chart = canvas.measure(Constraints.fixed(width, height))
        layout(width, if (fits) height else height + gap + text.height) {
            chart.place(0, 0)
            text.place(width - margin - text.width, if (fits) layout.textTop(text.height.toFloat()).roundToInt() else height + gap)
        }
    }
}

/** 预算还剩多少、每天约可花多少；没有预算时是“设置预算”。点按进入预算页。 */
@Composable
private fun BudgetNote(state: HomeUiState, data: HomeChartData, scrubDay: Int?, onOpenBudgets: () -> Unit, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = LedgerNumerals.of(MaterialTheme.typography.bodyMedium).copy(fontSize = 13.sp, color = muted)
    Column(
        modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.home_budget), onClick = onOpenBudgets)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.Center,
    ) {
        val budget = data.budget
        if (budget == null) {
            Text(
                stringResource(R.string.home_set_budget), style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary,
            )
            return@Column
        }
        val left = budget - if (scrubDay == null) state.expense else data.comparison.cumulativeAt(scrubDay)
        Text(
            stringResource(
                when {
                    left < 0L -> R.string.home_budget_over
                    scrubDay == null -> R.string.home_budget_left
                    else -> R.string.home_budget_left_then
                },
            ),
            style = small,
        )
        ShrinkingAmount(
            signedMoney(kotlin.math.abs(left), state.baseCurrency, explicitPlus = false),
            if (left < 0L) overspendColor() else MaterialTheme.colorScheme.primary, 26.sp, weight = FontWeight.SemiBold,
        )
        val remaining = state.month.lengthOfMonth() - state.today.dayOfMonth
        when {
            scrubDay != null -> Text(stringResource(R.string.home_budget_line, signedMoney(budget, state.baseCurrency, explicitPlus = false)), style = small)
            left > 0L && remaining > 0 -> Text(
                pluralStringResource(R.plurals.home_budget_per_day, remaining, remaining, perDayText(left / remaining, state.baseCurrency)),
                style = small,
            )
        }
    }
}

/** 每天约可花的金额：十元以上不写小数。 */
internal fun perDayText(minor: Long, currency: String): String =
    signedMoney(if (minor >= 1_000L) minor / 100L * 100L else minor, currency, explicitPlus = false)
        .let { if (minor >= 1_000L) it.removeSuffix(".00") else it }
