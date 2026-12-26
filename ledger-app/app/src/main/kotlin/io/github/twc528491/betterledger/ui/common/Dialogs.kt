package io.github.twc528491.betterledger.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.twc528491.betterledger.R
import kotlinx.coroutines.launch

/**
 * 左右等宽的两个按钮：左边次要、右边主要；任何一个写不下时改成上下排，主要的在上。
 */
@Composable
fun PairedButtons(modifier: Modifier = Modifier, secondary: @Composable () -> Unit, primary: @Composable () -> Unit) {
    Layout(
        contents = listOf(secondary, primary),
        modifier = modifier.fillMaxWidth(),
    ) { (second, first), constraints ->
        val gap = 12.dp.roundToPx()
        val width = constraints.maxWidth
        val half = (width - gap) / 2
        val left = second.first()
        val right = first.first()
        val sideBySide = left.maxIntrinsicWidth(Constraints.Infinity) <= half && right.maxIntrinsicWidth(Constraints.Infinity) <= half
        if (sideBySide) {
            val height = maxOf(left.maxIntrinsicHeight(half), right.maxIntrinsicHeight(half), 48.dp.roundToPx())
            val box = Constraints.fixed(half, height)
            val a = left.measure(box)
            val b = right.measure(box)
            layout(width, height) {
                a.placeRelative(0, 0)
                b.placeRelative(half + gap, 0)
            }
        } else {
            val box = Constraints(minWidth = width, maxWidth = width, minHeight = 48.dp.roundToPx())
            val b = right.measure(box)
            val a = left.measure(box)
            val space = 8.dp.roundToPx()
            layout(width, a.height + b.height + space) {
                b.placeRelative(0, 0)
                a.placeRelative(0, b.height + space)
            }
        }
    }
}

/** 次要按钮：填充块底色；[danger] 时是红字，点了还要再确认。 */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) =
    PillButton(
        text, onClick, modifier, enabled, fillColor(),
        if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )

/** 不能恢复的操作：红色实底白字。 */
@Composable
fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    PillButton(text, onClick, modifier, enabled, dangerColor(), Color.White)

/** 墨色主按钮。 */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) = PillButton(
    text, onClick, modifier, enabled, MaterialTheme.colorScheme.inverseSurface, MaterialTheme.colorScheme.inverseOnSurface,
)

@Composable
private fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, container: Color, content: Color) = Button(
    onClick = onClick,
    modifier = modifier.heightIn(min = 48.dp),
    enabled = enabled,
    colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
) {
    Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
}

/**
 * 确认框：标题是“动作 + 对象？”，正文写后果，按钮就是动作本身。
 * [confirmLabel] 为 null 时只有一个“好的”（只说明原因），[dismissLabel] 也为 null 时没有按钮。
 * [working] 时不能关闭也不能重复点；[closeOnOutside] 为 false 时只能点按钮关闭。
 */
@Composable
fun LedgerConfirmDialog(
    title: String,
    onDismiss: () -> Unit,
    text: String? = null,
    confirmLabel: String? = null,
    onConfirm: () -> Unit = {},
    dismissLabel: String? = stringResource(if (confirmLabel == null) R.string.action_ok else R.string.action_cancel),
    danger: Boolean = true,
    confirmEnabled: Boolean = true,
    working: Boolean = false,
    closeOnOutside: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = { if (!working && closeOnOutside) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp).widthIn(max = 420.dp).fillMaxWidth()
                .semantics { paneTitle = title },
            shape = RoundedCornerShape(28.dp),
            color = cardColor(),
        ) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp)) {
                Text(
                    title,
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 25.sp),
                )
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (text != null) {
                        Text(
                            text,
                            Modifier.padding(top = 10.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 23.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    content?.invoke(this)
                }
                if (confirmLabel == null) {
                    if (dismissLabel != null) {
                        SecondaryButton(dismissLabel, onDismiss, Modifier.fillMaxWidth().padding(top = 20.dp), enabled = !working)
                    }
                } else {
                    PairedButtons(
                        Modifier.padding(top = 20.dp),
                        secondary = { SecondaryButton(dismissLabel.orEmpty(), onDismiss, enabled = !working) },
                        primary = {
                            if (danger) DangerButton(confirmLabel, onConfirm, enabled = confirmEnabled && !working)
                            else PrimaryButton(confirmLabel, onConfirm, enabled = confirmEnabled && !working)
                        },
                    )
                }
            }
        }
    }
}

/** 操作面板里的一项；危险项红色、放最后。 */
data class SheetAction(
    val icon: ImageVector,
    val label: String,
    val danger: Boolean = false,
    val chevron: Boolean = false,
    val onClick: () -> Unit,
)

/** 没有可编辑内容的对象（回收站账单、备份文件、保存位置）点开的操作面板：标题是对象名，每行图标 + 文字。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String, onDismiss: () -> Unit, actions: List<SheetAction>, subtitle: String? = null, footer: String? = null) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, dragHandle = { SheetDragHandle() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text(
                title,
                Modifier.padding(horizontal = 24.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.padding(top = 8.dp)) {
                actions.forEach { action ->
                    val color = if (action.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    PageRow(
                        title = action.label,
                        titleColor = color,
                        leading = { RowIcon(action.icon, color) },
                        chevron = action.chevron,
                        onClick = {
                            // 先收起面板再执行：后面可能接着打开确认框或系统页面。
                            if (!closing) {
                                closing = true
                                scope.launch {
                                    state.hideFully()
                                    onDismiss()
                                    action.onClick()
                                }
                            }
                        },
                    )
                }
            }
            if (footer != null) PageHint(footer)
        }
    }
}

/** 确认框里的勾选行，整行可点。 */
@Composable
fun CheckRow(text: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(text, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp))
    }
}
