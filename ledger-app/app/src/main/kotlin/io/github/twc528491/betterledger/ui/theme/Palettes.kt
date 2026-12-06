package io.github.twc528491.betterledger.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.twc528491.betterledger.data.settings.ColorPalette
import kotlin.math.abs

/*
 * 可选配色（设置 → 配色）。
 *
 * - 每套配色只替换品牌色族（primary / secondary / tertiary 及其容器色）与主卡片底色；
 *   支出红 / 收入绿 / 转账蓝、预算警示与分类色属于语义色，所有配色保持一致。
 * - 表面中性色以默认“青松”的暖灰为基准，按配色色相旋转、明度不变：背景只带极淡的同色调，
 *   白色卡片保持纯白（饱和度为 0 不受影响），各配色的层级与对比度和默认一致。
 * - 对比度要求（PaletteContrastTest 校验）：浅色白字 / 深色 onPrimary 在 primary 上 ≥ 4.5，
 *   primary 在背景上 ≥ 4.5，主卡片内容色与收入 / 结余 / 负数浅色在主卡片上 ≥ 4.5（默认青松保持 v0.4.1 原值）。
 */

/** 主卡片（本月概览 / 净资产）底色与内容色。 */
@Immutable
data class HeroColors(val container: Color, val content: Color)

/** 当前主卡片配色，由 [LedgerTheme] 提供。 */
val LocalLedgerHeroColors = staticCompositionLocalOf {
    HeroColors(container = PineLightColors.primary, content = Color.White)
}

/** 一套配色在浅色 / 深色模式下的完整色板。 */
@Immutable
class LedgerPaletteSpec internal constructor(
    val palette: ColorPalette,
    val light: ColorScheme,
    val dark: ColorScheme,
    private val heroDarkContainer: Color,
    private val heroDarkContent: Color,
) {
    fun scheme(dark: Boolean): ColorScheme = if (dark) this.dark else light

    /** 浅色模式主卡片即品牌色 + 白字；深色模式用压暗的品牌色，避免大面积亮色。 */
    fun hero(dark: Boolean): HeroColors =
        if (dark) HeroColors(heroDarkContainer, heroDarkContent) else HeroColors(light.primary, Color.White)
}

/** 品牌色族；未列出的角色沿用中性基准。 */
private data class Accent(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val inversePrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
)

object LedgerPalettes {

