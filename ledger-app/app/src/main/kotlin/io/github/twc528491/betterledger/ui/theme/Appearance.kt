package io.github.twc528491.betterledger.ui.theme

import androidx.compose.runtime.Composable
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.data.settings.UiStyle

/** 画第一帧之前需要的外观设置；全部读到之前不显示内容，避免先用默认颜色再跳变。 */
data class Appearance(
    val themeMode: ThemeMode,
    val palette: ColorPalette,
    val categorySlots: Map<String, Int>,
    val style: UiStyle,
)

@Composable
fun LedgerTheme(appearance: Appearance, content: @Composable () -> Unit) =
    LedgerTheme(appearance.themeMode, appearance.palette, appearance.categorySlots, appearance.style, content)
