package io.github.twc528491.betterledger.data.repository

import androidx.room.withTransaction
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.TextResolver
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.local.entity.CategoryEntity
import io.github.twc528491.betterledger.domain.calc.CategoryColorSlots
import io.github.twc528491.betterledger.domain.calc.CategoryNameKeys
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.util.UserFacingException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 分类图标 key 的数据层校验。数据层不依赖 UI 图标库：只保证 key 为 null 或简短非空字符串；
 * 未知 key 由 UI 回退为按名称匹配的图标。
 */
object CategoryIconKeys {
    const val MAX_LENGTH = 64

    fun isValid(key: String?): Boolean =
        key == null || (key.isNotBlank() && key == key.trim() && key.length <= MAX_LENGTH)

    /** null 保持 null（自动图标）；去除首尾空白后校验，非法时抛出 [IllegalArgumentException]。 */
    fun normalize(key: String?): String? {
        if (key == null) return null
        val trimmed = key.trim()
        if (!isValid(trimmed)) throw UserFacingException(R.string.err_invalid_category_icon)
        return trimmed
    }
}

class CategoryRepository(
    private val database: AppDatabase,
    /** 补充分类的显示语言；为 null（测试）时使用中文种子键。 */
    private val text: TextResolver? = null,
) {

    private val categoryDao = database.categoryDao()

    /** 全部账本的分类（含已删除），显示账户的账单时按 ID 取名称和图标。 */
    fun observeAll(): Flow<List<Category>> = categoryDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeByLedger(ledgerId: String): Flow<List<Category>> =
        categoryDao.observeByLedger(ledgerId).map { list -> list.map { it.toDomain() } }

    /** 账本 ID → 该账本的预置分类 ID → 种子键。ID 由账本与种子键算出，算过一次就不再变。 */
    private val seedKeys = ConcurrentHashMap<String, Map<String, String>>()

    /** 全部账本的分类取色，规则见 [CategoryColorSlots]。 */
    val colorSlots: Flow<Map<String, Int>> = combine(
        categoryDao.observeAll(),
        database.transactionDao().observeCategoryFirstUse()
            .map { rows -> rows.associate { it.categoryId to it.firstUsedAt } }
            .distinctUntilChanged(),
    ) { entities, firstUsedAt ->
        val categories = entities.map { it.toDomain() }
        val keys = DefaultSeed.seedKeys(categories) { ledgerId -> seedKeys.getOrPut(ledgerId) { DefaultSeed.keysById(ledgerId) } }
        CategoryColorSlots.assign(
            categories, firstUsedAt,
            seedKeyOf = { keys[it.id] },
            nameKeyOf = { CategoryNameKeys.keyFor(it.name, it.type) },
        )
    }.distinctUntilChanged()

    suspend fun getByLedger(ledgerId: String): List<Category> =
        categoryDao.getByLedger(ledgerId).map { it.toDomain() }

    suspend fun getById(id: String): Category? = categoryDao.getById(id)?.toDomain()

    /**
     * 给旧账本补充常用分类。只加旧版种子清单之外的选项；
     * 会跳过已有的同名（包括已归档）分类和已存在的稳定种子 ID。
     */
    suspend fun supplementCommonCategories(ledgerId: String): Result<Int> {
        return try {
            val insertedCount = database.withTransaction {
                val existing = categoryDao.getByLedger(ledgerId)
                var expenseSort = existing
                    .filter { it.type == CategoryType.EXPENSE && it.parentId == null }
                    .maxOfOrNull { it.sortOrder }?.plus(1) ?: 0
                var incomeSort = existing
                    .filter { it.type == CategoryType.INCOME && it.parentId == null }
                    .maxOfOrNull { it.sortOrder }?.plus(1) ?: 0
                var inserted = 0

                val additions = DefaultSeed.SUPPLEMENT_EXPENSE_CATEGORIES.map {
                    Triple(CategoryType.EXPENSE, it, expenseSort++)
                } + DefaultSeed.SUPPLEMENT_INCOME_CATEGORIES.map {
                    Triple(CategoryType.INCOME, it, incomeSort++)
                }

                additions.forEach { (type, key, sortOrder) ->
                    // ID 由稳定的中文种子键生成，与语言无关；同名判断同时比较种子键与当前语言显示名。
                    val id = DefaultSeed.categoryId(ledgerId, type, key)
                    val name = DefaultSeed.displayName(key, text)
                    val alreadyPresent = existing.any {
                        it.id == id ||
                            (it.type == type && it.parentId == null && (it.name == name || it.name == key))
                    }
                    if (!alreadyPresent) {
                        categoryDao.insert(
                            CategoryEntity(
                                id = id,
                                ledgerId = ledgerId,
                                name = name,
                                type = type,
                                parentId = null,
                                sortOrder = sortOrder,
                                isArchived = false,
                            ),
                        )
                        inserted += 1
                    }
                }
                inserted
            }
            Result.success(insertedCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 新建分类。约束（DATA_MODEL.md）：
     * - 最多两级；二级分类 parentId 必须指向同账本一级分类，且父子 type 一致；
     * - 同账本同类型一级分类名称唯一，同一父分类下二级分类名称唯一；
     * - 唯一性校验必须在事务内进行（parentId 可空，不能仅依赖 SQLite UNIQUE）。
     * [iconKey] 为 null 时按名称自动匹配图标。
     */
    suspend fun addCategory(
        ledgerId: String,
        name: String,
        type: CategoryType,
        parentId: String? = null,
        iconKey: String? = null,
    ): Result<Category> {
        return try {
            val category = database.withTransaction {
                val normalizedIconKey = CategoryIconKeys.normalize(iconKey)
                val trimmed = name.trim()
                if (trimmed.isEmpty()) throw UserFacingException(R.string.err_name_empty)
                val parent = parentId?.let { categoryDao.getById(it) }
                if (parentId != null) {
                    if (parent == null) throw UserFacingException(R.string.err_parent_category_not_found)
                    if (parent.ledgerId != ledgerId) throw UserFacingException(R.string.err_parent_category_not_in_ledger)
                    if (parent.parentId != null) throw UserFacingException(R.string.err_category_max_depth)
                    if (parent.type != type) throw UserFacingException(R.string.err_parent_child_type)
                }
                requireFreeName(ledgerId, type, parentId, trimmed, exceptId = null)
                val maxSort = categoryDao.getByLedgerAndType(ledgerId, type)
                    .filter { it.parentId == parentId }
                    .maxOfOrNull { it.sortOrder } ?: -1
                val entity = CategoryEntity(
                    id = UUID.randomUUID().toString(),
                    ledgerId = ledgerId,
                    name = trimmed,
                    type = type,
                    parentId = parentId,
                    sortOrder = maxSort + 1,
                    isArchived = false,
                    iconKey = normalizedIconKey,
                )
                categoryDao.insert(entity)
                entity.toDomain()
            }
            Result.success(category)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 保存名称和图标，要么都成功，要么都不变；层级与类型不变。[iconKey] 为 null 时按名称自动匹配图标。 */
    suspend fun save(id: String, newName: String, iconKey: String?): Result<Unit> = runRepo {
        val icon = CategoryIconKeys.normalize(iconKey)
        database.withTransaction {
            val entity = categoryDao.getById(id) ?: throw UserFacingException(R.string.err_category_not_found)
            val trimmed = newName.trim()
            if (trimmed.isEmpty()) throw UserFacingException(R.string.err_name_empty)
            if (trimmed != entity.name) requireFreeName(entity.ledgerId, entity.type, entity.parentId, trimmed, exceptId = id)
            categoryDao.update(entity.copy(name = trimmed, iconKey = icon))
        }
    }

    private suspend fun requireFreeName(ledgerId: String, type: CategoryType, parentId: String?, name: String, exceptId: String?) {
        val taken = categoryDao.getByLedgerAndType(ledgerId, type)
            .filter { it.parentId == parentId && it.name == name && it.id != exceptId }
        if (taken.isEmpty()) return
        throw if (taken.all { it.isArchived }) UserFacingException(R.string.err_duplicate_deleted, name)
        else UserFacingException(R.string.err_category_duplicate)
    }

    /**
     * 把这几个分类一起归档或恢复，用于撤销 [delete] 和 [restore]；期间被彻底删除的跳过。
     * 归档一级分类时，期间新加的二级也一起归档，不留下看不见父级的二级分类。
     */
    suspend fun setArchived(ids: Collection<String>, archived: Boolean): Result<Unit> = runRepo {
        database.withTransaction {
            val targets = ids.mapNotNull { categoryDao.getById(it) }
            val children = if (!archived) emptyList() else targets.filter { it.parentId == null }.flatMap { root ->
                categoryDao.getByLedger(root.ledgerId).filter { it.parentId == root.id && !it.isArchived && it.id !in ids }
            }
            (targets + children).forEach { categoryDao.update(it.copy(isArchived = archived)) }
        }
    }

    /**
     * 删除分类采用软归档，保留账单与预算中的 categoryId。
     * 删除一级分类时同步归档其二级分类，避免留下看不见父级的活动子分类。
     * 返回这次真正改成已删除的 ID：之前就单独删掉的二级不在其中，撤销时也就不会恢复它们。
     */
    suspend fun delete(id: String): Result<List<String>> = runRepo {
        database.withTransaction {
            val entity = categoryDao.getById(id) ?: throw UserFacingException(R.string.err_category_not_found)
            val children = if (entity.parentId == null) categoryDao.getByLedger(entity.ledgerId).filter { it.parentId == id } else emptyList()
            (children + entity).filterNot { it.isArchived }
                .onEach { categoryDao.update(it.copy(isArchived = true)) }
                .map { it.id }
        }
    }

    /** 恢复已删除的分类；它的一级分类也已删除时一起恢复一级。恢复一级只恢复它自己。返回实际恢复的 ID。 */
    suspend fun restore(id: String): Result<List<String>> = runRepo {
        database.withTransaction {
            val entity = categoryDao.getById(id) ?: throw UserFacingException(R.string.err_category_not_found)
            listOfNotNull(entity.parentId?.let { categoryDao.getById(it) }, entity).filter { it.isArchived }
                .onEach { categoryDao.update(it.copy(isArchived = false)) }
                .map { it.id }
        }
    }

    /** 在同一层级内移动分类；交换排序值可保持父子层级和其他分类稳定。 */
    suspend fun move(id: String, direction: Int): Result<Unit> {
        if (direction !in setOf(-1, 1)) return Result.failure(UserFacingException(R.string.err_invalid_move_direction))
        return try {
            database.withTransaction {
                val entity = categoryDao.getById(id) ?: throw UserFacingException(R.string.err_category_not_found)
                val siblings = categoryDao.getByLedgerAndType(entity.ledgerId, entity.type)
                    .filter { it.parentId == entity.parentId && it.isArchived == entity.isArchived }
                    .sortedBy { it.sortOrder }
                val index = siblings.indexOfFirst { it.id == id }
                val targetIndex = index + direction
                if (index < 0 || targetIndex !in siblings.indices) return@withTransaction
                val target = siblings[targetIndex]
                categoryDao.update(entity.copy(sortOrder = target.sortOrder))
                categoryDao.update(target.copy(sortOrder = entity.sortOrder))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 构建 分类id → 父分类id 映射（供预算分类树汇总使用）。 */
    suspend fun parentMap(ledgerId: String): Map<String, String?> =
        categoryDao.getByLedger(ledgerId).associate { it.id to it.parentId }
}
