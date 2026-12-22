package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.ui.geometry.Rect

/**
 * “面”风格统计页的分块（纯计算）：每块面积与金额成正比，最多六块。
 * 左列放第 1、3 大，右列上面放第 2 大，其余在右下角并排。
 */
internal object PlaneTreemap {

    /** [amounts] 按显示顺序（从大到小，最后可能是“其他”）；块与块之间留 [gap]。 */
    fun layout(amounts: List<Long>, width: Float, height: Float, gap: Float): List<Rect> {
        if (amounts.isEmpty()) return emptyList()
        if (amounts.size == 1) return listOf(Rect(0f, 0f, width, height))
        val left = listOfNotNull(0, 2.takeIf { it < amounts.size })
        val right = amounts.indices - left.toSet()
        val result = arrayOfNulls<Rect>(amounts.size)
        fun sum(indices: List<Int>) = indices.sumOf { amounts[it].coerceAtLeast(0L) }.toDouble()
        val total = sum(amounts.indices.toList()).coerceAtLeast(1.0)

        val leftWidth = ((width - gap) * (sum(left) / total)).toFloat()
        split(left, amounts, height, gap).forEach { (index, start, end) -> result[index] = Rect(0f, start, leftWidth, end) }

        val rightStart = leftWidth + gap
        val bottom = right.drop(1)
        if (bottom.isEmpty()) {
            result[right[0]] = Rect(rightStart, 0f, width, height)
        } else {
            val topHeight = ((height - gap) * (sum(right.take(1)) / sum(right).coerceAtLeast(1.0))).toFloat()
            result[right[0]] = Rect(rightStart, 0f, width, topHeight)
            split(bottom, amounts, width - rightStart, gap).forEach { (index, start, end) ->
                result[index] = Rect(rightStart + start, topHeight + gap, rightStart + end, height)
            }
        }
        return result.map { it!! }
    }

    /** 把长度 [length] 按金额比例分给 [indices]，返回（序号，起点，终点）。 */
    private fun split(indices: List<Int>, amounts: List<Long>, length: Float, gap: Float): List<Triple<Int, Float, Float>> {
        val usable = (length - gap * (indices.size - 1)).coerceAtLeast(0f)
        val total = indices.sumOf { amounts[it].coerceAtLeast(0L) }.toDouble().coerceAtLeast(1.0)
        var start = 0f
        return indices.mapIndexed { position, index ->
            val end = if (position == indices.lastIndex) length else start + (usable * (amounts[index] / total)).toFloat()
            Triple(index, start, end).also { start = end + gap }
        }
    }
}
