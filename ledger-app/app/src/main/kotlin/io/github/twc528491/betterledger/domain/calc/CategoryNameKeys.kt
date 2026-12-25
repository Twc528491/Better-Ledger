package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.CategoryType

/**
 * 分类名称 → 图标 key（纯字符串映射）。图标显示与自建分类取色共用；用户手动换的图标不经过这里。
 */
object CategoryNameKeys {

    private val iconKeyByName = mapOf(
        "餐饮" to "food",
        "交通" to "transit",
        "购物" to "shopping",
        "居住" to "home",
        "娱乐" to "movie",
        "医疗" to "medical",
        "其他" to "other",
        "工资" to "salary",
        "其他收入" to "other_income",
        "日用" to "daily",
        "服饰" to "clothing",
        "通讯" to "phone",
        "教育" to "education",
        "运动" to "fitness",
        "旅行" to "travel",
        "宠物" to "pets",
        "人情" to "gift",
        "汽车" to "car",
        "数码" to "devices",
        "育儿" to "childcare",
        "办公" to "office",
        "水电" to "electric",
        "美容" to "spa",
        "保险" to "insurance",
        "维修" to "repair",
        "税费" to "tax",
        "订阅" to "subscription",
        "生鲜" to "fresh",
        "零食" to "snack",
        "咖啡" to "coffee",
        "家政" to "housekeeping",
        "快递" to "delivery",
        "捐赠" to "donation",
        "烟酒" to "tobacco",
        "奖金" to "bonus",
        "兼职" to "work",
        "经营" to "business",
        "理财" to "invest",
        "报销" to "reimburse",
        "礼金" to "present",
        "退款" to "refund",
        "租金" to "rent",
        "分红" to "dividend",
        "利息" to "interest",
        "补贴" to "subsidy",
        "奖学金" to "scholarship",
        "稿费" to "royalty",
        "佣金" to "commission",
        "二手出售" to "secondhand",
    )

    private val iconKeywords = listOf(
        listOf("订阅", "会员", "月费") to "subscription",
        listOf("生鲜", "蔬菜", "水果") to "fresh",
        listOf("零食", "甜品", "蛋糕") to "snack",
        listOf("咖啡", "奶茶", "茶饮") to "coffee",
        listOf("家政", "保洁", "钟点工") to "housekeeping",
        listOf("快递", "邮寄", "包裹") to "delivery",
        listOf("捐赠", "慈善", "公益") to "donation",
        listOf("烟酒", "香烟", "酒水") to "tobacco",
        listOf("餐", "饭", "食", "外卖", "早餐", "午餐", "晚餐") to "food",
        listOf("交通", "公交", "地铁", "打车", "出租", "加油", "停车", "出行") to "transit",
        listOf("购物", "买", "超市", "商场") to "shopping",
        listOf("租房", "住房", "家居", "居家", "水电") to "home",
        listOf("娱乐", "游戏", "电影", "音乐") to "movie",
        listOf("医", "药", "医院", "健康", "保健") to "medical",
        listOf("工资", "薪", "奖金", "报销") to "salary",
        listOf("礼", "红包", "赠", "人情") to "gift",
    )

    /** 英文预置分类名（values-en/strings_core.xml 中的 seed_cat_*，小写）→ 图标 key。 */
    private val iconKeyByEnglishName = mapOf(
        "food" to "food",
        "transport" to "transit",
        "shopping" to "shopping",
        "housing" to "home",
        "entertainment" to "movie",
        "medical" to "medical",
        "other" to "other",
        "salary" to "salary",
        "other income" to "other_income",
        "household" to "daily",
        "clothing" to "clothing",
        "phone" to "phone",
        "education" to "education",
        "fitness" to "fitness",
        "travel" to "travel",
        "pets" to "pets",
        "gifts" to "gift",
        "car" to "car",
        "electronics" to "devices",
        "childcare" to "childcare",
        "office" to "office",
        "utilities" to "electric",
        "beauty" to "spa",
        "insurance" to "insurance",
        "repairs" to "repair",
        "taxes" to "tax",
        "subscriptions" to "subscription",
        "groceries" to "fresh",
        "snacks" to "snack",
        "coffee" to "coffee",
        "housekeeping" to "housekeeping",
        "shipping" to "delivery",
        "donations" to "donation",
        "tobacco & alcohol" to "tobacco",
        "bonus" to "bonus",
        "side job" to "work",
        "business" to "business",
        "investments" to "invest",
        "reimbursement" to "reimburse",
        "gift money" to "present",
        "refunds" to "refund",
        "rental income" to "rent",
        "dividends" to "dividend",
        "interest" to "interest",
        "allowances" to "subsidy",
        "scholarships" to "scholarship",
        "royalties" to "royalty",
        "commissions" to "commission",
        "resale" to "secondhand",
    )

