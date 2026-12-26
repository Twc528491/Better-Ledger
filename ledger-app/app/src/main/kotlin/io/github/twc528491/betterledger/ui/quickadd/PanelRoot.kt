package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme

/** 换窗口时，哪些由这个窗口画。只在绘制阶段读。 */
@Stable
internal class StageCover {
    /** 什么都不画：窗口已经准备好，但还没轮到它。 */
    var isDrawn by mutableStateOf(true)

    /** 胶囊的阴影画多少；两个窗口重叠时合起来是一份。 */
    var capsuleShadow by mutableFloatStateOf(1f)

    /** 背景变暗与面板阴影画多少。 */
    var veil by mutableFloatStateOf(1f)

    /** 这个窗口盖在记账页上面、正在让出：两边叠起来的亮度不变。 */
    var isYielding = false

    fun dim(target: Float): Float = if (isYielding) 1f - (1f - target) / (1f - target * (1f - veil)) else target * veil
}

/** 胶囊贴在窗口的什么位置：水平居中，可见下边离窗口下沿 [bottom] 像素。 */
internal fun capsuleRect(windowWidth: Float, windowHeight: Float, width: Float, bottom: Float, density: Density): Rect {
    val height = with(density) { CAPSULE_HEIGHT.dp.roundToPx() }
    val left = kotlin.math.floor((windowWidth - width) / 2)
    return Rect(left, windowHeight - bottom - height, left + width, windowHeight - bottom)
}

/**
 * 画出胶囊、面板和结果胶囊：背景变暗 → 阴影 → 这一块面和里面的内容 → 胶囊的字 → 变形中的按钮与结果。
 * 两个悬浮窗和记账页都用它，位置与动画因此完全相同。
 */
@Composable
internal fun PanelRoot(
    stage: PanelStage,
    cover: StageCover,
    capsule: CapsuleFace?,
    result: ResultFace?,
    /** 胶囊可见下边到窗口下沿，像素。 */
    capsuleBottom: Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val shadows = rememberStageShadows()
    val card = cardColor()
    val density = LocalDensity.current
    val layer = rememberGraphicsLayer()
    val graphics = LocalGraphicsContext.current
    // 要在第一次绘制之前放好，等不到 SideEffect。
    remember(stage, graphics) { graphics.also { stage.graphics = it } }
    LaunchedEffect(stage) { stage.drive() }
    DisposableEffect(stage) { onDispose { stage.dispose() } }
    SideEffect {
        result?.let { stage.resultColor = it.plate }
        stage.redraw()
    }
    Box(
        modifier.drawWithContent {
            stage.tick.longValue
            capsule?.let {
                val rect = capsuleRect(size.width, size.height, it.width, capsuleBottom, density)
                stage.capsuleRect = rect
                stage.capsuleAmount = it.amountGeometry(rect)
                stage.capsuleIcon = it.iconCenter(rect)
            }
            if (result != null) stage.resultRect = capsuleRect(size.width, size.height, result.width, capsuleBottom, density)
            val f = stage.prepare(size.width, size.height)
            if (!cover.isDrawn) return@drawWithContent
            val dim = cover.dim(f.dim)
            if (dim > 0.001f) drawRect(Color.Black, alpha = dim.coerceIn(0f, 1f))
            val capsuleShadow = cover.capsuleShadow
            with(shadows) {
                drawPanelShadow(f.surface, f.panelShadow * cover.veil)
                drawCapsuleShadow(f.surface, f.radius, f.lift * capsuleShadow, f.float * capsuleShadow)
            }
            if (f.surfaceAlpha > 0.002f) {
                layer.record(size = IntSize(size.width.toInt(), size.height.toInt())) {
                    drawRect(card)
                    with(stage) { drawGhosts() }
                    this@drawWithContent.drawContent()
                }
                layer.setRoundRectOutline(f.surface.topLeft, f.surface.size, f.radius)
                layer.clip = true
                layer.alpha = f.surfaceAlpha
                drawLayer(layer)
                with(shadows) { drawRim(f.surface, f.radius, f.rim) }
            }
            if (stage.route == StageRoute.CAPSULE && capsule != null) with(capsule) { draw(stage.capsuleRect, f) }
            f.plate?.let { plate ->
                with(shadows) {
                    drawCapsuleShadow(plate.rect, plate.radius, plate.lift * plate.alpha * capsuleShadow, plate.float * plate.alpha * capsuleShadow)
                }
                drawPlate(plate)
                val face = f.resultContent
                if (result != null && face != null) with(result) { draw(stage.resultRect, face) }
            }
        },
        content = content,
    )
}

private fun DrawScope.drawPlate(plate: PlateFrame) {
    drawRoundRect(plate.color, plate.rect.topLeft, plate.rect.size, CornerRadius(plate.radius), alpha = plate.alpha)
    val label = plate.label ?: return
    if (plate.labelAlpha <= 0.002f || plate.labelSize <= 0f) return
    val natural = label.layoutInput.style.fontSize.toPx()
    val k = if (natural > 0f) plate.labelSize / natural else 1f
    translate(plate.rect.center.x - label.size.width / 2f, plate.rect.center.y - label.size.height / 2f) {
        scale(k, Offset(label.size.width / 2f, label.size.height / 2f)) {
            drawText(label, plate.labelColor, alpha = plate.labelAlpha * plate.alpha)
        }
    }
}

/** 有面板的窗口：铺满屏幕，面板贴底；横屏时居中、不满宽。 */
@Composable
internal fun PanelWindow(
    stage: PanelStage,
    cover: StageCover,
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    isIgnored: Boolean,
    /** 导航栏高度，像素；全屏页面藏起导航栏时也按原来的高度算。 */
    navigationBar: Int,
    waiting: Int,
    onUndoLeft: (() -> Float) -> Unit = {},
    around: @Composable (width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp) -> PanelSurroundings,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val limit = with(density) { (maxWidth - 48.dp).toPx() }
        val capsule = rememberCapsuleFace(state, waiting, limit)
        val result = rememberResultFace(state, isIgnored, limit)
        val isDark = LocalLedgerDarkTheme.current
        val isLarge = view.isFull || view.page != PanelPage.HOME
        val dim = if (isLarge) (if (isDark) 0.55f else 0.34f) else if (isDark) 0.30f else 0.12f
        val flies = state.type != TransactionType.TRANSFER && !state.needsDecision() && state.categoryId != null
        SideEffect {
            stage.dimTo(dim)
            stage.isIconFlying = flies
            onUndoLeft { stage.resultRect.left + result.undoLeft }
        }
        val surroundings = around(maxWidth.coerceAtMost(480.dp), maxHeight)
        PanelRoot(
            stage, cover, capsule, result,
            capsuleBottom = with(density) { navigationBar + CAPSULE_BOTTOM.dp.toPx().toInt().toFloat() },
            Modifier.fillMaxSize(),
        ) {
            // 面板没有用 Surface，图标和数字的默认颜色要自己给，否则深色下是黑的。
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                PaymentPanel(state, view, actions, stage, surroundings, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}
