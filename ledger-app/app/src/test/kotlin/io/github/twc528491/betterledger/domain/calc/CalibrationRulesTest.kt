package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Ledger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalibrationRulesTest {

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
    fun `校准当天手动新记的账单算在全部校准之后`() {
        assertEquals(1_001L, CalibrationRules.billTime(500L, listOf(1_000L), isTimeKnown = false))
        // 时刻相等算校准之前，所以必须严格更晚
        assertEquals(1_001L, CalibrationRules.billTime(1_000L, listOf(1_000L), isTimeKnown = false))
        assertEquals(2_000L, CalibrationRules.billTime(2_000L, listOf(1_000L), isTimeKnown = false))
        // 转账两端都在当天校准过：晚于较晚的一个
        assertEquals(1_001L, CalibrationRules.billTime(600L, listOf(1_000L, 500L), isTimeKnown = false))
    }

    @Test
    fun `真实时间原样保留，先后如实判断`() {
        listOf(500L, 1_000L, 1_500L).forEach {
            assertEquals(it, CalibrationRules.billTime(it, listOf(1_000L), isTimeKnown = true))
        }
    }

    @Test
    fun `没有当天校准时账单时间不变`() {
        assertEquals(500L, CalibrationRules.billTime(500L, emptyList(), isTimeKnown = false))
        assertEquals(500L, CalibrationRules.billTime(500L, emptyList(), isTimeKnown = true))
    }
}
