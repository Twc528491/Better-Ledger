package io.github.twc528491.betterledger.domain.prediction

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.Transaction
import java.time.Instant
import java.time.ZoneId

/**
 * 一天中的时段（按用户本地时区）：早 05–10、午 10–14、下午 14–17、晚 17–21、夜 21–05。
 */
enum class TimeBucket {
    MORNING,
    NOON,
    AFTERNOON,
    EVENING,
    NIGHT,
    ;

    companion object {
        fun of(epochMillis: Long, zone: ZoneId): TimeBucket {
            val hour = Instant.ofEpochMilli(epochMillis).atZone(zone).hour
            return when (hour) {
                in 5..9 -> MORNING
                in 10..13 -> NOON
                in 14..16 -> AFTERNOON
                in 17..20 -> EVENING
                else -> NIGHT
            }
        }
    }
}

/**
 * 金额档位（主币种，按元计）：<10、10–30、30–100、100–500、≥500。
 */
enum class AmountBand {
    UNDER_10,
    FROM_10_TO_30,
    FROM_30_TO_100,
    FROM_100_TO_500,
    OVER_500,
    ;

    companion object {
        /** [amountMinor] 为最小货币单位（分）。 */
        fun of(amountMinor: Long): AmountBand {
            val major = amountMinor / 100L
            return when {
                amountMinor < 1_000L -> UNDER_10
                major < 30L -> FROM_10_TO_30
                major < 100L -> FROM_30_TO_100
                major < 500L -> FROM_100_TO_500
                else -> OVER_500
            }
        }
    }
}

/**
 * 商家 / 词典都没有命中时，仅用本机历史账单推断一级分类的兜底层（纯 Kotlin，无网络、无新权限）。
 *
 * 顺序（每一层都要求最少支持度：命中数 >= [MIN_SUPPORT_COUNT] 且占该组 >= [MIN_SUPPORT_PERCENT]%）：
 * 1. 同账户（该支付渠道在历史中对应的账户）+ 同时段 + 同金额档；
 * 2. 同账户 + 同时段；3. 同账户 + 同金额档；
 * 4~6. 去掉账户限制后重复 1~3（账户信息不可用时直接从这里开始）；
 * 7. 最近 [RECENT_WINDOW_DAYS] 天里使用最多的一级分类（>= [RECENT_MIN_COUNT] 次，低置信度）。
 *
 * 交易表里没有保存支付渠道，因此用「渠道映射到的账户」作为渠道的代理；一级分类优先，
 * 已归档分类绝不返回。
 */
internal object HistoryFallbackPredictor {

    const val MIN_SUPPORT_COUNT = 2
    const val MIN_SUPPORT_PERCENT = 40
    const val RECENT_WINDOW_DAYS = 30
    const val RECENT_MIN_COUNT = 3
    const val FREQUENT_LIMIT = 6

    private const val MEDIUM_MIN_COUNT = 3
    private const val MEDIUM_MIN_PERCENT = 60
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    data class Result(
        val primaryCategoryId: String,
        val reason: PredictionReason,
        val confidence: PredictionConfidence,
    )

    private data class Entry(
        val rootId: String,
        val tx: Transaction,
        val bucket: TimeBucket,
        val band: AmountBand,
    )

