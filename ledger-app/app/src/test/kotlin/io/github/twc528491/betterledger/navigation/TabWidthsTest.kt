package io.github.twc528491.betterledger.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class TabWidthsTest {

    @Test
    fun totalWidthIsConstantAndTheSelectedTabMatchesTheHighlight() {
        for (step in 0..30) {
            val position = step / 10f
            assertEquals(47f, tabWidths(position, 10f).sum(), 0.001f)
        }
        // 停在某一页时，选中底色正好盖住那个标签。
        for (page in 0..3) {
            val widths = tabWidths(page.toFloat(), 10f)
            assertEquals(page * 10f, widths.take(page).sum(), 0.001f)
            assertEquals(17f, widths[page], 0.001f)
        }
    }

    @Test
    fun halfwayBothNeighboursAreHalfSelected() {
        assertEquals(listOf(0f, 0.5f, 0.5f, 0f), (0..3).map { tabSelection(it, 1.5f) })
    }
}
