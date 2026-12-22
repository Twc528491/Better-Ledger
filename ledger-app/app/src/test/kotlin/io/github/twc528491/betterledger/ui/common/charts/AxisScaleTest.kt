package io.github.twc528491.betterledger.ui.common.charts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AxisScaleTest {

    @Test
    fun `从零开始的刻度取整`() {
        assertEquals(listOf("0", "3K", "6K", "9K"), AxisScale.labels(AxisScale.fromZero(820_000)))
        assertEquals(listOf("0", "50", "100", "150"), AxisScale.labels(AxisScale.fromZero(14_000)))
        assertEquals(listOf(0L), AxisScale.fromZero(0))
    }

    @Test
    fun `净资产刻度不强制从零开始`() {
        val ticks = AxisScale.covering(2_370_150, 4_852_000)
        assertEquals(listOf("20K", "30K", "40K", "50K"), AxisScale.labels(ticks))
    }

    @Test
    fun `变化很小时增加小数位，每档文字都不相同`() {
        val labels = AxisScale.labels(AxisScale.covering(4_852_000, 4_861_000))
        assertEquals(labels.size, labels.toSet().size)
        assertTrue(labels.toString(), labels.all { it.matches(Regex("""48\.\d+K""")) })
    }

    @Test
    fun `负数与跨零`() {
        assertEquals(listOf("−20K", "−10K", "0", "10K"), AxisScale.labels(AxisScale.covering(-1_500_000, 600_000)))
        assertEquals("0", AxisScale.labels(AxisScale.covering(-1_500_000, 600_000))[2])
    }

    @Test
    fun `各种范围都是四到五档并盖住数据`() {
        val values = listOf(0L, 1L, 99L, 12_345L, 999_999L, 4_852_000L, 123_456_789L, 98_765_432_100L)
        for (a in values + values.map { -it }) for (b in values + values.map { -it }) {
            if (a > b) continue
            val ticks = AxisScale.covering(a, b)
            assertTrue("$a..$b $ticks", ticks.size in 4..5 && ticks.first() <= a && ticks.last() >= b)
            if (a >= 0) assertTrue("$a..$b $ticks", ticks.first() >= 0)
            assertEquals("$a..$b $ticks", ticks.size, AxisScale.labels(ticks).toSet().size)
        }
    }

    @Test
    fun `单位只用 K、M、B，一万以下又不是整千时写原数`() {
        assertEquals(listOf("0", "2K", "4K"), AxisScale.labels(AxisScale.fromZero(320_500, maxSteps = 2)))
        assertEquals(listOf("0", "2500", "5000"), AxisScale.labels(listOf(0L, 250_000L, 500_000L)))
        assertEquals(listOf("0", "0.6M", "1.2M"), AxisScale.labels(listOf(0L, 60_000_000L, 120_000_000L)))
        assertEquals(listOf("0", "3B"), AxisScale.labels(listOf(0L, 300_000_000_000L)))
        assertEquals("48.6K", AxisScale.labels(listOf(4_860_000L)).single())
        assertEquals("260", AxisScale.labels(listOf(26_000L)).single())
    }
}
