package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.entity.EventItemEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemShareEntity
import com.tuanji.bookkeeping.data.local.entity.EventParticipantEntity
import com.tuanji.bookkeeping.data.local.entity.EventPaymentEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.EventBalanceStatus
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.RootType
import kotlin.math.abs

/** 活动参与者草稿；isSelf 标记“我”，每个活动必须且只能有一个；id 非 0 表示编辑时保留原参与者。 */
data class EventParticipantDraft(
    val name: String,
    val personId: Long? = null,
    val isSelf: Boolean = false,
    val id: Long = 0L
)

/** 活动项目草稿：实际项目总额 + 每个参与者的分摊金额（分），合计必须等于 totalCents；id 非 0 表示编辑已有项目。 */
data class EventItemDraft(
    val categoryId: Long,
    val title: String,
    val totalCents: Long,
    val payerIndex: Int,
    val shares: List<Long>,
    val note: String = "",
    val id: Long = 0L,
    val rootType: RootType = RootType.EXPENSE,
    /** 该项目的实际付款金额（由付款人支付）；为空时默认等于项目总额。 */
    val paidCents: Long? = null
)

/** 活动资金流水草稿：ADVANCE 为商户垫付/实付，SETTLEMENT 为参与者之间结算。 */
data class EventPaymentDraft(
    val kind: EventPaymentKind,
    val fromIndex: Int,
    val toIndex: Int? = null,
    val amountCents: Long,
    val paymentAccountId: Long? = null,
    val platformId: Long? = null,
    val occurredAtMillis: Long? = null,
    val note: String = ""
)

/** 活动账单元完整草稿。payments 留空时按每个项目的付款人自动生成垫付流水。 */
data class EventDraft(
    val id: Long = 0L,
    val sourceDraftId: String? = null,
    val title: String,
    val occurredAtMillis: Long,
    val note: String = "",
    val ledgerIds: List<Long> = emptyList(),
    val attachmentPaths: List<String> = emptyList(),
    val participants: List<EventParticipantDraft>,
    val items: List<EventItemDraft>,
    val payments: List<EventPaymentDraft> = emptyList(),
    val selfPaymentAccountId: Long? = null,
    val selfPlatformId: Long? = null
)

/** 活动往来行（由项目分摊、付款人与结算流水实时推导，不单独落库，避免重复状态漂移）。 */
data class EventBalance(
    val eventId: Long,
    val eventTitle: String,
    val occurredAtMillis: Long,
    val participantId: Long,
    val participantName: String,
    val personId: Long?,
    val direction: EventBalanceDirection,
    val originalCents: Long,
    val settledCents: Long,
    val openCents: Long,
    val status: EventBalanceStatus
)

object EventAccounting {

    const val MAX_ITEMS = 50

    fun defaultAdvancePayments(draft: EventDraft): List<EventPaymentDraft> =
        draft.items.map { item ->
            val payer = draft.participants[item.payerIndex]
            EventPaymentDraft(
                kind = EventPaymentKind.ADVANCE,
                fromIndex = item.payerIndex,
                amountCents = item.paidCents ?: item.totalCents,
                paymentAccountId = if (payer.isSelf) draft.selfPaymentAccountId else null,
                platformId = if (payer.isSelf) draft.selfPlatformId else null,
                occurredAtMillis = draft.occurredAtMillis,
                note = item.note
            )
        }

    /** 草稿使用的资金流水：显式传入则原样校验，否则由项目付款人自动生成垫付记录。 */
    fun effectivePayments(draft: EventDraft): List<EventPaymentDraft> =
        draft.payments.ifEmpty { defaultAdvancePayments(draft) }

