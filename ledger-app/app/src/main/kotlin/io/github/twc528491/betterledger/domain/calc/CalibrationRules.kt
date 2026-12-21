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

/**
 * “这笔在校准之前已经发生”开关：账单日期就是校准当天、且涉及已校准的账户时出现。
 * [checkpoints] 含义见 [CalibrationRules.isBeforeCheckpoint]，[choice] 为用户拨动后的取值。
 */
data class SameDayCalibration(
    val checkpoints: List<Long> = emptyList(),
    val choice: Boolean? = null,
) {
    val isVisible: Boolean get() = checkpoints.isNotEmpty()

    /**
     * 开关当前是否打开。
     * @param isTimeKnown 账单时间是真实的（已保存的账单、来自支付通知的付款），此时按时间如实显示；
     * 记账页没有时分输入，新账单的时刻不可信，默认按校准之后处理。
     */
    fun isBefore(billTime: Long, isTimeKnown: Boolean): Boolean =
        choice ?: (isTimeKnown && CalibrationRules.isBeforeCheckpoint(billTime, checkpoints))

    /** 保存时使用的账单时间；时间可信且没有拨动过开关时原样保留。 */
    fun resolve(billTime: Long, isTimeKnown: Boolean): Long =
        CalibrationRules.resolveBillTime(billTime, checkpoints, choice ?: if (isTimeKnown) null else false)
}
