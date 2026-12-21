package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Ledger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationRulesTest {

    @Test
    fun `没有当天校准时账单时间不变`() {
        assertEquals(500L, CalibrationRules.resolveBillTime(500, emptyList(), before = true))
        assertEquals(500L, CalibrationRules.resolveBillTime(500, emptyList(), before = false))
        assertFalse(CalibrationRules.isBeforeCheckpoint(500, emptyList()))
    }

    @Test
    fun `打开开关置于校准之前 1 毫秒`() {
        assertEquals(499L, CalibrationRules.resolveBillTime(900, listOf(500), before = true))
        // 本来就更早的时间不改动
        assertEquals(300L, CalibrationRules.resolveBillTime(300, listOf(500), before = true))
    }

    @Test
    fun `转账两端都校准过时以较早者为准`() {
        assertEquals(499L, CalibrationRules.resolveBillTime(900, listOf(800, 500), before = true))
        assertFalse(CalibrationRules.isBeforeCheckpoint(600, listOf(800, 500)))
        assertTrue(CalibrationRules.isBeforeCheckpoint(500, listOf(800, 500)))
    }

    @Test
    fun `没动过开关保持原时间，关闭则置于全部校准之后`() {
        assertEquals(300L, CalibrationRules.resolveBillTime(300, listOf(500), before = null))
        assertEquals(801L, CalibrationRules.resolveBillTime(300, listOf(800, 500), before = false))
        assertEquals(900L, CalibrationRules.resolveBillTime(900, listOf(800, 500), before = false))
        // 时刻相等算校准之前，关闭后必须严格晚于校准时刻
        assertTrue(CalibrationRules.isBeforeCheckpoint(500, listOf(500)))
        assertFalse(
            CalibrationRules.isBeforeCheckpoint(
                CalibrationRules.resolveBillTime(500, listOf(500), before = false), listOf(500),
            ),
        )
    }

    @Test
    fun `利息与补记优先落在当前账本，币种不符时退回同币种账本`() {
        fun ledger(id: String, currency: String, archived: Boolean = false) = Ledger(id, id, currency, 0, 0, archived)
        val ledgers = listOf(ledger("usd", "USD"), ledger("old", "CNY", archived = true), ledger("a", "CNY"), ledger("b", "CNY"))
        assertEquals("b", CalibrationRules.entryLedger("CNY", "b", ledgers)?.id)
        assertEquals("a", CalibrationRules.entryLedger("CNY", "usd", ledgers)?.id)
        assertEquals("a", CalibrationRules.entryLedger("CNY", "old", ledgers)?.id)
        assertNull(CalibrationRules.entryLedger("EUR", "a", ledgers))
    }

    @Test
    fun `差额的默认处理：生息账户多出来记为利息，其余只校准余额`() {
        val interest = CalibrationChoice.INTEREST
        val only = CalibrationChoice.BALANCE_ONLY
        val bill = CalibrationChoice.ADD_BILL
        assertEquals(listOf(interest, only, bill), CalibrationRules.choices(341L, isInterestBearing = true))
        assertEquals(listOf(only, interest, bill), CalibrationRules.choices(341L, isInterestBearing = false))
        assertEquals(listOf(only, bill), CalibrationRules.choices(-3_650L, isInterestBearing = true))
        assertEquals(emptyList<CalibrationChoice>(), CalibrationRules.choices(0L, isInterestBearing = true))
    }

    @Test
    fun `校准当天的开关默认关闭，时间可信的账单如实显示`() {
        val day = SameDayCalibration(checkpoints = listOf(1_000L))
        assertTrue(day.isVisible)
        assertFalse(SameDayCalibration().isVisible)

        // 新账单：时刻只是记账时刻，默认算在校准之后
        assertFalse(day.isBefore(billTime = 500L, isTimeKnown = false))
        assertEquals(1_001L, day.resolve(500L, isTimeKnown = false))
        assertEquals(2_000L, day.resolve(2_000L, isTimeKnown = false))

        // 打开后置于校准之前
        val before = day.copy(choice = true)
        assertTrue(before.isBefore(2_000L, isTimeKnown = false))
        assertEquals(999L, before.resolve(2_000L, isTimeKnown = false))

        // 已保存的账单或支付通知：按真实时间显示，不拨动就不改时间
        assertTrue(day.isBefore(1_000L, isTimeKnown = true))
        assertEquals(1_000L, day.resolve(1_000L, isTimeKnown = true))
        assertFalse(day.isBefore(1_500L, isTimeKnown = true))
        assertEquals(1_001L, day.copy(choice = false).resolve(500L, isTimeKnown = true))
    }

    @Test
    fun `没有涉及已校准账户时账单时间不变`() {
        assertEquals(500L, SameDayCalibration().resolve(500L, isTimeKnown = false))
        assertEquals(500L, SameDayCalibration(choice = true).resolve(500L, isTimeKnown = false))
    }
}
