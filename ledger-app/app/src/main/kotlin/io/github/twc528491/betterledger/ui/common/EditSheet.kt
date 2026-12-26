package io.github.twc528491.betterledger.ui.common

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 收起到底；被手势打断也算完成，只有界面已经离开时才抛出取消。 */
@OptIn(ExperimentalMaterial3Api::class)
internal suspend fun SheetState.hideFully() {
    try {
        hide()
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
    }
}

/** 收起键盘并取消输入焦点；打开选择面板、日期滚轮、另一个编辑面板之前调用。要在面板内容里取得。 */
@Composable
fun rememberHideKeyboard(): () -> Unit {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return remember(focus, keyboard) {
        {
            focus.clearFocus()
            keyboard?.hide()
        }
    }
}

/** 编辑面板的关闭规则：有没有未保存的修改、是否正在保存。 */
@Stable
class EditSheetState internal constructor() {
    internal var dirty by mutableStateOf(false)
    internal var busy by mutableStateOf(false)
    internal var closing by mutableStateOf(false)
    internal var discardThen by mutableStateOf<(() -> Unit)?>(null)

    /** 面板可以被点外面或下拖收起：没改过、也没在保存。 */
    internal val mayHide: Boolean get() = closing || (!dirty && !busy)

    /** 保存或立即执行的操作成功后，收起面板。 */
    fun close() {
        closing = true
    }

    /** 离开面板去做别的（归档、合并、切换、编辑另一项）：有未保存的修改时先问是否放弃。 */
    fun leave(then: () -> Unit) {
        if (busy || closing) return
        if (dirty) discardThen = then else then()
    }
}

@Composable
fun rememberEditSheetState(key: Any? = null): EditSheetState = remember(key) { EditSheetState() }

/** 面板右上角的操作，立即执行。删除为红色；归档等先问是否放弃未保存的修改（[discardFirst]）。 */
class SheetHeaderAction(val label: String, val danger: Boolean, val discardFirst: Boolean = !danger, val onClick: () -> Unit)

/**
 * 编辑面板：左上标题，右上“删除 / 归档”，中间是可滚动的字段，底部整宽的墨色主按钮。
 *
 * 只有字段跟着“保存”走。[dirty] 时点外面、下拖都不关闭，返回键和读屏的“关闭”先问是否放弃；
 * [busy]（保存中）时一律不能关闭，也不能重复提交。内容放不下时按钮不再固定，跟着字段滚动。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSheet(
    title: String,
    dirty: Boolean,
    busy: Boolean,
    canSave: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    state: EditSheetState = rememberEditSheetState(),
    saveLabel: String = stringResource(R.string.action_save),
    action: SheetHeaderAction? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    SideEffect {
        state.dirty = dirty
        state.busy = busy
    }
    // 必须是固定不变的函数：换了函数，Material 会重建面板状态，面板就会重新弹一次。
    val context = LocalContext.current
    val confirm: (SheetValue) -> Boolean = remember(state) {
        val accessibility = context.getSystemService(AccessibilityManager::class.java)
        ({ value ->
            val allowed = value != SheetValue.Hidden || state.mayHide
            // 读屏的“关闭工作表”与点外面是 Material 的同一个回调：开着读屏时要询问，不能没有反应。
            if (!allowed && accessibility?.isTouchExplorationEnabled == true) state.leave { state.close() }
            allowed
        })
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = confirm)
    LaunchedEffect(state.closing) {
        if (state.closing) {
            sheet.hideFully()
            onDismiss()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        dragHandle = null,
        // Material 按返回时先收起面板再回调，来不及询问；改由内容里的 BackHandler 处理。
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        val requestClose = { state.leave { state.close() } }
        val hideKeyboard = rememberHideKeyboard()
        BackHandler(onBack = requestClose)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            var headerPx by remember { mutableIntStateOf(0) }
            var buttonPx by remember { mutableIntStateOf(0) }
            val available = maxHeight - WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val left = with(density) { available - headerPx.toDp() - buttonPx.toDp() }
            val pinned = left >= MIN_FIELDS_HEIGHT
            val saveButton: @Composable () -> Unit = {
                PrimaryButton(
                    saveLabel,
                    onClick = {
                        if (!state.busy && !state.closing) {
                            hideKeyboard()
                            onSave()
                        }
                    },
                    modifier = Modifier
                        .onSizeChanged { buttonPx = it.height }
                        .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp)
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    enabled = canSave && !busy,
                )
            }
            Column(Modifier.fillMaxWidth().heightIn(max = available)) {
                Column(Modifier.onSizeChanged { headerPx = it.height }) {
                    SheetHandle(requestClose, Modifier.align(Alignment.CenterHorizontally))
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 24.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            title,
                            Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (action != null) {
                            TextButton(
                                onClick = {
                                    if (!state.busy && !state.closing) {
                                        hideKeyboard()
                                        if (action.discardFirst) state.leave(action.onClick) else action.onClick()
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Text(
                                    action.label,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                    color = if (action.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp), content = content)
                    if (!pinned) saveButton()
                }
                if (pinned) saveButton()
            }
        }
        state.discardThen?.let { then ->
            LedgerConfirmDialog(
                title = stringResource(R.string.discard_title),
                confirmLabel = stringResource(R.string.discard_confirm),
                dismissLabel = stringResource(R.string.discard_keep),
                onConfirm = {
                    state.discardThen = null
                    then()
                },
                onDismiss = { state.discardThen = null },
            )
        }
    }
}

private val MIN_FIELDS_HEIGHT = 160.dp

/** 面板顶部的拖动条；读屏的“关闭”与返回键走同一个处理。 */
@Composable
private fun SheetHandle(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.action_close)
    Box(
        modifier
            .semantics(mergeDescendants = true) {
                contentDescription = label
                dismiss(label) {
                    onClose()
                    true
                }
            }
            .padding(top = 12.dp, bottom = 8.dp, start = 24.dp, end = 24.dp),
    ) {
        HandleBar()
    }
}

