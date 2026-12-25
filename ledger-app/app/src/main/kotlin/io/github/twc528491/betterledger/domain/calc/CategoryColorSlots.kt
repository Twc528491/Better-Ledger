package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType

/**
 * 分类取色（纯函数）：只决定用第几种颜色，色值在界面层。每个账本、每种收支类型单独算。
 *
 * - 预置分类颜色固定，在所有账本里都一样，改名、归档、换图标都不变；
 * - 自建分类先看名称是否与某个预置分类同义，那种颜色空着就用它，否则按 [CUSTOM_ORDER] 取第一个空闲色；
 * - 按第一次记账的时刻先后安排，因此补记旧账、改账单日期都不会换色；
 * - 预置分类第一次用到、颜色已被自建占着时，由自建让开，其他分类不动；
 * - 子分类跟随所属一级；“其他”、未分类和查不到的分类固定用 [OTHER]。
 */
object CategoryColorSlots {

    /** 可分配的颜色数；另有 [OTHER] 专用的灰色。 */
    const val COUNT = 31
    const val OTHER = 31

    /** 自建分类取空闲色的先后：先取与常用预置分类差别大、彼此也差别大的。 */
    internal val CUSTOM_ORDER = listOf(
        28, 10, 15, 30, 21, 22, 9, 12, 20, 26,
        17, 14, 29, 19, 27, 23, 18, 25, 13, 11, 16, 8, 24, 7, 5, 6, 4, 3, 2, 1, 0,
    )

    /** 预置分类的种子键 → 颜色。 */
    private val EXPENSE_SEEDS = mapOf(
        "餐饮" to 0, "交通" to 1, "购物" to 2, "居住" to 3, "娱乐" to 4, "医疗" to 5,
        "日用" to 6, "服饰" to 7, "通讯" to 8, "教育" to 9, "运动" to 10, "旅行" to 11,
        "宠物" to 12, "人情" to 13, "汽车" to 14, "数码" to 15, "育儿" to 16, "办公" to 17,
        "水电" to 18, "美容" to 19, "保险" to 20, "维修" to 21, "税费" to 22, "订阅" to 23,
        "生鲜" to 24, "零食" to 25, "咖啡" to 26, "家政" to 27, "快递" to 28, "捐赠" to 29,
        "烟酒" to 30, "其他" to 31,
    )
    private val INCOME_SEEDS = mapOf(
        "工资" to 6, "奖金" to 0, "兼职" to 8, "经营" to 14, "理财" to 4, "报销" to 1,
        "礼金" to 13, "退款" to 2, "租金" to 3, "分红" to 23, "利息" to 24, "补贴" to 16,
        "奖学金" to 9, "稿费" to 15, "佣金" to 7, "二手出售" to 12, "其他收入" to 31,
    )

    /** 名称对应的图标 key → 同义预置分类的颜色；不在表里的（如还款）直接取空闲色。 */
    private val EXPENSE_KEYS = buildMap<String, Int> {
        fun put(slot: Int, vararg keys: String) = keys.forEach { put(it, slot) }
        put(0, "food", "breakfast", "lunch", "dinner", "takeout", "restaurant", "noodles", "burger", "hotpot", "bbq")
        put(1, "transit", "metro", "taxi", "bike", "train")
        put(2, "shopping", "supermarket", "bag")
        put(3, "home", "rent", "property", "furniture", "appliance")
        put(4, "movie", "ticket", "karaoke", "game", "music", "party")
        put(5, "medical", "medicine", "checkup", "dental", "eyewear")
        put(6, "daily", "laundry")
        put(7, "clothing", "shoes", "jewelry")
        put(8, "phone", "internet")
        put(9, "education", "book", "stationery")
        put(10, "fitness", "ball", "outdoor")
        put(11, "travel", "hotel", "luggage")
        put(12, "pets")
        put(13, "gift", "present", "flower", "family")
        put(14, "car", "fuel", "charging", "parking", "toll")
        put(15, "devices", "camera")
        put(16, "childcare")
        put(17, "office")
        put(18, "electric", "water", "power", "gas")
        put(19, "spa", "haircut", "cosmetics")
        put(20, "insurance")
        put(21, "repair")
        put(22, "tax")
        put(23, "subscription")
        put(24, "fresh", "fruit")
        put(25, "snack", "dessert", "cake")
        put(26, "coffee", "milktea")
        put(27, "housekeeping")
        put(28, "delivery")
        put(29, "donation")
        put(30, "tobacco", "drinks")
    }
    private val INCOME_KEYS = buildMap<String, Int> {
        fun put(slot: Int, vararg keys: String) = keys.forEach { put(it, slot) }
        put(0, "bonus")
        put(1, "reimburse")
        put(2, "refund")
        put(3, "rent")
        put(4, "invest")
        put(6, "salary")
        put(7, "commission")
        put(8, "work")
        put(9, "scholarship")
        put(12, "secondhand")
        put(13, "present")
        put(14, "business")
        put(15, "royalty")
        put(16, "subsidy")
        put(23, "dividend")
        put(24, "interest")
    }

