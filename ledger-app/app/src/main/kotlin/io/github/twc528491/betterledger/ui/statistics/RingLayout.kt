package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry.touches
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 分类圆环的布局（纯计算，像素坐标）：各段的角度与环外标注的位置。
 * 从最大的一段开始顺时针排列，并转到最大两段的分界在正下方。
 */
internal class RingLayout(values: List<Long>, val size: Size, private val dp: Float) {

    class Arc(val start: Float, val sweep: Float) {
        val middle: Float get() = start + sweep / 2f
    }

    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = 95f * dp
    val stroke = 15f * dp

    val arcs: List<Arc> = run {
        val total = values.sum().toDouble()
        if (total <= 0.0) return@run emptyList()
        var angle = if (values.size > 1) 90f - (values[0] / total * 360.0).toFloat() else -90f
        values.map { value -> Arc(angle, (value / total * 360.0).toFloat()).also { angle += it.sweep } }
    }

    /** 相邻两段之间留 3dp；只有一段时是完整的环，很窄的段至少画出一点。 */
    val gapDegrees: Float = if (arcs.size > 1) Math.toDegrees((3f * dp / radius).toDouble()).toFloat() else 0f

    /**
     * 标注贴着圆环外侧，放在各段中间的方向上；[labels] 为各段文字的尺寸。
     * 出界或与更大的一段重叠时，这一段返回 null（不标注，列表里仍有）。
     */
    fun labelPositions(labels: List<Size>): List<Offset?> {
        val placed = ArrayList<Rect>()
        val distance = radius + stroke / 2f + 10f * dp
        return arcs.mapIndexed { index, arc ->
            val label = labels[index]
            val radians = Math.toRadians(arc.middle.toDouble())
            val x = center.x + distance * cos(radians).toFloat()
            val y = center.y + distance * sin(radians).toFloat()
            // 正上、正下方向的标注再往外移，免得文字压到圆环。
            val push = sin(radians).toFloat() * label.height * 0.35f
            val rect = Rect(Offset(if (cos(radians) >= 0) x else x - label.width, y - label.height / 2f + push), label)
            val fits = rect.left >= 0f && rect.right <= size.width && rect.top >= 0f && rect.bottom <= size.height
            if (arc.sweep < MIN_LABEL_DEGREES || !fits || placed.any { it.touches(rect.inflate(2f * dp)) }) null
            else rect.also { placed += it }.topLeft
        }
    }

    /** 点按位置对应第几段；环心与环外返回 null。圆环较细，内外各放宽一些。 */
    fun indexAt(position: Offset): Int? {
        val offset = position - center
        val distance = hypot(offset.x, offset.y)
        if (distance < radius - 24f * dp || distance > radius + 24f * dp) return null
        val degrees = Math.toDegrees(atan2(offset.y.toDouble(), offset.x.toDouble())).toFloat()
        return arcs.indexOfFirst { arc -> ((degrees - arc.start) % 360f + 360f) % 360f < arc.sweep }.takeIf { it >= 0 }
    }

    companion object {
        /** 占比约 2% 以下不标注。 */
        const val MIN_LABEL_DEGREES = 7f

        /** 整数百分比，合计为 100（最大余数法）。 */
        fun percentages(values: List<Long>): List<Int> {
            val total = values.sum()
            if (total <= 0L) return values.map { 0 }
            val exact = values.map { it * 100.0 / total }
            val floors = exact.map { it.toInt() }.toIntArray()
            exact.indices.sortedByDescending { exact[it] - floors[it] }.take(100 - floors.sum()).forEach { floors[it]++ }
            return floors.toList()
        }
    }
}
