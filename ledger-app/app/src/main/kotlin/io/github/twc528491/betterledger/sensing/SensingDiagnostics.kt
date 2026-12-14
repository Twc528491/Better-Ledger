package io.github.twc528491.betterledger.sensing

import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.ParseIgnoreReason
import io.github.twc528491.betterledger.domain.sensing.PrefilterRejectionReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId

/**
 * 通知监听服务与系统的连接状态。
 *
 * [NEVER_CONNECTED] 表示本次进程启动以来系统还没有回调过 `onListenerConnected`：
 * 即便设置里「通知使用权」显示已开启，服务也可能没有真正连上（小米 / HyperOS 等系统清理后台后常见）。
 */
enum class ListenerConnectionState { NEVER_CONNECTED, CONNECTED, DISCONNECTED }

/**
 * 当天（设备本地日期）的隐私安全计数：只有次数、枚举与异常类名，绝不包含任何通知正文、标题或 key。
 */
data class SensingDayCounters(
    val dayEpoch: Long = NO_DAY,
    /** 收到的白名单应用通知数（跳过常驻通知的也计入）。 */
    val received: Int = 0,
    /** 因为是常驻（ongoing）通知而跳过的数量。 */
    val skippedOngoing: Int = 0,
    val prefilterRejected: Map<PrefilterRejectionReason, Int> = emptyMap(),
    /** 通过预过滤但实时记账开关处于关闭状态而被丢弃的数量。 */
    val droppedAutoBookkeepingOff: Int = 0,
    val parseIgnored: Map<ParseIgnoreReason, Int> = emptyMap(),
    /** 与同一条通知重复回调而被忽略的数量。 */
    val duplicateIgnored: Int = 0,
    /** 成功识别并生成（或合并进）待确认记录的数量。 */
    val recognized: Int = 0,
    val errors: Int = 0,
    val lastErrorClass: String? = null,
) {
    val prefilterRejectedTotal: Int get() = prefilterRejected.values.sum()
    val parseIgnoredTotal: Int get() = parseIgnored.values.sum()

    companion object {
        const val NO_DAY: Long = Long.MIN_VALUE
    }
}

data class SensingDiagnosticsSnapshot(
    val listenerState: ListenerConnectionState = ListenerConnectionState.NEVER_CONNECTED,
    val lastConnectedAt: Long? = null,
    val lastDisconnectedAt: Long? = null,
    val lastRebindRequestedAt: Long? = null,
    val lastReceivedAt: Long? = null,
    val lastReceivedCategory: NotificationSourceCategory? = null,
    val today: SensingDayCounters = SensingDayCounters(),
    val processStartedAt: Long = 0L,
) {
    val isConnected: Boolean get() = listenerState == ListenerConnectionState.CONNECTED
}

/**
 * 支付感应诊断：记录监听服务连接状态与每日处理计数，用来查清「通知使用权显示已开启却完全没有识别」之类的问题。
 *
 * 隐私红线：只保存时间戳、来源大类枚举、拒绝 / 忽略原因枚举、计数与异常类名；
 * 绝不接收也绝不保存通知标题、正文、key 或异常 message。数据只存在于内存，进程结束即清空。
 */
class SensingDiagnostics(
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val lock = Any()
    private val state = MutableStateFlow(SensingDiagnosticsSnapshot(processStartedAt = clock()))

    val snapshot: StateFlow<SensingDiagnosticsSnapshot> = state

    fun onListenerConnected() = update {
        copy(
            listenerState = ListenerConnectionState.CONNECTED,
            lastConnectedAt = clock(),
        )
    }

    fun onListenerDisconnected() = update {
        copy(
            listenerState = ListenerConnectionState.DISCONNECTED,
            lastDisconnectedAt = clock(),
        )
    }

    fun onRebindRequested() = update { copy(lastRebindRequestedAt = clock()) }

    /** 收到一条白名单应用的通知（尚未预过滤）。 */
    fun recordReceived(category: NotificationSourceCategory?) = update {
        copy(
            lastReceivedAt = clock(),
            lastReceivedCategory = category ?: lastReceivedCategory,
            today = today.copy(received = today.received + 1),
        )
    }

    fun recordOngoingSkipped() = update {
        copy(today = today.copy(skippedOngoing = today.skippedOngoing + 1))
    }

    fun recordPrefilterRejected(reason: PrefilterRejectionReason) = update {
        copy(today = today.copy(prefilterRejected = today.prefilterRejected.increment(reason)))
    }

    /** 记录一条通知在正式处理环节的结果。 */
    fun recordFormalOutcome(outcome: FormalSignalOutcome) = update {
        val t = today
        copy(
            today = when (outcome) {
                is FormalSignalOutcome.AutoBookkeepingDisabled ->
                    t.copy(droppedAutoBookkeepingOff = t.droppedAutoBookkeepingOff + 1)
                is FormalSignalOutcome.ParseIgnored ->
                    t.copy(parseIgnored = t.parseIgnored.increment(outcome.reason))
                is FormalSignalOutcome.IgnoredSameNotification ->
                    t.copy(duplicateIgnored = t.duplicateIgnored + 1)
                is FormalSignalOutcome.Created,
                is FormalSignalOutcome.CrossSourceMerged,
                -> t.copy(recognized = t.recognized + 1)
            },
        )
    }

    /** 记录一次处理异常：只保留异常类名，不保留 message / 堆栈（可能带有通知内容）。 */
    fun recordProcessingError(error: Throwable) = update {
        copy(
            today = today.copy(
                errors = today.errors + 1,
                lastErrorClass = error.javaClass.simpleName.ifEmpty { error.javaClass.name },
            ),
        )
    }

    /** 跨天时把今日计数归零（供 UI 回到前台时调用；其余写入路径会自动处理）。 */
    fun refresh() = update { this }

    /**
     * 执行 [block]，把非取消类异常记入诊断计数后吞掉（返回 null）。
     * 用来替代会静默吞异常的 `runCatching`，同时保证协程取消仍然正常传播。
     */
    inline fun <T> guard(block: () -> T): T? = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        recordProcessingError(error)
        null
    }

    private inline fun update(transform: SensingDiagnosticsSnapshot.() -> SensingDiagnosticsSnapshot) {
        synchronized(lock) {
            val rolled = rollDay(state.value)
            state.value = rolled.transform()
        }
    }

    private fun rollDay(current: SensingDiagnosticsSnapshot): SensingDiagnosticsSnapshot {
        val day = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate().toEpochDay()
        return if (current.today.dayEpoch == day) current else current.copy(today = SensingDayCounters(dayEpoch = day))
    }

    private fun <K> Map<K, Int>.increment(key: K): Map<K, Int> = this + (key to ((this[key] ?: 0) + 1))

    companion object {
        /** 应用进程内共用的实例：监听服务、协调器与界面读写同一份数据。 */
        val shared: SensingDiagnostics by lazy { SensingDiagnostics() }
    }
}
