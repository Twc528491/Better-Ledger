package io.github.twc528491.betterledger.sensing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * 把「待确认账单横幅」推迟若干秒再弹出，避开支付 App 自家横幅（如微信）同一瞬间弹出造成的遮盖。
 *
 * 只推迟横幅：识别与写入待确认收件箱照常立即发生，所以进程在等待期间被杀也不会丢账，只是少一次横幅。
 * 等待结束后，由 [post] 再确认该记录仍未处理（用户可能已在 App 内确认 / 忽略，或已被合并）才会真正弹出。
 * 不依赖 AlarmManager / WorkManager：只用协程延时，且不会阻塞监听服务线程。
 *
 * @param post 弹出横幅；返回前应自行复查记录是否仍为待确认。
 */
class DelayedBannerScheduler(
    private val scope: CoroutineScope,
    private val post: suspend (paymentId: String) -> Unit,
) {
    private val jobs = ConcurrentHashMap<String, Job>()

    /** 当前仍在等待弹出的横幅数量（测试与诊断用）。 */
    val waitingCount: Int get() = jobs.size

    /**
     * 安排弹出；[delayMillis] <= 0 时立即在当前协程里弹出。同一记录重复安排会取代之前尚未弹出的那次。
     */
    suspend fun schedule(paymentId: String, delayMillis: Long) {
        jobs.remove(paymentId)?.cancel()
        if (delayMillis <= 0L) {
            post(paymentId)
            return
        }
        val job = scope.launch {
            delay(delayMillis)
            post(paymentId)
        }
        jobs[paymentId] = job
        job.invokeOnCompletion { jobs.remove(paymentId, job) }
    }

    /** 记录已确认 / 忽略时调用：取消还没弹出的横幅。 */
    fun cancel(paymentId: String) {
        jobs.remove(paymentId)?.cancel()
    }

    fun cancelAll(paymentIds: Collection<String>) {
        paymentIds.forEach(::cancel)
    }
}
