package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.categoryTone
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.transferColor
import io.github.twc528491.betterledger.ui.common.transferContainerColor
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import io.github.twc528491.betterledger.util.Money
import kotlin.math.min

/** 胶囊可见部分的高度，以及触摸高度。 */
internal const val CAPSULE_HEIGHT = 40
internal const val CAPSULE_TOUCH_HEIGHT = 48

/** 胶囊可见下边到导航栏上沿的距离，单位 dp；真机校准只改这一处，胶囊和结果胶囊共用。 */
internal const val CAPSULE_BOTTOM = 140

/** 胶囊里的字最多放大到 1.15 倍，高度不变。 */
private const val MAX_FONT_SCALE = 1.15f

/** 排好版的一行字，按基线和水平中心摆放。 */
internal class TextPiece(val layout: TextLayoutResult, val fontSize: Float) {
    val width: Float = layout.multiParagraph.maxIntrinsicWidth.coerceAtMost(layout.size.width.toFloat())
    val baseline: Float get() = layout.firstBaseline

    /** 放大到 [size] 字号，水平中心在 [centerX]，基线在 [baselineY]。 */
    fun DrawScope.draw(color: Color, alpha: Float, centerX: Float, baselineY: Float, size: Float = fontSize, stretch: Float = 1f) {
        if (alpha <= 0.002f) return
        val scale = size / fontSize
        withTransform({
            translate(centerX - width * scale * stretch / 2, baselineY - baseline * scale)
            scale(scale * stretch, scale, Offset.Zero)
        }) { drawText(layout, color, alpha = alpha.coerceIn(0f, 1f)) }
    }
}

internal class FaceIcon(
    val painter: VectorPainter,
    val background: Color,
    val tint: Color,
    val highlight: Color,
    val onHighlight: Color,
) {
    fun DrawScope.draw(frame: IconFrame) {
        if (frame.alpha <= 0.002f) return
        val radius = frame.size / 2
        drawCircle(background, radius, frame.center, alpha = frame.alpha)
        if (frame.highlight > 0f) drawCircle(highlight, radius * frame.highlightScale, frame.center, alpha = frame.highlight)
        val filter = ColorFilter.tint(lerp(tint, onHighlight, frame.highlight))
        // 图形的位图只在静止尺寸和终点尺寸各画一次，中间靠缩放。
        val natural = if (frame.glyph <= 18.01f * density) 18 * density else 24 * density
        withTransform({
            translate(frame.center.x - frame.glyph / 2, frame.center.y - frame.glyph / 2)
            scale(frame.glyph / natural, frame.glyph / natural, Offset.Zero)
        }) { with(painter) { draw(Size(natural, natural), frame.alpha, filter) } }
    }
}

/**
 * 胶囊的内容：图标、金额、“午餐？”、“+1”。两个悬浮窗和小窗都用它画，因此换窗口时每个像素都一样。
 */
internal class CapsuleFace(
    val icon: FaceIcon,
    private val pieces: List<TextPiece>,
    private val hint: TextPiece?,
    private val hintColor: Color,
    private val count: TextPiece?,
    private val ink: Color,
    private val muted: Color,
    private val lineColor: Color,
    private val density: Float,
) {
    val width: Float
    private val amountLeft = 42 * density
    private val hintLeft: Float
    private val lineLeft: Float

    init {
        val amountEnd = amountLeft + pieces.sumOf { it.width.toDouble() }.toFloat()
        hintLeft = amountEnd + 8 * density
        val hintEnd = if (hint == null) amountEnd else hintLeft + hint.width
        lineLeft = hintEnd + 10 * density
        width = kotlin.math.ceil((if (count == null) hintEnd else lineLeft + 11 * density + count.width) + 16 * density)
    }

    fun iconCenter(rect: Rect) = Offset(rect.left + 20 * density, rect.center.y)

    fun amountGeometry(rect: Rect): AmountGeometry {
        var x = rect.left + amountLeft
        val baseline = amountBaseline(rect)
        val list = pieces.map { piece ->
            PieceGeometry(x + piece.width / 2, baseline, piece.fontSize, piece.width).also { x += piece.width }
        }
        return AmountGeometry(list[0], list[1], list[2])
    }

    private fun amountBaseline(rect: Rect) = rect.center.y - pieces[1].layout.size.height / 2f + pieces[1].baseline

    fun DrawScope.draw(rect: Rect, frame: StageFrame) {
        moved(frame.capsule, rect.center) {
            val alpha = frame.capsule.alpha
            frame.icon?.let { icon ->
                with(this@CapsuleFace.icon) {
                    draw(IconFrame(icon.center, icon.size, icon.glyph, icon.alpha * alpha, icon.highlight, icon.highlightScale))
                }
            }
            frame.amount?.forEachIndexed { i, p ->
                with(pieces[i]) { draw(ink, p.boldAlpha * alpha, p.centerX, p.baseline, p.fontSize, p.boldStretch) }
            }
            val side = frame.hintAlpha * alpha
            hint?.run {
                draw(hintColor, side, rect.left + hintLeft + width / 2, rect.center.y - layout.size.height / 2f + baseline)
            }
            if (count != null && side > 0.002f) {
                drawRect(
                    lineColor, Offset(rect.left + lineLeft, rect.center.y - 7 * density), Size(1 * density, 14 * density), alpha = side,
                )
                with(count) {
                    draw(
                        muted, side, rect.left + lineLeft + 11 * density + width / 2,
                        rect.center.y - layout.size.height / 2f + baseline,
                    )
                }
            }
        }
    }
}

