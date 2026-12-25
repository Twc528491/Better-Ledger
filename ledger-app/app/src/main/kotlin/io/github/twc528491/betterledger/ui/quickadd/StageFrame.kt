package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import io.github.twc528491.betterledger.ui.quickadd.PanelMotion.lerp
import io.github.twc528491.betterledger.ui.quickadd.PanelMotion.window
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** 面板从哪里来、回哪里去。 */
internal enum class StageRoute { CAPSULE, RESULT, SINK }

/** 块所在的区域：随上边走、在滚动区里、贴着下边。 */
internal enum class BlockArea { TOP, MIDDLE, BOTTOM }

/** 面板里一起移动、一起淡入的一块，坐标为最终排版的位置（像素，按整个窗口）。 */
internal class BlockGeometry(
    val id: String,
    val area: BlockArea,
    val rect: Rect,
    /** 看得见的下沿：文字行按文字算，账户按选中底色算。 */
    val visibleBottom: Float = rect.bottom,
    /** 排版上的位置：滚动区里的不受滚动影响，用来判断有没有换地方。 */
    val restTop: Float = rect.top,
)

/** 一段金额文字：水平中心、基线、字号与宽度。 */
internal data class PieceGeometry(val centerX: Float, val baseline: Float, val fontSize: Float, val width: Float)

internal class AmountGeometry(val symbol: PieceGeometry, val whole: PieceGeometry, val cents: PieceGeometry) {
    operator fun get(index: Int): PieceGeometry = when (index) {
        0 -> symbol
        1 -> whole
        else -> cents
    }
}

/** “记账”“忽略”等按钮；也用来描述变形途中的底块。 */
internal class ButtonGeometry(
    val rect: Rect,
    val radius: Float,
    val color: Color,
    val contentColor: Color,
    val fontSize: Float,
    val label: TextLayoutResult? = null,
    /** 数字键盘右侧的高按钮。 */
    val isTall: Boolean = false,
)

/** 选中的候选圆标；一个都没选中时是“全部”。 */
internal class DotGeometry(val center: Offset, val isFirst: Boolean, val isSelected: Boolean)

/** 紧挨在金额下面的那行字：[textTop] 是字的上沿。[isRowOnly] 为真时只淡这一行，不连带整块。 */
internal class NextLineGeometry(val blockId: String, val textTop: Float, val isRowOnly: Boolean)

internal class StageGeometry(
    val density: Float,
    val width: Float,
    val height: Float,
    /** 面板左右边；横屏时不满宽。 */
    val panelLeft: Float,
    val panelRight: Float,
    val panelHeight: Float,
    val middle: Rect,
    val capsule: Rect,
    val result: Rect,
    val capsuleAmount: AmountGeometry?,
    val capsuleIcon: Offset,
    val blocks: List<BlockGeometry>,
    val panelAmount: AmountGeometry?,
    val dot: DotGeometry?,
    val nextLine: NextLineGeometry?,
    val primary: ButtonGeometry?,
    val secondary: ButtonGeometry?,
    /** 数字键盘第一排数字的上沿。 */
    val firstKeyTop: Float?,
) {
    val byId: Map<String, BlockGeometry> = blocks.associateBy { it.id }
    val centerX: Float get() = (panelLeft + panelRight) / 2
    val panelTop: Float get() = height - panelHeight
}

/** 某一时刻各个进度的值。 */
internal class StageValues(
    val route: StageRoute,
    /** 0 胶囊，1 面板。 */
    val open: Float,
    /** 胶囊在不在。 */
    val capsule: Float,
    /** 结果胶囊在不在。 */
    val result: Float,
    /** 胶囊被拖动的位移，像素。 */
    val pull: Float,
    val panelHeight: Float,
    val dim: Float,
    /** 记账按钮换形：0 为旧形状。 */
    val morph: Float = 1f,
    val offsets: Map<String, Float> = emptyMap(),
    val middleOffset: Float = 0f,
    /** 新出现的块已经过了多少毫秒。 */
    val entering: Map<String, Float> = emptyMap(),
    val isMiddleNew: Boolean = false,
    /** 图标能不能从胶囊飞到候选第一格。 */
    val isIconFlying: Boolean = false,
    val isIgnored: Boolean = false,
    /** 结果胶囊正被下一笔替换：往上让；否则往下落。 */
    val isResultReplaced: Boolean = false,
    /** 变形的起点：离开面板的按钮，或换形前的按钮。 */
    val plateStart: ButtonGeometry? = null,
    val resultColor: Color = Color.Black,
    /** 降级：内容合成一层淡入，不分块、不飞图标。 */
    val isSimple: Boolean = false,
)

