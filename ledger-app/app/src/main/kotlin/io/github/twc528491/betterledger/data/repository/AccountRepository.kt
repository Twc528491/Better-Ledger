package io.github.twc528491.betterledger.data.repository

import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.local.dao.AccountBalance
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.local.entity.AccountEntity
import io.github.twc528491.betterledger.domain.calc.InterestEstimate
import io.github.twc528491.betterledger.domain.calc.NetWorthHistory
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.AccountWithBalance
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.UserFacingException
import java.time.YearMonth
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 账户（全局实体，所有账本共享）。
 * 余额由 [io.github.twc528491.betterledger.data.local.dao.BalanceCheckpointDao] 统一计算：
 * 最近校准点的余额 + 其后的账单增减；没有校准过时为初始余额 + 全部账单增减。
 */
class AccountRepository(database: AppDatabase) {

    private val accountDao = database.accountDao()
    private val transactionDao = database.transactionDao()
    private val checkpointDao = database.balanceCheckpointDao()

    /** 全部账户（含已归档）。 */
    fun observeAll(): Flow<List<Account>> =
        accountDao.observeAll().map { list -> list.map { it.toDomain() } }

    /** 某币种的全部账户（含已归档），即该币种账本可使用的范围；调用方按需过滤已归档。 */
    fun observeByCurrency(currency: String): Flow<List<Account>> =
        accountDao.observeByCurrency(currency).map { list -> list.map { it.toDomain() } }

    fun observeAccount(id: String): Flow<Account?> = accountDao.observeById(id).map { it?.toDomain() }

    /** 全部账户 + 实时余额（由全部账本的原始交易在数据库中聚合计算）。 */
    fun observeWithBalances(): Flow<List<AccountWithBalance>> =
        checkpointDao.observeBalances().map { list -> list.map { it.toDomain() } }

    fun observeWithBalance(id: String): Flow<AccountWithBalance?> =
        checkpointDao.observeBalance(id).map { it?.toDomain() }

    /** 近几个月月末各账户的余额（[NetWorthHistory.monthEnds]）：月份 → 账户 ID → 余额。 */
    fun observeMonthEndBalances(current: YearMonth): Flow<Map<YearMonth, Map<String, Long>>> {
        val months = NetWorthHistory.monthEnds(current)
        val times = months.map { TimeUtils.monthEndMs(it) - 1 }
        val monthOf = times.zip(months).toMap()
        return checkpointDao.observeBookBalancesAt(times[0], times[1], times[2], times[3], times[4], times[5]).map { rows ->
            rows.groupBy({ monthOf.getValue(it.asOf) }, { it.accountId to it.balance }).mapValues { (_, list) -> list.toMap() }
        }
    }

    private fun AccountBalance.toDomain() = AccountWithBalance(
        account = account.toDomain(),
        balance = balance,
        lastCheckpointTime = checkpointTime,
    )

    /** 这些账户是否都在 [time] 或之后校准过：是则那时的账单与初始时间变动都不影响当前余额。 */
    suspend fun areCalibratedAfter(ids: Collection<String>, time: Long): Boolean =
        ids.all { id -> checkpointDao.getBalance(id)?.checkpointTime?.let { it >= time } == true }

    /** 涉及某账户的正常交易（全部账本，不含回收站），按时间倒序。 */
    fun observeAccountTransactions(accountId: String): Flow<List<Transaction>> =
        transactionDao.observeByAccount(accountId).map { list -> list.map { it.toDomain() } }

    suspend fun getAccount(id: String): Account? = accountDao.getById(id)?.toDomain()

    /** 新建账户（全局可用；[currency] 一般取当前账本的本位币）。 */
    suspend fun addAccount(
        name: String,
        type: AccountType,
        currency: String,
        initialBalance: Long,
        initialBalanceTime: Long,
    ): Result<Account> {
        val now = TimeUtils.now()
        val account = AccountEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            type = type,
            currency = currency,
            initialBalance = initialBalance,
            initialBalanceTime = initialBalanceTime,
            createdAt = now,
            updatedAt = now,
            isArchived = false,
        )
        return try {
            accountDao.insert(account)
            Result.success(account.toDomain())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 修改账户。约束（DATA_MODEL.md 第 7 节）：
     * 修改 initialBalanceTime 不得使其晚于该账户已有交易时间（全部账本，含回收站）与已有校准时刻。
     * 关闭生息时一并清除年化利率。
     */
    suspend fun updateAccount(
        account: Account,
        newName: String,
        newType: AccountType,
        newInitialBalance: Long,
        newInitialBalanceTime: Long,
        newIsArchived: Boolean = account.isArchived,
        newIsInterestBearing: Boolean = account.isInterestBearing,
        newAnnualRateBps: Int? = account.annualRateBps,
    ): Result<Account> {
        val entity = accountDao.getById(account.id)
            ?: return Result.failure(UserFacingException(R.string.err_account_not_found))
        val earliestTx = transactionDao.earliestTimeForAccount(entity.id)
        if (earliestTx != null && newInitialBalanceTime > earliestTx) {
            return Result.failure(UserFacingException(R.string.err_initial_time_after_transactions))
        }
        val earliestCheckpoint = checkpointDao.earliestTime(entity.id)
        if (earliestCheckpoint != null && newInitialBalanceTime > earliestCheckpoint) {
            return Result.failure(UserFacingException(R.string.err_initial_time_after_checkpoint))
        }
        val rate = newAnnualRateBps.takeIf { newIsInterestBearing }
        if (rate != null && rate !in InterestEstimate.RATE_BPS_RANGE) {
            return Result.failure(UserFacingException(R.string.err_annual_rate_invalid))
        }
        val updated = entity.copy(
            name = newName.trim(),
            type = newType,
            initialBalance = newInitialBalance,
            initialBalanceTime = newInitialBalanceTime,
            isArchived = newIsArchived,
            isInterestBearing = newIsInterestBearing,
            annualRateBps = rate,
            updatedAt = TimeUtils.now(),
        )
        return try {
            accountDao.update(updated)
            Result.success(updated.toDomain())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 归档 / 恢复（全局生效：归档后所有账本都不再提供该账户）。 */
    suspend fun setArchived(id: String, archived: Boolean): Result<Unit> {
        val entity = accountDao.getById(id) ?: return Result.failure(UserFacingException(R.string.err_account_not_found))
        return try {
            accountDao.update(entity.copy(isArchived = archived, updatedAt = TimeUtils.now()))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
