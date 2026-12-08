package io.github.twc528491.betterledger.viewmodel

import io.github.twc528491.betterledger.util.CurrentDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class MonthSelectionTest {

    private var date = LocalDate.of(2026, 12, 31)
    private val selection = MonthSelection { YearMonth.from(date) }
    private val december = YearMonth.of(2026, 12)
    private val november = YearMonth.of(2026, 11)
    private val january = YearMonth.of(2027, 1)

    /** 依次执行 [steps]，返回期间观察到的月份。 */
    private fun observed(vararg steps: () -> Unit): List<YearMonth> {
        val seen = mutableListOf<YearMonth>()
        runTest {
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                selection.observe(CurrentDate.observe { date }).toList(seen)
            }
            steps.forEach {
                it()
                advanceTimeBy(CurrentDate.CHECK_INTERVAL_MS + 1)
            }
        }
        return seen
    }

    private val nextDay = { date = date.plusDays(1) }

    @Test
    fun followsTheCalendarIntoTheNextMonth() {
        assertEquals(listOf(december, january), observed(nextDay, nextDay))
    }

    @Test
    fun pickedMonthStaysPut() {
        assertEquals(listOf(december, november), observed({ selection.shift(-1) }, nextDay))
    }

    @Test
    fun returningToTheCurrentMonthFollowsAgain() {
        assertEquals(
            listOf(december, november, december, january),
            observed({ selection.shift(-1) }, { selection.shift(1) }, nextDay),
        )
        date = LocalDate.of(2026, 12, 31)
        selection.select(november)
        assertEquals(listOf(november, december, january), observed({ selection.select(december) }, nextDay))
    }
}
