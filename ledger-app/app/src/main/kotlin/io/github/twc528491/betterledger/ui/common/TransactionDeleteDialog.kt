package io.github.twc528491.betterledger.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.repository.TransactionRepository

/** 删除账单只确认这一次；删除后仍可以撤销，也能从回收站恢复。 */
@Composable
fun TransactionDeleteDialog(ids: List<String>, repository: TransactionRepository, undo: UndoRunner, onDeleted: () -> Unit = {}, onDismiss: () -> Unit) {
    val resources = LocalContext.current.resources
    val hapticDelete = rememberHapticDelete()
    LedgerConfirmDialog(
        title = pluralStringResource(R.plurals.tx_delete_title, ids.size, ids.size),
        text = stringResource(R.string.tx_delete_message),
        confirmLabel = stringResource(R.string.action_delete),
        confirmEnabled = ids.isNotEmpty(),
        onDismiss = onDismiss,
        onConfirm = {
            hapticDelete()
            onDismiss()
            undo.run(
                action = { repository.softDeleteAll(ids) },
                undo = { deleted -> repository.restoreAll(deleted) },
                message = { deleted ->
                    deleted.size.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.tx_deleted, it, it) }
                },
                failed = R.string.tx_delete_failed,
                onDone = onDeleted,
            )
        },
    )
}
