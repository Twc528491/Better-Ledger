package io.github.twc528491.betterledger.domain.prediction

import io.github.twc528491.betterledger.data.backup.BackupFile
import io.github.twc528491.betterledger.data.backup.toEntity
import io.github.twc528491.betterledger.data.repository.toDomain
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/**
 * 用一份真实的 JSON 备份回测正式的预测代码（[CategoryPredictor]），与 0.7.0 的算法和“只按使用频率排”比较。
 *
 * 备份是私人数据，不在仓库里：路径由环境变量 `LEDGER_BACKTEST_FILE`（或同名系统属性）给出，没有时跳过。
 * 只输出汇总百分比，不输出任何分类名、金额或备注。
 *
 * ```
 * LEDGER_BACKTEST_FILE=/path/to/ledger-backup.json ./gradlew testDebugUnitTest --tests '*PredictionBacktest' --rerun -i
 * ```
 *
 * 方法：每笔支出只用同一账本里比它先录入的账单来预测，不提供商户信息，账单的实际账户当作渠道映射到的账户；
 * 只评估付款后一小时内记下的账单（补记账单的时刻不准），且每个账本跳过最先录入的 60 笔。
 * 按录入顺序分成两半：权重在前一半上选定，合入条件以后一半为准。
 */
class PredictionBacktest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private class Case(val tx: Transaction, val history: List<Transaction>)

    private class Outcome(
        val candidates: List<String>,
        val rootId: String?,
        val resolvedId: String?,
        val confidence: PredictionConfidence = PredictionConfidence.NONE,
    )

    private class Metrics(val top1: Double, val top3: Double, val top5: Double, val root: Double) {
        override fun toString() = listOf(top1, top3, top5, root).joinToString(" / ") { String.format(Locale.ROOT, "%.1f%%", it) }
    }

    @Test
    fun `新算法的前三命中率与一级命中率不低于旧算法`() {
        val path = System.getenv(FILE_KEY) ?: System.getProperty(FILE_KEY)
        assumeTrue("未提供 $FILE_KEY，跳过回测", !path.isNullOrBlank())
        val file = File(path!!)
        assumeTrue("回测文件不存在，跳过", file.isFile)

        val data = Json { ignoreUnknownKeys = true }.decodeFromString(BackupFile.serializer(), file.readText()).data
        val ledgers = data.ledgers.map { it.toEntity().toDomain() }
        val categories = data.categories.map { it.toEntity().toDomain() }
        val accounts = data.accounts.map { it.toEntity().toDomain() }
        val categoryById = categories.associateBy { it.id }
        val cases = casesOf(data.transactions.map { it.toEntity().toDomain() })
        assumeTrue("可评估的账单太少", cases.size >= 40)

        fun rootOf(id: String?): String? = id?.let { categoryById[it] }?.let { it.parentId ?: it.id }

        fun production(case: Case, withAccount: Boolean): CategoryPrediction = CategoryPredictor.predict(
            event = eventOf(case.tx),
            input = PredictionInput(
                currentLedgerId = case.tx.ledgerId,
                ledgers = ledgers,
                categories = categories,
                merchants = emptyList(),
                recentTransactions = case.history,
                accounts = accounts,
                channelAccountMappings = if (withAccount) {
                    listOf(ChannelAccountMappingSnapshot(CHANNEL, case.tx.currency, case.tx.accountId))
                } else {
                    emptyList()
                },
            ),
            zone = zone,
        )

        fun new(case: Case, withAccount: Boolean = true) = production(case, withAccount).let {
            Outcome(it.candidateCategoryIds, it.primaryCategoryId, it.resolvedCategoryId, it.confidenceLevel)
        }

        /** 纯得分顺序：不含预选规则，用于检查预选项插队是否损失命中率。 */
        fun scoreOrder(case: Case): Outcome {
            val (active, all) = maps(categories, case.tx.ledgerId)
            val ranking = HistoryScorePredictor.rank(
                case.tx.transactionTime, case.tx.amount, case.history, active, all, case.tx.accountId, zone,
            )
            return Outcome(ranking.map { it.categoryId }, ranking.firstOrNull()?.rootId, ranking.firstOrNull()?.categoryId)
        }

        /** 不管把握高低都给出的猜测：看看没有预选的那些如果预选会对多少。 */
        fun guess(case: Case): HistoryScorePredictor.Result? {
            val (active, all) = maps(categories, case.tx.ledgerId)
            return HistoryScorePredictor.resolve(
                HistoryScorePredictor.rank(
                    case.tx.transactionTime, case.tx.amount, case.history, active, all, case.tx.accountId, zone,
                ),
            )
        }

        fun old(case: Case): Outcome {
            val (active, all) = maps(categories, case.tx.ledgerId)
            // 旧版只读最近 300 笔；候选为预测的一级分类加最常用的一级分类。
            val history = case.history.sortedByDescending { it.transactionTime }.take(300)
            val root = LegacyHistoryPredictor.resolve(
                case.tx.transactionTime, case.tx.amount, history, active, all, case.tx.accountId, zone,
                case.tx.transactionTime,
            )?.primaryCategoryId
            val byRoot = history.mapNotNull { rootOf(it.categoryId) }.groupingBy { it }.eachCount()
            val frequent = byRoot.entries.sortedByDescending { it.value }.map { it.key }.filter { it in active }
            return Outcome((listOfNotNull(root) + frequent).distinct(), root, root)
        }

        fun frequency(case: Case): Outcome {
            val ranked = case.history.mapNotNull { it.categoryId }.groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }.map { it.key }
            return Outcome(ranked, rootOf(ranked.firstOrNull()), ranked.firstOrNull())
        }

        fun measure(subset: List<Case>, predict: (Case) -> Outcome): Metrics {
            val outcomes = subset.map { it.tx.categoryId!! to predict(it) }
            fun rate(hit: (String, Outcome) -> Boolean) = outcomes.count { (actual, o) -> hit(actual, o) } * 100.0 / outcomes.size
            return Metrics(
                top1 = rate { actual, o -> o.candidates.firstOrNull() == actual },
                top3 = rate { actual, o -> actual in o.candidates.take(3) },
                top5 = rate { actual, o -> actual in o.candidates.take(5) },
                root = rate { actual, o -> o.rootId == rootOf(actual) },
            )
        }

        val later = cases.drop(cases.size / 2)
        fun percent(part: Int, total: Int) = part * 100.0 / total.coerceAtLeast(1)
        fun notChosen(subset: List<Case>) = percent(subset.count { new(it).resolvedId == null }, subset.size)
        /** 一级命中率只在新算法有预选的账单上比较，没预选的不算猜错。 */
        fun chosen(subset: List<Case>) = subset.filter { new(it).resolvedId != null }
        val report = buildString {
            appendLine("回测 ${cases.size} 笔（后半 ${later.size} 笔）；依次为：首个候选 / 前三 / 前五 / 一级")
            listOf("后半" to later, "全部" to cases).forEach { (name, subset) ->
                appendLine("[$name] 旧算法      ${measure(subset, ::old)}")
                appendLine("[$name] 新算法      ${measure(subset) { new(it) }}")
                appendLine("[$name] 新·仅得分   ${measure(subset, ::scoreOrder)}")
                appendLine("[$name] 新·无账户   ${measure(subset) { new(it, withAccount = false) }}")
                appendLine("[$name] 仅频率      ${measure(subset, ::frequency)}")
            }
            // 二级落定规则：落到二级时与停在一级时，得分最高的分类各自猜中多少。
            val (settled, stayed) = cases.partition { c -> new(c).let { it.resolvedId != null && it.resolvedId != it.rootId } }
            fun hit(list: List<Case>) = list.count { scoreOrder(it).resolvedId == it.tx.categoryId } * 100.0 / list.size.coerceAtLeast(1)
            appendLine(String.format(Locale.ROOT, "落到二级 %.0f%%，猜中 %.0f%%；未落定时最高分猜中 %.0f%%",
                settled.size * 100.0 / cases.size, hit(settled), hit(stayed)))
            appendLine("按把握分组：占比 / 猜测完全正确 / 猜测一级正确 / 前五命中（“低”没有预选，写的是如果预选会怎样）")
            listOf("后半" to later, "全部" to cases).forEach { (name, subset) ->
                subset.groupBy { new(it).confidence }.toSortedMap().forEach { (confidence, group) ->
                    val guesses = group.map { it.tx.categoryId!! to guess(it) }
                    appendLine(
                        String.format(
                            Locale.ROOT, "[%s] %-6s %.0f%% / %.0f%% / %.0f%% / %.0f%%", name, confidence,
                            percent(group.size, subset.size),
                            percent(guesses.count { (actual, g) -> g?.categoryId == actual }, group.size),
                            percent(guesses.count { (actual, g) -> g != null && g.rootId == rootOf(actual) }, group.size),
                            percent(group.count { it.tx.categoryId in new(it).candidates.take(5) }, group.size),
                        ),
                    )
                }
                appendLine(String.format(Locale.ROOT, "[%s] 不预选 %.1f%%；有预选时一级：旧 %.1f%%，新 %.1f%%", name,
                    notChosen(subset), measure(chosen(subset), ::old).root, measure(chosen(subset)) { new(it) }.root))
            }
        }
        println(report)

        listOf(later, cases).forEach { subset ->
            assertTrue("前三命中率下降", measure(subset) { new(it) }.top3 >= measure(subset, ::old).top3)
            val chosen = chosen(subset)
            assertTrue("一级命中率下降", measure(chosen) { new(it) }.root >= measure(chosen, ::old).root)
        }
        // 超过时要停下来和所有者商量，不要自己调上限或权重。
        assertTrue("不预选的比例过高", notChosen(later) <= MAX_NOT_CHOSEN)
    }

    private fun maps(categories: List<Category>, ledgerId: String): Pair<Map<String, Category>, Map<String, Category>> {
        val all = categories.filter { it.ledgerId == ledgerId && it.type == CategoryType.EXPENSE }
        return all.filter { !it.isArchived }.associateBy { it.id } to all.associateBy { it.id }
    }

    private fun casesOf(transactions: List<Transaction>): List<Case> =
        transactions
            .filter { it.type == TransactionType.EXPENSE && !it.isDeleted && it.categoryId != null }
            .groupBy { it.ledgerId }
            .values
            .flatMap { ledgerTxs ->
                val entered = ledgerTxs.sortedBy { it.createdAt }
                entered.mapIndexedNotNull { index, tx ->
                    val delay = abs(tx.createdAt - tx.transactionTime)
                    if (index < WARM_UP || delay > HOUR_MS) null else Case(tx, entered.subList(0, index))
                }
            }
            .sortedBy { it.tx.createdAt }

    private fun eventOf(tx: Transaction) = ParsedPaymentEvent(
        amount = tx.amount,
        type = tx.type,
        currency = tx.currency,
        channelKey = CHANNEL,
        occurredAt = tx.transactionTime,
        postTime = tx.transactionTime,
        dedupFingerprint = "backtest",
        sourceCategory = NotificationSourceCategory.WECHAT,
    )

    private companion object {
        const val FILE_KEY = "LEDGER_BACKTEST_FILE"
        const val CHANNEL = ParsedPaymentEvent.CHANNEL_WECHAT_PAY
        const val WARM_UP = 60
        const val MAX_NOT_CHOSEN = 45.0
        const val HOUR_MS = 3_600_000L
    }
}
