package io.github.twc528491.betterledger.navigation

import android.graphics.BlurMaskFilter
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas as DrawCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.FloatingBarFade
import io.github.twc528491.betterledger.ui.common.FloatingBarHeight
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.floatingBarBottomGap
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private data class TabItem(val page: MainPage, @StringRes val label: Int, val icon: ImageVector)

private val tabs = listOf(
    TabItem(MainPage.HOME, R.string.core_tab_home, LedgerIcons.Home),
    TabItem(MainPage.BILLS, R.string.core_tab_transactions, LedgerIcons.Bills),
    TabItem(MainPage.STATISTICS, R.string.core_tab_statistics, LedgerIcons.Statistics),
    TabItem(MainPage.ACCOUNTS, R.string.core_tab_accounts, LedgerIcons.Assets),
)

/** 选中的标签比其他标签宽的倍数，留给文字。 */
private const val SELECTED_WEIGHT = 1.7f

/** 第 [index] 个标签被选中的程度：[position] 正好在它上面为 1，离开一格以上为 0。 */
internal fun tabSelection(index: Int, position: Float): Float = (1f - abs(position - index)).coerceIn(0f, 1f)

/** 各标签的宽度；选中底色从 position × 一格处开始，宽度始终是 [SELECTED_WEIGHT] 格。 */
internal fun tabWidths(position: Float, unit: Float): List<Float> =
    tabs.indices.map { unit * (1f + (SELECTED_WEIGHT - 1f) * tabSelection(it, position)) }

/**
 * 悬浮胶囊导航：只有当前标签显示文字，右侧单独一个墨色加号。
 *
 * [current] 与 [position] 只在用到的地方读取，滑动和切换时不重组整条导航；[position] 是选中底色的位置（0 为首页），左右滑动时跟着手指连续变化；它只在布局和绘制时读取，滑动中不重组。
 *
 * 从胶囊顶边到屏幕底边、整个屏幕宽度都不让触摸落到后面的列表；胶囊以上的渐隐部分仍能看清内容，照常可点可滚。
 */
