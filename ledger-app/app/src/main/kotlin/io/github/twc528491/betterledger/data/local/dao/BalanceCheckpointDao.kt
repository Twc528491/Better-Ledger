package io.github.twc528491.betterledger.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.twc528491.betterledger.data.local.entity.AccountEntity
import io.github.twc528491.betterledger.data.local.entity.BalanceCheckpointEntity
import kotlinx.coroutines.flow.Flow

/*
 * 余额计算的唯一来源（DATA_MODEL.md 第 5 节）。账户列表、账户详情、校准面板、合并与差额
 * 都由下面几段 SQL 组合而成，不在别处累加：
 *
 *   有校准点：余额 = 最近校准点的余额 + 其时刻【之后】（严格大于）的账单增减
 *   无校准点：余额 = 初始余额 + 全部账单增减
 *
 * 转账的转出与转入两端分别按各自账户的校准点判断。同一时刻有多个校准点时，后创建者为准。
 */

/** 作为账户的增减：收入为正，支出与转出为负。外层查询提供账户别名 `a`。 */
private const val OWN_FLOWS =
    "COALESCE((SELECT SUM(CASE WHEN t.type = 'INCOME' THEN t.amount ELSE -t.amount END) " +
        "FROM `transaction` t WHERE t.accountId = a.id AND t.isDeleted = 0"

/** 作为转账转入方的增加。 */
private const val INCOMING_FLOWS =
    "COALESCE((SELECT SUM(t.amount) FROM `transaction` t " +
        "WHERE t.targetAccountId = a.id AND t.type = 'TRANSFER' AND t.isDeleted = 0"

private const val END = "), 0)"

/** 只计基准校准点 `b` 之后的账单；没有基准校准点时全部计入。 */
private const val AFTER_BASE = " AND (b.id IS NULL OR t.transactionTime > b.time)"

private const val NEWEST_FIRST = "ORDER BY k.time DESC, k.createdAt DESC, k.id DESC LIMIT 1"

/** 账户及其当前余额。 */
private const val ACCOUNT_BALANCES_SQL =
    "SELECT a.*, " +
        "COALESCE(b.balance, a.initialBalance) + $OWN_FLOWS$AFTER_BASE$END + $INCOMING_FLOWS$AFTER_BASE$END AS balance, " +
        "b.time AS checkpointTime " +
        "FROM account a LEFT JOIN balance_checkpoint b ON b.id = " +
        "(SELECT k.id FROM balance_checkpoint k WHERE k.accountId = a.id $NEWEST_FIRST)"

/** 时刻 `p.asOf`（含）为止的账面余额；外层查询提供账户 `a` 与时刻表 `p`，并接上 [BASE_AT_POINT]。 */
private const val BOOK_BALANCE_AT_POINT =
    "COALESCE(b.balance, a.initialBalance) + " +
        "$OWN_FLOWS$AFTER_BASE AND t.transactionTime <= p.asOf$END + " +
        "$INCOMING_FLOWS$AFTER_BASE AND t.transactionTime <= p.asOf$END"

/** 以 `p.asOf` 及之前最近的校准点为基准。 */
private const val BASE_AT_POINT =
    "LEFT JOIN balance_checkpoint b ON b.id = " +
        "(SELECT k.id FROM balance_checkpoint k WHERE k.accountId = a.id AND k.time <= p.asOf $NEWEST_FIRST)"

/** 某时刻（含）为止的账面余额。 */
private const val BOOK_BALANCE_AT_SQL =
    "SELECT $BOOK_BALANCE_AT_POINT FROM account a JOIN (SELECT :asOf AS asOf) p $BASE_AT_POINT WHERE a.id = :accountId"

/**
 * 全部账户 × 六个时刻的账面余额，规则与 [BOOK_BALANCE_AT_SQL] 相同。
 * 早于账户初始时间的时刻既没有账单也没有校准点，得到初始余额，即往前补。
 */
private const val BOOK_BALANCES_AT_POINTS_SQL =
    "SELECT a.id AS accountId, p.asOf AS asOf, $BOOK_BALANCE_AT_POINT AS balance FROM account a " +
        "JOIN (SELECT :t1 AS asOf UNION ALL SELECT :t2 UNION ALL SELECT :t3 " +
        "UNION ALL SELECT :t4 UNION ALL SELECT :t5 UNION ALL SELECT :t6) p $BASE_AT_POINT"

/** 不考虑校准点的全部账单增减。 */
private const val RAW_FLOWS_SQL =
    "SELECT $OWN_FLOWS$END + $INCOMING_FLOWS$END FROM account a WHERE a.id = :accountId"

