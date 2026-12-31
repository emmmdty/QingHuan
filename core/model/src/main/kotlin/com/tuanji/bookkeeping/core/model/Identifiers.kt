package com.tuanji.bookkeeping.core.model

import java.util.UUID

/** 跨库稳定交易标识：恢复备份、跨设备导入后仍能唯一识别同一笔交易。 */
@JvmInline
value class TransactionUid(val value: String) {
    init {
        require(value.isNotBlank()) { "TransactionUid 不能为空" }
    }

    override fun toString(): String = value

    companion object {
        fun random(): TransactionUid = TransactionUid(UUID.randomUUID().toString())

        /** 由草稿 ID 推导确定性稳定 ID，供重复确认幂等复用。 */
        fun fromDraft(draftId: DraftId): TransactionUid =
            TransactionUid(UUID.nameUUIDFromBytes("draft:${draftId.value}".toByteArray(Charsets.UTF_8)).toString())
    }
}

@JvmInline
value class DraftId(val value: String) {
    init {
        require(value.isNotBlank()) { "DraftId 不能为空" }
    }

    override fun toString(): String = value

    companion object {
        fun random(): DraftId = DraftId(UUID.randomUUID().toString())
    }
}
