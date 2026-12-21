package io.github.twc528491.betterledger.domain.calc

import java.math.BigDecimal
import java.math.RoundingMode

/** 生息账户两次校准之间的未入账收益估算：只用于显示，不进余额、净资产、统计和预算。 */
object InterestEstimate {

    /** 年化利率以万分之一为单位：0.01%–100%。 */
    val RATE_BPS_RANGE = 1..10_000

    private val DENOMINATOR = BigDecimal(10_000L * 365L)

    /** 账面余额 × 年化 ÷ 365 × 天数，四舍五入到分；不足一分、余额非正或当天刚校准时返回 null。 */
    fun accrued(balance: Long, annualRateBps: Int?, days: Long): Long? {
        if (annualRateBps == null || annualRateBps !in RATE_BPS_RANGE || balance <= 0 || days <= 0) return null
        return BigDecimal(balance)
            .multiply(BigDecimal(annualRateBps))
            .multiply(BigDecimal(days))
            .divide(DENOMINATOR, 0, RoundingMode.HALF_UP)
            .toLong()
            .takeIf { it > 0 }
    }

    /** 百分数文本（最多两位小数，如 "1.85"）→ 万分之一；非法或超出范围返回 null。 */
    fun parsePercent(text: String): Int? {
        val t = text.trim().removeSuffix("%").trim()
        if (!t.matches(Regex("""\d{1,3}(\.\d{1,2})?"""))) return null
        return BigDecimal(t).movePointRight(2).intValueExact().takeIf { it in RATE_BPS_RANGE }
    }

    /** 185 → "1.85"，200 → "2"。 */
    fun formatPercent(annualRateBps: Int): String =
        BigDecimal.valueOf(annualRateBps.toLong(), 2).stripTrailingZeros().toPlainString()
}
