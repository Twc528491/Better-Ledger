package io.github.twc528491.betterledger.sensing

import androidx.compose.runtime.Composable

/**
 * Release 构建空实现：确保调试注入 UI 与伪造通知逻辑零代码进入正式发布包。
 */
object SensingDebugBridge {
    const val isSupported: Boolean = false

    @Composable
    fun DebugInjectionSection(
        autoBookkeepingEnabled: Boolean,
        samplingEnabled: Boolean,
        onOpenSamples: () -> Unit,
        onOpenPending: () -> Unit,
    ) = Unit
}
