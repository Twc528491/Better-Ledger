package io.github.twc528491.betterledger.domain.prediction

import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.domain.model.Merchant
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.sensing.MerchantNameNormalizer
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import java.time.ZoneId
import java.util.Locale

/**
 * 商家别名只读快照（与 `merchant_alias` 表对应，无 Room 依赖）。
 */
data class MerchantAliasSnapshot(
    val ledgerId: String,
    val patternKey: String,
    val merchantId: String,
    val hitCount: Int = 0,
    val lastUsedAt: Long = 0L,
)

/**
 * 商家-一级分类关联只读快照（与 `merchant_category` 表对应，无 Room 依赖）。
 */
data class MerchantCategoryLinkSnapshot(
    val merchantId: String,
    val categoryId: String,
)

/**
 * 支付渠道-全局账户映射只读快照（与 `channel_account_mapping` 表对应，无 Room 依赖）。
 */
data class ChannelAccountMappingSnapshot(
    val channelKey: String,
    val currency: String,
    val accountId: String,
    val updatedAt: Long = 0L,
)

/**
 * 分类与账户预测所需的完整只读数据快照（单一事实源，纯 Kotlin 可单测）。
 */
data class PredictionInput(
    val currentLedgerId: String,
    val ledgers: List<Ledger>,
    val categories: List<Category>,
    val merchants: List<Merchant>,
    val merchantAliases: List<MerchantAliasSnapshot> = emptyList(),
    val merchantCategoryLinks: List<MerchantCategoryLinkSnapshot> = emptyList(),
    val recentTransactions: List<Transaction> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val channelAccountMappings: List<ChannelAccountMappingSnapshot> = emptyList(),
    val lastUsedAccountId: String? = null,
)

/**
 * 预测置信度等级。
 */
enum class PredictionConfidence {
    HIGH,
    MEDIUM,
    LOW,
    NONE,
}

/**
 * 预测命中依据（不含原始通知文本，可安全用于 UI 解释提示与测试断言）。
 */
enum class PredictionReason {
    MERCHANT_HISTORY_SECONDARY_CONFIRMED,
    MERCHANT_HISTORY_PRIMARY_ONLY,
    MERCHANT_LINK_PRIMARY_ONLY,
    KEYWORD_DICTIONARY_PRIMARY,

    /** 词典关键词对应到二级分类（如咖啡店 → 餐饮 / 咖啡）。 */
    KEYWORD_DICTIONARY_SECONDARY,

    /** 历史打分：至少 2 笔金额与时刻都相近的账单支持该分类。 */
    TIME_AMOUNT_HISTORY,

    /** 历史打分：主要由时刻相近的账单支持。 */
    TIME_HISTORY,

    /** 历史打分：主要由金额相近的账单支持。 */
    AMOUNT_HISTORY,

    /** 历史打分：没有金额或时刻相近的账单，只反映近期记账习惯。 */
    RECENT_FREQUENT,
    REFUND_CATEGORY_FALLBACK,
    TRANSFER_NO_CATEGORY,
    UNRESOLVED,
}

/**
 * 分类与账户预测产出模型。
 */
data class CategoryPrediction(
    val targetLedgerId: String,
    val primaryCategoryId: String?,
    val resolvedCategoryId: String?,
    val resolvedLevel: Int,
    val secondaryQuickPicks: List<String> = emptyList(),
    val predictedMerchantId: String? = null,
    val predictedAccountId: String? = null,
    val predictedTargetAccountId: String? = null,
    val confidenceLevel: PredictionConfidence,
    val reason: PredictionReason,
    /**
     * 最多 [CategoryPredictor.MAX_CANDIDATES] 个候选分类（一级或二级，均未归档、属于目标账本），
     * 供通知与小窗共用；预选的分类一定在其中。转账为空。
     */
    val candidateCategoryIds: List<String> = emptyList(),
)

/**
 * 纯 Kotlin 单一事实源分类预测引擎。
 *
 * 核心规则（HANDOFF 2.6 & 2.7）：
 * 1. **目标账本定位**：默认 `currentLedgerId`；若事件币种与当前账本本位币不一致，切换至第一个同币种未归档账本；
 * 2. **顺序**：已匹配商家 → 退款分类 → 关键词词典 → 历史打分，前一步命中就不再往后走；
 *    - 商家经 `merchant_alias`（`patternKey`）或规范化名称匹配，综合 `merchant_category` 关联与
 *      近期未删除交易统计锁定最高分一级分类；
 *    - 词典先找名称对应的二级分类，再退回一级分类；
 *    - 历史打分见 [HistoryScorePredictor]；把握为“低”时不预选，只给候选；
 * 3. **二级分类要有证据才落定**（`resolvedLevel = 2`），否则停留在一级分类：
 *    - 商家路径：「该二级分类出现 >= 2 次且占该商家在该一级下有子类交易的 >= 70%」或
 *      「最近连续 2 次均为同一二级分类」；
 *    - 历史打分：至少 2 笔金额相近的账单，且占所属一级分类得分的 60% 以上；
 * 4. **全局账户映射**：
 *    - 按 `channel_account_mapping (channelKey, currency)` 匹配未归档且同币种账户；
 *    - 映射缺失或账户已归档/币种不符时，回退 `lastUsedAccountId` 或目标账本首个可用同币种账户；
 *    - 转账场景尽量同时推断转出与转入账户且保证二者不同。
 */
object CategoryPredictor {

    private const val MERCHANT_LINK_BONUS = 15
    private const val TRANSACTION_WEIGHT = 10
    private const val SECONDARY_MIN_COUNT = 2
    private const val SECONDARY_MIN_PERCENT = 70L

    /** 候选分类个数：回测中前五个比前三个多覆盖约 10 个百分点。 */
    const val MAX_CANDIDATES = 5

