package io.github.twc528491.betterledger

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.navigation.LedgerApp
import io.github.twc528491.betterledger.ui.security.AppLockState
import io.github.twc528491.betterledger.ui.security.AppLockViewModel
import io.github.twc528491.betterledger.ui.security.LockedCover
import io.github.twc528491.betterledger.ui.security.SecurityLock
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.util.AppLanguage
import io.github.twc528491.betterledger.worker.RecurringChargeScheduler
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private lateinit var appLock: AppLockViewModel
    private lateinit var securityLock: SecurityLock

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = (application as LedgerApplication).container.settings
        appLock = ViewModelProvider(this, viewModelFactory { initializer { AppLockViewModel(settings) } })[AppLockViewModel::class]
        securityLock = SecurityLock(this, appLock)
        securityLock.reattachIfPrompting()
        lifecycleScope.launch {
            appLock.enabled.collect { enabled -> if (enabled != null) securityLock.hideFromRecents(enabled) }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                snapshotFlow { appLock.state }.collect { if (it == AppLockState.LOCKED) securityLock.promptIfLocked() }
            }
        }
        enableEdgeToEdge()
        // 深色模式与配色一起读取；读到之前只显示窗口背景，避免冷启动先画默认配色再跳变。
        val appearance = combine(settings.themeMode, settings.colorPalette) { mode, palette -> Appearance(mode, palette) }
        setContent {
            val container = (application as LedgerApplication).container
            val current by appearance.collectAsStateWithLifecycle(initialValue = null)
            val contentState = rememberSaveableStateHolder()
            current?.let { (themeMode, palette) ->
                LedgerTheme(mode = themeMode, palette = palette) {
                    when (appLock.state) {
                        // 上锁时整个应用内容（含对话框与底部面板）移出界面，页面位置与未保存的输入解锁后恢复。
                        AppLockState.UNLOCKED -> contentState.SaveableStateProvider("app") { LedgerApp(container) }
                        AppLockState.LOCKED -> LockedCover()
                        AppLockState.CHECKING -> Unit
                    }
                    // 重新上锁后界面已换成锁定页，可以重新显示（见 setContentHidden）。
                    LaunchedEffect(appLock.state) { contentView.alpha = 1f }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as LedgerApplication).launchBackground {
            RecurringChargeScheduler.enqueueCatchUp(applicationContext)
        }
        // 重新上锁时继续隐藏，直到界面换成锁定页；对话框与底部面板随应用内容移除，不需要恢复显示。
        if (!appLock.onStarted(SystemClock.elapsedRealtime())) setContentHidden(false)
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        appLock.onStopped(SystemClock.elapsedRealtime())
        // 必须在离开时就隐藏：回到前台时系统可能在 onStart 之前就显示窗口，那时再隐藏会闪出账目。
        if (appLock.enabled.value == true) setContentHidden(true)
    }

    /**
     * 隐藏或恢复本应用的全部窗口内容，包括对话框与底部面板（它们是独立窗口，Android 10 起才能取得）。
     * 用透明度而不是可见性：短暂离开再回来时，输入焦点不会丢失。
     */
    private fun setContentHidden(hidden: Boolean) {
        val alpha = if (hidden) 0f else 1f
        contentView.alpha = alpha
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WindowInspector.getGlobalWindowViews().filter { it !== window.decorView }.forEach { it.alpha = alpha }
        }
    }

    private val contentView: View get() = findViewById(android.R.id.content)
}

private data class Appearance(val themeMode: ThemeMode, val palette: ColorPalette)
