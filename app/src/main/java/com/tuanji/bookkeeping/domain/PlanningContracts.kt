package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.engine.memory.MemoryField

/** 从普通记账面板进入活动编辑器时的预填种子。 */
data class EventEditorSeed(
    val title: String = "",
    val occurredAtMillis: Long = System.currentTimeMillis(),
    val note: String = "",
    val categoryId: Long? = null,
    val amountCents: Long? = null,
    val accountId: Long? = null,
    val platformId: Long? = null,
    val ledgerIds: List<Long> = emptyList(),
    val attachmentPaths: List<String> = emptyList()
)

/** 普通记账面板提交给 ViewModel/仓储的载荷：草稿契约 + 学习选项。 */
data class EditorSavePayload(
    val draft: TransactionDraft,
    val rememberForLearning: Boolean,
    val excludedFromLearning: Set<MemoryField>
)
