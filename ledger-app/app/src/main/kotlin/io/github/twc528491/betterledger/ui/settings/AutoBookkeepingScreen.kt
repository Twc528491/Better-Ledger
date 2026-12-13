package io.github.twc528491.betterledger.ui.settings

import android.Manifest
import android.os.Build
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
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.sensing.SensingDebugBridge
import io.github.twc528491.betterledger.sensing.SensingPermissions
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
 * - Android 13+ 侧载「允许受限制的设置」分步引导 + 一键跳转应用信息页；
 * - 通知使用权、通知发送权与电池无限制状态实时检测与跳转；
 * - 本机通知采样模式开关（默认关闭）与脱敏样本管理入口；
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

    val autoBookkeepingEnabled by container.sensingCoordinator.autoBookkeepingEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val samplingEnabled by container.sensingCoordinator.notificationSamplingEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val pendingPaymentCount by container.sensingCoordinator.pendingPaymentCount
        .collectAsStateWithLifecycle(initialValue = 0)
    val samples by container.sensingCoordinator.samples.collectAsStateWithLifecycle()

    var permissionStatus by remember { mutableStateOf(container.sensingCoordinator.checkPermissionStatus()) }
    var askedPostNotificationOnce by remember { mutableStateOf(false) }

    // 从系统设置返回时立即刷新权限状态，并在后台 IO 线程刷新过期样本。
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatus = container.sensingCoordinator.checkPermissionStatus()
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
        permissionStatus = container.sensingCoordinator.checkPermissionStatus()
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
            // 0. 实时自动记账总开关与待确认收件箱入口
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
                                        container.sensingCoordinator.setAutoBookkeepingEnabled(enabled)
                                    }
                                },
                            )
                        },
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
                    Button(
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
                        onClick = {
                            hapticNavigation()
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !permissionStatus.hasPostNotificationsPermission
                            ) {
                                postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openSettingsWithFeedback {
                                    SensingPermissions.openAppNotificationSettings(context)
                                }
                            }
                        },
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
                }
            }

            // 3. 采样模式开关（默认关闭）与脱敏样本管理入口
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
                                        container.sensingCoordinator.setNotificationSamplingEnabled(enabled)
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

            // 4. 本地隐私说明
            item {
                Text(
                    text = stringResource(R.string.set_auto_bookkeeping_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = LedgerSpacing.xs),
                )
            }

            // 5. 仅 Debug 构建可见的伪造通知调试注入入口（Release 为空实现）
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
