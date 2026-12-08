package io.github.twc528491.betterledger.util

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.LocalDate

/**
 * 系统日期：订阅时立即给出今天，之后定期检查，跨天（或用户改日期 / 时区）时再次发出。
 * 界面状态在后台超过几秒就停止订阅，回到前台重新订阅，因此跨天后打开总能拿到新日期。
 */
object CurrentDate {

    internal const val CHECK_INTERVAL_MS = 30_000L

    fun observe(today: () -> LocalDate = { LocalDate.now() }): Flow<LocalDate> = flow {
        while (true) {
            emit(today())
            delay(CHECK_INTERVAL_MS)
        }
    }.distinctUntilChanged()
}
