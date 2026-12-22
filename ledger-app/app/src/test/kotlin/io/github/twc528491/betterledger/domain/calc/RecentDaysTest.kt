package io.github.twc528491.betterledger.domain.calc

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RecentDaysTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun items(vararg perDay: Int) = perDay.flatMapIndexed { back, n -> List(n) { today.minusDays(back.toLong()) } }

    private fun sizes(items: List<LocalDate>, limit: Int = 200) = RecentDays.select(items, limit) { it }.map { it.second.size }

    @Test
    fun `最多五天`() = assertEquals(listOf(1, 2, 1, 1, 3), sizes(items(1, 2, 1, 1, 3, 4)))

    @Test
    fun `放不下的一天整天不显示`() = assertEquals(listOf(8, 9), sizes(items(8, 9, 4, 1)))

    @Test
    fun `最近一天超过上限也完整显示`() = assertEquals(listOf(26), sizes(items(26, 1)))

    @Test
    fun `读满上限时不显示可能被截断的最早一天`() = assertEquals(listOf(3, 3), sizes(items(3, 3, 2), limit = 8))

    @Test
    fun `没有账单`() = assertEquals(emptyList<Int>(), sizes(emptyList()))
}
