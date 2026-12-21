package io.github.twc528491.betterledger.ui.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceInputTest {

    private fun typed(text: String, from: BalanceInput = BalanceInput()) = from.typed(text)

    @Test
    fun `键入与粘贴的金额都归一为数字`() {
        assertEquals(1_002_341L, typed("10023.41").minor)
        assertEquals(1_002_341L, typed("¥10,023.41").minor)
        assertEquals("0.5", typed(".5").digits)
        assertEquals(50L, typed(".5").minor)
        assertEquals("12", typed("0012").digits)
        assertEquals("3.14", typed("3.1415").digits)
        assertEquals("1.23", typed("1.2.3").digits)
        assertEquals(1_200L, typed("12.").minor)
        assertEquals(0L, typed("0").minor)
    }

    @Test
    fun `未填写时没有金额`() {
        assertNull(BalanceInput().minor)
        assertNull(typed("abc").minor)
        assertTrue(typed("", BalanceInput(digits = "5")).isBlank)
        assertNull(BalanceInput.startingFrom(-500L).minor)
    }

    @Test
    fun `欠款账户默认负数，正负号可切换或直接键入`() {
        assertEquals(-50_000L, BalanceInput.startingFrom(-1L).typed("500").minor)
        assertEquals(50_000L, BalanceInput.startingFrom(-1L).toggledSign().typed("500").minor)
        assertEquals(-50_000L, typed("-500").minor)
        assertEquals(-50_000L, typed("−500").minor)
        // 改数字不会丢掉负号
        assertEquals(-60_000L, typed("600", from = BalanceInput(negative = true, digits = "500")).minor)
    }
}
