package io.github.twc528491.betterledger.ui.home

import androidx.compose.ui.geometry.Size
import io.github.twc528491.betterledger.domain.calc.DailyExpenseCalculator
import io.github.twc528491.betterledger.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class HomePlaneLayoutTest {
    private val text = Size(130f, 76f)

    /** 每天支出相同，累计正好到 [spent] 元。 */
    private fun layout(today: Int, spent: Long, budget: Long?, width: Float = 390f): HomePlaneLayout {
        val inputs = (1..today).map { day ->
            DailyExpenseCalculator.TxInput(
                TransactionType.EXPENSE, spent * 100 * day / today - spent * 100 * (day - 1) / today,
                LocalDate.of(2026, 12, day).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            )
        }
        val comparison = DailyExpenseCalculator.compareWithPrevious(
            inputs, YearMonth.of(2026, 12), LocalDate.of(2026, 12, today), ZoneOffset.UTC,
        )
        return HomePlaneLayout(HomeChartData(comparison, budget?.times(100), emptyList()), Size(width, HomePlaneLayout.HEIGHT_DP), 1f)
    }

    @Test
    fun edgeEndsAtTheMonthTotalAndThenHeadsForTheBudget() {
        val l = layout(22, 2_646, 4_000)
        assertEquals(l.yOf(264_600), l.current.last().y, 0.01f)
        assertTrue(l.towardsBudget)
        assertEquals(l.yOf(400_000), l.end.y, 0.01f)
        assertEquals(390f, l.end.x, 0f)
    }

    @Test
    fun edgeStaysLevelWithoutABudgetOrWhenOverIt() {
        listOf(layout(15, 1_700, null), layout(22, 5_200, 4_000)).forEach { l ->
            assertFalse(l.towardsBudget)
            assertEquals(l.current.last().y, l.end.y, 0.01f)
        }
    }

    @Test
    fun budgetTextIsPlacedBelowOnlyWhenTheColorWouldCoverIt() {
        assertTrue(layout(22, 2_646, 4_000).fitsBelow(text, 16f))
        assertTrue(layout(1, 46, 4_000).fitsBelow(text, 16f))
        assertTrue(layout(31, 3_990, 4_000).fitsBelow(text, 16f))
        assertFalse("low spending late in the month", layout(28, 500, 4_000).fitsBelow(text, 16f))
    }

    /** 判定放得下时，文字范围内的色块下边缘必须都在文字上方。 */
    @Test
    fun placedTextNeverTouchesTheColor() {
        for (today in 1..31) for (spent in listOf(0L, 300, 1_500, 2_646, 3_900, 4_500)) for (width in listOf(320f, 390f, 600f)) {
            val l = layout(today, spent, 4_000, width)
            if (!l.fitsBelow(text, 16f)) continue
            val left = width - 16f - text.width
            val points = l.current + l.end
            points.zipWithNext().forEach { (a, b) ->
                (0..10).map { a + (b - a) * (it / 10f) }.filter { it.x >= left }.forEach {
                    assertTrue("day $today spent $spent width $width", it.y < l.textTop(text.height))
                }
            }
        }
    }

    @Test
    fun daysMapBackFromTheirOwnPosition() {
        val l = layout(22, 2_646, 4_000)
        (1..22).forEach { assertEquals(it, l.dayAt(l.xOf(it))) }
        assertEquals(22, l.dayAt(389f))
        assertEquals(1, l.dayAt(-5f))
    }
}
