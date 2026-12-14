package io.github.twc528491.betterledger.domain.sensing

import io.github.twc528491.betterledger.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 真实通知格式回归：样本来自公开的开源记账 / 收款监听项目、文档与 Issue 中公布的通知文本
 * （来源写在每条样本的 `source` 里；标 `hypothetical` 的是按已知规律构造的假设样本）。
 * 其中的姓名、卡尾号、商户名均为公开资料里的示例占位，不含任何真实个人信息。
 *
 * 每条样本同时断言「应被拒绝（及原因）」或「应被识别（方向、金额、渠道，必要时商户）」，
 * 这样以后调整预过滤或解析规则时，不会让真机上常见的格式悄悄退步。
 *
 * 已知未覆盖（只汇报、本版不处理）：微信只有「微信支付凭证」没有金额的通知；
 * 支付宝「收钱码 xx 通过扫码向你付款」会被判成支出；工行短信商户名带「消费支付宝-」前缀。
 */
class RealWorldFormatRegressionTest {

    private object Unchecked

    private sealed interface Expect
    private data class Parsed(
        val type: TransactionType,
        val amount: Long,
        val channel: String,
        val refund: Boolean = false,
        /** 默认不检查商户名；传 null 表示必须没有商户，传字符串表示清洗后商户名必须相等。 */
        val merchant: Any? = Unchecked,
    ) : Expect

    private data class Rejected(val reason: PrefilterRejectionReason) : Expect

    private data class Sample(
        val id: String,
        val source: String,
        val pkg: String,
        val title: String?,
        val text: String?,
        val expect: Expect,
        val bigText: String? = null,
        val subText: String? = null,
    )

    private val WX = "com.tencent.mm"
    private val ALI = "com.eg.android.AlipayGphone"
    private val UP = "com.unionpay"
    private val MMS = "com.android.mms"
    private val GMSG = "com.google.android.apps.messaging"

    private val EXP = TransactionType.EXPENSE
    private val INC = TransactionType.INCOME

