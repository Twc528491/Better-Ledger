package io.github.twc528491.betterledger

import android.app.Application
import android.content.Context
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.backup.BackupScheduler
import io.github.twc528491.betterledger.util.AppLanguage
import io.github.twc528491.betterledger.util.AppStrings
import io.github.twc528491.betterledger.worker.RecurringChargeScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class LedgerApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var container: AppContainer
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        AppStrings.init(this)
        container = AppContainer(this)
        // 已授权通知使用权却没连上监听服务时（系统清理后台后常见），启动后主动请求系统重新绑定。
        container.sensingCoordinator.scheduleStartupRebindCheck()
        applicationScope.launch {
            RecurringChargeScheduler.ensurePeriodic(this@LedgerApplication)
            if (container.settings.autoBackupEnabled.first()) BackupScheduler.ensureScheduled(this@LedgerApplication)
        }
    }

    fun launchBackground(block: suspend () -> Unit) {
        applicationScope.launch { block() }
    }
}
