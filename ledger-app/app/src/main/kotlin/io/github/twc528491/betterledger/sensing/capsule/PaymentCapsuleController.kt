package io.github.twc528491.betterledger.sensing.capsule

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.sensing.PaymentNotificationKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 候选分类：[label] 用于窄按钮（末级名称，重名时带父级），[fullLabel] 为“父 / 子”。 */
data class CapsuleChoice(val category: Category, val label: String, val fullLabel: String)

/** 胶囊要显示的一笔待确认付款。只含本笔付款自己的信息，绝不含余额、本月支出或历史账单。 */
data class CapsuleItem(
    val paymentId: String,
    val kind: PaymentNotificationKind,
    val type: TransactionType,
    val amountText: String,
    /** “支出 · 微信支付”。 */
    val sourceText: String,
    /** 需要核对的原因，如“疑似重复”；没有具体原因时为 null。 */
    val reviewReason: String?,
    val choices: List<CapsuleChoice>,
    val predictedCategoryId: String?,
)

sealed interface CapsulePhase {
    /** 小胶囊，计时后自动消失。 */
    data object Collapsed : CapsulePhase

    /** 展开的卡片，不计时。 */
    data class Expanded(val busy: Boolean = false) : CapsulePhase

    /** 已记账，短时间内可以撤销。 */
    data class Recorded(val transactionId: String, val busy: Boolean = false) : CapsulePhase
}

data class CapsuleState(
    val item: CapsuleItem,
    val phase: CapsulePhase = CapsulePhase.Collapsed,
    /** 排在这笔后面的付款数。 */
    val waiting: Int = 0,
    val selectedId: String? = item.predictedCategoryId,
    /** 当前选中的分类来自预测；用户点过候选后为 false。 */
    val isPredicted: Boolean = item.predictedCategoryId != null,
) {
    val selected: CapsuleChoice? get() = item.choices.firstOrNull { it.category.id == selectedId }

    val needsReview: Boolean get() = item.kind == PaymentNotificationKind.REVIEW

    val canRecord: Boolean
        get() = !needsReview && (item.type == TransactionType.TRANSFER || selected != null)
}

sealed interface CapsuleRecordResult {
    data class Recorded(val transactionId: String) : CapsuleRecordResult
    data object NeedsReview : CapsuleRecordResult

    /** 已经在别处记账、忽略或删除。 */
    data object AlreadyHandled : CapsuleRecordResult
}

/** 胶囊能做的事，由 `SensingCoordinator` 实现。 */
interface CapsuleActions {
    suspend fun record(paymentId: String, categoryId: String?): CapsuleRecordResult

    /** 账单移入回收站并恢复待确认记录；失败时两者都不变。 */
    suspend fun undo(paymentId: String, transactionId: String): Boolean

    /** 付款仍待确认时补一条通知；[silent] 为 true 时不响、不弹横幅。 */
    suspend fun leaveNotification(paymentId: String, silent: Boolean)

    /** @param chosenCategoryId 用户改选过的分类；仍是预测时为 null。 */
    fun openDetails(paymentId: String, chosenCategoryId: String?)
}

/** 承载胶囊的窗口。 */
interface CapsuleHost {
    /** 现在能否显示：有权限、已解锁、亮屏、竖屏。 */
    fun canShow(): Boolean

    /** 添加窗口；系统拒绝时返回 false。 */
    fun attach(controller: PaymentCapsuleController): Boolean

    fun detach()

    /** 按无障碍设置里的“操作等待时间”放宽 [baseMs]。 */
    fun timeoutMs(baseMs: Long): Long = baseMs
}

/** 没有悬浮窗能力时使用：永远不显示。 */
object NoCapsuleHost : CapsuleHost {
    override fun canShow() = false
    override fun attach(controller: PaymentCapsuleController) = false
    override fun detach() = Unit
}

