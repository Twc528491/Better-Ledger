package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Ledger

/** 余额校准的纯规则（可 JVM 测试）。 */
object CalibrationRules {

    /**
     * 校准当天的账单在校准之前还是之后，仅凭日期分不出来。以下函数处理
     * “这笔在校准之前已经发生”开关：[checkpoints] 为账单涉及的各账户在账单当天最近的校准时刻，
     * 为空时开关不出现。转账两端都在当天校准过时，以较早的一个为准，使两端都算作校准之前。
     */
    fun isBeforeCheckpoint(billTime: Long, checkpoints: List<Long>): Boolean =
        checkpoints.isNotEmpty() && billTime <= checkpoints.min()

    /**
     * 按开关得出账单时间。
     * @param before null 表示用户没有动过开关，保持原时间；true 置于校准时刻之前；false 置于之后。
     */
    fun resolveBillTime(billTime: Long, checkpoints: List<Long>, before: Boolean?): Long = when {
        checkpoints.isEmpty() || before == null -> billTime
        before -> minOf(billTime, checkpoints.min() - 1)
        else -> maxOf(billTime, checkpoints.max() + 1)
    }

    /**
     * 从账户页记利息或补记账单时，账单落在哪个账本：优先当前账本，币种不符时取第一个同币种的
     * 未归档账本；都没有时返回 null，此时只能“只校准余额”。
     */
    fun entryLedger(currency: String, currentLedgerId: String?, ledgers: List<Ledger>): Ledger? {
        val usable = ledgers.filter { !it.isArchived && it.baseCurrency == currency }
        return usable.firstOrNull { it.id == currentLedgerId } ?: usable.firstOrNull()
    }
}
