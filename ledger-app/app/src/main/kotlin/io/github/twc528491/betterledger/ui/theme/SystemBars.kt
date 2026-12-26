package io.github.twc528491.betterledger.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** 状态栏、导航栏的图标深浅跟随应用内实际主题；[statusBarOnDark] 为 true 时状态栏后面是深色，用浅色图标。 */
@Composable
fun SystemBarIcons(statusBarOnDark: Boolean = LocalLedgerDarkTheme.current) {
    val view = LocalView.current
    val dark = LocalLedgerDarkTheme.current
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !statusBarOnDark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
