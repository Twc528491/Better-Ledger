package io.github.twc528491.betterledger.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.util.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** 界面上的负号统一用 U+2212，与数字等宽、不会像连字符那样过短。 */
const val MINUS = "\u2212"

/** 数字、图形切换时的过渡时长；系统关闭动画时 Compose 会直接跳到终值。 */
const val FIGURE_TRANSITION_MS = 260

/** 不带币种符号的金额：负数写“−”，正数按需写“+”，零不带符号。 */
fun amountText(minor: Long, explicitPlus: Boolean = false): String {
    val body = Money.formatSignedMinor(minor).removePrefix("-")
    return when {
        minor < 0 -> MINUS + body
        minor > 0 && explicitPlus -> "+$body"
        else -> body
    }
}

/** 设置过的整数金额（预算）：“7,000”；有角分时照常写“7,000.50”。 */
fun wholeAmountText(minor: Long): String = amountText(minor).removeSuffix(".00")

/** 交易明细的金额：支出“−20.50”，收入“+8,200.00”，转账不带符号（另配双向箭头）。 */
fun transactionAmountText(type: TransactionType, amount: Long): String = when (type) {
    TransactionType.EXPENSE -> amountText(-amount)
    TransactionType.INCOME -> amountText(amount, explicitPlus = true)
    TransactionType.TRANSFER -> amountText(amount)
}

/** 数值变化时平滑过渡到 [target]；[animate] 为 false（拖动跟手）时直接等于它。结束时必为原值。 */
@Composable
fun animatedMinor(target: Long, animate: Boolean = true): Long {
    var from by remember { mutableLongStateOf(target) }
    var to by remember { mutableLongStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target, animate) {
        if (!animate) {
            from = target
            to = target
            progress.snapTo(1f)
        } else if (target != to) {
            from = between(from, to, progress.value)
            to = target
            progress.snapTo(0f)
            progress.animateTo(1f, tween(FIGURE_TRANSITION_MS, easing = FastOutSlowInEasing))
        }
    }
    return if (animate) between(from, to, progress.value) else target
}

private fun between(from: Long, to: Long, fraction: Float): Long =
    if (fraction >= 1f) to else from + ((to - from).toDouble() * fraction).roundToLong()

/**
 * 页面主数字：细字重、等宽数字，币种符号减半，小数更小更浅；放不下时整体等比缩小，不换行、不截断。
 * [spoken] 为读屏文字，缺省读金额本身。
 */
@Composable
fun BigAmount(
    minor: Long,
    currency: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 60.sp,
    spoken: String? = null,
    centered: Boolean = false,
    weight: FontWeight = FontWeight.Light,
    color: Color = MaterialTheme.colorScheme.onSurface,
    mutedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val text = Money.formatMinor(abs(minor))
    val annotated = bigAmountText(
        symbol = (if (minor < 0) MINUS else "") + Money.symbolFor(currency),
        whole = text.substringBefore('.'),
        fraction = "." + text.substringAfter('.'),
        muted = mutedColor,
    )
    val description = spoken ?: signedMoney(minor, currency)
    ShrinkToFit(
        annotated,
        fontSize,
        modifier.clearAndSetSemantics { contentDescription = description },
        centered = centered,
        weight = weight,
        color = color,
    )
}

internal fun bigAmountText(symbol: String, whole: String, fraction: String, muted: Color): AnnotatedString =
    buildAnnotatedString {
        withStyle(SpanStyle(fontSize = 0.5.em, letterSpacing = 0.em)) { append(symbol) }
        withStyle(SpanStyle(fontSize = 0.12.em)) { append("\u00A0") }
        append(whole)
        withStyle(SpanStyle(fontSize = 0.47.em, letterSpacing = (-0.01).em, color = muted)) { append(fraction) }
    }

