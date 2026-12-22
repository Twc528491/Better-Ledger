package io.github.twc528491.betterledger.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.AccountWithBalance
import io.github.twc528491.betterledger.ui.common.ShrinkingAmount
import io.github.twc528491.betterledger.ui.common.accountTypeLabel
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.theme.LocalPlaneTones
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.ui.theme.PlaneTones
import kotlin.math.abs

/** 资产、负债两组里较大的一组铺满的高度；每块不低于 [MIN_BLOCK]。 */
private val PLANE_HEIGHT = 395.dp
private val MIN_BLOCK = 48.dp

/** 账户块的高度：与余额成正比，资产和负债用同一个比例。 */
internal fun accountBlockHeight(balance: Long, scaleTotal: Long): Dp =
    if (scaleTotal <= 0L) MIN_BLOCK else (PLANE_HEIGHT * (abs(balance).toDouble() / scaleTotal).toFloat()).coerceAtLeast(MIN_BLOCK)

/** “面”风格的账户列表：余额越大色块越高、颜色越深；负债是斜纹。 */
internal fun LazyListScope.accountBlocks(
    assets: List<AccountWithBalance>,
    liabilities: List<AccountWithBalance>,
    onOpen: (AccountWithBalance) -> Unit,
) {
    val assetTotal = assets.sumOf { it.balance }
    val liabilityTotal = -liabilities.sumOf { it.balance }
    val scale = maxOf(assetTotal, liabilityTotal)
    itemsIndexed(assets.sortedByDescending { it.balance }, key = { _, it -> it.account.id }) { index, awb ->
        val color = LocalPlaneTones.current.shade(index)
        AccountBlock(
            awb, amountText(awb.balance), sharePercent(awb.balance, assetTotal), accountBlockHeight(awb.balance, scale),
            PlaneTones.textOn(color), Color.Transparent, Modifier.background(color),
        ) { onOpen(awb) }
    }
    itemsIndexed(liabilities.sortedBy { it.balance }, key = { _, it -> it.account.id }) { _, awb ->
        AccountBlock(
            awb, amountText(-awb.balance), sharePercent(-awb.balance, liabilityTotal), accountBlockHeight(awb.balance, scale),
            MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.background,
            Modifier.hatched(fillColor(), MaterialTheme.colorScheme.background),
        ) { onOpen(awb) }
    }
}

private fun sharePercent(part: Long, total: Long): Int = if (total <= 0L) 0 else Math.round(part * 100.0 / total).toInt()

@Composable
private fun AccountBlock(
    awb: AccountWithBalance,
    amount: String,
    percent: Int,
    height: Dp,
    textColor: Color,
    labelBackground: Color,
    surface: Modifier,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.account_row_cd, awb.account.name, accountTypeLabel(awb.account.type), amount) +
        stringResource(R.string.account_row_share_cd, percent)
    val tall = height >= 100.dp
    val label = Modifier.background(labelBackground, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 2.dp)
    Row(
        Modifier
            .padding(bottom = 2.dp)
            .fillMaxWidth()
            .height(height)
            .then(surface)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = PageMargin - 8.dp, vertical = if (tall) 12.dp else 0.dp),
        verticalAlignment = if (tall) Alignment.Top else Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                awb.account.name, label, style = MaterialTheme.typography.bodyLarge, color = textColor,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        ShrinkingAmount(amount, textColor, if (tall) 24.sp else 18.sp, label)
    }
}

/** 45° 斜纹，两种颜色各占一半。 */
private fun Modifier.hatched(stripe: Color, base: Color): Modifier = drawWithCache {
    val period = 12.dp.toPx() / 1.41421f
    val brush = Brush.linearGradient(
        0f to stripe, 0.5f to stripe, 0.5f to base, 1f to base,
        start = Offset.Zero, end = Offset(period, period), tileMode = TileMode.Repeated,
    )
    onDrawBehind { drawRect(brush) }
}
