package io.github.twc528491.betterledger.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.ui.common.CategoryPalette
import io.github.twc528491.betterledger.ui.common.OtherCategoryColor
import io.github.twc528491.betterledger.ui.common.badgeTones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteContrastTest {

    private fun assertContrast(label: String, fg: Color, bg: Color, minimum: Float) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("$label: %.2f < %.1f".format(ratio, minimum), ratio >= minimum)
    }

    @Test
    fun everyPaletteMeetsContrastTargetsInLightAndDark() {
        LedgerPalettes.all.forEach { palette ->
            listOf(false, true).forEach { dark ->
                val s = LedgerPalettes.of(palette).scheme(dark)
                val tag = "$palette/${if (dark) "dark" else "light"}"
                assertContrast("$tag onPrimary on primary", s.onPrimary, s.primary, 4.5f)
                assertContrast("$tag primary on background", s.primary, s.background, 4.5f)
                assertContrast("$tag primary on card", s.primary, s.surfaceContainerLow, 4.5f)
                assertContrast("$tag onPrimaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5f)
                assertContrast("$tag onSecondaryContainer", s.onSecondaryContainer, s.secondaryContainer, 4.5f)
                assertContrast("$tag onSurface on background", s.onSurface, s.background, 7f)
                assertContrast("$tag onSurfaceVariant on background", s.onSurfaceVariant, s.background, 4.5f)
                assertContrast("$tag onSurfaceVariant on fill", s.onSurfaceVariant, s.surfaceVariant, 4.5f)
                assertContrast("$tag ink button", s.inverseOnSurface, s.inverseSurface, 7f)
                assertContrast("$tag transfer", s.tertiary, s.background, 4.5f)
                assertContrast("$tag error", s.error, s.background, 4.5f)
            }
        }
    }

    @Test
    fun oldNamesMapToNewColors() {
        val light = ColorPalette.entries.associateWith { LedgerPalettes.of(it).light.primary }
        assertEquals(Color(0xFF1238D4), light[ColorPalette.OCEAN])
        assertEquals(Color(0xFFCA4300), light[ColorPalette.CLAY])
        assertEquals(Color(0xFF111214), light[ColorPalette.GRAPHITE])
        assertEquals(Color(0xFF17695A), light[ColorPalette.PINE])
        assertEquals(light.size, light.values.toSet().size)
        assertEquals(ColorPalette.entries.toSet(), LedgerPalettes.all.toSet())
        assertEquals(ColorPalette.OCEAN, LedgerPalettes.all.first())
    }

    @Test
    fun storedChoiceIsKeptAndEverythingElseFallsBackToOcean() {
        ColorPalette.entries.forEach { assertEquals(it, ColorPalette.fromStored(it.name)) }
        assertEquals(ColorPalette.OCEAN, ColorPalette.fromStored(null))
        assertEquals(ColorPalette.OCEAN, ColorPalette.fromStored("FUTURE"))
    }

    @Test
    fun planeTextIsReadableOnEveryShade() {
        LedgerPalettes.all.forEach { palette ->
            listOf(false, true).forEach { dark ->
                val tones = PlaneTones(palette, dark)
                val tag = "$palette/${if (dark) "dark" else "light"}"
                assertContrast("$tag on fill", tones.onFill, tones.fill, 4.5f)
                assertContrast("$tag muted on fill", tones.onFillMuted, tones.fill, 4.5f)
                tones.shades.forEachIndexed { i, shade -> assertContrast("$tag shade $i", PlaneTones.textOn(shade), shade, 4.3f) }
                assertEquals(tones.fill, tones.shades.first())
                assertEquals(tones.shades.size, tones.shades.toSet().size)
            }
        }
    }

    @Test
    fun unknownStyleFallsBackToLine() {
        UiStyle.entries.forEach { assertEquals(it, UiStyle.fromStored(it.name)) }
        assertEquals(UiStyle.LINE, UiStyle.fromStored(null))
        assertEquals(UiStyle.LINE, UiStyle.fromStored("DOT"))
    }

    @Test
    fun neutralColorsDoNotFollowThePalette() {
        listOf(false, true).forEach { dark ->
            val schemes = LedgerPalettes.all.map { LedgerPalettes.of(it).scheme(dark) }
            assertEquals(1, schemes.map { listOf(it.background, it.onSurface, it.onSurfaceVariant, it.surfaceVariant) }.toSet().size)
        }
        assertEquals(Color(0xFFF7F7F8), LedgerPalettes.of(ColorPalette.OCEAN).light.background)
        assertEquals(Color(0xFF0E0F11), LedgerPalettes.of(ColorPalette.OCEAN).dark.background)
    }

    @Test
    fun categoryColorsAreDistinctAndReadable() {
        assertEquals(CategoryPalette.size, (CategoryPalette + OtherCategoryColor).toSet().size - 1)
        (CategoryPalette + OtherCategoryColor).forEach { color ->
            listOf(false, true).forEach { dark ->
                val background = LedgerPalettes.of(ColorPalette.OCEAN).scheme(dark).background
                val (badge, icon) = badgeTones(color, dark)
                assertContrast("$color icon dark=$dark", icon, badge, 3f)
                assertContrast("$color label dark=$dark", color.readableOn(background), background, 4.5f)
            }
        }
    }
}
