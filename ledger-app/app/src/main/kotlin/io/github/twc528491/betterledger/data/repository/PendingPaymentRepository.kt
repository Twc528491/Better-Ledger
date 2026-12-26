package io.github.twc528491.betterledger.data.repository

import androidx.room.withTransaction
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.local.entity.AccountEntity
import io.github.twc528491.betterledger.data.local.entity.ChannelAccountMappingEntity
import io.github.twc528491.betterledger.data.local.entity.MerchantAliasEntity
import io.github.twc528491.betterledger.data.local.entity.PendingPaymentEntity
import io.github.twc528491.betterledger.domain.model.ChannelAccountMapping
import io.github.twc528491.betterledger.domain.model.MerchantAlias
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.PendingPaymentFlags
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.UserFacingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/** 新增待确认支付草稿。amount 必须为最小货币单位正整数。 */
data class PendingPaymentDraft(
    val id: String? = null,
    val ledgerId: String,
    val channelKey: String,
    val rawMerchant: String? = null,
    val predictedType: TransactionType,
    val amount: Long,
    val currency: String,
    val predictedAccountId: String? = null,
    val predictedTargetAccountId: String? = null,
    val predictedCategoryId: String? = null,
    val predictedMerchantId: String? = null,
    val confidenceLevel: String = "LOW",
    val flags: Set<String> = emptySet(),
    val dedupFingerprint: String,
    val mergedSourceSummary: String? = null,
    val status: PendingPaymentStatus = PendingPaymentStatus.PENDING,
    val occurredAt: Long,
)

/**
 * 打开记账小窗或后台快捷确认入库前的实时有效性校验结果。
 * `pending_payment` 刻意不建数据库外键，因此消费前须通过本结果完成失效引用回退或置空。
 */
data class PendingPaymentValidation(
    /** 经实时校验与回退/置空修正后的待确认记录（不直接改写原数据库行）。 */
    val payment: PendingPayment,
    /** 是否存在可用的未归档目标账本。 */
    val ledgerAvailable: Boolean,
    /** 原始 ledgerId 已失效/归档/币种不匹配，已回退到其他未归档账本。 */
    val ledgerFallbackApplied: Boolean,
    /** 目标账本本位币是否与识别币种一致。 */
    val currencyMatchesLedger: Boolean,
    /** 原预测账户失效/缺失，已尝试回退到渠道映射、最近账户或同币种首个可用账户（或置空）。 */
    val accountFallbackApplied: Boolean,
    /** 原预测转入账户失效、与转出账户相同或不适用于非转账，已置空。 */
    val targetAccountCleared: Boolean,
    /** 原预测分类失效、跨账本、类型不匹配、父分类已归档或适用于转账，已置空。 */
    val categoryCleared: Boolean,
    /** 原预测商家失效、已归档或跨账本，已置空。 */
    val merchantCleared: Boolean,
    /** 交易时间早于相关账户的 initialBalanceTime，后台快捷确认应降级交由小窗处理。 */
    val requiresEarlyTimeConfirmation: Boolean,
) {
    /**
     * 除分类（或转入账户）外，记录本身是否可以直接入账：账本与币种有效、无失效 / 归档回退或置空、
     * 无疑似重复 / 跨源合并 / 退款标记、无需提前账户起始时间、账户齐全。
     */
    private val isOtherwiseReady: Boolean
        get() = payment.status == PendingPaymentStatus.PENDING &&
            payment.amount > 0L &&
            ledgerAvailable &&
            !ledgerFallbackApplied &&
            currencyMatchesLedger &&
            !accountFallbackApplied &&
            !targetAccountCleared &&
            !merchantCleared &&
            !requiresEarlyTimeConfirmation &&
            !payment.isSuspectedDuplicate &&
            !payment.isCrossSourceMerged &&
            !payment.isRefund &&
            payment.predictedAccountId != null

    /** 是否满足后台快捷确认（通知上的“记为 …”）的条件。 */
    val canAutoConfirm: Boolean
        get() = isOtherwiseReady && !categoryCleared && when (payment.predictedType) {
            TransactionType.TRANSFER ->
                payment.predictedTargetAccountId != null &&
                    payment.predictedTargetAccountId != payment.predictedAccountId
            TransactionType.EXPENSE, TransactionType.INCOME -> payment.predictedCategoryId != null
        }

    /** 只差一个分类：没猜出来，或猜到的分类已失效。 */
    val lacksOnlyCategory: Boolean
        get() = isOtherwiseReady && payment.predictedType != TransactionType.TRANSFER &&
            payment.predictedCategoryId == null
}

