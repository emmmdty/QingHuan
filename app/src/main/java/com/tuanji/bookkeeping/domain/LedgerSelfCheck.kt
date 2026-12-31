package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.core.model.PendingCategoryIds
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.RootType

enum class LedgerAnomalySeverity { ERROR, WARNING }

data class LedgerAnomaly(
    val code: String,
    val transactionId: Long,
    val message: String,
    val severity: LedgerAnomalySeverity = LedgerAnomalySeverity.ERROR
)

/** 账本自检结果：只列差异，一致时不生成任何“通过项”噪音。 */
data class LedgerSelfCheckReport(
    val anomalies: List<LedgerAnomaly>,
    val checkedCount: Int
) {
    val isClean: Boolean get() = anomalies.isEmpty()
}

/**
 * 账本结构自检（纯逻辑，不修改数据）：
 * - 冲减关联缺失/指向非普通支出/金额非法/累计超过原支出（回收站冲减不计入有效额度但仍校验结构，T01）；
 * - 金额非正、冲减类型缺失或挂在普通账单上；
 * - 稳定标识/来源草稿编号重复或缺失（新增记录）；
 * - 分类不存在、分类方向与收支方向不一致（系统待分类按方向校验）；
 * - 活动账单元：参与者/项目/分摊/付款人与资金流水完整、本人分摊已入账且金额一致、
 *   本人实付/结算流水与支付记录双向匹配、活动与子账单删除状态一致；
 * 相同时间/金额/商户的两笔独立交易不直接报错，避免误伤 T08 同秒同额不同订单。
 */
object LedgerSelfCheck {

