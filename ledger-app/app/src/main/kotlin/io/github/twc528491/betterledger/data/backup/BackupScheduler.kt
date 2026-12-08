package io.github.twc528491.betterledger.data.backup

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import io.github.twc528491.betterledger.worker.BackupWorker
import java.util.concurrent.TimeUnit

/** 自动备份调度（WorkManager 每日 best-effort，不要求固定精确时间）。 */
object BackupScheduler {

    private const val UNIQUE_WORK_NAME = "ledger-auto-backup"

    /** 启动时补排：自动备份默认开启，首次安装或更新后无需用户再去设置里打开。已排定的不重置。 */
    fun ensureScheduled(context: Context) = enqueue(context, ExistingPeriodicWorkPolicy.KEEP)

    fun enable(context: Context) = enqueue(context, ExistingPeriodicWorkPolicy.UPDATE)

    private fun enqueue(context: Context, policy: ExistingPeriodicWorkPolicy) {
        val request = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            policy,
            request,
        )
    }

    fun disable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
