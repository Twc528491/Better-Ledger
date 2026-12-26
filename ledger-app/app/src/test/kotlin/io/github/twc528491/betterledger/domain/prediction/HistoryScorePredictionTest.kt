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

/** 商家与词典都没命中（微信付款常见：通知里没有商户名）时，仅用本机历史打分的预测。 */
class HistoryScorePredictionTest {

    private val zone = ZoneOffset.UTC
    private val ledger = Ledger("ledger-cny", "个人账本", "CNY", 100L, 100L, false)
    private val usdLedger = Ledger("ledger-usd", "US Ledger", "USD", 100L, 100L, false)

    private val food = cat("food", "餐饮", 1)
    private val lunch = cat("lunch", "午餐", 1, parent = "food")
    private val dinner = cat("dinner", "晚餐", 2, parent = "food")
    private val oldLunch = cat("old-lunch", "旧午餐", 3, parent = "food", archived = true)
    private val transit = cat("transit", "交通", 2)
    private val metro = cat("metro", "地铁", 1, parent = "transit")
    private val shopping = cat("shopping", "购物", 3)
    private val housing = cat("housing", "居住", 4)
    private val leisure = cat("leisure", "娱乐", 5)
    private val medical = cat("medical", "医疗", 6)
    private val retired = cat("retired", "旧分类", 0, archived = true)
    private val retiredChild = cat("retired-child", "旧二级", 1, parent = "retired")
    private val salary = cat("salary", "工资", 1, type = CategoryType.INCOME)
    private val usdFood = cat("usd-food", "Food", 1, ledgerId = "ledger-usd")

    private val categories = listOf(
        food, lunch, dinner, oldLunch, transit, metro, shopping, housing, leisure, medical, retired, retiredChild,
        salary, usdFood,
    )

    private val wechat = Account("acc-wx", "微信零钱", AccountType.WECHAT, "CNY", 0L, 1L, 1L, 1L, false)
    private val alipay = Account("acc-ali", "支付宝", AccountType.ALIPAY, "CNY", 0L, 1L, 1L, 1L, false)
    private val toWechat = ChannelAccountMappingSnapshot(ParsedPaymentEvent.CHANNEL_WECHAT_PAY, "CNY", "acc-wx", 1L)

    private fun cat(
        id: String,
        name: String,
        order: Int,
        type: CategoryType = CategoryType.EXPENSE,
        parent: String? = null,
        archived: Boolean = false,
        ledgerId: String = "ledger-cny",
    ) = Category(id, ledgerId, name, type, parent, order, archived)

    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2024, month, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    /** 2024-12-13（周五）12:00。 */
    private val noon = at(12, 13, 12)

    private var nextId = 0

    private fun tx(
        category: Category,
        time: Long,
        cents: Long = 2_500,
        accountId: String = "acc-wx",
        ledgerId: String = "ledger-cny",
        type: TransactionType = TransactionType.EXPENSE,
        merchantId: String? = null,
        deleted: Boolean = false,
    ) = Transaction(
        id = "t${nextId++}", ledgerId = ledgerId, type = type, amount = cents, currency = "CNY",
        accountId = accountId, targetAccountId = null, categoryId = category.id, merchantId = merchantId,
        note = null, transactionTime = time, createdAt = time, updatedAt = time, isDeleted = deleted,
    )

    private fun predict(
        txs: List<Transaction>,
        cents: Long = 2_500,
        occurredAt: Long = noon,
        type: TransactionType = TransactionType.EXPENSE,
        rawMerchant: String? = null,
        merchants: List<Merchant> = emptyList(),
        mappings: List<ChannelAccountMappingSnapshot> = emptyList(),
        lastUsedAccountId: String? = null,
    ) = CategoryPredictor.predict(
        event = ParsedPaymentEvent(
            amount = cents,
            type = type,
            currency = "CNY",
            channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
            rawMerchant = rawMerchant,
            cleanedMerchant = rawMerchant,
            occurredAt = occurredAt,
            postTime = occurredAt,
            dedupFingerprint = "fp",
            sourceCategory = NotificationSourceCategory.WECHAT,
        ),
        input = PredictionInput(
            currentLedgerId = "ledger-cny",
            ledgers = listOf(ledger, usdLedger),
            categories = categories,
            merchants = merchants,
            recentTransactions = txs,
            accounts = listOf(wechat, alipay),
            channelAccountMappings = mappings,
            lastUsedAccountId = lastUsedAccountId,
        ),
        zone = zone,
    )