    fun predict(
        event: ParsedPaymentEvent,
        input: PredictionInput,
        zone: ZoneId = ZoneId.systemDefault(),
    ): CategoryPrediction {
        val targetLedger = resolveTargetLedger(event.currency, input)
        val targetLedgerId = targetLedger?.id ?: input.currentLedgerId
        val targetCurrency = targetLedger?.baseCurrency ?: event.currency

        val (accountId, targetAccountId) = predictAccounts(
            event = event,
            targetCurrency = targetCurrency,
            input = input,
        )

        // 转账交易不关联收支分类，仅输出目标账本与转出/转入账户预测
        if (event.type == TransactionType.TRANSFER) {
            val confidence = when {
                accountId != null && targetAccountId != null -> PredictionConfidence.HIGH
                accountId != null || targetAccountId != null -> PredictionConfidence.MEDIUM
                else -> PredictionConfidence.LOW
            }
            return CategoryPrediction(
                targetLedgerId = targetLedgerId,
                primaryCategoryId = null,
                resolvedCategoryId = null,
                resolvedLevel = 0,
                secondaryQuickPicks = emptyList(),
                predictedMerchantId = null,
                predictedAccountId = accountId,
                predictedTargetAccountId = targetAccountId,
                confidenceLevel = confidence,
                reason = PredictionReason.TRANSFER_NO_CATEGORY,
            )
        }

        val expectedCategoryType = when (event.type) {
            TransactionType.EXPENSE -> CategoryType.EXPENSE
            TransactionType.INCOME -> CategoryType.INCOME
            TransactionType.TRANSFER -> error("Unreachable")
        }

        val allLedgerCategoriesOfType = input.categories.filter {
            it.ledgerId == targetLedgerId && it.type == expectedCategoryType
        }
        val allCategoryById = allLedgerCategoriesOfType.associateBy { it.id }

        val activeCategories = allLedgerCategoriesOfType.filter { !it.isArchived }
        val activeCategoryById = activeCategories.associateBy { it.id }
        val activePrimaries = activeCategories
            .filter { it.parentId == null }
            .sortedBy { it.sortOrder }
        val activeChildrenByParent = activeCategories
            .filter { it.parentId != null && it.parentId in activeCategoryById }
            .groupBy { it.parentId!! }
            .mapValues { (_, list) -> list.sortedBy { it.sortOrder } }

        // 目标账本近期未删除且类型匹配的交易（按时间倒序）
        val ledgerValidTxs = input.recentTransactions
            .filter { !it.isDeleted && it.ledgerId == targetLedgerId && it.type == event.type && it.categoryId != null }
            .sortedWith(compareByDescending<Transaction> { it.transactionTime }.thenByDescending { it.createdAt })

        val ranking = HistoryScorePredictor.rank(
            occurredAt = event.occurredAt,
            amountMinor = event.amount,
            ledgerValidTxs = ledgerValidTxs,
            activeCategoryById = activeCategoryById,
            allCategoryById = allCategoryById,
            // 只认渠道明确映射到的账户；回退出来的“上次使用账户”不是证据。
            mappedAccountId = mappedSourceAccount(event, targetCurrency, input)?.id,
            zone = zone,
        )

        val matchedMerchant = matchMerchant(
            event = event,
            targetLedgerId = targetLedgerId,
            input = input,
            ledgerValidTxs = ledgerValidTxs,
        )

        fun quickPicksUnder(rootId: String): List<String> = rankSecondaryQuickPicks(
            activeChildren = activeChildrenByParent[rootId].orEmpty(),
            merchantTxsUnderPrimary = emptyList(),
            ledgerTxsUnderPrimary = txsUnderPrimary(ledgerValidTxs, rootId, allCategoryById),
        )

        fun prediction(
            rootId: String?,
            resolvedId: String?,
            quickPicks: List<String>,
            candidates: List<String>,
            confidence: PredictionConfidence,
            reason: PredictionReason,
        ) = CategoryPrediction(
            targetLedgerId = targetLedgerId,
            primaryCategoryId = rootId,
            resolvedCategoryId = resolvedId,
            resolvedLevel = if (resolvedId == null) 0 else if (resolvedId == rootId) 1 else 2,
            secondaryQuickPicks = quickPicks,
            predictedMerchantId = matchedMerchant?.id,
            predictedAccountId = accountId,
            predictedTargetAccountId = null,
            confidenceLevel = confidence,
            reason = reason,
            // 候选不足时用近期最常用的一级分类补齐，保证总有东西可点。
            candidateCategoryIds = (candidates + frequentPrimaryIds(ranking, activePrimaries))
                .distinct()
                .take(MAX_CANDIDATES),
        )

        /** 一级分类已经确定（商家 / 退款 / 词典）时的候选：预选项 → 该一级下得分高的 → 其余二级 → 其他。 */
        fun candidatesWithin(rootId: String, resolvedId: String, preferred: List<String>): List<String> =
            listOf(resolvedId) + preferred +
                ranking.filter { it.rootId == rootId }.map { it.categoryId } +
                activeChildrenByParent[rootId].orEmpty().map { it.id } +
                ranking.map { it.categoryId }

        // 1. 优先通过已匹配商家的 merchant_category + 近期未删除交易锁定一级分类
        if (matchedMerchant != null) {
            val merchantResolution = resolveFromMatchedMerchant(
                merchant = matchedMerchant,
                activeCategoryById = activeCategoryById,
                allCategoryById = allCategoryById,
                activeChildrenByParent = activeChildrenByParent,
                input = input,
                ledgerValidTxs = ledgerValidTxs,
            )
            if (merchantResolution != null) {
                val usedWithMerchant = ledgerValidTxs
                    .filter { it.merchantId == matchedMerchant.id }
                    .mapNotNullTo(HashSet()) { it.categoryId }
                return prediction(
                    rootId = merchantResolution.primaryCategoryId,
                    resolvedId = merchantResolution.resolvedCategoryId,
                    quickPicks = merchantResolution.secondaryQuickPicks,
                    candidates = candidatesWithin(
                        rootId = merchantResolution.primaryCategoryId,
                        resolvedId = merchantResolution.resolvedCategoryId,
                        preferred = merchantResolution.secondaryQuickPicks.filter { it in usedWithMerchant },
                    ),
                    confidence = merchantResolution.confidenceLevel,
                    reason = merchantResolution.reason,
                )
            }
        }

        // 2. 退款事件回退至目标账本「退款/Refunds」一级收入分类
        if (event.isRefund && expectedCategoryType == CategoryType.INCOME) {
            val refundPrimary = findPrimaryByPreferredNames(
                primaries = activePrimaries,
                preferredNames = listOf("退款", "refunds", "refund"),
            )
            if (refundPrimary != null) {
                return prediction(
                    rootId = refundPrimary.id,
                    resolvedId = refundPrimary.id,
                    quickPicks = quickPicksUnder(refundPrimary.id),
                    candidates = candidatesWithin(refundPrimary.id, refundPrimary.id, emptyList()),
                    confidence = PredictionConfidence.MEDIUM,
                    reason = PredictionReason.REFUND_CATEGORY_FALLBACK,
                )
            }
        }

        // 3. 本地中英双语关键词词典：先找名称对应的二级分类，再退回一级分类
        val fromDictionary = BilingualCategoryDictionary.match(
            event = event,
            expectedType = expectedCategoryType,
            activePrimaries = activePrimaries,
            activeChildren = activePrimaries.flatMap { activeChildrenByParent[it.id].orEmpty() },
        )
        if (fromDictionary != null) {
            val rootId = fromDictionary.parentId ?: fromDictionary.id
            return prediction(
                rootId = rootId,
                resolvedId = fromDictionary.id,
                quickPicks = quickPicksUnder(rootId),
                candidates = candidatesWithin(rootId, fromDictionary.id, emptyList()),
                confidence = PredictionConfidence.MEDIUM,
                reason = if (fromDictionary.parentId == null) {
                    PredictionReason.KEYWORD_DICTIONARY_PRIMARY
                } else {
                    PredictionReason.KEYWORD_DICTIONARY_SECONDARY
                },
            )
        }

        // 4. 仅用本机历史打分，前面三步命中时完全不会走到这里。
        // 没有把握时不预选：回测里这样的预选五笔错四笔，只按得分给出候选。
        val history = HistoryScorePredictor.resolve(ranking)
        val chosen = history?.takeIf { it.confidence != PredictionConfidence.LOW }
        return prediction(
            rootId = chosen?.rootId,
            resolvedId = chosen?.categoryId,
            quickPicks = chosen?.let { quickPicksUnder(it.rootId) }.orEmpty(),
            candidates = listOfNotNull(chosen?.categoryId) + ranking.map { it.categoryId },
            confidence = history?.confidence ?: PredictionConfidence.NONE,
            reason = chosen?.reason ?: PredictionReason.UNRESOLVED,
        )
    }