@Composable
internal fun FloatingNavigation(
    current: () -> MainPage,
    position: () -> Float,
    onSelect: (MainPage) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = MaterialTheme.colorScheme.background
    val gap = floatingBarBottomGap()
    val tones = if (LocalLedgerDarkTheme.current) DarkBar else LightBar
    Box(modifier.fillMaxWidth()) {
        val fadeHeight = gap + FloatingBarHeight + FloatingBarFade
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(fadeHeight)
                .background(
                    // 胶囊顶边处约六成，到中线以下完全不透明。
                    Brush.verticalGradient(
                        0f to background.copy(alpha = 0f),
                        (FloatingBarFade + 2.dp) / fadeHeight to background.copy(alpha = 0.65f),
                        (FloatingBarFade + 43.dp) / fadeHeight to background,
                    ),
                ),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(gap + FloatingBarHeight)
                .blockTouches(),
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 520.dp)
                .padding(start = 20.dp, end = 20.dp, bottom = gap),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TabStrip(
                current, position, tones, onSelect,
                Modifier
                    .weight(1f)
                    .height(FloatingBarHeight)
                    .floatingSurface(tones.capsule)
                    .padding(6.dp),
            )
            Box(
                modifier = Modifier
                    .size(FloatingBarHeight)
                    .floatingSurface(tones.add)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    LedgerIcons.Add,
                    contentDescription = stringResource(R.string.core_add_transaction),
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun TabStrip(
    current: () -> MainPage,
    position: () -> Float,
    tones: BarTones,
    onSelect: (MainPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val unitCount = tabs.size - 1 + SELECTED_WEIGHT
    Layout(
        content = {
            tabs.forEachIndexed { index, tab ->
                Tab(tab, selected = { tab.page == current() }, selection = { tabSelection(index, position()) }, tones) { onSelect(tab.page) }
            }
        },
        modifier = modifier
            .selectableGroup()
            .drawBehind {
                val unit = size.width / unitCount
                drawRoundRect(
                    tones.selected, Offset(unit * position(), 0f), Size(unit * SELECTED_WEIGHT, size.height), CornerRadius(size.height / 2f),
                )
            },
    ) { measurables, constraints ->
        val widths = tabWidths(position(), constraints.maxWidth / unitCount)
        // 先算各标签的边界再取整，相邻标签之间不留缝。
        val edges = widths.runningFold(0f) { edge, width -> edge + width }.map { it.roundToInt() }
        val placeables = measurables.mapIndexed { i, measurable ->
            measurable.measure(Constraints.fixed((edges[i + 1] - edges[i]).coerceAtLeast(0), constraints.maxHeight))
        }
        layout(constraints.maxWidth, constraints.maxHeight) { placeables.forEachIndexed { i, tab -> tab.place(edges[i], 0) } }
    }
}

/** 一个标签：图标居中；选中程度越高，图标越往左让，文字越清楚。 */
@Composable
private fun Tab(tab: TabItem, selected: () -> Boolean, selection: () -> Float, tones: BarTones, onClick: () -> Unit) {
    val label = stringResource(tab.label)
    val ink = MaterialTheme.colorScheme.onSurface
    val painter = rememberVectorPainter(tab.icon)
    Layout(
        content = {
            DrawCanvas(Modifier.size(22.dp)) {
                with(painter) { draw(size, colorFilter = ColorFilter.tint(lerp(tones.icon, ink, selection()))) }
            }
            // 文字不够清楚时先不画，免得与相邻图标挤在一起。
            TabLabel(label, Modifier.graphicsLayer { alpha = ((selection() - 0.4f) / 0.6f).coerceIn(0f, 1f) })
        },
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                this.selected = selected()
            },
    ) { (iconMeasurable, labelMeasurable), constraints ->
        val fraction = selection()
        val icon = iconMeasurable.measure(Constraints())
        val gap = 6.dp.roundToPx()
        // 按完全选中时的宽度排文字，滑动中字号不变。
        val fullWidth = constraints.maxWidth * SELECTED_WEIGHT / (1f + (SELECTED_WEIGHT - 1f) * fraction)
        val text = labelMeasurable.measure(Constraints(maxWidth = (fullWidth - icon.width - gap - 8.dp.roundToPx()).toInt().coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val content = icon.width + (gap + text.width) * fraction
            val left = ((constraints.maxWidth - content) / 2f).roundToInt()
            icon.place(left, (constraints.maxHeight - icon.height) / 2)
            text.place(left + icon.width + gap, (constraints.maxHeight - text.height) / 2)
        }
    }
}

/** 接住落在这里的触摸：点按、长按、拖动都不再传给后面的内容。没有水波纹，读屏也不会读到。 */
private fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent().changes.forEach { it.consume() }
    }
}

/** 当前标签的文字：英文较长或字体放大时缩小字号，不截断。 */
@Composable
private fun TabLabel(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        modifier = modifier.clearAndSetSemantics {},
        style = MaterialTheme.typography.labelLarge.copy(
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold,
        ),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
    )
}

@Immutable
private class BarShadow(val color: Color, val offsetY: Dp, val blur: Dp, val spread: Dp)

/** 悬浮表面的材质：上下渐变的底色、内侧一圈亮边（[highlight] 为顶部更亮的一道）、外侧极细的暗线、两层阴影。 */
@Immutable
private class SurfaceTones(
    val top: Color,
    val bottom: Color,
    val bottomAt: Float,
    val ring: Color,
    val highlight: Color,
    val highlightHeight: Dp,
    val hairline: Color,
    val shadows: List<BarShadow>,
)

/** 导航的颜色只有中性色，不随主题色变化。 */
@Immutable
private class BarTones(val capsule: SurfaceTones, val add: SurfaceTones, val selected: Color, val icon: Color)

private val Ink = Color(0xFF111214)

private val LightBar = BarTones(
    capsule = SurfaceTones(
        top = Color(0xFFFEFEFE), bottom = Color(0xFFFAFAFB), bottomAt = 1f,
        ring = Color.White.copy(alpha = 0.75f), highlight = Color.White, highlightHeight = 1.5.dp,
        hairline = Ink.copy(alpha = 0.10f),
        shadows = listOf(
            BarShadow(Ink.copy(alpha = 0.08f), 1.dp, 2.dp, 0.dp),
            BarShadow(Ink.copy(alpha = 0.20f), 12.dp, 28.dp, (-6).dp),
        ),
    ),
    add = SurfaceTones(
        top = Color(0xFF2A2C32), bottom = Ink, bottomAt = 0.7f,
        ring = Color.Transparent, highlight = Color.White.copy(alpha = 0.18f), highlightHeight = 1.dp,
        hairline = Ink.copy(alpha = 0.5f),
        shadows = listOf(
            BarShadow(Ink.copy(alpha = 0.16f), 1.dp, 2.dp, 0.dp),
            BarShadow(Ink.copy(alpha = 0.38f), 12.dp, 28.dp, (-6).dp),
        ),
    ),
    selected = Ink.copy(alpha = 0.075f),
    icon = Color(0xFF5A5D64),
)

