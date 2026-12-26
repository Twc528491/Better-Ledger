package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.EditSheet
import io.github.twc528491.betterledger.ui.common.EditSheetState
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.SheetTextField
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.util.userMessage
import kotlinx.coroutines.launch

/** 只有名称的编辑面板，标签和账本共用。[initial] 为 null 表示新建。 */
@Composable
internal fun NameSheet(
    title: String,
    initial: String?,
    onDismiss: () -> Unit,
    save: suspend (String) -> Result<*>,
    /** 归档、删除、切换等立即执行的操作失败时的原因。 */
    actionError: String? = null,
    action: SheetHeaderAction? = null,
    state: EditSheetState = rememberEditSheetState(),
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val isNew = initial == null
    EditSheet(
        title = title,
        dirty = name.trim() != initial.orEmpty().trim(),
        busy = busy,
        canSave = name.isNotBlank(),
        saveLabel = stringResource(if (isNew) R.string.action_create else R.string.action_save),
        state = state,
        action = action,
        onDismiss = onDismiss,
        onSave = {
            busy = true
            scope.launch {
                save(name)
                    .onSuccess { state.close() }
                    .onFailure {
                        error = it.userMessage(context, if (isNew) R.string.set_create_failed else R.string.set_save_failed)
                        busy = false
                    }
            }
        },
    ) {
        SheetTextField(
            label = stringResource(R.string.field_name),
            value = name,
            onValueChange = {
                name = it
                error = null
            },
            error = error ?: actionError,
            autoFocus = isNew,
            enabled = !busy,
        )
        extra()
    }
}