    fun check(
        transactions: List<TransactionEntity>,
        categories: List<CategoryEntity> = emptyList(),
        checkCategories: Boolean = false,
        events: List<EventWithDetails> = emptyList()
    ): LedgerSelfCheckReport {
        val anomalies = mutableListOf<LedgerAnomaly>()
        val byId = transactions.associateBy { it.id }
        val catById = categories.associateBy { it.id }
        val eventById = events.associateBy { it.event.id }

        val seenStable = HashMap<String, Long>()
        val seenDraft = HashMap<String, Long>()
        for (tx in transactions) {
            if (tx.amountCents <= 0L) {
                anomalies.add(
                    LedgerAnomaly(
                        code = "AMOUNT_NON_POSITIVE",
                        transactionId = tx.id,
                        message = "金额必须大于 0（当前 ${tx.amountCents} 分）"
                    )
                )
            }
            if (tx.stableId.isNotBlank()) {
                val first = seenStable.putIfAbsent(tx.stableId, tx.id)
                if (first != null) {
                    anomalies.add(
                        LedgerAnomaly(
                            code = "DUPLICATE_STABLE_ID",
                            transactionId = tx.id,
                            message = "账单标识与账单 #$first 重复"
                        )
                    )
                }
            } else {
                anomalies.add(
                    LedgerAnomaly(
                        code = "MISSING_STABLE_ID",
                        transactionId = tx.id,
                        message = "缺少账单标识",
                        severity = LedgerAnomalySeverity.WARNING
                    )
                )
            }
            tx.sourceDraftId?.takeIf { it.isNotBlank() }?.let { draftId ->
                val first = seenDraft.putIfAbsent(draftId, tx.id)
                if (first != null) {
                    anomalies.add(
                        LedgerAnomaly(
                            code = "DUPLICATE_SOURCE_DRAFT",
                            transactionId = tx.id,
                            message = "来源草稿编号与账单 #$first 重复"
                        )
                    )
                }
            }

            if (tx.offsetTargetId != null) {
                if (tx.offsetKind == null) {
                    anomalies.add(
                        LedgerAnomaly(
                            code = "OFFSET_MISSING_KIND",
                            transactionId = tx.id,
                            message = "冲减记录缺少退款/报销类型"
                        )
                    )
                }
                if (tx.rootType != RootType.EXPENSE) {
                    anomalies.add(
                        LedgerAnomaly(
                            code = "OFFSET_INVALID_ROOT",
                            transactionId = tx.id,
                            message = "冲减记录必须归为支出类型"
                        )
                    )
                }
                val target = byId[tx.offsetTargetId]
                when {
                    target == null -> anomalies.add(
                        LedgerAnomaly(
                            code = "OFFSET_TARGET_MISSING",
                            transactionId = tx.id,
                            message = "冲减关联的原支出 #${tx.offsetTargetId} 不存在"
                        )
                    )
                    target.offsetTargetId != null -> anomalies.add(
                        LedgerAnomaly(
                            code = "OFFSET_TARGET_NOT_ORIGINAL",
                            transactionId = tx.id,
                            message = "冲减只能关联普通支出，#${target.id} 本身也是冲减"
                        )
                    )
                    target.rootType != RootType.EXPENSE -> anomalies.add(
                        LedgerAnomaly(
                            code = "OFFSET_TARGET_WRONG_ROOT",
                            transactionId = tx.id,
                            message = "冲减关联的 #${target.id} 不是支出"
                        )
                    )
                    tx.deletedAtMillis == null && target.deletedAtMillis != null -> anomalies.add(
                        LedgerAnomaly(
                            code = "OFFSET_TARGET_DELETED",
                            transactionId = tx.id,
                            message = "有效冲减关联的原支出 #${target.id} 已在回收站"
                        )
                    )
                }
            } else if (tx.offsetKind != null) {
                anomalies.add(
                    LedgerAnomaly(
                        code = "OFFSET_KIND_WITHOUT_TARGET",
                        transactionId = tx.id,
                        message = "普通账单不应携带冲减类型 ${tx.offsetKind.label}"
                    )
                )
            }

            if (tx.transferAccountId != null) {
                if (tx.rootType != RootType.EXCLUDED) {
                    anomalies.add(LedgerAnomaly("TRANSFER_WRONG_ROOT", tx.id, "转账必须归为不计收支"))
                }
                if (tx.paymentAccountId == null) {
                    anomalies.add(LedgerAnomaly("TRANSFER_MISSING_SOURCE", tx.id, "转账缺少转出账户"))
                }
                if (tx.paymentAccountId != null && tx.paymentAccountId == tx.transferAccountId) {
                    anomalies.add(LedgerAnomaly("TRANSFER_SAME_ACCOUNT", tx.id, "转账的转出与转入账户不能相同"))
                }
                if (tx.offsetTargetId != null) {
                    anomalies.add(LedgerAnomaly("TRANSFER_OFFSET_CONFLICT", tx.id, "转账不能同时作为冲减记录"))
                }
            }

            // 活动字段互斥与引用方向。
            if (tx.eventId == null) {
                if (tx.eventItemId != null || tx.eventPaymentId != null) {
                    anomalies.add(LedgerAnomaly("EVENT_LINK_WITHOUT_EVENT", tx.id, "子账单标记了活动项目/流水但缺少活动编号"))
                }
            } else {
                if (tx.eventId !in eventById) {
                    anomalies.add(LedgerAnomaly("EVENT_NOT_FOUND", tx.id, "账单关联的活动 #${tx.eventId} 不存在"))
                }
                if (tx.offsetTargetId != null || tx.transferAccountId != null) {
                    anomalies.add(LedgerAnomaly("EVENT_TX_CONFLICT", tx.id, "活动子账单不能同时是冲减或转账记录"))
                }
                if ((tx.eventItemId == null) == (tx.eventPaymentId == null)) {
                    anomalies.add(LedgerAnomaly("EVENT_TX_ROLE_INVALID", tx.id, "活动子账单必须且只能关联一个项目或一条流水"))
                }
                if (tx.eventItemId != null && tx.rootType != RootType.EXPENSE) {
                    anomalies.add(LedgerAnomaly("EVENT_ITEM_POSTING_ROOT", tx.id, "活动项目分摊流水必须归为支出"))
                }
                if (tx.eventPaymentId != null && tx.rootType != RootType.EXCLUDED) {
                    anomalies.add(LedgerAnomaly("EVENT_PAYMENT_WRONG_ROOT", tx.id, "活动实付/结算流水必须归为不计收支"))
                }
            }

            if (checkCategories) {
                val cat = catById[tx.categoryId]
                if (cat == null) {
                    anomalies.add(
                        LedgerAnomaly(
                            code = "CATEGORY_MISSING",
                            transactionId = tx.id,
                            message = "分类 #${tx.categoryId} 不存在",
                            severity = LedgerAnomalySeverity.WARNING
                        )
                    )
                } else {
                    verifyCategoryDirection(tx, cat, anomalies)
                    if (PendingCategoryIds.isPending(tx.categoryId) && !PendingCategories.isPendingCategoryId(tx.categoryId)) {
                        anomalies.add(
                            LedgerAnomaly(
                                code = "PENDING_CATEGORY_ID_INVALID",
                                transactionId = tx.id,
                                message = "待分类使用了无效的系统编号 ${tx.categoryId}"
                            )
                        )
                    }
                }
            }
        }

        // 有效冲减合计不得超过原支出金额；回收站里的冲减不占额度（T01）。
        val activeOffsetsByTarget = LinkedHashMap<Long, MutableList<TransactionEntity>>()
        transactions.forEach { tx ->
            val targetId = tx.offsetTargetId ?: return@forEach
            if (tx.deletedAtMillis == null) {
                activeOffsetsByTarget.getOrPut(targetId) { mutableListOf() }.add(tx)
            }
        }
        activeOffsetsByTarget.forEach { (targetId, offsets) ->
            val target = byId[targetId] ?: return@forEach
            val total = offsets.sumOf { it.amountCents }
            if (target.amountCents > 0L && total > target.amountCents) {
                anomalies.add(
                    LedgerAnomaly(
                        code = "OFFSET_OVER_CAPACITY",
                        transactionId = targetId,
                        message = "有效冲减合计 ${FormatUtils.formatPlainYuan(total)} 元超过原支出 ${FormatUtils.formatPlainYuan(target.amountCents)} 元（${offsets.size} 笔）"
                    )
                )
            }
        }

        // 活动账单元结构校验。
        events.forEach { event ->
            checkEvent(event, transactions, checkCategories, catById, anomalies)
        }

        return LedgerSelfCheckReport(
            anomalies = anomalies.sortedWith(compareBy<LedgerAnomaly> { it.transactionId }.thenBy { it.code }),
            checkedCount = transactions.size
        )
    }

