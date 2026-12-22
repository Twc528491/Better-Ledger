package io.github.twc528491.betterledger.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry
import io.github.twc528491.betterledger.ui.common.incomeColor
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.rememberHapticTick
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money

val HomeChartHeight = 196.dp

/**
 * 首页曲线：本月累计支出（实线）、上月（虚线）、预算线与收入线，左右贴到屏幕边缘。
 * 横向拖动查看某一天，松手回到今天；纵向滑动仍滚动页面。读屏用户可以按天调整。
 * [selectedDay] 为 null 时停留在今天。
 */
@Composable
fun HomeChart(
    data: HomeChartData,
    currency: String,
    selectedDay: Int?,
    onSelectDay: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val accent = MaterialTheme.colorScheme.primary
    val over = overspendColor()
    val income = incomeColor()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val outline = MaterialTheme.colorScheme.outline
    val labelStyle = LedgerNumerals.of(MaterialTheme.typography.bodySmall).copy(fontSize = 12.sp, color = muted)
    val axisStyle = LedgerNumerals.of(MaterialTheme.typography.labelSmall).copy(fontSize = 10.sp, color = muted)

    val incomeText = stringResource(R.string.type_income)
    val previousText = stringResource(R.string.chart_last_month)
    // 预算是整数时不写小数；标签只求好认，准确金额在下面的“预算还剩”。
    val budgetText = data.budget?.let { stringResource(R.string.home_budget_line, Money.formatMinor(it).removeSuffix(".00")) }

    val day = (selectedDay ?: data.restDay).coerceIn(1, data.restDay.coerceAtLeast(1))
    val dayFormat = stringResource(R.string.chart_day_axis)
    val comparison = data.comparison
    val incomeAlpha by animateFloatAsState(
        if (day >= (data.incomes.firstOrNull()?.day ?: 0)) 1f else 0.25f, tween(200), label = "income-alpha",
    )

    BoxWithConstraints(modifier.fillMaxWidth().height(HomeChartHeight)) {
        val size = Size(constraints.maxWidth.toFloat(), with(density) { HomeChartHeight.toPx() })
        val incomeLabel = remember(incomeText, labelStyle, income) { measurer.measure(incomeText, labelStyle.copy(color = income)) }
        val budgetLabel = remember(budgetText, labelStyle) { budgetText?.let { measurer.measure(it, labelStyle) } }
        val previousLabel = remember(previousText, labelStyle) { measurer.measure(previousText, labelStyle) }
        val layout = remember(data, size, incomeLabel, budgetLabel, previousLabel) {
            HomeChartLayout(data, size, density.density, incomeLabel.asSize(), budgetLabel?.asSize() ?: Size.Zero, previousLabel.asSize())
        }
        val curve = remember(layout) { ChartGeometry.smoothPath(layout.current) }
        val previousCurve = remember(layout) { ChartGeometry.smoothPath(layout.previous) }
        val axisLabels = remember(layout, day, axisStyle) {
            HomeChartLayout.axisDays(comparison.days.size, day).map { it to measurer.measure(it.toString(), axisStyle) }
        }
        val currentLabel = remember(day, axisStyle, accent, dayFormat) {
            measurer.measure(dayFormat.format(day), axisStyle.copy(color = accent, fontWeight = FontWeight.SemiBold))
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .dayScrubber(data, currency, day, onSelectDay) { x, _ -> layout.dayAt(x) },
        ) {
            if (layout.previous.isNotEmpty()) {
                drawPath(
                    previousCurve, outline.copy(alpha = 0.75f),
                    style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx()))),
                )
                layout.previousLabelAt?.let { drawText(previousLabel, topLeft = it) }
            }
            layout.budgetY?.let { y ->
                drawLine(outline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                val at = layout.budgetLabelAt
                if (budgetLabel != null && at != null) drawText(budgetLabel, topLeft = at)
            }
            drawIncome(layout, income, incomeAlpha)
            layout.incomeLabelAt?.let { drawText(incomeLabel, topLeft = it, alpha = incomeAlpha) }

            axisLabels.forEach { (d, label) -> drawAxisLabel(label, layout.xOf(d), layout.axisCenterY) }
            drawAxisLabel(currentLabel, layout.xOf(day), layout.axisCenterY)

            // 整条先画淡的，再把选中日期之前的部分画实；超过预算线的部分为橙色。
            val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
            val x = layout.xOf(day)
            val amount = comparison.cumulativeAt(day)
            val y = layout.yOf(amount)
            val budgetY = layout.budgetY
            fun curveUpTo(right: Float, alpha: Float) {
                val split = budgetY ?: 0f
                clipRect(0f, split, right, size.height) { drawPath(curve, accent.copy(alpha = alpha), style = stroke) }
                if (split > 0f) clipRect(0f, 0f, right, split) { drawPath(curve, over.copy(alpha = alpha), style = stroke) }
            }
            if (day < data.restDay) curveUpTo(size.width, 0.25f)
            curveUpTo(if (day < data.restDay) x else size.width, 1f)
            val dotColor = if (data.budget != null && amount > data.budget) over else accent
            drawLine(dotColor.copy(alpha = 0.35f), Offset(x, y), Offset(x, layout.stemBottom), 1.dp.toPx())
            drawCircle(dotColor.copy(alpha = 0.16f), HomeChartLayout.DOT_HALO_DP.dp.toPx(), Offset(x, y))
            drawCircle(dotColor, 5.dp.toPx(), Offset(x, y))
        }
    }
}

