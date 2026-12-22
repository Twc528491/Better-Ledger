package io.github.twc528491.betterledger.domain.calc

import org.junit.Assert.assertEquals
import org.junit.Test

class HeatLevelsTest {
    private fun yuan(vararg v: Double) = v.map { Math.round(it * 100) }

    @Test
    fun `界线按当月数据取整`() {
        val days = yuan(46.0, 83.5, 28.0, 312.0, 64.0, 158.0, 97.0, 35.0, 22.0, 420.0, 51.0, 39.0, 186.0, 124.0, 33.0, 47.0, 268.0, 41.0, 29.5, 342.0, 174.0, 46.5)
        val levels = HeatLevels.of(days + List(9) { 0L })
        assertEquals(26_000L, levels.top)
        assertEquals(listOf(0, 1, 2, 3, 4), yuan(28.0, 46.0, 97.0, 158.0, 268.0).map(levels::levelOf))
    }

    @Test
    fun `一笔大额不会让其他日子都变成最浅`() {
        val levels = HeatLevels.of(yuan(9_000.0, 50.0, 60.0, 40.0, 55.0, 70.0, 45.0, 65.0, 52.0, 48.0))
        assertEquals(4, levels.levelOf(7_000L))
        assertEquals(3, levels.levelOf(5_000L))
    }

    @Test
    fun `没有支出时全部最浅`() {
        val levels = HeatLevels.of(List(30) { 0L })
        assertEquals(0L, levels.top)
        assertEquals(0, levels.levelOf(0L))
        assertEquals(4, HeatLevels.of(listOf(5L)).levelOf(5L))
    }
}
