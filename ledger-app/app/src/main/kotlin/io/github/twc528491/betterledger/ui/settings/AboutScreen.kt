package io.github.twc528491.betterledger.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.BuildConfig
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.update.UpdateState
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.PageSwitchRow
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import kotlinx.coroutines.launch

/** 关于：版本、检查更新、自动检查更新；Debug 包没有应用内更新，只有版本。 */
@Composable
fun AboutScreen(container: AppContainer, navController: NavHostController) {
    val updates = container.updateRepository
    val update by updates.state.collectAsStateWithLifecycle()
    val autoCheck by container.settings.autoUpdateCheckEnabled.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val undo = rememberUndoRunner()
    val upToDate = stringResource(R.string.set_update_up_to_date)

    LaunchedEffect(update) {
        if (update == UpdateState.UpToDate) {
            undo.show(upToDate)
            updates.dismiss()
        }
    }
    // 没等到结果就离开：停止检查，不把结果留到下次打开。
    DisposableEffect(updates) {
        onDispose { if (updates.state.value.let { it == UpdateState.Checking || it == UpdateState.UpToDate }) updates.dismiss() }
    }

    LedgerSubPage(
        title = stringResource(R.string.set_about),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = autoCheck != null,
    ) {
        item {
            PageRow(stringResource(R.string.set_about_version), value = BuildConfig.VERSION_NAME)
            if (updates.isEnabled) {
                val checking = update == UpdateState.Checking
                PageRow(
                    title = stringResource(R.string.set_update_check_title),
                    value = if (checking) stringResource(R.string.set_update_checking) else null,
                    onClick = { if (!checking) updates.checkForUpdatesManual() },
                )
                PageSwitchRow(
                    title = stringResource(R.string.set_update_auto_title),
                    subtitle = stringResource(R.string.set_update_auto_subtitle),
                    checked = autoCheck == true,
                    onCheckedChange = { enabled -> scope.launch { container.settings.setAutoUpdateCheckEnabled(enabled) } },
                )
            }
        }
    }
    UpdateDialogs(updateRepository = updates, showManualFeedback = true)
}
