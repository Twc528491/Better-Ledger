package io.github.twc528491.betterledger.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.twc528491.betterledger.domain.calc.DailyExpenseComparison
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry.touches

/** 某天到账的收入合计。 */
data class IncomeDay(val day: Int, val amount: Long)

/** 首页曲线的数据。 */
data class HomeChartData(
    val comparison: DailyExpenseComparison,
    /** 总预算；没有设置时为 null。 */
    val budget: Long?,
    /** 按日期升序，每天一项。 */
    val incomes: List<IncomeDay>,
) {
    /** 不拖动时停留的日期：今天；已经记了未来日期的账单时为其中最晚的一天，这样末端总等于本月支出。 */
    val restDay: Int get() = comparison.elapsedDays

    val hasPrevious: Boolean get() = comparison.previousTotal > 0L

    val incomeTotal: Long get() = incomes.sumOf { it.amount }

    /** 预算、本月支出、上月支出三者最大值：决定支出部分的比例。 */
    val reference: Long get() = maxOf(budget ?: 0L, comparison.total, comparison.previousTotal)

    /** 收入远高于其余几项时不按比例画，改放在图的顶部，并在竖线上画出省略记号。 */
    val isIncomeBroken: Boolean get() = reference > 0L && incomeTotal * 2 > reference * 3
}

/**
 * 首页曲线的布局（纯计算，像素坐标）：各条线的位置，以及“收入 / 预算 / 上月”三个标签放在哪里。
 * 标签各有多个候选位置，取都不碰到曲线、圆点和彼此的一组；放不下时先隐藏“上月”。
 */
