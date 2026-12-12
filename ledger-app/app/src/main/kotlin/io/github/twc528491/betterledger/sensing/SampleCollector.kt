package io.github.twc528491.betterledger.sensing

import android.content.Context
import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.RawPaymentSignal
import io.github.twc528491.betterledger.domain.sensing.SampleSanitizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * 落盘与导出的单条脱敏通知样本。
 * 刻意不包含 `notificationKey`，避免泄露微信内部 ID 等标识。
 */
@Serializable
data class CapturedNotificationSample(
    val id: String,
    val capturedAt: Long,
    val postTime: Long,
    val packageName: String,
    val sourceCategory: NotificationSourceCategory,
    val channelId: String? = null,
    val title: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val sourceTag: String? = null,
)

/**
 * 样本导出 JSON 外壳结构（供用户勾选后导出给阶段 3 编写真实解析规则）。
 */
@Serializable
data class SanitizedSampleExport(
    val formatVersion: Int = EXPORT_FORMAT_VERSION,
    val exportedAt: Long,
    val appVersion: String = "",
    val sanitized: Boolean = true,
    val sampleCount: Int,
    val samples: List<CapturedNotificationSample>,
) {
    companion object {
        const val EXPORT_FORMAT_VERSION = 1
    }
}

@Serializable
private data class SampleStorePayload(
    val formatVersion: Int = 1,
    val samples: List<CapturedNotificationSample> = emptyList(),
)

/**
 * 通知样本私有采集器：
 * - 存储在应用私有目录（`filesDir/notification_samples`，配合 `allowBackup="false"`）；
 * - 自动执行过期清理：仅保留最近 7 天且最多 200 条记录；
 * - 写入前即执行 [SampleSanitizer] 脱敏，导出前再次幂等脱敏，杜绝原始敏感信息落盘或外泄；
 * - 提供 [samples] `StateFlow` 与线程安全的增删查清/按勾选导出接口，便于阶段 2B 接入 UI。
 */