    private val samples = listOf(
        // ---------------- 微信 ----------------
        Sample("W01", "zen-do device log", WX, "微信支付", "[3条]微信支付: 已支付¥22.00", Parsed(EXP, 2200, "wechat_pay")),
        Sample("W02", "ControlECO real 2026-10", WX, "微信支付", "已支付¥12.80", Parsed(EXP, 1280, "wechat_pay"), bigText = " ；"),
        Sample("W03", "ControlECO real 2026-10-22", WX, "微信支付", "[11条]微信支付: 已扣费¥6.50", Parsed(EXP, 650, "wechat_pay")),
        Sample("W04", "budgetApp realFormat WeChat 8.0.76", WX, "微信支付", "[3条]微信支付：已支付￥0.01", Parsed(EXP, 1, "wechat_pay")),
        Sample("W05", "budgetApp realFormat", WX, "微信支付", "微信支付：已支付￥2.00", Parsed(EXP, 200, "wechat_pay")),
        Sample("W06", "ControlECO real (amountless refund)", WX, "微信支付", "[2条]微信支付: 退款到账通知", Rejected(PrefilterRejectionReason.MISSING_AMOUNT)),
        Sample("W07", "cnblogs ieinstein", WX, "微信支付", "微信支付收款0.01元(朋友到店)", Parsed(INC, 1, "wechat_pay")),
        Sample("W08", "cnblogs ieinstein", WX, "微信支付", "[4条]微信支付: 微信支付收款1.01元(朋友到店)", Parsed(INC, 101, "wechat_pay")),
        Sample("W09", "vmq-ksu-listener", WX, "微信支付", "[4条]微信支付: 个人收款码到账¥1.00", Parsed(INC, 100, "wechat_pay")),
        Sample("W10", "vmq-ksu-listener screenshot", WX, "微信支付", "[2条]微信支付: 二维码赞赏到账1.00元", Parsed(INC, 100, "wechat_pay")),
        Sample("W11", "ControlECO", WX, "微信支付", "微信支付收款0.01元（朋友到账）", Parsed(INC, 1, "wechat_pay")),
        Sample("W12", "vmqApk titles", WX, "微信收款助手", "微信支付收款1.50元", Parsed(INC, 150, "wechat_pay")),
        Sample("W13", "vmqApk titles", WX, "微信收款商业版", "成功收款¥50.00", Parsed(INC, 5000, "wechat_pay")),
        Sample("W14", "ControlECO hardening (grouped, no amount)", WX, "微信支付", "[2条]微信支付: 已支付", Rejected(PrefilterRejectionReason.MISSING_AMOUNT)),
        Sample("W15", "Moneytask doc (title=template)", WX, "已支付¥42.10", "使用招商银行信用卡(1356)支付￥42.10", Rejected(PrefilterRejectionReason.WECHAT_NON_PAYMENT_SOURCE)),
        Sample(
            "W16", "Moneytask doc bank official account", WX, "招商银行信用卡",
            "交易时间：尾号1356信用卡\n交易类型：消费\n交易金额：42.10人民币\n交易商户：财付通-美团平台商户\n可用额度：￥58497.69",
            Rejected(PrefilterRejectionReason.WECHAT_NON_PAYMENT_SOURCE),
        ),
        Sample("W17", "hypothetical: 折叠/合并后标题显示为「微信」", WX, "微信", "微信支付: 已支付¥22.00", Parsed(EXP, 2200, "wechat_pay")),
        Sample("W17b", "hypothetical: 折叠标题 + 条数前缀", WX, "微信", "[3条]微信支付: 已支付¥22.00", Parsed(EXP, 2200, "wechat_pay")),
        Sample("W17c", "hypothetical: 折叠标题 + 微信收款商业版", WX, "微信", "微信收款商业版: 成功收款¥50.00", Parsed(INC, 5000, "wechat_pay")),
        Sample("W18", "hypothetical: 关闭「通知显示消息详情」", WX, "微信", "你收到了一条消息", Rejected(PrefilterRejectionReason.WECHAT_NON_PAYMENT_SOURCE)),
        Sample("W19", "hypothetical: 聊天里提到付款", WX, "张三", "[2条]张三: 我已支付¥20.00", Rejected(PrefilterRejectionReason.WECHAT_NON_PAYMENT_SOURCE)),
        Sample("W19b", "hypothetical: 标题为「微信」的普通聊天", WX, "微信", "[2条]张三: 我已支付¥20.00", Rejected(PrefilterRejectionReason.WECHAT_NON_PAYMENT_SOURCE)),
        Sample("W20", "hypothetical: 群成员伪装标题「微信支付」", WX, "微信支付", "[2条]李四: 已支付¥20.00", Rejected(PrefilterRejectionReason.WECHAT_CHAT_PATTERN)),
        Sample("W21", "ControlECO real promo tail", WX, "微信支付", "已支付¥12.80，满620元消费立减", Parsed(EXP, 1280, "wechat_pay")),
        Sample("W22", "toki2021 real grouped spaced", WX, "微信支付", "[2条] 微信支付: 已支付¥8.00", Parsed(EXP, 800, "wechat_pay")),
        Sample("W23", "ControlECO variant fullwidth brackets", WX, "微信支付", "［11条］微信支付: 已扣费¥6.50", Parsed(EXP, 650, "wechat_pay")),
        Sample("W24", "ControlECO variant [N条消息]", WX, "微信支付", "[11条消息] 微信支付: 已扣费¥6.50", Parsed(EXP, 650, "wechat_pay")),
        Sample("W25", "hypothetical: 服务通知小程序", WX, "服务通知", "[2条]服务通知: 支付成功通知", Rejected(PrefilterRejectionReason.MISSING_AMOUNT)),

        // ---------------- 支付宝 ----------------
        Sample("A01", "ControlECO real 2026-11-05", ALI, "交易提醒", "交易提醒 你有一笔52.00元的支出，点击领取9个支付宝积分。", Parsed(EXP, 5200, "alipay")),
        Sample("A02", "toki2021 真机样本", ALI, "交易提醒", "你有一笔1.87元的支出，点击领取10个支付宝积分。", Parsed(EXP, 187, "alipay")),
        Sample("A03", "ControlECO real 2026-10", ALI, "交易提醒", "你有一笔0.01元的支出，领1元生活缴费红包。", Parsed(EXP, 1, "alipay")),
        Sample("A04", "money-note real", ALI, "交易提醒", "你有一笔24.84元的支出，领立减1.08元权益。", Parsed(EXP, 2484, "alipay")),
        Sample(
            "A05", "ControlECO real 2026-10-11", ALI, "交易提醒",
            "你在浙江某便利网络科技有限公司有一笔2.98元的免密/自动扣款支付，点击领取6个支付宝积分。",
            Parsed(EXP, 298, "alipay", merchant = "浙江某便利网络科技有限公司"),
        ),
        Sample("A06", "nishuo65 真实抓包", ALI, "交易提醒", "你有一笔0.01元的支出，点击查看详情。", Parsed(EXP, 1, "alipay")),
        Sample("A07", "iJi huabei", ALI, "交易提醒", "你有一笔48.10元的支出，点击领取5个支付宝积分。使用花呗支付，更多优惠尽在支付宝", Parsed(EXP, 4810, "alipay")),
        Sample("A08", "ControlECO real refund", ALI, "退款提醒", "你收到一笔14.90元退款，点此查看账单详情！", Parsed(INC, 1490, "alipay", refund = true)),
        Sample("A10", "vmq-ksu-listener", ALI, "成功收款0.10元", "已转入余额", Parsed(INC, 10, "alipay")),
        Sample("A11", "cnblogs ieinstein", ALI, "支付宝通知", "支付宝成功收款1.00元。", Parsed(INC, 100, "alipay")),
        Sample("A12", "DykiSensei comment", ALI, "付款成功", "付款成功￥3.00 (AB)湖北武汉某某服装城美宜佳", Parsed(EXP, 300, "alipay")),
        Sample("A13", "zouyahui comment", ALI, "交易提醒", "你有一笔660.00元的支出，点击领取40个支付宝积分。", Parsed(EXP, 66000, "alipay")),
        Sample("A14", "code-runner-xx", ALI, "交易提醒", "你有一笔5.30元的支出，点击领取10个支付宝积分。", Parsed(EXP, 530, "alipay")),
        // 纯营销 / 失败通知仍必须拒绝
        Sample("A90", "hypothetical: 纯营销", ALI, "支付宝", "点击领取10元红包，立即抢购限时特惠", Rejected(PrefilterRejectionReason.NON_TRANSACTION_NOTICE)),
        Sample("A91", "hypothetical: 营销里带「支付成功后」", ALI, "支付宝", "支付成功后领取10元红包，点击领取", Rejected(PrefilterRejectionReason.NON_TRANSACTION_NOTICE)),
        Sample("A92", "hypothetical: 扣款失败", ALI, "交易提醒", "你有一笔18.00元的免密/自动扣款支付失败，点击查看详情", Rejected(PrefilterRejectionReason.NON_TRANSACTION_NOTICE)),
        Sample("A93", "hypothetical: 余额不足", ALI, "交易提醒", "你有一笔18.00元的支出，余额不足，点击领取积分", Rejected(PrefilterRejectionReason.NON_TRANSACTION_NOTICE)),

        // ---------------- 云闪付 ----------------
        Sample("U01", "Moneytask doc real", UP, "支付助手：付款成功", "您尾号为9412的银行卡于10日12时12分消费3895.55元", Parsed(EXP, 389555, "unionpay")),
        Sample("U02", "ControlECO (unverified)", UP, "云闪付", "您的尾号1234的账户于10月04日17:33成功入账100.00元，可用余额200.00元", Parsed(INC, 10000, "unionpay")),

        // ---------------- 银行 App ----------------
        Sample("B01", "AutoRuleSubmit #827 (CCB app)", "com.chinamworld.main", "动账提醒", "您尾号0464的储蓄账户11月7日7时42分支出人民币1.24元。点击查看>>", Parsed(EXP, 124, "bank_card_0464")),
        Sample("B02", "zen-do device log (CMB app)", "cmb.pb", "招商银行", "信用卡通知：您尾号2401的招行信用卡消费22.00人民币。", Parsed(EXP, 2200, "bank_card_2401")),
        Sample(
            "B03", "Moneytask doc (掌上生活)", "com.cmbchina.ccd.pluto.cmbActivity", "交易提醒",
            "您在财付通-美团平台商户有一笔42.10人民币的消费已成功，点击查看详情【0元抽手机 11.11巅峰盛典】",
            Parsed(EXP, 4210, "bank_cmb", merchant = "美团平台商户"),
        ),
        Sample(
            "B04", "Moneytask doc (掌上生活)", "com.cmbchina.ccd.pluto.cmbActivity", "交易提醒",
            "您在支付宝-北京某某科技发展有限公司有一笔48.10人民币的消费已成功，点击查看详情",
            Parsed(EXP, 4810, "bank_cmb", merchant = "北京某某科技发展有限公司"),
        ),
        Sample(
            "B05", "ControlECO real / AutoRuleSubmit #839", "cmb.pb", "招商银行",
            "您账户2532于11月25日11:08在【财付通-微信支付-微信转账】发生快捷支付扣款，人民币200.00",
            Parsed(EXP, 20000, "bank_card_2532", merchant = null),
        ),
        Sample("B06", "AutoRuleSubmit #839", "cmb.pb", "招商银行", "信用卡通知：您尾号0000的招行信用卡网上交易30.00美元。", Parsed(EXP, 3000, "bank_card_0000")),
        Sample(
            "B07", "AutoRuleSubmit #839", "cmb.pb", "招商银行",
            "您的招商银行储蓄卡0000于11月25日09:58，在某基金-某货币E一网通支付人民币100.00元，订单号20261125000001。",
            Parsed(EXP, 10000, "bank_card_0000", merchant = "某基金-某货币E一网通"),
        ),
        Sample("B08", "AutoRuleSubmit #839", "cmb.pb", "招商银行", "您尾号0000的招行账户收入人民币1000.00", Parsed(INC, 100000, "bank_card_0000")),
        Sample("B09", "AutoRuleSubmit #839", "cmb.pb", "招商银行", "信用卡通知：您尾号0000信用卡2026-10-26的退款人民币60.12元已入账。", Parsed(INC, 6012, "bank_card_0000", refund = true)),
        Sample("B10", "AutoRuleSubmit #839", "cmb.pb", "招商银行", "您尾号0000的招行账户扣款人民币100.00元", Parsed(EXP, 10000, "bank_card_0000")),

        // ---------------- 银行短信 ----------------
        Sample("S01", "zenmoney ICBC", MMS, "95588", "您尾号1740卡9月22日23:14快捷支付支出(消费支付宝-张三)10元，余额2,826.63元。【工商银行】", Parsed(EXP, 1000, "bank_card_1740")),
        Sample("S02", "ControlECO real ICBC 2026-10-27", GMSG, "95588", "您尾号1234卡10月27日09:35支出(消费支付宝-上海盒马网络科技有限公司)36.40元，余额7.62元。【工商银行】", Parsed(EXP, 3640, "bank_card_1234")),
        Sample("S03", "zenmoney ABC", MMS, "95599", "【中国农业银行】您尾号6776账户09月06日18:08完成支付宝交易人民币-19.80，余额26053.49。", Parsed(EXP, 1980, "bank_card_6776", merchant = null)),
        Sample("S04", "lwinter111 ABC", MMS, "95599", "【中国农业银行】您尾号1876账户08月10日09:37完成微信支付交易人民币-100.00，余额378.71，详见掌银。", Parsed(EXP, 10000, "bank_card_1876", merchant = null)),
        Sample("S05", "AikenH ABC income", MMS, "95599", "【中国农业银行】张三于01月22日17:03向您尾号2222账户完成转存交易人民币100.00，余额2100.00。", Parsed(INC, 10000, "bank_card_2222")),
        Sample("S06", "AikenH BOC", MMS, "95566", "您的借记卡账户8811，于01月12日网上支付支取人民币12.50元,交易后余额328.67【中国银行】", Parsed(EXP, 1250, "bank_card_8811")),
        Sample("S07", "AikenH BOC no 元", MMS, "95566", "您的借记卡账户8811，于01月20日网上支付支取人民币22.95,交易后余额305.72【中国银行】", Parsed(EXP, 2295, "bank_card_8811")),
        Sample("S08", "AikenH BOC income", MMS, "95566", "您的借记卡账户8811，于11月08日网上支付收入人民币10.98元,交易后余额341.17【中国银行】", Parsed(INC, 1098, "bank_card_8811")),
        Sample("S09", "lylzmm CCB", MMS, "95533", "您尾号3360的储蓄卡7月5日0时54分消费支出人民币29.90元,活期余额12321.82元。[建设银行]", Parsed(EXP, 2990, "bank_card_3360")),
        Sample("S10", "ddf-common BOCOM template", MMS, "95559", "您尾号1234的卡于11月12日12:30网络支付转出88.00元,交易后余额为100.00元。【交通银行】", Parsed(EXP, 8800, "bank_card_1234")),
        Sample(
            "S11", "AutoRuleSubmit #839 CMB", MMS, "95555",
            "【招商银行】您账户0000于11月25日18:24在【支付宝-支付宝-消费-某商户B】发生快捷支付扣款，人民币8.50",
            Parsed(EXP, 850, "bank_card_0000", merchant = "某商户B"),
        ),
        Sample("S12", "zenmoney ICBC ATM", MMS, "95588", "您尾号1740卡9月20日10:15ATM收入(现存)3,000元，余额3,006元。【工商银行】", Parsed(INC, 300000, "bank_card_1740")),
        Sample("S13", "CCB transfer (heart5 doc)", MMS, "95533", "您尾号7939的储蓄卡11月12日13时45分向张三跨行转出支出人民币100.00元,活期余额1,234.00元。[建设银行]", Parsed(EXP, 10000, "bank_card_7939")),
    )

