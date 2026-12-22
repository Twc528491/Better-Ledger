package io.github.twc528491.betterledger.ui.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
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
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.calc.NetWorthHistory
import io.github.twc528491.betterledger.ui.common.charts.AxisScale
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry
import io.github.twc528491.betterledger.ui.common.rememberHapticTick
import io.github.twc528491.betterledger.ui.common.signedMoney
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 近六个月净资产曲线。横线从左边距开始，刻度文字靠右，与下方账户金额同一条右边线；曲线不进入刻度列。
 * 横向拖动或按住某个月查看当月末，松手回到现在；轻点一下则停留片刻。[selected] 为 null 时停在最后一个点。
 */
@Composable
internal fun NetWorthChart(
    points: List<NetWorthHistory.Point>,
    currency: String,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer()
    val accent = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val axisStyle = LedgerNumerals.of(MaterialTheme.typography.labelSmall)
        .copy(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val index = (selected ?: points.lastIndex).coerceIn(points.indices)
    val ticks = remember(points) { AxisScale.covering(points.minOf { it.amount }, points.maxOf { it.amount }) }
    val labels = remember(ticks, locale, axisStyle) { AxisScale.labels(ticks, locale).map { measurer.measure(it, axisStyle) } }
    val months = remember(points, locale, axisStyle, index, accent) {
        points.mapIndexed { i, p ->
            val name = DateLabels.month(p.month.monthValue, locale)
            measurer.measure(name, if (selected != null && i == index) axisStyle.copy(color = accent, fontWeight = FontWeight.SemiBold) else axisStyle)
        }
    }
    val description = stringResource(
        R.string.account_chart_cd, points.size,
        signedMoney(points.first().amount, currency, explicitPlus = false),
        signedMoney(points.last().amount, currency, explicitPlus = false),
    )
    val state = "${DateLabels.yearMonth(points[index].month, locale)} ${signedMoney(points[index].amount, currency, explicitPlus = false)}"
    val tick = rememberHapticTick()
    val currentIndex by rememberUpdatedState(index)
    val select by rememberUpdatedState(onSelect)
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<Job?>(null) }

    BoxWithConstraints(modifier.fillMaxWidth().height(162.dp)) {
        val density = LocalDensity.current
        val geometry = remember(points, ticks, labels, constraints.maxWidth, density) {
            with(density) {
                val left = PageMargin.toPx()
                val right = constraints.maxWidth - PageMargin.toPx() - labels.maxOf { it.size.width } - 10.dp.toPx()
                val top = 16.dp.toPx()
                val bottom = 128.dp.toPx()
                val inset = 12.dp.toPx()
                val span = (ticks.last() - ticks.first()).toDouble()
                fun y(amount: Long) = bottom - ((amount - ticks.first()) / span).toFloat() * (bottom - top)
                NetWorthGeometry(
                    left, right, bottom, ticks.map(::y),
                    points.mapIndexed { i, p -> Offset(left + inset + (right - left - 2 * inset) * i / (points.size - 1), y(p.amount)) },
                )
            }
        }
        val curve = remember(geometry) { ChartGeometry.smoothPath(geometry.points) }
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = description
                    stateDescription = state
                    progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..points.lastIndex.toFloat(), points.size - 2)
                    setProgress { target ->
                        val next = Math.round(target).coerceIn(points.indices)
                        select(next.takeIf { it != points.lastIndex })
                        next != currentIndex
                    }
                }
                .pointerInput(geometry) {
                    fun moveTo(x: Float) {
                        val next = geometry.indexAt(x)
                        if (next != currentIndex) tick()
                        select(next)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        release?.cancel()
                        // 横向拖动或按住才接管：纵向滑动仍滚动页面，数字也不会跟着闪一下。
                        var released = false
                        var drag: PointerInputChange? = withTimeoutOrNull(HOLD_MS) {
                            awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                .also { released = it == null }
                        }
                        if (released) {
                            // 很快就松手（不是滑走）：点按月份，停留片刻再回到现在。
                            val end = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (end != null && end.changedToUpIgnoreConsumed() && !end.isConsumed) {
                                moveTo(down.position.x)
                                release = scope.launch {
                                    delay(TAP_SHOW_MS)
                                    select(null)
                                }
                            }
                            return@awaitEachGesture
                        }
                        moveTo((drag ?: down).position.x)
                        if (drag == null) drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        if (drag != null) {
                            horizontalDrag(drag.id) { change ->
                                change.consume()
                                moveTo(change.position.x)
                            }
                        }
                        select(null)
                    }
                },
        ) {
            geometry.tickY.forEachIndexed { i, y ->
                drawLine(grid, Offset(geometry.left, y), Offset(geometry.right, y), 1.dp.toPx())
                drawText(labels[i], topLeft = Offset(size.width - PageMargin.toPx() - labels[i].size.width, y - labels[i].size.height / 2f))
            }
            months.forEachIndexed { i, label ->
                drawText(label, topLeft = Offset(geometry.points[i].x - label.size.width / 2f, 142.dp.toPx()))
            }
            val at = geometry.points[index]
            val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
            if (index < points.lastIndex) drawPath(curve, accent.copy(alpha = 0.25f), style = stroke)
            clipRect(right = if (index < points.lastIndex) at.x else size.width) { drawPath(curve, accent, style = stroke) }
            drawLine(accent.copy(alpha = 0.35f), at, Offset(at.x, geometry.bottom), 1.dp.toPx())
            drawCircle(accent.copy(alpha = 0.16f), 11.dp.toPx(), at)
            drawCircle(accent, 5.dp.toPx(), at)
        }
    }
}

private const val HOLD_MS = 120L
private const val TAP_SHOW_MS = 1_800L

private class NetWorthGeometry(
    val left: Float,
    val right: Float,
    val bottom: Float,
    val tickY: List<Float>,
    val points: List<Offset>,
) {
    fun indexAt(x: Float): Int = points.indices.minBy { kotlin.math.abs(points[it].x - x) }
}