    // ---------- 二级落定 ----------

    @Test
    fun `没有商户名也能直接给出二级分类`() {
        val p = predict(
            listOf(
                tx(lunch, at(12, 12, 12), 2_400), tx(lunch, at(12, 11, 12), 2_600),
                tx(dinner, at(12, 12, 19), 4_800), tx(metro, at(12, 12, 9), 400),
            ),
        )
        assertEquals(food.id, p.primaryCategoryId)
        assertEquals(lunch.id, p.resolvedCategoryId)
        assertEquals(2, p.resolvedLevel)
        assertEquals(PredictionReason.TIME_AMOUNT_HISTORY, p.reason)
        assertEquals(PredictionConfidence.MEDIUM, p.confidenceLevel)
        assertEquals(lunch.id, p.candidateCategoryIds.first())
    }

    @Test
    fun `金额相近的账单只有一笔时没有把握，不预选，候选只按得分排`() {
        val p = predict(listOf(tx(lunch, at(12, 12, 12), 2_400), tx(lunch, at(12, 11, 12), 9_000)))
        assertNull(p.primaryCategoryId)
        assertNull(p.resolvedCategoryId)
        assertEquals(0, p.resolvedLevel)
        assertEquals(PredictionReason.UNRESOLVED, p.reason)
        assertEquals(PredictionConfidence.LOW, p.confidenceLevel)
        assertEquals(listOf(lunch.id, food.id), p.candidateCategoryIds.take(2))
    }

    @Test
    fun `在一级内得分占比不足六成时停在一级`() {
        // 午餐与晚餐各两笔、条件相同：各占一半
        val p = predict(
            listOf(
                tx(lunch, at(12, 12, 12)), tx(lunch, at(12, 11, 12)),
                tx(dinner, at(12, 12, 12)), tx(dinner, at(12, 11, 12)),
            ),
        )
        assertEquals(food.id, p.resolvedCategoryId)
        assertEquals(setOf(lunch.id, dinner.id), p.candidateCategoryIds.drop(1).take(2).toSet())
    }

    @Test
    fun `金额相近以上下四分之一为界`() {
        fun level(vararg cents: Long) =
            predict(cents.map { tx(lunch, at(12, 12, 12), it) }, cents = 10_000).resolvedLevel
        assertEquals(2, level(7_500, 12_500))
        // 相近的只剩一笔：没有把握，不预选
        assertEquals(0, level(7_499, 12_500))
        assertEquals(0, level(7_500, 12_501))
    }

    // ---------- 各项权重 ----------

    @Test
    fun `金额完全相同的账单明显占优`() {
        val p = predict(
            listOf(
                tx(metro, at(12, 11, 12), 2_500), tx(metro, at(12, 12, 12), 2_500),
                tx(lunch, at(12, 10, 12), 2_450), tx(lunch, at(12, 11, 12), 2_450), tx(lunch, at(12, 12, 12), 2_450),
            ),
        )
        assertEquals(metro.id, p.resolvedCategoryId)
    }

    @Test
    fun `时刻按一天首尾相接的最短距离比较`() {
        // 00:30 的付款更像 23:30 的账单，而不是 06:30 的
        val p = predict(
            listOf(
                tx(dinner, at(12, 11, 23, 30)), tx(dinner, at(12, 10, 23, 30)),
                tx(metro, at(12, 11, 6, 30)), tx(metro, at(12, 10, 6, 30)),
            ),
            occurredAt = at(12, 13, 0, 30),
        )
        assertEquals(dinner.id, p.resolvedCategoryId)
    }

    @Test
    fun `时刻与周末按用户时区判断`() {
        // 周五 20:00 UTC 在东八区已是周六 04:00
        val txs = listOf(
            tx(lunch, at(12, 5, 20)), tx(lunch, at(12, 4, 20)), // 两地都是工作日
            tx(metro, at(12, 7, 20)), tx(metro, at(12, 6, 20)), // 东八区都是周末
        )
        val byId = categories.associateBy { it.id }
        fun top(offset: Int) = HistoryScorePredictor.rank(
            at(12, 13, 20), 2_500, txs, byId.filterValues { !it.isArchived }, byId, null, ZoneOffset.ofHours(offset),
        ).first().categoryId
        assertEquals(lunch.id, top(0))
        assertEquals(metro.id, top(8))
    }

