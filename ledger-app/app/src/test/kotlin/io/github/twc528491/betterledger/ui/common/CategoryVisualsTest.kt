package io.github.twc528491.betterledger.ui.common

import androidx.compose.ui.graphics.vector.addPathNodes
import io.github.twc528491.betterledger.data.repository.DefaultSeed
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.CategoryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryVisualsTest {

    @Test
    fun seededCategoriesUseDistinctMeaningfulIconKeys() {
        assertEquals(32, DefaultSeed.EXPENSE_CATEGORIES.size)
        assertEquals(17, DefaultSeed.INCOME_CATEGORIES.size)
        val expenseKeys = DefaultSeed.EXPENSE_CATEGORIES.map {
            CategoryVisuals.iconKeyFor(it, CategoryType.EXPENSE)
        }
        val incomeKeys = DefaultSeed.INCOME_CATEGORIES.map {
            CategoryVisuals.iconKeyFor(it, CategoryType.INCOME)
        }
        val allKeys = expenseKeys + incomeKeys

        assertEquals(allKeys.size, allKeys.distinct().size)
    }

    @Test
    fun customNamesHaveStableTypeSpecificFallbacks() {
        assertEquals("lunch", CategoryVisuals.iconKeyFor("午餐", CategoryType.EXPENSE))
        assertEquals("coffee", CategoryVisuals.iconKeyFor("咖啡豆", CategoryType.EXPENSE))
        assertEquals("subscription", CategoryVisuals.iconKeyFor("视频会员订阅", CategoryType.EXPENSE))
        assertEquals("delivery", CategoryVisuals.iconKeyFor("邮寄包裹", CategoryType.EXPENSE))
        assertEquals("other", CategoryVisuals.iconKeyFor("手作收藏", CategoryType.EXPENSE))
        assertEquals("other", CategoryVisuals.iconKeyFor("手作收藏", CategoryType.EXPENSE))
        assertEquals("other_income", CategoryVisuals.iconKeyFor("手作收藏", CategoryType.INCOME))
    }

    private val nameTests = mapOf(
        "书" to "book",
        "酒" to "drinks",
        "茶" to "milktea",
        "肉" to "fresh",
        "菜" to "fresh",
        "烟" to "tobacco",
        "车" to "car",
        "车票" to "train",
        "手机" to "phone",
        "电子产品" to "devices",
        "牛奶" to "fresh",
        "充值" to "phone",
        "摩托车" to "bike",
        "油钱" to "fuel",
        "生日礼物" to "gift",
        "礼物" to "gift",
        "生日" to "cake",
        "生日蛋糕" to "cake",
        "生日红包" to "present",
        "生日聚餐" to "restaurant",
        "牛肉面" to "noodles",
        "牛肉" to "fresh",
        "热狗" to "burger",
        "狗" to "pets",
        "聚餐" to "restaurant",
        "火锅" to "hotpot",
        "麻辣烫" to "hotpot",
        "外卖" to "takeout",
        "酒店" to "hotel",
        "停车" to "parking",
        "洗车" to "car",
        "汽车" to "car",
        "打车" to "taxi",
        "单车" to "bike",
        "电动车" to "bike",
        "车险" to "insurance",
        "车贷" to "loan",
        "火车票" to "train",
        "车厘子" to "fruit",
        "茶饮" to "milktea",
        "酒吧" to "drinks",
        "烟酒" to "tobacco",
        "买菜" to "fresh",
        "菜鸟驿站" to "delivery",
        "烟花" to "party",
        "粮油" to "fresh",
        "酱油" to "fresh",
        "加油" to "fuel",
        "油费" to "fuel",
        "手机费" to "phone",
        "手机壳" to "devices",
        "手机充值" to "phone",
        "游戏充值" to "game",
        "充电" to "charging",
        "充电宝" to "devices",
        "书籍" to "book",
        "教材" to "book",
        "看书" to "book",
        "牙膏" to "daily",
        "牙科" to "dental",
        "电子烟" to "tobacco",
        "电子书" to "book",
        "买车" to "car",
        "买手机" to "phone",
        "奶油" to "cake",
        "酸奶" to "fresh",
        "香水" to "cosmetics",
        "网购" to "shopping",
        "日用品" to "daily",
        "食堂" to "food",
    )

    @Test
    fun commonChineseNamesPickTheirOwnIcons() {
        nameTests.forEach { (name, key) -> assertEquals(name, key, CategoryVisuals.iconKeyFor(name, CategoryType.EXPENSE)) }
        listOf("KTV", "ktv", "k歌").forEach { assertEquals("karaoke", CategoryVisuals.iconKeyFor(it, CategoryType.EXPENSE)) }
        assertEquals("toll", CategoryVisuals.iconKeyFor("etc 充值", CategoryType.EXPENSE))
    }

    /** 已写入用户数据的 key：图标可以重画，但必须一直找得到。 */
    private val publishedKeys = """
        food restaurant noodles burger coffee snack dessert drinks fresh transit train taxi car fuel parking travel hotel luggage
        home electric water internet daily laundry housekeeping repair delivery shopping bag clothing jewelry phone devices tobacco
        movie game music subscription outdoor party education book fitness medical medicine spa haircut childcare pets insurance gift
        donation salary bonus work business office invest savings reimburse tax refund present other_income other
        rent dividend interest subsidy scholarship royalty commission secondhand
    """.trim().split(Regex("\\s+"))

    @Test
    fun everyIconHasAValidPathAndPublishedKeysStay() {
        assertEquals(65 + 8, publishedKeys.size)
        publishedKeys.forEach { assertNotNull(it, CategoryIconLibrary.find(it)) }
        val all = CategoryIconLibrary.all
        assertEquals(105, all.size)
        assertEquals(all.size, all.map { it.key }.toSet().size)
        assertEquals(all.size, all.map { it.path to it.dots }.toSet().size)
        all.forEach { assertTrue(it.key, addPathNodes(it.path).size > 1) }
        // 名称表里的每个 key 都有图标。
        nameTests.values.forEach { assertNotNull(it, CategoryIconLibrary.find(it)) }
        assertEquals(AccountType.entries.size, AccountType.entries.map(AccountVisuals::iconFor).toSet().size)
    }

    /** 读取英文资源中的预置分类名（单元测试工作目录为 app 模块）。 */
    private fun englishSeedNames(): Map<String, String> {
        val xml = java.io.File("src/main/res/values-en/strings_core.xml").readText()
        return Regex("""<string name="seed_cat_([a-z_]+)">([^<]*)</string>""").findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2].replace("&amp;", "&").replace("\\'", "'") }
    }

    @Test
    fun englishSeededCategoriesMapToSameIconsAsChinese() {
        val english = englishSeedNames()
        (DefaultSeed.EXPENSE_CATEGORIES.map { it to CategoryType.EXPENSE } +
            DefaultSeed.INCOME_CATEGORIES.map { it to CategoryType.INCOME }).forEach { (key, type) ->
            // 资源名 seed_cat_<iconKey> 与中文种子的图标 key 一致
            val iconKey = CategoryVisuals.iconKeyFor(key, type)
            val englishName = english[iconKey] ?: error("缺少英文种子名：seed_cat_$iconKey")
            assertEquals(englishName, iconKey, CategoryVisuals.iconKeyFor(englishName, type))
            assertEquals(englishName, key, DefaultSeed.KEY_BY_ENGLISH_NAME[englishName])
            assertEquals(englishName, iconKey, CategoryVisuals.iconKeyFor(englishName.uppercase(), type))
        }
    }

    @Test
    fun englishKeywordsPickMeaningfulIcons() {
        val e = CategoryType.EXPENSE
        assertEquals("food", CategoryVisuals.iconKeyFor("Dining out", e))
        assertEquals("lunch", CategoryVisuals.iconKeyFor("lunch", e))
        assertEquals("fresh", CategoryVisuals.iconKeyFor("Weekly groceries", e))
        assertEquals("taxi", CategoryVisuals.iconKeyFor("Taxi", e))
        assertEquals("fuel", CategoryVisuals.iconKeyFor("Fuel", e))
        assertEquals("transit", CategoryVisuals.iconKeyFor("Public transit", e))
        assertEquals("shopping", CategoryVisuals.iconKeyFor("Online shopping", e))
        assertEquals("rent", CategoryVisuals.iconKeyFor("Rent", e))
        assertEquals("movie", CategoryVisuals.iconKeyFor("Entertainment", e))
        assertEquals("medical", CategoryVisuals.iconKeyFor("Health care", e))
        assertEquals("education", CategoryVisuals.iconKeyFor("Tuition", e))
        assertEquals("travel", CategoryVisuals.iconKeyFor("Summer trip", e))
        assertEquals("coffee", CategoryVisuals.iconKeyFor("COFFEE BEANS", e))
        assertEquals("gift", CategoryVisuals.iconKeyFor("Birthday gift", e))
        // 短词干只匹配整词："Credit card" 不是汽车
        assertEquals("other", CategoryVisuals.iconKeyFor("Credit card", e))
        assertEquals("car", CategoryVisuals.iconKeyFor("Car wash", e))
        val i = CategoryType.INCOME
        assertEquals("salary", CategoryVisuals.iconKeyFor("Monthly salary", i))
        assertEquals("bonus", CategoryVisuals.iconKeyFor("Year-end bonus", i))
        assertEquals("checkup", CategoryVisuals.iconKeyFor("Annual check-up", e))
        assertEquals("secondhand", CategoryVisuals.iconKeyFor("Second-hand", i))
        assertEquals("invest", CategoryVisuals.iconKeyFor("Investment returns", i))
        assertEquals("refund", CategoryVisuals.iconKeyFor("Order refund", i))
        assertEquals("other_income", CategoryVisuals.iconKeyFor("Misc", i))
    }
}
