package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.calc.NetWorthHistory.AccountInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

class NetWorthHistoryTest {
    private val current = YearMonth.of(2026, 12)
    private fun account(id: String, start: String, currency: String = "CNY", archived: Boolean = false) =
        AccountInfo(id, currency, archived, YearMonth.parse(start))

    private val balances = NetWorthHistory.monthEnds(current).associateWith { month ->
        val n = month.monthValue.toLong()
        mapOf("a" to n * 100, "b" to 50L, "usd" to 9_999L, "old" to 7_777L)
    }

    private fun build(vararg accounts: AccountInfo) =
        NetWorthHistory.build(accounts.toList(), balances, "CNY", netWorth = 1_234L, current = current)

    @Test
    fun `只计未归档的本位币账户，最后一点等于当前净资产`() {
        val points = build(account("a", "2025-01"), account("usd", "2025-01", "USD"), account("old", "2025-01", archived = true))
        assertEquals((7..12).map { YearMonth.of(2026, it) }, points.map { it.month })
        assertEquals(listOf(700L, 800L, 900L, 1_000L, 1_100L, 1_234L), points.map { it.amount })
        assertEquals(listOf(600L, 700L, 800L, 900L, 1_000L, 1_100L), points.map { it.previous })
    }

    @Test
    fun `中途新增的账户往前补初始余额，不会突然多出一笔`() {
        val points = build(account("a", "2025-01"), account("b", "2026-12"))
        assertEquals(listOf(750L, 850L), points.take(2).map { it.amount })
    }

    @Test
    fun `从最早的账户所在月份开始`() {
        val points = build(account("a", "2026-10"), account("b", "2026-12"))
        assertEquals(listOf(10, 11, 12), points.map { it.month.monthValue })
        assertNull(points.first().previous)
        assertEquals(1, build(account("a", "2026-12")).size)
        assertEquals(0, build(account("usd", "2026-01", "USD")).size)
    }
}
