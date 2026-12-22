package io.github.twc528491.betterledger.domain.calc

/** 每日支出热力图的分档（纯函数）：共五档，最高一档的界线按当月数据取整。 */
class HeatLevels private constructor(
    /** 达到这个金额即为最深一档；当月没有支出时为 0。 */
    val top: Long,
) {
    /** 0（没有或很少）到 [LAST]（最多）。界线依次为 [top] 的 1/8、1/4、1/2 和 1。 */
    fun levelOf(expense: Long): Int = when {
        top <= 0L || expense <= 0L -> 0
        expense >= top -> LAST
        expense * 2 >= top -> 3
        expense * 4 >= top -> 2
        expense * 8 >= top -> 1
        else -> 0
    }

    companion object {
        const val LAST = 4

        /** [days] 为当月每天的支出。约五分之一有支出的日子落在最深一档，偶尔一笔大额不会让其他日子都变成最浅。 */
        fun of(days: List<Long>): HeatLevels {
            val spent = days.filter { it > 0L }.sortedDescending()
            if (spent.isEmpty()) return HeatLevels(0L)
            return HeatLevels(floorToTwoDigits(spent[(spent.size / 5).coerceAtLeast(1) - 1]))
        }

        private fun floorToTwoDigits(value: Long): Long {
            var unit = 1L
            while (value / unit >= 100L) unit *= 10L
            return value / unit * unit
        }
    }
}