    fun validateDraft(draft: EventDraft): String? {
        if (draft.title.isBlank()) return "请填写活动名称"
        if (draft.occurredAtMillis <= 0L) return "活动时间无效"
        val participants = draft.participants
        if (participants.size !in EventSplitCalculator.MIN_PARTICIPANTS..EventSplitCalculator.MAX_PARTICIPANTS) {
            return "参与人数需在 ${EventSplitCalculator.MIN_PARTICIPANTS}-${EventSplitCalculator.MAX_PARTICIPANTS} 人之间"
        }
        if (participants.count { it.isSelf } != 1) return "活动必须且只能包含一个“我”"
        val names = participants.map { it.name.trim() }
        if (names.any { it.isBlank() }) return "参与者姓名不能为空"
        if (names.distinct().size != names.size) return "参与者姓名不能重复"
        if (draft.items.isEmpty()) return "至少添加一个活动项目"
        if (draft.items.size > MAX_ITEMS) return "活动项目最多 $MAX_ITEMS 个"
        draft.items.forEachIndexed { index, item ->
            val label = item.title.trim().ifBlank { "项目 ${index + 1}" }
            if (item.categoryId == 0L) return "$label 缺少分类"
            if (item.rootType != RootType.EXPENSE && item.rootType != RootType.INCOME) {
                return "$label 只能是支出或收入项目"
            }
            if (item.title.isBlank()) return "第 ${index + 1} 个项目缺少名称"
            if (item.totalCents <= 0L) return "$label 的项目总额必须大于 0"
            if (item.paidCents != null && item.paidCents <= 0L) return "$label 的实际支付金额必须大于 0"
            if (item.payerIndex !in participants.indices) return "$label 的付款人无效"
            if (item.shares.size != participants.size) return "$label 的分摊人数与参与者不一致"
            if (item.shares.any { it < 0L }) return "$label 的分摊金额不能为负"
            var sum = 0L
            for (share in item.shares) {
                if (share > Long.MAX_VALUE - sum) return "$label 的分摊合计超出金额范围"
                sum += share
            }
            if (sum != item.totalCents) {
                return "$label 的分摊合计 ${FormatUtils.formatPlainYuan(sum)} 元与项目总额 ${FormatUtils.formatPlainYuan(item.totalCents)} 元不一致"
            }
        }
        val payments = effectivePayments(draft)
        val selfIndex = participants.indexOfFirst { it.isSelf }
        val netObligation = LongArray(participants.size)
        draft.items.forEach { item ->
            val incomeSign = if (item.rootType == RootType.INCOME) -1L else 1L
            if (item.payerIndex == selfIndex) {
                participants.indices.filter { it != selfIndex }.forEach { other ->
                    netObligation[other] += incomeSign * item.shares[other]
                }
            } else {
                netObligation[item.payerIndex] -= incomeSign * item.shares[selfIndex]
            }
        }
        val settledOut = LongArray(participants.size)
        val settledIn = LongArray(participants.size)
        payments.forEachIndexed { index, payment ->
            val label = "流水 ${index + 1}"
            if (payment.amountCents <= 0L) return "$label 金额必须大于 0"
            if (payment.fromIndex !in participants.indices) return "$label 的付款人无效"
            if (payment.kind == EventPaymentKind.ADVANCE) {
                if (payment.toIndex != null) return "$label 是垫付/实付，不能指定收款人"
            } else {
                val to = payment.toIndex ?: return "$label 是结算，缺少收款人"
                if (to !in participants.indices) return "$label 的收款人无效"
                if (to == payment.fromIndex) return "$label 的付款人与收款人不能相同"
                if (payment.fromIndex != selfIndex && to != selfIndex) return "$label 只能登记与我的结算"
                when {
                    payment.fromIndex == selfIndex -> {
                        val open = netObligation[to] + settledOut[to] - settledIn[to]
                        if (open >= 0L || payment.amountCents > -open) {
                            return "$label 结算 ${FormatUtils.formatPlainYuan(payment.amountCents)} 元超过当前应付"
                        }
                        settledOut[to] += payment.amountCents
                    }
                    to == selfIndex -> {
                        val open = netObligation[payment.fromIndex] + settledOut[payment.fromIndex] - settledIn[payment.fromIndex]
                        if (open <= 0L || payment.amountCents > open) {
                            return "$label 结算 ${FormatUtils.formatPlainYuan(payment.amountCents)} 元超过当前应收"
                        }
                        settledIn[payment.fromIndex] += payment.amountCents
                    }
                }
            }
            val occursAt = payment.occurredAtMillis ?: draft.occurredAtMillis
            if (occursAt <= 0L) return "$label 时间无效"
        }
        return null
    }

    fun selfExpenseCents(event: EventWithDetails): Long = selfShareCentsByRootType(event, RootType.EXPENSE)

    fun selfIncomeCents(event: EventWithDetails): Long = selfShareCentsByRootType(event, RootType.INCOME)

    private fun selfShareCentsByRootType(event: EventWithDetails, rootType: RootType): Long {
        val selfId = event.selfParticipant?.id ?: return 0L
        val itemIds = event.items.filter { it.rootType == rootType }.map { it.id }.toSet()
        return event.shares.filter { it.participantId == selfId && it.itemId in itemIds }.sumOf { it.amountCents }
    }

    fun selfShareCents(event: EventWithDetails, itemId: Long): Long {
        val selfId = event.selfParticipant?.id ?: return 0L
        return event.shares.firstOrNull { it.itemId == itemId && it.participantId == selfId }?.amountCents ?: 0L
    }

    fun participantShareCents(event: EventWithDetails, itemId: Long, participantId: Long): Long =
        event.shares.firstOrNull { it.itemId == itemId && it.participantId == participantId }?.amountCents ?: 0L

    fun computeBalances(event: EventWithDetails): List<EventBalance> = computeBalances(
        eventId = event.event.id,
        eventTitle = event.event.title,
        occurredAtMillis = event.event.occurredAtMillis,
        participants = event.participants,
        items = event.items,
        shares = event.shares,
        payments = event.payments
    )

