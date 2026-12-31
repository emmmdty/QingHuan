package com.tuanji.bookkeeping.data.repository

import android.content.Context
import com.tuanji.bookkeeping.data.security.KeystoreCrypto
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftFile
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

enum class AddReviewDraftResult { ADDED, DUPLICATE }

/**
 * 待核对草稿加密存储（A14）：
 * - 文件用 AndroidKeyStore AES-GCM 加密，不进入 Room 备份与导出；
 * - 重复通知按 dedupKey 去重，不产生第二条待核对；
 * - 仅保存解析后的字段，通知原文不落盘；
 * - 有界：过期已处理项与超量待核对会自动裁剪，避免无限增长。
 */
class ReviewDraftStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
    private val file = File(appContext.filesDir, "review_drafts/review_drafts.tjenc")
    private val lock = Any()

    private val _drafts = MutableStateFlow<List<ReviewDraft>>(emptyList())
    val drafts: StateFlow<List<ReviewDraft>> = _drafts.asStateFlow()

    init {
        _drafts.value = readFromDisk()
    }

    fun snapshot(): List<ReviewDraft> = _drafts.value

    /** 仅用于仪器化测试隔离现场后从磁盘重新加载。 */
    fun reloadFromDisk() {
        synchronized(lock) {
            _drafts.value = readFromDiskLocked()
        }
    }

    fun addFromCapture(draft: ReviewDraft): AddReviewDraftResult {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val current = _drafts.value
            val duplicate = current.any { existing ->
                (draft.dedupKey.isNotBlank() && existing.dedupKey == draft.dedupKey) ||
                    existing.id == draft.id
            }
            if (duplicate) return AddReviewDraftResult.DUPLICATE
            val prepared = draft.copy(
                createdAtMillis = if (draft.createdAtMillis > 0L) draft.createdAtMillis else now,
                updatedAtMillis = now
            )
            val next = prune(current + prepared, now)
            persistLocked(next)
            _drafts.value = next.sortedByDescending { it.createdAtMillis }
            return AddReviewDraftResult.ADDED
        }
    }

    fun upsert(draft: ReviewDraft) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val current = _drafts.value
            val existing = current.firstOrNull { it.id == draft.id }
            val prepared = draft.copy(
                createdAtMillis = existing?.createdAtMillis ?: if (draft.createdAtMillis > 0L) draft.createdAtMillis else now,
                updatedAtMillis = now
            )
            val next = prune(current.filterNot { it.id == draft.id } + prepared, now)
            persistLocked(next)
            _drafts.value = next.sortedByDescending { it.createdAtMillis }
        }
    }

    fun markConfirmed(
        id: String,
        transactionId: Long,
        txSignature: String,
        ledgerEpoch: Long,
        stableUid: String
    ) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val next = _drafts.value.map { draft ->
                if (draft.id == id) {
                    draft.copy(
                        status = ReviewDraftStatus.CONFIRMED,
                        savedTransactionId = transactionId,
                        savedTxSignature = txSignature,
                        savedLedgerEpoch = ledgerEpoch,
                        savedStableUid = stableUid,
                        updatedAtMillis = now
                    )
                } else draft
            }
            persistLocked(next)
            _drafts.value = next.sortedByDescending { it.createdAtMillis }
        }
    }

    fun markIgnored(id: String, mergedSourceKeys: List<String> = emptyList()) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val next = _drafts.value.map { draft ->
                if (draft.id == id) {
                    draft.copy(
                        status = ReviewDraftStatus.IGNORED,
                        mergedSourceKeys = (draft.mergedSourceKeys + mergedSourceKeys).distinct(),
                        updatedAtMillis = now
                    )
                } else draft
            }
            persistLocked(next)
            _drafts.value = next.sortedByDescending { it.createdAtMillis }
        }
    }

    fun reopenPending(id: String) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val next = _drafts.value.map { draft ->
                if (draft.id == id) {
                    draft.copy(
                        status = ReviewDraftStatus.PENDING,
                        savedTransactionId = null,
                        savedTxSignature = null,
                        savedLedgerEpoch = null,
                        savedStableUid = null,
                        updatedAtMillis = now
                    )
                } else draft
            }
            persistLocked(next)
            _drafts.value = next.sortedByDescending { it.createdAtMillis }
        }
    }

    fun mergePendingDraftIds(
        keepId: String,
        duplicateIds: List<String>,
        mergedKeys: List<String>
    ) {
        if (duplicateIds.isEmpty()) return
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val dupSet = duplicateIds.filter { it != keepId }.toSet()
            val mergedIntoKeep = mergedKeys.distinct()
            val next = _drafts.value.map { draft ->
                when {
                    draft.id == keepId -> draft.copy(
                        mergedSourceKeys = (draft.mergedSourceKeys + mergedIntoKeep).distinct(),
                        updatedAtMillis = now
                    )
                    draft.id in dupSet -> draft.copy(
                        status = ReviewDraftStatus.IGNORED,
                        mergedSourceKeys = (draft.mergedSourceKeys + keepId).distinct(),
                        updatedAtMillis = now
                    )
                    else -> draft
                }
            }
            // 先持久化成功再更新内存状态，写盘失败时不丢原草稿。
            persistLocked(next)
            _drafts.value = next.sortedByDescending { it.createdAtMillis }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            persistLocked(emptyList())
            _drafts.value = emptyList()
        }
    }

    private fun prune(all: List<ReviewDraft>, now: Long): List<ReviewDraft> {
        val retentionHandled = 7L * 24 * 60 * 60 * 1000L
        val retentionPending = 30L * 24 * 60 * 60 * 1000L
        val kept = all.filter { draft ->
            when (draft.status) {
                ReviewDraftStatus.PENDING -> now - draft.updatedAtMillis <= retentionPending ||
                    draft.updatedAtMillis <= 0L
                else -> now - draft.updatedAtMillis <= retentionHandled || draft.updatedAtMillis <= 0L
            }
        }.sortedByDescending { it.updatedAtMillis }
        val pending = kept.filter { it.status == ReviewDraftStatus.PENDING }.take(MAX_PENDING)
        val handled = kept.filter { it.status != ReviewDraftStatus.PENDING }.take(MAX_HANDLED)
        return (pending + handled).sortedByDescending { it.createdAtMillis }
    }

    private fun persistLocked(list: List<ReviewDraft>) {
        val plain = json.encodeToString(ReviewDraftFile(drafts = list))
        val encrypted = KeystoreCrypto.encrypt(plain.toByteArray(Charsets.UTF_8))
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(encrypted)
        if (!tmp.renameTo(file)) {
            file.writeBytes(encrypted)
            tmp.delete()
        }
    }

    private fun readFromDisk(): List<ReviewDraft> = synchronized(lock) { readFromDiskLocked() }

    private fun readFromDiskLocked(): List<ReviewDraft> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val plain = String(KeystoreCrypto.decrypt(file.readBytes()), Charsets.UTF_8)
            val root = json.parseToJsonElement(plain).jsonObject
            // 旧版本曾把本地 OCR 截图写入待核对；该入口已移除，读取时丢弃旧 OCR 草稿。
            val draftsJson = root["drafts"]?.jsonArray.orEmpty()
            val kept = draftsJson.filter { element ->
                element.jsonObject["source"]?.jsonPrimitive?.contentOrNull != "OCR"
            }
            val cleaned = JsonObject(root + ("drafts" to JsonArray(kept)))
            json.decodeFromJsonElement(ReviewDraftFile.serializer(), cleaned).drafts
        }.getOrElse {
            // 隔离损坏文件，避免后续写入覆盖后无法排查。
            runCatching {
                val quarantine = File(file.parentFile, "${file.name}.corrupt-${System.currentTimeMillis()}")
                if (file.exists()) file.copyTo(quarantine, overwrite = true)
            }
            emptyList()
        }.sortedByDescending { it.createdAtMillis }
    }

    companion object {
        private const val MAX_PENDING = 100
        private const val MAX_HANDLED = 200

        @Volatile
        private var instance: ReviewDraftStore? = null

        fun getInstance(context: Context): ReviewDraftStore =
            instance ?: synchronized(this) {
                instance ?: ReviewDraftStore(context).also { instance = it }
            }

        fun dataFileForTests(context: Context): File =
            File(context.applicationContext.filesDir, "review_drafts/review_drafts.tjenc")
    }
}
