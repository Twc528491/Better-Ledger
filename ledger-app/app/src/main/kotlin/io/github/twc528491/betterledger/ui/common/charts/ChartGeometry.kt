package io.github.twc528491.betterledger.ui.common.charts

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import kotlin.math.sqrt

/** 图表几何的纯计算，不依赖绘制环境。 */
internal object ChartGeometry {

    /**
     * 单调三次插值的斜率（Fritsch–Carlson）：曲线经过每个点，且不会越过相邻两点的高低范围，
     * 因此累计曲线不会画出下降，末端也正好等于最后一个值。
     */
    fun slopes(points: List<Offset>): FloatArray {
        val n = points.size
        val result = FloatArray(n)
        if (n < 2) return result
        val secant = FloatArray(n - 1) { (points[it + 1].y - points[it].y) / (points[it + 1].x - points[it].x) }
        result[0] = secant[0]
        result[n - 1] = secant[n - 2]
        for (i in 1 until n - 1) {
            result[i] = if (secant[i - 1] * secant[i] <= 0f) 0f else (secant[i - 1] + secant[i]) / 2f
        }
        for (i in 0 until n - 1) {
            if (secant[i] == 0f) {
                result[i] = 0f
                result[i + 1] = 0f
            } else {
                val a = result[i] / secant[i]
                val b = result[i + 1] / secant[i]
                val h = a * a + b * b
                if (h > 9f) {
                    val t = 3f / sqrt(h)
                    result[i] = t * a * secant[i]
                    result[i + 1] = t * b * secant[i]
                }
            }
        }
        return result
    }

    fun smoothPath(points: List<Offset>): Path = Path().apply {
        if (points.isEmpty()) return@apply
        val slope = slopes(points)
        moveTo(points[0].x, points[0].y)
        for (i in 0 until points.size - 1) {
            val from = points[i]
            val to = points[i + 1]
            val third = (to.x - from.x) / 3f
            cubicTo(from.x + third, from.y + slope[i] * third, to.x - third, to.y - slope[i + 1] * third, to.x, to.y)
        }
    }

    /** 线段是否穿过矩形（含边界）。 */
    fun crosses(rect: Rect, a: Offset, b: Offset): Boolean {
        // Liang–Barsky 裁剪
        var enter = 0f
        var exit = 1f
        val dx = b.x - a.x
        val dy = b.y - a.y
        val p = floatArrayOf(-dx, dx, -dy, dy)
        val q = floatArrayOf(a.x - rect.left, rect.right - a.x, a.y - rect.top, rect.bottom - a.y)
        for (i in 0..3) {
            if (p[i] == 0f) {
                if (q[i] < 0f) return false
            } else {
                val t = q[i] / p[i]
                if (p[i] < 0f) enter = maxOf(enter, t) else exit = minOf(exit, t)
            }
        }
        return enter <= exit
    }

    fun touchesCircle(rect: Rect, center: Offset, radius: Float): Boolean {
        val dx = center.x - center.x.coerceIn(rect.left, rect.right)
        val dy = center.y - center.y.coerceIn(rect.top, rect.bottom)
        return dx * dx + dy * dy < radius * radius
    }

    fun Rect.touches(other: Rect): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom
}