class SampleCollector(
    private val storageDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private val lock = Any()
    private val storageFile: File get() = File(storageDir, STORE_FILE_NAME)

    private val _samples = MutableStateFlow<List<CapturedNotificationSample>>(emptyList())
    val samples: StateFlow<List<CapturedNotificationSample>> = _samples.asStateFlow()

    init {
        synchronized(lock) {
            val loaded = loadFromDiskLocked()
            val pruned = pruneList(loaded, clock())
            if (pruned.size != loaded.size) {
                persistToDiskLocked(pruned)
            }
            _samples.value = pruned
        }
    }

    /**
     * 记录一条通过预过滤的动账样本（写入前默认脱敏，并自动执行 7 天 / 200 条清理）。
     */
    fun record(
        signal: RawPaymentSignal,
        category: NotificationSourceCategory,
    ): CapturedNotificationSample = synchronized(lock) {
        val now = clock()
        val sanitized = SampleSanitizer.sanitize(signal)
        val entry = CapturedNotificationSample(
            id = idGenerator(),
            capturedAt = now,
            postTime = sanitized.postTime,
            packageName = sanitized.packageName,
            sourceCategory = category,
            channelId = sanitized.channelId,
            title = sanitized.title,
            text = sanitized.text,
            bigText = sanitized.bigText,
            subText = sanitized.subText,
            sourceTag = sanitized.sourceTag,
        )
        val current = loadFromDiskLocked()
        val updated = pruneList(listOf(entry) + current, now)
        persistToDiskLocked(updated)
        _samples.value = updated
        entry
    }

    /**
     * 列出当前所有未过期样本（按采集时间倒序，并同步触发过期清理）。
     */
    fun listSamples(): List<CapturedNotificationSample> = synchronized(lock) {
        val now = clock()
        val loaded = loadFromDiskLocked()
        val pruned = pruneList(loaded, now)
        if (pruned.size != loaded.size) {
            persistToDiskLocked(pruned)
        }
        _samples.value = pruned
        pruned
    }

    /**
     * 删除指定单条样本；返回是否命中并删除。
     */
    fun deleteById(id: String): Boolean = deleteByIds(listOf(id)) > 0

    /**
     * 批量删除指定 ID 列表对应的样本，返回实际删除条数。
     */
    fun deleteByIds(ids: Collection<String>): Int = synchronized(lock) {
        if (ids.isEmpty()) return 0
        val idSet = ids.toSet()
        val now = clock()
        val loaded = pruneList(loadFromDiskLocked(), now)
        val remaining = loaded.filterNot { it.id in idSet }
        val removed = loaded.size - remaining.size
        if (removed > 0 || remaining.size != _samples.value.size) {
            persistToDiskLocked(remaining)
            _samples.value = remaining
        }
        removed
    }

    /**
     * 一键清空全部样本并移除本地存储文件。
     */
    fun clearAll() = synchronized(lock) {
        if (storageFile.exists()) {
            storageFile.delete()
        }
        val tmpFile = File(storageDir, "$STORE_FILE_NAME.tmp")
        if (tmpFile.exists()) {
            tmpFile.delete()
        }
        _samples.value = emptyList()
    }

    /**
     * 手动执行一次 7 天过期与 200 条上限裁剪，返回被清理的条数。
     */
    fun pruneExpired(): Int = synchronized(lock) {
        val now = clock()
        val loaded = loadFromDiskLocked()
        val pruned = pruneList(loaded, now)
        val removed = loaded.size - pruned.size
        if (removed > 0) {
            persistToDiskLocked(pruned)
        }
        _samples.value = pruned
        removed
    }

    /**
     * 按用户勾选的样本 ID 列表导出脱敏 JSON。
     * 导出前先执行过期清理，并对每条样本字段再次执行幂等 [SampleSanitizer] 脱敏。
     */
    fun exportSanitizedJson(
        selectedIds: Collection<String>,
        appVersion: String = "",
    ): String = synchronized(lock) {
        val now = clock()
        val loaded = loadFromDiskLocked()
        val activeSamples = pruneList(loaded, now)
        if (activeSamples.size != loaded.size) {
            persistToDiskLocked(activeSamples)
        }
        _samples.value = activeSamples

        val idSet = selectedIds.toSet()
        val chosen = activeSamples
            .filter { it.id in idSet }
            .map { sanitizeSample(it) }

        val export = SanitizedSampleExport(
            exportedAt = now,
            appVersion = appVersion,
            sanitized = true,
            sampleCount = chosen.size,
            samples = chosen,
        )
        exportJson.encodeToString(export)
    }

    private fun pruneList(
        items: List<CapturedNotificationSample>,
        now: Long,
    ): List<CapturedNotificationSample> {
        val cutoff = now - MAX_RETENTION_MILLIS
        return items
            .filter { it.capturedAt >= cutoff }
            .sortedByDescending { it.capturedAt }
            .take(MAX_SAMPLE_COUNT)
    }

    private fun sanitizeSample(sample: CapturedNotificationSample): CapturedNotificationSample =
        sample.copy(
            title = SampleSanitizer.sanitizeText(sample.title),
            text = SampleSanitizer.sanitizeText(sample.text),
            bigText = SampleSanitizer.sanitizeText(sample.bigText),
            subText = SampleSanitizer.sanitizeText(sample.subText),
            sourceTag = SampleSanitizer.sanitizeText(sample.sourceTag),
        )

    private fun loadFromDiskLocked(): List<CapturedNotificationSample> {
        val file = storageFile
        if (!file.exists()) return emptyList()
        return runCatching {
            val content = file.readText(Charsets.UTF_8)
            if (content.isBlank()) {
                emptyList()
            } else {
                storeJson.decodeFromString<SampleStorePayload>(content).samples
            }
        }.getOrDefault(emptyList())
    }

    private fun persistToDiskLocked(items: List<CapturedNotificationSample>) {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        val payload = SampleStorePayload(samples = items)
        val encoded = storeJson.encodeToString(payload)
        val tmpFile = File(storageDir, "$STORE_FILE_NAME.tmp")
        tmpFile.writeText(encoded, Charsets.UTF_8)
        if (!tmpFile.renameTo(storageFile)) {
            tmpFile.copyTo(storageFile, overwrite = true)
            tmpFile.delete()
        }
    }

    companion object {
        const val DEFAULT_DIR_NAME = "notification_samples"
        const val STORE_FILE_NAME = "samples.json"
        const val MAX_RETENTION_DAYS = 7L
        const val MAX_RETENTION_MILLIS = MAX_RETENTION_DAYS * 24L * 60L * 60L * 1000L
        const val MAX_SAMPLE_COUNT = 200

        private val storeJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        private val exportJson = Json {
            prettyPrint = true
            encodeDefaults = true
        }

        fun fromContext(context: Context): SampleCollector =
            SampleCollector(File(context.applicationContext.filesDir, DEFAULT_DIR_NAME))
    }
}