    /**
     * 英文关键词（小写词干）：名称中任一单词以词干开头即命中，如 "grocer" 命中 "Groceries"；
     * 三个字母以内的词干只匹配整词（或加 s 的复数）。
     * 顺序即优先级：具体的在前、宽泛的在后，与中文关键词表保持一致。
     */
    private val englishIconKeywords = listOf(
        listOf("subscription", "membership", "streaming", "netflix", "spotify") to "subscription",
        listOf("grocer", "produce", "vegetable", "fruit", "fresh") to "fresh",
        listOf("snack", "dessert", "cake", "candy", "sweets", "bakery") to "snack",
        listOf("coffee", "cafe", "latte", "tea", "boba") to "coffee",
        listOf("housekeep", "cleaning", "cleaner", "maid") to "housekeeping",
        listOf("shipping", "delivery", "postage", "parcel", "courier") to "delivery",
        listOf("donat", "charity", "charities") to "donation",
        listOf("tobacco", "cigar", "alcohol", "liquor", "wine", "beer") to "tobacco",
        listOf("food", "dining", "dine", "meal", "restaurant", "breakfast", "lunch", "dinner", "takeout", "takeaway", "eat") to "food",
        listOf("taxi", "uber", "lyft", "cab") to "taxi",
        listOf("fuel", "gas", "petrol") to "fuel",
        listOf("parking") to "parking",
        listOf("transport", "transit", "bus", "subway", "metro", "train", "commut", "fare") to "transit",
        listOf("travel", "trip", "flight", "hotel", "vacation", "holiday") to "travel",
        listOf("car", "auto", "vehicle") to "car",
        listOf("shopping", "shop", "supermarket", "mall", "store") to "shopping",
        listOf("cloth", "apparel", "fashion", "shoe") to "clothing",
        listOf("rent", "mortgage", "housing", "home", "furniture", "utilit") to "home",
        listOf("electric", "water", "power") to "electric",
        listOf("phone", "mobile", "internet", "wifi", "broadband") to "phone",
        listOf("electronic", "gadget", "computer", "laptop", "device") to "devices",
        listOf("entertainment", "game", "gaming", "movie", "cinema", "film", "music", "concert") to "movie",
        listOf("medical", "medicine", "health", "hospital", "doctor", "pharmac", "dental", "clinic") to "medical",
        listOf("educat", "tuition", "school", "course", "class", "book") to "education",
        listOf("gym", "fitness", "sport", "workout") to "fitness",
        listOf("pet", "vet") to "pets",
        listOf("child", "baby", "kid") to "childcare",
        listOf("beauty", "salon", "cosmetic", "spa", "makeup") to "spa",
        listOf("haircut", "barber", "hair") to "haircut",
        listOf("insurance") to "insurance",
        listOf("repair", "maintenance") to "repair",
        listOf("tax", "taxes", "fee") to "tax",
        listOf("office", "stationery") to "office",
        listOf("refund", "cashback") to "refund",
        listOf("dividend", "invest", "stock", "fund", "crypto") to "invest",
        listOf("interest") to "interest",
        listOf("salary", "wage", "payroll", "paycheck", "income", "bonus", "reimburse") to "salary",
        listOf("gift", "present", "red packet") to "gift",
    )

    private val wordSeparator = Regex("[^\\p{L}\\p{N}&]+")

    private fun englishIconKey(name: String): String? {
        val lower = name.lowercase(java.util.Locale.ROOT)
        iconKeyByEnglishName[lower]?.let { return it }
        val words = lower.split(wordSeparator).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        return englishIconKeywords.firstOrNull { (stems, _) ->
            stems.any { stem ->
                when {
                    ' ' in stem -> lower.contains(stem)
                    // 短词干只做整词（含复数）匹配，避免 "car" 命中 "card"
                    stem.length <= 3 -> words.any { it == stem || it == stem + "s" }
                    else -> words.any { it.startsWith(stem) }
                }
            }
        }?.second
    }

    /** 稳定、纯字符串映射，供图标显示和映射测试共用；中文与英文名称（不区分大小写）均可匹配。 */
    fun keyFor(name: String, type: CategoryType): String {
        val normalized = name.trim()
        iconKeyByName[normalized]?.let { return it }
        iconKeywords.firstOrNull { (keywords, _) ->
            keywords.any { normalized.contains(it) }
        }?.second?.let { return it }
        englishIconKey(normalized)?.let { return it }
        return if (type == CategoryType.INCOME) "other_income" else "other"
    }
}
