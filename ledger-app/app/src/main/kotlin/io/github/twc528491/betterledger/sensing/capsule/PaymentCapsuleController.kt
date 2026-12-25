package io.github.twc528491.betterledger.sensing.capsule

import io.github.twc528491.betterledger.ui.quickadd.PanelView
import io.github.twc528491.betterledger.ui.quickadd.QuickAddActions
import io.github.twc528491.betterledger.ui.quickadd.QuickAddUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 胶囊背后的一笔待确认付款：内容、草稿与操作，悬浮窗和记账页用的是同一份。 */
interface CapsulePayment {
    val paymentId: String
    val uiState: StateFlow<QuickAddUiState>

    /** 面板停在哪里。 */
    val view: PanelView
    val actions: QuickAddActions

    fun reload()

    /** 撤销刚才的记账或忽略，回到填写状态。 */
    fun undo()
}

enum class CapsulePlace {
    /** 小胶囊，计时后自动消失。 */
    CAPSULE,

    /** 展开的面板，不计时。 */
    PANEL,

    /** 已记账或已忽略，短时间内可以撤销。 */
    RESULT,
}

data class CapsuleState(
    val payment: CapsulePayment,
    val place: CapsulePlace = CapsulePlace.CAPSULE,
    /** 排在这笔后面的付款数。 */
    val waiting: Int = 0,
    /** 记账页正在显示这一笔，悬浮窗什么都不画；为 null 时由悬浮窗显示。 */
    val screen: CapsuleScreen? = null,
)

/** 正在显示一笔付款的记账页。 */
interface CapsuleScreen {
    /** 悬浮窗已在同一位置画好同样的胶囊：不再画任何内容，随后结束。 */
    fun vanish()
}

/** 胶囊要外界做的事，由 `SensingCoordinator` 实现。 */
interface CapsuleActions {
    /** 付款仍待确认时补一条通知；[silent] 为 true 时不响、不弹横幅。 */
    suspend fun leaveNotification(paymentId: String, silent: Boolean)

    /** 打开记账页，显示全版面板。 */
    fun openScreen(paymentId: String)

    /** 不再显示这一笔，草稿可以按需清理。 */
    fun onReleased(paymentId: String)
}

/** 承载胶囊的悬浮窗。它观察 [PaymentCapsuleController.state]，自己负责动画和换窗口。 */
interface CapsuleHost {
    /** 现在能否显示：有权限、已解锁、亮屏、竖屏。 */
    fun canShow(): Boolean

    /**
     * 添加窗口；系统拒绝时返回 false。
     * [from] 不为空时，第一颗胶囊接在记账页已经画好的位置上，画好后让它消失。
     */
    fun attach(controller: PaymentCapsuleController, from: CapsuleScreen? = null): Boolean

    /** 移除窗口；[isImmediate] 为 false 时先播完离开的动画。 */
    fun detach(isImmediate: Boolean)

    /** 按无障碍设置里的“操作等待时间”放宽 [baseMs]。 */
    fun timeoutMs(baseMs: Long): Long = baseMs
}

/** 没有悬浮窗能力时使用：永远不显示。 */
object NoCapsuleHost : CapsuleHost {
    override fun canShow() = false
    override fun attach(controller: PaymentCapsuleController, from: CapsuleScreen?) = false
    override fun detach(isImmediate: Boolean) = Unit
}

/**
 * 付款弹窗的状态机：小胶囊 → 面板 → 结果（可撤销）。
 *
 * - 同一时间只显示一笔，其余排队依次显示；面板或记账页开着时队伍暂停，不清空；
 * - 胶囊消失不等于忽略：付款留在待确认收件箱，并补一条静音通知；
 * - 锁屏、横屏等不能再显示时 [interrupt]，全部改用通知；
 * - 同一笔付款不会既有胶囊又有通知：[offer] 返回 true 后由这里负责，离开时才发通知。
 *
 * 记账、忽略和撤销都由 [CapsulePayment] 自己完成，这里只看结果。所有方法都必须在主线程调用。
 */
