package io.github.twc528491.betterledger.ui.security

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** CHECKING：尚未读到设置，与 LOCKED 一样不显示任何账目。 */
enum class AppLockState { CHECKING, LOCKED, UNLOCKED }

/** 安全锁状态。随 Activity 的 ViewModel 保留：旋转屏幕、切换深色或语言重建界面时不重复要求验证。 */
class AppLockViewModel(settings: SettingsRepository) : ViewModel() {

    var state by mutableStateOf(AppLockState.CHECKING)
        private set

    /** 是否开启安全锁；读到设置前为 null。 */
    val enabled: StateFlow<Boolean?> =
        settings.securityLockEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 系统验证界面正在显示。 */
    var prompting = false

    private var stoppedAt: Long? = null

    init {
        viewModelScope.launch {
            state = if (settings.securityLockEnabled.first()) AppLockState.LOCKED else AppLockState.UNLOCKED
        }
    }

    fun onStopped(nowElapsedMs: Long) {
        stoppedAt = nowElapsedMs
    }

    /** 回到前台：离开过久则重新上锁，返回是否因此上锁。 */
    fun onStarted(nowElapsedMs: Long): Boolean {
        val relock = state == AppLockState.UNLOCKED &&
            shouldRelock(enabled.value == true, stoppedAt, nowElapsedMs)
        stoppedAt = null
        if (relock) state = AppLockState.LOCKED
        return relock
    }

    fun onAuthenticated() {
        state = AppLockState.UNLOCKED
    }

    companion object {
        /** 离开应用超过该时长后需要重新验证。 */
        const val LOCK_TIMEOUT_MS = 30_000L

        internal fun shouldRelock(enabled: Boolean, stoppedAt: Long?, now: Long): Boolean =
            enabled && stoppedAt != null && now - stoppedAt > LOCK_TIMEOUT_MS
    }
}