private val DarkBar = BarTones(
    capsule = SurfaceTones(
        top = Color(0xFF26282D), bottom = Color(0xFF191A1D), bottomAt = 1f,
        ring = Color.White.copy(alpha = 0.07f), highlight = Color.White.copy(alpha = 0.16f), highlightHeight = 1.dp,
        hairline = Color.Black.copy(alpha = 0.6f),
        shadows = listOf(BarShadow(Color.Black.copy(alpha = 0.6f), 12.dp, 28.dp, (-6).dp)),
    ),
    add = SurfaceTones(
        top = Color(0xFFF6F7F8), bottom = Color(0xFFDCDEE2), bottomAt = 1f,
        ring = Color.Transparent, highlight = Color.White, highlightHeight = 1.dp,
        hairline = Color.Black.copy(alpha = 0.6f),
        shadows = listOf(BarShadow(Color.Black.copy(alpha = 0.6f), 12.dp, 28.dp, (-6).dp)),
    ),
    selected = Color.White.copy(alpha = 0.12f),
    icon = Color(0xFFABAEB5),
)

/**
 * 画出胶囊或圆形的悬浮表面。模糊阴影每帧重画很慢，因此连同底色和边缘先画进一张位图，滚动时只贴图；
 * 尺寸或颜色变化时才重画。阴影只画在形状之外。
 */
private fun Modifier.floatingSurface(tones: SurfaceTones): Modifier = drawWithCache {
    val margin = tones.shadows.maxOf { it.offsetY + it.blur + it.spread }.roundToPx().coerceAtLeast(2)
    val bitmap = ImageBitmap(ceil(size.width).toInt() + 2 * margin, ceil(size.height).toInt() + 2 * margin)
    val shapeSize = size
    CanvasDrawScope().draw(this, layoutDirection, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
        translate(margin.toFloat(), margin.toFloat()) { drawFloatingSurface(tones, shapeSize) }
    }
    onDrawBehind { drawImage(bitmap, Offset(-margin.toFloat(), -margin.toFloat())) }
}

private fun DrawScope.drawFloatingSurface(tones: SurfaceTones, size: Size) {
    val radius = size.minDimension / 2f
    fun capsule(inset: Float, dy: Float = 0f) = Path().apply {
        addRoundRect(
            RoundRect(inset, inset + dy, size.width - inset, size.height - inset + dy, CornerRadius((radius - inset).coerceAtLeast(0f))),
        )
    }
    val shape = capsule(0f)
    clipPath(shape, ClipOp.Difference) {
        tones.shadows.forEach { shadow ->
            // CSS 的模糊值是标准差的两倍；BlurMaskFilter 的标准差约为半径的 0.577 倍。
            val sigma = shadow.blur.toPx() / 2f
            val paint = Paint().apply {
                color = shadow.color
                asFrameworkPaint().maskFilter = BlurMaskFilter((sigma - 0.5f).coerceAtLeast(0.3f) / 0.57735f, BlurMaskFilter.Blur.NORMAL)
            }
            drawIntoCanvas { it.drawPath(capsule(-shadow.spread.toPx(), shadow.offsetY.toPx()), paint) }
        }
    }
    val hairline = 0.5.dp.toPx().coerceAtLeast(1f)
    drawPath(capsule(-hairline / 2f), tones.hairline, style = Stroke(hairline))
    drawPath(shape, Brush.verticalGradient(0f to tones.top, tones.bottomAt to tones.bottom, startY = 0f, endY = size.height))
    val ringWidth = 1.dp.toPx()
    if (tones.ring.alpha > 0f) drawPath(capsule(ringWidth / 2f), tones.ring, style = Stroke(ringWidth))
    // 顶部的亮边：原形状减去下移一点的自己，两侧自然收细。
    drawPath(Path().apply { op(shape, capsule(0f, tones.highlightHeight.toPx()), PathOperation.Difference) }, tones.highlight)
}
