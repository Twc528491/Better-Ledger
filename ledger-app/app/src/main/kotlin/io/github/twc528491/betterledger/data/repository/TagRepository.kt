package io.github.twc528491.betterledger.data.repository

import androidx.room.withTransaction
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.local.entity.TagEntity
import io.github.twc528491.betterledger.domain.model.Tag
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.UserFacingException
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TagRepository(private val database: AppDatabase) {
    private val tagDao = database.tagDao()

    fun observeByLedger(ledgerId: String): Flow<List<Tag>> =
        tagDao.observeByLedger(ledgerId).map { list -> list.map { it.toDomain() } }

    suspend fun getByLedger(ledgerId: String): List<Tag> =
        tagDao.getByLedger(ledgerId).map { it.toDomain() }

    /** 同账本内名称唯一，已删除的也算。 */
    suspend fun addTag(ledgerId: String, name: String): Result<Tag> = runRepo {
        database.withTransaction {
            val trimmed = name.trim()
            requireFreeName(ledgerId, trimmed, exceptId = null)
            val entity = TagEntity(
                id = UUID.randomUUID().toString(),
                ledgerId = ledgerId,
                name = trimmed,
                createdAt = TimeUtils.now(),
                isArchived = false,
            )
            tagDao.insert(entity)
            entity.toDomain()
        }
    }

    /** 改名；ID 不变，用过它的账单跟着显示新名称。 */
    suspend fun rename(id: String, newName: String): Result<Unit> = runRepo {
        database.withTransaction {
            val entity = tagDao.getById(id) ?: throw UserFacingException(R.string.err_tag_not_found)
            val trimmed = newName.trim()
            if (trimmed == entity.name) return@withTransaction
            requireFreeName(entity.ledgerId, trimmed, exceptId = id)
            tagDao.update(entity.copy(name = trimmed))
        }
    }

    suspend fun setArchived(id: String, archived: Boolean): Result<Unit> = runRepo {
        database.withTransaction {
            val entity = tagDao.getById(id) ?: throw UserFacingException(R.string.err_tag_not_found)
            tagDao.update(entity.copy(isArchived = archived))
        }
    }

    private suspend fun requireFreeName(ledgerId: String, name: String, exceptId: String?) {
        if (name.isEmpty()) throw UserFacingException(R.string.err_name_empty)
        val taken = tagDao.getByLedger(ledgerId).filter { it.name.trim() == name && it.id != exceptId }
        if (taken.isEmpty()) return
        throw if (taken.all { it.isArchived }) UserFacingException(R.string.err_duplicate_deleted, name)
        else UserFacingException(R.string.err_tag_duplicate)
    }
}