    private val specs: Map<ColorPalette, LedgerPaletteSpec> by lazy {
        mapOf(
            ColorPalette.PINE to LedgerPaletteSpec(
                palette = ColorPalette.PINE,
                light = PineLightColors,
                dark = PineDarkColors,
                heroDarkContainer = Color(0xFF1D4A41),
                heroDarkContent = Color(0xFFE3F5EF),
            ),
            ColorPalette.OCEAN to build(
                palette = ColorPalette.OCEAN,
                neutralHue = 214f,
                light = Accent(
                    primary = Color(0xFF245A9C), onPrimary = Color.White,
                    primaryContainer = Color(0xFFD6E4FA), onPrimaryContainer = Color(0xFF001C3B),
                    inversePrimary = Color(0xFFA6C8FF),
                    secondary = Color(0xFF4F5F73), onSecondary = Color.White,
                    secondaryContainer = Color(0xFFDCE4EF), onSecondaryContainer = Color(0xFF121C28),
                    tertiary = Color(0xFF2E6A62), onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFCDEBE4), onTertiaryContainer = Color(0xFF00201C),
                ),
                dark = Accent(
                    primary = Color(0xFFA6C8FF), onPrimary = Color(0xFF00305F),
                    primaryContainer = Color(0xFF1B4677), onPrimaryContainer = Color(0xFFD6E4FF),
                    inversePrimary = Color(0xFF245A9C),
                    secondary = Color(0xFFB8C7DB), onSecondary = Color(0xFF223142),
                    secondaryContainer = Color(0xFF2C3746), onSecondaryContainer = Color(0xFFD6E3F5),
                    tertiary = Color(0xFF94D3C7), onTertiary = Color(0xFF003731),
                    tertiaryContainer = Color(0xFF1E4F48), onTertiaryContainer = Color(0xFFB0EFE3),
                ),
                heroDarkContainer = Color(0xFF1B3F66),
                heroDarkContent = Color(0xFFE4EEFF),
            ),
            ColorPalette.DUSK to build(
                palette = ColorPalette.DUSK,
                neutralHue = 265f,
                light = Accent(
                    primary = Color(0xFF614D97), onPrimary = Color.White,
                    primaryContainer = Color(0xFFE7DEFF), onPrimaryContainer = Color(0xFF1F0D4A),
                    inversePrimary = Color(0xFFCDBDFF),
                    secondary = Color(0xFF605A71), onSecondary = Color.White,
                    secondaryContainer = Color(0xFFE5DFF1), onSecondaryContainer = Color(0xFF1D1829),
                    tertiary = Color(0xFF8A4560), onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFFFD9E4), onTertiaryContainer = Color(0xFF3A0720),
                ),
                dark = Accent(
                    primary = Color(0xFFCDBDFF), onPrimary = Color(0xFF33236A),
                    primaryContainer = Color(0xFF4A3A80), onPrimaryContainer = Color(0xFFE7DEFF),
                    inversePrimary = Color(0xFF614D97),
                    secondary = Color(0xFFCAC2DC), onSecondary = Color(0xFF322D41),
                    secondaryContainer = Color(0xFF3A3549), onSecondaryContainer = Color(0xFFE6DFF6),
                    tertiary = Color(0xFFF0B5CA), onTertiary = Color(0xFF521D33),
                    tertiaryContainer = Color(0xFF6C3249), onTertiaryContainer = Color(0xFFFFD9E4),
                ),
                heroDarkContainer = Color(0xFF3B2F63),
                heroDarkContent = Color(0xFFEFE9FF),
            ),
            ColorPalette.ROSE to build(
                palette = ColorPalette.ROSE,
                neutralHue = 340f,
                light = Accent(
                    primary = Color(0xFF983A5F), onPrimary = Color.White,
                    primaryContainer = Color(0xFFFFD9E4), onPrimaryContainer = Color(0xFF3D0020),
                    inversePrimary = Color(0xFFFFB0CA),
                    secondary = Color(0xFF74565F), onSecondary = Color.White,
                    secondaryContainer = Color(0xFFF4E0E5), onSecondaryContainer = Color(0xFF2B151C),
                    tertiary = Color(0xFF6A54A0), onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFE8DEFF), onTertiaryContainer = Color(0xFF22094F),
                ),
                dark = Accent(
                    primary = Color(0xFFFFB0CA), onPrimary = Color(0xFF5E1135),
                    primaryContainer = Color(0xFF7B2A4C), onPrimaryContainer = Color(0xFFFFD9E4),
                    inversePrimary = Color(0xFF983A5F),
                    secondary = Color(0xFFE2BDC7), onSecondary = Color(0xFF422931),
                    secondaryContainer = Color(0xFF4A3439), onSecondaryContainer = Color(0xFFFFD9E2),
                    tertiary = Color(0xFFCDBDFF), onTertiary = Color(0xFF35256A),
                    tertiaryContainer = Color(0xFF4C3B80), onTertiaryContainer = Color(0xFFE8DEFF),
                ),
                heroDarkContainer = Color(0xFF57223B),
                heroDarkContent = Color(0xFFFFEAF0),
            ),
            ColorPalette.CLAY to build(
                palette = ColorPalette.CLAY,
                neutralHue = 25f,
                light = Accent(
                    primary = Color(0xFF8A4828), onPrimary = Color.White,
                    primaryContainer = Color(0xFFFFDBCB), onPrimaryContainer = Color(0xFF341100),
                    inversePrimary = Color(0xFFFFB693),
                    secondary = Color(0xFF765749), onSecondary = Color.White,
                    secondaryContainer = Color(0xFFF5E1D8), onSecondaryContainer = Color(0xFF2C160C),
                    tertiary = Color(0xFF3C6A63), onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFC9ECE4), onTertiaryContainer = Color(0xFF00201C),
                ),
                dark = Accent(
                    primary = Color(0xFFFFB693), onPrimary = Color(0xFF552000),
                    primaryContainer = Color(0xFF723619), onPrimaryContainer = Color(0xFFFFDBCB),
                    inversePrimary = Color(0xFF8A4828),
                    secondary = Color(0xFFE7BEAD), onSecondary = Color(0xFF442A1F),
                    secondaryContainer = Color(0xFF4A372E), onSecondaryContainer = Color(0xFFFFDBCB),
                    tertiary = Color(0xFFA4D0C7), onTertiary = Color(0xFF0A3731),
                    tertiaryContainer = Color(0xFF244E48), onTertiaryContainer = Color(0xFFC0ECE3),
                ),
                heroDarkContainer = Color(0xFF4F2A1A),
                heroDarkContent = Color(0xFFFFEDE4),
            ),
            ColorPalette.GRAPHITE to build(
                palette = ColorPalette.GRAPHITE,
                neutralHue = 215f,
                neutralSaturationScale = 0.6f,
                light = Accent(
                    primary = Color(0xFF3F4753), onPrimary = Color.White,
                    primaryContainer = Color(0xFFDDE2EA), onPrimaryContainer = Color(0xFF141B24),
                    inversePrimary = Color(0xFFBFC7D3),
                    secondary = Color(0xFF5A5F68), onSecondary = Color.White,
                    secondaryContainer = Color(0xFFE2E4E9), onSecondaryContainer = Color(0xFF171B21),
                    tertiary = Color(0xFF3F5F90), onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFD8E2FF), onTertiaryContainer = Color(0xFF001A41),
                ),
                dark = Accent(
                    primary = Color(0xFFC3CAD5), onPrimary = Color(0xFF29313C),
                    primaryContainer = Color(0xFF3E4652), onPrimaryContainer = Color(0xFFDDE2EA),
                    inversePrimary = Color(0xFF3F4753),
                    secondary = Color(0xFFC2C6CE), onSecondary = Color(0xFF2C3037),
                    secondaryContainer = Color(0xFF363A41), onSecondaryContainer = Color(0xFFDEE2EA),
                    tertiary = Color(0xFFAEC6FF), onTertiary = Color(0xFF0B2E60),
                    tertiaryContainer = Color(0xFF274777), onTertiaryContainer = Color(0xFFD8E2FF),
                ),
                heroDarkContainer = Color(0xFF2E3540),
                heroDarkContent = Color(0xFFEEF1F6),
            ),
        )
    }

    /** 设置页展示顺序。 */
    val all: List<ColorPalette> = ColorPalette.entries

    fun of(palette: ColorPalette): LedgerPaletteSpec = specs.getValue(palette)

    private fun build(
        palette: ColorPalette,
        neutralHue: Float,
        light: Accent,
        dark: Accent,
        heroDarkContainer: Color,
        heroDarkContent: Color,
        neutralSaturationScale: Float = 1f,
    ) = LedgerPaletteSpec(
        palette = palette,
        light = PineLightColors.withNeutralHue(neutralHue, neutralSaturationScale).withAccent(light),
        dark = PineDarkColors.withNeutralHue(neutralHue, neutralSaturationScale).withAccent(dark),
        heroDarkContainer = heroDarkContainer,
        heroDarkContent = heroDarkContent,
    )
}

