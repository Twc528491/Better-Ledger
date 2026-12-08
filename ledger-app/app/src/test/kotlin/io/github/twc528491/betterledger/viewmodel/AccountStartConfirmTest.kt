package io.github.twc528491.betterledger.viewmodel

import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AccountStartConfirmTest {

    private fun at(day: Int, hour: Int): Long =
        LocalDateTime.of(2026, 12, day, hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun account(id: String, start: Long) =
        Account(id, id, AccountType.CASH, "CNY", 0L, start, start, start, isArchived = false)

    @Test
    fun onlyAccountsStartingOnALaterDayNeedConfirmation() {
        val sameDay = account("sameDay", at(day = 9, hour = 15))
        val nextDay = account("nextDay", at(day = 10, hour = 0))
        val bill = at(day = 9, hour = 8)

        assertEquals(emptyList<Account>(), AddTransactionViewModel.startingOnLaterDay(listOf(sameDay), bill))
        assertEquals(listOf(nextDay), AddTransactionViewModel.startingOnLaterDay(listOf(sameDay, nextDay), bill))
    }
}