/**
 * 悬浮胶囊的状态机：小胶囊 → 展开 → 已记账（可撤销）。
 *
 * - 同一时间只显示一笔，其余排队依次显示；
 * - 胶囊消失不等于忽略：付款留在待确认收件箱，并补一条静音通知；
 * - 锁屏、横屏等不能再显示时 [interrupt]，全部改用通知；
 * - 同一笔付款不会既有胶囊又有通知：[offer] 返回 true 后由胶囊负责，离开胶囊时才发通知。
 *
 * 所有方法都必须在主线程调用。
 */
class PaymentCapsuleController(
    private val scope: CoroutineScope,
    private val host: CapsuleHost,
    private val actions: CapsuleActions,
) {
    private val _state = MutableStateFlow<CapsuleState?>(null)
    val state: StateFlow<CapsuleState?> = _state.asStateFlow()

    private val queue = ArrayDeque<CapsuleItem>()
    private var timer: Job? = null

    /** @return 胶囊是否接手这笔付款；false 时应改用通知。 */
    fun offer(item: CapsuleItem): Boolean {
        val current = _state.value
        if (current?.item?.paymentId == item.paymentId) {
            // 同一笔付款有了新信息（例如与银行短信合并）；正在记账或已记账时不打断。
            if (!current.isSettled()) {
                val keepsChoice = !current.isPredicted && item.choices.any { it.category.id == current.selectedId }
                val updated = CapsuleState(item, current.phase, current.waiting)
                _state.value = if (keepsChoice) {
                    updated.copy(selectedId = current.selectedId, isPredicted = false)
                } else {
                    updated
                }
                if (current.phase == CapsulePhase.Collapsed) startTimer(COLLAPSED_MS, ::leaveAndAdvance)
            }
            return true
        }
        if (!host.canShow()) return false
        if (current == null) {
            _state.value = CapsuleState(item)
            if (!host.attach(this)) {
                _state.value = null
                return false
            }
            startTimer(COLLAPSED_MS, ::leaveAndAdvance)
            return true
        }
        val index = queue.indexOfFirst { it.paymentId == item.paymentId }
        if (index >= 0) queue[index] = item else queue.addLast(item)
        _state.value = current.copy(waiting = queue.size)
        return true
    }

    fun expand() {
        val current = _state.value ?: return
        if (current.phase != CapsulePhase.Collapsed) return
        timer?.cancel()
        _state.value = current.copy(phase = CapsulePhase.Expanded())
    }

    /** 点了卡片以外的地方：缩回胶囊，重新计时。 */
    fun collapse() {
        val current = _state.value ?: return
        if (current.phase != CapsulePhase.Expanded(busy = false)) return
        _state.value = current.copy(phase = CapsulePhase.Collapsed)
        startTimer(COLLAPSED_MS, ::leaveAndAdvance)
    }

    /** 上滑收起：待确认的付款改留通知；已记账的直接消失。 */
    fun swipeAway() {
        when (val phase = _state.value?.phase) {
            CapsulePhase.Collapsed -> leaveAndAdvance()
            is CapsulePhase.Recorded -> if (!phase.busy) advance()
            is CapsulePhase.Expanded, null -> Unit
        }
    }

    /** 点候选只切换选中，不记账。 */
    fun select(categoryId: String) {
        val current = _state.value ?: return
        if (current.phase != CapsulePhase.Expanded(busy = false) || current.needsReview) return
        if (current.item.choices.none { it.category.id == categoryId }) return
        _state.value = current.copy(selectedId = categoryId, isPredicted = false)
    }

    fun record() {
        val current = _state.value ?: return
        if (current.phase != CapsulePhase.Expanded(busy = false) || !current.canRecord) return
        val paymentId = current.item.paymentId
        _state.value = current.copy(phase = CapsulePhase.Expanded(busy = true))
        scope.launch {
            val result = actions.record(paymentId, current.selected?.category?.id)
            val now = _state.value?.takeIf { it.item.paymentId == paymentId }
            when (result) {
                is CapsuleRecordResult.Recorded -> if (now != null) {
                    _state.value = now.copy(phase = CapsulePhase.Recorded(result.transactionId))
                    startTimer(RECORDED_MS, ::advance)
                }
                CapsuleRecordResult.NeedsReview -> if (now != null) {
                    _state.value = now.copy(
                        item = now.item.copy(kind = PaymentNotificationKind.REVIEW),
                        phase = CapsulePhase.Expanded(),
                    )
                } else {
                    // 记账途中锁屏或转横屏，胶囊已经不在了。
                    actions.leaveNotification(paymentId, silent = true)
                }
                CapsuleRecordResult.AlreadyHandled -> if (now != null) advance()
            }
        }
    }

    fun undo() {
        val current = _state.value ?: return
        val phase = current.phase as? CapsulePhase.Recorded ?: return
        if (phase.busy) return
        val paymentId = current.item.paymentId
        timer?.cancel()
        _state.value = current.copy(phase = phase.copy(busy = true))
        scope.launch {
            val undone = actions.undo(paymentId, phase.transactionId)
            val now = _state.value?.takeIf { it.item.paymentId == paymentId }
            when {
                now == null -> if (undone) actions.leaveNotification(paymentId, silent = true)
                undone -> {
                    _state.value = now.copy(phase = CapsulePhase.Collapsed)
                    startTimer(COLLAPSED_MS, ::leaveAndAdvance)
                }
                else -> {
                    // 没撤成就仍是已记账，留着按钮可以再点。
                    _state.value = now.copy(phase = phase)
                    startTimer(RECORDED_MS, ::advance)
                }
            }
        }
    }

    /**
     * “更多”或“去核对”：打开记账小窗。排队的其他付款一并改留通知，免得胶囊盖在小窗上；
     * 本笔也留一条静音通知，厂商系统拦下后台弹出界面时仍有入口（记账或忽略后通知会撤掉）。
     */
    fun openDetails() {
        val current = _state.value ?: return
        if (current.phase != CapsulePhase.Expanded(busy = false)) return
        actions.openDetails(current.item.paymentId, current.selectedId.takeIf { !current.isPredicted })
        close(silentForWaiting = true)
    }

    /** 付款已在别处记账、忽略或删除。 */
    fun onHandled(paymentId: String) {
        val current = _state.value ?: return
        if (current.item.paymentId == paymentId) {
            if (!current.isSettled()) advance()
            return
        }
        if (queue.removeAll { it.paymentId == paymentId }) {
            _state.value = current.copy(waiting = queue.size)
        }
    }

    /** 锁屏、横屏、关闭开关等：立即收起，待确认的付款全部改用通知。 */
    fun interrupt() = close(silentForWaiting = false)

    private fun close(silentForWaiting: Boolean) {
        val current = _state.value ?: return
        val waiting = queue.map { it.paymentId }
        queue.clear()
        val leavesCurrent = !current.isSettled()
        advance()
        scope.launch {
            if (leavesCurrent) actions.leaveNotification(current.item.paymentId, silent = true)
            waiting.forEach { actions.leaveNotification(it, silent = silentForWaiting) }
        }
    }

    private fun leaveAndAdvance() {
        val paymentId = _state.value?.item?.paymentId ?: return
        advance()
        scope.launch { actions.leaveNotification(paymentId, silent = true) }
    }

    /** 显示下一笔；没有了就移除窗口。 */
    private fun advance() {
        timer?.cancel()
        val next = queue.removeFirstOrNull()
        if (next == null) {
            _state.value = null
            host.detach()
            return
        }
        _state.value = CapsuleState(next, waiting = queue.size)
        startTimer(COLLAPSED_MS, ::leaveAndAdvance)
    }

    /** 正在记账或已经记账：结果由 [record] / [undo] 自己收尾。 */
    private fun CapsuleState.isSettled(): Boolean =
        phase is CapsulePhase.Recorded || phase == CapsulePhase.Expanded(busy = true)

    private fun startTimer(baseMs: Long, onTimeout: () -> Unit) {
        timer?.cancel()
        timer = scope.launch {
            delay(host.timeoutMs(baseMs))
            timer = null
            onTimeout()
        }
    }

    companion object {
        const val COLLAPSED_MS = 8_000L
        const val RECORDED_MS = 3_000L
    }
}
