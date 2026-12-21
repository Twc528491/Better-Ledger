package io.github.twc528491.betterledger.domain.prediction

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.Transaction
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow

/**
 * 商家与词典都没有命中时，用本机历史账单给各个具体分类打分（纯 Kotlin，无网络、无新权限）。
 *
 * 每笔历史账单按与本次付款的相似度得到一个权重，累加到它所记的分类（一级或二级）：
 * 金额 × 时刻 × 新近程度 × 工作日/周末是否一致 × 账户是否一致。
 * 权重取自所有者真实账单上的回测（docs/DESIGN_NOTES.md“分类预测”、`PredictionBacktest`）。
 *
 * 权重是相似度，不是金额，因此使用浮点；金额本身始终是整数。
 */
internal object HistoryScorePredictor {

    const val LOOKBACK_DAYS = 180L

    private const val AMOUNT_LOG_SCALE = 0.15
    private const val EXACT_AMOUNT_BOOST = 6.0
    private const val TIME_FLOOR = 0.05
    private const val TIME_SCALE_HOURS = 4.0
    private const val RECENCY_HALF_LIFE_DAYS = 30.0
    private const val SAME_DAY_CLASS_BOOST = 1.25
    private const val SAME_ACCOUNT_BOOST = 2.0

    /** 二级分类落定：金额相近（±25%）的账单至少 2 笔，且占所属一级分类得分的 60% 以上。 */
    private const val MIN_SIMILAR_BILLS = 2
    private const val MIN_SHARE_IN_ROOT = 0.6

    /** 某个一级分类下的历史不足 2 笔时不预选它：一笔账单不构成习惯，但仍可作为候选。 */
    private const val MIN_BILLS_IN_ROOT = 2

    /** 时刻相差 3 小时以内视为“同时段”，只用于说明预测依据。 */
    private const val SIMILAR_TIME_HOURS = 3.0

    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val HOUR_MS = 60.0 * 60.0 * 1000.0

    data class CategoryScore(
        val categoryId: String,
        val rootId: String,
        val score: Double,
        val bills: Int,
        val similarAmount: Int,
        val similarTime: Int,
        val similarAmountAndTime: Int,
        val latest: Long,
    )

    data class Result(
        val rootId: String,
        val categoryId: String,
        val reason: PredictionReason,
        val confidence: PredictionConfidence,
    ) {
        val level: Int get() = if (categoryId == rootId) 1 else 2
    }

    /**
     * 各具体分类按得分从高到低。已归档的二级分类并入其一级分类；一级分类已归档的历史整体忽略。
     *
     * @param ledgerValidTxs 目标账本中未删除、类型匹配且有分类的交易。
     * @param mappedAccountId 支付渠道明确映射到的账户；没有映射时为 null，不使用账户这一项。
     */
    fun rank(
        occurredAt: Long,
        amountMinor: Long,
        ledgerValidTxs: List<Transaction>,
        activeCategoryById: Map<String, Category>,
        allCategoryById: Map<String, Category>,
        mappedAccountId: String?,
        zone: ZoneId,
    ): List<CategoryScore> {
        val hour = hourOfDay(occurredAt, zone)
        val weekend = isWeekend(occurredAt, zone)
        val since = occurredAt - LOOKBACK_DAYS * DAY_MS

        return ledgerValidTxs
            .filter { it.transactionTime >= since && it.amount > 0 }
            .mapNotNull { tx ->
                activeCategoryOf(tx.categoryId, activeCategoryById, allCategoryById)?.let { it to tx }
            }
            .groupBy({ it.first }, { it.second })
            .map { (category, txs) ->
                var score = 0.0
                var similarAmount = 0
                var similarTime = 0
                var similarBoth = 0
                txs.forEach { tx ->
                    val hoursApart = circularHours(hour, hourOfDay(tx.transactionTime, zone))
                    score += amountWeight(tx.amount, amountMinor) *
                        timeWeight(hoursApart) *
                        recencyWeight(occurredAt - tx.transactionTime) *
                        (if (isWeekend(tx.transactionTime, zone) == weekend) SAME_DAY_CLASS_BOOST else 1.0) *
                        (if (mappedAccountId != null && tx.accountId == mappedAccountId) SAME_ACCOUNT_BOOST else 1.0)
                    val amountClose = isSimilarAmount(tx.amount, amountMinor)
                    val timeClose = hoursApart <= SIMILAR_TIME_HOURS
                    if (amountClose) similarAmount++
                    if (timeClose) similarTime++
                    if (amountClose && timeClose) similarBoth++
                }
                CategoryScore(
                    categoryId = category.id,
                    rootId = category.parentId ?: category.id,
                    score = score,
                    bills = txs.size,
                    similarAmount = similarAmount,
                    similarTime = similarTime,
                    similarAmountAndTime = similarBoth,
                    latest = txs.maxOf { it.transactionTime },
                )
            }
            .sortedWith(
                compareByDescending<CategoryScore> { it.score }
                    .thenByDescending { it.latest }
                    .thenBy { activeCategoryById[it.categoryId]?.sortOrder ?: Int.MAX_VALUE },
            )
    }

