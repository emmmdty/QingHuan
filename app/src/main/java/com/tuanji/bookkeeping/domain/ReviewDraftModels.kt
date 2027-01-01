package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.MemoryField
import kotlinx.serialization.Serializable

enum class ReviewDraftStatus {
    PENDING,
    CONFIRMED,
    IGNORED
}

internal data class CaptureFields(val scene: String?, val order: String?)

// 仅迁移旧版本精确生成的整条备注，用户改写或追加的文字原样保留。
private const val bankLabel = "(?:(?:中国)?(?:工商|农业|建设|邮政储蓄|邮储|光大|民生)|中国|交通|招商|兴业|中信|浦发|广发|华夏|平安|浙商|渤海|北京|上海|宁波|杭州|江苏|南京|广州|成都|长沙|重庆|微众|网商)银行(?:手机银行|信用卡)?"
private val generatedNote = Regex(
    """(?: · (支付宝|微信|支付宝直转|微信直转|线下门店|淘宝/天猫|淘宝|美团(?:外卖)?|京东|云闪付|银行卡|拼多多|抖音|滴滴(?:出行)?|(?:铁路 ?)?12306|数字人民币|大众点评|$bankLabel))?(?: · 单号 ([A-Za-z0-9_-]+))?"""
)

internal fun legacyCaptureFields(id: String?, note: String): CaptureFields? {
    val prefix = when {
        id?.startsWith("a11y_") == true -> "无障碍自动记账"
        id?.startsWith("notif_") == true -> "通知解析草稿（仅解析字段，原文未保存）"
        else -> return null
    }
    if (!note.startsWith(prefix)) return null
    val fields = generatedNote.matchEntire(note.removePrefix(prefix)) ?: return null
    return CaptureFields(fields.groups[1]?.value, fields.groups[2]?.value?.uppercase())
}

/**
 * 待核对草稿：通知捕获只写入解析后的字段（本地加密文件），不保存通知原文；
 * 必须由用户在待核对面板明确确认后才写入正式账本。
 */
@Serializable
data class ReviewDraft(
    val id: String,
    val source: DraftSource,
    val title: String = "",
    val sourcePackage: String = "",
    val sourceAppLabel: String = "",
    val occurredAtMillis: Long,
    val hasExplicitTime: Boolean = true,
    val amountCents: Long,
    /** EXPENSE / INCOME / EXCLUDED。 */
    val direction: String = "EXPENSE",
    val merchant: String = "",
    val categoryName: String = "",
    val categoryId: Long? = null,
    val platformName: String = "",
    val paymentAccountName: String = "",
    val note: String = "",
    val orderRef: String? = null,
    val dedupKey: String = "",
    val confidence: Float = 0.8f,
    val lowConfidenceFields: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val status: ReviewDraftStatus = ReviewDraftStatus.PENDING,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val savedTransactionId: Long? = null,
    val savedTxSignature: String? = null,
    val savedLedgerEpoch: Long? = null,
    val savedStableUid: String? = null,
    val mergedSourceKeys: List<String> = emptyList(),
    val categoryCorrected: Boolean = false,
    val paymentTimeMillis: Long? = null,
    val paymentMinuteOnly: Boolean = false,
    val captureScene: String? = null
) {
    val isPending: Boolean get() = status == ReviewDraftStatus.PENDING

    fun confirmationLearning(): LearningOptions =
        if (source == DraftSource.NOTIFICATION && categoryCorrected && categoryId != null) {
            LearningOptions(EvidenceOrigin.USER_CORRECTION, excludedFields = MemoryField.entries.toSet() - MemoryField.CATEGORY)
        } else LearningOptions(EvidenceOrigin.MODEL_BACKFILL)
}

@Serializable
data class ReviewDraftFile(
    val version: Int = 1,
    val drafts: List<ReviewDraft> = emptyList()
)

/** 对账展示信息：仅用于界面提示重复候选/冲突字段，不自动改写用户输入。 */
data class ReviewReconciliationInfo(
    val duplicateKeys: List<String> = emptyList(),
    val duplicateSources: List<String> = emptyList(),
    val hasConfirmedDuplicate: Boolean = false,
    val confidence: Double = 0.0,
    val exact: Boolean = false,
    val reason: String = "",
    val conflicts: List<String> = emptyList()
)

/**
 * 保存前由在线视觉模型基于整页截图给出的收支类型/分类判断。
 * 只返回类型、分类名与商户名，不返回账本/账户/关联人；字段缺失或非法时调用方回退本地规则。
 */
data class AccessibilityAiClassification(
    val rootType: String? = null,
    val categoryName: String = "",
    val merchant: String = ""
)
