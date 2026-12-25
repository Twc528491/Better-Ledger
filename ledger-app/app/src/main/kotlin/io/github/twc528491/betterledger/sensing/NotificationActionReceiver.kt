package io.github.twc528491.betterledger.sensing

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.twc528491.betterledger.LedgerApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 支付感应通知快捷动作接收器（“记为 …”“忽略”，以及结果通知里的“撤销”）。
 *
 * 合规与安全红线：
 * 1. 所有快捷 Action 在 [PaymentNotificationPresenter] 侧均配置 `setAuthenticationRequired(true)`（Android 12+）；
 * 2. 本入口同时校验 `KeyguardManager.isKeyguardLocked || isDeviceLocked`，兼容 API 26–30（Android 8–11）
 *    在锁屏状态下拒绝执行，避免未解锁越权写账；
 * 3. 后台数据库写入严格通过 `goAsync()` 保活，并在 `try / finally` 中调用 `pendingResult.finish()` 与
 *    安全超时，防止进程在写库完成前被系统挂起或回收。
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in setOf(ACTION_QUICK_CONFIRM, ACTION_DISMISS, ACTION_UNDO)) return
        val paymentId = intent.getStringExtra(EXTRA_PAYMENT_ID)?.takeIf { it.isNotBlank() } ?: return

        // API 26–30（以及全版本二次兜底）：锁屏态下严禁执行任何记账或忽略操作。
        if (isDeviceLocked(context)) return

        val app = context.applicationContext as? LedgerApplication ?: return
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                withTimeoutOrNull(ASYNC_TIMEOUT_MS) {
                    when (action) {
                        ACTION_QUICK_CONFIRM -> app.container.sensingCoordinator.handleQuickConfirmAction(paymentId)
                        ACTION_DISMISS -> app.container.sensingCoordinator.handleDismissAction(paymentId)
                        ACTION_UNDO -> app.container.sensingCoordinator
                            .handleUndoAction(paymentId, intent.getStringExtra(EXTRA_TRANSACTION_ID))
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_QUICK_CONFIRM =
            "io.github.twc528491.betterledger.action.QUICK_CONFIRM_PAYMENT"
        const val ACTION_DISMISS =
            "io.github.twc528491.betterledger.action.DISMISS_PENDING_PAYMENT"
        const val ACTION_UNDO =
            "io.github.twc528491.betterledger.action.UNDO_PAYMENT"
        const val EXTRA_PAYMENT_ID = "extra_payment_id"
        const val EXTRA_TRANSACTION_ID = "extra_transaction_id"

        private const val ASYNC_TIMEOUT_MS = 8_000L
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        internal fun isDeviceLocked(context: Context): Boolean {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                ?: return false
            return km.isKeyguardLocked || km.isDeviceLocked
        }
    }
}