/** 结果胶囊的内容：“已记到 午餐”和“撤销”。名称放不下时省略，“撤销”始终完整。 */
internal class ResultFace(
    private val texts: List<TextPiece>,
    private val undo: TextPiece,
    private val color: Color,
    private val undoColor: Color,
    val plate: Color,
    private val density: Float,
) {
    private val textEnd = 18 * density + texts.sumOf { it.width.toDouble() }.toFloat()
    val width: Float = kotlin.math.ceil(textEnd + 14 * density + undo.width + 16 * density)

    /** “撤销”的触摸区从这里到右端。 */
    val undoLeft: Float get() = textEnd

    fun DrawScope.draw(rect: Rect, frame: BlockFrame) {
        if (frame.alpha <= 0.002f) return
        moved(frame, rect.center) {
            var x = rect.left + 18 * density
            texts.forEach { piece ->
                with(piece) { draw(color, frame.alpha, x + width / 2, rect.center.y - layout.size.height / 2f + baseline) }
                x += piece.width
            }
            with(undo) {
                draw(
                    undoColor, frame.alpha, rect.left + textEnd + 14 * density + width / 2,
                    rect.center.y - layout.size.height / 2f + baseline,
                )
            }
        }
    }
}

/** 需要用户决定才能记：可能重复、早于账户起始日期、没有账户。合并和退款不算，只在面板里说明。 */
internal fun QuickAddUiState.needsDecision(): Boolean =
    payment?.isSuspectedDuplicate == true || accountsToMoveStart.isNotEmpty() || (!loading && accounts.isEmpty())

/** 金额后面的字：“午餐？”“选分类”“转账”“待核对”。 */
@Composable
internal fun capsuleHint(state: QuickAddUiState): String {
    val category = state.categories.firstOrNull { it.id == state.categoryId }
    return when {
        state.needsDecision() -> stringResource(R.string.capsule_needs_review)
        state.type == TransactionType.TRANSFER -> stringResource(R.string.type_transfer)
        category == null -> stringResource(R.string.capsule_choose_category)
        state.isCategoryPredicted -> stringResource(R.string.capsule_guess, category.name)
        else -> category.name
    }
}

@Composable
internal fun rememberCapsuleFace(state: QuickAddUiState, waiting: Int, maxWidth: Float): CapsuleFace {
    val colors = MaterialTheme.colorScheme
    val category = state.categories.firstOrNull { it.id == state.categoryId }
    val needsDecision = state.needsDecision()
    val isTransfer = state.type == TransactionType.TRANSFER
    val hint = capsuleHint(state)
    val tone = categoryTone(category?.id)
    val image: ImageVector
    val background: Color
    val tint: Color
    when {
        needsDecision -> {
            image = AttentionIcon
            background = if (LocalLedgerDarkTheme.current) Color(0xFF4A3524) else Color(0xFFFBE9DC)
            tint = overspendColor()
        }
        isTransfer -> {
            image = LedgerIcons.Transfer
            background = transferContainerColor()
            tint = transferColor()
        }
        category == null -> {
            image = LedgerIcons.AllCategories
            background = fillColor()
            tint = colors.onSurfaceVariant
        }
        else -> {
            image = CategoryVisuals.iconFor(category.name, category.type, category.iconKey)
            background = tone.badge
            tint = tone.icon
        }
    }
    val painter = rememberVectorPainter(image)
    val density = cappedDensity()
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val amountStyle = panelText(16, FontWeight.SemiBold)
    val hintStyle = panelText(14)
    val amount = amountParts(state.amountText, state.baseCurrency)
    val hintColor = if (needsDecision) overspendColor() else colors.onSurfaceVariant
    val highlight = colors.primary
    val onHighlight = colors.onPrimary
    return remember(painter, background, tint, hint, hintColor, waiting, maxWidth, density, amountStyle, hintStyle, amount, highlight) {
        fun measure(text: String, style: TextStyle, limit: Float = Float.MAX_VALUE) = TextPiece(
            measurer.measure(
                text, style, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false, density = density,
                constraints = Constraints(maxWidth = limit.coerceIn(0f, 100_000f).toInt()),
            ),
            with(density) { style.fontSize.toPx() },
        )
        val pieces = amount.map { measure(it, amountStyle) }
        val count = if (waiting > 0) measure("+$waiting", hintStyle) else null
        val used = (42 + 8 + 16) * density.density + pieces.sumOf { it.width.toDouble() }.toFloat() +
            (count?.let { it.width + 21 * density.density } ?: 0f)
        CapsuleFace(
            icon = FaceIcon(painter, background, tint, highlight, onHighlight),
            pieces = pieces,
            hint = measure(hint, hintStyle, maxWidth - used).takeIf { maxWidth - used > 20 * density.density },
            hintColor = hintColor,
            count = count,
            ink = colors.onSurface,
            muted = colors.onSurfaceVariant,
            lineColor = colors.outline.copy(alpha = 0.4f),
            density = density.density,
        )
    }
}

