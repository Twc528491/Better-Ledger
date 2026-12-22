package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Ledger

/** 校准出的差额算什么。 */
enum class CalibrationChoice { INTEREST, BALANCE_ONLY, ADD_BILL }

/** 余额校准的纯规则（可 JVM 测试）。 */
object CalibrationRules {

    /** 可选项，默认项在前：生息账户多出来的钱默认是利息，其余情况默认只校准余额；没有差额时无需选择。 */
    fun choices(difference: Long, isInterestBearing: Boolean): List<CalibrationChoice> = when {
        difference == 0L -> emptyList()
        difference < 0 -> listOf(CalibrationChoice.BALANCE_ONLY, CalibrationChoice.ADD_BILL)
        isInterestBearing ->
            listOf(CalibrationChoice.INTEREST, CalibrationChoice.BALANCE_ONLY, CalibrationChoice.ADD_BILL)
        else -> listOf(CalibrationChoice.BALANCE_ONLY, CalibrationChoice.INTEREST, CalibrationChoice.ADD_BILL)
    }

    /**
     * 保存账单时使用的时间：校准当天的账单在校准之前还是之后，仅凭日期分不出来。
     * [checkpoints] 为账单涉及的各账户在账单当天最近的校准时刻。
     *
     * [isTimeKnown] 为真实时间（付款通知带来的、已保存且没改过日期与账户的账单）时原样保留，按时间如实判断先后；
     * 时刻相等算校准之前。手动新记的账单没有时分，一律算在当天全部校准之后，会改变余额。
     */
    fun billTime(time: Long, checkpoints: List<Long>, isTimeKnown: Boolean): Long =
        if (isTimeKnown || checkpoints.isEmpty()) time else maxOf(time, checkpoints.max() + 1)

    /**
     * 从账户页记利息或补记账单时，账单落在哪个账本：优先当前账本，币种不符时取第一个同币种的
     * 未归档账本；都没有时返回 null，此时只能“只校准余额”。
     */
    fun entryLedger(currency: String, currentLedgerId: String?, ledgers: List<Ledger>): Ledger? {
        val usable = ledgers.filter { !it.isArchived && it.baseCurrency == currency }
        return usable.firstOrNull { it.id == currentLedgerId } ?: usable.firstOrNull()
    }
}
