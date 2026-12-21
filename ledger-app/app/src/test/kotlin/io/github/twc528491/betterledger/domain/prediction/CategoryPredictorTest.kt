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
import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryPredictorTest {

    private val ledgerCny = Ledger("ledger-cny", "个人账本", "CNY", 100L, 100L, false)
    private val ledgerUsdArchived = Ledger("ledger-usd-old", "旧美元账本", "USD", 100L, 100L, true)
    private val ledgerUsd = Ledger("ledger-usd", "US Ledger", "USD", 200L, 200L, false)

    // CNY 账本分类树
    private val catFood = Category("c-food", "ledger-cny", "餐饮", CategoryType.EXPENSE, null, 1, false)
    private val catFoodCoffee = Category("c-food-coffee", "ledger-cny", "咖啡", CategoryType.EXPENSE, "c-food", 1, false)
    private val catFoodMeal = Category("c-food-meal", "ledger-cny", "正餐", CategoryType.EXPENSE, "c-food", 2, false)
    private val catFoodSnack = Category("c-food-snack", "ledger-cny", "零食", CategoryType.EXPENSE, "c-food", 3, false)
    private val catFoodArchived = Category("c-food-old", "ledger-cny", "旧茶饮", CategoryType.EXPENSE, "c-food", 4, true)
    private val catTransit = Category("c-transit", "ledger-cny", "交通", CategoryType.EXPENSE, null, 2, false)
    private val catShopping = Category("c-shopping", "ledger-cny", "购物", CategoryType.EXPENSE, null, 3, false)
    private val catHousing = Category("c-housing", "ledger-cny", "居住", CategoryType.EXPENSE, null, 4, false)
    private val catEntertainment = Category("c-ent", "ledger-cny", "娱乐", CategoryType.EXPENSE, null, 5, false)
    private val catMedical = Category("c-med", "ledger-cny", "医疗", CategoryType.EXPENSE, null, 6, false)
    private val catDevices = Category("c-dev", "ledger-cny", "数码", CategoryType.EXPENSE, null, 7, false)
    private val catPhone = Category("c-phone", "ledger-cny", "通讯", CategoryType.EXPENSE, null, 8, false)
    private val catSalary = Category("c-salary", "ledger-cny", "工资", CategoryType.INCOME, null, 1, false)
    private val catRefund = Category("c-refund", "ledger-cny", "退款", CategoryType.INCOME, null, 2, false)

    // USD 账本分类树（英文）
    private val usdFood = Category("u-food", "ledger-usd", "Food", CategoryType.EXPENSE, null, 1, false)
    private val usdTransport = Category("u-transit", "ledger-usd", "Transport", CategoryType.EXPENSE, null, 2, false)
    private val usdSalary = Category("u-salary", "ledger-usd", "Salary", CategoryType.INCOME, null, 1, false)

    // 账户
    private val accWechat = Account("acc-wx", "微信零钱", AccountType.WECHAT, "CNY", 0L, 1L, 1L, 1L, false)
    private val accAlipay = Account("acc-ali", "支付宝", AccountType.ALIPAY, "CNY", 0L, 1L, 1L, 1L, false)
    private val accCmb = Account("acc-cmb", "招行储蓄卡1234", AccountType.BANK, "CNY", 0L, 1L, 1L, 1L, false)
    private val accCredit = Account("acc-cc", "招行信用卡5678", AccountType.CREDIT_CARD, "CNY", 0L, 1L, 1L, 1L, false)
    private val accArchived = Account("acc-old", "已归档旧卡", AccountType.BANK, "CNY", 0L, 1L, 1L, 1L, true)
    private val accUsd = Account("acc-usd", "Chase Checking", AccountType.BANK, "USD", 0L, 1L, 1L, 1L, false)

    private val baseCategories = listOf(
        catFood, catFoodCoffee, catFoodMeal, catFoodSnack, catFoodArchived,
        catTransit, catShopping, catHousing, catEntertainment, catMedical, catDevices, catPhone,
        catSalary, catRefund,
        usdFood, usdTransport, usdSalary,
    )

    private val baseAccounts = listOf(accWechat, accAlipay, accCmb, accCredit, accArchived, accUsd)

    private fun event(
        type: TransactionType = TransactionType.EXPENSE,
        amount: Long = 3250L,
        currency: String = "CNY",
        channelKey: String = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
        targetChannelKey: String? = null,
        cardLast4: String? = null,
        rawMerchant: String? = "美团-星巴克（静安寺店）",
        isRefund: Boolean = false,
        categoryHint: String? = null,
    ): ParsedPaymentEvent {
        val cleaned = rawMerchant?.let { MerchantNameNormalizer.clean(it) }
        val patternKey = cleaned?.let { MerchantNameNormalizer.patternKey(it) }
        return ParsedPaymentEvent(
            amount = amount,
            type = type,
            currency = currency,
            channelKey = channelKey,
            targetChannelKey = targetChannelKey,
            cardLast4 = cardLast4,
            rawMerchant = rawMerchant,
            cleanedMerchant = cleaned,
            patternKey = patternKey,
            isRefund = isRefund,
            occurredAt = 1_734_000_000_000L,
            notificationKey = "0|com.tencent.mm|1|wx|1000",
            postTime = 1_734_000_000_000L,
            dedupFingerprint = ParsedPaymentEvent.computeDedupFingerprint(
                sourceCategory = NotificationSourceCategory.WECHAT,
                channelKey = channelKey,
                type = type,
                amount = amount,
                currency = currency,
                patternKey = patternKey,
                cardLast4 = cardLast4,
                isRefund = isRefund,
            ),
            sourceCategory = NotificationSourceCategory.WECHAT,
            categoryHint = categoryHint,
        )
    }

    private fun tx(
        id: String,
        categoryId: String,
        merchantId: String? = "m-starbucks",
        ledgerId: String = "ledger-cny",
        type: TransactionType = TransactionType.EXPENSE,
        time: Long,
        isDeleted: Boolean = false,
    ) = Transaction(
        id = id,
        ledgerId = ledgerId,
        type = type,
        amount = 3000L,
        currency = if (ledgerId == "ledger-usd") "USD" else "CNY",
        accountId = if (ledgerId == "ledger-usd") "acc-usd" else "acc-wx",
        targetAccountId = null,
        categoryId = categoryId,
        merchantId = merchantId,
        note = null,
        transactionTime = time,
        createdAt = time,
        updatedAt = time,
        isDeleted = isDeleted,
    )

    // ---------- 1. 二级分类高置信度：>= 2 次且 >= 70% ----------

    @Test
    fun `二级分类满足出现大于等于2次且占比大于等于百分之70时落定到二级分类`() {
        val merchant = Merchant("m-starbucks", "ledger-cny", "星巴克", 1L, false)
        // 3 次咖啡 + 1 次零食（最新一次是零食，因此不走连续2次规则，验证 3/4 = 75% >= 70% 规则）
        val txs = listOf(
            tx("t4", catFoodSnack.id, time = 400L),
            tx("t3", catFoodCoffee.id, time = 300L),
            tx("t2", catFoodCoffee.id, time = 200L),
            tx("t1", catFoodCoffee.id, time = 100L),
        )
        val input = PredictionInput(
            currentLedgerId = ledgerCny.id,
            ledgers = listOf(ledgerCny),
            categories = baseCategories,
            merchants = listOf(merchant),
            merchantAliases = listOf(MerchantAliasSnapshot(ledgerCny.id, "星巴克", merchant.id, hitCount = 4, lastUsedAt = 400L)),
            merchantCategoryLinks = listOf(MerchantCategoryLinkSnapshot(merchant.id, catFood.id)),
            recentTransactions = txs,
            accounts = baseAccounts,
            channelAccountMappings = listOf(ChannelAccountMappingSnapshot("wechat_pay", "CNY", accWechat.id, 100L)),
        )

        val result = CategoryPredictor.predict(event(), input)

        assertEquals(ledgerCny.id, result.targetLedgerId)
        assertEquals(catFood.id, result.primaryCategoryId)
        assertEquals(catFoodCoffee.id, result.resolvedCategoryId)
        assertEquals(2, result.resolvedLevel)
        assertEquals(merchant.id, result.predictedMerchantId)
        assertEquals(accWechat.id, result.predictedAccountId)
        assertEquals(PredictionConfidence.HIGH, result.confidenceLevel)
        assertEquals(PredictionReason.MERCHANT_HISTORY_SECONDARY_CONFIRMED, result.reason)
        // 二级快选按频次排序且不含已归档子分类
        assertEquals(listOf(catFoodCoffee.id, catFoodSnack.id, catFoodMeal.id), result.secondaryQuickPicks)
    }

    @Test
    fun `精确边界百分之70（7比3）落定二级，低于百分之70（2比1即66点7）停留在主分类并返回频次排序快选`() {
        val merchant = Merchant("m-starbucks", "ledger-cny", "星巴克", 1L, false)

        // 7 次咖啡 + 3 次正餐（最新是正餐，避免触发连续 2 次） -> 7/10 == 70% 精确边界 -> 落定二级
        val txs70 = listOf(
            tx("t10", catFoodMeal.id, time = 1000L),
            tx("t9", catFoodCoffee.id, time = 900L),
            tx("t8", catFoodCoffee.id, time = 800L),
            tx("t7", catFoodMeal.id, time = 700L),
            tx("t6", catFoodCoffee.id, time = 600L),
            tx("t5", catFoodCoffee.id, time = 500L),
            tx("t4", catFoodMeal.id, time = 400L),
            tx("t3", catFoodCoffee.id, time = 300L),
            tx("t2", catFoodCoffee.id, time = 200L),
            tx("t1", catFoodCoffee.id, time = 100L),
        )
        val res70 = CategoryPredictor.predict(
            event(),
            PredictionInput(
                currentLedgerId = ledgerCny.id,
                ledgers = listOf(ledgerCny),
                categories = baseCategories,
                merchants = listOf(merchant),
                merchantCategoryLinks = listOf(MerchantCategoryLinkSnapshot(merchant.id, catFood.id)),
                recentTransactions = txs70,
                accounts = baseAccounts,
            ),
        )
        assertEquals(2, res70.resolvedLevel)
        assertEquals(catFoodCoffee.id, res70.resolvedCategoryId)

        // 2 次咖啡 + 1 次零食（最新是零食） -> 2/3 = 66.7% < 70% -> 停留在一级分类
        val txs66 = listOf(
            tx("t3", catFoodSnack.id, time = 300L),
            tx("t2", catFoodCoffee.id, time = 200L),
            tx("t1", catFoodCoffee.id, time = 100L),
        )
        val res66 = CategoryPredictor.predict(
            event(),
            PredictionInput(
                currentLedgerId = ledgerCny.id,
                ledgers = listOf(ledgerCny),
                categories = baseCategories,
                merchants = listOf(merchant),
                merchantCategoryLinks = listOf(MerchantCategoryLinkSnapshot(merchant.id, catFood.id)),
                recentTransactions = txs66,
                accounts = baseAccounts,
            ),
        )
        assertEquals(catFood.id, res66.primaryCategoryId)
        assertEquals(catFood.id, res66.resolvedCategoryId)
        assertEquals(1, res66.resolvedLevel)
        assertEquals(PredictionReason.MERCHANT_HISTORY_PRIMARY_ONLY, res66.reason)
        assertEquals(listOf(catFoodCoffee.id, catFoodSnack.id, catFoodMeal.id), res66.secondaryQuickPicks)
    }

    // ---------- 2. 二级分类高置信度：最近连续 2 次规则 ----------

    @Test
    fun `总体占比不足百分之70但最近连续2次均为同一二级分类时落定该二级分类`() {
        val merchant = Merchant("m-starbucks", "ledger-cny", "星巴克", 1L, false)
        // 2 次最近咖啡 + 3 次较早正餐 -> 占比仅 40%，但最近连续 2 次均为咖啡 -> 落定咖啡
        val txs = listOf(
            tx("t5", catFoodCoffee.id, time = 500L),
            tx("t4", catFoodCoffee.id, time = 400L),
            tx("t3", catFoodMeal.id, time = 300L),
            tx("t2", catFoodMeal.id, time = 200L),
            tx("t1", catFoodMeal.id, time = 100L),
        )
        val result = CategoryPredictor.predict(
            event(),
            PredictionInput(
                currentLedgerId = ledgerCny.id,
                ledgers = listOf(ledgerCny),
                categories = baseCategories,
                merchants = listOf(merchant),
                merchantCategoryLinks = listOf(MerchantCategoryLinkSnapshot(merchant.id, catFood.id)),
                recentTransactions = txs,
                accounts = baseAccounts,
            ),
        )

        assertEquals(catFood.id, result.primaryCategoryId)
        assertEquals(catFoodCoffee.id, result.resolvedCategoryId)
        assertEquals(2, result.resolvedLevel)
        assertEquals(PredictionReason.MERCHANT_HISTORY_SECONDARY_CONFIRMED, result.reason)
    }

    @Test
    fun `中间夹杂一级分类交易或仅有1次子类交易或已删除交易不触发二级落定`() {
        val merchant = Merchant("m-starbucks", "ledger-cny", "星巴克", 1L, false)

        // 仅 1 次未删除交易（另 2 次已软删除 isDeleted=true）-> 停留在一级分类
        val txsSingle = listOf(
            tx("t3", catFoodCoffee.id, time = 300L, isDeleted = false),
            tx("t2", catFoodCoffee.id, time = 200L, isDeleted = true),
            tx("t1", catFoodCoffee.id, time = 100L, isDeleted = true),
        )
        val resSingle = CategoryPredictor.predict(
            event(),
            PredictionInput(
                currentLedgerId = ledgerCny.id,
                ledgers = listOf(ledgerCny),
                categories = baseCategories,
                merchants = listOf(merchant),
                merchantCategoryLinks = listOf(MerchantCategoryLinkSnapshot(merchant.id, catFood.id)),
                recentTransactions = txsSingle,
                accounts = baseAccounts,
            ),
        )
        assertEquals(1, resSingle.resolvedLevel)
        assertEquals(catFood.id, resSingle.resolvedCategoryId)
        assertEquals(listOf(catFoodCoffee.id, catFoodMeal.id, catFoodSnack.id), resSingle.secondaryQuickPicks)

        // 2 次正餐 + 1 次主类 + 1 次咖啡 + 1 次零食：最近两笔不连续且无 >=70%
        val txsMixed = listOf(
            tx("t5", catFoodCoffee.id, time = 500L),
            tx("t4", catFood.id, time = 400L),
            tx("t3", catFoodCoffee.id, time = 300L),
            tx("t2", catFoodMeal.id, time = 200L),
            tx("t1", catFoodSnack.id, time = 100L),
        )
        val resMixed = CategoryPredictor.predict(
            event(),
            PredictionInput(
                currentLedgerId = ledgerCny.id,
                ledgers = listOf(ledgerCny),
                categories = baseCategories,
                merchants = listOf(merchant),
                merchantCategoryLinks = listOf(MerchantCategoryLinkSnapshot(merchant.id, catFood.id)),
                recentTransactions = txsMixed,
                accounts = baseAccounts,
            ),
        )
        assertEquals(1, resMixed.resolvedLevel)
        assertEquals(catFood.id, resMixed.resolvedCategoryId)
    }

    // ---------- 3. 一级优先词典回退（中英双语） ----------

    @Test
    fun `未命中已有商家时回退中英双语关键词词典匹配一级分类并停留在一级`() {
        val input = PredictionInput(
            currentLedgerId = ledgerCny.id,
            ledgers = listOf(ledgerCny),
            categories = baseCategories,
            merchants = emptyList(),
            accounts = baseAccounts,
        )

        val cases = listOf(
            event(rawMerchant = "麦当劳(徐家汇店)") to catFood.id,
            event(rawMerchant = "滴滴出行") to catTransit.id,
            event(rawMerchant = "全家便利店") to catShopping.id,
            event(rawMerchant = "Apple Store") to catDevices.id,
            event(rawMerchant = "中国移动") to catPhone.id,
            event(rawMerchant = "上海仁济医院") to catMedical.id,
            event(rawMerchant = "万达影城") to catEntertainment.id,
            event(rawMerchant = "自如房租") to catHousing.id,
            event(type = TransactionType.INCOME, rawMerchant = null, categoryHint = "salary") to catSalary.id,
        )

        cases.forEach { (ev, expectedPrimaryId) ->
            val res = CategoryPredictor.predict(ev, input)
            assertEquals("Merchant=${ev.rawMerchant} hint=${ev.categoryHint}", expectedPrimaryId, res.primaryCategoryId)
            assertEquals(expectedPrimaryId, res.resolvedCategoryId)
            assertEquals(1, res.resolvedLevel)
            assertEquals(PredictionConfidence.MEDIUM, res.confidenceLevel)
            assertEquals(PredictionReason.KEYWORD_DICTIONARY_PRIMARY, res.reason)
            assertNull(res.predictedMerchantId)
        }
    }

    private fun dictionary(rawMerchant: String, categories: List<Category> = baseCategories) = CategoryPredictor.predict(
        event(rawMerchant = rawMerchant),
        PredictionInput(
            currentLedgerId = ledgerCny.id,
            ledgers = listOf(ledgerCny),
            categories = categories,
            merchants = emptyList(),
            accounts = baseAccounts,
        ),
    )

    private fun child(id: String, name: String, parent: Category) =
        Category(id, "ledger-cny", name, CategoryType.EXPENSE, parent.id, 9, false)

    @Test
    fun `词典先落到名称对应的二级分类`() {
        val coffee = dictionary("瑞幸咖啡(徐家汇店)")
        assertEquals(catFood.id, coffee.primaryCategoryId)
        assertEquals(catFoodCoffee.id, coffee.resolvedCategoryId)
        assertEquals(2, coffee.resolvedLevel)
        assertEquals(PredictionReason.KEYWORD_DICTIONARY_SECONDARY, coffee.reason)
        assertEquals(PredictionConfidence.MEDIUM, coffee.confidenceLevel)
        assertEquals(catFoodCoffee.id, coffee.candidateCategoryIds.first())

        // 用户自己的叫法：以目标名开头即可
        val renamed = baseCategories - catFoodCoffee + child("c-drink", "咖啡奶茶", catFood)
        assertEquals("c-drink", dictionary("瑞幸咖啡", renamed).resolvedCategoryId)

        // 已归档的二级分类不参与，退回一级
        val archived = baseCategories - catFoodCoffee + catFoodCoffee.copy(isArchived = true)
        val fallback = dictionary("瑞幸咖啡", archived)
        assertEquals(catFood.id, fallback.resolvedCategoryId)
        assertEquals(PredictionReason.KEYWORD_DICTIONARY_PRIMARY, fallback.reason)
    }

    @Test
    fun `关键词本身就是二级分类名时直接使用`() {
        val parking = child("c-parking", "停车", catTransit)
        assertEquals(parking.id, dictionary("某某停车场", baseCategories + parking).resolvedCategoryId)
        assertEquals(catTransit.id, dictionary("某某停车场").resolvedCategoryId)
    }

    @Test
    fun `同名时一级分类优先，且不被笼统包含的二级分类抢走`() {
        val travel = Category("c-travel", "ledger-cny", "旅行", CategoryType.EXPENSE, null, 0, false)
        val categories = baseCategories + travel +
            child("c-travel-food", "餐饮", travel) + child("c-travel-transit", "交通", travel) +
            child("c-online", "网上购物", catShopping)
        assertEquals(catFood.id, dictionary("麦当劳", categories).resolvedCategoryId)
        assertEquals(catTransit.id, dictionary("滴滴出行", categories).resolvedCategoryId)
        assertEquals(catShopping.id, dictionary("沃尔玛", categories).resolvedCategoryId)
        // 两个一级下有同名二级：取符合规则目标的一级
        val both = categories + child("c-travel-parking", "停车", travel) + child("c-parking", "停车", catTransit)
        assertEquals("c-parking", dictionary("机场停车", both).resolvedCategoryId)
    }

    @Test
    fun `退款事件未命中商家时回退至目标账本退款收入一级分类`() {
        val refundEvent = event(
            type = TransactionType.INCOME,
            rawMerchant = "未知新商家",
            isRefund = true,
            categoryHint = "refund",
        )
        val input = PredictionInput(
            currentLedgerId = ledgerCny.id,
            ledgers = listOf(ledgerCny),
            categories = baseCategories,
            merchants = emptyList(),
            accounts = baseAccounts,
        )

        val res = CategoryPredictor.predict(refundEvent, input)
        assertEquals(catRefund.id, res.primaryCategoryId)
        assertEquals(catRefund.id, res.resolvedCategoryId)
        assertEquals(1, res.resolvedLevel)
        assertEquals(PredictionReason.REFUND_CATEGORY_FALLBACK, res.reason)
    }

    // ---------- 4. 跨账本币种切换 ----------

    @Test
    fun `外币事件自动切换至第一个未归档同币种账本并使用对应英文分类与同币种账户`() {
        val usdEvent = event(
            currency = "USD",
            rawMerchant = "Uber Trip",
            channelKey = "bank_card_9999",
        )
        val input = PredictionInput(
            currentLedgerId = ledgerCny.id,
            ledgers = listOf(ledgerCny, ledgerUsdArchived, ledgerUsd),
            categories = baseCategories,
            merchants = emptyList(),
            accounts = baseAccounts,
            lastUsedAccountId = accWechat.id, // CNY 账户，不可用于 USD 账本
        )

        val res = CategoryPredictor.predict(usdEvent, input)

        assertEquals(ledgerUsd.id, res.targetLedgerId)
        assertEquals(usdTransport.id, res.primaryCategoryId)
        assertEquals(usdTransport.id, res.resolvedCategoryId)
        assertEquals(1, res.resolvedLevel)
        assertEquals(accUsd.id, res.predictedAccountId)
    }

    // ---------- 5. 全局账户映射、归档失效回退与转账双账户推断 ----------

    @Test
    fun `渠道映射指向已归档或错币种账户时自动回退至 lastUsedAccountId 或首个同币种可用账户`() {
        val ev = event(channelKey = "bank_card_1234", rawMerchant = "星巴克")

        // 映射指向已归档账户 -> 回退至合法的 lastUsedAccountId
        val resFallbackLastUsed = CategoryPredictor.predict(
            ev,
            PredictionInput(
                currentLedgerId = ledgerCny.id,
                ledgers = listOf(ledgerCny),
                categories = baseCategories,
                merchants = emptyList(),
                accounts = baseAccounts,
                channelAccountMappings = listOf(ChannelAccountMappingSnapshot("bank_card_1234", "CNY", accArchived.id, 100L)),
                lastUsedAccountId = accAlipay.id,
            ),
        )
        assertEquals(accAlipay.id, resFallbackLastUsed.predictedAccountId)

        // 映射指向错币种账户（USD）且 lastUsedAccountId 也已归档 -> 回退至首个可用 CNY 账户
        val resFallbackFirst = CategoryPredictor.predict(
            ev,
            PredictionInput(
                currentLedgerId = ledgerCny.id,
                ledgers = listOf(ledgerCny),
                categories = baseCategories,
                merchants = emptyList(),
                accounts = baseAccounts,
                channelAccountMappings = listOf(ChannelAccountMappingSnapshot("bank_card_1234", "CNY", accUsd.id, 100L)),
                lastUsedAccountId = accArchived.id,
            ),
        )
        assertEquals(accWechat.id, resFallbackFirst.predictedAccountId)
    }

    @Test
    fun `转账场景不预测分类并同时推断不同的转出与转入账户`() {
        // 1. 微信零钱提现到尾号1234储蓄卡（显式映射 + 启发式）
        val withdrawEvent = event(
            type = TransactionType.TRANSFER,
            channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
            targetChannelKey = "bank_card_1234",
            cardLast4 = "1234",
            rawMerchant = null,
        )
        val input = PredictionInput(
            currentLedgerId = ledgerCny.id,
            ledgers = listOf(ledgerCny),
            categories = baseCategories,
            merchants = emptyList(),
            accounts = baseAccounts,
            channelAccountMappings = listOf(
                ChannelAccountMappingSnapshot("wechat_pay", "CNY", accWechat.id, 100L),
                ChannelAccountMappingSnapshot("bank_card_1234", "CNY", accCmb.id, 100L),
                ChannelAccountMappingSnapshot("bank_card_5678", "CNY", accCredit.id, 100L),
            ),
            lastUsedAccountId = accCmb.id,
        )

        val resWithdraw = CategoryPredictor.predict(withdrawEvent, input)
        assertNull(resWithdraw.primaryCategoryId)
        assertNull(resWithdraw.resolvedCategoryId)
        assertEquals(0, resWithdraw.resolvedLevel)
        assertTrue(resWithdraw.secondaryQuickPicks.isEmpty())
        assertEquals(accWechat.id, resWithdraw.predictedAccountId)
        assertEquals(accCmb.id, resWithdraw.predictedTargetAccountId)
        assertEquals(PredictionConfidence.HIGH, resWithdraw.confidenceLevel)
        assertEquals(PredictionReason.TRANSFER_NO_CATEGORY, resWithdraw.reason)

        // 2. 信用卡收到还款短信（仅目标卡5678命中映射，源账户回退至 lastUsedAccountId 招行储蓄卡且不与目标冲突）
        val repayEvent = event(
            type = TransactionType.TRANSFER,
            channelKey = "bank_cmb",
            targetChannelKey = "bank_card_5678",
            cardLast4 = "5678",
            rawMerchant = null,
        )
        val resRepay = CategoryPredictor.predict(repayEvent, input)
        assertEquals(accCmb.id, resRepay.predictedAccountId)
        assertEquals(accCredit.id, resRepay.predictedTargetAccountId)
        assertEquals(PredictionReason.TRANSFER_NO_CATEGORY, resRepay.reason)
    }

    @Test
    fun `兼容含空格与连字符的 merchant_alias patternKey（与阶段3_1规范化口径对齐）`() {
        val luckin = Merchant("m-luckin", "ledger-cny", "瑞幸咖啡", 1L, false)
        val sevenEleven = Merchant("m-711", "ledger-cny", "7-11便利店", 2L, false)

        val input = PredictionInput(
            currentLedgerId = ledgerCny.id,
            ledgers = listOf(ledgerCny),
            categories = baseCategories,
            merchants = listOf(luckin, sevenEleven),
            // 模拟阶段 3.1 PendingPaymentRepository.normalizePatternKey 保留单空格与连字符的存储形态
            merchantAliases = listOf(
                MerchantAliasSnapshot(ledgerCny.id, "luckin coffee", luckin.id, hitCount = 3, lastUsedAt = 300L),
                MerchantAliasSnapshot(ledgerCny.id, "7-eleven", sevenEleven.id, hitCount = 2, lastUsedAt = 200L),
            ),
            merchantCategoryLinks = listOf(
                MerchantCategoryLinkSnapshot(luckin.id, catFood.id),
                MerchantCategoryLinkSnapshot(sevenEleven.id, catShopping.id),
            ),
            recentTransactions = listOf(
                tx("t-l1", catFoodCoffee.id, merchantId = luckin.id, time = 100L),
                tx("t-l2", catFoodCoffee.id, merchantId = luckin.id, time = 200L),
            ),
            accounts = baseAccounts,
        )

        val resLuckin = CategoryPredictor.predict(event(rawMerchant = "Luckin Coffee (Jing'an Store)"), input)
        assertEquals(luckin.id, resLuckin.predictedMerchantId)
        assertEquals(catFood.id, resLuckin.primaryCategoryId)
        assertEquals(catFoodCoffee.id, resLuckin.resolvedCategoryId)
        assertEquals(2, resLuckin.resolvedLevel)
        assertEquals(PredictionReason.MERCHANT_HISTORY_SECONDARY_CONFIRMED, resLuckin.reason)

        val res711 = CategoryPredictor.predict(event(rawMerchant = "7-Eleven NO.082"), input)
        assertEquals(sevenEleven.id, res711.predictedMerchantId)
        assertEquals(catShopping.id, res711.primaryCategoryId)
        assertEquals(catShopping.id, res711.resolvedCategoryId)
        assertEquals(1, res711.resolvedLevel)
        assertEquals(PredictionReason.MERCHANT_LINK_PRIMARY_ONLY, res711.reason)
    }

    @Test
    fun `已归档商家不参与匹配且同账本商家链接优先于跨账本数据`() {
        val archivedMerchant = Merchant("m-old", "ledger-cny", "星巴克", 1L, isArchived = true)
        val input = PredictionInput(
            currentLedgerId = ledgerCny.id,
            ledgers = listOf(ledgerCny),
            categories = baseCategories,
            merchants = listOf(archivedMerchant),
            merchantAliases = listOf(MerchantAliasSnapshot(ledgerCny.id, "星巴克", archivedMerchant.id, 10, 500L)),
            merchantCategoryLinks = listOf(MerchantCategoryLinkSnapshot(archivedMerchant.id, catShopping.id)),
            accounts = baseAccounts,
        )

        val res = CategoryPredictor.predict(event(rawMerchant = "星巴克"), input)
        assertNull(res.predictedMerchantId)
        assertEquals(catFood.id, res.primaryCategoryId)
        // 商家已归档，由词典给出；词典能落到“咖啡”二级分类
        assertEquals(catFoodCoffee.id, res.resolvedCategoryId)
        assertEquals(PredictionReason.KEYWORD_DICTIONARY_SECONDARY, res.reason)
    }

    @Test
    fun `商家路径的候选以预选项开头，随后是该商家用过的二级分类`() {
        val merchant = Merchant("m-starbucks", "ledger-cny", "星巴克", 1L, false)
        val res = CategoryPredictor.predict(
            event(),
            PredictionInput(
                currentLedgerId = ledgerCny.id,
                ledgers = listOf(ledgerCny),
                categories = baseCategories,
                merchants = listOf(merchant),
                recentTransactions = listOf(
                    tx("t3", catFoodSnack.id, time = 300L),
                    tx("t2", catFoodCoffee.id, time = 200L),
                    tx("t1", catFoodCoffee.id, time = 100L),
                ),
                accounts = baseAccounts,
            ),
        )
        assertEquals(catFood.id, res.resolvedCategoryId)
        assertEquals(
            listOf(catFood.id, catFoodCoffee.id, catFoodSnack.id, catFoodMeal.id, catTransit.id),
            res.candidateCategoryIds,
        )
        assertEquals(CategoryPredictor.MAX_CANDIDATES, res.candidateCategoryIds.size)
    }
}
