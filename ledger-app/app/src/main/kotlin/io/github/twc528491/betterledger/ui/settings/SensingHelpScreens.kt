package io.github.twc528491.betterledger.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.sensing.SensingPermissions
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.LedgerGroupLabel
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageHint
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.recentTimeText
import io.github.twc528491.betterledger.ui.theme.PageMargin

/** 收不到付款提醒：自己能检查的几件事。 */
@Composable
fun PaymentTroubleshootingScreen(navController: NavHostController) = LedgerSubPage(
    title = stringResource(R.string.set_trouble_title),
    onBack = { navController.popBackStack() },
) {
    val sections = buildList {
        add(R.string.set_trouble_wechat to R.string.set_trouble_wechat_text)
        add(R.string.set_auto_perm_background to R.string.set_trouble_background_text)
        if (SensingPermissions.isXiaomiFamilyDevice()) add(R.string.set_trouble_xiaomi to R.string.set_trouble_xiaomi_text)
        add(R.string.set_capsule_title to R.string.set_trouble_capsule_text)
        add(R.string.set_trouble_check to R.string.set_trouble_check_text)
    }
    items(sections, key = { it.first }) { (title, text) ->
        LedgerGroupLabel(stringResource(title))
        Text(
            stringResource(text),
            Modifier.padding(horizontal = PageMargin).padding(bottom = 6.dp),
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 23.sp),
        )
        GroupDivider()
    }
}

/** 今天的识别记录：监听状态、最近收到时间和各项计数。只有次数和原因，没有任何通知内容。 */
@Composable
fun SensingDiagnosticsScreen(container: AppContainer, navController: NavHostController) {
    val coordinator = container.sensingCoordinator
    val diagnostics by coordinator.diagnostics.snapshot.collectAsStateWithLifecycle()
    var hasAccess by remember { mutableStateOf(coordinator.checkPermissionStatus().hasNotificationListenerAccess) }
    LifecycleResumeEffect(Unit) {
        hasAccess = coordinator.checkPermissionStatus().hasNotificationListenerAccess
        coordinator.diagnostics.refresh()
        onPauseOrDispose { }
    }
    LedgerSubPage(title = stringResource(R.string.set_diag_title), onBack = { navController.popBackStack() }) {
        item(key = "service") {
            PageRow(
                stringResource(R.string.set_diag_listener),
                value = stringResource(
                    when {
                        !hasAccess -> R.string.set_diag_listener_no_access
                        diagnostics.isConnected -> R.string.set_diag_listener_connected
                        else -> R.string.set_diag_listener_disconnected
                    },
                ),
                valueColor = if (hasAccess && diagnostics.isConnected) MaterialTheme.colorScheme.onSurfaceVariant else overspendColor(),
            )
            val lastAt = diagnostics.lastReceivedAt
            val source = diagnostics.lastReceivedCategory?.let { stringResource(sourceCategoryLabel(it)) }
            PageRow(
                stringResource(R.string.set_diag_last_received),
                value = if (lastAt == null) stringResource(R.string.set_diag_last_received_none)
                else listOfNotNull(recentTimeText(lastAt), source).joinToString(" · "),
            )
            GroupDivider()
        }
        item(key = "counts") {
            val today = diagnostics.today
            LedgerGroupLabel(stringResource(R.string.set_diag_group_today))
            CountRow(R.string.set_diag_received, today.received)
            if (today.skippedOngoing > 0) CountRow(R.string.set_diag_skipped_ongoing, today.skippedOngoing, detail = true)
            CountRow(R.string.set_diag_prefilter_rejected, today.prefilterRejectedTotal)
            today.prefilterRejected.entries.sortedByDescending { it.value }.forEach { (reason, count) ->
                CountRow(prefilterReasonLabel(reason), count, detail = true)
            }
            if (today.droppedAutoBookkeepingOff > 0) CountRow(R.string.set_diag_dropped_off, today.droppedAutoBookkeepingOff)
            CountRow(R.string.set_diag_parse_ignored, today.parseIgnoredTotal)
            today.parseIgnored.entries.sortedByDescending { it.value }.forEach { (reason, count) ->
                CountRow(parseIgnoreReasonLabel(reason), count, detail = true)
            }
            if (today.duplicateIgnored > 0) CountRow(R.string.set_diag_duplicate, today.duplicateIgnored)
            CountRow(R.string.set_diag_recognized, today.recognized, strong = true)
            CountRow(R.string.set_diag_errors, today.errors)
            today.lastErrorClass?.let { PageHint(stringResource(R.string.set_diag_last_error, it)) }
            GroupDivider()
            PageHint(stringResource(R.string.set_diag_footnote, recentTimeText(diagnostics.processStartedAt)))
        }
    }
}

/** 一项计数；[detail] 是上一行的细分原因。 */
@Composable
private fun CountRow(@StringRes label: Int, count: Int, detail: Boolean = false, strong: Boolean = false) = PageRow(
    title = stringResource(label),
    titleColor = if (detail) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    titleWeight = if (strong) FontWeight.SemiBold else null,
    value = count.toString(),
    valueColor = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    minHeight = if (detail) 36.dp else 44.dp,
    contentPadding = PaddingValues(start = if (detail) PageMargin + 16.dp else PageMargin, end = PageMargin, top = 4.dp, bottom = 4.dp),
)