    @Test
    fun `较新的账单权重更高，每 30 天减半`() {
        val p = predict(
            listOf(
                tx(shopping, at(9, 13, 12)), tx(shopping, at(9, 12, 12)), tx(shopping, at(9, 11, 12)),
                tx(metro, at(12, 12, 12)), tx(metro, at(12, 11, 12)),
            ),
        )
        assertEquals(metro.id, p.resolvedCategoryId)
    }

    @Test
    fun `工作日与周末一致的账单加权`() {
        // 周五付款：两笔周四、周三的午餐 对 两笔更近的周日、周六
        val p = predict(
            listOf(
                tx(lunch, at(12, 5, 12)), tx(lunch, at(12, 4, 12)),
                tx(shopping, at(12, 8, 12)), tx(shopping, at(12, 7, 12)),
            ),
        )
        // 两边接近，不足以预选；加权体现在候选的顺序上
        assertNull(p.resolvedCategoryId)
        assertEquals(lunch.id, p.candidateCategoryIds.first())
    }

    @Test
    fun `只有渠道明确映射到的账户才参与加权`() {
        val txs = listOf(
            tx(lunch, at(12, 11, 12), accountId = "acc-wx"), tx(lunch, at(12, 10, 12), accountId = "acc-wx"),
            tx(shopping, at(12, 12, 12), accountId = "acc-ali"), tx(shopping, at(12, 11, 12), accountId = "acc-ali"),
        )
        assertEquals(lunch.id, predict(txs, mappings = listOf(toWechat)).resolvedCategoryId)

        // 没有映射：上次使用的账户仍用来预填账户，但不影响分类
        val unmapped = predict(txs, lastUsedAccountId = "acc-wx")
        assertEquals("acc-wx", unmapped.predictedAccountId)
        assertNull(unmapped.resolvedCategoryId)
        assertEquals(shopping.id, unmapped.candidateCategoryIds.first())
    }

    @Test
    fun `只看最近 180 天`() {
        val old = listOf(tx(lunch, at(6, 1, 12)), tx(lunch, at(6, 2, 12)))
        assertNull(predict(old).resolvedCategoryId)
        assertEquals(lunch.id, predict(listOf(tx(lunch, at(6, 20, 12)), tx(lunch, at(6, 21, 12)))).resolvedCategoryId)
    }

    // ---------- 依据 ----------

    @Test
    fun `依据只反映实际支持预选分类的账单`() {
        // 只有时段或近期习惯支持时把握为“低”，不会预选，因此直接看打分的结果
        val byId = categories.associateBy { it.id }
        fun reason(vararg txs: Transaction) = HistoryScorePredictor.resolve(
            HistoryScorePredictor.rank(
                noon, 2_500, txs.toList(), byId.filterValues { !it.isArchived }, byId, null, zone,
            ),
        )!!.reason
        assertEquals(
            PredictionReason.AMOUNT_HISTORY,
            reason(tx(lunch, at(12, 12, 20)), tx(lunch, at(12, 11, 20))),
        )
        assertEquals(
            PredictionReason.TIME_HISTORY,
            reason(tx(lunch, at(12, 12, 12), 90_000), tx(lunch, at(12, 11, 12), 90_000)),
        )
        assertEquals(
            PredictionReason.RECENT_FREQUENT,
            reason(tx(lunch, at(12, 12, 20), 90_000), tx(lunch, at(12, 11, 20), 90_000)),
        )
    }

    // ---------- 证据不足与排除 ----------

    @Test
    fun `一级分类下只有一笔历史时不预选，但留作候选`() {
        val p = predict(listOf(tx(metro, at(12, 12, 12))))
        assertNull(p.resolvedCategoryId)
        assertEquals(0, p.resolvedLevel)
        assertEquals(PredictionReason.UNRESOLVED, p.reason)
        assertEquals(PredictionConfidence.NONE, p.confidenceLevel)
        assertEquals(metro.id, p.candidateCategoryIds.first())
    }

    @Test
    fun `已归档的分类绝不出现`() {
        val p = predict(
            listOf(
                tx(retired, at(12, 12, 12)), tx(retired, at(12, 11, 12)),
                tx(retiredChild, at(12, 12, 12)), tx(retiredChild, at(12, 11, 12)),
                // 归档的二级分类折算到仍在用的一级分类
                tx(oldLunch, at(12, 12, 12)), tx(oldLunch, at(12, 11, 12)),
            ),
        )
        assertEquals(food.id, p.resolvedCategoryId)
        assertEquals(1, p.resolvedLevel)
        listOf(retired, retiredChild, oldLunch).forEach { assertFalse(it.id in p.candidateCategoryIds) }
    }

