package io.github.twc528491.betterledger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import io.github.twc528491.betterledger.data.local.entity.MerchantAliasEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MerchantAliasDao {

    @Query("SELECT * FROM merchant_alias WHERE ledgerId = :ledgerId ORDER BY lastUsedAt DESC, hitCount DESC")
    fun observeByLedger(ledgerId: String): Flow<List<MerchantAliasEntity>>

    @Query("SELECT * FROM merchant_alias WHERE ledgerId = :ledgerId ORDER BY lastUsedAt DESC, hitCount DESC")
    suspend fun getByLedger(ledgerId: String): List<MerchantAliasEntity>

    @Query("SELECT * FROM merchant_alias WHERE ledgerId = :ledgerId AND patternKey = :patternKey LIMIT 1")
    suspend fun getByPatternKey(ledgerId: String, patternKey: String): MerchantAliasEntity?

    @Query("SELECT * FROM merchant_alias WHERE merchantId = :merchantId ORDER BY lastUsedAt DESC")
    suspend fun getByMerchant(merchantId: String): List<MerchantAliasEntity>

    @Query("SELECT * FROM merchant_alias WHERE id = :id")
    suspend fun getById(id: String): MerchantAliasEntity?

    @Query("SELECT * FROM merchant_alias ORDER BY createdAt ASC, id ASC")
    suspend fun getAll(): List<MerchantAliasEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(alias: MerchantAliasEntity)

    @Update
    suspend fun update(alias: MerchantAliasEntity)

    @Query("DELETE FROM merchant_alias WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("DELETE FROM merchant_alias WHERE merchantId = :merchantId")
    suspend fun deleteByMerchant(merchantId: String): Int

    @Query("DELETE FROM merchant_alias WHERE ledgerId = :ledgerId")
    suspend fun deleteByLedger(ledgerId: String): Int

    @Query("DELETE FROM merchant_alias")
    suspend fun deleteAll()
}