internal class BlockFrame(val dx: Float, val dy: Float, val scale: Float, val alpha: Float) {
    companion object {
        val Rest = BlockFrame(0f, 0f, 1f, 1f)
    }
}

internal class PieceFrame(
    val centerX: Float,
    val baseline: Float,
    val fontSize: Float,
    /** 粗体横向再拉伸多少，让两种字重一样宽。 */
    val boldStretch: Float,
    val boldAlpha: Float,
    val thinAlpha: Float,
)

internal class IconFrame(
    val center: Offset,
    val size: Float,
    val glyph: Float,
    val alpha: Float,
    val highlight: Float,
    val highlightScale: Float,
)

internal class PlateFrame(
    val rect: Rect,
    val radius: Float,
    val color: Color,
    val alpha: Float,
    val lift: Float,
    val float: Float,
    val label: TextLayoutResult?,
    val labelColor: Color,
    val labelSize: Float,
    val labelAlpha: Float,
)

/** 滚动区下边的附加渐隐，窗口坐标（像素，未缩放前）。 */
internal class MiddleFade(val solidUntil: Float, val goneAt: Float)

internal class StageFrame(
    val dim: Float,
    val surface: Rect,
    val radius: Float,
    val surfaceAlpha: Float,
    val lift: Float,
    val float: Float,
    val panelShadow: Float,
    val rim: Float,
    val blocks: Map<String, BlockFrame>,
    val middle: BlockFrame,
    val middleFade: MiddleFade?,
    val nextLineAlpha: Float,
    /** 金额正在胶囊与面板之间移动时为三段；静止时为 null，由面板自己画。 */
    val amount: List<PieceFrame>?,
    val icon: IconFrame?,
    val isDotHidden: Boolean,
    val hintAlpha: Float,
    val capsule: BlockFrame,
    val plate: PlateFrame?,
    val primaryAlpha: Float,
    val secondaryAlpha: Float,
    val resultContent: BlockFrame?,
) {
    fun block(id: String): BlockFrame = blocks[id] ?: BlockFrame.Rest
}

/**
 * 由各个进度算出这一帧每样东西在哪里（纯函数）。
 *
 * 只算位移、缩放、透明度和圆角，排版始终是最终的样子，因此随时能反向、能跟手、能中途接住。
 */
