package io.github.twc528491.betterledger.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.sensing.SensingPermissionStatus

/**
 * 记住支付感应相关的系统权限状态，并在页面每次回到前台（例如从系统设置返回）时重新检测。
 */
@Composable
fun rememberSensingPermissionStatus(container: AppContainer): SensingPermissionStatus {
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf(container.sensingCoordinator.checkPermissionStatus()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = container.sensingCoordinator.checkPermissionStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return status
}
