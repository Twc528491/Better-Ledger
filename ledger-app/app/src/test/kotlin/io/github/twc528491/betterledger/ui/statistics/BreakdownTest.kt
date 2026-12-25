package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry.touches
import io.github.twc528491.betterledger.viewmodel.CategoryGroupStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakdownTest {
    private fun group(name: String, amount: Long, budget: Long? = null) = CategoryGroupStat(
        Category("id-$name", "l", name, CategoryType.EXPENSE, null, 0, false), amount, 1, emptyList(), budget,
    )

    private fun build(vararg amounts: Pair<String, Long>, uncategorized: Long = 0L) =
        BreakdownSlice.build(amounts.map { group(it.first, it.second) }, uncategorized, if (uncategorized > 0) 1 else 0, "其他")

    @Test
    fun `前五个加其他，合计等于总额`() {
        val slices = build("a" to 70, "b" to 60, "c" to 50, "d" to 40, "e" to 30, "f" to 20, "g" to 10, uncategorized = 5)
        assertEquals(listOf(70L, 60L, 50L, 40L, 30L, 35L), slices.map { it.amount })
        assertEquals(285L, slices.sumOf { it.amount })
        assertEquals(listOf("f", "g"), slices.last().merged.map { it.category.name })
        assertEquals(3, slices.last().count)
    }

    @Test
    fun `自己的其他分类并入最后一段，不会出现两个其他`() {
        val slices = build("其他" to 100, "a" to 70, "b" to 5)
        assertEquals(listOf("id-a", "id-b", BreakdownSlice.OTHER), slices.map { it.key })
        assertEquals("其他", slices.last().group?.category?.name)
        assertNull(build("其他" to 100, "a" to 70, uncategorized = 1).last().group)
    }

    @Test
    fun `没有剩余时不出现其他`() = assertEquals(2, build("a" to 3, "b" to 2).size)

    @Test
    fun `预算用到八成才提示`() {
        assertFalse(group("a", 799, 1_000).showsBudget)
        assertTrue(group("a", 800, 1_000).showsBudget)
        assertFalse(group("a", 800).showsBudget)
    }

    private val size = Size(342f, 258f)

    @Test
    fun `最大两段的分界在正下方，各段连成一圈`() {
        val arcs = RingLayout(listOf(9_685, 6_540, 4_200, 2_360, 1_980, 1_700), size, 1f).arcs
        assertEquals(90f, arcs[0].start + arcs[0].sweep, 0.01f)
        assertEquals(90f, arcs[1].start, 0.01f)
        assertEquals(360f, arcs.map { it.sweep }.sum(), 0.01f)
    }

    @Test
    fun `标注不重叠也不出界，让位的是较小的一段`() {
        val label = Size(54f, 14f)
        for (values in listOf(listOf(37L, 25, 16, 9, 7, 6), listOf(90L, 3, 3, 2, 2), listOf(20L, 20, 20, 20, 20), listOf(96L, 1, 1, 1, 1), listOf(5L))) {
            val layout = RingLayout(values, size, 1f)
            val rects = layout.labelPositions(values.map { label }).map { at -> at?.let { Rect(it, label) } }
            assertNotNull(rects[0])
            val shown = rects.filterNotNull()
            shown.forEachIndexed { i, a -> shown.drop(i + 1).forEach { b -> assertFalse("$values", a.touches(b)) } }
            shown.forEach { assertTrue("$values", it.left >= 0 && it.top >= 0 && it.right <= size.width && it.bottom <= size.height) }
        }
    }

    @Test
    fun `挨得太近的标注往下让，六段都显示`() {
        val label = Size(54f, 14f)
        val layout = RingLayout(listOf(51, 17, 13, 8, 6, 5), size, 1f)
        val at = layout.labelPositions(List(6) { label })
        assertTrue("$at", at.all { it != null })
        at.filterNotNull().groupBy { it.x + label.width / 2 > layout.center.x }.values.forEach { side ->
            side.map { it.y }.sorted().zipWithNext { a, b -> assertTrue("$side", b - a >= 15f - 0.01f) }
        }
    }

    @Test
    fun `随机金额时标注不重叠也不出界，也不压到圆环`() {
        val random = java.util.Random(7)
        repeat(3_000) {
            val values = List(2 + random.nextInt(5)) { 1L + random.nextInt(100) }.sortedDescending()
            val labels = values.map { Size(40f + random.nextInt(50), 14f + random.nextInt(4)) }
            val layout = RingLayout(values, size, 1f)
            val rects = layout.labelPositions(labels).mapIndexedNotNull { i, at -> at?.let { Rect(it, labels[i]) } }
            rects.forEachIndexed { i, a ->
                rects.drop(i + 1).forEach { b -> assertFalse("$values", a.touches(b)) }
                assertTrue("$values", a.left >= 0 && a.top >= 0 && a.right <= size.width && a.bottom <= size.height)
                val dx = maxOf(a.left - layout.center.x, 0f, layout.center.x - a.right)
                val dy = maxOf(a.top - layout.center.y, 0f, layout.center.y - a.bottom)
                assertTrue("$values", Math.hypot(dx.toDouble(), dy.toDouble()) >= layout.radius + layout.stroke / 2f - 0.01f)
            }
        }
    }

    @Test
    fun `点按落在对应的一段`() {
        val layout = RingLayout(listOf(50, 30, 20), size, 1f)
        layout.arcs.forEachIndexed { i, arc ->
            val angle = Math.toRadians(arc.middle.toDouble())
            val at = layout.center + Offset(Math.cos(angle).toFloat(), Math.sin(angle).toFloat()) * layout.radius
            assertEquals(i, layout.indexAt(at))
        }
        assertNull(layout.indexAt(layout.center))
        assertNull(layout.indexAt(Offset(1f, 1f)))
    }

    @Test
    fun `整数百分比合计为一百`() {
        assertEquals(100, RingLayout.percentages(listOf(1, 1, 1)).sum())
        assertEquals(listOf(37, 25, 16, 9, 7, 6), RingLayout.percentages(listOf(96_850, 65_400, 42_000, 23_600, 19_800, 17_000)))
    }
}
