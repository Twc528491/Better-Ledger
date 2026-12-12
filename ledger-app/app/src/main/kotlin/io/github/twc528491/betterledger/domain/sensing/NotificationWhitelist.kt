package io.github.twc528491.betterledger.domain.sensing

import kotlinx.serialization.Serializable

/**
 * 通知来源大类。不同来源在预过滤阶段采用对应的动账识别与防误采策略。
 */
@Serializable
enum class NotificationSourceCategory {
    WECHAT,
    ALIPAY,
    UNIONPAY,
    BANK,
    SMS,
}

/**
 * 白名单包名条目。
 */
data class WhitelistEntry(
    val packageName: String,
    val category: NotificationSourceCategory,
    val displayName: String,
)

/**
 * 支付感应白名单：仅允许主流支付、银行及系统短信应用进入后续处理管线，
 * 非白名单包名在 `NotificationListenerService.onNotificationPosted` 入口第一时间丢弃。
 */
object NotificationWhitelist {

    private val entryList: List<WhitelistEntry> = listOf(
        // 微信
        WhitelistEntry("com.tencent.mm", NotificationSourceCategory.WECHAT, "微信"),

        // 支付宝
        WhitelistEntry("com.eg.android.AlipayGphone", NotificationSourceCategory.ALIPAY, "支付宝"),

        // 云闪付
        WhitelistEntry("com.unionpay", NotificationSourceCategory.UNIONPAY, "云闪付"),

        // 主流银行 App
        WhitelistEntry("com.icbc", NotificationSourceCategory.BANK, "中国工商银行"),
        WhitelistEntry("com.chinamworld.main", NotificationSourceCategory.BANK, "中国建设银行"),
        WhitelistEntry("com.chinamworld.bocmbci", NotificationSourceCategory.BANK, "中国银行"),
        WhitelistEntry("com.android.bankabc", NotificationSourceCategory.BANK, "中国农业银行"),
        WhitelistEntry("com.bankcomm.Bankcomm", NotificationSourceCategory.BANK, "交通银行"),
        WhitelistEntry("com.yitong.mbank.psbc", NotificationSourceCategory.BANK, "中国邮政储蓄银行"),
        WhitelistEntry("cmb.pb", NotificationSourceCategory.BANK, "招商银行"),
        WhitelistEntry("com.cmbchina.ccd.pluto.cmbActivity", NotificationSourceCategory.BANK, "掌上生活"),
        WhitelistEntry("com.ecitic.bank.mobile", NotificationSourceCategory.BANK, "中信银行"),
        WhitelistEntry("com.cebbank.mobile.cemb", NotificationSourceCategory.BANK, "中国光大银行"),
        WhitelistEntry("com.cib.cibmb", NotificationSourceCategory.BANK, "兴业银行"),
        WhitelistEntry("com.pingan.paces.ccms", NotificationSourceCategory.BANK, "平安口袋银行"),
        WhitelistEntry("cn.com.spdb.mobilebank.per", NotificationSourceCategory.BANK, "浦发银行"),
        WhitelistEntry("cn.com.cmbc.newmbank", NotificationSourceCategory.BANK, "民生银行"),
        WhitelistEntry("com.cgbchina.xpt", NotificationSourceCategory.BANK, "发现精彩"),
        WhitelistEntry("com.cgb.mobilebank", NotificationSourceCategory.BANK, "广发银行"),
        WhitelistEntry("com.hxb.mobile.client", NotificationSourceCategory.BANK, "华夏银行"),
        WhitelistEntry("com.bosc.mobilebank", NotificationSourceCategory.BANK, "上海银行"),
        WhitelistEntry("com.bob.mobilebank", NotificationSourceCategory.BANK, "北京银行"),
        WhitelistEntry("com.nbbank", NotificationSourceCategory.BANK, "宁波银行"),
        WhitelistEntry("com.jsbc.mobile.bank", NotificationSourceCategory.BANK, "江苏银行"),
        WhitelistEntry("com.webank.wemoney", NotificationSourceCategory.BANK, "微众银行"),
        WhitelistEntry("com.mybank.android.phone", NotificationSourceCategory.BANK, "网商银行"),

        // 系统与常见国产手机短信 App
        WhitelistEntry("com.google.android.apps.messaging", NotificationSourceCategory.SMS, "Google 信息"),
        WhitelistEntry("com.android.mms", NotificationSourceCategory.SMS, "系统短信"),
        WhitelistEntry("com.android.messaging", NotificationSourceCategory.SMS, "系统信息"),
        WhitelistEntry("com.samsung.android.messaging", NotificationSourceCategory.SMS, "三星信息"),
        WhitelistEntry("com.miui.mms", NotificationSourceCategory.SMS, "小米短信"),
        WhitelistEntry("com.huawei.mms", NotificationSourceCategory.SMS, "华为信息"),
        WhitelistEntry("com.hihonor.mms", NotificationSourceCategory.SMS, "荣耀信息"),
        WhitelistEntry("com.coloros.mms", NotificationSourceCategory.SMS, "OPPO 信息"),
        WhitelistEntry("com.oplus.mms", NotificationSourceCategory.SMS, "OPlus 信息"),
        WhitelistEntry("com.oneplus.mms", NotificationSourceCategory.SMS, "一加信息"),
        WhitelistEntry("com.vivo.message", NotificationSourceCategory.SMS, "vivo 信息"),
        WhitelistEntry("com.meizu.mms", NotificationSourceCategory.SMS, "魅族信息"),
        WhitelistEntry("com.sonyericsson.conversations", NotificationSourceCategory.SMS, "索尼信息"),
        WhitelistEntry("com.motorola.messaging", NotificationSourceCategory.SMS, "摩托罗拉信息"),
        WhitelistEntry("com.lenovo.mms", NotificationSourceCategory.SMS, "联想信息"),
    )

    val entries: Map<String, WhitelistEntry> = entryList.associateBy { it.packageName }

    fun isWhitelisted(packageName: String?): Boolean =
        !packageName.isNullOrBlank() && entries.containsKey(packageName)

    fun classify(packageName: String?): NotificationSourceCategory? =
        if (packageName.isNullOrBlank()) null else entries[packageName]?.category

    fun findEntry(packageName: String?): WhitelistEntry? =
        if (packageName.isNullOrBlank()) null else entries[packageName]

    fun packagesFor(category: NotificationSourceCategory): Set<String> =
        entryList.asSequence()
            .filter { it.category == category }
            .map { it.packageName }
            .toSet()
}
