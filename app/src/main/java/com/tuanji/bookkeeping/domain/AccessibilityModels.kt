package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.model.RootType

/** 一笔由无障碍自动入账后的结果，用于顶部小票浮层展示；不保存页面原文。 */
data class SavedAccessibilityPayment(
    val transactionId: Long,
    val duplicate: Boolean,
    val amountCents: Long,
    val rootType: RootType,
    val merchant: String,
    val categoryName: String,
    val occurredAtMillis: Long,
    val sourceAppLabel: String,
    val aiUsed: Boolean
)
