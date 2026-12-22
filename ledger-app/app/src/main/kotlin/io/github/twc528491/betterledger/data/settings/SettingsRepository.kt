package io.github.twc528491.betterledger.data.settings

import android.content.Context
import io.github.twc528491.betterledger.data.StoredMessages
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** 主题模式：跟随系统 / 浅色 / 深色。 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * 主题色，与 [ThemeMode] 独立组合。按枚举名保存：已发布的名称不得更改，显示名与色值可以变
 * （1.0.0 起 OCEAN 为“钴蓝”、CLAY 为“柿橙”、GRAPHITE 为“纯墨”）。
 */
enum class ColorPalette {
    PINE, OCEAN, DUSK, ROSE, CLAY, GRAPHITE;

    companion object {
        val DEFAULT = OCEAN

        /** 没有保存过选择，或读到未知值（如降级后读到新版本写入的值）时用 [DEFAULT]。 */
        fun fromStored(name: String?): ColorPalette = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** 界面风格：线（默认）/ 面（实验，只影响首页、统计“构成”和资产）。按枚举名保存，已发布的名称不得更改。 */
enum class UiStyle {
    LINE, PLANE;

    companion object {
        val DEFAULT = LINE

        /** 没有保存过，或读到未知值时用 [DEFAULT]。 */
        fun fromStored(name: String?): UiStyle = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/**
 * App 设置（DataStore）。属于 App 设置，不参与备份与恢复。
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val CURRENT_LEDGER_ID = stringPreferencesKey("current_ledger_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COLOR_PALETTE = stringPreferencesKey("color_palette")
        val UI_STYLE = stringPreferencesKey("ui_style")
        val SECURITY_LOCK_ENABLED = booleanPreferencesKey("security_lock_enabled")
        val BACKUP_DIR_URI = stringPreferencesKey("backup_dir_uri")
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val LAST_USED_ACCOUNT_ID = stringPreferencesKey("last_used_account_id")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_BACKUP_WARNING = stringPreferencesKey("last_backup_warning")
        val AUTO_UPDATE_CHECK_ENABLED = booleanPreferencesKey("auto_update_check_enabled")
        val LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
        val IGNORED_UPDATE_VERSION_CODE = intPreferencesKey("ignored_update_version_code")
        val AUTO_BOOKKEEPING_ENABLED = booleanPreferencesKey("auto_bookkeeping_enabled")
        val NOTIFICATION_SAMPLING_ENABLED = booleanPreferencesKey("notification_sampling_enabled")
        val AUTO_BOOKKEEPING_HINT_DISMISSED = booleanPreferencesKey("auto_bookkeeping_hint_dismissed")
        val PAYMENT_BANNER_DELAY_SECONDS = intPreferencesKey("payment_banner_delay_seconds")
        val PAYMENT_CAPSULE_ENABLED = booleanPreferencesKey("payment_capsule_enabled")
    }

    val currentLedgerId: Flow<String?> =
        context.dataStore.data.map { it[Keys.CURRENT_LEDGER_ID] }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "SYSTEM") }
            .getOrDefault(ThemeMode.SYSTEM)
    }

    val colorPalette: Flow<ColorPalette> = context.dataStore.data.map { prefs ->
        ColorPalette.fromStored(prefs[Keys.COLOR_PALETTE])
    }

    val uiStyle: Flow<UiStyle> = context.dataStore.data.map { UiStyle.fromStored(it[Keys.UI_STYLE]) }

    val securityLockEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.SECURITY_LOCK_ENABLED] ?: false }

    val backupDirUri: Flow<String?> =
        context.dataStore.data.map { it[Keys.BACKUP_DIR_URI] }

    /** 自动备份默认开启（默认目录无需授权）；用户关闭过则保持关闭。 */
    val autoBackupEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.AUTO_BACKUP_ENABLED] ?: true }

    val lastUsedAccountId: Flow<String?> =
        context.dataStore.data.map { it[Keys.LAST_USED_ACCOUNT_ID] }

    /** 最近一次成功写入备份（自动或立即备份）的时间；从未备份为 null。 */
    val lastBackupAt: Flow<Long?> =
        context.dataStore.data.map { it[Keys.LAST_BACKUP_AT] }

    /** 最近一次备份的警告 / 失败说明（如自定义文件夹不可用已改存默认目录）；正常时为 null。 */
    /**
     * 最近一次备份警告，已按当前应用语言解析（存储的是 [StoredMessages] 代码；旧版中文原文原样显示）。
     * 切换语言会重建界面并重新收集，因此总是显示当前语言。
     */
    val lastBackupWarning: Flow<String?> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.LAST_BACKUP_WARNING]?.let { StoredMessages.describe(context, it) }
        }

    /** 自动检查更新默认关闭（零静默联网）；仅在用户主动开启后才周期请求 GitHub Releases。 */
    val autoUpdateCheckEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.AUTO_UPDATE_CHECK_ENABLED] ?: false }

    /** 最近一次成功完成更新检查的时间戳（毫秒）；从未检查为 null。 */
    val lastUpdateCheckAt: Flow<Long?> =
        context.dataStore.data.map { it[Keys.LAST_UPDATE_CHECK_AT] }

    /** 用户选择跳过的更新版本号（versionCode）；未跳过为 null。 */
    val ignoredUpdateVersionCode: Flow<Int?> =
        context.dataStore.data.map { it[Keys.IGNORED_UPDATE_VERSION_CODE] }

    /** 自动记账支付感应开关（默认关闭，阶段 3 接管实时解析通知）。 */
    val autoBookkeepingEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.AUTO_BOOKKEEPING_ENABLED] ?: false }

    /** 本机通知采样模式开关（默认关闭；正式模式下绝不落盘原始通知文本）。 */
    val notificationSamplingEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.NOTIFICATION_SAMPLING_ENABLED] ?: false }

    /** 首页「已授权通知使用权但实时记账未开启」提示卡片是否被用户点掉（默认显示）。 */
    val autoBookkeepingHintDismissed: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.AUTO_BOOKKEEPING_HINT_DISMISSED] ?: false }

    /**
     * 识别到付款后，延迟多少秒再弹出「待确认账单」横幅（0 / 2 / 4 / 6，默认 4）。
     * 微信等支付 App 的自家横幅会在同一瞬间弹出并盖住本应用的提醒，稍等片刻再弹即可错开；
     * 识别与写入待确认收件箱仍然立即发生，只推迟横幅。读取到不在选项内的值时回退默认值。
     */
    val paymentBannerDelaySeconds: Flow<Int> =
        context.dataStore.data.map { normalizeBannerDelay(it[Keys.PAYMENT_BANNER_DELAY_SECONDS]) }

    /** 付款后用悬浮胶囊提醒（默认关闭；还需要系统的“显示悬浮窗”权限，没有时仍用通知）。 */
    val paymentCapsuleEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.PAYMENT_CAPSULE_ENABLED] ?: false }

    suspend fun setCurrentLedgerId(id: String?) {
        context.dataStore.edit { if (id == null) it.remove(Keys.CURRENT_LEDGER_ID) else it[Keys.CURRENT_LEDGER_ID] = id }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setColorPalette(palette: ColorPalette) {
        context.dataStore.edit { it[Keys.COLOR_PALETTE] = palette.name }
    }

    suspend fun setUiStyle(style: UiStyle) {
        context.dataStore.edit { it[Keys.UI_STYLE] = style.name }
    }

    suspend fun setSecurityLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SECURITY_LOCK_ENABLED] = enabled }
    }

    suspend fun setBackupDirUri(uri: String?) {
        context.dataStore.edit { if (uri == null) it.remove(Keys.BACKUP_DIR_URI) else it[Keys.BACKUP_DIR_URI] = uri }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BACKUP_ENABLED] = enabled }
    }

    suspend fun setLastUsedAccountId(id: String?) {
        context.dataStore.edit { if (id == null) it.remove(Keys.LAST_USED_ACCOUNT_ID) else it[Keys.LAST_USED_ACCOUNT_ID] = id }
    }

    /**
     * 记录一次备份结果：[succeededAt] 非空时更新最近备份时间；[warning] 为 null 时清除警告。
     * [warning] 应为 [StoredMessages.encode] 生成的代码，显示时再按当前语言解析。
     */
    suspend fun recordBackupResult(succeededAt: Long?, warning: String?) {
        context.dataStore.edit {
            if (succeededAt != null) it[Keys.LAST_BACKUP_AT] = succeededAt
            if (warning == null) it.remove(Keys.LAST_BACKUP_WARNING) else it[Keys.LAST_BACKUP_WARNING] = warning
        }
    }

    suspend fun setAutoUpdateCheckEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_UPDATE_CHECK_ENABLED] = enabled }
    }

    suspend fun setLastUpdateCheckAt(timestampMillis: Long) {
        context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_AT] = timestampMillis }
    }

    suspend fun setIgnoredUpdateVersionCode(versionCode: Int?) {
        context.dataStore.edit {
            if (versionCode == null) {
                it.remove(Keys.IGNORED_UPDATE_VERSION_CODE)
            } else {
                it[Keys.IGNORED_UPDATE_VERSION_CODE] = versionCode
            }
        }
    }

    suspend fun setAutoBookkeepingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BOOKKEEPING_ENABLED] = enabled }
    }

    suspend fun setNotificationSamplingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATION_SAMPLING_ENABLED] = enabled }
    }

    suspend fun setAutoBookkeepingHintDismissed(dismissed: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BOOKKEEPING_HINT_DISMISSED] = dismissed }
    }

    suspend fun setPaymentBannerDelaySeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.PAYMENT_BANNER_DELAY_SECONDS] = normalizeBannerDelay(seconds) }
    }

    suspend fun setPaymentCapsuleEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PAYMENT_CAPSULE_ENABLED] = enabled }
    }

    companion object {
        /** 横幅弹出延迟可选项（秒）。 */
        val BANNER_DELAY_CHOICES: List<Int> = listOf(0, 2, 4, 6)
        const val DEFAULT_BANNER_DELAY_SECONDS = 4

        /** 不在可选项内（含未设置）一律回退默认值。 */
        fun normalizeBannerDelay(value: Int?): Int =
            if (value != null && value in BANNER_DELAY_CHOICES) value else DEFAULT_BANNER_DELAY_SECONDS
    }
}