private fun ColorScheme.withAccent(a: Accent): ColorScheme = copy(
    primary = a.primary,
    onPrimary = a.onPrimary,
    primaryContainer = a.primaryContainer,
    onPrimaryContainer = a.onPrimaryContainer,
    inversePrimary = a.inversePrimary,
    secondary = a.secondary,
    onSecondary = a.onSecondary,
    secondaryContainer = a.secondaryContainer,
    onSecondaryContainer = a.onSecondaryContainer,
    tertiary = a.tertiary,
    onTertiary = a.onTertiary,
    tertiaryContainer = a.tertiaryContainer,
    onTertiaryContainer = a.onTertiaryContainer,
    surfaceTint = a.primary,
)

/** 中性表面色统一换成 [hue] 色相（明度不变），使背景与分隔线带同一淡色调。 */
private fun ColorScheme.withNeutralHue(hue: Float, saturationScale: Float): ColorScheme {
    fun Color.t() = withHue(hue, saturationScale)
    return copy(
        background = background.t(),
        onBackground = onBackground.t(),
        surface = surface.t(),
        onSurface = onSurface.t(),
        surfaceVariant = surfaceVariant.t(),
        onSurfaceVariant = onSurfaceVariant.t(),
        surfaceBright = surfaceBright.t(),
        surfaceDim = surfaceDim.t(),
        surfaceContainerLowest = surfaceContainerLowest.t(),
        surfaceContainerLow = surfaceContainerLow.t(),
        surfaceContainer = surfaceContainer.t(),
        surfaceContainerHigh = surfaceContainerHigh.t(),
        surfaceContainerHighest = surfaceContainerHighest.t(),
        outline = outline.t(),
        outlineVariant = outlineVariant.t(),
        inverseSurface = inverseSurface.t(),
        inverseOnSurface = inverseOnSurface.t(),
    )
}

/**
 * 保持 HSL 明度、按比例保留饱和度，只把色相换成 [hue]（0–360）。
 * 纯灰 / 纯白（饱和度 0）原样返回。
 */
internal fun Color.withHue(hue: Float, saturationScale: Float = 1f): Color {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val delta = max - min
    if (delta == 0f) return this
    val lightness = (max + min) / 2f
    val saturation = delta / (1f - abs(2f * lightness - 1f))
    return Color.hsl(
        hue = ((hue % 360f) + 360f) % 360f,
        saturation = (saturation * saturationScale).coerceIn(0f, 1f),
        lightness = lightness.coerceIn(0f, 1f),
        alpha = alpha,
    )
}
