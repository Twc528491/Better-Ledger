package io.github.twc528491.betterledger.ui.common.charts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AxisScaleTest {
    private fun zh(ticks: List<Long>) = AxisScale.labels(ticks, Locale.SIMPLIFIED_CHINESE)
    private fun en(ticks: List<Long>) = AxisScale.labels(ticks, Locale.US)

    @Test
    fun `从零开始的刻度取整`() {
        assertEquals(listOf("0", "3千", "6千", "9千"), zh(AxisScale.fromZero(820_000)))
        assertEquals(listOf("0", "3K", "6K", "9K"), en(AxisScale.fromZero(820_000)))
        assertEquals(listOf("0", "50", "100", "150"), zh(AxisScale.fromZero(14_000)))
        assertEquals(listOf(0L), AxisScale.fromZero(0))
    }

    @Test
    fun `净资产刻度不强制从零开始`() {
        val ticks = AxisScale.covering(2_370_150, 4_852_000)
        assertEquals(listOf("2万", "3万", "4万", "5万"), zh(ticks))
        assertEquals(listOf("20K", "30K", "40K", "50K"), en(ticks))
    }

    @Test
    fun `变化很小时增加小数位，每档文字都不相同`() {
        val labels = zh(AxisScale.covering(4_852_000, 4_861_000))
        assertEquals(labels.size, labels.toSet().size)
        assertTrue(labels.toString(), labels.all { it.matches(Regex("""4\.8\d+万""")) })
    }

    @Test
    fun `负数与跨零`() {
        assertEquals(listOf("−2万", "−1万", "0", "1万"), zh(AxisScale.covering(-1_500_000, 600_000)))
        assertEquals("0", zh(AxisScale.covering(-1_500_000, 600_000))[2])
    }

    @Test
    fun `各种范围都是四到五档并盖住数据`() {
        val values = listOf(0L, 1L, 99L, 12_345L, 999_999L, 4_852_000L, 123_456_789L, 98_765_432_100L)
        for (a in values + values.map { -it }) for (b in values + values.map { -it }) {
            if (a > b) continue
            val ticks = AxisScale.covering(a, b)
            assertTrue("$a..$b $ticks", ticks.size in 4..5 && ticks.first() <= a && ticks.last() >= b)
            if (a >= 0) assertTrue("$a..$b $ticks", ticks.first() >= 0)
            assertEquals("$a..$b $ticks", ticks.size, zh(ticks).toSet().size)
            assertEquals("$a..$b $ticks", ticks.size, en(ticks).toSet().size)
        }
    }
}
