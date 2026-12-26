package io.github.twc528491.betterledger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import io.github.twc528491.betterledger.data.local.entity.CategoryEntity
import io.github.twc528491.betterledger.domain.model.CategoryType
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {

    @Query("SELECT * FROM category WHERE ledgerId = :ledgerId ORDER BY isArchived ASC, sortOrder ASC")
    fun observeByLedger(ledgerId: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM category WHERE ledgerId = :ledgerId ORDER BY isArchived ASC, sortOrder ASC")
    suspend fun getByLedger(ledgerId: String): List<CategoryEntity>

    @Query(
        "SELECT * FROM category WHERE ledgerId = :ledgerId AND type = :type " +
            "ORDER BY isArchived ASC, sortOrder ASC"
    )
    suspend fun getByLedgerAndType(ledgerId: String, type: CategoryType): List<CategoryEntity>

    @Query("SELECT * FROM category WHERE id = :id")
    suspend fun getById(id: String): CategoryEntity?

    @Query("SELECT * FROM category")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM category")
    suspend fun getAll(): List<CategoryEntity>

    @Query("DELETE FROM category")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity)

    @Update
    suspend fun update(category: CategoryEntity)
}
