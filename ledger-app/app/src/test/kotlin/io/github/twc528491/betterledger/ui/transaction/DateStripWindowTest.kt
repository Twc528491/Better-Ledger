package io.github.twc528491.betterledger.ui.transaction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DateStripWindowTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun end(selected: LocalDate, current: LocalDate? = null) = DateStripWindow.endFor(selected, today, current)

    @Test
    fun `最近二十八天内今天在最右`() {
        assertEquals(today, end(today))
        assertEquals(today, end(today.minusDays(27)))
        assertEquals(28, DateStripWindow.daysEndingAt(today).size)
        assertEquals(today.minusDays(27), DateStripWindow.daysEndingAt(today).first())
    }

    @Test
    fun `更早或未来的日期换到包含它的一段`() {
        for (date in listOf(today.minusDays(28), today.minusYears(2), today.plusDays(1), today.plusMonths(3))) {
            assertTrue("$date", date in DateStripWindow.daysEndingAt(end(date)))
        }
        assertEquals(today.plusDays(3), end(today.plusDays(3)))
    }

    @Test
    fun `在同一段里点选相邻日期不会跳动，选回最近的日期就恢复`() {
        val old = today.minusDays(100)
        val shown = end(old)
        assertEquals(shown, end(old.plusDays(5), shown))
        assertEquals(today, end(today.minusDays(2), shown))
    }
}