private fun resultName(state: QuickAddUiState): String? =
    if (state.type == TransactionType.TRANSFER) null else state.categories.firstOrNull { it.id == state.categoryId }?.name

/** “已记到 午餐”“已记为转账”“已忽略”。 */
@Composable
internal fun resultSentence(state: QuickAddUiState, isIgnored: Boolean, name: String? = resultName(state)): String = when {
    isIgnored -> stringResource(R.string.panel_ignored)
    name == null || resultName(state) == null -> stringResource(R.string.panel_recorded_transfer)
    else -> stringResource(R.string.capsule_recorded_to, name)
}

@Composable
internal fun rememberResultFace(state: QuickAddUiState, isIgnored: Boolean, maxWidth: Float): ResultFace {
    val colors = MaterialTheme.colorScheme
    val name = resultName(state).takeIf { !isIgnored }
    val sentence = resultSentence(state, isIgnored, NAME_MARK)
    val undo = stringResource(R.string.action_undo)
    val density = cappedDensity()
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val style = panelText(15)
    return remember(sentence, name, undo, density, style, maxWidth, colors) {
        fun measure(text: String, style: TextStyle, limit: Float = Float.MAX_VALUE) = TextPiece(
            measurer.measure(
                text, style, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false, density = density,
                constraints = Constraints(maxWidth = limit.coerceIn(0f, 100_000f).toInt()),
            ),
            with(density) { style.fontSize.toPx() },
        )
        val undoPiece = measure(undo, style.copy(fontWeight = FontWeight.SemiBold))
        val before = sentence.substringBefore(NAME_MARK)
        val after = sentence.substringAfter(NAME_MARK, "")
        // 行尾空格不计入文字宽度，另外补上。
        val fixed = listOf(before, after).filter { it.isNotEmpty() }.associateWith { measure(it.replace(' ', '\u00a0'), style) }
        val used = 48 * density.density + undoPiece.width + fixed.values.sumOf { it.width.toDouble() }.toFloat()
        val texts = buildList {
            fixed[before]?.let(::add)
            if (NAME_MARK in sentence) add(measure(name.orEmpty(), style, maxWidth - used))
            if (after.isNotEmpty()) fixed[after]?.let(::add)
        }
        ResultFace(texts, undoPiece, colors.inverseOnSurface, colors.inversePrimary, colors.inverseSurface, density.density)
    }
}

/** “¥”“1,234”“.50”。 */
internal fun amountParts(amountText: String, currency: String): List<String> {
    val minor = Money.parseToMinor(io.github.twc528491.betterledger.ui.transaction.AmountEntry.forSaving(amountText)) ?: 0L
    val text = Money.formatMinor(minor)
    return listOf(Money.symbolFor(currency), text.substringBefore('.'), "." + text.substringAfter('.', "00"))
}

@Composable
private fun cappedDensity(): Density {
    val density = LocalDensity.current
    return remember(density) { Density(density.density, min(density.fontScale, MAX_FONT_SCALE)) }
}

private const val NAME_MARK = "\u0001"

private val AttentionIcon by lazy {
    io.github.twc528491.betterledger.ui.common.lineIcon("Panel.attention", "M12 6v7.500M12 17.500v.01")
}
