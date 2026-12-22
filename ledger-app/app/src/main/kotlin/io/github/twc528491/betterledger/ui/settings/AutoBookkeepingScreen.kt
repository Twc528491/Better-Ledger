package io.github.twc528491.betterledger.ui.settings

import io.github.twc528491.betterledger.ui.common.LedgerButton
import android.Manifest
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.sensing.SensingDiagnosticsSnapshot
import io.github.twc528491.betterledger.sensing.SensingDebugBridge
import io.github.twc528491.betterledger.sensing.SensingPermissions
import io.github.twc528491.betterledger.sensing.SensingSetupIssue
import io.github.twc528491.betterledger.ui.common.LedgerCard
import io.github.twc528491.betterledger.ui.common.LedgerGroup
import io.github.twc528491.betterledger.ui.common.LedgerIconTile
import io.github.twc528491.betterledger.ui.common.LedgerListRow
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 自动记账与支付感应设置页：
 * - 实时记账开关，开关旁直接显示监听服务是否真的连上系统、最近一次收到支付类通知的时间；
 * - 已授权却没连上时自动请求系统重新绑定，仍然不行则提示「关闭再开启通知使用权」并给出跳转；
 * - Android 13+ 侧载「允许受限制的设置」分步引导、通知使用权 / 通知发送权 / 电池无限制状态检测；
 * - 小米 / Redmi / POCO（MIUI、HyperOS）额外的自启动与省电策略引导；
 * - 今日处理计数（只含次数与原因分类，绝不含通知内容），用于排查「识别不到」；
 * - 开发者诊断：脱敏通知格式样本收集（不影响实时记账）；
 * - 仅 Debug 构建通过 [SensingDebugBridge] 挂载伪造通知注入调试面板。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoBookkeepingScreen(container: AppContainer, navController: NavHostController) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val hapticLight = rememberHapticLight()
    val hapticNavigation = rememberHapticNavigation()
    val coordinator = container.sensingCoordinator

    val autoBookkeepingEnabled by coordinator.autoBookkeepingEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val samplingEnabled by coordinator.notificationSamplingEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val pendingPaymentCount by coordinator.pendingPaymentCount
        .collectAsStateWithLifecycle(initialValue = 0)
    val bannerDelaySeconds by coordinator.paymentBannerDelaySeconds
        .collectAsStateWithLifecycle(initialValue = SettingsRepository.DEFAULT_BANNER_DELAY_SECONDS)
    val capsuleEnabled by coordinator.paymentCapsuleEnabled.collectAsStateWithLifecycle(initialValue = false)
    val samples by coordinator.samples.collectAsStateWithLifecycle()
    val diagnostics by coordinator.diagnostics.snapshot.collectAsStateWithLifecycle()

    var permissionStatus by remember { mutableStateOf(coordinator.checkPermissionStatus()) }
    var askedPostNotificationOnce by remember { mutableStateOf(false) }

    // 进入页面 / 从系统设置返回时：刷新权限状态与跨天计数，已授权却没连上则请求系统重新绑定，并在后台刷新过期样本。
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatus = coordinator.checkPermissionStatus()
                coordinator.diagnostics.refresh()
                coordinator.requestListenerRebindIfNeeded()
                scope.launch(Dispatchers.IO) {
                    container.sampleCollector.listSamples()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val postNotificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionStatus = coordinator.checkPermissionStatus()
        if (!granted && askedPostNotificationOnce) {
            if (!SensingPermissions.openAppNotificationSettings(context)) {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.set_auto_bookkeeping_open_settings_failed),
                    )
                }
            }
        }
        askedPostNotificationOnce = true
    }

    fun openSettingsWithFeedback(opener: () -> Boolean) {
        hapticNavigation()
        if (!opener()) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.set_auto_bookkeeping_open_settings_failed),
                )
            }
        }
    }

    fun grantPostNotifications() {
        hapticNavigation()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !permissionStatus.hasPostNotificationsPermission
        ) {
            postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openSettingsWithFeedback { SensingPermissions.openAppNotificationSettings(context) }
        }
    }

    fun reconnectListener() {
        hapticLight()
        val requested = coordinator.requestListenerRebindIfNeeded(force = true)
        scope.launch {
            snackbarHostState.showSnackbar(
                context.getString(
                    if (requested) {
                        R.string.set_auto_bookkeeping_reconnect_requested
                    } else {
                        R.string.set_auto_bookkeeping_reconnect_skipped
                    },
                ),
            )
        }
    }

    val setupIssues = SensingPermissions.setupIssues(permissionStatus, diagnostics.isConnected)
    // 开关打开时列出全部问题；开关关着时只提示「已授权却没连上」这一条（它会让之后开启也收不到通知）。
    val visibleIssues = if (autoBookkeepingEnabled) {
        setupIssues
    } else {
        setupIssues.filter { it == SensingSetupIssue.LISTENER_NOT_CONNECTED }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.set_auto_bookkeeping_title)) },
                navigationIcon = {
                    IconButton(onClick = {
                        hapticNavigation()
                        navController.popBackStack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = LedgerSpacing.md,
                top = LedgerSpacing.xs,
                end = LedgerSpacing.md,
                bottom = LedgerSpacing.xl,
            ),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.lg),
        ) {
            // 0. 实时自动记账总开关、监听服务状态与待确认收件箱入口
            item {
                LedgerGroup(title = stringResource(R.string.set_auto_bookkeeping_group_realtime)) {
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_enable_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_enable_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.AutoAwesome) },
                        trailing = {
                            Switch(
                                checked = autoBookkeepingEnabled,
                                onCheckedChange = { enabled ->
                                    hapticLight()
                                    scope.launch {
                                        coordinator.setAutoBookkeepingEnabled(enabled)
                                        if (enabled) {
                                            // 打开时做前置检查：权限与服务连接有问题就在本页提示，并顺手请求系统重新绑定。
                                            val status = coordinator.checkPermissionStatus()
                                            permissionStatus = status
                                            coordinator.requestListenerRebindIfNeeded(force = true)
                                            val issues = SensingPermissions.setupIssues(
                                                status,
                                                coordinator.isListenerConnected(),
                                            )
                                            if (issues.isNotEmpty()) {
                                                snackbarHostState.showSnackbar(
                                                    context.getString(
                                                        R.string.set_auto_bookkeeping_enabled_with_issues,
                                                        context.getString(setupIssueShortLabel(issues.first())),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_listener_title),
                        subtitle = stringResource(
                            when {
                                !permissionStatus.hasNotificationListenerAccess ->
                                    R.string.set_auto_bookkeeping_listener_subtitle_no_access
                                diagnostics.isConnected ->
                                    R.string.set_auto_bookkeeping_listener_subtitle_connected
                                else -> R.string.set_auto_bookkeeping_listener_subtitle_disconnected
                            },
                        ),
                        leading = { LedgerIconTile(Icons.Outlined.Sensors) },
                        trailing = {
                            PermissionStatusBadge(
                                granted = diagnostics.isConnected,
                                grantedText = stringResource(R.string.set_auto_bookkeeping_status_connected),
                                missingText = stringResource(R.string.set_auto_bookkeeping_status_not_connected),
                            )
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_last_received_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_last_received_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.Update) },
                        value = lastReceivedText(context, diagnostics),
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_pending_entry_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_pending_entry_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.Inbox) },
                        value = stringResource(R.string.set_auto_bookkeeping_samples_count, pendingPaymentCount),
                        showChevron = true,
                        onClick = {
                            hapticNavigation()
                            navController.navigate(Routes.PENDING_PAYMENTS)
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_banner_delay_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_banner_delay_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.Timer) },
                        trailing = {
                            BannerDelayPicker(
                                seconds = bannerDelaySeconds,
                                onSelected = { seconds ->
                                    hapticLight()
                                    scope.launch { coordinator.setPaymentBannerDelaySeconds(seconds) }
                                },
                            )
                        },
                    )
                }
            }

            // 0-1. 可选的悬浮胶囊：默认关闭，还需要“显示悬浮窗”权限；没有权限时继续用通知
            item {
                LedgerGroup {
                    LedgerListRow(
                        title = stringResource(R.string.set_capsule_title),
                        subtitle = stringResource(R.string.set_capsule_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.PictureInPictureAlt) },
                        trailing = {
                            Switch(
                                checked = capsuleEnabled,
                                onCheckedChange = { enabled ->
                                    hapticLight()
                                    scope.launch { coordinator.setPaymentCapsuleEnabled(enabled) }
                                    if (enabled && !permissionStatus.canDrawOverlays) {
                                        openSettingsWithFeedback {
                                            SensingPermissions.openOverlayPermissionSettings(context)
                                        }
                                    }
                                },
                            )
                        },
                    )
                    if (capsuleEnabled) {
                        Column(
                            modifier = Modifier.padding(
                                start = LedgerSpacing.md, end = LedgerSpacing.md, bottom = LedgerSpacing.md,
                            ),
                            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                        ) {
                            Text(
                                text = stringResource(
                                    if (permissionStatus.canDrawOverlays) R.string.set_capsule_fallback_text
                                    else R.string.set_capsule_permission_text,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (!permissionStatus.canDrawOverlays) {
                                FilledTonalButton(
                                    onClick = {
                                        openSettingsWithFeedback {
                                            SensingPermissions.openOverlayPermissionSettings(context)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.set_capsule_permission_action)) }
                            }
                            if (SensingPermissions.isXiaomiFamilyDevice()) {
                                Text(
                                    text = stringResource(R.string.set_capsule_xiaomi_text),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                FilledTonalButton(
                                    onClick = {
                                        openSettingsWithFeedback {
                                            SensingPermissions.openXiaomiPermissionEditor(context)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.set_capsule_xiaomi_action)) }
                            }
                        }
                    }
                }
            }

            // 0a. 小米 / HyperOS 默认关闭悬浮通知，付款后看不到弹出的横幅
            if (SensingPermissions.isXiaomiFamilyDevice()) {
                item {
                    LedgerCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                        ) {
                            Icon(imageVector = Icons.Outlined.NotificationsActive, contentDescription = null)
                            Text(
                                text = stringResource(R.string.set_auto_bookkeeping_xiaomi_headsup_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = stringResource(R.string.set_auto_bookkeeping_xiaomi_headsup_text),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        FilledTonalButton(
                            onClick = {
                                openSettingsWithFeedback { SensingPermissions.openPaymentChannelSettings(context) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.set_auto_bookkeeping_action_open_channel_settings)) }
                    }
                }
            }

            // 0b. 实时记账暂时无法工作时的问题清单与一键处理
            if (visibleIssues.isNotEmpty()) {
                item {
                    LedgerCard(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.set_auto_bookkeeping_issue_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        visibleIssues.forEach { issue ->
                            Text(
                                text = stringResource(setupIssueDetailLabel(issue)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            when (issue) {
                                SensingSetupIssue.LISTENER_ACCESS_MISSING -> FilledTonalButton(
                                    onClick = {
                                        openSettingsWithFeedback {
                                            SensingPermissions.openNotificationListenerSettings(context)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.set_auto_bookkeeping_action_open_listener_settings)) }

                                SensingSetupIssue.LISTENER_NOT_CONNECTED -> Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                                ) {
                                    FilledTonalButton(
                                        onClick = { reconnectListener() },
                                        modifier = Modifier.weight(1f),
                                    ) { Text(stringResource(R.string.set_auto_bookkeeping_action_reconnect)) }
                                    FilledTonalButton(
                                        onClick = {
                                            openSettingsWithFeedback {
                                                SensingPermissions.openNotificationListenerSettings(context)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) { Text(stringResource(R.string.set_auto_bookkeeping_action_open_listener_settings)) }
                                }

                                SensingSetupIssue.POST_NOTIFICATIONS_MISSING -> FilledTonalButton(
                                    onClick = { grantPostNotifications() },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.set_auto_bookkeeping_action_grant_post)) }

                                SensingSetupIssue.PAYMENT_CHANNEL_BLOCKED,
                                SensingSetupIssue.PAYMENT_BANNER_DISABLED,
                                -> FilledTonalButton(
                                    onClick = {
                                        openSettingsWithFeedback {
                                            SensingPermissions.openPaymentChannelSettings(context)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.set_auto_bookkeeping_action_open_channel_settings)) }
                            }
                        }
                    }
                }
            }

            // 1. Android 13+ 侧载「允许受限制的设置」分步指引卡片
            item {
                LedgerCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.set_auto_bookkeeping_restricted_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    Text(
                        text = stringResource(R.string.set_auto_bookkeeping_restricted_steps),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.set_auto_bookkeeping_restricted_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                    )
                    LedgerButton(
                        onClick = {
                            openSettingsWithFeedback {
                                SensingPermissions.openAppDetailsSettings(context)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.set_auto_bookkeeping_open_app_info))
                    }
                }
            }

            // 2. 权限状态检测与一键引导
            item {
                LedgerGroup(title = stringResource(R.string.set_auto_bookkeeping_group_permissions)) {
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_perm_listener_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_perm_listener_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.NotificationsActive) },
                        trailing = {
                            PermissionStatusBadge(
                                granted = permissionStatus.hasNotificationListenerAccess,
                                grantedText = stringResource(R.string.set_auto_bookkeeping_status_granted),
                                missingText = stringResource(R.string.set_auto_bookkeeping_status_missing),
                            )
                        },
                        showChevron = true,
                        onClick = {
                            openSettingsWithFeedback {
                                SensingPermissions.openNotificationListenerSettings(context)
                            }
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_perm_post_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_perm_post_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.NotificationsNone) },
                        trailing = {
                            PermissionStatusBadge(
                                granted = permissionStatus.hasPostNotificationsPermission,
                                grantedText = stringResource(R.string.set_auto_bookkeeping_status_granted),
                                missingText = stringResource(R.string.set_auto_bookkeeping_status_missing),
                            )
                        },
                        showChevron = true,
                        onClick = { grantPostNotifications() },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_perm_battery_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_perm_battery_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.BatterySaver) },
                        trailing = {
                            PermissionStatusBadge(
                                granted = permissionStatus.isIgnoringBatteryOptimizations,
                                grantedText = stringResource(R.string.set_auto_bookkeeping_status_battery_ok),
                                missingText = stringResource(R.string.set_auto_bookkeeping_status_battery_limited),
                            )
                        },
                        showChevron = true,
                        onClick = {
                            openSettingsWithFeedback {
                                SensingPermissions.openBatteryOptimizationSettings(context)
                            }
                        },
                    )
                    // 小米系（小米 / 红米 / POCO）：系统会在清理后台时断开通知监听，需要自启动
                    if (SensingPermissions.isXiaomiFamilyDevice()) {
                        LedgerListRow(
                            title = stringResource(R.string.set_auto_bookkeeping_perm_autostart_title),
                            subtitle = stringResource(R.string.set_auto_bookkeeping_perm_autostart_subtitle),
                            leading = { LedgerIconTile(Icons.Outlined.PowerSettingsNew) },
                            showChevron = true,
                            onClick = {
                                openSettingsWithFeedback {
                                    SensingPermissions.openXiaomiAutostartSettings(context)
                                }
                            },
                        )
                    }
                }
            }

            // 2b. 识别不到付款时的自查清单
            item {
                LedgerCard {
                    Text(
                        text = stringResource(R.string.set_auto_bookkeeping_tips_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.set_auto_bookkeeping_tips_wechat),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(R.string.set_auto_bookkeeping_tips_battery),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (SensingPermissions.isXiaomiFamilyDevice()) {
                        Text(
                            text = stringResource(R.string.set_auto_bookkeeping_tips_xiaomi),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            // 3. 今日处理情况（只含次数与原因分类）
            item {
                LedgerGroup(title = stringResource(R.string.set_auto_bookkeeping_group_diag_today)) {
                    DiagnosticsSummary(diagnostics = diagnostics)
                }
            }

            // 4. 开发者诊断：脱敏样本收集（不影响实时记账）
            item {
                LedgerGroup(title = stringResource(R.string.set_auto_bookkeeping_group_sampling)) {
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_sampling_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_sampling_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.BugReport) },
                        trailing = {
                            Switch(
                                checked = samplingEnabled,
                                onCheckedChange = { enabled ->
                                    hapticLight()
                                    scope.launch {
                                        coordinator.setNotificationSamplingEnabled(enabled)
                                    }
                                },
                            )
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_samples_entry_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_samples_entry_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.Description) },
                        value = stringResource(R.string.set_auto_bookkeeping_samples_count, samples.size),
                        showChevron = true,
                        onClick = {
                            hapticNavigation()
                            navController.navigate(Routes.NOTIFICATION_SAMPLES)
                        },
                    )
                }
            }

            // 5. 本地隐私说明
            item {
                Text(
                    text = stringResource(R.string.set_auto_bookkeeping_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = LedgerSpacing.xs),
                )
            }

            // 6. 仅 Debug 构建可见的伪造通知调试注入入口（Release 为空实现）
            if (SensingDebugBridge.isSupported) {
                item {
                    SensingDebugBridge.DebugInjectionSection(
                        autoBookkeepingEnabled = autoBookkeepingEnabled,
                        samplingEnabled = samplingEnabled,
                        onOpenSamples = {
                            hapticNavigation()
                            navController.navigate(Routes.NOTIFICATION_SAMPLES)
                        },
                        onOpenPending = {
                            hapticNavigation()
                            navController.navigate(Routes.PENDING_PAYMENTS)
                        },
                    )
                }
            }
        }
    }
}