/**
 * 待确认支付收件箱、商家别名（`merchant_alias`）与支付渠道账户映射（`channel_account_mapping`）仓库。
 */
class PendingPaymentRepository(private val database: AppDatabase) {

    private val pendingDao = database.pendingPaymentDao()
    private val aliasDao = database.merchantAliasDao()
    private val channelMappingDao = database.channelAccountMappingDao()

    // ---------- 待确认支付 CRUD 与查询 ----------

    fun observePending(): Flow<List<PendingPayment>> =
        pendingDao.observeByStatus(PendingPaymentStatus.PENDING.name).map { list -> list.map { it.toDomain() } }

    fun observePendingByLedger(ledgerId: String): Flow<List<PendingPayment>> =
        pendingDao.observeByLedgerAndStatus(ledgerId, PendingPaymentStatus.PENDING.name)
            .map { list -> list.map { it.toDomain() } }

    fun observePendingCount(): Flow<Int> =
        pendingDao.observeCountByStatus(PendingPaymentStatus.PENDING.name)

    fun observeById(id: String): Flow<PendingPayment?> =
        pendingDao.observeById(id).map { it?.toDomain() }

    suspend fun getById(id: String): PendingPayment? =
        pendingDao.getById(id)?.toDomain()

    suspend fun getPending(): List<PendingPayment> =
        pendingDao.getByStatus(PendingPaymentStatus.PENDING.name).map { it.toDomain() }

    suspend fun getPendingByLedger(ledgerId: String): List<PendingPayment> =
        pendingDao.getByLedgerAndStatus(ledgerId, PendingPaymentStatus.PENDING.name).map { it.toDomain() }

    /** 按内容指纹与起始时间窗查询近期记录（用于防重与疑似重复匹配）。 */
    suspend fun findByFingerprintSince(dedupFingerprint: String, sinceOccurredAt: Long): List<PendingPayment> =
        pendingDao.getByFingerprintSince(dedupFingerprint, sinceOccurredAt).map { it.toDomain() }

    /** 查询起始时间窗以来的全部记录（含已确认/已忽略，用于短时防重与跨源合并）。 */
    suspend fun getRecentSince(sinceOccurredAt: Long): List<PendingPayment> =
        pendingDao.getRecentSince(sinceOccurredAt).map { it.toDomain() }

    /** 查询起始时间窗以来的待确认记录（用于跨源合并候选）。 */
    suspend fun getRecentPendingSince(sinceOccurredAt: Long): List<PendingPayment> =
        pendingDao.getRecentByStatusSince(PendingPaymentStatus.PENDING.name, sinceOccurredAt)
            .map { it.toDomain() }

    suspend fun add(draft: PendingPaymentDraft, now: Long = TimeUtils.now()): Result<PendingPayment> = runRepo {
        if (draft.amount <= 0L) throw UserFacingException(R.string.err_amount_positive)
        val channelKey = draft.channelKey.trim()
        if (channelKey.isEmpty()) throw UserFacingException(R.string.err_name_empty)
        val currency = draft.currency.trim()
        if (currency.isEmpty()) throw UserFacingException(R.string.err_currency_mismatch)
        val entity = PendingPaymentEntity(
            id = draft.id?.trim()?.takeIf { it.isNotEmpty() } ?: UUID.randomUUID().toString(),
            ledgerId = draft.ledgerId,
            channelKey = channelKey,
            rawMerchant = draft.rawMerchant?.trim()?.takeIf { it.isNotEmpty() },
            predictedType = draft.predictedType,
            amount = draft.amount,
            currency = currency,
            predictedAccountId = draft.predictedAccountId,
            predictedTargetAccountId = draft.predictedTargetAccountId,
            predictedCategoryId = draft.predictedCategoryId,
            predictedMerchantId = draft.predictedMerchantId,
            confidenceLevel = draft.confidenceLevel.trim().ifEmpty { "LOW" },
            flags = PendingPaymentFlags.encode(draft.flags),
            dedupFingerprint = draft.dedupFingerprint.trim(),
            mergedSourceSummary = draft.mergedSourceSummary?.trim()?.takeIf { it.isNotEmpty() },
            status = draft.status.name,
            occurredAt = draft.occurredAt,
            createdAt = now,
            updatedAt = now,
        )
        pendingDao.insert(entity)
        entity.toDomain()
    }

