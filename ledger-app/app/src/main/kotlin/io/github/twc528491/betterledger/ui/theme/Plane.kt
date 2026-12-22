package io.github.twc528491.betterledger.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.UiStyle

/** 界面风格；只有首页、统计“构成”和资产三处按它分支。 */
val LocalUiStyle = staticCompositionLocalOf { UiStyle.DEFAULT }

/** “面”风格的颜色：大块主题色，以及由它变淡得到的几档。深色模式同样用浅色模式的主题色做底，配白字。 */
@Immutable
class PlaneTones internal constructor(palette: ColorPalette, dark: Boolean) {
    val fill: Color =
        if (dark && palette == ColorPalette.GRAPHITE) Color(0xFF33363C) else LedgerPalettes.of(palette).light.primary

    val onFill: Color = Color.White

    /** 大块底色上的次要文字。 */
    val onFillMuted: Color = lerp(fill, Color.White, 0.78f).readableOn(fill, 4.5f)

    /** 由深到浅的六档，按金额从大到小使用。 */
    val shades: List<Color> = LedgerPalettes.of(palette).scheme(dark).background.let { background ->
        (if (dark) DARK_STEPS else LIGHT_STEPS).map { lerp(fill, background, it) }
    }

    fun shade(index: Int): Color = shades[index.coerceIn(shades.indices)]

    companion object {
        private val LIGHT_STEPS = listOf(0f, 0.205f, 0.393f, 0.62f, 0.764f, 0.877f)
        private val DARK_STEPS = listOf(0f, 0.18f, 0.33f, 0.46f, 0.57f, 0.66f)
        private val Ink = Color(0xFF111214)

        /** 某一档底色上的文字：白字够清楚就用白字，否则取白、黑里对比度更高的一个。 */
        fun textOn(background: Color): Color = when {
            contrastRatio(Color.White, background) >= 4.5f -> Color.White
            contrastRatio(Ink, background) >= contrastRatio(Color.White, background) -> Ink
            else -> Color.White
        }
    }
}

val LocalPlaneTones = staticCompositionLocalOf { PlaneTones(ColorPalette.DEFAULT, dark = false) }
