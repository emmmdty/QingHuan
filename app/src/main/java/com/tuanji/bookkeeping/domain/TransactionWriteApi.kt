package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.engine.memory.LearningOptions

/**
 * 普通流水统一写入 API：所有入口只产出 TransactionDraft，再经此接口落库。
 * 数据层是唯一实现，入口层不直接接触 Room 事务或持久化实体。
 */
interface TransactionWriteApi {
    suspend fun saveDraft(
        draft: TransactionDraft,
        learning: LearningOptions = LearningOptions()
    ): Long
}