    @Test
    fun `真实通知格式样本全部按预期被拒绝或识别`() {
        val failures = mutableListOf<String>()
        for (s in samples) {
            val signal = RawPaymentSignal(
                packageName = s.pkg,
                title = s.title,
                text = s.text,
                bigText = s.bigText,
                subText = s.subText,
                postTime = 1_765_000_000_000L,
                notificationKey = "0|${s.pkg}|1|null|10000",
            )
            val result = PaymentParser.Default.parse(signal)
            val problem: String? = when (val expect = s.expect) {
                is Rejected -> when {
                    result !is PaymentParseResult.Ignored -> "应被拒绝 ${expect.reason}，实际被识别"
                    result.prefilterReason != expect.reason -> "拒绝原因应为 ${expect.reason}，实际 ${result.prefilterReason}/${result.reason}"
                    else -> null
                }
                is Parsed -> when (result) {
                    is PaymentParseResult.Ignored -> "应被识别，实际被忽略 ${result.reason}/${result.prefilterReason}"
                    is PaymentParseResult.Parsed -> {
                        val e = result.event
                        buildList {
                            if (e.type != expect.type) add("方向 ${e.type}≠${expect.type}")
                            if (e.amount != expect.amount) add("金额 ${e.amount}≠${expect.amount}")
                            if (e.channelKey != expect.channel) add("渠道 ${e.channelKey}≠${expect.channel}")
                            if (e.isRefund != expect.refund) add("退款标记 ${e.isRefund}≠${expect.refund}")
                            if (expect.merchant !== Unchecked && e.cleanedMerchant != expect.merchant) {
                                add("商户 ${e.cleanedMerchant}≠${expect.merchant}")
                            }
                        }.takeIf { it.isNotEmpty() }?.joinToString("；")
                    }
                }
            }
            if (problem != null) failures += "${s.id}[${s.source}]: $problem"
        }
        assertTrue("真实格式回归失败 ${failures.size} 条:\n${failures.joinToString("\n")}", failures.isEmpty())
        // 样本规模护栏，避免有人误删大量样本
        assertTrue(samples.size >= 60)
        assertEquals(samples.size, samples.map { it.id }.toSet().size)
    }
}
