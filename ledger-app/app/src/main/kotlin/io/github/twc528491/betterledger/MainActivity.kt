package io.github.twc528491.betterledger

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.navigation.LedgerApp
import io.github.twc528491.betterledger.ui.security.SecurityLock
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.util.AppLanguage
import io.github.twc528491.betterledger.worker.RecurringChargeScheduler
import kotlinx.coroutines.flow.combine

class MainActivity : FragmentActivity() {

    private lateinit var securityLock: SecurityLock

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        securityLock = SecurityLock(this)
        enableEdgeToEdge()
        val settings = (application as LedgerApplication).container.settings
        // 深色模式与配色一起读取；读到之前只显示窗口背景，避免冷启动先画默认配色再跳变。
        val appearance = combine(settings.themeMode, settings.colorPalette) { mode, palette -> Appearance(mode, palette) }
        setContent {
            val container = (application as LedgerApplication).container
            val current by appearance.collectAsStateWithLifecycle(initialValue = null)
            current?.let { (themeMode, palette) ->
                LedgerTheme(mode = themeMode, palette = palette) {
                    LedgerApp(container)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as LedgerApplication).launchBackground {
            RecurringChargeScheduler.enqueueCatchUp(applicationContext)
        }
        securityLock.checkAndPromptIfNeeded()
    }

    override fun onStop() {
        super.onStop()
        securityLock.onStopped()
    }
}

private data class Appearance(val themeMode: ThemeMode, val palette: ColorPalette)