    @Test
    fun `已删除、其他账本和其他类型的账单不参与`() {
        val p = predict(
            listOf(
                tx(lunch, at(12, 12, 12), deleted = true), tx(lunch, at(12, 11, 12), deleted = true),
                tx(usdFood, at(12, 12, 12), ledgerId = "ledger-usd"), tx(usdFood, at(12, 11, 12), ledgerId = "ledger-usd"),
                tx(salary, at(12, 12, 12), type = TransactionType.INCOME),
                tx(salary, at(12, 11, 12), type = TransactionType.INCOME),
            ),
        )
        assertNull(p.resolvedCategoryId)
        assertEquals("ledger-cny", p.targetLedgerId)
    }

    @Test
    fun `收入只用收入历史`() {
        val p = predict(
            listOf(
                tx(salary, at(12, 12, 12), type = TransactionType.INCOME),
                tx(salary, at(12, 11, 12), type = TransactionType.INCOME),
                tx(lunch, at(12, 12, 12)), tx(lunch, at(12, 11, 12)),
            ),
            type = TransactionType.INCOME,
        )
        assertEquals(salary.id, p.resolvedCategoryId)
        assertEquals(listOf(salary.id), p.candidateCategoryIds)
    }

    // ---------- 候选 ----------

    @Test
    fun `候选最多五个、不重复、可混合一级与二级`() {
        val p = predict(
            listOf(
                tx(lunch, at(12, 12, 12)), tx(lunch, at(12, 11, 12)), tx(dinner, at(12, 12, 13)),
                tx(metro, at(12, 12, 12), 2_000), tx(shopping, at(12, 12, 12), 1_800),
                tx(housing, at(12, 12, 12), 1_500), tx(leisure, at(12, 12, 12), 1_200),
            ),
        )
        assertEquals(CategoryPredictor.MAX_CANDIDATES, p.candidateCategoryIds.size)
        assertEquals(p.candidateCategoryIds.size, p.candidateCategoryIds.toSet().size)
        assertEquals(p.resolvedCategoryId, p.candidateCategoryIds.first())
        assertTrue(dinner.id in p.candidateCategoryIds)
        assertTrue(metro.id in p.candidateCategoryIds)
    }

    @Test
    fun `没有任何历史时候选为排在前面的一级分类`() {
        val p = predict(emptyList())
        assertNull(p.resolvedCategoryId)
        assertEquals(listOf(food.id, transit.id, shopping.id, housing.id, leisure.id), p.candidateCategoryIds)
    }

    @Test
    fun `转账没有分类也没有候选`() {
        val p = predict(emptyList(), type = TransactionType.TRANSFER)
        assertTrue(p.candidateCategoryIds.isEmpty())
        assertEquals(PredictionReason.TRANSFER_NO_CATEGORY, p.reason)
    }

    // ---------- 既有路径优先 ----------

    @Test
    fun `已有商家命中时仍走商家历史`() {
        val merchant = Merchant("m-1", "ledger-cny", "某小店", 1L, false)
        val p = predict(
            listOf(
                tx(dinner, at(12, 1, 8), merchantId = "m-1"), tx(dinner, at(12, 2, 8), merchantId = "m-1"),
                tx(metro, at(12, 10, 12)), tx(metro, at(12, 11, 12)), tx(metro, at(12, 12, 12)),
            ),
            rawMerchant = "某小店",
            merchants = listOf(merchant),
        )
        assertEquals(dinner.id, p.resolvedCategoryId)
        assertEquals(PredictionReason.MERCHANT_HISTORY_SECONDARY_CONFIRMED, p.reason)
    }

    @Test
    fun `词典命中时不走历史打分，但候选按历史排列`() {
        val p = predict(
            listOf(
                tx(shopping, at(12, 10, 12)), tx(shopping, at(12, 11, 12)), tx(shopping, at(12, 12, 12)),
                tx(dinner, at(12, 12, 12)),
            ),
            rawMerchant = "麦当劳",
        )
        assertEquals(PredictionReason.KEYWORD_DICTIONARY_PRIMARY, p.reason)
        assertEquals(food.id, p.resolvedCategoryId)
        assertEquals(listOf(food.id, dinner.id, lunch.id, shopping.id), p.candidateCategoryIds.take(4))
    }
}
