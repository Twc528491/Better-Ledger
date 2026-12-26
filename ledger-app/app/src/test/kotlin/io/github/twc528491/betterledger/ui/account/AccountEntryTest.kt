package io.github.twc528491.betterledger.ui.account

import io.github.twc528491.betterledger.domain.model.BalanceCheckpoint
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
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

    @Test
    fun `按天分组，合计只计支出`() {
        val day = LocalDate.of(2026, 12, 20)
        fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val income = bill("income", at(day, 9)).copy(type = TransactionType.INCOME, amount = 900L)
        val transfer = bill("transfer", at(day, 10)).copy(type = TransactionType.TRANSFER, amount = 500L, targetAccountId = "b")
        val days = AccountEntry.byDay(
            AccountEntry.merge(
                bills = listOf(bill("b", at(day, 12)), transfer, income, bill("a", at(day.minusDays(1), 23))),
                checkpoints = listOf(BalanceCheckpoint("c", "a", 1_000L, at(day, 11), 300L)),
            ),
        )
        assertEquals(listOf(day, day.minusDays(1)), days.map { it.date })
        assertEquals(listOf("b", "checkpoint_c", "transfer", "income"), days[0].entries.map { it.key })
        assertEquals(listOf(100L, 100L), days.map { it.expense })
    }

    @Test
    fun `新建账户今天从现在算起，别的日期从那天零点算起`() {
        val now = ZonedDateTime.of(2026, 12, 20, 15, 30, 0, 0, ZoneId.of("Asia/Shanghai"))
        assertEquals(now.toInstant().toEpochMilli(), newAccountStart(null, now))
        assertEquals(now.toInstant().toEpochMilli(), newAccountStart(LocalDate.of(2026, 12, 20), now))
        assertEquals(
            ZonedDateTime.of(2026, 5, 1, 0, 0, 0, 0, now.zone).toInstant().toEpochMilli(),
            newAccountStart(LocalDate.of(2026, 5, 1), now),
        )
    }
}
