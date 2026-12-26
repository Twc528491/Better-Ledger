package io.github.twc528491.betterledger.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 带图标的胶囊里，文字以外占的宽度。 */
val ChipIconSpace = (12 + 17 + 6 + 13 + 2).dp

/** 胶囊标签的点按反馈：单选、多选，或只是一个按钮。 */
enum class ChipRole { SINGLE, MULTI, BUTTON }

private val ChipShape = RoundedCornerShape(18.dp)

/**
 * 胶囊标签：选中为浅主题色底 + 主题色字。外形高 36dp，点按区 48dp，因此换行排列时上下不用再加间距。
 * [leading] 为 26dp 的圆标；[outlined] 用于“添加”这类按钮。
 */
@Composable
fun ChoiceChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    role: ChipRole = ChipRole.SINGLE,
    leading: (@Composable () -> Unit)? = null,
    icon: ImageVector? = null,
    outlined: Boolean = false,
    /** 等宽排列时文字居中并撑满。 */
    fill: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val content = when {
        selected -> colors.onPrimaryContainer
        outlined -> colors.primary
        else -> colors.onSurface
    }
    Box(
        modifier
            .clip(ChipShape)
            .then(
                when (role) {
                    ChipRole.SINGLE -> Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
                    ChipRole.MULTI -> Modifier.toggleable(selected, role = Role.Checkbox, onValueChange = { onClick() })
                    ChipRole.BUTTON -> Modifier.clickable(role = Role.Button, onClick = onClick)
                },
            )
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = fill,
    ) {
        Row(
            Modifier
                .heightIn(min = 36.dp)
                .widthIn(min = 48.dp)
                .then(
                    if (outlined) Modifier.border(1.dp, colors.outlineVariant, ChipShape)
                    else Modifier.background(if (selected) colors.primaryContainer else fillColor(), ChipShape),
                )
                .padding(start = if (leading != null) 5.dp else 12.dp, end = 13.dp, top = 5.dp, bottom = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            icon?.let { Icon(it, null, Modifier.size(17.dp), tint = content) }
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 深色下圆标与胶囊底色接近，未选中时也直接使用分类色。 */
@Composable
fun CategoryChipBadge(name: String, type: io.github.twc528491.betterledger.domain.model.CategoryType, id: String, iconKey: String?) =
    TonalIconBadge(
        icon = CategoryVisuals.iconFor(name, type, iconKey),
        background = categoryTone(id).badge,
        tint = categoryTone(id).icon,
        contentDescription = null,
        sizeDp = 26,
    )
