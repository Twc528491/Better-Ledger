package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.ui.graphics.Color
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.ui.theme.LedgerPalettes
import io.github.twc528491.betterledger.ui.theme.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayColorsTest {
    private val themes = listOf(DayColors.Light, DayColors.Dark)

    @Test
    fun fourKindsOfDays() = themes.forEach { colors ->
        // 什么都没有：最浅的橙色
        assertEquals(DayColors.Cell(colors.expense[0], null), colors.cell(0, 0, 0))
        // 只有支出：按档
        assertEquals(DayColors.Cell(colors.expense[3], null), colors.cell(500, 0, 3))
        // 只有收入：整格绿色
        assertEquals(DayColors.Cell(null, colors.income), colors.cell(0, 900, 0))
        // 都有：橙绿拼色，橙色至少第三档，已经更深的不变
        val mixed = colors.cell(100, 900, 0)
        assertEquals(colors.income, mixed.income)
        assertTrue(colors.expense.indexOf(mixed.expense) >= 2)
        assertEquals(colors.expense[4], colors.cell(9_000, 900, 4).expense)
        assertNull(colors.cell(500, 0, 1).income)
    }

    @Test
    fun dayNumbersAreReadableOnEveryCell() = themes.forEach { colors ->
        for (level in 0..4) for ((expense, income) in listOf(1L to 0L, 0L to 1L, 1L to 1L)) {
            val cell = colors.cell(expense, income, level)
            listOfNotNull(cell.expense, cell.income).forEach {
                val ratio = contrastRatio(colors.textOn(cell), it)
                assertTrue("level $level $expense/$income: $ratio", ratio >= 4.5f)
            }
        }
    }

    @Test
    fun overIncomeRedDiffersFromTheAccent() {
        ColorPalette.entries.forEach { palette ->
            listOf(false, true).forEach { dark ->
                val red = overIncomeColor(palette, dark)
                assertTrue("$palette/$dark", oklabDistance(red, LedgerPalettes.of(palette).scheme(dark).primary) >= 13f)
            }
        }
        // 主题色本身不改；柿橙单独换了一种红。
        assertNotEquals(overIncomeColor(ColorPalette.OCEAN, false), overIncomeColor(ColorPalette.CLAY, false))
    }

    private fun oklabDistance(a: Color, b: Color): Float {
        fun lab(c: Color) = c.convert(androidx.compose.ui.graphics.colorspace.ColorSpaces.Oklab).let { floatArrayOf(it.red, it.green, it.blue) }
        val (x, y) = lab(a) to lab(b)
        return 100f * kotlin.math.sqrt((0..2).sumOf { ((x[it] - y[it]) * (x[it] - y[it])).toDouble() }).toFloat()
    }
}