/** 「最近收到支付类通知」行右侧的值：今天只显示时间，更早显示日期与时间，并附来源大类。 */
private fun lastReceivedText(context: android.content.Context, diagnostics: SensingDiagnosticsSnapshot): String {
    val at = diagnostics.lastReceivedAt ?: return context.getString(R.string.set_auto_bookkeeping_last_received_none)
    val flags = if (DateUtils.isToday(at)) {
        DateUtils.FORMAT_SHOW_TIME
    } else {
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL
    }
    val time = DateUtils.formatDateTime(context, at, flags)
    val source = diagnostics.lastReceivedCategory?.let { context.getString(sourceCategoryLabel(it)) }
    return if (source == null) time else context.getString(R.string.set_auto_bookkeeping_last_received_value, time, source)
}

@Composable
private fun DiagnosticsSummary(diagnostics: SensingDiagnosticsSnapshot) {
    val today = diagnostics.today
    val context = LocalContext.current
    val sinceText = DateUtils.formatDateTime(context, diagnostics.processStartedAt, DateUtils.FORMAT_SHOW_TIME)
    LedgerCard {
        DiagnosticLine(R.string.set_auto_bookkeeping_diag_received, today.received)
        if (today.skippedOngoing > 0) {
            DiagnosticLine(R.string.set_auto_bookkeeping_diag_skipped_ongoing, today.skippedOngoing, indent = true)
        }
        DiagnosticLine(R.string.set_auto_bookkeeping_diag_prefilter_rejected, today.prefilterRejectedTotal)
        today.prefilterRejected.entries.sortedByDescending { it.value }.forEach { (reason, count) ->
            DiagnosticLine(prefilterReasonLabel(reason), count, indent = true)
        }
        if (today.droppedAutoBookkeepingOff > 0) {
            DiagnosticLine(R.string.set_auto_bookkeeping_diag_dropped_off, today.droppedAutoBookkeepingOff)
        }
        DiagnosticLine(R.string.set_auto_bookkeeping_diag_parse_ignored, today.parseIgnoredTotal)
        today.parseIgnored.entries.sortedByDescending { it.value }.forEach { (reason, count) ->
            DiagnosticLine(parseIgnoreReasonLabel(reason), count, indent = true)
        }
        if (today.duplicateIgnored > 0) {
            DiagnosticLine(R.string.set_auto_bookkeeping_diag_duplicate, today.duplicateIgnored)
        }
        DiagnosticLine(R.string.set_auto_bookkeeping_diag_recognized, today.recognized, emphasize = true)
        DiagnosticLine(R.string.set_auto_bookkeeping_diag_errors, today.errors)
        today.lastErrorClass?.let { errorClass ->
            Text(
                text = stringResource(R.string.set_auto_bookkeeping_diag_last_error, errorClass),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = LedgerSpacing.sm),
            )
        }
        Text(
            text = stringResource(R.string.set_auto_bookkeeping_diag_footnote, sinceText),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DiagnosticLine(
    @androidx.annotation.StringRes label: Int,
    count: Int,
    indent: Boolean = false,
    emphasize: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (indent) LedgerSpacing.sm else 0.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(label),
            style = if (indent) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = if (indent) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (emphasize) FontWeight.SemiBold else null,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.set_auto_bookkeeping_samples_count, count),
            style = if (indent) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasize) FontWeight.SemiBold else null,
        )
    }
}

@Composable
private fun PermissionStatusBadge(
    granted: Boolean,
    grantedText: String,
    missingText: String,
) {
    val bgColor = if (granted) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val fgColor = if (granted) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = if (granted) grantedText else missingText,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = fgColor,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** 「横幅弹出延迟」选择器：显示当前值，点开下拉选 立即 / 2 / 4 / 6 秒。 */
@Composable
private fun BannerDelayPicker(seconds: Int, onSelected: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    @Composable
    fun label(value: Int): String = if (value == 0) {
        stringResource(R.string.set_auto_bookkeeping_banner_delay_instant)
    } else {
        stringResource(R.string.set_auto_bookkeeping_banner_delay_seconds, value)
    }
    Box {
        TextButton(onClick = { expanded = true }) { Text(label(seconds)) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SettingsRepository.BANNER_DELAY_CHOICES.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(label(choice)) },
                    onClick = {
                        expanded = false
                        onSelected(choice)
                    },
                )
            }
        }
    }
}
