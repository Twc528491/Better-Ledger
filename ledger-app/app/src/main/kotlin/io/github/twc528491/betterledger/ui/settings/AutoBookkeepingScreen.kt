package io.github.twc528491.betterledger.ui.settings

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.sensing.SensingDebugBridge
import io.github.twc528491.betterledger.sensing.SensingPermissions
import io.github.twc528491.betterledger.sensing.SensingSetupIssue
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.InlineTextButton
import io.github.twc528491.betterledger.ui.common.LedgerGroupLabel
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.NoticeBlock
import io.github.twc528491.betterledger.ui.common.PageHint
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.PageSwitchRow
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.ui.theme.findActivity
import io.github.twc528491.betterledger.ui.transaction.EntryPickerOption
import io.github.twc528491.betterledger.ui.transaction.EntryPickerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 比这更快得到“拒绝”，说明系统没有弹窗：人来不及点。 */
private const val NO_DIALOG_MS = 600L

/** 需要处理的一件事：标题、说明和一两个动作。 */
private class PageIssue(@StringRes val title: Int, @StringRes val text: Int, val actions: List<Pair<Int, () -> Unit>>)

/** 点“重新连接”后的提示：没有发出请求时，只有确实连着才说已经连上。 */
@StringRes
internal fun reconnectMessage(requested: Boolean, connected: Boolean): Int = when {
    requested -> R.string.set_auto_reconnect_requested
    connected -> R.string.set_auto_reconnect_skipped
    else -> R.string.set_auto_reconnect_not_sent
}