/**
 * 横向拖动按天查看：[dayAt] 由横坐标和宽度得出日期；每过一天轻微震动，松手回到今天。
 * 纵向滑动不受影响，读屏用户可以按天调整。
 */
@Composable
internal fun Modifier.dayScrubber(
    data: HomeChartData,
    currency: String,
    day: Int,
    onSelectDay: (Int?) -> Unit,
    dayAt: (x: Float, width: Float) -> Int,
): Modifier {
    val comparison = data.comparison
    val summary = homeChartDescription(data, currency)
    val dayState = stringResource(
        R.string.home_chart_day_cd,
        DateLabels.monthDay(comparison.month.atDay(day), LocalConfiguration.current.locales[0]),
        Money.formatWithCurrency(comparison.cumulativeAt(day), currency),
        Money.formatWithCurrency(comparison.days[day - 1].expense, currency),
    )
    val tick = rememberHapticTick()
    val currentDay by rememberUpdatedState(day)
    val select by rememberUpdatedState(onSelectDay)
    val dayOf by rememberUpdatedState(dayAt)
    return semantics {
        contentDescription = summary
        stateDescription = dayState
        if (data.restDay > 1) {
            progressBarRangeInfo = ProgressBarRangeInfo(day.toFloat(), 1f..data.restDay.toFloat(), data.restDay - 2)
            setProgress { target ->
                val next = Math.round(target).coerceIn(1, data.restDay)
                select(next.takeIf { it != data.restDay })
                next != currentDay
            }
        }
    }.pointerInput(data) {
        fun moveTo(x: Float) {
            val next = dayOf(x, size.width.toFloat())
            if (next != currentDay) tick()
            select(next)
        }
        detectHorizontalDragGestures(
            onDragStart = { moveTo(it.x) },
            onDragEnd = { select(null) },
            onDragCancel = { select(null) },
        ) { change, _ ->
            change.consume()
            moveTo(change.position.x)
        }
    }
}

private fun TextLayoutResult.asSize() = Size(size.width.toFloat(), size.height.toFloat())

/** 日期刻度以 [x] 居中，靠边时整体移进屏幕。 */
private fun DrawScope.drawAxisLabel(label: TextLayoutResult, x: Float, centerY: Float) {
    val left = (x - label.size.width / 2f).coerceIn(4.dp.toPx(), size.width - label.size.width - 4.dp.toPx())
    drawText(label, topLeft = Offset(left, centerY - label.size.height / 2f))
}

private fun DrawScope.drawIncome(layout: HomeChartLayout, color: Color, alpha: Float) {
    val steps = layout.incomeSteps
    if (steps.isEmpty()) return
    val line = 1.5.dp.toPx()
    steps.forEachIndexed { index, step ->
        val top = Offset(step.x, step.toY)
        if (step.isMajor) {
            val breakY = layout.breakY
            val faint = color.copy(alpha = 0.5f * alpha)
            if (breakY == null) {
                drawLine(faint, Offset(step.x, layout.stemBottom), top, 1.dp.toPx())
            } else {
                // 竖线中断并画两道小斜杠：这里的高度有省略。
                val gap = 3.dp.toPx()
                val arm = 4.dp.toPx()
                val slant = 2.dp.toPx()
                drawLine(faint, Offset(step.x, layout.stemBottom), Offset(step.x, breakY + gap), 1.dp.toPx())
                drawLine(faint, Offset(step.x, breakY - gap), top, 1.dp.toPx())
                listOf(breakY - gap, breakY + gap).forEach { y ->
                    drawLine(color.copy(alpha = alpha), Offset(step.x - arm, y + slant), Offset(step.x + arm, y - slant), 1.dp.toPx())
                }
            }
        }
        if (index > 0) drawLine(color.copy(alpha = alpha), Offset(step.x, step.fromY), top, line)
        val endX = steps.getOrNull(index + 1)?.x ?: layout.incomeEndX
        drawLine(color.copy(alpha = alpha), top, Offset(endX, step.toY), line)
        if (step.isMajor || index == 0) drawCircle(color.copy(alpha = alpha), 3.dp.toPx(), top)
    }
}

@Composable
private fun homeChartDescription(data: HomeChartData, currency: String): String {
    val parts = mutableListOf(
        stringResource(R.string.home_chart_cd, Money.formatWithCurrency(data.comparison.total, currency)),
    )
    if (data.hasPrevious) {
        parts += stringResource(R.string.home_chart_cd_previous, Money.formatWithCurrency(data.comparison.previousTotal, currency))
    }
    data.budget?.let { parts += stringResource(R.string.home_chart_cd_budget, Money.formatWithCurrency(it, currency)) }
    if (data.incomeTotal > 0L) {
        parts += stringResource(
            if (data.isIncomeBroken) R.string.home_chart_cd_income_broken else R.string.home_chart_cd_income,
            Money.formatWithCurrency(data.incomeTotal, currency),
        )
    }
    return parts.joinToString(stringResource(R.string.chart_list_separator))
}
