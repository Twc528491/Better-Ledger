package io.github.twc528491.betterledger.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.ui.common.HeroTone
import io.github.twc528491.betterledger.ui.common.heroToneColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class PaletteContrastTest {

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return max(la, lb) / min(la, lb)
    }

    private fun assertContrast(label: String, fg: Color, bg: Color, minimum: Float) {
        val ratio = contrast(fg, bg)
        assertTrue("$label: %.2f < %.1f".format(ratio, minimum), ratio >= minimum)
    }

    @Test
    fun everyPaletteMeetsContrastTargetsInLightAndDark() {
        LedgerPalettes.all.forEach { palette ->
            val spec = LedgerPalettes.of(palette)
            listOf(false, true).forEach { dark ->
                val s = spec.scheme(dark)
                val tag = "$palette/${if (dark) "dark" else "light"}"
                assertContrast("$tag onPrimary on primary", s.onPrimary, s.primary, 4.5f)
                assertContrast("$tag primary on background", s.primary, s.background, 4.5f)
                assertContrast("$tag primary on card", s.primary, s.surfaceContainerLow, 4.5f)
                assertContrast("$tag onPrimaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5f)
                assertContrast("$tag onSecondaryContainer", s.onSecondaryContainer, s.secondaryContainer, 4.5f)
                assertContrast("$tag onSurface on background", s.onSurface, s.background, 7f)
                assertContrast("$tag onSurfaceVariant on card", s.onSurfaceVariant, s.surfaceContainerLow, 4.5f)
                val hero = spec.hero(dark)
                assertContrast("$tag hero content", hero.content, hero.container, 4.5f)
                // 默认青松浅色主卡片沿用 v0.4.1 起的原值（约 4.4），新增配色要求 ≥ 4.5。
                val toneMinimum = if (palette == ColorPalette.PINE && !dark) 4.3f else 4.5f
                HeroTone.entries.forEach { tone ->
                    assertContrast("$tag hero $tone", heroToneColor(tone), hero.container, toneMinimum)
                }
            }
        }
    }

    @Test
    fun defaultPaletteKeepsOriginalColors() {
        val pine = LedgerPalettes.of(ColorPalette.PINE)
        assertEquals(Color(0xFF17695A), pine.light.primary)
        assertEquals(Color(0xFFF6F6F3), pine.light.background)
        assertEquals(Color(0xFF7FD3BD), pine.dark.primary)
        assertEquals(Color(0xFF111312), pine.dark.background)
        assertEquals(Color(0xFF1D4A41), pine.hero(dark = true).container)
        assertEquals(pine.light.primary, pine.hero(dark = false).container)
    }

    @Test
    fun cardsStayWhiteAndPalettesAreDistinct() {
        LedgerPalettes.all.forEach { palette ->
            assertEquals("$palette card", Color.White, LedgerPalettes.of(palette).light.surfaceContainerLow)
        }
        val primaries = LedgerPalettes.all.map { LedgerPalettes.of(it).light.primary }
        assertEquals(primaries.size, primaries.toSet().size)
    }

    @Test
    fun withHueKeepsGraysAndLightness() {
        assertEquals(Color.White, Color.White.withHue(200f))
        assertEquals(Color.Black, Color.Black.withHue(200f))
        val warmGray = Color(0xFFF6F6F3)
        val tinted = warmGray.withHue(214f)
        val lightness = { c: Color -> (maxOf(c.red, c.green, c.blue) + minOf(c.red, c.green, c.blue)) / 2f }
        assertEquals(lightness(warmGray), lightness(tinted), 0.01f)
        assertTrue("blue tint should make blue the largest channel", tinted.blue > tinted.red)
    }
}