/** 单行大字：按可用宽度等比缩小；[reserve] 为右侧要留出的宽度（如光标）。 */
@Composable
internal fun ShrinkToFit(
    text: AnnotatedString,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    reservePx: Int = 0,
    weight: FontWeight = FontWeight.Light,
    color: Color = MaterialTheme.colorScheme.onSurface,
    trailing: @Composable (TextUnit) -> Unit = {},
) {
    val measurer = rememberTextMeasurer()
    val base = LedgerNumerals.of(MaterialTheme.typography.displayLarge).copy(
        color = color,
        fontWeight = weight,
        letterSpacing = (-0.025).em,
    )
    fun styleAt(size: TextUnit): TextStyle = base.copy(fontSize = size, lineHeight = size * 1.15f)
    BoxWithConstraints(modifier, contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
        val available = (constraints.maxWidth - reservePx).coerceAtLeast(1)
        val natural = remember(text, base, fontSize, measurer) {
            measurer.measure(text, styleAt(fontSize), softWrap = false, maxLines = 1).size.width
        }
        // 多留 1%：缩小后字距取整可能比等比值略宽。
        val size = if (natural <= available) fontSize else fontSize * (available * 0.99f / natural)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = styleAt(size),
                // 缩小时行高不变，页面不会因为数字变长而上下跳动。
                modifier = Modifier.heightIn(min = with(androidx.compose.ui.platform.LocalDensity.current) { (fontSize * 1.15f).toDp() }),
                softWrap = false,
                maxLines = 1,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            )
            trailing(size)
        }
    }
}

/** 变化量表示的是什么：决定增加算好还是坏。 */
enum class DeltaMeaning { SPENDING, WEALTH }

/** 变化百分比：一位小数，一千以上不带小数；基数为 0 时没有百分比。 */
internal fun deltaPercentText(current: Long, base: Long, locale: Locale): String? {
    if (base == 0L) return null
    val percent = BigDecimal.valueOf(current).subtract(BigDecimal.valueOf(base)).abs()
        .multiply(BigDecimal(100)).divide(BigDecimal.valueOf(base).abs(), 1, RoundingMode.HALF_UP)
    val pattern = if (percent >= BigDecimal(1000)) "%,.0f%%" else "%.1f%%"
    return String.format(locale, pattern, percent)
}

/**
 * 全应用唯一的变化量组件：↗ / ↘ + 金额 + 百分比；没有变化时为一条短横线。
 * [base] 为 null（没有可比数据）时什么都不显示。屏幕上不用文字描述趋势，文字只给读屏用（[comparedTo] 如“上月同期”）。
 */
@Composable
fun DeltaText(
    current: Long,
    base: Long?,
    meaning: DeltaMeaning,
    comparedTo: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (base == null) return
    val delta = current - base
    val color = when {
        delta == 0L -> MaterialTheme.colorScheme.onSurfaceVariant
        (delta > 0) == (meaning == DeltaMeaning.WEALTH) -> incomeColor()
        else -> overspendColor()
    }
    val amount = amountText(abs(delta))
    val spoken = when {
        delta == 0L -> androidx.compose.ui.res.stringResource(io.github.twc528491.betterledger.R.string.delta_same_cd, comparedTo)
        delta > 0L -> androidx.compose.ui.res.stringResource(io.github.twc528491.betterledger.R.string.delta_more_cd, comparedTo, amount)
        else -> androidx.compose.ui.res.stringResource(io.github.twc528491.betterledger.R.string.delta_less_cd, comparedTo, amount)
    }
    val style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium).copy(fontSize = if (compact) 12.sp else 14.sp, color = color)
    Row(
        modifier = modifier
            .heightIn(min = if (compact) 16.dp else 20.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when {
                delta == 0L -> LedgerIcons.Flat
                delta > 0L -> LedgerIcons.Up
                else -> LedgerIcons.Down
            },
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(if (compact) 14.dp else 16.dp),
        )
        if (delta != 0L) {
            Spacer(Modifier.width(2.dp))
            Text(amount, style = style, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            val percent = deltaPercentText(current, base, Locale.US)
            if (percent != null && !compact) {
                Spacer(Modifier.width(10.dp))
                Text(percent, style = style, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** 汇总栏的一格：小标签 + 金额；金额放不下时缩小字号，不截断。 */
@Composable
fun SummaryFigure(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    alignment: Alignment.Horizontal = Alignment.Start,
    valueSize: TextUnit = 16.sp,
) {
    Column(modifier, horizontalAlignment = alignment) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ShrinkingAmount(value, valueColor, valueSize)
    }
}

/** 单行金额：放不下时缩小字号。 */
@Composable
fun ShrinkingAmount(
    value: String,
    color: Color,
    size: TextUnit = 16.sp,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Medium,
) {
    BasicText(
        value,
        modifier = modifier,
        style = LedgerNumerals.of(MaterialTheme.typography.bodyLarge).copy(color = color, fontWeight = weight, fontSize = size),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = size, stepSize = 0.5.sp),
    )
}
