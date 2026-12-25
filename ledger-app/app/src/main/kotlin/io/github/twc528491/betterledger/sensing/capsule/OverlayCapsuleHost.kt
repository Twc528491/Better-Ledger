package io.github.twc528491.betterledger.sensing.capsule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import io.github.twc528491.betterledger.sensing.NotificationActionReceiver
import io.github.twc528491.betterledger.sensing.SensingPermissions
import io.github.twc528491.betterledger.ui.theme.Appearance
import kotlinx.coroutines.flow.Flow

/**
 * 用系统悬浮窗（`TYPE_APPLICATION_OVERLAY`）承载胶囊和面板，窗口与动画见 [CapsuleWindows]。
 *
 * - 不拿焦点，不影响下面 App 的键盘和返回键；收着时窗口只比胶囊大一圈，其余区域照常可点；
 * - 锁屏、熄屏、横屏时不显示，显示期间变成这些状态立即收起；
 * - 系统拒绝添加窗口（权限被收回、厂商限制）时返回 false，由调用方改用通知。
 */
class OverlayCapsuleHost(
    context: Context,
    private val appearance: Flow<Appearance>,
    /** 打开应用去新建账户。 */
    private val openAccounts: () -> Unit,
) : CapsuleHost {

    private val appContext = context.applicationContext
    private val displayManager = appContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private var windows: CapsuleWindows? = null
    private var controller: PaymentCapsuleController? = null

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            controller?.interrupt()
        }
    }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && !isPortrait()) controller?.interrupt()
        }
    }

    override fun canShow(): Boolean =
        SensingPermissions.canDrawOverlays(appContext) &&
            (appContext.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive &&
            !NotificationActionReceiver.isDeviceLocked(appContext) &&
            isPortrait()

    override fun attach(controller: PaymentCapsuleController, from: CapsuleScreen?): Boolean {
        detach(isImmediate = true)
        val created = CapsuleWindows(appContext, controller, appearance, from, openAccounts)
        if (!created.show()) return false
        windows = created
        this.controller = controller
        ContextCompat.registerReceiver(
            appContext, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        return true
    }

    override fun detach(isImmediate: Boolean) {
        val current = windows ?: return
        windows = null
        controller = null
        runCatching { appContext.unregisterReceiver(screenOffReceiver) }
        displayManager.unregisterDisplayListener(displayListener)
        if (isImmediate) current.remove() else current.leave()
    }

    override fun yieldTo(screen: CapsuleScreen, onDone: () -> Unit) {
        windows?.yieldTo(screen, onDone) ?: super.yieldTo(screen, onDone)
    }

    override fun stopYielding() {
        windows?.stopYielding()
    }

    override fun timeoutMs(baseMs: Long): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return baseMs
        val manager = appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return baseMs
        return manager.getRecommendedTimeoutMillis(
            baseMs.toInt(),
            AccessibilityManager.FLAG_CONTENT_CONTROLS or AccessibilityManager.FLAG_CONTENT_TEXT,
        ).toLong()
    }

    /** 按实际屏幕方向判断；本应用的 Configuration 在后台时不一定跟着别的 App 旋转。 */
    @Suppress("DEPRECATION")
    private fun isPortrait(): Boolean {
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return true
        val size = Point().also(display::getRealSize)
        return size.y >= size.x
    }
}