    private fun checkEvent(
        event: EventWithDetails,
        allTransactions: List<TransactionEntity>,
        checkCategories: Boolean,
        catById: Map<Long, CategoryEntity>,
        anomalies: MutableList<LedgerAnomaly>
    ) {
        val eventId = event.event.id
        val referenceTxId = allTransactions.firstOrNull { it.eventId == eventId }?.id ?: 0L
        fun report(code: String, detail: String, severity: LedgerAnomalySeverity = LedgerAnomalySeverity.ERROR) {
            anomalies.add(
                LedgerAnomaly(
                    code = code,
                    transactionId = referenceTxId,
                    message = "活动 #$eventId $detail",
                    severity = severity
                )
            )
        }

        val participants = event.participants
        val self = participants.firstOrNull { it.isSelf }
        if (participants.count { it.isSelf } != 1) {
            report("EVENT_SELF_COUNT_INVALID", "必须且只能有一个“我”参与者")
        }
        if (participants.any { it.name.isBlank() }) {
            report("EVENT_PARTICIPANT_NAME_BLANK", "存在空姓名参与者")
        }
        if (participants.map { it.name.trim() }.distinct().size != participants.size) {
            report("EVENT_PARTICIPANT_NAME_DUPLICATE", "参与者姓名重复")
        }
        val participantIds = participants.map { it.id }.toSet()
        val itemIds = event.items.map { it.id }.toSet()
        val paymentById = event.payments.associateBy { it.id }

        // 分摊引用与项目合计。
        event.shares.forEach { share ->
            if (share.eventId != eventId) report("EVENT_SHARE_EVENT_MISMATCH", "分摊 #${share.id} 的所属活动不一致")
            if (share.itemId !in itemIds) report("EVENT_SHARE_ORPHAN_ITEM", "分摊 #${share.id} 关联的项目 #${share.itemId} 不存在")
            if (share.participantId !in participantIds) report("EVENT_SHARE_ORPHAN_PARTICIPANT", "分摊 #${share.id} 关联的参与者 #${share.participantId} 不存在")
            if (share.amountCents < 0L) report("EVENT_SHARE_NEGATIVE", "分摊 #${share.id} 金额为负")
        }

        event.items.forEach { item ->
            if (item.eventId != eventId) report("EVENT_ITEM_EVENT_MISMATCH", "项目 #${item.id} 的所属活动不一致")
            if (item.totalCents <= 0L) report("EVENT_ITEM_TOTAL_INVALID", "项目 #${item.id} 总额必须大于 0")
            val payer = participants.firstOrNull { it.id == item.payerParticipantId }
            if (payer == null) report("EVENT_ITEM_PAYER_MISSING", "项目 #${item.id} 的付款人 #${item.payerParticipantId} 不存在")
            val shares = event.shares.filter { it.itemId == item.id }
            if (shares.size != participants.size || shares.map { it.participantId }.distinct().size != shares.size) {
                report("EVENT_ITEM_SHARE_COUNT", "项目 #${item.id} 的分摊人数与参与者不一致")
            }
            val shareSum = shares.sumOf { it.amountCents }
            if (shareSum != item.totalCents) {
                report(
                    "EVENT_ITEM_SHARE_SUM",
                    "项目 #${item.id} 分摊合计 ${FormatUtils.formatPlainYuan(shareSum)} 元 ≠ 项目总额 ${FormatUtils.formatPlainYuan(item.totalCents)} 元"
                )
            }
            if (checkCategories) {
                val cat = catById[item.categoryId]
                if (cat == null) {
                    report("EVENT_ITEM_CATEGORY_MISSING", "项目 #${item.id} 的分类 #${item.categoryId} 不存在", LedgerAnomalySeverity.WARNING)
                } else if (cat.rootType != RootType.EXPENSE) {
                    report("EVENT_ITEM_CATEGORY_DIRECTION", "项目 #${item.id} 的分类「${cat.name}」不是支出分类")
                }
            }
            val selfShare = shares.firstOrNull { it.participantId == self?.id }?.amountCents ?: 0L
            val postings = event.transactions.filter { it.eventItemId == item.id }
            if (selfShare > 0L) {
                if (postings.size != 1) {
                    report("EVENT_ITEM_POSTING_COUNT", "项目 #${item.id} 应有且仅有一条本人份额支出流水，当前 ${postings.size} 条")
                } else {
                    val posting = postings.single()
                    if (posting.rootType != RootType.EXPENSE) report("EVENT_ITEM_POSTING_ROOT", "项目 #${item.id} 的入账流水不是支出")
                    if (posting.categoryId != item.categoryId) report("EVENT_ITEM_POSTING_CATEGORY", "项目 #${item.id} 的入账分类与项目分类不一致")
                    if (posting.amountCents != selfShare) {
                        report(
                            "EVENT_ITEM_POSTING_AMOUNT",
                            "项目 #${item.id} 的本人份额 ${FormatUtils.formatPlainYuan(selfShare)} 元与入账金额 ${FormatUtils.formatPlainYuan(posting.amountCents)} 元不一致"
                        )
                    }
                }
            } else if (postings.isNotEmpty()) {
                report("EVENT_ITEM_POSTING_UNEXPECTED", "项目 #${item.id} 本人份额为 0 但存在入账流水")
            }
        }

        // 资金流水引用与本人流水匹配。
        event.payments.forEach { payment ->
            if (payment.amountCents <= 0L) report("EVENT_PAYMENT_AMOUNT_INVALID", "流水 #${payment.id} 金额必须大于 0")
            if (payment.fromParticipantId !in participantIds) report("EVENT_PAYMENT_FROM_MISSING", "流水 #${payment.id} 的付款人不存在")
            if (payment.kind == EventPaymentKind.ADVANCE) {
                if (payment.toParticipantId != null) report("EVENT_PAYMENT_TO_INVALID", "垫付流水 #${payment.id} 不应指定收款人")
            } else {
                val to = payment.toParticipantId
                if (to == null) {
                    report("EVENT_SETTLEMENT_TO_MISSING", "结算流水 #${payment.id} 缺少收款人")
                } else {
                    if (to !in participantIds) report("EVENT_PAYMENT_TO_MISSING", "流水 #${payment.id} 的收款人不存在")
                    if (to == payment.fromParticipantId) report("EVENT_SETTLEMENT_SAME_PARTICIPANT", "结算流水 #${payment.id} 的付款人与收款人相同")
                }
            }
            val selfId = self?.id
            val involvesSelf = when (payment.kind) {
                EventPaymentKind.ADVANCE -> payment.fromParticipantId == selfId
                EventPaymentKind.SETTLEMENT -> payment.fromParticipantId == selfId || payment.toParticipantId == selfId
            }
            val linked = payment.linkedTransactionId?.let { allTransactions.firstOrNull { tx -> tx.id == it } }
            if (involvesSelf) {
                if (linked == null) {
                    report("EVENT_PAYMENT_MISSING_TRANSACTION", "流水 #${payment.id} 涉及本人但缺少关联的不计收支流水")
                } else {
                    if (linked.rootType != RootType.EXCLUDED) report("EVENT_PAYMENT_WRONG_ROOT", "流水 #${payment.id} 的关联账单不是不计收支")
                    if (linked.amountCents != payment.amountCents) {
                        report(
                            "EVENT_PAYMENT_AMOUNT_MISMATCH",
                            "流水 #${payment.id} 金额 ${FormatUtils.formatPlainYuan(payment.amountCents)} 元与关联流水 ${FormatUtils.formatPlainYuan(linked.amountCents)} 元不一致"
                        )
                    }
                    if (linked.eventId != eventId || linked.eventPaymentId != payment.id) {
                        report("EVENT_PAYMENT_LINK_MISMATCH", "流水 #${payment.id} 与关联账单 #${linked.id} 引用不一致")
                    }
                }
            } else if (payment.linkedTransactionId != null) {
                report("EVENT_PAYMENT_UNEXPECTED_TRANSACTION", "流水 #${payment.id} 不涉及本人，不应生成账本流水")
            }
        }

        // 子账单必须属于本项目/流水，删除状态与活动一致。
        event.transactions.forEach { tx ->
            if (tx.eventId != eventId) {
                report("EVENT_TX_EVENT_MISMATCH", "子账单 #${tx.id} 的所属活动不一致")
            }
            if ((event.event.deletedAtMillis == null) != (tx.deletedAtMillis == null)) {
                report("EVENT_DELETE_STATE_MISMATCH", "活动与子账单 #${tx.id} 的删除状态不一致")
            }
            if (tx.eventItemId != null) {
                if (tx.eventItemId !in itemIds) report("EVENT_ITEM_MISSING", "子账单 #${tx.id} 关联的项目 #${tx.eventItemId} 不存在")
            } else if (tx.eventPaymentId != null) {
                val payment = paymentById[tx.eventPaymentId]
                if (payment == null) {
                    report("EVENT_PAYMENT_MISSING", "子账单 #${tx.id} 关联的流水 #${tx.eventPaymentId} 不存在")
                } else if (payment.linkedTransactionId != tx.id) {
                    report("EVENT_PAYMENT_BACKREF_MISMATCH", "流水 #${payment.id} 未正确回指账单 #${tx.id}")
                }
            } else {
                report("EVENT_TX_ROLE_INVALID", "子账单 #${tx.id} 未关联项目或流水")
            }
        }

    }