internal fun stageFrame(g: StageGeometry, v: StageValues): StageFrame {
    val dp = g.density
    val q = v.open.coerceIn(0f, 1f)
    val e = 1f - (1f - q).pow(1.5f)
    val isCapsule = v.route == StageRoute.CAPSULE
    val isResult = v.route == StageRoute.RESULT
    val isSink = v.route == StageRoute.SINK
    val start = if (isResult) g.result else g.capsule
    val h = v.panelHeight
    val top = g.height - h
    val sunk = if (isSink) (1f - q) * (h + 40 * dp) else 0f

    // 这一块面：左右和下边略快，先落稳再往上长；下面两个角始终在屏幕外 28。
    var surface = if (isSink) {
        Rect(g.panelLeft, top + sunk, g.panelRight, g.height + 28 * dp + sunk)
    } else {
        Rect(
            lerp(start.left, g.panelLeft, e), lerp(start.top, top, q),
            lerp(start.right, g.panelRight, e), lerp(start.bottom, g.height + 28 * dp, e),
        )
    }
    val shown = v.capsule.coerceIn(0f, 1f)
    val capsuleScale = if (isCapsule) lerp(0.94f, 1f, shown) else 1f
    val capsuleDy = if (isCapsule) (1f - shown) * 14 * dp + v.pull else 0f
    val capsuleAlpha = if (isCapsule) min(1f, shown / 0.7f) * (1f - 0.5f * (v.pull / (20 * dp)).coerceIn(0f, 1f)) else 1f
    if (capsuleScale != 1f || capsuleDy != 0f) surface = surface.scaled(start.center, capsuleScale).translate(0f, capsuleDy)
    val radius = if (isSink) 28 * dp else lerp(20f, 28f, q) * dp * capsuleScale
    val surfaceAlpha = when (v.route) {
        StageRoute.CAPSULE -> capsuleAlpha
        StageRoute.RESULT -> window(q, 0.03f, 0.2f)
        StageRoute.SINK -> if (q > 0f) 1f else 0f
    }
    val capsuleShadow = if (isCapsule) 1f - window(q, 0.1f, 0.6f) else 0f

    // 各块从胶囊的位置向自己的终点散开，同时跟着面一起变宽。
    val spread = lerp(start.width / (g.panelRight - g.panelLeft), 1f, q)
    val headerOffset = v.offsets["header"] ?: 0f
    val simpleAlpha = window(q, 0.5f, 0.8f)
    class Moving(val b: BlockGeometry, var dx: Float, var dy: Float, var scale: Float, var alpha: Float)
    val moving = g.blocks.map { b ->
        val m = Moving(b, 0f, v.offsets[b.id] ?: 0f, 1f, 1f)
        v.entering[b.id]?.let { ms ->
            m.alpha = if (b.id == "details") window(ms, 75f, 200f) else window(ms, 55f, 195f)
            val rise = when (b.id) {
                "keypad" -> 28f
                "buttons" -> 0f
                else -> 10f
            }
            m.dy += (1f - PanelMotion.Out.transform(((ms - 50f) / 170f).coerceIn(0f, 1f))) * rise * dp
            when {
                b.area == BlockArea.TOP -> m.dy += headerOffset
                b.id == "details" || b.id == "more" -> m.dy -= max(0f, v.middleOffset)
            }
        }
        when {
            isSink -> if (b.area != BlockArea.MIDDLE) m.dy += sunk
            q >= 1f -> Unit
            v.isSimple -> m.alpha *= simpleAlpha
            isCapsule && b.id == "amount" -> Unit
            else -> {
                val a0 = 0.44f + 0.22f * ((b.rect.center.y - g.panelTop) / max(1f, g.panelHeight)).coerceIn(0f, 1f)
                m.alpha *= window(q, a0, a0 + 0.26f)
                if (b.area != BlockArea.MIDDLE) {
                    m.scale = spread
                    m.dx = (g.centerX - b.rect.center.x) * (1f - spread)
                    m.dy += (start.center.y - b.rect.center.y) * (1f - if (b.area == BlockArea.BOTTOM) e else q)
                }
            }
        }
        m
    }
    val movingById = moving.associateBy { it.b.id }

    // 滚动区整体作为一层，以分类圆点为锚点。
    val middleCenter = g.middle.center.y
    var middleScale = 1f
    var middleDy = v.middleOffset
    if (isSink) {
        middleDy += sunk
    } else if (q < 1f && !v.isSimple) {
        middleScale = spread
        val anchor = g.dot?.center?.y ?: middleCenter
        middleDy += (start.center.y - anchor) * (1f - q) + (anchor - middleCenter) * (1f - spread)
    }
    var middleFade: MiddleFade? = null
    if (v.middleOffset > 0f && v.isMiddleNew) {
        val fade = min(28 * dp, v.middleOffset * 2)
        middleFade = MiddleFade(g.middle.bottom - v.middleOffset - fade, g.middle.bottom - v.middleOffset)
    }

    val capsuleAmount = g.capsuleAmount
    val panelAmount = g.panelAmount
    val amount = if (isCapsule && q < 1f && capsuleAmount != null) {
        List(3) { i ->
            val a = capsuleAmount[i]
            val b = panelAmount?.get(i)
            if (b == null || v.isSimple && q < 0.2f) {
                PieceFrame(a.centerX, a.baseline, a.fontSize, 1f, 1f - window(q, 0f, 0.2f), 0f)
            } else if (v.isSimple) {
                // 不飞过去：胶囊上的淡出之后，面板上的在自己的位置随整层内容淡入。
                PieceFrame(b.centerX, b.baseline, b.fontSize, 1f, 0f, 1f)
            } else {
                PieceFrame(
                    centerX = lerp(a.centerX, b.centerX, q),
                    baseline = lerp(a.baseline, b.baseline, q),
                    fontSize = lerp(a.fontSize, b.fontSize, q),
                    boldStretch = lerp(1f, (b.width / b.fontSize) / (a.width / a.fontSize), window(q, 0f, 0.12f)),
                    boldAlpha = 1f - window(q, 0.1f, 0.34f),
                    thinAlpha = window(q, 0f, 0.05f),
                )
            }
        }
    } else {
        null
    }

    val dot = g.dot
    val flies = isCapsule && v.isIconFlying && !v.isSimple && q < 1f && dot != null && dot.isFirst &&
        dot.center.y > g.middle.top + 10 * dp && dot.center.y < g.middle.bottom - 10 * dp
    val icon = when {
        !isCapsule || q >= 1f -> null
        flies && dot != null -> IconFrame(
            center = Offset(
                lerp(g.capsuleIcon.x, dot.center.x, lerp(e, q, window(q, 0.2f, 0.5f))),
                lerp(g.capsuleIcon.y, dot.center.y, q),
            ),
            size = lerp(28f, 44f, q) * dp,
            glyph = lerp(18f, 24f, q) * dp,
            alpha = 1f,
            highlight = if (dot.isSelected) window(q, 0.3f, 0.46f) else 0f,
            highlightScale = lerp(0.5f, 1f, window(q, 0.3f, 0.66f)),
        )
        else -> IconFrame(g.capsuleIcon, 28 * dp, 18 * dp, 1f - window(q, 0f, 0.2f), 0f, 0.5f)
    }

    // 按下的按钮自己变成结果胶囊；打开数字键盘时变成右侧的高按钮。
    val pressed = if (v.isIgnored) g.secondary else g.primary
    val resultOpen = if (isResult) q else 0f
    val buttonBlock = movingById["buttons"] ?: movingById["keypad"]
    var plate: PlateFrame? = null
    var plateButton = if (isResult) pressed else null
    if (v.result > 0f && resultOpen < 1f) {
        val from = v.plateStart ?: pressed
        val u = 1f - (1f - (resultOpen / 0.85f).coerceIn(0f, 1f)).pow(2)
        var origin = from?.rect ?: g.result
        if (from != null && isResult && buttonBlock != null) {
            // 先留在面板里一起缩，q 降到 0.85 才离开原位，不会压到旁边的按钮。
            val block = buttonBlock.b.rect.center.y
            val y = block + (start.center.y - block) * (1f - e) + (from.rect.center.y - block) * spread
            val x = g.centerX + (from.rect.center.x - g.centerX) * spread
            val k = lerp(1f, spread, u) / 2
            origin = Rect(x - from.rect.width * k, y - from.rect.height * k, x + from.rect.width * k, y + from.rect.height * k)
        }
        var rect = lerp(g.result, origin, u)
        val alpha = v.result.coerceIn(0f, 1f)
        if (alpha < 1f) {
            val dy = (1f - alpha) * (if (v.isResultReplaced) -4 else 10) * dp
            rect = rect.scaled(g.result.center, lerp(0.96f, 1f, alpha)).translate(0f, dy)
        }
        val float = 1f - window(resultOpen, 0.2f, 0.8f)
        val dropped = if (v.isResultReplaced) 0f else (1f - alpha) * 10
        plate = PlateFrame(
            rect = rect,
            radius = lerp(20 * dp, (from?.radius ?: (20 * dp)) * if (isResult) spread else 1f, u),
            color = lerp(v.resultColor, from?.color ?: v.resultColor, resultOpen),
            alpha = alpha,
            lift = float * (1f - (dropped / 8).coerceIn(0f, 1f)),
            float = float,
            label = from?.label,
            labelColor = from?.contentColor ?: Color.Transparent,
            labelSize = (from?.fontSize ?: 0f) * if (isResult) spread else 1f,
            labelAlpha = window(resultOpen, 0.7f, 0.98f),
        )
    } else if (v.morph < 1f && v.plateStart != null && g.primary != null) {
        val a = v.plateStart
        val b = g.primary
        plateButton = b
        val t = v.morph.coerceIn(0f, 1f)
        val early = 1f - (1f - t).pow(2.4f)
        val late = t > 0.4f
        val isSame = a.label?.layoutInput?.text?.text == b.label?.layoutInput?.text?.text
        plate = PlateFrame(
            rect = Rect(
                lerp(a.rect.left, b.rect.left, if (b.isTall) early else t),
                lerp(a.rect.top, b.rect.top, if (b.isTall) t else early),
                lerp(a.rect.right, b.rect.right, t), lerp(a.rect.bottom, b.rect.bottom, t),
            ),
            radius = lerp(a.radius, b.radius, t),
            color = lerp(a.color, b.color, t),
            alpha = 1f, lift = 0f, float = 0f,
            label = if (isSame || late) b.label else a.label,
            labelColor = if (isSame || late) b.contentColor else a.contentColor,
            labelSize = lerp(a.fontSize, b.fontSize, t),
            labelAlpha = when {
                isSame -> 1f
                late -> window(t, 0.4f, 0.9f)
                else -> 1f - window(t, 0f, 0.4f)
            },
        )
    }
    fun buttonAlpha(button: ButtonGeometry?): Float = when {
        button == null -> 1f
        plate != null && button === plateButton -> 0f
        isResult && q < 1f -> window(q, 0.78f, 1f)
        else -> 1f
    }
    val resultContent = plate?.takeIf { v.result > 0f }?.let { p ->
        BlockFrame(
            p.rect.center.x - g.result.center.x, p.rect.center.y - g.result.center.y,
            min(1f, p.rect.width / g.result.width),
            (1f - window(resultOpen, 0.28f, 0.6f)) * v.result.coerceIn(0f, 1f),
        )
    }

    // 移动中互不压住；静止时都不起作用。
    var nextLineAlpha = 1f
    if (!isSink && q < 1f && !v.isSimple) {
        fun at(m: Moving, y: Float): Float {
            val moved = m.b.rect.center.y + m.dy + (y - m.b.rect.center.y) * m.scale
            return if (m.b.area == BlockArea.MIDDLE) middleCenter + (moved - middleCenter) * middleScale + middleDy else moved
        }
        fun near(gap: Float, restGap: Float): Float {
            val clear = min(16 * dp, restGap)
            return window(gap, min(4 * dp, clear - 8 * dp), clear)
        }
        val line = g.nextLine
        val lineBlock = line?.let { movingById[it.blockId] }
        val amountBlock = movingById["amount"]
        if (line != null && lineBlock != null && panelAmount != null) {
            val rest = panelAmount.whole.baseline
            val baseline = if (isCapsule && capsuleAmount != null) lerp(capsuleAmount.whole.baseline, rest, q)
                else amountBlock?.let { at(it, rest) } ?: rest
            val alpha = near(at(lineBlock, line.textTop) - baseline, line.textTop - rest)
            if (line.isRowOnly) nextLineAlpha = alpha else lineBlock.alpha *= alpha
        }
        if (isResult && plate != null && v.result > 0f && pressed != null) {
            val limit = (plate.rect.top - 4 * dp - middleDy - middleCenter) / middleScale + middleCenter
            val middleBottom = middleCenter + (g.middle.bottom - middleCenter) * middleScale + middleDy
            val pushed = pressed.rect.top - g.middle.bottom - (plate.rect.top - middleBottom)
            if (pushed > 0f) {
                val fade = (pushed / (12 * dp)).coerceIn(0f, 1f) * 24 * dp / middleScale
                middleFade = MiddleFade(limit - fade, limit)
            }
            movingById["message"]?.let { m ->
                m.alpha *= near(plate.rect.top - at(m, m.b.visibleBottom), pressed.rect.top - m.b.visibleBottom)
            }
        } else if (buttonBlock != null) {
            val buttonsTop = g.firstKeyTop ?: listOfNotNull(g.primary?.rect?.top, g.secondary?.rect?.top).minOrNull()
            val lowest = moving.filter { it.b.area == BlockArea.MIDDLE }
                .maxOfOrNull { at(it, min(it.b.visibleBottom, g.middle.bottom)) }
            if (buttonsTop != null && lowest != null) {
                val push = lowest + 8 * dp * spread - at(buttonBlock, buttonsTop)
                if (push > 0f) buttonBlock.dy += push
            }
        }
    }

    return StageFrame(
        dim = v.dim * q,
        surface = surface,
        radius = radius,
        surfaceAlpha = surfaceAlpha,
        lift = surfaceAlpha * capsuleShadow * (1f - (capsuleDy / (8 * dp)).coerceIn(0f, 1f)),
        float = surfaceAlpha * capsuleShadow,
        panelShadow = surfaceAlpha * window(q, 0.1f, 0.6f),
        rim = surfaceAlpha * window(q, 0.3f, 0.8f),
        blocks = moving.associate { it.b.id to BlockFrame(it.dx, it.dy, it.scale, it.alpha.coerceIn(0f, 1f)) },
        middle = BlockFrame(0f, middleDy, middleScale, 1f),
        middleFade = middleFade,
        nextLineAlpha = nextLineAlpha,
        amount = amount,
        icon = icon,
        isDotHidden = flies,
        hintAlpha = if (isCapsule) 1f - window(q, 0f, 0.2f) else 0f,
        capsule = BlockFrame(0f, capsuleDy, capsuleScale, capsuleAlpha),
        plate = plate,
        primaryAlpha = buttonAlpha(g.primary),
        secondaryAlpha = buttonAlpha(g.secondary),
        resultContent = resultContent,
    )
}

private fun Rect.scaled(pivot: Offset, scale: Float): Rect = Rect(
    pivot.x + (left - pivot.x) * scale, pivot.y + (top - pivot.y) * scale,
    pivot.x + (right - pivot.x) * scale, pivot.y + (bottom - pivot.y) * scale,
)

private fun lerp(a: Rect, b: Rect, t: Float): Rect =
    Rect(lerp(a.left, b.left, t), lerp(a.top, b.top, t), lerp(a.right, b.right, t), lerp(a.bottom, b.bottom, t))
