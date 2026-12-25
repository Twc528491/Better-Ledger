package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals

/** 面板里的文字：字号按设计稿，行高紧凑，数字等宽。 */
@Composable
internal fun panelText(
    size: Int,
    weight: FontWeight = FontWeight.Normal,
    color: Color = MaterialTheme.colorScheme.onSurface,
): TextStyle = LedgerNumerals.of(MaterialTheme.typography.bodyMedium)
    .copy(fontSize = size.sp, lineHeight = (size * 1.35f).sp, fontWeight = weight, color = color)

/** 随字号变化的高度：[base] 为固定部分，[perScale] 乘以字体缩放。 */
@Composable
internal fun scaledDp(base: Float, perScale: Float): Dp = (base + perScale * LocalDensity.current.fontScale).dp

/** 账户、二级分类、标签等可选项：触摸高 44，选中时浅底主题色。[filled] 为平时也有底色的标签。 */
@Composable
internal fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    padding: Dp = 12.dp,
    filled: Boolean = false,
    multiple: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        when {
            selected -> colors.primaryContainer
            filled -> colors.surfaceVariant
            else -> colors.primaryContainer.copy(alpha = 0f)
        },
        tween(160), label = "pill",
    )
    val interaction = remember { MutableInteractionSource() }
    val click = if (multiple) {
        Modifier.toggleable(selected, interaction, null, enabled, Role.Checkbox) { onClick() }
    } else {
        Modifier.selectable(selected, interaction, null, enabled, Role.RadioButton, onClick)
    }
    Box(modifier.heightIn(min = if (filled) 48.dp else 44.dp).then(click), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier
                .height(if (filled) scaledDp(26f, 12f) else scaledDp(22f, 12f))
                .background(background, RoundedCornerShape(50))
                .padding(horizontal = padding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = panelText(
                    15,
                    if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    if (selected) colors.onPrimaryContainer else colors.onSurface,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