    fun computeBalances(
        eventId: Long,
        eventTitle: String,
        occurredAtMillis: Long,
        participants: List<EventParticipantEntity>,
        items: List<EventItemEntity>,
        shares: List<EventItemShareEntity>,
        payments: List<EventPaymentEntity>
    ): List<EventBalance> {
        val self = participants.firstOrNull { it.isSelf } ?: return emptyList()
        val participantIds = participants.map { it.id }.toSet()
        val shareMap = shares.associate { (it.itemId to it.participantId) to it.amountCents }
        val owedToSelf = HashMap<Long, Long>()
        val owedBySelf = HashMap<Long, Long>()
        items.forEach { item ->
            val payerId = item.payerParticipantId.takeIf { it in participantIds } ?: return@forEach
            val isIncome = item.rootType == RootType.INCOME
            if (payerId == self.id) {
                participants.filterNot { it.isSelf }.forEach { other ->
                    val amount = shareMap[item.id to other.id] ?: 0L
                    if (amount != 0L) {
                        if (isIncome) {
                            owedBySelf[other.id] = (owedBySelf[other.id] ?: 0L) + amount
                        } else {
                            owedToSelf[other.id] = (owedToSelf[other.id] ?: 0L) + amount
                        }
                    }
                }
            } else {
                val selfShare = shareMap[item.id to self.id] ?: 0L
                if (selfShare != 0L) {
                    if (isIncome) {
                        owedToSelf[payerId] = (owedToSelf[payerId] ?: 0L) + selfShare
                    } else {
                        owedBySelf[payerId] = (owedBySelf[payerId] ?: 0L) + selfShare
                    }
                }
            }
        }
        val settledOut = HashMap<Long, Long>()
        val settledIn = HashMap<Long, Long>()
        payments.filter { it.kind == EventPaymentKind.SETTLEMENT }.forEach { payment ->
            val from = payment.fromParticipantId
            val to = payment.toParticipantId ?: return@forEach
            if (from !in participantIds || to !in participantIds) return@forEach
            when {
                from == self.id && to != self.id ->
                    settledOut[to] = (settledOut[to] ?: 0L) + payment.amountCents
                to == self.id && from != self.id ->
                    settledIn[from] = (settledIn[from] ?: 0L) + payment.amountCents
            }
        }
        return participants
            .filterNot { it.isSelf }
            .sortedBy { it.sortOrder }
            .mapNotNull { other ->
                val obligation = (owedToSelf[other.id] ?: 0L) - (owedBySelf[other.id] ?: 0L)
                val out = settledOut[other.id] ?: 0L
                val incoming = settledIn[other.id] ?: 0L
                if (obligation == 0L && out == 0L && incoming == 0L) return@mapNotNull null
                val signedOpen = obligation + out - incoming
                val sameDirection = obligation != 0L && signedOpen != 0L && (signedOpen > 0L) == (obligation > 0L)
                val direction = when {
                    signedOpen > 0L -> EventBalanceDirection.RECEIVABLE
                    signedOpen < 0L -> EventBalanceDirection.PAYABLE
                    obligation > 0L -> EventBalanceDirection.RECEIVABLE
                    else -> EventBalanceDirection.PAYABLE
                }
                // 分摊/结算属于同一活动：若后续修改分摊导致已结算超过新往来，超出部分自动转为反向往来。
                val original: Long
                val settled: Long
                when {
                    signedOpen == 0L -> {
                        original = abs(obligation)
                        settled = original
                    }
                    sameDirection && abs(signedOpen) <= abs(obligation) -> {
                        original = abs(obligation)
                        settled = (original - abs(signedOpen)).coerceAtLeast(0L)
                    }
                    else -> {
                        original = abs(signedOpen)
                        settled = 0L
                    }
                }
                val open = abs(signedOpen)
                val status = when {
                    open == 0L -> EventBalanceStatus.SETTLED
                    settled > 0L -> EventBalanceStatus.PARTIAL
                    else -> EventBalanceStatus.OPEN
                }
                EventBalance(
                    eventId = eventId,
                    eventTitle = eventTitle,
                    occurredAtMillis = occurredAtMillis,
                    participantId = other.id,
                    participantName = other.name,
                    personId = other.personId,
                    direction = direction,
                    originalCents = original,
                    settledCents = settled,
                    openCents = open,
                    status = status
                )
            }
    }

    fun validateSettlement(balance: EventBalance, amountCents: Long, fromSelf: Boolean): String? {
        if (amountCents <= 0L) return "结算金额必须大于 0"
        if (balance.openCents <= 0L) return "该往来已结清"
        if (amountCents > balance.openCents) {
            return "结算金额不能超过未结 ${FormatUtils.formatPlainYuan(balance.openCents)} 元"
        }
        val allowed = when (balance.direction) {
            EventBalanceDirection.RECEIVABLE -> !fromSelf
            EventBalanceDirection.PAYABLE -> fromSelf
        }
        if (!allowed) {
            return if (balance.direction == EventBalanceDirection.RECEIVABLE) {
                "这笔是应收，应由 ${balance.participantName} 付给“我”"
            } else {
                "这笔是应付，应由“我”付给 ${balance.participantName}"
            }
        }
        return null
    }

    fun isEmptyEvent(event: EventWithDetails): Boolean = event.items.isEmpty()

    fun hasSettlementForParticipant(event: EventWithDetails, participantId: Long): Boolean =
        event.payments.any {
            it.kind == EventPaymentKind.SETTLEMENT &&
                (it.fromParticipantId == participantId || it.toParticipantId == participantId)
        }
}
