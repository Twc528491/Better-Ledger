package io.github.twc528491.betterledger.domain.prediction

import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.domain.model.Merchant
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * 商家 / 词典都没命中（微信付款常见：通知里没有商户名）时，仅用本机历史的兜底预测层。
 */
class HistoryFallbackPredictionTest {

    private val zone = ZoneOffset.UTC
    private val ledger = Ledger("ledger-cny", "个人账本", "CNY", 100L, 100L, false)
    private val usdLedger = Ledger("ledger-usd", "US Ledger", "USD", 100L, 100L, false)

    private val food = cat("c-food", "餐饮", 1)
    private val coffee = cat("c-food-coffee", "咖啡", 1, parent = "c-food")
    private val transit = cat("c-transit", "交通", 2)
    private val shopping = cat("c-shopping", "购物", 3)
    private val housing = cat("c-housing", "居住", 4)
    private val fun_ = cat("c-fun", "娱乐", 5)
    private val med = cat("c-med", "医疗", 6)
    private val gadget = cat("c-gadget", "数码", 7)
    private val oldArchived = cat("c-old", "旧分类", 8, archived = true)
    private val salary = cat("c-salary", "工资", 1, type = CategoryType.INCOME)
    private val usdFood = cat("u-food", "Food", 1, ledgerId = "ledger-usd")

    private val categories = listOf(food, coffee, transit, shopping, housing, fun_, med, gadget, oldArchived, salary, usdFood)

    private val wxAccount = Account("acc-wx", "微信零钱", AccountType.WECHAT, "CNY", 0L, 1L, 1L, 1L, false)
    private val aliAccount = Account("acc-ali", "支付宝", AccountType.ALIPAY, "CNY", 0L, 1L, 1L, 1L, false)
    private val accounts = listOf(wxAccount, aliAccount)
    private val mappings = listOf(
        ChannelAccountMappingSnapshot(ParsedPaymentEvent.CHANNEL_WECHAT_PAY, "CNY", "acc-wx", 1L),
    )

    private fun cat(
        id: String,
        name: String,
        order: Int,
        type: CategoryType = CategoryType.EXPENSE,
        parent: String? = null,
        archived: Boolean = false,
        ledgerId: String = "ledger-cny",
    ) = Category(id, ledgerId, name, type, parent, order, archived)

