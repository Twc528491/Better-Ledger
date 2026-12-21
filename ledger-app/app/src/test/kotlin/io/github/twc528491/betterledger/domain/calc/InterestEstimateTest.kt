package io.github.twc528491.betterledger.domain.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InterestEstimateTest {

    @Test
    fun `按年化与天数估算并四舍五入到分`() {
        // 10,000.00 × 3.65% ÷ 365 = 每天 1.00
        assertEquals(100L, InterestEstimate.accrued(1_000_000, 365, 1))
        assertEquals(700L, InterestEstimate.accrued(1_000_000, 365, 7))
        // 10,020.00 × 1.85% ÷ 365 × 7 = 3.5550…
        assertEquals(356L, InterestEstimate.accrued(1_002_000, 185, 7))
    }

    @Test
    fun `没有利率、当天、余额非正或不足一分时不显示`() {
        assertNull(InterestEstimate.accrued(1_000_000, null, 5))
        assertNull(InterestEstimate.accrued(1_000_000, 0, 5))
        assertNull(InterestEstimate.accrued(1_000_000, 200, 0))
        assertNull(InterestEstimate.accrued(0, 200, 5))
        assertNull(InterestEstimate.accrued(-1_000_000, 200, 5))
        assertNull(InterestEstimate.accrued(100, 200, 1))
    }

    @Test
    fun `超大余额不溢出`() {
        assertEquals(9_223_372_036_854L * 100, InterestEstimate.accrued(9_223_372_036_854L * 100, 10_000, 365))
    }

    @Test
    fun `百分数与万分之一互转`() {
        assertEquals(185, InterestEstimate.parsePercent("1.85"))
        assertEquals(200, InterestEstimate.parsePercent(" 2% "))
        assertEquals(10_000, InterestEstimate.parsePercent("100"))
        assertNull(InterestEstimate.parsePercent("0"))
        assertNull(InterestEstimate.parsePercent("100.01"))
        assertNull(InterestEstimate.parsePercent("1.855"))
        assertNull(InterestEstimate.parsePercent("-1"))
        assertNull(InterestEstimate.parsePercent(""))
        assertEquals("1.85", InterestEstimate.formatPercent(185))
        assertEquals("2", InterestEstimate.formatPercent(200))
        assertEquals("100", InterestEstimate.formatPercent(10_000))
    }
}