    suspend fun update(payment: PendingPayment, now: Long = TimeUtils.now()): Result<PendingPayment> = runRepo {
        if (payment.amount <= 0L) throw UserFacingException(R.string.err_amount_positive)
        val existing = pendingDao.getById(payment.id)
            ?: throw UserFacingException(R.string.err_transaction_not_found)
        val updated = payment.copy(
            createdAt = existing.createdAt,
            updatedAt = now,
        )
        pendingDao.update(updated.toEntity())
        updated
    }

    /**
     * 与 [update] 相同，但写入前在同一事务里复查状态：期间已被记账或忽略时什么都不改，返回 null，
     * 不会把刚确认的付款改回待确认。
     */
    suspend fun updateIfPending(payment: PendingPayment, now: Long = TimeUtils.now()): Result<PendingPayment?> = runRepo {
        database.withTransaction {
            if (pendingDao.getById(payment.id)?.status != PendingPaymentStatus.PENDING.name) null
            else update(payment.copy(status = PendingPaymentStatus.PENDING), now).getOrThrow()
        }
    }

    /** 待确认 → 已确认；记录不存在或已处理过时失败。 */
    suspend fun markConfirmed(id: String, now: Long = TimeUtils.now()): Result<Unit> =
        updateStatus(id, PendingPaymentStatus.PENDING, PendingPaymentStatus.CONFIRMED, now)

    /** 待确认 → 已忽略；记录不存在或已处理过时失败。 */
    suspend fun markDismissed(id: String, now: Long = TimeUtils.now()): Result<Unit> =
        updateStatus(id, PendingPaymentStatus.PENDING, PendingPaymentStatus.DISMISSED, now)

    /** 恢复为待确认；[from] 是撤销前应有的状态，对不上时失败。 */
    suspend fun reopenAsPending(id: String, from: PendingPaymentStatus, now: Long = TimeUtils.now()): Result<Unit> =
        updateStatus(id, from, PendingPaymentStatus.PENDING, now)

    /** 批量忽略，返回这次真正改成已忽略的 ID；期间已在别处处理的不在其中，撤销时也就不会动到它们。 */
    suspend fun markDismissedBatch(ids: List<String>, now: Long = TimeUtils.now()): Result<List<String>> = runRepo {
        database.withTransaction {
            ids.distinct().chunked(BATCH_CHUNK).flatMap { chunk ->
                val pending = pendingDao.filterByStatus(chunk, PendingPaymentStatus.PENDING.name).toSet()
                if (pending.isNotEmpty()) {
                    pendingDao.updateStatusBatch(
                        pending.toList(), PendingPaymentStatus.PENDING.name, PendingPaymentStatus.DISMISSED.name, now,
                    )
                }
                chunk.filter { it in pending }
            }
        }
    }

    suspend fun delete(id: String): Result<Unit> = runRepo {
        pendingDao.deleteById(id)
        Unit
    }

    /**
     * 自动清理超过 [retentionDays] 天（默认 7 天）的已确认（CONFIRMED）或已忽略（DISMISSED）记录。
     * 待确认（PENDING）记录不会被清理。
     */
    suspend fun cleanupExpiredProcessed(
        now: Long = TimeUtils.now(),
        retentionDays: Long = DEFAULT_RETENTION_DAYS,
    ): Int {
        require(retentionDays >= 0L) { "retentionDays must be non-negative" }
        val cutoff = now - retentionDays * MILLIS_PER_DAY
        return pendingDao.deleteProcessedBefore(cutoff)
    }

