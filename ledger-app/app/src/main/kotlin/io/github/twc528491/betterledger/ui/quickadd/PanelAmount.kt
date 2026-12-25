package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.transaction.AmountEntry
import io.github.twc528491.betterledger.util.Money
import kotlin.math.min

/**
 * 大金额一行，右侧是“原来 … 恢复”和账本。放不下时先换两行，再移到下面一行；
 * 一次输入里字号只减不增，不会随着位数来回跳。
 */
@Composable
internal fun PanelAmountRow(state: QuickAddUiState, view: PanelView, actions: QuickAddActions, stage: PanelStage, width: Dp) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val colors = MaterialTheme.colorScheme
    val isEditing = view.page == PanelPage.AMOUNT
    val isTyped = isEditing && !view.isAmountFresh
    val original = state.payment?.amount ?: 0L
    val current = Money.parseToMinor(AmountEntry.forSaving(state.amountText))
    val isChanged = current != original
    val originalText = stringResource(R.string.panel_original, Money.formatMinor(original))
    val restoreText = stringResource(R.string.panel_restore)
    val ledger = state.ledgers.firstOrNull { it.id == state.ledgerId }
    val showLedger = view.isFull && state.ledgers.size > 1 && !isEditing && ledger != null

    val sideStyle = panelText(13)
    val ledgerStyle = panelText(14)
    fun textWidth(text: String, style: TextStyle): Float = measurer.measure(text, style, maxLines = 1).size.width.toFloat()
    val ledgerWidth = if (showLedger) with(density) {
        (textWidth(ledger!!.name, ledgerStyle) + 26.dp.toPx()).coerceAtMost(width.toPx() * 0.36f)
    } else 0f

    val parts = if (isTyped) typedParts(state.amountText, state.baseCurrency) else amountParts(state.amountText, state.baseCurrency)
    val base = LedgerNumerals.of(MaterialTheme.typography.displayMedium)
        .copy(fontWeight = FontWeight.Light, letterSpacing = (-0.025).em)
    val centsScale = if (isTyped) 1f else 0.55f
    val gap = with(density) { 8.dp.toPx() }
    fun pieces(size: Float): List<TextPiece> = parts.mapIndexed { i, text ->
        val scale = when (i) {
            0 -> 0.5f
            1 -> 1f
            else -> centsScale
        }
        val fontSize = (size * scale).sp
        val style = base.copy(fontSize = fontSize, lineHeight = fontSize * 1.12f, letterSpacing = if (i == 0) 0.em else base.letterSpacing)
        TextPiece(measurer.measure(text, style, maxLines = 1, softWrap = false), with(density) { fontSize.toPx() })
    }
    val available = with(density) { (width - 64.dp).toPx() } - ledgerWidth
    val largest = 52f * min(density.fontScale, 1.15f) / density.fontScale
    // 一次输入里字号与“恢复”的位置只往一个方向变。
    val limits = remember(view.page, density) { AmountLimits() }
    val fit = remember(parts, largest, available, centsScale, density) {
        val natural = pieces(largest)
        val total = natural.sumOf { it.width.toDouble() }.toFloat() + gap
        limits.scale = min(limits.scale, min(1f, available / total))
        pieces(largest * limits.scale)
    }
    val figureWidth = fit.sumOf { it.width.toDouble() }.toFloat() + gap
    val room = available - figureWidth
    val inline = textWidth("$originalText  $restoreText", sideStyle)
    val stacked = maxOf(textWidth(originalText, sideStyle), textWidth(restoreText, sideStyle))
    limits.level = maxOf(limits.level, if (!isChanged) 0 else if (showLedger || room < stacked) 2 else if (room < inline) 1 else 0)

    Row(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        val described = stringResource(
            R.string.panel_amount_cd, Money.formatWithCurrency(current ?: 0L, state.baseCurrency),
        )
        val origin = remember { arrayOf(Offset.Zero) }
        fun publish() {
            val top = origin[0]
            val whole = fit[1]
            val baseline = top.y + with(density) { 34.dp.toPx() } - whole.layout.size.height / 2f + whole.baseline
            var x = top.x
            val list = fit.mapIndexed { i, piece ->
                PieceGeometry(x + piece.width / 2, baseline, piece.fontSize, piece.width)
                    .also { x += piece.width + if (i == 0) gap else 0f }
            }
            stage.panelAmount = AmountGeometry(list[0], list[1], list[2])
        }
        publish()
        DisposableEffect(stage) { onDispose { stage.panelAmount = null } }
        val caret = if (isTyped) rememberCaretAlpha() else null
        Box(
            Modifier
                .stageBlock(stage, "amount", BlockArea.TOP)
                .testTag(QuickAddTestTags.AMOUNT)
                .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) {
                    if (view.page == PanelPage.AMOUNT) leaveAmount(view, actions) else view.openPage(PanelPage.AMOUNT)
                }
                .semantics { contentDescription = described }
                .width(with(density) { figureWidth.toDp() })
                .height(68.dp)
                .onGloballyPositioned {
                    origin[0] = it.restBounds().topLeft
                    publish()
                }
                .drawBehind {
                    stage.tick.longValue
                    val geometry = stage.panelAmount ?: return@drawBehind
                    val moving = stage.frame?.amount
                    if (isEditing && !isTyped) {
                        val left = geometry.whole.centerX - geometry.whole.width / 2 - origin[0].x - 4.dp.toPx()
                        val h = geometry.whole.fontSize * 1.12f
                        drawRoundRect(
                            colors.primaryContainer, Offset(left, size.height / 2 - h / 2),
                            Size(size.width - left + 4.dp.toPx(), h), CornerRadius(8.dp.toPx()),
                            alpha = if (moving == null) 1f else PanelMotion.window(stage.q, 0.85f, 1f),
                        )
                    }
                    fit.forEachIndexed { i, piece ->
                        val color = if (i == 2 && !isTyped) colors.onSurfaceVariant else colors.onSurface
                        val rest = geometry[i]
                        val m = moving?.get(i)
                        with(piece) {
                            if (m == null) draw(color, 1f, rest.centerX - origin[0].x, rest.baseline - origin[0].y)
                                else draw(color, m.thinAlpha, m.centerX - origin[0].x, m.baseline - origin[0].y, m.fontSize)
                        }
                    }
                    if (caret != null) {
                        val h = geometry.whole.fontSize * 0.8f
                        drawRect(
                            colors.primary, Offset(size.width + 4.dp.toPx(), size.height / 2 - h / 2), Size(2.dp.toPx(), h),
                            alpha = caret.value,
                        )
                    }
                },
        )
        Spacer(Modifier.weight(1f))
        if (isChanged && limits.level < 2) {
            RestoreButton(Money.formatMinor(original), originalText, restoreText, limits.level == 1, actions, view, stage, Modifier.stageBlock(stage, "restore", BlockArea.TOP).height(56.dp))
        }
        if (showLedger) {
            val label = stringResource(R.string.panel_ledger_cd, ledger!!.name)
            Row(
                Modifier
                    .stageBlock(stage, "ledger", BlockArea.TOP)
                    .offset(x = 4.dp)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) {
                        if (view.page == PanelPage.LEDGERS) view.back() else view.openPage(PanelPage.LEDGERS)
                    }
                    .semantics(mergeDescendants = true) { contentDescription = label }
                    .testTag(QuickAddTestTags.LEDGER)
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    ledger.name, Modifier.weight(1f, fill = false), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = panelText(14, color = colors.onSurfaceVariant),
                )
                Icon(LedgerIcons.ChevronDown, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
    if (isChanged && limits.level == 2 && view.page != PanelPage.TEXT) {
        RestoreButton(
            Money.formatMinor(original), originalText, restoreText, false, actions, view, stage,
            Modifier.stageBlock(stage, "restore-below", BlockArea.TOP).height(36.dp).padding(horizontal = 24.dp),
        )
    }
}

