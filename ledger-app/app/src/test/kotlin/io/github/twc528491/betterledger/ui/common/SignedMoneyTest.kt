package io.github.twc528491.betterledger.ui.common

import io.github.twc528491.betterledger.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class SignedMoneyTest {

    @Test
    fun totalsHaveNoPlusSign() {
        assertEquals("¥2,646.50", signedMoney(264_650, "CNY"))
        assertEquals("¥0.00", signedMoney(0, "CNY"))
    }

    @Test
    fun negativeBalancesUseTheMinusSign() = assertEquals("\u2212¥1,980.00", signedMoney(-198_000, "CNY"))

    @Test
    fun plusIsOnlyAddedWhenAskedFor() {
        assertEquals("+¥3,000.00", signedMoney(300_000, "CNY", explicitPlus = true))
        assertEquals("+8,200.00", transactionAmountText(TransactionType.INCOME, 820_000))
        assertEquals("¥0.00", signedMoney(0, "CNY", explicitPlus = true))
    }
}