    private suspend fun updateStatus(
        id: String,
        from: PendingPaymentStatus,
        to: PendingPaymentStatus,
        now: Long,
    ): Result<Unit> = runRepo {
        val affected = pendingDao.updateStatus(id, from.name, to.name, now)
        if (affected == 0) throw UserFacingException(R.string.quick_add_already_handled)
        Unit
    }

    // ---------- 实时有效性校验 ----------

    /** 按 ID 加载待确认记录并执行实时有效性校验；记录不存在时返回 null。 */
    suspend fun validateForReview(
        paymentId: String,
        lastUsedAccountId: String? = null,
    ): PendingPaymentValidation? {
        val payment = getById(paymentId) ?: return null
        return validate(payment, lastUsedAccountId)
    }

    /**
     * 在同一数据库快照事务内实时校验 `ledgerId` / `predictedAccountId` / `predictedTargetAccountId` /
     * `predictedCategoryId` / `predictedMerchantId` 是否仍存在、未归档且币种与所属账本一致。
     * 失效引用按规则自动回退或置空，不修改数据库中的原始行。
     */
    suspend fun validate(
        payment: PendingPayment,
        lastUsedAccountId: String? = null,
    ): PendingPaymentValidation = database.withTransaction {
        val ledgerDao = database.ledgerDao()
        val accountDao = database.accountDao()
        val categoryDao = database.categoryDao()
        val merchantDao = database.merchantDao()

        // 1. 校验目标账本：需存在、未归档且本位币与支付币种一致；否则回退至同币种首个未归档账本或首个可用账本。
        val originalLedger = ledgerDao.getById(payment.ledgerId)
        val resolvedLedger = if (
            originalLedger != null &&
            !originalLedger.isArchived &&
            originalLedger.baseCurrency == payment.currency
        ) {
            originalLedger
        } else {
            val activeLedgers = ledgerDao.getAll().filter { !it.isArchived }
            activeLedgers.firstOrNull { it.baseCurrency == payment.currency }
                ?: activeLedgers.firstOrNull()
        }
        val ledgerAvailable = resolvedLedger != null
        val ledgerFallbackApplied = resolvedLedger != null && resolvedLedger.id != payment.ledgerId
        val resolvedLedgerId = resolvedLedger?.id ?: payment.ledgerId
        val targetCurrency = resolvedLedger?.baseCurrency ?: payment.currency
        val currencyMatchesLedger = resolvedLedger != null && resolvedLedger.baseCurrency == payment.currency

        suspend fun activeAccountMatchingCurrency(accountId: String?): AccountEntity? {
            if (accountId.isNullOrBlank()) return null
            val account = accountDao.getById(accountId) ?: return null
            return account.takeIf { !it.isArchived && it.currency == targetCurrency }
        }

        // 2. 校验主账户：需存在、未归档且币种与目标账本一致；否则按渠道映射 → 最近账户 → 同币种首个可用账户回退。
        val directAccount = activeAccountMatchingCurrency(payment.predictedAccountId)
        val resolvedAccount = directAccount ?: run {
            val mappedId = channelMappingDao.get(payment.channelKey, targetCurrency)?.accountId
            activeAccountMatchingCurrency(mappedId)
                ?: activeAccountMatchingCurrency(lastUsedAccountId)
                ?: accountDao.getByCurrency(targetCurrency).firstOrNull { !it.isArchived }
        }
        val accountFallbackApplied = resolvedAccount?.id != payment.predictedAccountId

        // 3. 校验转入账户：仅转账适用；需存在、未归档、同币种且不得与转出账户相同，否则置空。
        val resolvedTargetAccount = if (payment.predictedType == TransactionType.TRANSFER) {
            activeAccountMatchingCurrency(payment.predictedTargetAccountId)
                ?.takeIf { it.id != resolvedAccount?.id }
        } else {
            null
        }
        val targetAccountCleared = payment.predictedTargetAccountId != null &&
            resolvedTargetAccount?.id != payment.predictedTargetAccountId

        // 4. 校验分类：转账不设分类；收支需同账本、未归档、类型一致，二级分类还需父分类有效且未归档。
        val resolvedCategoryId = if (
            resolvedLedger != null &&
            (payment.predictedType == TransactionType.EXPENSE || payment.predictedType == TransactionType.INCOME) &&
            !payment.predictedCategoryId.isNullOrBlank()
        ) {
            val category = categoryDao.getById(payment.predictedCategoryId)
            val validCategory = category != null &&
                category.ledgerId == resolvedLedger.id &&
                !category.isArchived &&
                category.type.name == payment.predictedType.name
            val validParent = if (validCategory && category!!.parentId != null) {
                val parent = categoryDao.getById(category.parentId)
                parent != null &&
                    parent.ledgerId == resolvedLedger.id &&
                    parent.parentId == null &&
                    !parent.isArchived &&
                    parent.type == category.type
            } else {
                validCategory
            }
            if (validParent) category!!.id else null
        } else {
            null
        }
        val categoryCleared = payment.predictedCategoryId != null &&
            resolvedCategoryId != payment.predictedCategoryId

        // 5. 校验商家：转账不设商家；收支需同账本且未归档，否则置空。
        val resolvedMerchantId = if (
            resolvedLedger != null &&
            payment.predictedType != TransactionType.TRANSFER &&
            !payment.predictedMerchantId.isNullOrBlank()
        ) {
            val merchant = merchantDao.getById(payment.predictedMerchantId)
            merchant?.takeIf { it.ledgerId == resolvedLedger.id && !it.isArchived }?.id
        } else {
            null
        }
        val merchantCleared = payment.predictedMerchantId != null &&
            resolvedMerchantId != payment.predictedMerchantId

        // 6. 检查是否早于相关账户的初始余额时间。
        val earlySource = resolvedAccount != null && payment.occurredAt < resolvedAccount.initialBalanceTime
        val earlyTarget = payment.predictedType == TransactionType.TRANSFER &&
            resolvedTargetAccount != null &&
            payment.occurredAt < resolvedTargetAccount.initialBalanceTime

        val sanitized = payment.copy(
            ledgerId = resolvedLedgerId,
            predictedAccountId = resolvedAccount?.id,
            predictedTargetAccountId = resolvedTargetAccount?.id,
            predictedCategoryId = resolvedCategoryId,
            predictedMerchantId = resolvedMerchantId,
        )

        PendingPaymentValidation(
            payment = sanitized,
            ledgerAvailable = ledgerAvailable,
            ledgerFallbackApplied = ledgerFallbackApplied,
            currencyMatchesLedger = currencyMatchesLedger,
            accountFallbackApplied = accountFallbackApplied,
            targetAccountCleared = targetAccountCleared,
            categoryCleared = categoryCleared,
            merchantCleared = merchantCleared,
            requiresEarlyTimeConfirmation = earlySource || earlyTarget,
        )
    }

