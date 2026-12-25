package io.github.twc528491.betterledger.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/**
 * 可选中的分类圆标：平时是分类自己的浅底彩色图标，选中时主题色的圆从中心长满。
 * [iconSize] 缺省与其他圆标同一比例。
 */
@Composable
internal fun CategoryDot(
    icon: ImageVector,
    background: Color,
    tint: Color,
    selected: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    iconSize: Dp = (size * 0.55f).coerceAtLeast(16.dp),
) {
    val scale by animateFloatAsState(if (selected) 1f else 0.5f, tween(200, easing = SelectEasing), label = "dot-scale")
    val alpha by animateFloatAsState(if (selected) 1f else 0f, tween(140), label = "dot-alpha")
    val iconColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else tint, tween(140), label = "dot-icon",
    )
    Box(modifier.size(size).background(background, CircleShape), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
        Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize), tint = iconColor)
    }
}

private val SelectEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