    private fun verifyCategoryDirection(
        tx: TransactionEntity,
        cat: CategoryEntity,
        anomalies: MutableList<LedgerAnomaly>
    ) {
        if (tx.offsetTargetId != null) {
            // 冲减记录沿用原支出的分类；原支出是支出方向，若其分类为收入则会在原支出上单独报出。
            return
        }
        if (cat.rootType != tx.rootType) {
            anomalies.add(
                LedgerAnomaly(
                    code = "CATEGORY_DIRECTION_MISMATCH",
                    transactionId = tx.id,
                    message = "分类「${cat.name}」属于 ${cat.rootType.label}，与账单方向 ${tx.rootType.label} 不一致"
                )
            )
        }
        if (PendingCategoryIds.isPending(cat.id)) {
            val expected = when (tx.rootType) {
                RootType.EXPENSE -> PendingCategoryIds.EXPENSE
                RootType.INCOME -> PendingCategoryIds.INCOME
                RootType.EXCLUDED -> PendingCategoryIds.EXCLUDED
            }
            if (cat.id != expected) {
                anomalies.add(
                    LedgerAnomaly(
                        code = "PENDING_CATEGORY_DIRECTION_MISMATCH",
                        transactionId = tx.id,
                        message = "系统待分类编号 ${cat.id} 与账单方向 ${tx.rootType.label} 不匹配"
                    )
                )
            }
        }
    }
}