    // ---------- 商家别名（merchant_alias）读写与 upsert ----------

    fun observeMerchantAliases(ledgerId: String): Flow<List<MerchantAlias>> =
        aliasDao.observeByLedger(ledgerId).map { list -> list.map { it.toDomain() } }

    suspend fun getMerchantAliases(ledgerId: String): List<MerchantAlias> =
        aliasDao.getByLedger(ledgerId).map { it.toDomain() }

    suspend fun findMerchantAlias(ledgerId: String, patternKey: String): MerchantAlias? {
        val normalized = normalizePatternKey(patternKey)
        if (normalized.isEmpty()) return null
        return aliasDao.getByPatternKey(ledgerId, normalized)?.toDomain()
    }

    /**
     * 写入或更新商家别名映射：
     * - 同账本下已存在同 `patternKey` 且指向同一商家时，递增 `hitCount` 并刷新 `lastUsedAt`/`updatedAt`；
     * - 已存在同 `patternKey` 但改绑到新商家时，更新 `merchantId` 并重置 `hitCount = 1`；
     * - 不存在时新建记录。
     */
    suspend fun upsertMerchantAlias(
        ledgerId: String,
        patternKey: String,
        rawSample: String,
        merchantId: String,
        now: Long = TimeUtils.now(),
    ): Result<MerchantAlias> = runRepo {
        val normalizedKey = normalizePatternKey(patternKey)
        if (normalizedKey.isEmpty()) throw UserFacingException(R.string.err_name_empty)
        val trimmedSample = rawSample.trim().ifEmpty { normalizedKey }
        database.withTransaction {
            val merchant = database.merchantDao().getById(merchantId)
                ?: throw UserFacingException(R.string.err_merchant_not_found)
            if (merchant.ledgerId != ledgerId) {
                throw UserFacingException(R.string.err_merchant_not_in_ledger)
            }
            if (merchant.isArchived) {
                throw UserFacingException(R.string.err_merchant_deleted)
            }
            val existing = aliasDao.getByPatternKey(ledgerId, normalizedKey)
            val entity = if (existing == null) {
                MerchantAliasEntity(
                    id = UUID.randomUUID().toString(),
                    ledgerId = ledgerId,
                    patternKey = normalizedKey,
                    rawSample = trimmedSample,
                    merchantId = merchantId,
                    hitCount = 1,
                    lastUsedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ).also { aliasDao.insert(it) }
            } else {
                existing.copy(
                    rawSample = trimmedSample,
                    merchantId = merchantId,
                    hitCount = if (existing.merchantId == merchantId) existing.hitCount + 1 else 1,
                    lastUsedAt = now,
                    updatedAt = now,
                ).also { aliasDao.update(it) }
            }
            entity.toDomain()
        }
    }

