package io.github.twc528491.betterledger.ui.transaction

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.PairedButtons
import io.github.twc528491.betterledger.ui.common.PrimaryButton
import io.github.twc528491.betterledger.ui.common.SecondaryButton
import io.github.twc528491.betterledger.ui.common.SheetDragHandle
import io.github.twc528491.betterledger.ui.common.SheetTextField
import io.github.twc528491.betterledger.ui.common.SheetTitle
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.rememberHideKeyboard
import io.github.twc528491.betterledger.util.userMessage

internal data class EntryPickerOption(
    val id: String,
    val title: String,
    val detail: String? = null,
    /** 没有图标时圆标里的一个字；为 null 时不显示圆标。 */
    val initial: String? = null,
    val selected: Boolean = false,
    /** 自定义前置图标（如账户圆标）。 */
    val leading: (@Composable () -> Unit)? = null,
)

/** 选择面板：单选点了就关，只留“取消”；多选是“取消 / 完成”。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryPickerSheet(
    title: String,
    options: List<EntryPickerOption>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    hint: String? = null,
    multiSelect: Boolean = false,
    onDone: ((Set<String>) -> Unit)? = null,
    clearLabel: String? = null,
    onClear: (() -> Unit)? = null,
    addLabel: String? = null,
    /** 新建一项，成功时回传它的 ID；多选时自动勾选。 */
    onAdd: ((String, (Result<String>) -> Unit) -> Unit)? = null,
    closeOnAddSuccess: Boolean = false,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var addError by remember { mutableStateOf<String?>(null) }
    var isAdding by remember { mutableStateOf(false) }
    var stagedIds by remember(title) { mutableStateOf(options.filter { it.selected }.map { it.id }.toSet()) }
    val shown = remember(options, stagedIds, multiSelect, query) {
        val current = if (multiSelect) options.map { it.copy(selected = it.id in stagedIds) } else options
        val text = query.trim()
        if (text.isEmpty()) current
        else current.filter { it.title.contains(text, ignoreCase = true) || it.detail.orEmpty().contains(text, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { SheetDragHandle() },
    ) {
        val hideKeyboard = rememberHideKeyboard()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val maxSheetHeight = maxHeight * 0.85f
            // 标题、列表、按钮放不下时，标题和输入框跟着列表一起滚动，按钮始终看得到。
            Column(Modifier.fillMaxWidth().heightIn(max = maxSheetHeight).padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(key = "header") {
                        Column(Modifier.padding(bottom = 6.dp)) {
                            SheetTitle(title)
                            val small = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp)
                            subtitle?.let {
                                Text(it, Modifier.padding(top = 4.dp), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            hint?.let { Text(it, Modifier.padding(top = 6.dp), style = small, color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                    if (options.size > SEARCH_FROM) item(key = "search") {
                        SheetTextField(
                            label = stringResource(R.string.action_search),
                            value = query,
                            onValueChange = { query = it },
                            placeholder = stringResource(R.string.action_search),
                            showLabel = false,
                        )
                    }
                    if (clearLabel != null && onClear != null && query.isBlank()) item(key = "clear") {
                        EntryChoiceRow(EntryPickerOption("", clearLabel, selected = shown.none { it.selected }), multiSelect = false, onClear)
                    }
                    if (shown.isEmpty()) item(key = "empty") {
                        Text(
                            stringResource(if (options.isEmpty()) R.string.add_picker_empty else R.string.add_picker_no_match),
                            Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    items(shown, key = { "option-" + it.id }, contentType = { "option" }) { option ->
                        EntryChoiceRow(option, multiSelect) {
                            if (multiSelect) stagedIds = if (option.id in stagedIds) stagedIds - option.id else stagedIds + option.id
                            else onPick(option.id)
                        }
                    }
                }
                if (onAdd != null && addLabel != null) {
                    Row(
                        Modifier.padding(top = 10.dp),
                        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SheetTextField(
                            label = stringResource(R.string.add_picker_name),
                            value = newName,
                            onValueChange = {
                                newName = it
                                addError = null
                            },
                            modifier = Modifier.weight(1f),
                            error = addError,
                            placeholder = stringResource(R.string.add_picker_name),
                            enabled = !isAdding,
                            showLabel = false,
                        )
                        SecondaryButton(
                            addLabel,
                            {
                                hideKeyboard()
                                isAdding = true
                                onAdd(newName.trim()) { result ->
                                    isAdding = false
                                    result.onSuccess { id ->
                                        newName = ""
                                        if (multiSelect) stagedIds = stagedIds + id
                                        if (closeOnAddSuccess) onDismiss()
                                    }.onFailure { addError = it.userMessage(context, R.string.add_picker_add_failed) }
                                }
                            },
                            enabled = !isAdding && newName.isNotBlank(),
                        )
                    }
                }
                val cancel = {
                    hideKeyboard()
                    onDismiss()
                }
                if (multiSelect) {
                    PairedButtons(
                        Modifier.padding(top = 14.dp),
                        secondary = { SecondaryButton(stringResource(R.string.action_cancel), cancel, Modifier.fillMaxWidth()) },
                        primary = {
                            PrimaryButton(
                                stringResource(R.string.action_done),
                                {
                                    hideKeyboard()
                                    onDone?.invoke(stagedIds)
                                },
                                Modifier.fillMaxWidth(),
                            )
                        },
                    )
                } else {
                    SecondaryButton(stringResource(R.string.action_cancel), cancel, Modifier.padding(top = 14.dp).fillMaxWidth())
                }
            }
        }
    }
}

/** 选项多于这个数时才显示搜索框。 */
private const val SEARCH_FROM = 8

@Composable
private fun EntryChoiceRow(option: EntryPickerOption, multiSelect: Boolean, onClick: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (option.selected) MaterialTheme.colorScheme.primaryContainer else fillColor(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
            .selectable(
                selected = option.selected,
                role = if (multiSelect) Role.Checkbox else Role.RadioButton,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val leading = option.leading
            if (leading != null) {
                leading()
                Spacer(Modifier.width(12.dp))
            } else if (option.initial != null) {
                Box(
                    Modifier.size(36.dp).background(cardColor(), CircleShape).clearAndSetSemantics { },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(option.initial, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    option.title, style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (option.selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                option.detail?.let {
                    Text(
                        it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (multiSelect) Checkbox(checked = option.selected, onCheckedChange = null)
            else RadioButton(selected = option.selected, onClick = null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoteEditorSheet(
    initialNote: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var note by remember(initialNote) { mutableStateOf(initialNote) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { SheetDragHandle() },
    ) {
        val hideKeyboard = rememberHideKeyboard()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            SheetTitle(stringResource(R.string.add_field_note), Modifier.padding(bottom = 12.dp))
            SheetTextField(
                label = stringResource(R.string.add_field_note),
                value = note,
                onValueChange = { note = it },
                autoFocus = true,
                showLabel = false,
                minLines = 3,
            )
            PairedButtons(
                Modifier.padding(top = 14.dp),
                secondary = {
                    SecondaryButton(
                        stringResource(R.string.action_cancel),
                        {
                            hideKeyboard()
                            onDismiss()
                        },
                        Modifier.fillMaxWidth(),
                    )
                },
                primary = {
                    PrimaryButton(
                        stringResource(R.string.action_done),
                        {
                            hideKeyboard()
                            onConfirm(note)
                        },
                        Modifier.fillMaxWidth(),
                    )
                },
            )
        }
    }
}
