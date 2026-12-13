package io.github.twc528491.betterledger.sensing

import android.content.Context
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import java.util.Locale

/**
 * 将规范化 `channelKey` 格式化为用户可读的本地化渠道名称。
 */
object PaymentChannelLabels {

    fun displayName(context: Context, channelKey: String): String {
        val normalized = channelKey.trim().lowercase(Locale.ROOT)
        return when {
            normalized == ParsedPaymentEvent.CHANNEL_WECHAT_PAY ->
                context.getString(R.string.sensing_channel_wechat_pay)
            normalized == ParsedPaymentEvent.CHANNEL_WECHAT_LQT ->
                context.getString(R.string.sensing_channel_wechat_lqt)
            normalized == ParsedPaymentEvent.CHANNEL_ALIPAY ->
                context.getString(R.string.sensing_channel_alipay)
            normalized == ParsedPaymentEvent.CHANNEL_ALIPAY_YUEBAO ->
                context.getString(R.string.sensing_channel_alipay_yuebao)
            normalized == ParsedPaymentEvent.CHANNEL_UNIONPAY ->
                context.getString(R.string.sensing_channel_unionpay)
            normalized == ParsedPaymentEvent.CHANNEL_CREDIT_CARD ->
                context.getString(R.string.sensing_channel_credit_card)
            normalized == ParsedPaymentEvent.CHANNEL_BANK_SMS ->
                context.getString(R.string.sensing_channel_bank_sms)
            normalized == ParsedPaymentEvent.CHANNEL_BANK_APP ->
                context.getString(R.string.sensing_channel_bank_app)
            normalized.startsWith("bank_card_") -> {
                val last4 = normalized.removePrefix("bank_card_").trim()
                if (last4.isNotEmpty()) {
                    context.getString(R.string.sensing_channel_bank_card_last4, last4)
                } else {
                    context.getString(R.string.sensing_channel_bank_app)
                }
            }
            else -> context.getString(R.string.sensing_channel_other)
        }
    }
}