    suspend fun deleteMerchantAlias(id: String): Result<Unit> = runRepo {
        aliasDao.deleteById(id)
        Unit
    }

    // ---------- 支付渠道默认账户映射（channel_account_mapping）读写与 upsert ----------

    fun observeChannelAccountMappings(): Flow<List<ChannelAccountMapping>> =
        channelMappingDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getChannelAccountMappings(currency: String? = null): List<ChannelAccountMapping> =
        (if (currency == null) channelMappingDao.getAll() else channelMappingDao.getByCurrency(currency))
            .map { it.toDomain() }

    suspend fun findChannelAccountMapping(channelKey: String, currency: String): ChannelAccountMapping? {
        val key = channelKey.trim()
        val curr = currency.trim()
        if (key.isEmpty() || curr.isEmpty()) return null
        return channelMappingDao.get(key, curr)?.toDomain()
    }

    /** 查找仍有效（存在、未归档且币种匹配）的渠道默认账户 ID。 */
    suspend fun findValidMappedAccountId(channelKey: String, currency: String): String? {
        val mapping = findChannelAccountMapping(channelKey, currency) ?: return null
        val account = database.accountDao().getById(mapping.accountId) ?: return null
        return account.takeIf { !it.isArchived && it.currency == mapping.currency }?.id
    }

    suspend fun upsertChannelAccountMapping(
        channelKey: String,
        currency: String,
        accountId: String,
        now: Long = TimeUtils.now(),
    ): Result<ChannelAccountMapping> = runRepo {
        val key = channelKey.trim()
        val curr = currency.trim()
        if (key.isEmpty()) throw UserFacingException(R.string.err_name_empty)
        if (curr.isEmpty()) throw UserFacingException(R.string.err_account_currency_mismatch)
        database.withTransaction {
            val account = database.accountDao().getById(accountId)
                ?: throw UserFacingException(R.string.err_account_not_found)
            if (account.isArchived) {
                throw UserFacingException(R.string.err_account_archived_unusable)
            }
            if (account.currency != curr) {
                throw UserFacingException(R.string.err_account_currency_mismatch)
            }
            val entity = ChannelAccountMappingEntity(
                channelKey = key,
                currency = curr,
                accountId = accountId,
                updatedAt = now,
            )
            channelMappingDao.upsert(entity)
            entity.toDomain()
        }
    }

    suspend fun deleteChannelAccountMapping(channelKey: String, currency: String): Result<Unit> = runRepo {
        channelMappingDao.delete(channelKey.trim(), currency.trim())
        Unit
    }

    private inline fun <T> runRepo(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    companion object {
        const val DEFAULT_RETENTION_DAYS = 7L
        const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
        private const val BATCH_CHUNK = 500

        /** 商户别名规范化键：去首尾空白、合并中间空白、转小写。 */
        fun normalizePatternKey(raw: String): String =
            raw.trim().replace(Regex("\\s+"), " ").lowercase()
    }
}
