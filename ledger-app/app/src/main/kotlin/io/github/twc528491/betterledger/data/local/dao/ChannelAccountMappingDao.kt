package io.github.twc528491.betterledger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.twc528491.betterledger.data.local.entity.ChannelAccountMappingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelAccountMappingDao {

    @Query("SELECT * FROM channel_account_mapping ORDER BY updatedAt DESC, channelKey ASC")
    fun observeAll(): Flow<List<ChannelAccountMappingEntity>>

    @Query("SELECT * FROM channel_account_mapping WHERE currency = :currency ORDER BY updatedAt DESC, channelKey ASC")
    fun observeByCurrency(currency: String): Flow<List<ChannelAccountMappingEntity>>

    @Query("SELECT * FROM channel_account_mapping WHERE channelKey = :channelKey AND currency = :currency LIMIT 1")
    suspend fun get(channelKey: String, currency: String): ChannelAccountMappingEntity?

    @Query("SELECT * FROM channel_account_mapping WHERE currency = :currency ORDER BY updatedAt DESC, channelKey ASC")
    suspend fun getByCurrency(currency: String): List<ChannelAccountMappingEntity>

    @Query("SELECT * FROM channel_account_mapping WHERE accountId = :accountId ORDER BY updatedAt DESC")
    suspend fun getByAccount(accountId: String): List<ChannelAccountMappingEntity>

    @Query("SELECT * FROM channel_account_mapping ORDER BY channelKey ASC, currency ASC")
    suspend fun getAll(): List<ChannelAccountMappingEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(mapping: ChannelAccountMappingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mapping: ChannelAccountMappingEntity)

    @Query("DELETE FROM channel_account_mapping WHERE channelKey = :channelKey AND currency = :currency")
    suspend fun delete(channelKey: String, currency: String): Int

    @Query("DELETE FROM channel_account_mapping WHERE accountId = :accountId")
    suspend fun deleteByAccount(accountId: String): Int

    @Query("DELETE FROM channel_account_mapping")
    suspend fun deleteAll()
}