/** 每个校准点及其差额：校准余额 − 由上一个校准点（或初始余额）推算到该时刻的账面余额。 */
private const val CHECKPOINTS_WITH_DIFFERENCE_SQL =
    "SELECT c.*, c.balance - (COALESCE(b.balance, a.initialBalance) + " +
        "$OWN_FLOWS$AFTER_BASE AND t.transactionTime <= c.time$END + " +
        "$INCOMING_FLOWS$AFTER_BASE AND t.transactionTime <= c.time$END) AS difference " +
        "FROM balance_checkpoint c JOIN account a ON a.id = c.accountId " +
        "LEFT JOIN balance_checkpoint b ON b.id = " +
        "(SELECT k.id FROM balance_checkpoint k WHERE k.accountId = c.accountId AND k.id <> c.id AND (" +
        "k.time < c.time OR (k.time = c.time AND (k.createdAt < c.createdAt OR " +
        "(k.createdAt = c.createdAt AND k.id < c.id)))) $NEWEST_FIRST) " +
        "WHERE c.accountId = :accountId ORDER BY c.time DESC, c.createdAt DESC, c.id DESC"

/** 账户与当前余额（最小货币单位）；[checkpointTime] 为最近校准点的时刻，未校准过时为 null。 */
data class AccountBalance(
    @Embedded val account: AccountEntity,
    val balance: Long,
    val checkpointTime: Long?,
)

/** 某账户在某时刻（含）的账面余额。 */
data class BalanceAtPoint(
    val accountId: String,
    val asOf: Long,
    val balance: Long,
)

data class CheckpointWithDifference(
    @Embedded val checkpoint: BalanceCheckpointEntity,
    val difference: Long,
)

@Dao
interface BalanceCheckpointDao {

    /** 全部账户（含已归档）与当前余额，汇总全部账本中的正常账单。 */
    @Query("$ACCOUNT_BALANCES_SQL ORDER BY a.isArchived ASC, a.createdAt ASC, a.id ASC")
    fun observeBalances(): Flow<List<AccountBalance>>

    @Query("$ACCOUNT_BALANCES_SQL WHERE a.id = :accountId")
    fun observeBalance(accountId: String): Flow<AccountBalance?>

    @Query(BOOK_BALANCE_AT_SQL)
    suspend fun bookBalanceAt(accountId: String, asOf: Long): Long?

    /** 全部账户（含已归档）在六个时刻的账面余额；时刻个数固定，因为 SQL 的时刻表不能按列表展开成多行。 */
    @Query(BOOK_BALANCES_AT_POINTS_SQL)
    fun observeBookBalancesAt(t1: Long, t2: Long, t3: Long, t4: Long, t5: Long, t6: Long): Flow<List<BalanceAtPoint>>

    @Query(RAW_FLOWS_SQL)
    suspend fun rawFlows(accountId: String): Long?

    @Query("$ACCOUNT_BALANCES_SQL WHERE a.id = :accountId")
    suspend fun getBalance(accountId: String): AccountBalance?

    @Query(CHECKPOINTS_WITH_DIFFERENCE_SQL)
    fun observeWithDifference(accountId: String): Flow<List<CheckpointWithDifference>>

    @Query("SELECT * FROM balance_checkpoint WHERE id = :id")
    suspend fun getById(id: String): BalanceCheckpointEntity?

    /** 各账户在 [startMs]（含）至 [endMs]（不含）之间最近的校准时刻；没有校准点的账户不返回。 */
    @Query(
        "SELECT MAX(time) FROM balance_checkpoint WHERE accountId IN (:accountIds) " +
            "AND time >= :startMs AND time < :endMs GROUP BY accountId"
    )
    suspend fun latestTimesBetween(accountIds: List<String>, startMs: Long, endMs: Long): List<Long>

    /** 某账户最早的校准时刻：账户初始时间不得晚于它。 */
    @Query("SELECT MIN(time) FROM balance_checkpoint WHERE accountId = :accountId")
    suspend fun earliestTime(accountId: String): Long?

    @Query("SELECT COUNT(*) FROM balance_checkpoint WHERE accountId = :accountId")
    suspend fun countForAccount(accountId: String): Int

    @Query("SELECT * FROM balance_checkpoint ORDER BY time ASC, createdAt ASC, id ASC")
    suspend fun getAll(): List<BalanceCheckpointEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(checkpoint: BalanceCheckpointEntity)

    @Query("DELETE FROM balance_checkpoint WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("DELETE FROM balance_checkpoint WHERE accountId = :accountId")
    suspend fun deleteForAccount(accountId: String): Int

    @Query("DELETE FROM balance_checkpoint")
    suspend fun deleteAll()
}