@Composable
private fun HandleBar() =
    Box(Modifier.size(width = 36.dp, height = 4.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))

/** 其他底部面板的拖动条，样子与编辑面板相同；读屏的“关闭”由 Material 处理。 */
@Composable
fun SheetDragHandle() {
    val label = stringResource(R.string.action_close)
    Box(Modifier.semantics { contentDescription = label }.padding(top = 12.dp, bottom = 12.dp, start = 24.dp, end = 24.dp)) { HandleBar() }
}

/** 底部面板的标题。 */
@Composable
fun SheetTitle(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.semantics { heading() },
    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
)

/** 字段上方的小标题；[trailing] 为右侧的补充说明（“可选多个”）。 */
@Composable
fun SheetLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) = Row(
    modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)
    Text(text, Modifier.weight(1f), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (trailing != null) Text(trailing, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** 填错的原因，写在那个字段下面。 */
@Composable
fun FieldError(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    Text(
        text,
        modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
        color = MaterialTheme.colorScheme.error,
    )
}

/** 面板里的单行输入框：标题在上，填充块底色，错误写在下面。 */
@Composable
fun SheetTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    placeholder: String? = null,
    autoFocus: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    /** 只读给读屏、不写在上方的标题：搜索框、面板里唯一的输入框。 */
    showLabel: Boolean = true,
    /** 大于 1 时为多行输入，回车换行。 */
    minLines: Int = 1,
) {
    val focus = remember { FocusRequester() }
    val hideKeyboard = rememberHideKeyboard()
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    val style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    Column(modifier) {
        if (showLabel) SheetLabel(label)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = minLines == 1,
            minLines = minLines,
            maxLines = if (minLines == 1) 1 else maxOf(minLines, 5),
            textStyle = style,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(
                capitalization = if (minLines > 1) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                keyboardType = keyboardType,
                imeAction = if (minLines > 1) ImeAction.Default else ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { hideKeyboard() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(fillColor(), RoundedCornerShape(14.dp))
                        .heightIn(min = 50.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = if (minLines > 1) Alignment.TopStart else Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(placeholder, style = style, color = MaterialTheme.colorScheme.outline, maxLines = 1)
                    }
                    inner()
                }
            },
        )
        FieldError(error)
    }
}

/** 面板里“名称 + 当前值”的一行，点了打开选择面板；行与行之间由 [SheetFieldDivider] 隔开。 */
@Composable
fun SheetPickerRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    error: String? = null,
) {
    val hideKeyboard = rememberHideKeyboard()
    val large = isLargeFont()
    val valueText: @Composable (Modifier, TextAlign) -> Unit = { modifier, align ->
        Text(
            value, modifier, style = MaterialTheme.typography.bodyLarge, color = valueColor, textAlign = align,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) {
                hideKeyboard()
                onClick()
            }
            .padding(vertical = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                Modifier.weight(1f).padding(end = 12.dp),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!large) {
                leading?.invoke()
                valueText(Modifier.padding(start = 8.dp).widthIn(max = 220.dp), TextAlign.End)
            }
            RowChevron()
        }
        if (large) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                leading?.invoke()
                valueText(Modifier.padding(start = if (leading == null) 0.dp else 8.dp), TextAlign.Start)
            }
        }
        FieldError(error)
    }
}

/** 面板里的开关行。 */
@Composable
fun SheetSwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) = PageSwitchRow(
    title = label,
    checked = checked,
    onCheckedChange = onCheckedChange,
    enabled = enabled,
    titleColor = MaterialTheme.colorScheme.onSurfaceVariant,
    contentPadding = PaddingValues(vertical = 6.dp),
)

@Composable
fun SheetFieldDivider() = Hairline()

/** 面板里主题色的文字操作（“切换到这个账本”）。 */
@Composable
fun SheetTextAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val hideKeyboard = rememberHideKeyboard()
    Box(
        Modifier
            .clickable(enabled = enabled, role = Role.Button) {
                hideKeyboard()
                onClick()
            }
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