    internal fun seedSlot(type: CategoryType, seedKey: String?): Int? =
        seedKey?.let { (if (type == CategoryType.EXPENSE) EXPENSE_SEEDS else INCOME_SEEDS)[it] }

    private fun nameSlot(type: CategoryType, iconKey: String?): Int? =
        iconKey?.let { (if (type == CategoryType.EXPENSE) EXPENSE_KEYS else INCOME_KEYS)[it] }

    /**
     * [categories] 可以包含多个账本与收支类型，含已归档的。返回分类 ID → 颜色序号。
     *
     * @param firstUsedAt 每个分类第一次记账的时刻（记下这笔账的时间，不是账单日期）。
     * @param seedKeyOf 由分类 ID 反查的种子键；不是预置分类时为 null。
     * @param nameKeyOf 由分类名称得到的图标 key。
     */
    fun assign(
        categories: List<Category>,
        firstUsedAt: Map<String, Long>,
        seedKeyOf: (Category) -> String?,
        nameKeyOf: (Category) -> String?,
    ): Map<String, Int> {
        val parentOf = categories.associate { it.id to it.parentId }
        val rootOf = categories.associate { it.id to CategoryBreakdownCalculator.rootOf(parentOf, it.id) }
        val first = HashMap<String, Long>()
        firstUsedAt.forEach { (id, time) -> rootOf[id]?.let { root -> first[root] = minOf(first[root] ?: time, time) } }
        val slots = HashMap<String, Int>()
        categories.filter { rootOf[it.id] == it.id }
            .groupBy { it.ledgerId to it.type }
            .values
            .forEach { roots -> assignRoots(roots, first, seedKeyOf, nameKeyOf, slots) }
        categories.forEach { slots.getOrPut(it.id) { slots.getValue(rootOf.getValue(it.id)) } }
        return slots
    }

    private fun assignRoots(
        roots: List<Category>,
        first: Map<String, Long>,
        seedKeyOf: (Category) -> String?,
        nameKeyOf: (Category) -> String?,
        slots: MutableMap<String, Int>,
    ) {
        /** 每种颜色现在给了哪些分类；自建的会给后来用到的预置分类让位。 */
        val seeds = IntArray(COUNT)
        val customs = Array(COUNT) { ArrayList<String>() }
        fun uses(slot: Int) = seeds[slot] + customs[slot].size
        fun free() = CUSTOM_ORDER.minBy { uses(it) }
        fun give(id: String, slot: Int) {
            customs[slot] += id
            slots[id] = slot
        }

        val (used, unused) = roots.partition { it.id in first }
        val inOrder = used.sortedWith(compareBy({ first.getValue(it.id) }, { it.id })) + unused.sortedBy { it.id }
        for (category in inOrder) {
            val home = seedSlot(category.type, seedKeyOf(category))
            when {
                home == null -> {
                    val same = nameSlot(category.type, nameKeyOf(category))
                    give(category.id, same?.takeIf { uses(it) == 0 } ?: free())
                }
                // 没用过的预置分类显示自己的颜色，但不占位。
                home == OTHER || category.id !in first -> slots[category.id] = home
                else -> {
                    seeds[home]++
                    slots[category.id] = home
                    val moving = customs[home].toList()
                    customs[home].clear()
                    moving.forEach { give(it, free()) }
                }
            }
        }
    }
}