    /** 一级分类按近期账单数排序，没有历史的按分类排序补在后面。 */
    private fun frequentPrimaryIds(
        ranking: List<HistoryScorePredictor.CategoryScore>,
        activePrimaries: List<Category>,
    ): List<String> {
        val bills = ranking.groupBy { it.rootId }.mapValues { (_, entries) -> entries.sumOf { it.bills } }
        return activePrimaries
            .sortedWith(compareByDescending<Category> { bills[it.id] ?: 0 }.thenBy { it.sortOrder })
            .map { it.id }
    }

    private fun resolveTargetLedger(
        eventCurrency: String,
        input: PredictionInput,
    ): Ledger? {
        val activeLedgers = input.ledgers.filter { !it.isArchived }
        if (activeLedgers.isEmpty()) return null

        val current = activeLedgers.firstOrNull { it.id == input.currentLedgerId }
        val normalizedCurrency = eventCurrency.trim().uppercase(Locale.ROOT)
        if (current != null && current.baseCurrency.equals(normalizedCurrency, ignoreCase = true)) {
            return current
        }

        return activeLedgers.firstOrNull { it.baseCurrency.equals(normalizedCurrency, ignoreCase = true) }
            ?: current
            ?: activeLedgers.first()
    }

    private fun predictAccounts(
        event: ParsedPaymentEvent,
        targetCurrency: String,
        input: PredictionInput,
    ): Pair<String?, String?> {
        val eligibleAccounts = input.accounts.filter {
            !it.isArchived && it.currency.equals(targetCurrency, ignoreCase = true)
        }
        if (eligibleAccounts.isEmpty()) return null to null
        val eligibleById = eligibleAccounts.associateBy { it.id }

        fun lookupMapping(channelKey: String?): Account? = mappedAccount(channelKey, targetCurrency, input)

        if (event.type != TransactionType.TRANSFER) {
            val resolved = mappedSourceAccount(event, targetCurrency, input)
                ?: input.lastUsedAccountId?.let { eligibleById[it] }
                ?: eligibleAccounts.firstOrNull()
            return resolved?.id to null
        }

        // 转账场景：先解析显式映射（转出 & 转入），再补齐启发式/回退，确保二者不同
        var source = lookupMapping(event.channelKey)
        var target = lookupMapping(event.targetChannelKey)?.takeIf { it.id != source?.id }

        if (source == null) {
            source = inferAccountByChannelHeuristic(
                channelKey = event.channelKey,
                eligibleAccounts = eligibleAccounts,
                excludeAccountId = target?.id,
            )
        }
        if (target == null && !event.targetChannelKey.isNullOrBlank()) {
            target = inferAccountByChannelHeuristic(
                channelKey = event.targetChannelKey,
                eligibleAccounts = eligibleAccounts,
                excludeAccountId = source?.id,
            )
        }

        if (source == null) {
            source = input.lastUsedAccountId
                ?.let { eligibleById[it] }
                ?.takeIf { it.id != target?.id }
                ?: eligibleAccounts.firstOrNull { it.id != target?.id }
        }

        // 若目标仍为空，绝不盲目填入与转出相同的账户，留空交由小窗确认
        if (target != null && target.id == source?.id) {
            target = null
        }

        return source?.id to target?.id
    }

    /** 渠道在映射表中明确对应的账户（未归档、币种一致）；没有映射时为 null。 */
    private fun mappedAccount(channelKey: String?, targetCurrency: String, input: PredictionInput): Account? {
        if (channelKey.isNullOrBlank()) return null
        val mapping = input.channelAccountMappings
            .filter {
                it.channelKey.equals(channelKey, ignoreCase = true) &&
                    it.currency.equals(targetCurrency, ignoreCase = true)
            }
            .maxByOrNull { it.updatedAt }
            ?: return null
        return input.accounts.firstOrNull {
            it.id == mapping.accountId && !it.isArchived && it.currency.equals(targetCurrency, ignoreCase = true)
        }
    }

