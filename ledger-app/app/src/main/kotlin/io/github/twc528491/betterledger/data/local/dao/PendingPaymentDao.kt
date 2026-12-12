package io.github.twc528491.betterledger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import io.github.twc528491.betterledger.data.local.entity.PendingPaymentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingPaymentDao {

    @Query("SELECT * FROM pending_payment WHERE status = :status ORDER BY occurredAt DESC, createdAt DESC")
    fun observeByStatus(status: String): Flow<List<PendingPaymentEntity>>

    @Query(
        "SELECT * FROM pending_payment WHERE ledgerId = :ledgerId AND status = :status " +
            "ORDER BY occurredAt DESC, createdAt DESC",
    )
    fun observeByLedgerAndStatus(ledgerId: String, status: String): Flow<List<PendingPaymentEntity>>

    @Query("SELECT COUNT(*) FROM pending_payment WHERE status = :status")
    fun observeCountByStatus(status: String): Flow<Int>

    @Query("SELECT * FROM pending_payment WHERE id = :id")
    fun observeById(id: String): Flow<PendingPaymentEntity?>

    @Query("SELECT * FROM pending_payment WHERE id = :id")
    suspend fun getById(id: String): PendingPaymentEntity?

    @Query("SELECT * FROM pending_payment WHERE status = :status ORDER BY occurredAt DESC, createdAt DESC")
    suspend fun getByStatus(status: String): List<PendingPaymentEntity>

    @Query(
        "SELECT * FROM pending_payment WHERE ledgerId = :ledgerId AND status = :status " +
            "ORDER BY occurredAt DESC, createdAt DESC",
    )
    suspend fun getByLedgerAndStatus(ledgerId: String, status: String): List<PendingPaymentEntity>

    @Query(
        "SELECT * FROM pending_payment WHERE dedupFingerprint = :dedupFingerprint AND occurredAt >= :sinceOccurredAt " +
            "ORDER BY occurredAt DESC",
    )
    suspend fun getByFingerprintSince(
        dedupFingerprint: String,
        sinceOccurredAt: Long,
    ): List<PendingPaymentEntity>

    @Query("SELECT * FROM pending_payment WHERE occurredAt >= :sinceOccurredAt ORDER BY occurredAt DESC, createdAt DESC")
    suspend fun getRecentSince(sinceOccurredAt: Long): List<PendingPaymentEntity>

    @Query(
        "SELECT * FROM pending_payment WHERE status = :status AND occurredAt >= :sinceOccurredAt " +
            "ORDER BY occurredAt DESC, createdAt DESC",
    )
    suspend fun getRecentByStatusSince(status: String, sinceOccurredAt: Long): List<PendingPaymentEntity>

    @Query("SELECT * FROM pending_payment ORDER BY occurredAt DESC, createdAt DESC")
    suspend fun getAll(): List<PendingPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(payment: PendingPaymentEntity)

    @Update
    suspend fun update(payment: PendingPaymentEntity)

    @Query("UPDATE pending_payment SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAt: Long): Int

    @Query("UPDATE pending_payment SET status = :status, updatedAt = :updatedAt WHERE id IN (:ids)")
    suspend fun updateStatusBatch(ids: List<String>, status: String, updatedAt: Long): Int

    @Query("DELETE FROM pending_payment WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("DELETE FROM pending_payment WHERE status IN ('CONFIRMED', 'DISMISSED') AND updatedAt < :cutoffUpdatedAt")
    suspend fun deleteProcessedBefore(cutoffUpdatedAt: Long): Int

    @Query("DELETE FROM pending_payment WHERE ledgerId = :ledgerId")
    suspend fun deleteByLedger(ledgerId: String): Int

    @Query("DELETE FROM pending_payment")
    suspend fun deleteAll()
}
