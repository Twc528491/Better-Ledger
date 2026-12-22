package io.github.twc528491.betterledger.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.data.settings.UiStyle

/*
 * 视觉基调（v1.0.0“线”）：大数字直接写在冷灰背景上，内容用留白和细线分组，不套卡片。
 * 不使用壁纸动态取色，保证各设备观感一致。色板见 Palettes.kt。
 */

/** 系统字体；标题略收紧，正文保持默认节奏。金额另用 [LedgerNumerals] 的等宽数字。 */
private val LedgerTypography: Typography = Typography().let { base ->
    base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 21.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        // Material 默认给小字加了字距，中文与等宽数字会显得松散。
        bodyLarge = base.bodyLarge.copy(letterSpacing = 0.sp),
        bodyMedium = base.bodyMedium.copy(letterSpacing = 0.sp),
        bodySmall = base.bodySmall.copy(letterSpacing = 0.sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        labelMedium = base.labelMedium.copy(letterSpacing = 0.sp),
        labelSmall = base.labelSmall.copy(letterSpacing = 0.sp),
    )
}

private val LedgerMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

/** 金额 / 数字统一使用等宽数字，列表中的金额右对齐时不会跳动。 */
object LedgerNumerals {
    const val FEATURES = "tnum"

    fun of(style: TextStyle): TextStyle = style.copy(fontFeatureSettings = FEATURES)
}

/** 分类 ID → 颜色序号（`CategoryColorSlots`）；不在表中的分类用按 ID 得出的首选颜色。 */
val LocalCategorySlots = staticCompositionLocalOf<Map<String, Int>> { emptyMap() }

/** 当前主题色；少数固定颜色要避开它（如超出收入的红色）。 */
val LocalColorPalette = staticCompositionLocalOf { ColorPalette.DEFAULT }

/** 供语义颜色组件读取应用内实际主题，避免“手动深色”与系统主题不一致。 */
val LocalLedgerDarkTheme = staticCompositionLocalOf { false }

@Composable
fun LedgerTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    palette: ColorPalette = ColorPalette.OCEAN,
    categorySlots: Map<String, Int> = emptyMap(),
    style: UiStyle = UiStyle.DEFAULT,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val spec = LedgerPalettes.of(palette)
    val colorScheme = spec.scheme(darkTheme)
    val planeTones = remember(palette, darkTheme) { PlaneTones(palette, darkTheme) }
    CompositionLocalProvider(
        LocalLedgerDarkTheme provides darkTheme,
        LocalCategorySlots provides categorySlots,
        LocalUiStyle provides style,
        LocalColorPalette provides palette,
        LocalPlaneTones provides planeTones,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LedgerTypography,
            shapes = LedgerMaterialShapes,
            content = content,
        )
    }
}
