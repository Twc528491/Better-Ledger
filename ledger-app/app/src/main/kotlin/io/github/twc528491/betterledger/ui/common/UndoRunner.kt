package io.github.twc528491.betterledger.ui.common

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.util.userMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 能恢复的操作：直接执行，底部提示“已删除‘出差’ · 撤销”。
 * 撤销收到操作返回的内容，只还原当时的那一批。
 */
class UndoRunner internal constructor(
    private val scope: CoroutineScope,
    private val context: Context,
    val snackbar: SnackbarHostState,
) {
    fun <T> run(
        action: suspend () -> Result<T>,
        undo: suspend (T) -> Result<*>,
        /** 提示文字；返回 null 时不提示（实际什么都没改）。 */
        message: (T) -> String?,
        @StringRes failed: Int,
        /** 操作成功，先于提示：用来收起面板。 */
        onDone: () -> Unit = {},
        /** 失败原因的去处；缺省用底部提示。面板还开着时底部提示会被挡住，要写在面板里。 */
        onFailed: ((String) -> Unit)? = null,
    ) {
        scope.launch {
            action().onSuccess { changed ->
                onDone()
                val text = message(changed) ?: return@onSuccess
                scope.launch {
                    if (snackbar.offerUndo(text, context.getString(R.string.action_undo))) {
                        undo(changed).onFailure { snackbar.showMessage(it.userMessage(context, R.string.undo_failed)) }
                    }
                }
            }.onFailure {
                val reason = it.userMessage(context, failed)
                if (onFailed != null) onFailed(reason) else scope.launch { snackbar.showMessage(reason) }
            }
        }
    }

    fun show(message: String) {
        scope.launch { snackbar.showMessage(message) }
    }
}

@Composable
fun rememberUndoRunner(snackbar: SnackbarHostState = remember { SnackbarHostState() }): UndoRunner {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return remember(scope, context, snackbar) { UndoRunner(scope, context, snackbar) }
}