    /** 付款渠道（或通知里的卡尾号）映射到的账户。 */
    private fun mappedSourceAccount(event: ParsedPaymentEvent, targetCurrency: String, input: PredictionInput): Account? {
        mappedAccount(event.channelKey, targetCurrency, input)?.let { return it }
        val cardLast4 = event.cardLast4?.takeIf { it.isNotBlank() } ?: return null
        val cardKey = ParsedPaymentEvent.bankCardChannelKey(cardLast4)
        if (cardKey.equals(event.channelKey, ignoreCase = true) ||
            cardKey.equals(event.targetChannelKey, ignoreCase = true)
        ) {
            return null
        }
        return mappedAccount(cardKey, targetCurrency, input)
    }

    private fun inferAccountByChannelHeuristic(
        channelKey: String,
        eligibleAccounts: List<Account>,
        excludeAccountId: String?,
    ): Account? {
        val key = channelKey.trim().lowercase(Locale.ROOT)
        val pool = eligibleAccounts.filter { it.id != excludeAccountId }
        if (pool.isEmpty()) return null

        if (key.startsWith("bank_card_")) {
            val last4 = key.removePrefix("bank_card_")
            if (last4.length == 4) {
                pool.firstOrNull { it.name.contains(last4) }?.let { return it }
            }
        }

        return when (key) {
            ParsedPaymentEvent.CHANNEL_WECHAT_PAY ->
                pool.firstOrNull { it.type == AccountType.WECHAT }
            ParsedPaymentEvent.CHANNEL_WECHAT_LQT ->
                pool.firstOrNull { it.name.contains("零钱通") }
                    ?: pool.firstOrNull { it.type == AccountType.INVESTMENT || it.type == AccountType.SAVINGS }
            ParsedPaymentEvent.CHANNEL_ALIPAY ->
                pool.firstOrNull { it.type == AccountType.ALIPAY }
            ParsedPaymentEvent.CHANNEL_ALIPAY_YUEBAO ->
                pool.firstOrNull { it.name.contains("余额宝") || it.name.contains("余利宝") }
                    ?: pool.firstOrNull { it.type == AccountType.INVESTMENT || it.type == AccountType.SAVINGS }
            ParsedPaymentEvent.CHANNEL_CREDIT_CARD ->
                pool.firstOrNull { it.type == AccountType.CREDIT_CARD }
            else -> null
        }
    }

    private fun matchMerchant(
        event: ParsedPaymentEvent,
        targetLedgerId: String,
        input: PredictionInput,
        ledgerValidTxs: List<Transaction>,
    ): Merchant? {
        val activeMerchants = input.merchants.filter { it.ledgerId == targetLedgerId && !it.isArchived }
        if (activeMerchants.isEmpty()) return null
        val activeById = activeMerchants.associateBy { it.id }

        val rawEventPatternKey = event.patternKey?.let { MerchantNameNormalizer.nameKey(it) }?.takeIf { it.isNotEmpty() }
        val eventPatternKey = event.patternKey?.let { MerchantNameNormalizer.patternKey(it) }
            ?: rawEventPatternKey
            ?: event.cleanedMerchant?.let { MerchantNameNormalizer.patternKey(it) }
            ?: event.rawMerchant?.let { MerchantNameNormalizer.patternKey(it) }
        val eventNameKey = (event.cleanedMerchant ?: event.rawMerchant)?.let { MerchantNameNormalizer.nameKey(it) }

        // 1. 优先通过 merchant_alias (ledgerId + patternKey) 命中未归档商家
        //    同时兼容保留空格/连字符的 patternKey（如阶段 3.1 PendingPaymentRepository.normalizePatternKey）
        if (eventPatternKey != null || eventNameKey != null) {
            val matchedAlias = input.merchantAliases
                .filter { alias ->
                    if (alias.ledgerId != targetLedgerId || alias.merchantId !in activeById) return@filter false
                    val rawAliasKey = MerchantNameNormalizer.nameKey(alias.patternKey)
                    val canonicalAliasKey = MerchantNameNormalizer.patternKey(alias.patternKey) ?: rawAliasKey
                    (eventPatternKey != null && (canonicalAliasKey == eventPatternKey || rawAliasKey == eventPatternKey)) ||
                        (rawEventPatternKey != null && rawAliasKey == rawEventPatternKey) ||
                        (eventNameKey != null && rawAliasKey == eventNameKey)
                }
                .sortedWith(
                    compareByDescending<MerchantAliasSnapshot> { it.hitCount }
                        .thenByDescending { it.lastUsedAt },
                )
                .firstOrNull()
            if (matchedAlias != null) {
                return activeById[matchedAlias.merchantId]
            }
        }

        // 2. 回退通过规范化名称匹配目标账本未归档商家
        val txCountByMerchant = ledgerValidTxs
            .mapNotNull { it.merchantId }
            .groupingBy { it }
            .eachCount()

        val nameMatches = activeMerchants.filter { merchant ->
            val mNameKey = MerchantNameNormalizer.nameKey(merchant.name)
            val mPatternKey = MerchantNameNormalizer.patternKey(merchant.name)
            (eventNameKey != null && mNameKey == eventNameKey) ||
                (eventPatternKey != null && mPatternKey == eventPatternKey)
        }
        return nameMatches
            .sortedWith(
                compareByDescending<Merchant> { txCountByMerchant[it.id] ?: 0 }
                    .thenBy { it.createdAt },
            )
            .firstOrNull()
    }

    private data class MerchantCategoryResolution(
        val primaryCategoryId: String,
        val resolvedCategoryId: String,
        val resolvedLevel: Int,
        val secondaryQuickPicks: List<String>,
        val confidenceLevel: PredictionConfidence,
        val reason: PredictionReason,
    )

