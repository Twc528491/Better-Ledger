package io.github.twc528491.betterledger.sensing.capsule

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.sensing.NotificationActionReceiver
import io.github.twc528491.betterledger.sensing.SensingPermissions
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.util.LocaleContext
import kotlinx.coroutines.flow.combine

/**
 * 用系统悬浮窗（`TYPE_APPLICATION_OVERLAY`）承载胶囊。
 *
 * - 不拿焦点、没有输入框，不影响下面 App 的键盘和返回键；窗口只有胶囊或卡片那么大，其余区域照常可点；
 * - 锁屏、熄屏、横屏时不显示，显示期间变成这些状态立即收起；
 * - 系统拒绝添加窗口（权限被收回、厂商限制）时返回 false，由调用方改用通知。
 */
class OverlayCapsuleHost(
    context: Context,
    private val settings: SettingsRepository,
) : CapsuleHost {

    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val displayManager = appContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private var window: Window? = null

    override fun canShow(): Boolean =
        SensingPermissions.canDrawOverlays(appContext) &&
            (appContext.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive &&
            !NotificationActionReceiver.isDeviceLocked(appContext) &&
            isPortrait()

    override fun attach(controller: PaymentCapsuleController): Boolean {
        detach()
        val created = Window(controller)
        return runCatching { created.show() }
            .onSuccess { window = created }
            .onFailure { created.dismiss() }
            .isSuccess
    }

    override fun detach() {
        window?.dismiss()
        window = null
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

    private inner class Window(private val controller: PaymentCapsuleController) {
        private val owner = OverlayViewOwner()
        private val root = OverlayRoot(
            ContextThemeWrapper(LocaleContext.of(appContext), R.style.Theme_Ledger),
            onOutsideTouch = controller::collapse,
        )
        private var isShown = false

        private val screenOffReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = controller.interrupt()
        }
        private val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY && !isPortrait()) controller.interrupt()
            }
        }

        fun show() {
            root.setViewTreeLifecycleOwner(owner)
            root.setViewTreeSavedStateRegistryOwner(owner)
            root.addView(
                ComposeView(root.context).apply {
                    setContent {
                        val state by controller.state.collectAsState()
                        val appearance by remember {
                            combine(settings.themeMode, settings.colorPalette, ::Pair)
                        }.collectAsState(initial = null)
                        val shown = state
                        val look = appearance
                        if (shown != null && look != null) {
                            LedgerTheme(mode = look.first, palette = look.second) {
                                PaymentCapsule(shown, controller)
                            }
                        }
                    }
                },
            )
            windowManager.addView(root, layoutParams())
            isShown = true
            ContextCompat.registerReceiver(
                appContext, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        }

        fun dismiss() {
            runCatching { appContext.unregisterReceiver(screenOffReceiver) }
            displayManager.unregisterDisplayListener(displayListener)
            owner.destroy()
            if (isShown) runCatching { windowManager.removeViewImmediate(root) }
            isShown = false
        }

        private fun layoutParams() = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            title = "Better Ledger"
            // 全屏页面隐藏状态栏时，仍留在原来状态栏（与挖孔）下方。
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) isFitInsetsIgnoringVisibility = true
        }
    }
}

/** 点到窗口以外时系统会送来 `ACTION_OUTSIDE`，触摸本身仍交给下面的 App。 */
@SuppressLint("ViewConstructor")
private class OverlayRoot(context: Context, private val onOutsideTouch: () -> Unit) : FrameLayout(context) {
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onOutsideTouch()
            return true
        }
        return super.dispatchTouchEvent(event)
    }
}

/** Compose 需要的生命周期；悬浮窗不属于任何 Activity，因此自带一份。 */
private class OverlayViewOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)

    init {
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
