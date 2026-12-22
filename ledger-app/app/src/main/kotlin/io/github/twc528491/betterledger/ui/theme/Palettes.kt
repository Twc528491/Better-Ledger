package io.github.twc528491.betterledger.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import io.github.twc528491.betterledger.data.settings.ColorPalette

/*
 * 主题色（设置 → 配色）。
 *
 * - 六种主题色共用同一套冷灰中性色；主题色只用于曲线、选中项、文字按钮和支出柱，不做大面积底色。
 * - 主按钮（保存、加号）是墨色，用 inverseSurface / inverseOnSurface 表示，见 `LedgerButton`。
 * - 收入绿、花得更多的橙、转账蓝与分类色固定，不随主题色变化（见 Visuals.kt）。
 * - 浮层（卡片、对话框、菜单、底部面板）用 surfaceContainer*；填充块用 surfaceVariant / `fillColor()`。
 * - 对比度由 PaletteContrastTest 校验：正文与主题色文字对背景 ≥ 4.5。
 */

/** 一种主题色在浅色 / 深色模式下的完整色板。 */
@Immutable
class LedgerPaletteSpec internal constructor(
    val palette: ColorPalette,
    val light: ColorScheme,
    val dark: ColorScheme,
) {
    fun scheme(dark: Boolean): ColorScheme = if (dark) this.dark else light
}

object LedgerPalettes {

    /** 设置页展示顺序，默认色在最前。 */
    val all: List<ColorPalette> = listOf(
        ColorPalette.OCEAN,
        ColorPalette.CLAY,
        ColorPalette.GRAPHITE,
        ColorPalette.DUSK,
        ColorPalette.ROSE,
        ColorPalette.PINE,
    )

    private val specs: Map<ColorPalette, LedgerPaletteSpec> by lazy { ColorPalette.entries.associateWith(::build) }

    fun of(palette: ColorPalette): LedgerPaletteSpec = specs.getValue(palette)

    private fun build(palette: ColorPalette): LedgerPaletteSpec {
        val (light, dark) = when (palette) {
            ColorPalette.OCEAN -> Color(0xFF1238D4) to Color(0xFF8CA2FF)
            // 方案写的是 #CC4400，对背景只有 4.46；略微加深到 4.5 以上。
            ColorPalette.CLAY -> Color(0xFFCA4300) to Color(0xFFFF9A66)
            ColorPalette.GRAPHITE -> Color(0xFF111214) to Color(0xFFECEDEF)
            ColorPalette.DUSK -> Color(0xFF614D97) to Color(0xFFCDBDFF)
            ColorPalette.ROSE -> Color(0xFF983A5F) to Color(0xFFFFB0CA)
            ColorPalette.PINE -> Color(0xFF17695A) to Color(0xFF7FD3BD)
        }
        return LedgerPaletteSpec(palette, lightScheme(light, inverse = dark), darkScheme(dark, inverse = light))
    }

    private fun lightScheme(accent: Color, inverse: Color): ColorScheme {
        val container = accent.copy(alpha = 0.10f).compositeOver(LightBackground)
        return lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = container,
            onPrimaryContainer = accent.readableOn(container),
            inversePrimary = inverse,
            secondary = LightMuted,
            onSecondary = Color.White,
            secondaryContainer = LightFill,
            onSecondaryContainer = LightInk,
            tertiary = Color(0xFF1F5FD0),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFDCE8FB),
            onTertiaryContainer = Color(0xFF123A80),
            background = LightBackground,
            onBackground = LightInk,
            surface = LightBackground,
            onSurface = LightInk,
            surfaceVariant = LightFill,
            onSurfaceVariant = LightMuted,
            // 不给抬高的表面染主题色：中性色不随主题色变化。
            surfaceTint = LightBackground,
            surfaceBright = Color.White,
            surfaceDim = Color(0xFFDFE0E3),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color.White,
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color.White,
            surfaceContainerHighest = LightFill,
            outline = Color(0xFF8A8E96),
            outlineVariant = Color(0xFFE4E5E8),
            inverseSurface = LightInk,
            inverseOnSurface = Color.White,
            error = Color(0xFFC62828),
            onError = Color.White,
            errorContainer = Color(0xFFFCE6E4),
            onErrorContainer = Color(0xFF5F1412),
            scrim = Color.Black,
        )
    }

    private fun darkScheme(accent: Color, inverse: Color): ColorScheme {
        val container = accent.copy(alpha = 0.22f).compositeOver(DarkBackground)
        return darkColorScheme(
            primary = accent,
            onPrimary = LightInk,
            primaryContainer = container,
            onPrimaryContainer = accent.readableOn(container),
            inversePrimary = inverse,
            secondary = DarkMuted,
            onSecondary = LightInk,
            secondaryContainer = DarkFill,
            onSecondaryContainer = DarkInk,
            tertiary = Color(0xFF8AB4FF),
            onTertiary = LightInk,
            tertiaryContainer = Color(0xFF24324D),
            onTertiaryContainer = Color(0xFFD6E4FF),
            background = DarkBackground,
            onBackground = DarkInk,
            surface = DarkBackground,
            onSurface = DarkInk,
            surfaceVariant = DarkFill,
            onSurfaceVariant = DarkMuted,
            surfaceTint = DarkFloating,
            surfaceBright = Color(0xFF36383D),
            surfaceDim = DarkBackground,
            surfaceContainerLowest = DarkFloating,
            surfaceContainerLow = DarkFloating,
            surfaceContainer = DarkFloating,
            surfaceContainerHigh = DarkFloating,
            surfaceContainerHighest = DarkFill,
            outline = Color(0xFF7C8089),
            outlineVariant = Color(0xFF2A2C30),
            inverseSurface = DarkInk,
            inverseOnSurface = LightInk,
            error = Color(0xFFFF9A8E),
            onError = Color(0xFF4A0D08),
            errorContainer = Color(0xFF4A201C),
            onErrorContainer = Color(0xFFFFDAD5),
            scrim = Color.Black,
        )
    }
}

private val LightBackground = Color(0xFFF7F7F8)
private val LightInk = Color(0xFF111214)
private val LightMuted = Color(0xFF5C5F66)
private val LightFill = Color(0xFFECEDEF)
private val DarkBackground = Color(0xFF0E0F11)
private val DarkFloating = Color(0xFF1B1C1F)
private val DarkInk = Color(0xFFECEDEF)
private val DarkMuted = Color(0xFFA3A6AD)
private val DarkFill = Color(0xFF2A2C31)

/** WCAG 对比度。 */
internal fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return maxOf(la, lb) / minOf(la, lb)
}

/** 作为文字放在 [background] 上时，逐步加深（浅底）或提亮（深底），直到对比度不低于 [minimum]。 */
internal fun Color.readableOn(background: Color, minimum: Float = 4.6f): Color {
    val target = if (background.luminance() > 0.2f) Color.Black else Color.White
    var result = this
    var step = 0
    while (contrastRatio(result, background) < minimum && step < 20) {
        step++
        result = lerp(this, target, step / 20f)
    }
    return result
}
