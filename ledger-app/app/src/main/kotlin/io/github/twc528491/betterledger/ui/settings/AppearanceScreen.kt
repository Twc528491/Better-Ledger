package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.ui.common.BigAmount
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.PageAction
import io.github.twc528491.betterledger.ui.common.PageTopBar
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.charts.ChartGeometry
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.theme.LedgerPalettes
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import io.github.twc528491.betterledger.ui.theme.LocalPlaneTones
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.viewmodel.SettingsViewModel
import java.time.LocalDate

/** 设置 → 外观：风格、主题色和深色模式。点一下立即生效，上方的预览和整个应用一起变。 */
@Composable
fun AppearanceScreen(container: AppContainer, navController: NavHostController) {
    val vm: SettingsViewModel = viewModel { SettingsViewModel(container.ledgerRepository, container.settings) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val hapticNavigation = rememberHapticNavigation()
    AppearanceContent(
        style = state.uiStyle,
        palette = state.colorPalette,
        themeMode = state.themeMode,
        onBack = {
            hapticNavigation()
            navController.popBackStack()
        },
        onStyle = vm::setUiStyle,
        onPalette = vm::setColorPalette,
        onThemeMode = vm::setThemeMode,
    )
}

@Composable
internal fun AppearanceContent(
    style: UiStyle,
    palette: ColorPalette,
    themeMode: ThemeMode,
    onBack: () -> Unit,
    onStyle: (UiStyle) -> Unit,
    onPalette: (ColorPalette) -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
) {
    val hapticLight = rememberHapticLight()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            PageTopBar(
                title = {
                    PageAction(
                        LedgerIcons.Back, stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface, onClick = onBack,
                    )
                    Text(
                        stringResource(R.string.set_appearance),
                        Modifier.padding(start = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    )
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = PageMargin, end = PageMargin, top = 12.dp, bottom = 24.dp),
        ) {
            StylePreview(style)

            SectionTitle(stringResource(R.string.set_ui_style))
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                UiStyle.entries.forEach { option ->
                    StyleCard(option, selected = option == style, Modifier.weight(1f)) {
                        hapticLight()
                        onStyle(option)
                    }
                }
            }
            if (style == UiStyle.PLANE) {
                Text(
                    stringResource(R.string.set_ui_style_plane_note),
                    Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle(stringResource(R.string.set_color_palette))
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                LedgerPalettes.all.forEach { option ->
                    PaletteOption(option, selected = option == palette, Modifier.weight(1f)) {
                        hapticLight()
                        onPalette(option)
                    }
                }
            }

            SectionTitle(stringResource(R.string.set_dark_mode))
            Row(
                Modifier.fillMaxWidth().height(48.dp).background(fillColor(), CircleShape).selectableGroup(),
            ) {
                ThemeMode.entries.forEach { mode ->
                    val selected = mode == themeMode
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(selected, role = Role.RadioButton) {
                                hapticLight()
                                onThemeMode(mode)
                            }
                            .padding(4.dp)
                            .background(if (selected) segmentColor() else Color.Transparent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            themeLabel(mode),
                            Modifier.padding(horizontal = 6.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun segmentColor(): Color =
    if (LocalLedgerDarkTheme.current) MaterialTheme.colorScheme.surfaceBright else cardColor()

@Composable
private fun SectionTitle(text: String) = Text(
    text,
    Modifier.padding(top = 22.dp, bottom = 10.dp).semantics { heading() },
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** 首页的缩小示意，用固定的示例数字，不读用户的账。 */
@Composable
private fun StylePreview(style: UiStyle) {
    val plane = LocalPlaneTones.current
    val isPlane = style == UiStyle.PLANE
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(24.dp)
    val description = stringResource(R.string.set_appearance_preview_cd, styleLabel(style))
    Box(
        Modifier
            .fillMaxWidth()
            .height(216.dp)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val points = PREVIEW_AMOUNTS.mapIndexed { day, amount ->
                Offset(size.width * day / 31f, (196f - 92f * amount / 4000f).dp.toPx())
            }
            val curve = ChartGeometry.smoothPath(points)
            if (isPlane) {
                curve.lineTo(size.width, 104.dp.toPx())
                curve.lineTo(size.width, 0f)
                curve.lineTo(0f, 0f)
                curve.close()
                drawPath(curve, plane.fill)
            } else {
                drawPath(curve, accent, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(accent, 5.dp.toPx(), points.last())
            }
        }
        Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp)) {
            Text(
                stringResource(
                    R.string.home_month_expense,
                    DateLabels.month(LocalDate.now().monthValue, LocalConfiguration.current.locales[0]),
                ),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = if (isPlane) plane.onFillMuted else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BigAmount(
                PREVIEW_TOTAL, "CNY", fontSize = 42.sp,
                weight = if (isPlane) FontWeight.Medium else FontWeight.Light,
                color = if (isPlane) plane.onFill else MaterialTheme.colorScheme.onSurface,
                mutedColor = if (isPlane) plane.onFillMuted else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StyleCard(style: UiStyle, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val accent = MaterialTheme.colorScheme.primary
    val plane = LocalPlaneTones.current.fill
    Column(
        modifier
            .clip(shape)
            .background(cardColor())
            .border(2.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 112.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Canvas(Modifier.size(104.dp, 50.dp)) { if (style == UiStyle.PLANE) planeGlyph(plane) else lineGlyph(accent) }
        Spacer(Modifier.height(6.dp))
        Row {
            Text(
                styleLabel(style),
                Modifier.alignByBaseline(),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(if (style == UiStyle.PLANE) R.string.set_ui_style_experimental else R.string.set_ui_style_default),
                Modifier.alignByBaseline(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun DrawScope.lineGlyph(color: Color) {
    fun p(x: Float, y: Float) = Offset(x.dp.toPx(), y.dp.toPx())
    val path = ChartGeometry.smoothPath(listOf(p(0f, 44f), p(20f, 40f), p(40f, 32f), p(58f, 26f), p(78f, 16f)))
    drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    drawCircle(color, 4.dp.toPx(), p(78f, 16f))
}

private fun DrawScope.planeGlyph(color: Color) {
    fun x(v: Float) = v.dp.toPx()
    val path = Path().apply {
        moveTo(0f, 0f)
        lineTo(x(104f), 0f)
        lineTo(x(104f), x(14f))
        cubicTo(x(80f), x(22f), x(60f), x(26f), x(44f), x(36f))
        cubicTo(x(28f), x(46f), x(16f), x(46f), 0f, x(48f))
        close()
    }
    drawPath(path, color)
}

@Composable
private fun PaletteOption(palette: ColorPalette, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val color = LedgerPalettes.of(palette).scheme(LocalLedgerDarkTheme.current).primary
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(46.dp)) {
            drawCircle(color, 17.dp.toPx())
            if (selected) drawCircle(color, 21.dp.toPx(), style = Stroke(2.dp.toPx()))
        }
        // 六列很窄：英文名或大字体放不下时缩小字号，不截断。
        BasicText(
            paletteLabel(palette),
            style = MaterialTheme.typography.bodySmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
        )
    }
}

@Composable
private fun styleLabel(style: UiStyle): String =
    stringResource(if (style == UiStyle.PLANE) R.string.set_ui_style_plane else R.string.set_ui_style_line)

@Composable
private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(R.string.set_theme_system)
    ThemeMode.LIGHT -> stringResource(R.string.set_theme_light)
    ThemeMode.DARK -> stringResource(R.string.set_theme_dark)
}

@Composable
internal fun paletteLabel(palette: ColorPalette): String = stringResource(
    when (palette) {
        ColorPalette.PINE -> R.string.palette_pine
        ColorPalette.OCEAN -> R.string.palette_ocean
        ColorPalette.DUSK -> R.string.palette_dusk
        ColorPalette.ROSE -> R.string.palette_rose
        ColorPalette.CLAY -> R.string.palette_clay
        ColorPalette.GRAPHITE -> R.string.palette_graphite
    },
)

private const val PREVIEW_TOTAL = 264_650L

/** 示例：每天的累计支出（元）。 */
private val PREVIEW_AMOUNTS = listOf(
    0f, 46f, 129.5f, 157.5f, 469.5f, 533.5f, 691.5f, 788.5f, 823.5f, 845.5f, 1265.5f, 1316.5f, 1355.5f, 1541.5f,
    1665.5f, 1698.5f, 1745.5f, 2013.5f, 2054.5f, 2084f, 2426f, 2600f, 2646.5f,
)
