package io.github.twc528491.betterledger.ui.common.charts

import io.github.twc528491.betterledger.ui.common.MINUS
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** 图表 y 轴的刻度与刻度文字（纯计算，金额为最小货币单位）。 */
object AxisScale {

    /** 步长取 1、2、2.5、3、4、5 × 10^k：格数合适，刻度也好读。 */
    private val FACTORS = longArrayOf(10, 20, 25, 30, 40, 50, 100)

    /** 从 0 开始，最多 [maxSteps] 格盖住 [max]；没有数据时只有 0。 */
    fun fromZero(max: Long, maxSteps: Int = 3): List<Long> {
        if (max <= 0L) return listOf(0L)
        val step = steps().first { it * maxSteps >= max }
        return (0..(max + step - 1) / step).map { it * step }
    }

    /** 盖住 [min]..[max] 的四到五档刻度，不强制包含 0；变化很小时步长随之变小。 */
    fun covering(min: Long, max: Long): List<Long> {
        // 完全没有变化时在上下留一点余量，曲线落在中间。
        val pad = if (min == max) (kotlin.math.abs(min) / 50).coerceAtLeast(100L) else 0L
        val low = if (min >= 0L) (min - pad).coerceAtLeast(0L) else min - pad
        val high = max + pad
        val step = steps().first { s -> ceilDiv(high, s) - Math.floorDiv(low, s) <= 4 }
        var first = Math.floorDiv(low, step)
        var last = ceilDiv(high, step)
        while (last - first < 3) {
            // 往离数据更近的一侧加一档；数据没有负值时不扩到负数。
            val above = last * step - high
            val below = low - first * step
            if (below > above || first <= 0L && low >= 0L) last++ else first--
        }
        return (first..last).map { it * step }
    }

    private fun ceilDiv(a: Long, b: Long): Long = -Math.floorDiv(-a, b)

    private fun steps(): Sequence<Long> = generateSequence(10L) { it * 10 }.take(16)
        .flatMap { magnitude -> FACTORS.dropLast(1).asSequence().map { it * magnitude / 10 } }

    /**
     * 一组刻度共用一个单位：中文 千 / 万 / 亿，英文 K / M / B；小数位取能准确写出每一档的最少位数。
     * 不足一万、又不都是整千时写原数，如 0 / 500 / 1000。
     */
    fun labels(ticks: List<Long>, locale: Locale): List<String> {
        val chinese = locale.language == Locale.CHINESE.language
        val largest = ticks.maxOfOrNull { kotlin.math.abs(it) } ?: 0L
        val wholeThousands = ticks.all { it % 100_000L == 0L }
        val (divisor, unit) = when {
            chinese && largest >= 10_000_000_000L -> 10_000_000_000L to "亿"
            chinese && largest >= 1_000_000L -> 1_000_000L to "万"
            chinese && largest >= 100_000L && wholeThousands -> 100_000L to "千"
            !chinese && largest >= 100_000_000_000L -> 100_000_000_000L to "B"
            !chinese && largest >= 100_000_000L -> 100_000_000L to "M"
            !chinese && (largest >= 1_000_000L || largest >= 100_000L && wholeThousands) -> 100_000L to "K"
            else -> 100L to ""
        }
        val values = ticks.map { BigDecimal(it).divide(BigDecimal(divisor)) }
        val scale = values.maxOfOrNull { it.stripTrailingZeros().scale().coerceAtLeast(0) } ?: 0
        return values.map { value ->
            if (value.signum() == 0) "0"
            else (if (value.signum() < 0) MINUS else "") + value.abs().setScale(scale, RoundingMode.HALF_UP).toPlainString() + unit
        }
    }
}