    private fun resolveFromMatchedMerchant(
        merchant: Merchant,
        activeCategoryById: Map<String, Category>,
        allCategoryById: Map<String, Category>,
        activeChildrenByParent: Map<String, List<Category>>,
        input: PredictionInput,
        ledgerValidTxs: List<Transaction>,
    ): MerchantCategoryResolution? {
        fun activeRootIdOf(categoryId: String?): String? {
            if (categoryId == null) return null
            val cat = allCategoryById[categoryId] ?: return null
            val rootId = cat.parentId ?: cat.id
            val root = activeCategoryById[rootId] ?: return null
            return if (root.parentId == null) root.id else null
        }

        val linkedPrimaryIds: Set<String> = input.merchantCategoryLinks
            .asSequence()
            .filter { it.merchantId == merchant.id }
            .mapNotNull { activeRootIdOf(it.categoryId) }
            .toSet()

        val merchantTxs = ledgerValidTxs.filter { it.merchantId == merchant.id }
        val txsByPrimary: Map<String, List<Transaction>> = merchantTxs
            .mapNotNull { tx -> activeRootIdOf(tx.categoryId)?.let { rootId -> rootId to tx } }
            .groupBy({ it.first }, { it.second })

        val candidatePrimaryIds = linkedPrimaryIds + txsByPrimary.keys
        if (candidatePrimaryIds.isEmpty()) return null

        val bestPrimaryId = candidatePrimaryIds.maxWithOrNull(
            compareBy<String> { primaryId ->
                val txCount = txsByPrimary[primaryId]?.size ?: 0
                val linkBonus = if (primaryId in linkedPrimaryIds) MERCHANT_LINK_BONUS else 0
                txCount * TRANSACTION_WEIGHT + linkBonus
            }
                .thenBy { primaryId -> txsByPrimary[primaryId]?.maxOfOrNull { it.transactionTime } ?: Long.MIN_VALUE }
                .thenBy { primaryId -> if (primaryId in linkedPrimaryIds) 1 else 0 }
                .thenByDescending { primaryId -> activeCategoryById[primaryId]?.sortOrder ?: Int.MAX_VALUE },
        ) ?: return null

        val merchantTxsUnderPrimary = txsByPrimary[bestPrimaryId].orEmpty()
        val activeChildren = activeChildrenByParent[bestPrimaryId].orEmpty()
        val activeChildIds = activeChildren.mapTo(HashSet()) { it.id }

        val quickPicks = rankSecondaryQuickPicks(
            activeChildren = activeChildren,
            merchantTxsUnderPrimary = merchantTxsUnderPrimary,
            ledgerTxsUnderPrimary = txsUnderPrimary(ledgerValidTxs, bestPrimaryId, allCategoryById),
        )

        val confirmedSecondaryId = resolveHighConfidenceSecondary(
            primaryCategoryId = bestPrimaryId,
            merchantTxsUnderPrimary = merchantTxsUnderPrimary,
            activeChildIds = activeChildIds,
            allCategoryById = allCategoryById,
            activeCategoryById = activeCategoryById,
        )

        return if (confirmedSecondaryId != null) {
            MerchantCategoryResolution(
                primaryCategoryId = bestPrimaryId,
                resolvedCategoryId = confirmedSecondaryId,
                resolvedLevel = 2,
                secondaryQuickPicks = quickPicks,
                confidenceLevel = PredictionConfidence.HIGH,
                reason = PredictionReason.MERCHANT_HISTORY_SECONDARY_CONFIRMED,
            )
        } else {
            val hasHistory = merchantTxsUnderPrimary.isNotEmpty()
            MerchantCategoryResolution(
                primaryCategoryId = bestPrimaryId,
                resolvedCategoryId = bestPrimaryId,
                resolvedLevel = 1,
                secondaryQuickPicks = quickPicks,
                confidenceLevel = if (hasHistory) PredictionConfidence.HIGH else PredictionConfidence.MEDIUM,
                reason = if (hasHistory) {
                    PredictionReason.MERCHANT_HISTORY_PRIMARY_ONLY
                } else {
                    PredictionReason.MERCHANT_LINK_PRIMARY_ONLY
                },
            )
        }
    }

    /**
     * 二级分类高置信度敲定规则：
     * 1. 最近连续 2 次（在该锁定一级分类下）均为同一未归档二级分类；或
     * 2. 同一未归档二级分类出现 >= 2 次且占该商家在该一级下所有有子类交易的 >= 70%（使用整数乘法避免浮点误差）。
     */
    private fun resolveHighConfidenceSecondary(
        primaryCategoryId: String,
        merchantTxsUnderPrimary: List<Transaction>,
        activeChildIds: Set<String>,
        allCategoryById: Map<String, Category>,
        activeCategoryById: Map<String, Category>,
    ): String? {
        if (activeChildIds.isEmpty() || merchantTxsUnderPrimary.size < SECONDARY_MIN_COUNT) return null

        // 条件 A：最近连续 2 次交易均为同一未归档二级分类
        val latestFirst = merchantTxsUnderPrimary[0].categoryId
        val latestSecond = merchantTxsUnderPrimary[1].categoryId
        if (latestFirst != null && latestFirst == latestSecond && latestFirst in activeChildIds) {
            return latestFirst
        }

        // 条件 B：在该一级分类下有子类交易中，某未归档二级分类出现 >= 2 次且占比 >= 70%
        val subTxs = merchantTxsUnderPrimary.filter { tx ->
            val cat = tx.categoryId?.let { allCategoryById[it] }
            cat != null && cat.parentId == primaryCategoryId
        }
        val totalSubTxs = subTxs.size
        if (totalSubTxs < SECONDARY_MIN_COUNT) return null

        val groupedActiveSub = subTxs
            .filter { it.categoryId in activeChildIds }
            .groupBy { it.categoryId!! }

        val topEntry = groupedActiveSub.entries.maxWithOrNull(
            compareBy<Map.Entry<String, List<Transaction>>> { it.value.size }
                .thenBy { entry -> entry.value.maxOfOrNull { it.transactionTime } ?: Long.MIN_VALUE }
                .thenByDescending { entry -> activeCategoryById[entry.key]?.sortOrder ?: Int.MAX_VALUE },
        ) ?: return null

        val topCount = topEntry.value.size
        val meetsFrequencyAndRatio =
            topCount >= SECONDARY_MIN_COUNT &&
                topCount.toLong() * 100L >= totalSubTxs.toLong() * SECONDARY_MIN_PERCENT

        return if (meetsFrequencyAndRatio) topEntry.key else null
    }