class PaymentCapsuleController(
    private val scope: CoroutineScope,
    private val host: CapsuleHost,
    private val actions: CapsuleActions,
) {
    private val _state = MutableStateFlow<CapsuleState?>(null)
    val state: StateFlow<CapsuleState?> = _state.asStateFlow()

    private val queue = ArrayDeque<CapsulePayment>()
    private var isAttached = false
    private var timer: Job? = null
    private var watch: Job? = null
    private var isHeld = false

    /** 这笔付款没有通知，离开时要补一条。从通知打开的付款，通知还在。 */
    private var owesNotification = false

    /** 正在等记账页打开的付款。 */
    private var requestedId: String? = null

    /** @return 胶囊是否接手这笔付款；false 时应改用通知。 */
    fun offer(payment: CapsulePayment): Boolean {
        val current = _state.value
        if (current?.payment?.paymentId == payment.paymentId) {
            // 同一笔付款有了新信息（例如与银行短信合并），内容由草稿自己更新。
            if (current.place == CapsulePlace.CAPSULE) startTimer()
            if (current.screen == null) owesNotification = true
            return current.screen == null
        }
        if (!host.canShow()) return false
        if (current == null) return show(payment, CapsulePlace.CAPSULE)
        if (queue.none { it.paymentId == payment.paymentId }) queue.addLast(payment)
        _state.value = current.copy(waiting = queue.size)
        return true
    }

    /** 点胶囊或上滑：展开成面板。收回的路上再点一次也是它。 */
    fun expand() {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.CAPSULE) return
        timer?.cancel()
        _state.value = current.copy(place = CapsulePlace.PANEL)
    }

    /** ×、点面板以外、往下拖：缩回胶囊，重新计时。已经处理过的付款直接离开。 */
    fun close() {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.PANEL || current.screen != null) return
        val shown = current.payment.uiState.value
        if (shown.isSaving) return
        requestedId = null
        if (shown.alreadyHandled || shown.notFound) return advance()
        _state.value = current.copy(place = CapsulePlace.CAPSULE)
        startTimer()
    }

    /** 往下拨走胶囊：付款改留通知。 */
    fun swipeAway() {
        when (_state.value?.place) {
            CapsulePlace.CAPSULE -> leaveAndAdvance()
            CapsulePlace.RESULT -> advance()
            CapsulePlace.PANEL, null -> Unit
        }
    }

    fun undo() {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.RESULT) return
        timer?.cancel()
        current.payment.undo()
    }

    /** 手指按着时不计时；抬起后重新计时。 */
    fun hold(isPressed: Boolean) {
        if (isHeld == isPressed) return
        isHeld = isPressed
        if (isPressed) timer?.cancel() else startTimer()
    }

    /** 胶囊或结果已经停稳：从这时起算停留时间。 */
    fun onSettled() = startTimer()

    // ---- 记账页 ----

    /** 全版面板要用到键盘和返回键：打开记账页接着显示。由悬浮窗在面板停稳后调用。 */
    fun requestScreen() {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.PANEL || current.screen != null) return
        val paymentId = current.payment.paymentId
        if (requestedId == paymentId) return
        requestedId = paymentId
        actions.openScreen(paymentId)
    }

    /**
     * 记账页打开了一笔付款。
     * @return 是不是从胶囊展开来的：是的话接着悬浮窗里的面板显示，画好后调用 [onScreenReady]；
     *   否则（从通知、待确认列表进入）立即由记账页负责，正在显示的胶囊排到后面。
     */
    fun onScreenOpened(payment: CapsulePayment, screen: CapsuleScreen): Boolean {
        val current = _state.value
        val isSame = current?.payment?.paymentId == payment.paymentId
        if (current != null && isSame && current.place == CapsulePlace.PANEL && requestedId == payment.paymentId) return true
        requestedId = null
        timer?.cancel()
        if (current != null && !isSame) {
            when {
                current.place == CapsulePlace.RESULT -> actions.onReleased(current.payment.paymentId)
                // 记账页里换了一笔。
                current.screen != null -> leave(current.payment.paymentId)
                else -> queue.addFirst(current.payment)
            }
        }
        if (!isSame) owesNotification = false
        _state.value = CapsuleState(payment, CapsulePlace.PANEL, queue.size, screen)
        watch(payment)
        detachHost(isImmediate = false)
        return false
    }

    /** 记账页还有没有事做：付款已经关掉、记好或换了一笔时没有，应当直接结束。 */
    fun needsScreen(payment: CapsulePayment, screen: CapsuleScreen): Boolean {
        val current = _state.value?.takeIf { it.payment === payment } ?: return false
        return current.screen === screen || requestedId == payment.paymentId
    }

    /** 记账页已经画好同样的面板：交给它显示。 */
    fun onScreenReady(screen: CapsuleScreen) {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.PANEL || requestedId != current.payment.paymentId) return
        requestedId = null
        _state.value = current.copy(screen = screen)
    }

    /** 能不能缩回胶囊；不能时（没有权限、横屏）记账页整块收起，记完改用静音通知。 */
    fun canShowCapsule(): Boolean = host.canShow()

    /** 记账页已经把面板收成胶囊或结果胶囊：悬浮窗在原处接着显示。 */
    fun onScreenCollapsed(screen: CapsuleScreen, place: CapsulePlace) {
        val current = _state.value?.takeIf { it.screen === screen } ?: return screen.vanish()
        owesNotification = true
        _state.value = current.copy(place = place, screen = null)
        if (!isAttached && !attachHost(from = screen)) {
            screen.vanish()
            if (place == CapsulePlace.RESULT) advance() else leaveAndAdvance()
            return
        }
        startTimer()
    }

    /** 记账页关掉了，没有回到胶囊。 */
    fun onScreenClosed(screen: CapsuleScreen) {
        val current = _state.value?.takeIf { it.screen === screen } ?: return
        if (current.payment.uiState.value.finished || !owesNotification) advance() else leaveAndAdvance()
    }

    // ---- 其他 ----

    fun isShowing(paymentId: String): Boolean =
        _state.value?.payment?.paymentId == paymentId || queue.any { it.paymentId == paymentId }

    /** 付款已在别处记账、忽略或删除。 */
    fun onHandled(paymentId: String) {
        val current = _state.value ?: return
        if (current.payment.paymentId == paymentId) {
            val shown = current.payment.uiState.value
            // 正在保存或已经有结果的，是它自己记的。
            if (shown.isSaving || shown.finished) return
            if (current.place == CapsulePlace.CAPSULE) advance() else current.payment.reload()
            return
        }
        if (queue.removeAll { it.paymentId == paymentId }) {
            actions.onReleased(paymentId)
            _state.value = current.copy(waiting = queue.size)
        }
    }

    /** 锁屏、横屏、关闭开关等：立即收起，待确认的付款全部改用通知。记账页自己决定要不要关。 */
    fun interrupt() {
        val current = _state.value ?: return
        val waiting = queue.map { it.paymentId }
        queue.clear()
        detachHost(isImmediate = true)
        requestedId = null
        if (current.screen != null) {
            _state.value = current.copy(waiting = 0)
        } else {
            timer?.cancel()
            watch?.cancel()
            _state.value = null
            if (current.payment.uiState.value.finished) actions.onReleased(current.payment.paymentId)
                else leave(current.payment.paymentId)
        }
        waiting.forEach { leave(it, silent = false) }
    }

    private fun show(payment: CapsulePayment, place: CapsulePlace): Boolean {
        owesNotification = true
        _state.value = CapsuleState(payment, place, queue.size)
        if (!isAttached && !attachHost(from = null)) {
            _state.value = null
            return false
        }
        watch(payment)
        startTimer()
        return true
    }

    private fun attachHost(from: CapsuleScreen?): Boolean {
        isAttached = host.canShow() && host.attach(this, from)
        return isAttached
    }

    private fun detachHost(isImmediate: Boolean) {
        if (isAttached) host.detach(isImmediate)
        isAttached = false
    }

    private fun watch(payment: CapsulePayment) {
        watch?.cancel()
        watch = scope.launch { payment.uiState.collect { onPaymentChanged(payment, it) } }
    }

    private fun onPaymentChanged(payment: CapsulePayment, shown: QuickAddUiState) {
        val current = _state.value?.takeIf { it.payment === payment } ?: return
        when {
            current.place == CapsulePlace.PANEL && current.screen == null && shown.finished -> {
                requestedId = null
                _state.value = current.copy(place = CapsulePlace.RESULT)
                startTimer()
            }
            current.place == CapsulePlace.RESULT && !shown.isSaving -> if (shown.finished) {
                // 没撤成就仍是已记账，留着按钮可以再点。
                if (timer?.isActive != true) startTimer()
            } else {
                owesNotification = true
                _state.value = current.copy(place = CapsulePlace.PANEL)
            }
            current.place == CapsulePlace.CAPSULE && (shown.alreadyHandled || shown.notFound) -> advance()
        }
    }

    private fun leave(paymentId: String, silent: Boolean = true) {
        actions.onReleased(paymentId)
        scope.launch { actions.leaveNotification(paymentId, silent) }
    }

    private fun leaveAndAdvance() {
        val paymentId = _state.value?.payment?.paymentId ?: return
        advance(releases = false)
        leave(paymentId)
    }

    /** 显示下一笔；没有了就移除窗口。 */
    private fun advance(releases: Boolean = true) {
        timer?.cancel()
        watch?.cancel()
        requestedId = null
        val previous = _state.value?.payment
        while (true) {
            val next = queue.removeFirstOrNull()
            if (next == null) {
                _state.value = null
                detachHost(isImmediate = false)
                break
            }
            if (show(next, CapsulePlace.CAPSULE)) break
            leave(next.paymentId, silent = false)
        }
        if (releases) previous?.let { actions.onReleased(it.paymentId) }
    }

    private fun startTimer() {
        timer?.cancel()
        val current = _state.value ?: return
        if (isHeld || current.screen != null) return
        val (duration, onTimeout) = when (current.place) {
            CapsulePlace.CAPSULE -> CAPSULE_MS to ::leaveAndAdvance
            CapsulePlace.RESULT -> RESULT_MS to { advance() }
            CapsulePlace.PANEL -> return
        }
        timer = scope.launch {
            delay(host.timeoutMs(duration))
            timer = null
            onTimeout()
        }
    }

    companion object {
        const val CAPSULE_MS = 8_000L
        const val RESULT_MS = 3_000L
    }
}
