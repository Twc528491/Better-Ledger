package io.github.twc528491.betterledger.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import io.github.twc528491.betterledger.ui.theme.findActivity

/** 真正离开页面时执行 [onLeave]；旋转屏幕、切换深浅色或语言引起的重建不算离开。 */
@Composable
fun OnLeave(onLeave: () -> Unit) {
    val activity = LocalContext.current.findActivity()
    val leave by rememberUpdatedState(onLeave)
    DisposableEffect(activity) {
        onDispose { if (activity?.isChangingConfigurations != true) leave() }
    }
}
