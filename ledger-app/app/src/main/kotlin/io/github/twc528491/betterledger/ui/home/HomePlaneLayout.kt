package io.github.twc528491.betterledger.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/**
 * “面”风格首页的布局（纯计算，像素坐标）：大块主题色的下边缘就是本月累计支出。
 * 今天之后连一条直线到月底的预算；没有预算、或已经超出时保持水平。
 */
internal class HomePlaneLayout(val data: HomeChartData, val size: Size, private val dp: Float) {
    private val days = data.comparison.days.size
    private val topY = TOP_DP * dp
    private val baseY = size.height - BOTTOM_DP * dp
    private val total = data.comparison.total
    private val scaleMax = maxOf(data.budget ?: 0L, total).coerceAtLeast(1L)

    fun xOf(day: Int): Float = size.width * day / (days + 1)

    fun yOf(amount: Long): Float = baseY - (amount.toDouble() / scaleMax).toFloat() * (baseY - topY)

    fun dayAt(x: Float): Int = Math.round(x * (days + 1) / size.width).coerceIn(1, data.restDay.coerceAtLeast(1))

    val current: List<Offset> = (0..data.restDay).map { Offset(xOf(it), yOf(data.comparison.cumulativeAt(it))) }

    /** 今天之后走向预算；没有预算或已经超出时为 false。 */
    val towardsBudget: Boolean = data.budget != null && data.budget > total

    val end: Offset = Offset(size.width, if (towardsBudget) yOf(data.budget!!) else yOf(total))

    /** 从 [left] 到右边缘，色块下边缘最低的位置。 */
    fun lowestEdgeFrom(left: Float): Float {
        val points = current + end
        val inside = points.filter { it.x >= left }.maxOf { it.y }
        val crossing = points.zipWithNext().firstOrNull { (a, b) -> a.x < left && b.x >= left }
            ?.let { (a, b) -> a.y + (b.y - a.y) * (left - a.x) / (b.x - a.x) }
        return maxOf(inside, crossing ?: 0f)
    }

    /** 右下角的空白放得下这么大的文字（四周留 10dp，也不碰到今天的圆点）。 */
    fun fitsBelow(text: Size, rightMargin: Float): Boolean {
        val top = baseY - text.height
        val left = size.width - rightMargin - text.width
        val dot = current.last()
        val clearOfDot = dot.x + 18f * dp < left || dot.y + 18f * dp < top
        return clearOfDot && lowestEdgeFrom(left - 10f * dp) + 10f * dp <= top
    }

    /** 文字顶边：贴着图的下沿。 */
    fun textTop(textHeight: Float): Float = baseY - textHeight

    companion object {
        const val HEIGHT_DP = 270f
        private const val TOP_DP = 62f
        private const val BOTTOM_DP = 18f
    }
}