    private fun txsUnderPrimary(
        ledgerValidTxs: List<Transaction>,
        primaryId: String,
        allCategoryById: Map<String, Category>,
    ): List<Transaction> = ledgerValidTxs.filter { tx ->
        val cat = tx.categoryId?.let { allCategoryById[it] } ?: return@filter false
        cat.id == primaryId || cat.parentId == primaryId
    }

    private fun rankSecondaryQuickPicks(
        activeChildren: List<Category>,
        merchantTxsUnderPrimary: List<Transaction>,
        ledgerTxsUnderPrimary: List<Transaction>,
    ): List<String> {
        if (activeChildren.isEmpty()) return emptyList()

        val merchantCounts = merchantTxsUnderPrimary
            .mapNotNull { it.categoryId }
            .groupingBy { it }
            .eachCount()
        val ledgerCounts = ledgerTxsUnderPrimary
            .mapNotNull { it.categoryId }
            .groupingBy { it }
            .eachCount()
        val latestTxTime = ledgerTxsUnderPrimary
            .groupBy { it.categoryId }
            .mapValues { (_, list) -> list.maxOfOrNull { it.transactionTime } ?: Long.MIN_VALUE }

        return activeChildren
            .sortedWith(
                compareByDescending<Category> { merchantCounts[it.id] ?: 0 }
                    .thenByDescending { ledgerCounts[it.id] ?: 0 }
                    .thenByDescending { latestTxTime[it.id] ?: Long.MIN_VALUE }
                    .thenBy { it.sortOrder },
            )
            .map { it.id }
    }

    internal fun findPrimaryByPreferredNames(
        primaries: List<Category>,
        preferredNames: List<String>,
    ): Category? {
        if (primaries.isEmpty()) return null
        val normalizedPrimaries = primaries.map { it to MerchantNameNormalizer.nameKey(it.name) }
        for (target in preferredNames) {
            val normalizedTarget = target.trim().lowercase(Locale.ROOT)
            // 先精确匹配分类名
            normalizedPrimaries.firstOrNull { (_, name) -> name == normalizedTarget }?.let { return it.first }
            // 再做包含匹配（如自定义分类「日常餐饮」「交通出行」「Food & Drink」）
            normalizedPrimaries.firstOrNull { (_, name) ->
                name.contains(normalizedTarget) || (normalizedTarget.length >= 2 && normalizedTarget.contains(name))
            }?.let { return it.first }
        }
        return null
    }
}

/**
 * 本地离线中英双语关键词词典：当未命中已有商家时，将商户名或脱敏提示词映射到目标账本的未归档分类。
 * 用户常把“咖啡”“打车”建成二级分类，因此同一个名称先看一级、再看二级；规则里的名称由具体到笼统排列，
 * 所以“咖啡”作为餐饮的二级分类时会先于“餐饮”命中。
 */
internal object BilingualCategoryDictionary {

    private data class KeywordRule(
        val type: CategoryType,
        val keywords: List<String>,
        /** 目标分类名，由具体到笼统。 */
        val preferredNames: List<String>,
    )

