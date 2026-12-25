package io.github.twc528491.betterledger.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.domain.calc.CategoryColorSlots
import io.github.twc528491.betterledger.ui.common.CategoryPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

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

    /** 序号与 `CategoryColorSlots` 里预置支出分类一致。 */
    private val common = listOf(0, 1, 2, 3, 4, 6, 5, 8)
    private val names = listOf(
        "餐饮", "交通", "购物", "居住", "娱乐", "医疗", "日用", "服饰", "通讯", "教育", "运动", "旅行", "宠物", "人情", "汽车", "数码",
        "育儿", "办公", "水电", "美容", "保险", "维修", "税费", "订阅", "生鲜", "零食", "咖啡", "家政", "快递", "捐赠", "烟酒", "其他",
    )

    private fun assertApart(slots: List<Int>, dark: Boolean, minimum: Double) = slots.forEachIndexed { i, a ->
        slots.drop(i + 1).forEach { b ->
            val distance = ciede2000(CategoryPalette[a].of(dark).chart, CategoryPalette[b].of(dark).chart)
            assertTrue("${names[a]}–${names[b]} dark=$dark: %.1f < %.1f".format(distance, minimum), distance >= minimum)
        }
    }

    @Test
    fun categoryIconsAndChartColorsAreReadable() {
        assertEquals(CategoryColorSlots.COUNT + 1, CategoryPalette.size)
        CategoryPalette.forEachIndexed { slot, tones ->
            listOf(false, true).forEach { dark ->
                assertContrast("${names[slot]} icon dark=$dark", tones.of(dark).icon, tones.of(dark).badge, 4.5f)
                // 圆环外的文字直接用图标色。
                val background = LedgerPalettes.of(ColorPalette.OCEAN).scheme(dark).background
                assertContrast("${names[slot]} label dark=$dark", tones.of(dark).icon, background, 4.5f)
            }
            assertContrast("${names[slot]} chart dark", tones.dark.chart, LedgerPalettes.of(ColorPalette.OCEAN).dark.background, 3f)
        }
        val light = LedgerPalettes.of(ColorPalette.OCEAN).light.background
        listOf("育儿", "旅行").forEach { assertContrast("$it chart", CategoryPalette[names.indexOf(it)].light.chart, light, 2f) }
    }

    @Test
    fun categoryChartColorsAreEasyToTellApart() {
        listOf(false, true).forEach { dark ->
            assertApart((0 until CategoryColorSlots.COUNT).toList(), dark, 10.0)
            assertApart(common, dark, 20.0)
            assertApart(listOf("购物", "美容", "服饰").map(names::indexOf), dark, 18.0)
            assertApart(listOf("医疗", "零食").map(names::indexOf), dark, 16.0)
        }
    }

    /** CIEDE2000 色差（Sharma 等人的公式）。 */
    private fun ciede2000(first: Color, second: Color): Double {
        fun lab(c: Color): DoubleArray {
            fun linear(v: Float): Double = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            val r = linear(c.red); val g = linear(c.green); val b = linear(c.blue)
            fun f(t: Double) = if (t > 216.0 / 24389) cbrt(t) else (24389.0 / 27 * t + 16) / 116
            val x = f((0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047)
            val y = f(0.2126729 * r + 0.7151522 * g + 0.0721750 * b)
            val z = f((0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883)
            return doubleArrayOf(116 * y - 16, 500 * (x - y), 200 * (y - z))
        }
        val (l1, a1, b1) = lab(first)
        val (l2, a2, b2) = lab(second)
        val meanC = (hypot(a1, b1) + hypot(a2, b2)) / 2
        val g = 0.5 * (1 - sqrt(meanC.pow(7) / (meanC.pow(7) + 25.0.pow(7))))
        val c1 = hypot(a1 * (1 + g), b1); val c2 = hypot(a2 * (1 + g), b2)
        fun hue(b: Double, a: Double) = (Math.toDegrees(atan2(b, a * (1 + g))) + 360) % 360
        val h1 = hue(b1, a1); val h2 = hue(b2, a2)
        val gray = c1 * c2 == 0.0
        val dh = when {
            gray -> 0.0
            h2 - h1 > 180 -> h2 - h1 - 360
            h2 - h1 < -180 -> h2 - h1 + 360
            else -> h2 - h1
        }
        val bigH = 2 * sqrt(c1 * c2) * sin(Math.toRadians(dh / 2))
        val l = (l1 + l2) / 2; val c = (c1 + c2) / 2
        val h = when {
            gray -> h1 + h2
            abs(h1 - h2) <= 180 -> (h1 + h2) / 2
            h1 + h2 < 360 -> (h1 + h2 + 360) / 2
            else -> (h1 + h2 - 360) / 2
        }
        fun cosd(d: Double) = cos(Math.toRadians(d))
        val t = 1 - 0.17 * cosd(h - 30) + 0.24 * cosd(2 * h) + 0.32 * cosd(3 * h + 6) - 0.20 * cosd(4 * h - 63)
        val sl = 1 + 0.015 * (l - 50).pow(2) / sqrt(20 + (l - 50).pow(2))
        val sc = 1 + 0.045 * c; val sh = 1 + 0.015 * c * t
        val rotation = -sin(Math.toRadians(60 * exp(-((h - 275) / 25).pow(2)))) * 2 * sqrt(c.pow(7) / (c.pow(7) + 25.0.pow(7)))
        val dl = (l2 - l1) / sl; val dc = (c2 - c1) / sc; val dHue = bigH / sh
        return sqrt(dl * dl + dc * dc + dHue * dHue + rotation * dc * dHue)
    }
}
