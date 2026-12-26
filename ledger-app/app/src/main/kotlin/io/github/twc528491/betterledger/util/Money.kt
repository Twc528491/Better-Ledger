package io.github.twc528491.betterledger.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * 金额工具。金额一律以最小货币单位整数（Long）存储与计算，仅展示时转小数。
 */
object Money {

    /** 最小货币单位 → 带千分位的小数文本，如 2536 → "25.36"。 */
    fun formatMinor(minor: Long): String {
        val v = BigDecimal.valueOf(minor, 2)
        return String.format(Locale.CHINA, "%,.2f", v)
    }

    /** 带符号金额文本，如 -2536 → "-25.36"，正数可选显式 "+"。
     *  使用 BigDecimal 取绝对值，规避 Long.MIN_VALUE 的 abs 溢出。 */
    fun formatSignedMinor(minor: Long, explicitPlus: Boolean = false): String {
        val text = String.format(Locale.CHINA, "%,.2f", BigDecimal.valueOf(minor, 2).abs())
        return when {
            minor > 0 && explicitPlus -> "+$text"
            minor > 0 -> text
            minor < 0 -> "-$text"
            else -> text
        }
    }

    /** 常见币种展示符号；未知币种保留代码，避免误导为人民币。 */
    fun symbolFor(currency: String): String = when (currency.trim().uppercase(Locale.ROOT)) {
        "CNY" -> "¥"
        "USD" -> "$"
        "HKD" -> "HK$"
        "JPY" -> "¥"
        "EUR" -> "€"
        else -> currency.trim().uppercase(Locale.ROOT).let { if (it.isEmpty()) "" else "$it " }
    }

    /** 带币种符号的金额，负号在最前："−¥1,980.00"。 */
    fun formatWithCurrency(minor: Long, currency: String): String =
        (if (minor < 0) "\u2212" else "") + symbolFor(currency) + formatSignedMinor(minor).removePrefix("-")

    /**
     * 用户输入的十进制金额文本 → 最小货币单位整数。
     * 最多两位小数，四舍五入到分；非法输入返回 null。
     *
     * @param allowNegative 允许负号（账户初始余额可为负，表示负债）；
     *                      交易金额始终为正，不传该参数。
     */
    fun parseToMinor(text: String, allowNegative: Boolean = false): Long? {
        val t = text.trim().replace(",", "")
        if (t.isEmpty()) return null
        val sign = if (allowNegative) "-?" else ""
        if (!t.matches(Regex("""$sign\d+(\.\d{1,2})?"""))) return null
        return try {
            BigDecimal(t).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
        } catch (e: ArithmeticException) {
            null
        }
    }
}
