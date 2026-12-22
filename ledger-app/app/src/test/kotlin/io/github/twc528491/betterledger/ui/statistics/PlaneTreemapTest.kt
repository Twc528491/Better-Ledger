package io.github.twc528491.betterledger.ui.statistics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaneTreemapTest {
    private fun layout(vararg amounts: Long, gap: Float = 0f) = PlaneTreemap.layout(amounts.toList(), 390f, 330f, gap)

    @Test
    fun areasAreProportionalToAmounts() {
        listOf(
            longArrayOf(5), longArrayOf(5, 3), longArrayOf(9, 5, 2), longArrayOf(9, 5, 2, 1),
            longArrayOf(96_850, 65_400, 42_000, 23_600, 19_800, 17_000), longArrayOf(1_000_000, 3, 2, 1, 1, 40),
        ).forEach { amounts ->
            val rects = layout(*amounts)
            assertEquals(amounts.size, rects.size)
            rects.zip(amounts.toList()).forEach { (rect, amount) ->
                assertEquals(390f * 330f * amount / amounts.sum(), rect.width * rect.height, 1.5f)
            }
        }
    }

    @Test
    fun tilesStayInsideAndNeverOverlap() {
        for (count in 1..6) {
            val rects = layout(*LongArray(count) { (100L - it * 15) }, gap = 2f)
            rects.forEach { assertTrue(it.left >= 0f && it.top >= 0f && it.right <= 390.01f && it.bottom <= 330.01f) }
            for (i in rects.indices) for (j in i + 1 until rects.size) {
                val overlap = rects[i].intersect(rects[j])
                assertTrue("$i and $j", overlap.width <= 0f || overlap.height <= 0f)
            }
        }
    }

    @Test
    fun matchesTheDesignForItsSampleData() {
        val (food, shopping, housing) = layout(96_850, 65_400, 42_000, 23_600, 19_800, 17_000, gap = 2f)
        assertEquals(203f, food.width, 2f)
        assertEquals(228f, food.height, 2f)
        assertEquals(170f, shopping.height, 2f)
        assertEquals(98f, housing.height, 2f)
    }

    @Test
    fun emptyInputHasNoTiles() = assertTrue(layout().isEmpty())
}
