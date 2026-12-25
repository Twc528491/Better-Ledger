package io.github.twc528491.betterledger.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.github.twc528491.betterledger.R

/** 图标库中的一项：稳定字符串 key（存入数据库）、显示名资源（无障碍 / 搜索）、线条与实心点。 */
class LibraryIcon internal constructor(
    val key: String,
    @StringRes val labelRes: Int,
    internal val path: String,
    internal val dots: List<IconDot>,
) {
    val icon: ImageVector by lazy { lineIcon("Category.$key", path, dots) }

    /** 当前语言的显示名。 */
    val label: String
        @Composable @ReadOnlyComposable get() = stringResource(labelRes)
}

/**
 * 分类图标库：统一的线性图标（24 网格、1.7 圆头描边，见 [lineIcon]），颜色只由调用方决定。
 * key 一经发布不得更改或复用（已写入用户数据）；新增图标只能追加新 key。
 */
object CategoryIconLibrary {
    private fun icon(key: String, @StringRes labelRes: Int, path: String, vararg dots: IconDot) =
        LibraryIcon(key, labelRes, path, dots.asList())

    private fun dot(x: Float, y: Float, radius: Float) = IconDot(x, y, radius)

    /** 分组：分组标题资源 → 图标。 */
    val groups: List<Pair<Int, List<LibraryIcon>>> = listOf(
        R.string.icon_group_food to listOf(
            icon(
                "food", R.string.icon_food,
                "M3 11.5h18M4.2 11.5c0.2 3.2 1.8 5.7 4.3 7V20h7v-1.5c2.5-1.3 4.1-3.8 4.3-7M9.5 11.5l5.5-8M13.8 11.5l5.7-7",
            ),
            icon(
                "breakfast", R.string.icon_breakfast,
                "M3.5 15.5C3.5 10 7 5.5 12 5.5s8.5 4.5 8.5 10c0 2.3-1.5 3.5-3.7 3.5H7.2c-2.2 0-3.7-1.2-3.7-3.5zM12 5.7v4M8.8 6.5c0.7 1.7 0.5 3.3-0.6 4.8M15.2 6.5c-0.7 1.7-0.5 3.3 0.6 4.8",
            ),
            icon(
                "lunch", R.string.icon_lunch,
                "M3 11.5h18M4.2 11.5c0.2 3.2 1.8 5.7 4.3 7V20h7v-1.5c2.5-1.3 4.1-3.8 4.3-7M5.8 11.5a6.2 6.2 0 0 1 12.4 0", dot(9f, 9.1f, 0.95f), dot(12f, 7.7f, 0.95f), dot(15f, 9.1f, 0.95f),
            ),
            icon(
                "dinner", R.string.icon_dinner,
                "M3 11h18M5 11v6a3 3 0 0 0 3 3h8a3 3 0 0 0 3-3v-6M8.5 4c-1.2 1.4 1.2 2.4 0 3.8M12 4c-1.2 1.4 1.2 2.4 0 3.8M15.5 4c-1.2 1.4 1.2 2.4 0 3.8",
            ),
            icon(
                "takeout", R.string.icon_takeout,
                "M4.2 18a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0-4.2 0zM16.2 18a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0-4.2 0zM13.5 5.5h2.3l2.3 10.4M8.4 18h4.3c2.5 0 4.2-1.6 4.5-6M3.3 15.6c0.5-1.6 1.7-2.4 3.2-2.4h5.7M4.2 4.5h4.6a1 1 0 0 1 1 1v3.8a1 1 0 0 1-1 1H4.2a1 1 0 0 1-1-1V5.5a1 1 0 0 1 1-1z",
            ),
            icon(
                "restaurant", R.string.icon_restaurant,
                "M5 4v4.5a3 3 0 0 0 6 0V4M8 4v16M17.5 20V4c-2.3 1.4-3.5 4-3.5 7.2V13h3.5",
            ),
            icon(
                "noodles", R.string.icon_noodles,
                "M3 11.5h18M4.2 11.5c0.2 3.2 1.8 5.7 4.3 7V20h7v-1.5c2.5-1.3 4.1-3.8 4.3-7M4 6.3L20.5 3.5M8 5.7v5.8M11.5 5.1v6.4M15 4.5v7",
            ),
            icon(
                "burger", R.string.icon_burger,
                "M4 10.5C4 6.5 7.3 4 12 4s8 2.5 8 6.5zM3.5 14h17M4.5 17.3h15a2.7 2.7 0 0 1-2.7 2.7H7.2a2.7 2.7 0 0 1-2.7-2.7z", dot(8.4f, 8.3f, 0.95f), dot(12f, 7.1f, 0.95f), dot(15.6f, 8.3f, 0.95f),
            ),
            icon(
                "hotpot", R.string.icon_hotpot,
                "M4.2 12.3a7.8 3.8 0 1 0 15.6 0a7.8 3.8 0 1 0-15.6 0zM4.2 12.3v2.2a6 6 0 0 0 6 6h3.6a6 6 0 0 0 6-6v-2.2M4.2 12H2.8M19.8 12h1.4M13.8 8.6c-3 2-0.6 5.4-3.6 7.4M9.3 2.8c-1 1.1 1 1.9 0 3M14.7 2.8c-1 1.1 1 1.9 0 3",
            ),
            icon(
                "bbq", R.string.icon_bbq,
                "M20.13 3.87L17.09 6.91M15.32 5.14L18.86 8.68A1.5 1.5 0 0 1 18.86 10.8L17.66 12A1.5 1.5 0 0 1 15.54 12L12 8.46A1.5 1.5 0 0 1 12 6.34L13.2 5.14A1.5 1.5 0 0 1 15.32 5.14zM13.77 10.23L11.65 12.35M9.88 10.59L13.41 14.12A1.5 1.5 0 0 1 13.41 16.24L12.21 17.44A1.5 1.5 0 0 1 10.09 17.44L6.56 13.91A1.5 1.5 0 0 1 6.56 11.79L7.76 10.59A1.5 1.5 0 0 1 9.88 10.59zM8.32 15.68L3.87 20.13",
            ),
            icon(
                "fresh", R.string.icon_fresh,
                "M3.7 20.3L8.2 10.2c1-2.3 4-2.8 5.7-1.1s1.2 4.7-1.1 5.7zM13.9 9.1c-1-2-0.8-4 0.4-5.8M13.9 9.1c2 1 4 0.8 5.8-0.4M13.9 9.1l5-5M9.2 12.9l1.7 1.7",
            ),
            icon(
                "fruit", R.string.icon_fruit,
                "M12 8.2c-1.3-0.9-2.7-1.2-4-0.9C5.4 7.9 4 10 4 12.8c0 3.9 2.6 7.7 5 7.7 1.2 0 1.8-0.6 3-0.6s1.8 0.6 3 0.6c2.4 0 5-3.8 5-7.7 0-2.8-1.4-4.9-4-5.5-1.3-0.3-2.7 0-4 0.9zM12 8.2c0-2.6 1.4-4.4 4-4.9",
            ),
            icon(
                "snack", R.string.icon_snack,
                "M20.4 12.9A8.45 8.45 0 1 1 11.1 3.6a3.6 3.6 0 0 0 4.6 4.6 3.6 3.6 0 0 0 4.7 4.7z", dot(8.6f, 9.6f, 1.1f), dot(8.8f, 14.8f, 1.1f), dot(13.8f, 15.6f, 1.1f), dot(12.2f, 11.8f, 1.1f),
            ),
            icon(
                "dessert", R.string.icon_dessert,
                "M6 10.5a6 6 0 1 1 12 0M4.8 10.5h14.4M6.5 10.5L12 20.8l5.5-10.3",
            ),
            icon(
                "cake", R.string.icon_cake,
                "M4 20v-6a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v6M3 20h18M4 15.5c1.3 1.4 2.7 1.4 4 0 1.3 1.4 2.7 1.4 4 0 1.3 1.4 2.7 1.4 4 0 1.3 1.4 2.7 1.4 4 0M12 12V7.8", dot(12f, 4.7f, 1.2f),
            ),
            icon(
                "coffee", R.string.icon_coffee,
                "M4 9.5h12.5V15a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5zM16.5 11h1.3a2.7 2.7 0 0 1 0 5.4h-1.5M8 4v2.5M12.5 4v2.5",
            ),
            icon(
                "milktea", R.string.icon_milktea,
                "M5 8h14M6.3 8l1.1 10.7A1.5 1.5 0 0 0 8.9 20h6.2a1.5 1.5 0 0 0 1.5-1.3L17.7 8M11.5 8l1.4-4.5H16", dot(10f, 16.6f, 1.1f), dot(14f, 16.6f, 1.1f), dot(12f, 13.4f, 1.1f),
            ),
            icon(
                "drinks", R.string.icon_drinks,
                "M6.9 3.5h10.2c0.7 5-1.1 9.5-5.1 9.5S6.2 8.5 6.9 3.5zM12 13v7.5M8 20.5h8M6.8 7.5h10.4",
            ),
        ),
        R.string.icon_group_transport to listOf(
            icon(
                "transit", R.string.icon_transit,
                "M7.15 4.05L16.85 4.05A2.42 2.42 0 0 1 19.27 6.47L19.27 14.91A2.42 2.42 0 0 1 16.85 17.34L7.15 17.34A2.42 2.42 0 0 1 4.73 14.91L4.73 6.47A2.42 2.42 0 0 1 7.15 4.05zM4.73 11.52L19.27 11.52M7.63 17.34L7.63 19.95M16.37 17.34L16.37 19.95M2.59 7.63L2.59 10.54M21.41 7.63L21.41 10.54", dot(8.12f, 14.43f, 1.1f), dot(15.88f, 14.43f, 1.1f),
            ),
            icon(
                "metro", R.string.icon_metro,
                "M3.5 20.5V12a8.5 8.5 0 0 1 17 0v8.5M9.5 8h5a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-5a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2zM7.5 12.7h9M9.3 17l-1.5 3.5M14.7 17l1.5 3.5",
            ),
            icon(
                "taxi", R.string.icon_taxi,
                "M5.5 12l1.5-4.4A2 2 0 0 1 8.9 6.2h6.2a2 2 0 0 1 1.9 1.4L18.5 12M4 17.5V14a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v3.5zM6.5 17.5V20M17.5 17.5V20M10 6.2V3.5h4v2.7", dot(7.6f, 14.8f, 1.1f), dot(16.4f, 14.8f, 1.1f),
            ),
            icon(
                "bike", R.string.icon_bike,
                "M2.8 15.8a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0-6.8 0zM14.4 15.8a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0-6.8 0zM6.2 15.8L9.4 9.2h6L17.8 15.8M9.4 9.2l3 5.3 3-5.3-1.2-3.4h2.9M7.5 6.3h3.3M9.4 9.2l-0.7-2.9",
            ),
            icon(
                "train", R.string.icon_train,
                "M3 5.4L10.5 5.4C15.5 5.4 19.8 8.7 20.7 12.6C21.1 14.3 19.8 15.9 18.1 15.9L3 15.9M3 19.2L21 19.2M12.5 5.6L12.5 8.7A2 2 0 0 0 14.5 10.7L19.7 10.7M3 10.7L8.5 10.7",
            ),
            icon(
                "travel", R.string.icon_travel,
                "M20.11 3.89C19.33 3.11 17.99 3.32 16.93 4.38L13.68 7.64L5.05 5.51L3.42 7.14L10.28 11.03L7.38 13.93L4.49 13.57L3.28 14.78L7.03 16.97L9.22 20.72L10.43 19.51L10.07 16.62L12.97 13.72L16.86 20.58L18.49 18.95L16.36 10.32L19.62 7.07C20.68 6.01 20.89 4.67 20.11 3.89z",
            ),
            icon(
                "car", R.string.icon_car,
                "M5.2 16.2L4 16.2A1 1 0 0 1 3 15.2L3 12.9A2 2 0 0 1 4.5 11L7 10.4L9.5 6.9A2 2 0 0 1 11.1 6.1L14.3 6.1A2 2 0 0 1 15.9 6.9L18.4 10.4L19.5 10.7A2 2 0 0 1 21 12.6L21 15.2A1 1 0 0 1 20 16.2L18.8 16.2M9.8 16.2L14.2 16.2M7 10.4L18.4 10.4M5.2 16.2A2.3 2.3 0 1 0 9.8 16.2A2.3 2.3 0 1 0 5.2 16.2zM14.2 16.2A2.3 2.3 0 1 0 18.8 16.2A2.3 2.3 0 1 0 14.2 16.2z",
            ),
            icon(
                "fuel", R.string.icon_fuel,
                "M5 20V6a2 2 0 0 1 2-2h5a2 2 0 0 1 2 2v14M3.5 20h12M5 10h9M14 13h1.5a1.7 1.7 0 0 1 1.7 1.7V16a1.7 1.7 0 0 0 3.4 0V9l-3-3",
            ),
            icon(
                "charging", R.string.icon_charging,
                "M4.3 20V6a2 2 0 0 1 2-2h4.5a2 2 0 0 1 2 2v14M2.8 20h11.5M9.3 7.8L7 11.7h3.2l-2.3 3.9M12.8 17h3.7a1.7 1.7 0 0 0 1.7-1.7v-3M15.3 9h5.8v0.5a2.9 2.9 0 0 1-5.8 0zM16.6 9V5.8M19.8 9V5.8",
            ),
            icon(
                "parking", R.string.icon_parking,
                "M7.8 3.8h8.4a4 4 0 0 1 4 4v8.4a4 4 0 0 1-4 4h-8.4a4 4 0 0 1-4-4v-8.4a4 4 0 0 1 4-4zM9.5 16.5v-9h3.7a3 3 0 0 1 0 6H9.5",
            ),
            icon(
                "toll", R.string.icon_toll,
                "M8 4L3.8 20M16 4l4.2 16M12 4v2.5M12 10.5v3M12 17.5V20",
            ),
            icon(
                "hotel", R.string.icon_hotel,
                "M3 5.5V19M3 16h18V19M21 16V12.5a3 3 0 0 0-3-3h-5.3V16M5.8 12.1a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0-4.2 0z",
            ),
            icon(
                "luggage", R.string.icon_luggage,
                "M7.7 7.5h8.6a2.2 2.2 0 0 1 2.2 2.2v7.1a2.2 2.2 0 0 1-2.2 2.2h-8.6a2.2 2.2 0 0 1-2.2-2.2v-7.1a2.2 2.2 0 0 1 2.2-2.2zM9 7.5v-3a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v3M9.8 11v4.5M14.2 11v4.5M8.5 19v1.7M15.5 19v1.7",
            ),
        ),
        R.string.icon_group_home to listOf(
            icon(
                "home", R.string.icon_home,
                "M4 11l8-7 8 7v8a1 1 0 0 1-1 1h-4v-6H9v6H5a1 1 0 0 1-1-1z",
            ),
            icon(
                "rent", R.string.icon_rent,
                "M3.7 16a4.3 4.3 0 1 0 8.6 0a4.3 4.3 0 1 0-8.6 0zM11 13L19.8 4.2M15.3 8.5l3 3M18.2 5.8l2.5 2.5",
            ),
            icon(
                "property", R.string.icon_property,
                "M6 20.3V5.5a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v14.8M3.5 20.3h17M10 20.3v-4h4v4", dot(9.7f, 7.7f, 1.1f), dot(14.3f, 7.7f, 1.1f), dot(9.7f, 12f, 1.1f), dot(14.3f, 12f, 1.1f),
            ),
            icon(
                "electric", R.string.icon_electric,
                "M12 3.2C9 6.5 5.3 10.2 5.3 14.1a6.7 6.7 0 0 0 13.4 0C18.7 10.2 15 6.5 12 3.2zM12.9 9.5L10 13.7h4l-2.9 4.2",
            ),
            icon(
                "water", R.string.icon_water,
                "M3.9 8.7L14.4 8.7A5.5 5.5 0 0 1 19.9 14.2L19.9 15.4L15.9 15.4L15.9 14.2A1.5 1.5 0 0 0 14.4 12.7L3.9 12.7M3.9 6.7L3.9 14.7M9.9 8.7L9.9 4.2M6.7 4.2L13.1 4.2", dot(17.9f, 19f, 1.2f),
            ),
            icon(
                "power", R.string.icon_power,
                "M9 16.5c0-1.7-0.8-2.5-1.7-3.5a6 6 0 1 1 9.4 0c-0.9 1-1.7 1.8-1.7 3.5zM9.8 20h4.4",
            ),
            icon(
                "gas", R.string.icon_gas,
                "M12.6 3.2c0.2 3.5 5.9 5.6 5.9 11a6.5 6.5 0 0 1-13 0c0-2.3 1-4.2 2.6-5.7 0.2 1.6 0.9 2.5 2 2.9-0.2-3.2 0.5-6.2 2.5-8.2z",
            ),
            icon(
                "internet", R.string.icon_internet,
                "M3 8.6A13 13 0 0 1 21 8.6M6 12.1A8.7 8.7 0 0 1 18 12.1M9 15.4A4.3 4.3 0 0 1 15 15.4", dot(12f, 18.5f, 1.2f),
            ),
            icon(
                "daily", R.string.icon_daily,
                "M8.5 10.5h7a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1-2.5 2.5h-7a2.5 2.5 0 0 1-2.5-2.5v-5a2.5 2.5 0 0 1 2.5-2.5zM10 10.5V8h4v2.5M12 8V4H8.5a1 1 0 0 0-1 1v0.8M12 4h2.5M9.7 15.5h4.6",
            ),
            icon(
                "laundry", R.string.icon_laundry,
                "M6.5 3.7h11a2.5 2.5 0 0 1 2.5 2.5v11.6a2.5 2.5 0 0 1-2.5 2.5h-11a2.5 2.5 0 0 1-2.5-2.5v-11.6a2.5 2.5 0 0 1 2.5-2.5zM8.2 13.4a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0-7.6 0zM12.5 7h3.5", dot(8f, 7f, 1.1f),
            ),
            icon(
                "furniture", R.string.icon_furniture,
                "M6 10V7a2.5 2.5 0 0 1 2.5-2.5h7A2.5 2.5 0 0 1 18 7v3M3 12.2a2.2 2.2 0 0 1 4.4 0v2.3h9.2v-2.3a2.2 2.2 0 0 1 4.4 0V16a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM6.5 18v2M17.5 18v2",
            ),
            icon(
                "appliance", R.string.icon_appliance,
                "M8.2 3.5h7.6a2.2 2.2 0 0 1 2.2 2.2v12.6a2.2 2.2 0 0 1-2.2 2.2h-7.6a2.2 2.2 0 0 1-2.2-2.2v-12.6a2.2 2.2 0 0 1 2.2-2.2zM6 10h12M9.3 6v1.5M9.3 13v3.5",
            ),
            icon(
                "housekeeping", R.string.icon_housekeeping,
                "M20 4l-6.7 6.7M10.3 8.7l5 5M10.3 8.7C7.5 9.3 5.3 11 3.6 13.5l6.9 6.9c2.5-1.7 4.2-3.9 4.8-6.7M7 17l2.3-2.3",
            ),
            icon(
                "repair", R.string.icon_repair,
                "M20.84 7.12L17.66 10.3L13.7 6.34L16.88 3.16A5.2 5.2 0 0 0 10.87 10.16L5 16.03A2.1 2.1 0 0 0 7.97 19L13.84 13.13A5.2 5.2 0 0 0 20.84 7.12z",
            ),
            icon(
                "delivery", R.string.icon_delivery,
                "M5 17.3H4a1 1 0 0 1-1-1V7a1.5 1.5 0 0 1 1.5-1.5h9v11.8H9.6M13.5 9.5h3.4a2 2 0 0 1 1.7 0.9l2 3.1a2 2 0 0 1 0.4 1.2v1.6a1 1 0 0 1-1 1h-0.7M13.5 17.3h1.2M5 17.3a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0-4.6 0zM14.7 17.3a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0-4.6 0z",
            ),
        ),
        R.string.icon_group_shopping to listOf(
            icon(
                "shopping", R.string.icon_shopping,
                "M6.3 8h11.4l1.2 10.7a1.6 1.6 0 0 1-1.6 1.8H6.7a1.6 1.6 0 0 1-1.6-1.8zM9 11V6.7a3 3 0 0 1 6 0V11",
            ),
            icon(
                "supermarket", R.string.icon_supermarket,
                "M3 4.5h1.7a1 1 0 0 1 1 0.8L7.7 15h9.6a1.5 1.5 0 0 0 1.5-1.1l1.9-6.4H6.2", dot(9.2f, 19f, 1.4f), dot(16.4f, 19f, 1.4f),
            ),
            icon(
                "bag", R.string.icon_bag,
                "M3 10h18M4.7 10l1.3 8.4a2 2 0 0 0 2 1.7h8a2 2 0 0 0 2-1.7L19.3 10M7.2 10l3.3-6M16.8 10l-3.3-6M9.8 13.3v3.4M14.2 13.3v3.4",
            ),
            icon(
                "clothing", R.string.icon_clothing,
                "M8.5 4a3.5 3.5 0 0 0 7 0l5.3 3.3-2.1 4L16 10v9a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1v-9l-2.7 1.3-2.1-4z",
            ),
            icon(
                "shoes", R.string.icon_shoes,
                "M3.5 6.3L3.5 16.1A1.7 1.7 0 0 0 5.2 17.8L18.8 17.8A1.7 1.7 0 0 0 20.5 16.1C20.5 13.8 19 12.5 16.8 12C14.3 11.4 12.7 9.5 11.7 6.3C10.5 7.6 9.2 8.2 7.5 8.2S4.8 7.5 3.5 6.3zM3.5 14.6L20.5 14.6",
            ),
            icon(
                "jewelry", R.string.icon_jewelry,
                "M7.3 4.5h9.4L21 10l-9 10.3L3 10zM3 10h18M12 4.5L8.5 10 12 20.3 15.5 10z",
            ),
            icon(
                "cosmetics", R.string.icon_cosmetics,
                "M8.5 13.5h7a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-7a1.5 1.5 0 0 1-1.5-1.5v-4a1.5 1.5 0 0 1 1.5-1.5zM8.7 13.5V9.3h6.6v4.2M9.8 9.3V6.3l4.4-2.8v5.8",
            ),
            icon(
                "phone", R.string.icon_phone,
                "M9 3.2h6a2.5 2.5 0 0 1 2.5 2.5v12.6a2.5 2.5 0 0 1-2.5 2.5h-6a2.5 2.5 0 0 1-2.5-2.5v-12.6a2.5 2.5 0 0 1 2.5-2.5zM10.7 17.5h2.6",
            ),
            icon(
                "devices", R.string.icon_devices,
                "M6.6 4.8h10.8a1.8 1.8 0 0 1 1.8 1.8v6.8a1.8 1.8 0 0 1-1.8 1.8h-10.8a1.8 1.8 0 0 1-1.8-1.8v-6.8a1.8 1.8 0 0 1 1.8-1.8zM2.8 18.8h18.4",
            ),
            icon(
                "tobacco", R.string.icon_tobacco,
                "M4 15.2h11a1 1 0 0 1 1 1v2a1 1 0 0 1-1 1h-11a1 1 0 0 1-1-1v-2a1 1 0 0 1 1-1zM7.2 15.2v4M19.7 15.2v4M19.7 11.8c0-2.2-1.4-3-3.2-3-1.6 0-2.5-0.8-2.5-2.3S15 4 16.2 4",
            ),
        ),
        R.string.icon_group_leisure to listOf(
            icon(
                "movie", R.string.icon_movie,
                "M4 10.5h16V18a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2zM4 10.5l-0.7-2.7a1.5 1.5 0 0 1 1.1-1.8l12.5-3.2a1.5 1.5 0 0 1 1.8 1.1l0.6 2.4zM8.3 5.1l2.9 3.5M13 3.9l2.9 3.5",
            ),
            icon(
                "ticket", R.string.icon_ticket,
                "M3.93 16.41L3.05 15.53A1.63 1.63 0 0 1 3.05 13.22L13.22 3.05A1.63 1.63 0 0 1 15.53 3.05L16.41 3.93A2.58 2.58 0 0 0 20.07 7.59L20.95 8.47A1.63 1.63 0 0 1 20.95 10.78L10.78 20.95A1.63 1.63 0 0 1 8.47 20.95L7.59 20.07A2.58 2.58 0 0 0 3.93 16.41zM9.83 6.44L11.18 7.8M13.02 9.63L14.37 10.98M16.2 12.82L17.56 14.17",
            ),
            icon(
                "karaoke", R.string.icon_karaoke,
                "M10.3 8.7a5 5 0 1 0 10 0a5 5 0 1 0-10 0zM10.6 10.3L3.9 17.7a1.7 1.7 0 0 0 2.4 2.4l7.4-6.7M12.6 4.5l6.9 6.9",
            ),
            icon(
                "game", R.string.icon_game,
                "M7.68 6.41L16.32 6.41A4.8 4.8 0 0 1 21.12 10.73L21.5 14.86A2.59 2.59 0 0 1 16.8 16.58L15.17 14.28L8.83 14.28L7.2 16.58A2.59 2.59 0 0 1 2.5 14.86L2.88 10.73A4.8 4.8 0 0 1 7.68 6.41zM8.16 8.81L8.16 12.07M6.53 10.44L9.79 10.44", dot(14.69f, 11.59f, 1.1f), dot(16.99f, 9.29f, 1.1f),
            ),
            icon(
                "music", R.string.icon_music,
                "M3.9 17.5a2.7 2.7 0 1 0 5.4 0a2.7 2.7 0 1 0-5.4 0zM14.3 15.5a2.7 2.7 0 1 0 5.4 0a2.7 2.7 0 1 0-5.4 0zM9.3 17.5V6.5l10.4-2.3v11.3",
            ),
            icon(
                "subscription", R.string.icon_subscription,
                "M5.7 9.5h12.6a2.2 2.2 0 0 1 2.2 2.2v6.6a2.2 2.2 0 0 1-2.2 2.2h-12.6a2.2 2.2 0 0 1-2.2-2.2v-6.6a2.2 2.2 0 0 1 2.2-2.2zM10.5 12.6v4.8l3.9-2.4zM5.5 6.3h13M8 3.3h8",
            ),
            icon(
                "camera", R.string.icon_camera,
                "M3.5 9a2 2 0 0 1 2-2h2l1.3-2a1.5 1.5 0 0 1 1.2-0.7h4a1.5 1.5 0 0 1 1.2 0.7l1.3 2h2a2 2 0 0 1 2 2v8.5a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2zM8.5 13a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0z",
            ),
            icon(
                "outdoor", R.string.icon_outdoor,
                "M3 19.5L9.5 8.2l3.7 6.5 2.3-3.6 5.5 8.4zM15 6.2a2 2 0 1 0 4 0a2 2 0 1 0-4 0z",
            ),
            icon(
                "party", R.string.icon_party,
                "M3.8 20.2L8.5 8.7l6.8 6.8zM14 10c0.2-2 1.3-3 3-3M11.5 6.5c0.8-1 0.8-2 0.3-3M17.5 12.5c1-0.8 2-0.8 3-0.3", dot(17f, 3.8f, 1.1f), dot(20.3f, 7.5f, 1.1f),
            ),
            icon(
                "ball", R.string.icon_ball,
                "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0zM12 3.5v17M3.5 12h17M6.2 5.8c3.2 3.2 3.2 9.2 0 12.4M17.8 5.8c-3.2 3.2-3.2 9.2 0 12.4",
            ),
            icon(
                "fitness", R.string.icon_fitness,
                "M9 12h6M6.9 6.8h0.9a1.2 1.2 0 0 1 1.2 1.2v8a1.2 1.2 0 0 1-1.2 1.2h-0.9a1.2 1.2 0 0 1-1.2-1.2v-8a1.2 1.2 0 0 1 1.2-1.2zM16.2 6.8h0.9a1.2 1.2 0 0 1 1.2 1.2v8a1.2 1.2 0 0 1-1.2 1.2h-0.9a1.2 1.2 0 0 1-1.2-1.2v-8a1.2 1.2 0 0 1 1.2-1.2zM2.8 10v4M21.2 10v4",
            ),
            icon(
                "education", R.string.icon_education,
                "M12 5L2.5 9.5 12 14l9.5-4.5zM6.5 11.5V16c0 1.5 2.5 3 5.5 3s5.5-1.5 5.5-3v-4.5M21.5 9.5V15",
            ),
            icon(
                "book", R.string.icon_book,
                "M12 6.8c-2-1.7-4.8-2.3-8.5-2V18c3.7-0.3 6.5 0.3 8.5 2 2-1.7 4.8-2.3 8.5-2V4.8c-3.7-0.3-6.5 0.3-8.5 2zM12 6.8V20",
            ),
            icon(
                "stationery", R.string.icon_stationery,
                "M4 4v14.5A1.5 1.5 0 0 0 5.5 20H20zM7.5 12v4.5H12z",
            ),
        ),
        R.string.icon_group_health to listOf(
            icon(
                "medical", R.string.icon_medical,
                "M10 3.8h4a0.8 0.8 0 0 1 0.8 0.8v4.6h4.6a0.8 0.8 0 0 1 0.8 0.8v4a0.8 0.8 0 0 1-0.8 0.8h-4.6v4.6a0.8 0.8 0 0 1-0.8 0.8h-4a0.8 0.8 0 0 1-0.8-0.8v-4.6H4.6a0.8 0.8 0 0 1-0.8-0.8v-4a0.8 0.8 0 0 1 0.8-0.8h4.6V4.6a0.8 0.8 0 0 1 0.8-0.8z",
            ),
            icon(
                "medicine", R.string.icon_medicine,
                "M18.72 5.28L18.72 5.28A4 4 0 0 1 18.72 10.94L10.94 18.72A4 4 0 0 1 5.28 18.72L5.28 18.72A4 4 0 0 1 5.28 13.06L13.06 5.28A4 4 0 0 1 18.72 5.28zM9.17 9.17L14.83 14.83",
            ),
            icon(
                "checkup", R.string.icon_checkup,
                "M6.5 4H5.3a1 1 0 0 0-1 1v4a5 5 0 0 0 10 0V5a1 1 0 0 0-1-1h-1.2M9.3 14v1.5a4.85 4.85 0 0 0 9.7 0v-2.2M16.8 11a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0-4.4 0z",
            ),
            icon(
                "dental", R.string.icon_dental,
                "M12 5.8C10.5 4.5 9 4 7.5 4 5 4 3.8 6 3.8 8.5c0 2.5 1.2 3.8 1.6 6 0.4 2.5 0.6 5.8 2.5 5.8 2.2 0 1.6-5.3 4.1-5.3s1.9 5.3 4.1 5.3c1.9 0 2.1-3.3 2.5-5.8 0.4-2.2 1.6-3.5 1.6-6C20.2 6 19 4 16.5 4c-1.5 0-3 0.5-4.5 1.8z",
            ),
            icon(
                "eyewear", R.string.icon_eyewear,
                "M3.3 14.3a3.7 3.7 0 1 0 7.4 0a3.7 3.7 0 1 0-7.4 0zM13.3 14.3a3.7 3.7 0 1 0 7.4 0a3.7 3.7 0 1 0-7.4 0zM10.7 13.8c0.8-0.7 1.8-0.7 2.6 0M3.3 14L5 7.5a1.5 1.5 0 0 1 1.8-1M20.7 14L19 7.5a1.5 1.5 0 0 0-1.8-1",
            ),
            icon(
                "spa", R.string.icon_spa,
                "M12 4.5c2.3 2 3.5 4.4 3.5 7s-1.2 5.6-3.5 7.5c-2.3-1.9-3.5-4.9-3.5-7.5s1.2-5 3.5-7zM8.6 10.3C7 9.5 5 9.2 3 9.5c0 5.5 3.5 9.5 9 9.5s9-4 9-9.5c-2-0.3-4 0-5.6 0.8",
            ),
            icon(
                "haircut", R.string.icon_haircut,
                "M3.5 6.7a2.7 2.7 0 1 0 5.4 0a2.7 2.7 0 1 0-5.4 0zM3.5 17.3a2.7 2.7 0 1 0 5.4 0a2.7 2.7 0 1 0-5.4 0zM8.5 8.2L20.3 17M8.5 15.8L20.3 7",
            ),
            icon(
                "childcare", R.string.icon_childcare,
                "M4.5 12.5a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0-15 0zM12 5c-1.8-0.3-1.7-2.3 0-2.2M9.3 15.3a3.7 3.7 0 0 0 5.4 0M4.6 11.2a1.7 1.7 0 0 0 0 3M19.4 11.2a1.7 1.7 0 0 1 0 3", dot(9.2f, 11.5f, 1.1f), dot(14.8f, 11.5f, 1.1f),
            ),
            icon(
                "family", R.string.icon_family,
                "M5.3 7.5a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0-6.4 0zM14.6 9.3a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0-4.8 0zM2.8 19.8a5.7 5.7 0 0 1 11.4 0M16.3 14.8a4.3 4.3 0 0 1 4.9 4.3v0.7",
            ),
            icon(
                "pets", R.string.icon_pets,
                "M12 12c-2.3 0-3.2 1.9-4.5 3.3-1.9 2-0.7 4.9 1.9 4.9 1 0 1.6-0.4 2.6-0.4s1.6 0.4 2.6 0.4c2.6 0 3.8-2.9 1.9-4.9C15.2 13.9 14.3 12 12 12z", dot(4.8f, 11.2f, 1.6f), dot(9.3f, 6.6f, 1.7f), dot(14.7f, 6.6f, 1.7f), dot(19.2f, 11.2f, 1.6f),
            ),
            icon(
                "flower", R.string.icon_flower,
                "M12 13.5c-3.3 0-5-2-5-5V4.5l2.7 2L12 3.7l2.3 2.8 2.7-2v4c0 3-1.7 5-5 5zM12 13.5v7M12 18.5c-3 0-4.7-1.3-5-3.7M12 20.5c3 0 4.7-1.3 5-3.7",
            ),
            icon(
                "gift", R.string.icon_gift,
                "M5 12v6.5a1.5 1.5 0 0 0 1.5 1.5h11a1.5 1.5 0 0 0 1.5-1.5V12M4.5 8h15a1 1 0 0 1 1 1v2a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1v-2a1 1 0 0 1 1-1zM12 8v12M12 8C8.8 8 7.2 7.2 7.2 5.5S10.7 3.2 12 8c1.3-4.8 4.8-4.2 4.8-2.5S15.2 8 12 8",
            ),
            icon(
                "donation", R.string.icon_donation,
                "M12 12.2C9.5 10.5 8 8.9 8 7a2.2 2.2 0 0 1 4-1.3A2.2 2.2 0 0 1 16 7c0 1.9-1.5 3.5-4 5.2zM3 13.5h1.8c1 0 1.7 0.3 2.4 0.9l1.3 1.1h3.2a1.5 1.5 0 0 1 0 3H9.5M13.2 17.5l5-2.3a1.6 1.6 0 0 1 1.5 2.8L15 20.2a4 4 0 0 1-3 0.2l-4.5-1.4H3",
            ),
            icon(
                "insurance", R.string.icon_insurance,
                "M12 3.3l7.5 2.5v5.7c0 4.3-2.9 7.5-7.5 9.2-4.6-1.7-7.5-4.9-7.5-9.2V5.8zM8.7 11.8l2.4 2.4 4.3-4.5",
            ),
        ),
        R.string.icon_group_income to listOf(
            icon(
                "salary", R.string.icon_salary,
                "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0zM9.3 8l2.7 3.8 2.7-3.8M12 11.8v4.2M9.6 13.5h4.8",
            ),
            icon(
                "bonus", R.string.icon_bonus,
                "M7.5 4h9v5.5a4.5 4.5 0 0 1-9 0zM7.5 5.5H4.2v1.7a3.5 3.5 0 0 0 3.5 3.5M16.5 5.5h3.3v1.7a3.5 3.5 0 0 1-3.5 3.5M12 14v3.5M8.5 20.2c0-1.7 1.2-2.7 3.5-2.7s3.5 1 3.5 2.7z",
            ),
            icon(
                "work", R.string.icon_work,
                "M5.7 7.5h12.6a2.2 2.2 0 0 1 2.2 2.2v8.1a2.2 2.2 0 0 1-2.2 2.2h-12.6a2.2 2.2 0 0 1-2.2-2.2v-8.1a2.2 2.2 0 0 1 2.2-2.2zM9 7.5v-2A1.5 1.5 0 0 1 10.5 4h3A1.5 1.5 0 0 1 15 5.5v2M3.5 12.5c5 2 12 2 17 0M12 12.7v2.3",
            ),
            icon(
                "business", R.string.icon_business,
                "M4.8 4.3h14.4L21 9H3zM3 9a3 3 0 0 0 6 0 3 3 0 0 0 6 0 3 3 0 0 0 6 0M5 12.3V18.5A1.5 1.5 0 0 0 6.5 20h11a1.5 1.5 0 0 0 1.5-1.5v-6.2M10 20v-4.2h4V20",
            ),
            icon(
                "office", R.string.icon_office,
                "M7 8.5V5a1 1 0 0 1 1-1h8a1 1 0 0 1 1 1v3.5M7 17H5.5a2 2 0 0 1-2-2v-4.5a2 2 0 0 1 2-2h13a2 2 0 0 1 2 2V15a2 2 0 0 1-2 2H17M7 13.8h10V19.5a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1z", dot(17f, 11.2f, 1f),
            ),
            icon(
                "invest", R.string.icon_invest,
                "M3.3 17.5L9 11.3l4 4 7.7-8.5M15.5 6.5h5.2v5.2",
            ),
            icon(
                "dividend", R.string.icon_dividend,
                "M10.5 5a8 8 0 1 0 8.5 8.5h-8.5zM14.3 3.7a6.8 6.8 0 0 1 6 6h-6z",
            ),
            icon(
                "interest", R.string.icon_interest,
                "M4.3 7.3a3 3 0 1 0 6 0a3 3 0 1 0-6 0zM13.7 16.7a3 3 0 1 0 6 0a3 3 0 1 0-6 0zM18.5 5.5l-13 13",
            ),
            icon(
                "savings", R.string.icon_savings,
                "M4.3 11.5c0.8-2.9 3.6-4.7 7.2-4.7 1 0 2 0.1 2.9 0.4l2.9-1.7v3.2c1 0.8 1.7 1.7 2.1 2.8H21v4h-1.9a7 7 0 0 1-2.1 2.2v2.3h-3v-1.2a11 11 0 0 1-4.5 0V20h-3v-2.5C4.8 16.2 4 14.7 4 13c0-0.5 0.1-1 0.3-1.5zM4.2 12C3.2 11.5 2.7 10.6 3 9.5M9 10.3c1.3-0.4 2.7-0.4 4 0", dot(15.8f, 11.6f, 1.1f),
            ),
            icon(
                "loan", R.string.icon_loan,
                "M6.2 5.2h11.6a2.5 2.5 0 0 1 2.5 2.5v10.1a2.5 2.5 0 0 1-2.5 2.5h-11.6a2.5 2.5 0 0 1-2.5-2.5v-10.1a2.5 2.5 0 0 1 2.5-2.5zM8 3v4M16 3v4M9.62 10.08l2.38 3.34 2.38-3.34M12 13.42v3.7M9.89 14.92h4.22",
            ),
            icon(
                "reimburse", R.string.icon_reimburse,
                "M5 20.5v-15a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v15l-2.3-1.7-2.4 1.7-2.3-1.7-2.3 1.7-2.4-1.7zM8.7 11l2.4 2.4 4.2-4.5",
            ),
            icon(
                "tax", R.string.icon_tax,
                "M4.8 17v-1.3a2.5 2.5 0 0 1 2.5-2.5h1.5c1.1 0 1.5-0.9 1.1-1.9-0.5-1.1-1.4-2.2-1.4-4a3.5 3.5 0 0 1 7 0c0 1.8-0.9 2.9-1.4 4-0.4 1 0 1.9 1.1 1.9h1.5a2.5 2.5 0 0 1 2.5 2.5V17zM4.8 20.3h14.4",
            ),
            icon(
                "refund", R.string.icon_refund,
                "M5.6 6.9a8.5 8.5 0 1 1-1.9 6.5M4.8 3.5v3.6h3.7M10.14 9.4l2.16 3.04 2.16-3.04M12.3 12.44v3.36M10.38 13.8h3.84",
            ),
            icon(
                "present", R.string.icon_present,
                "M7.2 3.3h9.6a2.2 2.2 0 0 1 2.2 2.2v13a2.2 2.2 0 0 1-2.2 2.2h-9.6a2.2 2.2 0 0 1-2.2-2.2v-13a2.2 2.2 0 0 1 2.2-2.2zM5 6.8c2 2.6 4.3 3.7 7 3.7s5-1.1 7-3.7M9.9 12.6a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0-4.2 0z",
            ),
            icon(
                "subsidy", R.string.icon_subsidy,
                "M3 9V7.2a1.7 1.7 0 0 1 1.7-1.7h14.6A1.7 1.7 0 0 1 21 7.2V9a3 3 0 0 0 0 6v1.8a1.7 1.7 0 0 1-1.7 1.7H4.7A1.7 1.7 0 0 1 3 16.8V15a3 3 0 0 0 0-6zM9.71 8.6l2.29 3.23 2.29-3.23M12 11.83v3.57M9.96 13.28h4.08",
            ),
            icon(
                "scholarship", R.string.icon_scholarship,
                "M6.2 9.3a5.8 5.8 0 1 0 11.6 0a5.8 5.8 0 1 0-11.6 0zM8.3 13.8L7 20.7l5-2.7 5 2.7-1.3-6.9M9.7 9.4l1.7 1.7 3-3.2",
            ),
            icon(
                "royalty", R.string.icon_royalty,
                "M4.14 19.86L7.26 10.35L13.28 6.71L17.29 10.72L13.65 16.74zM4.14 19.86L9.72 14.28M13.28 6.71L15.87 4.12L19.88 8.13L17.29 10.72",
            ),
            icon(
                "commission", R.string.icon_commission,
                "M4.5 9.5h3L17 5v13l-9.5-4.5h-3a1.5 1.5 0 0 1-1.5-1.5v-1a1.5 1.5 0 0 1 1.5-1.5zM7 13.5l1.2 5.7a1 1 0 0 0 1 0.8h0.9a1 1 0 0 0 1-1.2l-0.8-3.7M20 9.3c0.9 1.4 0.9 3 0 4.4",
            ),
            icon(
                "secondhand", R.string.icon_secondhand,
                "M11.7 3.7h7.6a1 1 0 0 1 1 1v7.6a2 2 0 0 1-0.6 1.4l-6.3 6.3a2 2 0 0 1-2.8 0L4 13.4a2 2 0 0 1 0-2.8l6.3-6.3a2 2 0 0 1 1.4-0.6z", dot(16.2f, 7.8f, 1.3f),
            ),
            icon(
                "other_income", R.string.icon_other_income,
                "M3.1 14.5a5.9 5.9 0 1 0 11.8 0a5.9 5.9 0 1 0-11.8 0zM10.3 5.3a5.9 5.9 0 1 1 7.9 8.2M9 12v5M6.5 14.5h5",
            ),
            icon(
                "other", R.string.icon_other,
                "M12 3.5l4.3 7H7.7zM5 14h4.5a1 1 0 0 1 1 1v4.5a1 1 0 0 1-1 1h-4.5a1 1 0 0 1-1-1v-4.5a1 1 0 0 1 1-1zM13.7 17.2a3.3 3.3 0 1 0 6.6 0a3.3 3.3 0 1 0-6.6 0z",
            ),
        ),
    )

    val all: List<LibraryIcon> = groups.flatMap { it.second }

    private val byKey: Map<String, LibraryIcon> = all.associateBy { it.key }

    fun find(key: String?): LibraryIcon? = key?.let(byKey::get)

    /** 名称没有对应图标时使用。 */
    internal val fallback: ImageVector get() = byKey.getValue("other").icon
}
