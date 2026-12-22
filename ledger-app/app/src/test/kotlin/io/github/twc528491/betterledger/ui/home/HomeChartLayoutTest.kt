package io.github.twc528491.betterledger.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.twc528491.betterledger.domain.calc.DailyExpenseCalculator
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry.touches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class HomeChartLayoutTest {
    private val income = Size(24f, 16f)
    private val budget = Size(60f, 16f)
    private val previous = Size(24f, 16f)

    /** 每天支出相同，累计正好到 [spent]；上月同样均匀。金额单位：元。 */
    private fun data(
        today: Int,
        spent: Long,
        previousTotal: Long = 3_000,
        budget: Long? = 4_000,
        incomes: List<Pair<Int, Long>> = listOf(15 to 8_200),
    ): HomeChartData {
        fun spread(month: Int, days: Int, total: Long) = (1..days).map { day ->
            val amount = total * 100 * day / days - total * 100 * (day - 1) / days
            DailyExpenseCalculator.TxInput(
                TransactionType.EXPENSE, amount,
                LocalDate.of(2026, month, day).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            )
        }
        val comparison = DailyExpenseCalculator.compareWithPrevious(
            spread(12, today, spent) + spread(11, 30, previousTotal),
            java.time.YearMonth.of(2026, 12), LocalDate.of(2026, 12, today), ZoneOffset.UTC,
        )
        return HomeChartData(comparison, budget?.times(100), incomes.filter { it.first <= today }.map { IncomeDay(it.first, it.second * 100) })
    }

    private fun layout(data: HomeChartData, width: Float = 390f, scale: Float = 1f) =
        HomeChartLayout(data, Size(width, 196f), 1f, income * scale, budget * scale, previous * scale)

    private fun assertReadable(name: String, l: HomeChartLayout, scale: Float = 1f) {
        val labels = listOfNotNull(
            l.incomeLabelAt?.let { Rect(it, income * scale) },
            l.budgetLabelAt?.let { Rect(it, budget * scale) },
            l.previousLabelAt?.let { Rect(it, previous * scale) },
        )
        for (rect in labels) {
            assertTrue("$name 出界", rect.left >= 0 && rect.top >= 0 && rect.right <= l.size.width && rect.bottom <= l.stemBottom)
            for (line in listOf(l.current, l.previous)) line.zipWithNext().forEach { (a, b) ->
                assertFalse("$name 压住曲线", ChartGeometry.crosses(rect, a, b))
            }
            l.incomeLines().forEach { (a, b) -> assertFalse("$name 压住收入线", ChartGeometry.crosses(rect, a, b)) }
            assertFalse("$name 压住圆点", ChartGeometry.touchesCircle(rect, l.dot, HomeChartLayout.DOT_HALO_DP))
            labels.filter { it !== rect }.forEach { assertFalse("$name 标签相互压住", rect.touches(it)) }
        }
    }

    @Test
    fun `各种日期与金额下标签都不压住曲线和彼此`() {
        var hidden = 0
        var total = 0
        for (width in listOf(360f, 390f, 430f)) for (scale in listOf(1f, 1.3f)) for (today in listOf(1, 5, 15, 28, 31)) {
            for (spent in listOf(120L, 2_600L, 3_900L, 5_600L)) for (budget in listOf<Long?>(4_000, null)) {
                for (previousTotal in listOf(0L, 3_000L, 3_950L)) {
                    for (incomes in listOf(emptyList(), listOf(1 to 8_200L), listOf(15 to 8_200L), listOf(15 to 2_500L), listOf(5 to 3_000L, 15 to 300L, 28 to 5_000L))) {
                        val d = data(today, spent, previousTotal, budget, incomes)
                        val l = layout(d, width, scale)
                        val name = "宽$width 字$scale $today 日 支出$spent 预算$budget 上月$previousTotal 收入$incomes"
                        assertReadable(name, l, scale)
                        if (budget != null) assertNotNull("$name 没有预算标签", l.budgetLabelAt)
                        if (d.incomes.isNotEmpty()) assertNotNull("$name 没有收入标签", l.incomeLabelAt)
                        if (previousTotal > 0) { total++; if (l.previousLabelAt == null) hidden++ }
                    }
                }
            }
        }
        assertTrue("上月标签隐藏过多：$hidden / $total", hidden * 10 < total)
    }

    @Test
    fun `与设计稿相同的情况使用设计稿的位置`() {
        val l = layout(data(22, 2_646))
        assertEquals(l.incomeEndX + 7f, l.incomeLabelAt!!.x, 0.01f)
        assertEquals(390f - 12f - budget.width, l.budgetLabelAt!!.x, 0.01f)
        assertTrue(l.budgetLabelAt!!.y < l.budgetY!!)
    }

    @Test
    fun `收入超过其余最大值一倍半时才省略高度`() {
        assertFalse(data(22, 2_000, 3_000, 4_000, listOf(15 to 6_000L)).isIncomeBroken)
        assertTrue(data(22, 2_000, 3_000, 4_000, listOf(15 to 6_001L)).isIncomeBroken)
        assertFalse(data(22, 0, 0, null, listOf(15 to 6_000L)).isIncomeBroken)
        val real = layout(data(22, 2_000, 3_000, 4_000, listOf(15 to 5_000L)))
        assertNull(real.breakY)
        assertEquals(real.yOf(500_000), real.incomeSteps.single().toY, 0.01f)
    }

    @Test
    fun `只有占两成以上的收入画竖线，多笔逐级升高`() {
        val l = layout(data(28, 2_000, incomes = listOf(3 to 100L, 10 to 6_000L, 20 to 2_000L)))
        assertEquals(listOf(false, true, true), l.incomeSteps.map { it.isMajor })
        assertTrue(l.incomeSteps.zipWithNext().all { (a, b) -> b.toY < a.toY })
        assertTrue(l.incomeSteps.all { it.toY < l.breakY!! })
    }

    @Test
    fun `末端等于本月支出，超支时曲线越过预算线`() {
        val d = data(28, 5_600)
        val l = layout(d)
        assertEquals(d.comparison.total, d.comparison.cumulativeAt(d.restDay))
        assertEquals(l.yOf(d.comparison.total), l.dot.y, 0.01f)
        assertTrue(l.dot.y < l.budgetY!!)
        assertTrue(l.dot.y >= 0f)
    }

    @Test
    fun `拖动位置换算为日期并限制在已过的日子`() {
        val l = layout(data(22, 2_646))
        assertEquals(10, l.dayAt(l.xOf(10) + 3f))
        assertEquals(1, l.dayAt(-40f))
        assertEquals(22, l.dayAt(389f))
    }

    @Test
    fun `当前日期附近的刻度隐藏`() {
        assertEquals(listOf(1, 5, 10, 15, 25, 30), HomeChartLayout.axisDays(31, 22).filter { it != 20 })
        assertFalse(20 in HomeChartLayout.axisDays(31, 22))
        assertFalse(30 in HomeChartLayout.axisDays(31, 31))
    }

    @Test
    fun `平滑曲线不越过相邻两点`() {
        val points = listOf(Offset(0f, 100f), Offset(10f, 100f), Offset(20f, 40f), Offset(30f, 40f), Offset(40f, 10f))
        val slopes = ChartGeometry.slopes(points)
        assertTrue(slopes.all { it <= 0f })
        assertEquals(0f, slopes[0], 0f)
        assertEquals(0f, slopes[2], 0f)
    }
}