    private fun at(month: Int, day: Int, hour: Int): Long =
        LocalDateTime.of(2024, month, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    /** 评估时刻：2024-12-14 00:00 UTC；事件发生在 12-13 12:00（午）。 */
    private val now = at(12, 14, 0)
    private val noon = at(12, 13, 12)

    private fun tx(
        id: String,
        categoryId: String?,
        time: Long,
        amountYuan: Long = 25,
        accountId: String = "acc-wx",
        ledgerId: String = "ledger-cny",
        type: TransactionType = TransactionType.EXPENSE,
        merchantId: String? = null,
        deleted: Boolean = false,
    ) = Transaction(
        id = id, ledgerId = ledgerId, type = type, amount = amountYuan * 100L, currency = "CNY",
        accountId = accountId, targetAccountId = null, categoryId = categoryId, merchantId = merchantId,
        note = null, transactionTime = time, createdAt = time, updatedAt = time, isDeleted = deleted,
    )

    private fun event(
        amountYuan: Long = 25,
        type: TransactionType = TransactionType.EXPENSE,
        rawMerchant: String? = null,
        occurredAt: Long = noon,
    ) = ParsedPaymentEvent(
        amount = amountYuan * 100L,
        type = type,
        currency = "CNY",
        channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
        rawMerchant = rawMerchant,
        cleanedMerchant = rawMerchant,
        occurredAt = occurredAt,
        postTime = occurredAt,
        dedupFingerprint = "fp-$amountYuan-$occurredAt",
        sourceCategory = NotificationSourceCategory.WECHAT,
    )

    private fun predict(
        event: ParsedPaymentEvent,
        txs: List<Transaction>,
        merchants: List<Merchant> = emptyList(),
        links: List<MerchantCategoryLinkSnapshot> = emptyList(),
        ledgers: List<Ledger> = listOf(ledger, usdLedger),
    ) = CategoryPredictor.predict(
        event = event,
        input = PredictionInput(
            currentLedgerId = "ledger-cny",
            ledgers = ledgers,
            categories = categories,
            merchants = merchants,
            merchantCategoryLinks = links,
            recentTransactions = txs,
            accounts = accounts,
            channelAccountMappings = mappings,
        ),
        zone = zone,
        nowMs = now,
    )

    // ---------- 时段与金额档 ----------

    @Test
    fun `时段边界按本地时区划分为早 午 下午 晚 夜`() {
        fun bucket(hour: Int) = TimeBucket.of(at(12, 1, hour), zone)
        listOf(5, 9).forEach { assertEquals(TimeBucket.MORNING, bucket(it)) }
        listOf(10, 13).forEach { assertEquals(TimeBucket.NOON, bucket(it)) }
        listOf(14, 16).forEach { assertEquals(TimeBucket.AFTERNOON, bucket(it)) }
        listOf(17, 20).forEach { assertEquals(TimeBucket.EVENING, bucket(it)) }
        listOf(21, 23, 0, 4).forEach { assertEquals(TimeBucket.NIGHT, bucket(it)) }
    }

    @Test
    fun `时段随用户时区而变而不是固定 UTC`() {
        // 同一时刻 UTC 04:00 在东八区是 12:00（午），在 UTC 是夜
        val instant = at(12, 1, 4)
        assertEquals(TimeBucket.NIGHT, TimeBucket.of(instant, ZoneOffset.UTC))
        assertEquals(TimeBucket.NOON, TimeBucket.of(instant, ZoneOffset.ofHours(8)))
    }

    @Test
    fun `金额档边界为 10 30 100 500`() {
        assertEquals(AmountBand.UNDER_10, AmountBand.of(999L))
        assertEquals(AmountBand.FROM_10_TO_30, AmountBand.of(1_000L))
        assertEquals(AmountBand.FROM_10_TO_30, AmountBand.of(2_999L))
        assertEquals(AmountBand.FROM_30_TO_100, AmountBand.of(3_000L))
        assertEquals(AmountBand.FROM_30_TO_100, AmountBand.of(9_999L))
        assertEquals(AmountBand.FROM_100_TO_500, AmountBand.of(10_000L))
        assertEquals(AmountBand.FROM_100_TO_500, AmountBand.of(49_999L))
        assertEquals(AmountBand.OVER_500, AmountBand.of(50_000L))
    }

    // ---------- 各层兜底 ----------

    @Test
    fun `同时段同金额档历史足够集中时命中并给出中等置信度`() {
        val txs = listOf(
            tx("1", food.id, at(12, 10, 12)), tx("2", food.id, at(12, 11, 11)), tx("3", food.id, at(12, 12, 13)),
            tx("4", transit.id, at(12, 9, 12)),
        )
        val p = predict(event(), txs)
        assertEquals(food.id, p.resolvedCategoryId)
        assertEquals(PredictionReason.TIME_AMOUNT_HISTORY, p.reason)
        assertEquals(PredictionConfidence.MEDIUM, p.confidenceLevel)
        assertEquals(1, p.resolvedLevel)
    }

    @Test
    fun `时段加金额档只有 2 次支持时仍可命中但置信度为低`() {
        val txs = listOf(tx("1", transit.id, at(12, 10, 12)), tx("2", transit.id, at(12, 11, 12)))
        val p = predict(event(), txs)
        assertEquals(transit.id, p.resolvedCategoryId)
        assertEquals(PredictionReason.TIME_AMOUNT_HISTORY, p.reason)
        assertEquals(PredictionConfidence.LOW, p.confidenceLevel)
    }

    @Test
    fun `同时段但金额档不同时退到仅按时段`() {
        val txs = listOf(
            tx("1", shopping.id, at(12, 10, 12), amountYuan = 200),
            tx("2", shopping.id, at(12, 11, 12), amountYuan = 300),
        )
        val p = predict(event(amountYuan = 25), txs)
        assertEquals(shopping.id, p.resolvedCategoryId)
        assertEquals(PredictionReason.TIME_HISTORY, p.reason)
        assertEquals(PredictionConfidence.LOW, p.confidenceLevel)
    }

    @Test
    fun `同金额档但时段不同时退到仅按金额档`() {
        val txs = listOf(
            tx("1", gadget.id, at(12, 10, 23), amountYuan = 28),
            tx("2", gadget.id, at(12, 11, 22), amountYuan = 22),
        )
        val p = predict(event(amountYuan = 25), txs)
        assertEquals(gadget.id, p.resolvedCategoryId)
        assertEquals(PredictionReason.AMOUNT_HISTORY, p.reason)
        assertEquals(PredictionConfidence.LOW, p.confidenceLevel)
    }

    @Test
    fun `渠道映射到的账户的历史优先于全账户历史`() {
        val txs = listOf(
            tx("w1", food.id, at(12, 10, 12), accountId = "acc-wx"),
            tx("w2", food.id, at(12, 11, 12), accountId = "acc-wx"),
            tx("a1", transit.id, at(12, 9, 12), accountId = "acc-ali"),
            tx("a2", transit.id, at(12, 8, 12), accountId = "acc-ali"),
            tx("a3", transit.id, at(12, 7, 12), accountId = "acc-ali"),
            tx("a4", transit.id, at(12, 6, 12), accountId = "acc-ali"),
        )
        val p = predict(event(), txs)
        assertEquals("acc-wx", p.predictedAccountId)
        assertEquals(food.id, p.resolvedCategoryId)
    }

    @Test
    fun `渠道账户历史不足最少支持度时回落到全账户历史`() {
        val txs = listOf(
            tx("w1", food.id, at(12, 10, 12), accountId = "acc-wx"),
            tx("a1", transit.id, at(12, 9, 12), accountId = "acc-ali"),
            tx("a2", transit.id, at(12, 8, 12), accountId = "acc-ali"),
            tx("a3", transit.id, at(12, 7, 12), accountId = "acc-ali"),
        )
        val p = predict(event(), txs)
        assertEquals(transit.id, p.resolvedCategoryId)
    }

    // ---------- 最少支持度 ----------

    @Test
    fun `只有 1 次相同时段金额不满足最少 2 次支持`() {
        val p = predict(event(), listOf(tx("1", food.id, at(12, 10, 12))))
        assertNull(p.resolvedCategoryId)
        assertEquals(PredictionReason.UNRESOLVED, p.reason)
        assertEquals(PredictionConfidence.NONE, p.confidenceLevel)
    }

    @Test
    fun `最高类别占比低于 40 百分比时不采纳`() {
        // 8 笔同时段同金额档、跨越 30 天窗口之外（排除最近高频兜底）：最多的类别 3/8 = 37.5% < 40%
        val old = { d: Int -> at(10, d, 12) }
        val txs = listOf(
            tx("1", food.id, old(1)), tx("2", food.id, old(2)),
            tx("3", transit.id, old(3)), tx("4", transit.id, old(4)), tx("5", transit.id, old(5)),
            tx("6", shopping.id, old(6)), tx("7", shopping.id, old(7)), tx("8", housing.id, old(8)),
        )
        val p = predict(event(), txs)
        assertNull(p.resolvedCategoryId)
        assertEquals(PredictionReason.UNRESOLVED, p.reason)
    }

    @Test
    fun `占比恰好 40 百分比时采纳`() {
        // 5 笔里最多 2 笔 = 40%
        val old = { d: Int -> at(10, d, 12) }
        val txs = listOf(
            tx("1", food.id, old(1)), tx("2", food.id, old(2)),
            tx("3", transit.id, old(3)), tx("4", shopping.id, old(4)), tx("5", housing.id, old(5)),
        )
        val p = predict(event(), txs)
        assertEquals(food.id, p.resolvedCategoryId)
    }

    @Test
    fun `次数并列时取最近使用的类别`() {
        val txs = listOf(
            tx("1", food.id, at(12, 1, 12)), tx("2", food.id, at(12, 2, 12)),
            tx("3", transit.id, at(12, 10, 12)), tx("4", transit.id, at(12, 11, 12)),
        )
        assertEquals(transit.id, predict(event(), txs).resolvedCategoryId)
    }

    // ---------- 最近 30 天高频兜底 ----------

    @Test
    fun `时段与金额档都对不上时最近 30 天用了 3 次以上的类别作为低置信度兜底`() {
        val txs = listOf(
            tx("1", food.id, at(12, 10, 7), amountYuan = 5),
            tx("2", food.id, at(12, 11, 19), amountYuan = 200),
            tx("3", food.id, at(12, 12, 22), amountYuan = 800),
        )
        val p = predict(event(amountYuan = 25), txs)
        assertEquals(food.id, p.resolvedCategoryId)
        assertEquals(PredictionReason.RECENT_FREQUENT, p.reason)
        assertEquals(PredictionConfidence.LOW, p.confidenceLevel)
    }

    @Test
    fun `最近高频兜底最少需要 3 次且只看最近 30 天`() {
        val two = listOf(
            tx("1", food.id, at(12, 10, 7), amountYuan = 5),
            tx("2", food.id, at(12, 11, 19), amountYuan = 200),
        )
        assertEquals(PredictionReason.UNRESOLVED, predict(event(), two).reason)

        val oneOutsideWindow = two + tx("3", food.id, at(10, 1, 22), amountYuan = 800)
        assertEquals(PredictionReason.UNRESOLVED, predict(event(), oneOutsideWindow).reason)
    }

    // ---------- 排除规则 ----------

    @Test
    fun `已归档的一级分类绝不会被返回`() {
        val txs = listOf(
            tx("1", oldArchived.id, at(12, 10, 12)), tx("2", oldArchived.id, at(12, 11, 12)),
            tx("3", oldArchived.id, at(12, 12, 12)),
        )
        val p = predict(event(), txs)
        assertNull(p.resolvedCategoryId)
        assertFalse(oldArchived.id in p.frequentCategoryIds)
    }

    @Test
    fun `已删除交易、其他账本和其他类型的交易不参与兜底`() {
        val txs = listOf(
            tx("1", food.id, at(12, 10, 12), deleted = true),
            tx("2", food.id, at(12, 11, 12), deleted = true),
            tx("3", usdFood.id, at(12, 10, 12), ledgerId = "ledger-usd"),
            tx("4", usdFood.id, at(12, 11, 12), ledgerId = "ledger-usd"),
            tx("5", salary.id, at(12, 10, 12), type = TransactionType.INCOME),
            tx("6", salary.id, at(12, 11, 12), type = TransactionType.INCOME),
        )
        val p = predict(event(), txs)
        assertNull(p.resolvedCategoryId)
        assertEquals("ledger-cny", p.targetLedgerId)
    }

    @Test
    fun `收入事件只使用收入类历史并返回收入分类`() {
        val txs = listOf(
            tx("1", salary.id, at(12, 10, 12), type = TransactionType.INCOME),
            tx("2", salary.id, at(12, 11, 12), type = TransactionType.INCOME),
            tx("3", food.id, at(12, 10, 12)), tx("4", food.id, at(12, 11, 12)),
        )
        val p = predict(event(type = TransactionType.INCOME), txs)
        assertEquals(salary.id, p.resolvedCategoryId)
    }

    @Test
    fun `历史里记在二级分类下的交易按其一级分类统计并停留在一级分类`() {
        val txs = listOf(
            tx("1", coffee.id, at(12, 10, 12)), tx("2", coffee.id, at(12, 11, 12)),
        )
        val p = predict(event(), txs)
        assertEquals(food.id, p.resolvedCategoryId)
        assertEquals(1, p.resolvedLevel)
        assertEquals(listOf(coffee.id), p.secondaryQuickPicks)
    }

    // ---------- 既有路径优先 ----------

    @Test
    fun `已有商家命中时仍走商家历史而不是时间兜底`() {
        val merchant = Merchant("m-1", "ledger-cny", "星巴克", 1L, false)
        val txs = listOf(
            tx("1", coffee.id, at(12, 1, 8), merchantId = "m-1"),
            tx("2", coffee.id, at(12, 2, 8), merchantId = "m-1"),
            tx("3", transit.id, at(12, 10, 12)), tx("4", transit.id, at(12, 11, 12)),
            tx("5", transit.id, at(12, 12, 12)),
        )
        val p = predict(event(rawMerchant = "星巴克"), txs, merchants = listOf(merchant))
        assertEquals(food.id, p.primaryCategoryId)
        assertTrue(p.reason.name.startsWith("MERCHANT_"))
    }

    @Test
    fun `关键词词典命中时仍走词典而不是时间兜底`() {
        val txs = listOf(
            tx("1", shopping.id, at(12, 10, 12)), tx("2", shopping.id, at(12, 11, 12)),
            tx("3", shopping.id, at(12, 12, 12)),
        )
        val p = predict(event(rawMerchant = "滴滴出行"), txs)
        assertEquals(PredictionReason.KEYWORD_DICTIONARY_PRIMARY, p.reason)
        assertEquals(transit.id, p.resolvedCategoryId)
    }

    // ---------- 常用分类快选 ----------

    @Test
    fun `常用分类按最近使用频次排列且预测命中的排最前，最多 6 个`() {
        val txs = listOf(
            tx("1", transit.id, at(12, 1, 8)), tx("2", transit.id, at(12, 2, 8)), tx("3", transit.id, at(12, 3, 8)),
            tx("4", shopping.id, at(12, 4, 8)), tx("5", shopping.id, at(12, 5, 8)),
            tx("6", food.id, at(12, 10, 12)), tx("7", food.id, at(12, 11, 12)),
        )
        val p = predict(event(), txs)
        assertEquals(food.id, p.resolvedCategoryId)
        assertEquals(food.id, p.frequentCategoryIds.first())
        assertEquals(listOf(food.id, transit.id, shopping.id), p.frequentCategoryIds.take(3))
        assertTrue(p.frequentCategoryIds.size <= 6)
        assertEquals(p.frequentCategoryIds.size, p.frequentCategoryIds.toSet().size)
    }

    @Test
    fun `没有任何历史时常用分类按分类排序补齐且不含已归档与其他类型`() {
        val p = predict(event(), emptyList())
        assertEquals(listOf(food.id, transit.id, shopping.id, housing.id, fun_.id, med.id), p.frequentCategoryIds)
        assertFalse(oldArchived.id in p.frequentCategoryIds)
        assertFalse(salary.id in p.frequentCategoryIds)
        assertFalse(coffee.id in p.frequentCategoryIds)
    }

    @Test
    fun `转账没有分类也没有常用分类`() {
        val p = predict(event(type = TransactionType.TRANSFER), emptyList())
        assertTrue(p.frequentCategoryIds.isEmpty())
        assertEquals(PredictionReason.TRANSFER_NO_CATEGORY, p.reason)
    }
}