    /** 由得分决定预选的分类：证据足够时落到二级，否则停在一级；没有可用历史时返回 null。 */
    fun resolve(ranking: List<CategoryScore>): Result? {
        val byRoot = ranking.groupBy { it.rootId }
        val top = ranking.firstOrNull { byRoot.getValue(it.rootId).sumOf(CategoryScore::bills) >= MIN_BILLS_IN_ROOT }
            ?: return null
        val rootEntries = byRoot.getValue(top.rootId)
        val shareInRoot = share(top.score, rootEntries.sumOf { it.score })
        val settlesOnChild = top.categoryId != top.rootId &&
            top.similarAmount >= MIN_SIMILAR_BILLS &&
            shareInRoot >= MIN_SHARE_IN_ROOT

        val evidence = if (settlesOnChild) listOf(top) else rootEntries
        val overallShare = share(rootEntries.sumOf { it.score }, ranking.sumOf { it.score })
        return Result(
            rootId = top.rootId,
            categoryId = if (settlesOnChild) top.categoryId else top.rootId,
            reason = reasonOf(evidence),
            confidence = if (
                evidence.sumOf { it.similarAmount } >= MIN_SIMILAR_BILLS && overallShare >= MIN_SHARE_IN_ROOT
            ) {
                PredictionConfidence.MEDIUM
            } else {
                PredictionConfidence.LOW
            },
        )
    }

    /** 依据只说类别（相近金额 / 时段 / 近期习惯），由实际支持预选分类的账单得出。 */
    private fun reasonOf(evidence: List<CategoryScore>): PredictionReason = when {
        evidence.sumOf { it.similarAmountAndTime } >= MIN_SIMILAR_BILLS -> PredictionReason.TIME_AMOUNT_HISTORY
        evidence.sumOf { it.similarAmount } >= MIN_SIMILAR_BILLS -> PredictionReason.AMOUNT_HISTORY
        evidence.sumOf { it.similarTime } >= MIN_SIMILAR_BILLS -> PredictionReason.TIME_HISTORY
        else -> PredictionReason.RECENT_FREQUENT
    }

    private fun share(part: Double, total: Double): Double = if (total > 0.0) part / total else 0.0

    private fun amountWeight(historyMinor: Long, amountMinor: Long): Double {
        val similarity = exp(-abs(ln(historyMinor.toDouble() / amountMinor.toDouble())) / AMOUNT_LOG_SCALE)
        return if (historyMinor == amountMinor) similarity * EXACT_AMOUNT_BOOST else similarity
    }

    private fun timeWeight(hoursApart: Double): Double =
        TIME_FLOOR + (1.0 - TIME_FLOOR) * exp(-(hoursApart / TIME_SCALE_HOURS).pow(2))

    /** 晚于本次付款的账单（隔几天才确认时会有）按当天处理。 */
    private fun recencyWeight(ageMs: Long): Double =
        0.5.pow(ageMs.coerceAtLeast(0L).toDouble() / DAY_MS / RECENCY_HALF_LIFE_DAYS)

    private fun isSimilarAmount(historyMinor: Long, amountMinor: Long): Boolean =
        abs(historyMinor.toDouble() / amountMinor.toDouble() - 1.0) <= 0.25

    private fun circularHours(a: Double, b: Double): Double = abs(a - b).let { min(it, 24.0 - it) }

    private fun hourOfDay(epochMs: Long, zone: ZoneId): Double =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalTime().toNanoOfDay() / 1_000_000.0 / HOUR_MS

    private fun isWeekend(epochMs: Long, zone: ZoneId): Boolean =
        Instant.ofEpochMilli(epochMs).atZone(zone).dayOfWeek.let { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }

    /** 历史账单对应的可用分类：分类本身；已归档的二级分类取其一级分类；都不可用时为 null。 */
    private fun activeCategoryOf(
        categoryId: String?,
        activeCategoryById: Map<String, Category>,
        allCategoryById: Map<String, Category>,
    ): Category? {
        val category = allCategoryById[categoryId ?: return null] ?: return null
        val root = activeCategoryById[category.parentId ?: category.id]?.takeIf { it.parentId == null } ?: return null
        return activeCategoryById[category.id] ?: root
    }
}