    /**
     * @param ledgerValidTxs 目标账本中未删除、类型匹配且有分类的近期交易。
     * @param predictedAccountId 渠道映射预测的账户，作为渠道代理；为 null 时只用全账户历史。
     */
    fun resolve(
        occurredAt: Long,
        amountMinor: Long,
        ledgerValidTxs: List<Transaction>,
        activeCategoryById: Map<String, Category>,
        allCategoryById: Map<String, Category>,
        predictedAccountId: String?,
        zone: ZoneId,
        nowMs: Long,
    ): Result? {
        val entries = ledgerValidTxs.mapNotNull { tx ->
            val rootId = activeRootId(tx.categoryId, activeCategoryById, allCategoryById) ?: return@mapNotNull null
            Entry(rootId, tx, TimeBucket.of(tx.transactionTime, zone), AmountBand.of(tx.amount))
        }
        if (entries.isEmpty()) return null

        val bucket = TimeBucket.of(occurredAt, zone)
        val band = AmountBand.of(amountMinor)

        val scopes = buildList {
            if (!predictedAccountId.isNullOrBlank()) {
                add(entries.filter { it.tx.accountId == predictedAccountId })
            }
            add(entries)
        }
        for (scope in scopes) {
            if (scope.isEmpty()) continue
            pick(scope.filter { it.bucket == bucket && it.band == band }, PredictionReason.TIME_AMOUNT_HISTORY)
                ?.let { return it }
            pick(scope.filter { it.bucket == bucket }, PredictionReason.TIME_HISTORY)?.let { return it }
            pick(scope.filter { it.band == band }, PredictionReason.AMOUNT_HISTORY)?.let { return it }
        }

        val recent = entries.filter { it.tx.transactionTime >= nowMs - RECENT_WINDOW_DAYS * DAY_MS }
        val top = rank(recent).firstOrNull() ?: return null
        if (top.count < RECENT_MIN_COUNT) return null
        return Result(top.rootId, PredictionReason.RECENT_FREQUENT, PredictionConfidence.LOW)
    }

    /**
     * 近期使用最多的一级分类（未归档、类型匹配），[firstId] 排最前，不足 [FREQUENT_LIMIT] 时按分类排序补齐。
     */
    fun frequentPrimaryIds(
        ledgerValidTxs: List<Transaction>,
        activeCategoryById: Map<String, Category>,
        allCategoryById: Map<String, Category>,
        activePrimaries: List<Category>,
        firstId: String?,
        limit: Int = FREQUENT_LIMIT,
    ): List<String> {
        val entries = ledgerValidTxs.mapNotNull { tx ->
            val rootId = activeRootId(tx.categoryId, activeCategoryById, allCategoryById) ?: return@mapNotNull null
            Entry(rootId, tx, TimeBucket.NOON, AmountBand.UNDER_10)
        }
        val ordered = LinkedHashSet<String>()
        if (firstId != null && activeCategoryById[firstId]?.parentId == null && firstId in activeCategoryById) {
            ordered += firstId
        }
        rank(entries).forEach { ordered += it.rootId }
        activePrimaries.sortedBy { it.sortOrder }.forEach { ordered += it.id }
        return ordered.take(limit)
    }

    private data class Ranked(val rootId: String, val count: Int, val latest: Long)

    private fun rank(entries: List<Entry>): List<Ranked> =
        entries.groupBy { it.rootId }
            .map { (rootId, list) -> Ranked(rootId, list.size, list.maxOf { it.tx.transactionTime }) }
            .sortedWith(compareByDescending<Ranked> { it.count }.thenByDescending { it.latest })

    private fun pick(group: List<Entry>, reason: PredictionReason): Result? {
        if (group.isEmpty()) return null
        val top = rank(group).first()
        if (top.count < MIN_SUPPORT_COUNT) return null
        if (top.count * 100 < group.size * MIN_SUPPORT_PERCENT) return null
        val confidence = if (
            reason == PredictionReason.TIME_AMOUNT_HISTORY &&
            top.count >= MEDIUM_MIN_COUNT &&
            top.count * 100 >= group.size * MEDIUM_MIN_PERCENT
        ) {
            PredictionConfidence.MEDIUM
        } else {
            PredictionConfidence.LOW
        }
        return Result(top.rootId, reason, confidence)
    }

    private fun activeRootId(
        categoryId: String?,
        activeCategoryById: Map<String, Category>,
        allCategoryById: Map<String, Category>,
    ): String? {
        if (categoryId == null) return null
        val cat = allCategoryById[categoryId] ?: return null
        val rootId = cat.parentId ?: cat.id
        val root = activeCategoryById[rootId] ?: return null
        return if (root.parentId == null) root.id else null
    }
}
