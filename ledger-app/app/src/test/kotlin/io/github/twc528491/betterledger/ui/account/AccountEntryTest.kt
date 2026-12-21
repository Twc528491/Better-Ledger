package io.github.twc528491.betterledger.ui.account

import io.github.twc528491.betterledger.domain.model.BalanceCheckpoint
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountEntryTest {

    private fun bill(id: String, time: Long) = Transaction(
        id = id, ledgerId = "l", type = TransactionType.EXPENSE, amount = 100L, currency = "CNY", accountId = "a",
        targetAccountId = null, categoryId = "c", merchantId = null, note = null, transactionTime = time,
        createdAt = time, updatedAt = time, isDeleted = false,
    )

    @Test
    fun `校准与账单按时间倒序排在一起，同一时刻的账单在校准下面`() {
        val entries = AccountEntry.merge(
            bills = listOf(bill("later", 300L), bill("same", 200L), bill("interest", 199L), bill("old", 50L)),
            checkpoints = listOf(BalanceCheckpoint("second", "a", 1_000L, 200L, 0L), BalanceCheckpoint("first", "a", 900L, 100L, -5L)),
        )
        assertEquals(
            listOf("later", "checkpoint_second", "same", "interest", "checkpoint_first", "old"),
            entries.map { it.key },
        )
    }
}