private class AmountLimits {
    var scale = 1f
    var level = 0
}

@Composable
private fun RestoreButton(
    amount: String,
    original: String,
    restore: String,
    isStacked: Boolean,
    actions: QuickAddActions,
    view: PanelView,
    stage: PanelStage,
    modifier: Modifier,
) {
    val described = stringResource(R.string.panel_restore_cd, amount)
    val muted = panelText(13, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val accent = panelText(13, FontWeight.SemiBold, MaterialTheme.colorScheme.primary)
    val click = modifier
        .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) {
            view.isAmountFresh = true
            actions.restoreAmount()
        }
        .semantics(mergeDescendants = true) { contentDescription = described }
        .testTag(QuickAddTestTags.RESTORE)
    if (isStacked) {
        Column(click, Arrangement.Center, Alignment.End) {
            Text(original, style = muted, maxLines = 1)
            Text(restore, style = accent, maxLines = 1)
        }
    } else {
        Row(click, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(original, style = muted, maxLines = 1)
            Text(restore, style = accent, maxLines = 1)
        }
    }
}

/** 光标一秒闪一次。 */
@Composable
private fun rememberCaretAlpha(): State<Float> = rememberInfiniteTransition(label = "caret").animateFloat(
    initialValue = 1f, targetValue = 0f,
    animationSpec = infiniteRepeatable(tween(550, easing = { if (it < 0.9f) 0f else LinearEasing.transform((it - 0.9f) * 10) }), RepeatMode.Reverse),
    label = "caret",
)

/** 正在输入时照原样显示，不补小数。 */
private fun typedParts(raw: String, currency: String): List<String> {
    val whole = raw.substringBefore('.').ifEmpty { "0" }.reversed().chunked(3).joinToString(",").reversed()
    return listOf(Money.symbolFor(currency), whole, if ('.' in raw) "." + raw.substringAfter('.') else "")
}

/** 离开键盘：补齐两位小数；清空或为 0 时恢复原来的金额。 */
internal fun leaveAmount(view: PanelView, actions: QuickAddActions) {
    if (view.page != PanelPage.AMOUNT) return
    settleAmount(view, actions)
    view.back()
}

/** 按下数字键盘上的一个键；刚打开时第一个数字替换整个金额。已经离开键盘、界面还没换过来时按下的不算。 */
internal fun pressAmount(view: PanelView, actions: QuickAddActions, key: String) {
    if (view.page != PanelPage.AMOUNT) return
    val next = when {
        !view.isAmountFresh -> AmountEntry.press(actions.current.amountText, key)
        key == AmountEntry.BACKSPACE -> ""
        else -> AmountEntry.press("", key)
    }
    view.isAmountFresh = false
    actions.setAmountText(next)
}

/** 只整理金额，不换页：收起面板时用，免得边缩边换内容。再展开时重新输入，见 [PanelView.isAmountFresh]。 */
internal fun settleAmount(view: PanelView, actions: QuickAddActions) {
    if (view.page != PanelPage.AMOUNT || view.isAmountFresh) return
    val state = actions.current
    val minor = Money.parseToMinor(AmountEntry.forSaving(state.amountText))
    when {
        minor == null || minor <= 0L || minor == state.payment?.amount -> actions.restoreAmount()
        else -> actions.setAmountText(AmountEntry.fromStored(Money.formatMinor(minor)))
    }
}
