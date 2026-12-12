package io.github.twc528491.betterledger.sensing

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 支付感应相关系统权限状态快照（供自动记账权限引导页实时展示）。
 */
data class SensingPermissionStatus(
    val hasNotificationListenerAccess: Boolean,
    val hasPostNotificationsPermission: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val requiresRestrictedSettingsGuide: Boolean,
)

/**
 * 通知监听协调器：
 * - 将 [SettingsRepository] 中的采样模式开关（默认关闭）与 [SampleCollector] 统一绑定到
 *   [PaymentNotificationListenerService]；
 * - 统一封装通知使用权、通知发送权、电池优化状态检测与系统设置页跳转 Intent。
 */
class SensingCoordinator(
    private val context: Context,
    private val settings: SettingsRepository,
    val sampleCollector: SampleCollector,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val samplingEnabledCache = AtomicBoolean(false)

    val autoBookkeepingEnabled: Flow<Boolean> = settings.autoBookkeepingEnabled
    val notificationSamplingEnabled: Flow<Boolean> = settings.notificationSamplingEnabled
    val samples: StateFlow<List<CapturedNotificationSample>> = sampleCollector.samples

    init {
        PaymentNotificationListenerService.configure(
            sampleCollector = sampleCollector,
            isSamplingModeEnabled = { samplingEnabledCache.get() },
        )
        scope.launch {
            settings.notificationSamplingEnabled.collect { enabled ->
                samplingEnabledCache.set(enabled)
            }
        }
    }

    suspend fun setAutoBookkeepingEnabled(enabled: Boolean) {
        settings.setAutoBookkeepingEnabled(enabled)
    }

    suspend fun setNotificationSamplingEnabled(enabled: Boolean) {
        samplingEnabledCache.set(enabled)
        settings.setNotificationSamplingEnabled(enabled)
    }

    fun checkPermissionStatus(): SensingPermissionStatus = SensingPermissions.check(appContext)
}

/**
 * 系统权限检测与引导跳转工具（兼容 API 26–36）。
 */
object SensingPermissions {

    fun check(context: Context): SensingPermissionStatus = SensingPermissionStatus(
        hasNotificationListenerAccess = hasNotificationListenerAccess(context),
        hasPostNotificationsPermission = hasPostNotificationsPermission(context),
        isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(context),
        requiresRestrictedSettingsGuide = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
    )

    fun hasNotificationListenerAccess(context: Context): Boolean = runCatching {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }.getOrDefault(false)

    fun hasPostNotificationsPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            runCatching {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }.getOrDefault(true)
        }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)

    /**
     * 一键跳转本应用「应用信息」页，供 Android 13+ 侧载用户在右上角菜单（⋮）开启「允许受限制的设置」。
     */
    fun openAppDetailsSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent)
    }

    /**
     * 跳转系统「通知使用权」列表页。
     */
    fun openNotificationListenerSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppDetailsSettings(context)
    }

    /**
     * 跳转系统「应用通知设置」页（当 Android 13+ 拒绝弹窗授权或低版本关闭通知时兜底）。
     */
    fun openAppNotificationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppDetailsSettings(context)
    }

    /**
     * 跳转系统电池优化设置页（不申请敏感的 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 权限）。
     */
    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppDetailsSettings(context)
    }

    private fun launchSafely(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