/** 自动记账：总开关、最要紧的问题、待确认、提醒方式、权限和排查。 */
@Composable
fun AutoBookkeepingScreen(container: AppContainer, navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undo = rememberUndoRunner()
    val coordinator = container.sensingCoordinator
    val enabled by coordinator.autoBookkeepingEnabled.collectAsStateWithLifecycle(initialValue = null)
    val capsuleEnabled by coordinator.paymentCapsuleEnabled.collectAsStateWithLifecycle(initialValue = null)
    val delaySeconds by coordinator.paymentBannerDelaySeconds.collectAsStateWithLifecycle(initialValue = null)
    val samplingEnabled by coordinator.notificationSamplingEnabled.collectAsStateWithLifecycle(initialValue = false)
    val pendingCount by coordinator.pendingPaymentCount.collectAsStateWithLifecycle(initialValue = null)
    val samples by coordinator.samples.collectAsStateWithLifecycle()
    val diagnostics by coordinator.diagnostics.snapshot.collectAsStateWithLifecycle()
    var permissions by remember { mutableStateOf(coordinator.checkPermissionStatus()) }
    var askedToPostAt by remember { mutableLongStateOf(0L) }
    var pickingDelay by remember { mutableStateOf(false) }
    val xiaomi = remember { SensingPermissions.isXiaomiFamilyDevice() }

    // 进入页面、从系统设置返回时重新读取权限和跨天的计数；已授权却没连上就请求系统重新绑定。
    LifecycleResumeEffect(Unit) {
        permissions = coordinator.checkPermissionStatus()
        coordinator.diagnostics.refresh()
        coordinator.requestListenerRebindIfNeeded()
        scope.launch(Dispatchers.IO) { container.sampleCollector.listSamples() }
        onPauseOrDispose { }
    }

    fun open(opener: (Context) -> Boolean) {
        if (!opener(context)) undo.show(context.getString(R.string.set_auto_open_settings_failed))
    }

    val postLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissions = coordinator.checkPermissionStatus()
        // 拒绝过两次后系统不再弹窗，立刻回答“拒绝”：直接带到设置里去开。
        if (!granted && SystemClock.elapsedRealtime() - askedToPostAt < NO_DIALOG_MS) {
            open(SensingPermissions::openAppNotificationSettings)
        }
    }

    fun openPost() {
        // 问过一次、系统又不要求解释：不会再弹窗了。
        val finalNo = askedToPostAt > 0L &&
            context.findActivity()?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS) } == false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.hasPostNotificationsPermission && !finalNo) {
            askedToPostAt = SystemClock.elapsedRealtime()
            postLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            open(SensingPermissions::openAppNotificationSettings)
        }
    }

    fun reconnect() {
        val requested = coordinator.requestListenerRebindIfNeeded(force = true)
        // 没发出请求多半是权限刚被关掉：重新读取，页面上的提示随之更新。
        if (!requested) permissions = coordinator.checkPermissionStatus()
        undo.show(context.getString(reconnectMessage(requested, coordinator.isListenerConnected())))
    }

    fun issueOf(issue: SensingSetupIssue): PageIssue = when (issue) {
        SensingSetupIssue.LISTENER_ACCESS_MISSING -> PageIssue(
            R.string.set_auto_issue_listener, R.string.set_auto_issue_listener_text,
            listOf(R.string.action_open_settings to { open(SensingPermissions::openNotificationListenerSettings) }),
        )
        SensingSetupIssue.LISTENER_NOT_CONNECTED -> PageIssue(
            R.string.set_auto_issue_not_connected, R.string.set_auto_issue_not_connected_text,
            listOf(
                R.string.set_auto_reconnect to ::reconnect,
                R.string.action_open_settings to { open(SensingPermissions::openNotificationListenerSettings) },
            ),
        )
        SensingSetupIssue.POST_NOTIFICATIONS_MISSING -> PageIssue(
            R.string.set_auto_issue_post, R.string.set_auto_issue_post_text, listOf(R.string.action_open_settings to ::openPost),
        )
        SensingSetupIssue.PAYMENT_CHANNEL_BLOCKED -> PageIssue(
            R.string.set_auto_issue_channel, R.string.set_auto_issue_channel_text,
            listOf(R.string.action_open_settings to { open(SensingPermissions::openPaymentChannelSettings) }),
        )
        SensingSetupIssue.PAYMENT_BANNER_DISABLED -> PageIssue(
            R.string.set_auto_issue_banner, R.string.set_auto_issue_banner_text,
            listOf(R.string.action_open_settings to { open(SensingPermissions::openPaymentChannelSettings) }),
        )
    }

    val setupIssues = SensingPermissions.setupIssues(permissions, diagnostics.isConnected)
    val issues = if (enabled == true) {
        buildList {
            setupIssues.forEach { add(issueOf(it)) }
            if (capsuleEnabled == true && !permissions.canDrawOverlays) add(
                PageIssue(
                    R.string.set_auto_issue_overlay, R.string.set_auto_issue_overlay_text,
                    listOf(R.string.action_open_settings to { open(SensingPermissions::openOverlayPermissionSettings) }),
                ),
            )
            if (!permissions.isIgnoringBatteryOptimizations) add(
                PageIssue(
                    R.string.set_auto_issue_battery, R.string.set_auto_issue_battery_text,
                    listOf(R.string.action_open_settings to { open(SensingPermissions::openBatteryOptimizationSettings) }),
                ),
            )
        }
    } else {
        // 关着时只提示“服务没连上”：它会让之后开启也收不到通知。
        setupIssues.filter { it == SensingSetupIssue.LISTENER_NOT_CONNECTED }.map(::issueOf)
    }
    val attention = overspendColor()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LedgerSubPage(
        title = stringResource(R.string.set_auto_bookkeeping_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = enabled != null && capsuleEnabled != null && delaySeconds != null,
    ) {
        item(key = "switch") {
            PageSwitchRow(
                stringResource(R.string.set_auto_bookkeeping_title),
                checked = enabled == true,
                subtitle = stringResource(R.string.set_auto_switch_subtitle),
                onCheckedChange = { on ->
                    scope.launch {
                        coordinator.setAutoBookkeepingEnabled(on)
                        if (on) {
                            permissions = coordinator.checkPermissionStatus()
                            coordinator.requestListenerRebindIfNeeded(force = true)
                        }
                    }
                },
            )
        }
        issues.firstOrNull()?.let { issue ->
            item(key = "issue") {
                NoticeBlock(
                    title = stringResource(issue.title),
                    text = stringResource(issue.text),
                    more = (issues.size - 1).takeIf { it > 0 }?.let { pluralStringResource(R.plurals.set_auto_more_issues, it, it) },
                    actions = issue.actions.map { (label, onClick) -> stringResource(label) to onClick },
                )
            }
        }
        item(key = "pending") {
            PageRow(
                stringResource(R.string.pending_title),
                icon = LedgerIcons.Inbox,
                value = pendingCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.set_auto_pending_count, it, it) },
                chevron = true,
                onClick = { navController.navigate(Routes.PENDING_PAYMENTS) },
            )
            GroupDivider()
        }
        item(key = "reminders") {
            LedgerGroupLabel(stringResource(R.string.set_auto_group_reminders))
            PageSwitchRow(
                stringResource(R.string.set_capsule_title),
                checked = capsuleEnabled == true,
                icon = LedgerIcons.Capsule,
                onCheckedChange = { on ->
                    scope.launch { coordinator.setPaymentCapsuleEnabled(on) }
                    if (on && !permissions.canDrawOverlays) open(SensingPermissions::openOverlayPermissionSettings)
                },
            )
            PageRow(
                stringResource(R.string.set_auto_delay_title),
                icon = LedgerIcons.Clock,
                value = delaySeconds?.let { delayText(it) },
                chevron = true,
                onClick = { pickingDelay = true },
            )
            if (xiaomi) {
                PageRow(
                    stringResource(R.string.set_auto_xiaomi_headsup),
                    icon = LedgerIcons.Bell,
                    subtitle = stringResource(R.string.set_auto_xiaomi_headsup_text),
                    chevron = true,
                    onClick = { open(SensingPermissions::openPaymentChannelSettings) },
                )
                if (capsuleEnabled == true) PageRow(
                    stringResource(R.string.set_auto_xiaomi_background_popup),
                    icon = LedgerIcons.Edit,
                    subtitle = stringResource(R.string.set_auto_xiaomi_background_popup_text),
                    chevron = true,
                    onClick = { open(SensingPermissions::openXiaomiPermissionEditor) },
                )
            }
            GroupDivider()
        }
        item(key = "permissions") {
            LedgerGroupLabel(stringResource(R.string.set_auto_group_permissions))
            @Composable
            fun PermissionRow(@StringRes title: Int, icon: ImageVector, granted: Boolean, onClick: () -> Unit) = PageRow(
                stringResource(title),
                icon = icon,
                value = stringResource(if (granted) R.string.set_status_on else R.string.set_status_off),
                valueColor = if (granted || enabled != true) muted else attention,
                chevron = true,
                onClick = onClick,
            )
            PermissionRow(R.string.set_auto_perm_listener, LedgerIcons.Eye, permissions.hasNotificationListenerAccess) {
                open(SensingPermissions::openNotificationListenerSettings)
            }
            // 不是从应用商店安装时，Android 13 起要先解除限制，读取通知的开关才点得动。
            if (permissions.requiresRestrictedSettingsGuide && !permissions.hasNotificationListenerAccess) {
                PageHint(stringResource(R.string.set_auto_restricted_steps))
                Box(Modifier.padding(horizontal = PageMargin - 8.dp)) {
                    InlineTextButton(stringResource(R.string.set_auto_open_app_info), null) {
                        open(SensingPermissions::openAppDetailsSettings)
                    }
                }
            }
            PermissionRow(R.string.set_auto_perm_post, LedgerIcons.Bell, permissions.hasPostNotificationsPermission, ::openPost)
            PageRow(
                stringResource(R.string.set_auto_perm_background),
                icon = LedgerIcons.Bolt,
                value = stringResource(
                    if (permissions.isIgnoringBatteryOptimizations) R.string.set_auto_background_free else R.string.set_auto_background_limited,
                ),
                valueColor = if (permissions.isIgnoringBatteryOptimizations || enabled != true) muted else attention,
                chevron = true,
                onClick = { open(SensingPermissions::openBatteryOptimizationSettings) },
            )
            if (xiaomi) PageRow(
                stringResource(R.string.set_auto_perm_autostart),
                icon = LedgerIcons.Repeat,
                subtitle = stringResource(R.string.set_auto_perm_autostart_text),
                chevron = true,
                onClick = { open(SensingPermissions::openXiaomiAutostartSettings) },
            )
            GroupDivider()
        }
        item(key = "troubleshoot") {
            LedgerGroupLabel(stringResource(R.string.set_auto_group_troubleshoot))
            PageRow(
                stringResource(R.string.set_trouble_title), icon = LedgerIcons.Help, chevron = true,
                onClick = { navController.navigate(Routes.PAYMENT_TROUBLESHOOTING) },
            )
            val recognized = diagnostics.today.recognized
            PageRow(
                stringResource(R.string.set_diag_title),
                icon = LedgerIcons.Chart,
                value = pluralStringResource(R.plurals.set_diag_recognized_value, recognized, recognized),
                chevron = true,
                onClick = { navController.navigate(Routes.SENSING_DIAGNOSTICS) },
            )
            PageRow(
                stringResource(R.string.set_samples_title),
                icon = LedgerIcons.Document,
                value = when {
                    samples.isNotEmpty() -> pluralStringResource(R.plurals.set_samples_count, samples.size, samples.size)
                    samplingEnabled -> stringResource(R.string.set_samples_collecting)
                    else -> stringResource(R.string.set_samples_not_collecting)
                },
                chevron = true,
                onClick = { navController.navigate(Routes.NOTIFICATION_SAMPLES) },
            )
            GroupDivider()
            PageHint(stringResource(R.string.set_auto_privacy_note))
        }
        // 仅 Debug 构建：伪造通知的调试入口，Release 为空实现。
        if (SensingDebugBridge.isSupported) item(key = "debug") {
            Box(Modifier.padding(horizontal = PageMargin)) {
                SensingDebugBridge.DebugInjectionSection(
                    autoBookkeepingEnabled = enabled == true,
                    samplingEnabled = samplingEnabled,
                    onOpenSamples = { navController.navigate(Routes.NOTIFICATION_SAMPLES) },
                    onOpenPending = { navController.navigate(Routes.PENDING_PAYMENTS) },
                )
            }
        }
    }

    if (pickingDelay) {
        EntryPickerSheet(
            title = stringResource(R.string.set_auto_delay_title),
            subtitle = stringResource(R.string.set_auto_delay_text),
            options = SettingsRepository.BANNER_DELAY_CHOICES.map {
                EntryPickerOption(it.toString(), delayText(it), selected = it == delaySeconds)
            },
            onPick = { picked ->
                pickingDelay = false
                scope.launch { coordinator.setPaymentBannerDelaySeconds(picked.toInt()) }
            },
            onDismiss = { pickingDelay = false },
        )
    }
}

@Composable
private fun delayText(seconds: Int): String =
    if (seconds == 0) stringResource(R.string.set_auto_delay_instant)
    else pluralStringResource(R.plurals.set_auto_delay_seconds, seconds, seconds)
