package io.github.twc528491.betterledger.data.repository

import androidx.room.withTransaction
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.local.entity.BalanceCheckpointEntity
import io.github.twc528491.betterledger.domain.model.BalanceCheckpoint
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.UserFacingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/** 把正差额记为一笔利息收入：账户是全局的，账单必须落在某个同币种账本的收入分类里。 */
data class InterestTarget(
    val ledgerId: String,
    val categoryId: String,
)

/** 一次校准：[accountId] 在 [time] 时刻的实际余额为 [balance]。 */
data class CalibrationRequest(
    val accountId: String,
    val balance: Long,
    /** 非空时，差额另记为一笔利息收入；差额必须为正。 */
    val interest: InterestTarget? = null,
    val time: Long = TimeUtils.now(),
)

/** 余额校准点（DATA_MODEL.md 第 5 节）。余额与差额的计算见 `BalanceCheckpointDao`。 */
class BalanceCheckpointRepository(
    private val database: AppDatabase,
    private val transactionRepository: TransactionRepository,
) {
    private val dao = database.balanceCheckpointDao()

    /** 某账户的全部校准点，从新到旧。 */
    fun observeForAccount(accountId: String): Flow<List<BalanceCheckpoint>> =
        dao.observeWithDifference(accountId).map { list -> list.map { it.toDomain() } }

    /** 按 [asOf]（含）为止的账单算出的账面余额；校准差额 = 实际余额 − 它。 */
    suspend fun bookBalance(accountId: String, asOf: Long = TimeUtils.now()): Long? =
        dao.bookBalanceAt(accountId, asOf)

    /** [accountIds] 各自在 [billTime] 当天最近的校准时刻（没有校准过的账户不返回）。 */
    suspend fun checkpointTimesOnDay(accountIds: Collection<String>, billTime: Long): List<Long> {
        val ids = accountIds.distinct()
        if (ids.isEmpty()) return emptyList()
        return dao.latestTimesBetween(ids, TimeUtils.dayStartMs(billTime), TimeUtils.nextDayStartMs(billTime))
    }

    /** 校准一个账户；记为利息时收入账单与校准点在同一事务内写入。 */
    suspend fun calibrate(request: CalibrationRequest): Result<Unit> = calibrateAll(listOf(request))

    /** 逐个校准：全部成功或全部不生效。 */
    suspend fun calibrateAll(requests: List<CalibrationRequest>): Result<Unit> = resultOf {
        database.withTransaction { requests.forEach { write(it) } }
    }

    private suspend fun write(request: CalibrationRequest) {
        val account = database.accountDao().getById(request.accountId)
            ?: throw UserFacingException(R.string.err_account_not_found)
        if (account.isArchived) throw UserFacingException(R.string.err_account_archived_unusable)
        if (request.time < account.initialBalanceTime) {
            throw UserFacingException(R.string.err_checkpoint_before_account_start)
        }
        val now = TimeUtils.now()
        if (request.time > now) throw UserFacingException(R.string.err_checkpoint_in_future)

        request.interest?.let { target ->
            // 差额在事务内重新计算：面板打开期间可能有新账单入账。
            val difference = request.balance - (dao.bookBalanceAt(account.id, request.time) ?: 0L)
            if (difference <= 0) throw UserFacingException(R.string.err_interest_not_positive)
            transactionRepository.add(
                TransactionDraft(
                    ledgerId = target.ledgerId,
                    type = TransactionType.INCOME,
                    amount = difference,
                    currency = account.currency,
                    accountId = account.id,
                    categoryId = target.categoryId,
                    // 早于校准时刻 1 毫秒：计入收入统计，但不会在校准余额之上再加一次。
                    transactionTime = request.time - 1,
                ),
            ).getOrThrow()
        }
        dao.insert(
            BalanceCheckpointEntity(
                id = UUID.randomUUID().toString(),
                accountId = account.id,
                balance = request.balance,
                time = request.time,
                note = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    /** 删除校准点：余额恢复为按上一个校准点（或初始余额）与账单计算。校准时记下的利息账单保留。 */
    suspend fun delete(id: String): Result<Unit> = resultOf {
        if (dao.delete(id) == 0) throw UserFacingException(R.string.err_checkpoint_not_found)
    }

    private inline fun resultOf(block: () -> Unit): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