internal class HomeChartLayout(
    val data: HomeChartData,
    val size: Size,
    /** 1dp 对应的像素。 */
    private val dp: Float,
    incomeLabel: Size,
    budgetLabel: Size,
    previousLabel: Size,
) {
    /** 收入线的一级：[from] 到 [to] 为竖直段；[isMajor] 时竖线画到底。 */
    class IncomeStep(val day: Int, val x: Float, val fromY: Float, val toY: Float, val isMajor: Boolean)

    private val days = data.comparison.days.size
    private val edge = 12f * dp
    val baseY = 172f * dp
    val stemBottom = 178f * dp
    val axisCenterY = 188f * dp

    /** 支出部分的最高处；收入画在顶部时让出位置。 */
    private val topY = maxOf(if (data.isIncomeBroken) 46f * dp else 30f * dp, budgetLabel.height + 6f * dp + if (data.isIncomeBroken) 14f * dp else 0f)
    private val scaleMax = maxOf(data.reference, if (data.isIncomeBroken) 0L else data.incomeTotal).coerceAtLeast(1L)

    fun xOf(day: Int): Float = size.width * day / (days + 1)

    fun yOf(amount: Long): Float = baseY - (amount.toDouble() / scaleMax).toFloat() * (baseY - topY)

    fun dayAt(x: Float): Int = Math.round(x * (days + 1) / size.width).coerceIn(1, data.restDay.coerceAtLeast(1))

    /** 曲线从 0 日的 0 元画起。 */
    val current: List<Offset> = (0..data.restDay).map { Offset(xOf(it), yOf(data.comparison.cumulativeAt(it))) }

    val previous: List<Offset> =
        if (!data.hasPrevious) emptyList()
        else (0..minOf(days, data.comparison.previousCumulative.size)).map { Offset(xOf(it), yOf(data.comparison.previousAt(it))) }

    val budgetY: Float? = data.budget?.let(::yOf)

    val incomeSteps: List<IncomeStep> = buildIncomeSteps()

    /** 省略记号的中心高度；收入按比例画时为 null。 */
    val breakY: Float? = if (data.isIncomeBroken) 30f * dp else null

    /** 收入线横着走到的位置。 */
    val incomeEndX: Float = maxOf(xOf(data.restDay), incomeSteps.lastOrNull()?.x ?: 0f)

    private fun buildIncomeSteps(): List<IncomeStep> {
        val total = data.incomeTotal
        if (total <= 0L) return emptyList()
        var sum = 0L
        var y = baseY
        return data.incomes.map { income ->
            sum += income.amount
            val next = when {
                !data.isIncomeBroken -> yOf(sum)
                else -> (24f - 10f * (sum.toDouble() / total).toFloat()) * dp
            }
            IncomeStep(income.day, xOf(income.day), y, next, isMajor = income.amount * 5 >= total).also { y = next }
        }
    }

    val dot: Offset = current.last()

    var incomeLabelAt: Offset? = null
        private set
    var budgetLabelAt: Offset? = null
        private set
    var previousLabelAt: Offset? = null
        private set

    init {
        placeLabels(incomeLabel, budgetLabel, previousLabel)
    }

    private fun placeLabels(income: Size, budget: Size, previous: Size) {
        val incomeOptions = if (incomeSteps.isEmpty()) emptyList() else incomeCandidates(income).filter(::isClear)
        val budgetOptions = budgetY?.let { budgetCandidates(it, budget) }.orEmpty().filter(::isClear)
        val previousOptions = previousCandidates(previous).filter(::isClear)
        var best: Triple<Rect?, Rect?, Rect?>? = null
        var bestCost = Int.MAX_VALUE
        // 选项按优先顺序排列，序号越小越好；不显示的代价依次为：上月 < 收入 < 预算。
        val incomes = incomeOptions.map<Rect, Rect?> { it } + null
        val budgets = budgetOptions.map<Rect, Rect?> { it } + null
        val previouses = previousOptions.map<Rect, Rect?> { it } + null
        budgets.forEachIndexed { b, budgetRect ->
            incomes.forEachIndexed { i, incomeRect ->
                if (budgetRect == null || incomeRect == null || !budgetRect.touches(incomeRect)) {
                    val p = previouses.indexOfFirst { r ->
                        r == null || !(budgetRect?.touches(r) ?: false) && !(incomeRect?.touches(r) ?: false)
                    }
                    val cost = (if (budgetRect == null) 10_000 else b * 2) + (if (incomeRect == null) 1_000 else i * 2) +
                        if (previouses[p] == null) 100 else p
                    if (cost < bestCost) {
                        bestCost = cost
                        best = Triple(incomeRect, budgetRect, previouses[p])
                    }
                }
            }
        }
        incomeLabelAt = best?.first?.topLeft
        budgetLabelAt = best?.second?.topLeft
        previousLabelAt = best?.third?.topLeft
    }

    private fun at(x: Float, y: Float, label: Size) = Rect(Offset(x.coerceIn(edge, maxOf(edge, size.width - edge - label.width)), y), label)

    private fun budgetCandidates(y: Float, label: Size): List<Rect> {
        val above = y - 3f * dp - label.height
        val below = y + 4f * dp
        return listOf(1f, 0f, 0.8f, 0.2f, 0.6f, 0.4f, 0.5f).flatMap { fraction ->
            val x = fraction * (size.width - label.width)
            listOf(at(x, above, label), at(x, below, label))
        }
    }

    private fun incomeCandidates(label: Size): List<Rect> {
        val y = incomeSteps.last().toY
        val firstX = incomeSteps.first().x
        val lastX = incomeSteps.last().x
        val above = y - 5f * dp - label.height
        val below = y + 5f * dp
        val middle = y - label.height / 2f
        return listOf(
            Rect(Offset(incomeEndX + 7f * dp, middle), label),
            at(incomeEndX - label.width, above, label),
            at(incomeEndX - label.width, below, label),
            at(lastX + 6f * dp, above, label),
            at(lastX + 6f * dp, below, label),
            at(incomeEndX + 7f * dp, above, label),
            at(incomeEndX + 7f * dp, below, label),
            Rect(Offset(lastX - 8f * dp - label.width, middle), label),
            Rect(Offset(firstX - 8f * dp - label.width, incomeSteps.first().toY - label.height / 2f), label),
            at(lastX - 8f * dp - label.width, below, label),
            at(firstX - 8f * dp - label.width, below, label),
            // 收入当天到账、又与支出接近时，线很短且挨着圆点：再往外让一些。
            at(lastX - label.width / 2f, above - 12f * dp, label),
            at(lastX + 18f * dp, middle, label),
            at(lastX + 18f * dp, above, label),
            at(lastX - 18f * dp - label.width, above, label),
            at(lastX - 18f * dp - label.width, middle, label),
            at(lastX - 18f * dp - label.width, above - 14f * dp, label),
        ) + listOf(0.7f, 0.5f, 0.3f).flatMap { fraction ->
            val x = lastX + (incomeEndX - lastX) * fraction - label.width / 2f
            listOf(at(x, above, label), at(x, below, label))
        }
    }

    private fun previousCandidates(label: Size): List<Rect> {
        if (previous.size < 2) return emptyList()
        val last = previous.lastIndex
        return (last downTo 2 step 2).flatMap { index ->
            val rect = at(previous[index].x - label.width / 2f, 0f, label)
            val near = previous.filter { it.x >= rect.left - xOf(1) && it.x <= rect.right + xOf(1) }.ifEmpty { listOf(previous[index]) }
            listOf(
                at(rect.left, near.maxOf { it.y } + 5f * dp, label),
                at(rect.left, near.minOf { it.y } - 5f * dp - label.height, label),
            )
        }
    }

    /** 不出界，也不碰到任何线条与圆点（四周各留 2dp）。 */
    private fun isClear(label: Rect): Boolean {
        if (label.left < 0f || label.right > size.width || label.top < 0f || label.bottom > stemBottom) return false
        val rect = label.inflate(2f * dp)
        fun polyline(points: List<Offset>) = points.zipWithNext().any { (a, b) -> ChartGeometry.crosses(rect, a, b) }
        if (polyline(current) || polyline(previous)) return false
        if (budgetY != null && ChartGeometry.crosses(rect, Offset(0f, budgetY), Offset(size.width, budgetY))) return false
        if (ChartGeometry.touchesCircle(rect, dot, DOT_HALO_DP * dp)) return false
        if (ChartGeometry.crosses(rect, dot, Offset(dot.x, stemBottom))) return false
        return incomeLines().none { (a, b) -> ChartGeometry.crosses(rect, a, b) } &&
            incomeSteps.none { ChartGeometry.touchesCircle(rect, Offset(it.x, it.toY), 3f * dp) } &&
            incomeSteps.none { it.isMajor && breakY != null && rect.touches(Rect(Offset(it.x, breakY), 5f * dp)) }
    }

    /** 收入线用到的全部线段。 */
    fun incomeLines(): List<Pair<Offset, Offset>> = incomeSteps.flatMapIndexed { index, step ->
        val endX = incomeSteps.getOrNull(index + 1)?.x ?: incomeEndX
        listOf(
            Offset(step.x, if (step.isMajor || index == 0) stemBottom else step.fromY) to Offset(step.x, step.toY),
            Offset(step.x, step.toY) to Offset(endX, step.toY),
        )
    }

    companion object {
        const val DOT_HALO_DP = 11f

        /** 日期刻度；与当前日期相差不到三天的隐藏。 */
        fun axisDays(daysInMonth: Int, currentDay: Int): List<Int> =
            (listOf(1) + (5..daysInMonth step 5)).filter { kotlin.math.abs(it - currentDay) >= 3 }
    }
}