    private val RULES: List<KeywordRule> = listOf(
        // ===== 支出类 =====
        // 咖啡 / 饮品（优先匹配「咖啡/Coffee」，无该一级分类时自动回退至「餐饮/Food」）
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "星巴克", "瑞幸", "库迪", "幸运咖", "挪瓦", "蓝瓶", "皮爷", "喜茶", "奈雪", "霸王茶姬",
                "茶百道", "古茗", "蜜雪冰城", "一点点", "沪上阿姨", "书亦烧仙草", "咖啡", "奶茶", "饮品",
                "starbucks", "luckin", "cotti", "manner", "seesaw", "costa", "tims", "peet", "blue bottle",
                "coffee", "cafe", "café", "espresso", "latte", "boba", "tea house",
            ),
            preferredNames = listOf("咖啡", "coffee", "饮品", "餐饮", "food", "dining"),
        ),
        // 餐饮 / 外卖 / 餐厅
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "麦当劳", "肯德基", "必胜客", "汉堡王", "赛百味", "达美乐", "海底捞", "西贝", "太二",
                "外婆家", "老乡鸡", "大米先生", "沙县", "兰州拉面", "杨国福", "张亮", "麻辣烫", "好利来",
                "鲍师傅", "巴黎贝甜", "美团外卖", "饿了么", "餐厅", "饭店", "酒楼", "餐馆", "食堂",
                "火锅", "烧烤", "烤肉", "日料", "韩料", "披萨", "面馆", "饺子", "包子", "快餐", "外卖",
                "面包", "烘焙", "小吃", "餐饮", "早餐", "午餐", "晚餐",
                "mcdonald", "kfc", "pizza hut", "burger king", "subway", "domino", "restaurant",
                "bistro", "bakery", "diner", "sushi", "ramen", "noodle", "bbq", "hotpot", "canteen", "food",
            ),
            preferredNames = listOf("餐饮", "food", "dining", "meal"),
        ),
        // 生鲜 / 买菜 / 水果
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "盒马", "叮咚买菜", "朴朴超市", "小象超市", "美团买菜", "百果园", "鲜丰水果",
                "生鲜", "菜市场", "买菜", "水果", "蔬菜",
                "fresh", "produce", "grocery", "groceries", "whole foods", "trader joe",
            ),
            preferredNames = listOf("生鲜", "groceries", "购物", "shopping", "餐饮", "food"),
        ),
        // 超市 / 便利店
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "全家", "罗森", "便利蜂", "美宜佳", "红旗连锁", "山姆", "开市客", "永辉", "大润发",
                "华润万家", "物美", "联华", "沃尔玛", "家乐福", "奥乐齐", "麦德龙", "屈臣氏", "名创优品",
                "超市", "便利店", "百货",
                "familymart", "lawson", "7-eleven", "7eleven", "walmart", "costco", "sam's club",
                "aldi", "carrefour", "supermarket", "convenience", "mart", "target",
            ),
            preferredNames = listOf("购物", "shopping", "日用", "household", "生鲜", "groceries"),
        ),
        // 汽车 / 加油 / 停车 / 高速
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "中石油", "中石化", "壳牌", "特来电", "星星充电", "加油", "油站", "充电桩", "停车",
                "高速", "洗车", "车险", "4s店", "汽车",
                "shell", "chevron", "exxon", "parking", "toll", "etc", "fuel", "gas station", "supercharger",
            ),
            preferredNames = listOf("汽车", "car", "交通", "transport", "transit"),
        ),
        // 交通 / 打车 / 地铁 / 公交
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "滴滴", "高德打车", "曹操出行", "t3出行", "享道出行", "首汽约车", "嘀嗒", "哈啰",
                "青桔", "美团单车", "地铁", "公交", "通卡", "羊城通", "一卡通", "乘车码", "打车",
                "出租车", "网约车", "交通",
                "didi", "uber", "lyft", "grab", "taxi", "metro", "transit", "bus", "rail", "commute",
            ),
            preferredNames = listOf("交通", "transport", "transit", "出行"),
        ),
        // 旅行 / 机票 / 高铁 / 酒店
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "12306", "中国铁路", "高铁", "火车", "国航", "东航", "南航", "海航", "春秋航空",
                "吉祥航空", "携程", "飞猪", "去哪儿", "同程", "华住", "亚朵", "全季", "如家",
                "汉庭", "万豪", "希尔顿", "洲际", "航空", "机票", "酒店", "民宿", "景区",
                "airbnb", "booking", "expedia", "trip.com", "marriott", "hilton", "hyatt",
                "airline", "airways", "flight", "hotel", "resort", "travel",
            ),
            preferredNames = listOf("旅行", "travel", "交通", "transport"),
        ),
        // 医疗 / 医院 / 药房
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "医院", "诊所", "门诊", "挂号", "体检", "牙科", "口腔", "眼科", "药房", "药店",
                "大药房", "益丰", "老百姓", "一心堂", "国大药房", "海王星辰", "同仁堂", "叮当快药",
                "美团买药", "京东健康", "阿里健康", "医保", "医疗", "疫苗",
                "hospital", "clinic", "pharmacy", "drugstore", "medical", "dental", "health", "cvs", "walgreens",
            ),
            preferredNames = listOf("医疗", "medical", "health", "healthcare"),
        ),
        // 通讯 / 话费 / 宽带
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "中国移动", "中国联通", "中国电信", "中国广电", "话费", "流量", "宽带", "通讯", "通信",
                "china mobile", "china unicom", "china telecom", "verizon", "at&t", "t-mobile", "telecom", "mobile",
            ),
            preferredNames = listOf("通讯", "phone", "telecom", "通信"),
        ),
        // 数码 / 电子
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "苹果", "华为商城", "小米之家", "小米商城", "大疆", "索尼", "联想", "戴尔", "三星",
                "数码", "电脑", "电子", "app store",
                "apple", "xiaomi", "huawei", "dji", "sony", "lenovo", "dell", "best buy", "electronics",
            ),
            preferredNames = listOf("数码", "electronics", "devices", "购物", "shopping"),
        ),
        // 订阅 / 会员 / 云服务
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "爱奇艺", "腾讯视频", "优酷", "芒果tv", "哔哩哔哩", "网易云音乐", "qq音乐",
                "百度网盘", "夸克网盘", "订阅", "续费",
                "netflix", "spotify", "youtube", "icloud", "chatgpt", "openai", "claude", "github",
                "dropbox", "notion", "microsoft 365", "adobe", "subscription",
            ),
            preferredNames = listOf("订阅", "subscriptions", "娱乐", "entertainment"),
        ),
        // 娱乐 / 电影 / 游戏 / 演出
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "万达影城", "猫眼", "淘票票", "电影", "影城", "影院", "ktv", "密室", "剧本杀",
                "迪士尼", "环球影城", "大麦", "演唱会", "游乐园", "游戏", "娱乐",
                "steam", "nintendo", "playstation", "xbox", "cinema", "movie", "theater", "disney",
                "ticketmaster", "entertainment", "gaming",
            ),
            preferredNames = listOf("娱乐", "entertainment", "movie"),
        ),
        // 水电 / 燃气
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "国家电网", "南方电网", "自来水", "燃气", "煤气", "水费", "电费", "水电", "供暖", "暖气",
                "utilities", "electric", "water bill", "power",
            ),
            preferredNames = listOf("水电", "utilities", "居住", "housing", "home"),
        ),
        // 住房 / 房租 / 物业
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "自如", "链家", "贝壳", "我爱我家", "相寓", "蛋壳", "房租", "租金", "物业", "物业费",
                "房贷", "按揭", "住房", "居住",
                "rent", "housing", "mortgage", "property", "apartment", "hoa",
            ),
            preferredNames = listOf("居住", "housing", "home", "住房"),
        ),
        // 服饰
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "优衣库", "耐克", "阿迪达斯", "迪卡侬", "无印良品", "服饰", "服装", "鞋服", "男装", "女装",
                "uniqlo", "zara", "h&m", "nike", "adidas", "lululemon", "decathlon", "muji", "clothing", "apparel",
            ),
            preferredNames = listOf("服饰", "clothing", "购物", "shopping"),
        ),
        // 电商 / 综合购物
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "淘宝", "天猫", "京东", "拼多多", "唯品会", "得物", "小红书", "宜家", "亚马逊",
                "商场", "旗舰店", "购物",
                "taobao", "tmall", "jd.com", "pinduoduo", "amazon", "ikea", "shopping", "mall", "store",
            ),
            preferredNames = listOf("购物", "shopping", "日用", "household"),
        ),
        // 快递 / 物流
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "顺丰", "中通", "圆通", "申通", "韵达", "极兔", "京东物流", "菜鸟", "邮政", "快递", "寄件",
                "sf express", "fedex", "ups", "dhl", "usps", "ems", "shipping", "delivery",
            ),
            preferredNames = listOf("快递", "shipping", "日用", "household", "购物", "shopping"),
        ),
        // 教育 / 图书
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "新华书店", "西西弗", "当当", "得到", "极客时间", "书店", "学费", "培训", "课程", "教育",
                "bookstore", "kindle", "udemy", "coursera", "tuition", "education", "course",
            ),
            preferredNames = listOf("教育", "education", "学习"),
        ),
        // 运动 / 健身
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "乐刻", "超级猩猩", "威尔士", "健身", "瑜伽", "普拉提", "游泳", "羽毛球", "球馆", "运动",
                "gym", "fitness", "yoga", "pilates", "sport", "keep",
            ),
            preferredNames = listOf("运动", "fitness", "sports", "娱乐", "entertainment"),
        ),
        // 宠物
        KeywordRule(
            type = CategoryType.EXPENSE,
            keywords = listOf(
                "瑞鹏", "宠物", "猫粮", "狗粮", "动物医院", "宠物店",
                "pet", "petsmart", "petco", "vet", "veterinary",
            ),
            preferredNames = listOf("宠物", "pets"),
        ),

        // ===== 收入类 =====
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("代发工资", "工资", "薪资", "发薪", "月薪", "薪酬", "salary", "payroll", "wage"),
            preferredNames = listOf("工资", "salary"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("年终奖", "奖金", "绩效", "bonus"),
            preferredNames = listOf("奖金", "bonus", "工资", "salary"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("报销", "差旅报销", "reimbursement", "reimburse"),
            preferredNames = listOf("报销", "reimbursement"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("退款", "退货", "退费", "refund", "refunded"),
            preferredNames = listOf("退款", "refunds", "refund"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("结息", "利息", "interest"),
            preferredNames = listOf("利息", "interest", "理财", "investments"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("分红", "股息", "dividend"),
            preferredNames = listOf("分红", "dividends", "理财", "investments"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("基金", "理财", "收益", "investment"),
            preferredNames = listOf("理财", "investments"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("租金", "房租", "rental", "rent"),
            preferredNames = listOf("租金", "rental income", "rent"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("闲鱼", "转转", "二手", "resale", "secondhand"),
            preferredNames = listOf("二手出售", "resale", "其他收入", "other income"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("兼职", "劳务", "外包", "freelance", "side job"),
            preferredNames = listOf("兼职", "side job"),
        ),
        KeywordRule(
            type = CategoryType.INCOME,
            keywords = listOf("补贴", "补助", "津贴", "退税", "subsidy", "allowance"),
            preferredNames = listOf("补贴", "allowances", "其他收入", "other income"),
        ),
    )

    /** @return 命中的一级或二级分类；都没有时为 null。 */
    fun match(
        event: ParsedPaymentEvent,
        expectedType: CategoryType,
        activePrimaries: List<Category>,
        activeChildren: List<Category>,
    ): Category? {
        if (activePrimaries.isEmpty()) return null

        val searchTexts = buildList {
            event.cleanedMerchant?.takeIf { it.isNotBlank() }?.let(::add)
            event.rawMerchant?.takeIf { it.isNotBlank() && it != event.cleanedMerchant }?.let(::add)
            event.categoryHint?.takeIf { it.isNotBlank() }?.let(::add)
        }
        if (searchTexts.isEmpty()) return null

        for (rule in RULES) {
            if (rule.type != expectedType) continue
            val matchedKeywords = rule.keywords.filter { keyword -> searchTexts.any { containsKeyword(it, keyword) } }
            if (matchedKeywords.isEmpty()) continue
            // 关键词本身就是用户的分类名（“停车”“水果”），比规则的目标名更具体。
            findByName(matchedKeywords, activePrimaries, activeChildren, rule.preferredNames)?.let { return it }
            // 逐个目标名：同名一级 → 同名二级 → 名称相近的一级（如“日常餐饮”）→ 以它开头的二级（如“咖啡奶茶”）。
            // 二级只认开头，避免“Fast food”“网上购物”这类笼统包含的名称抢走一级分类。
            for (name in rule.preferredNames) {
                findByName(listOf(name), activePrimaries, activeChildren, rule.preferredNames)?.let { return it }
                CategoryPredictor.findPrimaryByPreferredNames(activePrimaries, listOf(name))?.let { return it }
                activeChildren.firstOrNull { nameKey(it.name).startsWith(nameKey(name)) }?.let { return it }
            }
        }
        return null
    }

    /**
     * 按名称精确查找，同名时一级优先于二级（“旅行 / 餐饮”不应抢走“餐饮”）；
     * 有多个同名二级时，取所属一级符合规则目标名的那个。
     */
    private fun findByName(
        names: List<String>,
        primaries: List<Category>,
        children: List<Category>,
        preferredRootNames: List<String>,
    ): Category? {
        val preferredRoots = preferredRootNames.map(::nameKey)
        for (name in names.map(::nameKey)) {
            primaries.firstOrNull { nameKey(it.name) == name }?.let { return it }
            val sameName = children.filter { nameKey(it.name) == name }
            sameName.minByOrNull { child ->
                val rootName = primaries.firstOrNull { it.id == child.parentId }?.let { nameKey(it.name) }
                preferredRoots.indexOf(rootName).takeIf { it >= 0 } ?: Int.MAX_VALUE
            }?.let { return it }
        }
        return null
    }

    private fun nameKey(name: String): String = MerchantNameNormalizer.nameKey(name)

    private fun containsKeyword(text: String, keyword: String): Boolean {
        val lowerText = text.lowercase(Locale.ROOT)
        val lowerKey = keyword.lowercase(Locale.ROOT)
        val isShortAscii = lowerKey.length <= 4 && lowerKey.all { it in 'a'..'z' || it in '0'..'9' }
        return if (isShortAscii) {
            Regex("""(?<![a-z0-9])${Regex.escape(lowerKey)}(?![a-z0-9])""").containsMatchIn(lowerText)
        } else {
            lowerText.contains(lowerKey)
        }
    }
}
