package io.github.twc528491.betterledger.ui.transaction

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals

/**
 * 金额数字键盘，“记一笔”与付款面板共用。数字键不画底色；右上角一个文字键，下面三行是墨色大按钮。
 * 按键由 [AmountEntry.press] 解释；长按退格清空。
 */
@Composable
internal fun AmountKeypad(
    keyHeight: Dp,
    onKey: (String) -> Unit,
    cornerLabel: String,
    cornerColor: Color,
    onCorner: () -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionEnabled: Boolean = true,
    actionModifier: Modifier = Modifier,
    /** 传入时大按钮由调用方绘制（付款面板要把它变形成结果胶囊）。 */
    action: (@Composable (Modifier) -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth()) {
        Column(Modifier.weight(3f)) {
            listOf(
                listOf("1", "2", "3"), listOf("4", "5", "6"),
                listOf("7", "8", "9"), listOf(".", "0", AmountEntry.BACKSPACE),
            ).forEach { keys ->
                Row {
                    keys.forEach { key ->
                        val isBackspace = key == AmountEntry.BACKSPACE
                        KeyCap(
                            Modifier.weight(1f).height(keyHeight),
                            onClick = { onKey(key) },
                            onLongClick = if (isBackspace) ({ onKey(AmountEntry.CLEAR) }) else null,
                        ) {
                            if (isBackspace) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.Backspace,
                                    contentDescription = stringResource(R.string.add_key_backspace),
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Text(
                                    key, style = LedgerNumerals.of(MaterialTheme.typography.titleLarge), fontSize = 24.sp,
                                    fontWeight = FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1f)) {
            KeyCap(Modifier.fillMaxWidth().height(keyHeight), onClick = onCorner) {
                Text(cornerLabel, style = MaterialTheme.typography.bodyLarge, color = cornerColor, maxLines = 1)
            }
            val area = Modifier.fillMaxWidth().height(keyHeight * 3).padding(4.dp)
            if (action != null) action(area) else KeypadAction(actionLabel, actionEnabled, onAction, area.then(actionModifier))
        }
    }
}

@Composable
private fun KeypadAction(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(28.dp),
        color = if (enabled) colors.inverseSurface else fillColor(),
        contentColor = if (enabled) colors.inverseOnSurface else colors.onSurfaceVariant,
        modifier = modifier,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                label, style = MaterialTheme.typography.titleMedium, fontSize = 18.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun KeyCap(modifier: Modifier, onClick: () -> Unit, onLongClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(18.dp)).combinedClickable(
            role = Role.Button,
            onLongClickLabel = onLongClick?.let { stringResource(R.string.add_key_clear) },
            onLongClick = onLongClick,
            hapticFeedbackEnabled = false,
            onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
    ) { content() }
}
