package io.github.twc528491.betterledger.ui.settings

import androidx.annotation.StringRes
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.ParseIgnoreReason
import io.github.twc528491.betterledger.domain.sensing.PrefilterRejectionReason
import io.github.twc528491.betterledger.sensing.SensingSetupIssue

/** 诊断页上各类枚举的可读文案（纯枚举到字符串资源的映射，不涉及任何通知内容）。 */

@StringRes
fun sourceCategoryLabel(category: NotificationSourceCategory): Int = when (category) {
    NotificationSourceCategory.WECHAT -> R.string.sensing_source_wechat
    NotificationSourceCategory.ALIPAY -> R.string.sensing_source_alipay
    NotificationSourceCategory.UNIONPAY -> R.string.sensing_source_unionpay
    NotificationSourceCategory.BANK -> R.string.sensing_source_bank
    NotificationSourceCategory.SMS -> R.string.sensing_source_sms
}

@StringRes
fun prefilterReasonLabel(reason: PrefilterRejectionReason): Int = when (reason) {
    PrefilterRejectionReason.NOT_WHITELISTED -> R.string.sensing_prefilter_not_whitelisted
    PrefilterRejectionReason.EMPTY_CONTENT -> R.string.sensing_prefilter_empty
    PrefilterRejectionReason.WECHAT_NON_PAYMENT_SOURCE -> R.string.sensing_prefilter_wechat_source
    PrefilterRejectionReason.WECHAT_CHAT_PATTERN -> R.string.sensing_prefilter_wechat_chat
    PrefilterRejectionReason.VERIFICATION_CODE -> R.string.sensing_prefilter_code
    PrefilterRejectionReason.NON_TRANSACTION_NOTICE -> R.string.sensing_prefilter_notice
    PrefilterRejectionReason.MISSING_AMOUNT -> R.string.sensing_prefilter_no_amount
    PrefilterRejectionReason.MISSING_TRANSACTION_KEYWORD -> R.string.sensing_prefilter_no_keyword
}

@StringRes
fun parseIgnoreReasonLabel(reason: ParseIgnoreReason): Int = when (reason) {
    ParseIgnoreReason.PREFILTER_REJECTED -> R.string.sensing_parse_prefilter
    ParseIgnoreReason.FAILED_TRANSACTION_NOTICE -> R.string.sensing_parse_failed_notice
    ParseIgnoreReason.NO_MATCHING_RULE -> R.string.sensing_parse_no_rule
    ParseIgnoreReason.INVALID_AMOUNT -> R.string.sensing_parse_invalid_amount
}

@StringRes
fun setupIssueShortLabel(issue: SensingSetupIssue): Int = when (issue) {
    SensingSetupIssue.LISTENER_ACCESS_MISSING -> R.string.set_auto_bookkeeping_issue_listener_access_short
    SensingSetupIssue.LISTENER_NOT_CONNECTED -> R.string.set_auto_bookkeeping_issue_not_connected_short
    SensingSetupIssue.POST_NOTIFICATIONS_MISSING -> R.string.set_auto_bookkeeping_issue_post_short
    SensingSetupIssue.PAYMENT_CHANNEL_BLOCKED -> R.string.set_auto_bookkeeping_issue_channel_blocked_short
    SensingSetupIssue.PAYMENT_BANNER_DISABLED -> R.string.set_auto_bookkeeping_issue_banner_disabled_short
}

@StringRes
fun setupIssueDetailLabel(issue: SensingSetupIssue): Int = when (issue) {
    SensingSetupIssue.LISTENER_ACCESS_MISSING -> R.string.set_auto_bookkeeping_issue_listener_access
    SensingSetupIssue.LISTENER_NOT_CONNECTED -> R.string.set_auto_bookkeeping_issue_not_connected
    SensingSetupIssue.POST_NOTIFICATIONS_MISSING -> R.string.set_auto_bookkeeping_issue_post
    SensingSetupIssue.PAYMENT_CHANNEL_BLOCKED -> R.string.set_auto_bookkeeping_issue_channel_blocked
    SensingSetupIssue.PAYMENT_BANNER_DISABLED -> R.string.set_auto_bookkeeping_issue_banner_disabled
}
