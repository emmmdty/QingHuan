package com.tuanji.bookkeeping.data.repository

import androidx.room.withTransaction
import com.tuanji.bookkeeping.core.model.TransactionUid
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.EventEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemShareEntity
import com.tuanji.bookkeeping.data.local.entity.EventLedgerCrossRef
import com.tuanji.bookkeeping.data.local.entity.EventParticipantEntity
import com.tuanji.bookkeeping.data.local.entity.EventPaymentEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventItemDraft
import com.tuanji.bookkeeping.domain.EventParticipantDraft
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/**
 * AA 活动账单元仓库：负责活动、参与者、分项、分摊、往来结算与关联流水的原子事务维护。
 */
class EventRepository(
    private val db: TuanJiDatabase,
    @Suppress("UNUSED_PARAMETER") private val draftWriter: TransactionDraftWriter,
    private val personalMemory: PersonalMemoryStore = PersonalMemoryStore(db),
    private val staleAttachmentCleaner: suspend (List<String>) -> Unit = {}
) {
    fun observeEventsWithDetails(): Flow<List<EventWithDetails>> =
        db.eventDao().observeActiveWithDetails().distinctUntilChanged()

    fun observeDeletedEventsWithDetails(): Flow<List<EventWithDetails>> =
        db.eventDao().observeDeletedWithDetails().distinctUntilChanged()

    suspend fun getEventWithDetails(eventId: Long): EventWithDetails? = withContext(Dispatchers.IO) {
        db.eventDao().getWithDetailsById(eventId)
    }

    suspend fun getAllEventsWithDetailsIncludingDeleted(): List<EventWithDetails> = withContext(Dispatchers.IO) {
        db.eventDao().getAllWithDetailsIncludingDeleted()
    }

    /** 演示数据附带几组活动场景：他人代垫待付、我垫付部分已收、单人按分类拆分。 */
    suspend fun seedDemoEventsIfNeeded() = withContext(Dispatchers.IO) {
        if (db.eventDao().getAllEvents().isNotEmpty()) return@withContext
        val categories = db.categoryDao().getAllCategories()
        val excluded = categories.filter { it.rootType == RootType.EXCLUDED }.map { it.id }.toSet()
        fun expenseCat(name: String): Long? =
            categories.firstOrNull { it.rootType == RootType.EXPENSE && it.name == name && !PendingCategories.isPendingCategoryId(it.id) }?.id
                ?: categories.firstOrNull { it.rootType == RootType.EXPENSE && it.parentId != null && it.id !in excluded }?.id
        val mealCat = expenseCat("聚餐宵夜") ?: return@withContext
        val taxiCat = expenseCat("打车网约车") ?: mealCat
        val dailyCat = expenseCat("日用百货") ?: mealCat
        val snackCat = expenseCat("零食水果") ?: mealCat
        val ledgerId = db.ledgerDao().getActiveLedgers().firstOrNull { it.isDefault }?.id
        val accounts = db.paymentAccountDao().getAllAccounts()
        val zeroChange = accounts.firstOrNull { it.name == "微信零钱通" }?.id ?: accounts.firstOrNull()?.id
        val now = System.currentTimeMillis()
        runCatchingCancellable {
            // 场景 1：用户示例——林舟代垫 305.5，我微信群收款实付 101.67（餐饮 94.51 + 打车 7.16），应付待结清。
            saveEvent(
                EventDraft(
                    sourceDraftId = "demo-event-user-example",
                    title = "聚餐+打车 AA",
                    occurredAtMillis = now - 18L * 3_600_000L,
                    note = "3人聚餐及来回打车AA群收款",
                    ledgerIds = listOfNotNull(ledgerId),
                    participants = listOf(
                        EventParticipantDraft("我", isSelf = true),
                        EventParticipantDraft("林舟"),
                        EventParticipantDraft("同行人3")
                    ),
                    items = listOf(
                        EventItemDraft(
                            categoryId = mealCat,
                            title = "餐饮",
                            totalCents = 28_400L,
                            payerIndex = 1,
                            shares = listOf(9_451L, 9_474L, 9_475L),
                            note = "252元券+额外付32元"
                        ),
                        EventItemDraft(
                            categoryId = taxiCat,
                            title = "打车",
                            totalCents = 2_150L,
                            payerIndex = 1,
                            shares = listOf(716L, 717L, 717L),
                            note = "去9.3元+回12.2元"
                        )
                    ),
                    selfPaymentAccountId = zeroChange
                )
            )
            // 场景 2：我垫付三人火锅 300 元，甲已回款 100，乙仍待收。
            val hotpot = saveEvent(
                EventDraft(
                    sourceDraftId = "demo-event-self-front",
                    title = "三人火锅 AA",
                    occurredAtMillis = now - 2L * 86_400_000L,
                    note = "我垫付，甲已回款，乙待收",
                    ledgerIds = listOfNotNull(ledgerId),
                    participants = listOf(
                        EventParticipantDraft("我", isSelf = true),
                        EventParticipantDraft("甲"),
                        EventParticipantDraft("乙")
                    ),
                    items = listOf(
                        EventItemDraft(
                            categoryId = mealCat,
                            title = "火锅",
                            totalCents = 30_000L,
                            payerIndex = 0,
                            shares = listOf(10_000L, 10_000L, 10_000L)
                        )
                    ),
                    selfPaymentAccountId = zeroChange
                )
            )
            val hotpotDetails = db.eventDao().getWithDetailsById(hotpot.eventId)
            val jia = hotpotDetails?.let { EventAccounting.computeBalances(it).firstOrNull { b -> b.participantName == "甲" } }
            if (jia != null && zeroChange != null) {
                settleEventBalance(
                    eventId = hotpot.eventId,
                    participantId = jia.participantId,
                    amountCents = 10_000L,
                    accountId = zeroChange,
                    occurredAtMillis = now - 86_400_000L,
                    note = "微信回款"
                )
            }
            // 场景 3：单人活动按项目拆分两类支出（列表一条活动记录）。
            saveEvent(
                EventDraft(
                    sourceDraftId = "demo-event-solo-split",
                    title = "周末超市采购",
                    occurredAtMillis = now - 3L * 86_400_000L,
                    note = "按日用品/零食两个项目分摊",
                    ledgerIds = listOfNotNull(ledgerId),
                    participants = listOf(EventParticipantDraft("我", isSelf = true)),
                    items = listOf(
                        EventItemDraft(dailyCat, "日用百货", 18_000L, 0, listOf(18_000L)),
                        EventItemDraft(snackCat, "零食水果", 4_550L, 0, listOf(4_550L), note = "周末特价")
                    ),
                    selfPaymentAccountId = zeroChange
                )
            )
        }
    }

    /**
     * 活动账单元保存：同一事务写入活动、参与者、项目、分摊、资金流水与账本流水。
     * - 每个项目按“我”的分摊金额生成一条支出流水（统计/预算只按分项计一次）；
     * - 每个项目默认按付款人生成一条垫付记录；涉及本人的实际支付生成不计收支流水便于渠道对账；
     * - 同一 sourceDraftId 重复提交幂等。
     */
    suspend fun saveEvent(
        draft: EventDraft,
        nowMillis: Long = System.currentTimeMillis()
    ): BookkeepingRepository.EventSaveResult = withContext(Dispatchers.IO) {
        saveEventInTransaction(draft, nowMillis)
    }

    /** 事务内版本：不切换 Dispatcher，供 Room 事务内的 Harness 能力执行器直接复用当前事务线程。 */
    internal suspend fun saveEventInTransaction(
        draft: EventDraft,
        nowMillis: Long = System.currentTimeMillis()
    ): BookkeepingRepository.EventSaveResult {
        val validationError = EventAccounting.validateDraft(draft)
        require(validationError == null) { validationError ?: "活动草稿无效" }
        val categories = db.categoryDao().getAllCategories().associateBy { it.id }
        draft.items.forEachIndexed { index, item ->
            val cat = categories[item.categoryId]
            require(cat != null && (cat.rootType == RootType.EXPENSE || cat.rootType == RootType.INCOME)) {
                "第 ${index + 1} 个项目分类不存在或不是支出/收入分类"
            }
            require(item.rootType == cat.rootType) {
                "第 ${index + 1} 个项目根类型与分类不一致"
            }
        }
        return db.withTransaction {
            if (draft.id != 0L) {
                return@withTransaction updateEventInTransaction(draft, nowMillis)
            }
            val existingDraftEvent = draft.sourceDraftId?.takeIf { it.isNotBlank() }?.let {
                db.eventDao().getBySourceDraftId(it)
            }
            if (existingDraftEvent != null) {
                val details = db.eventDao().getWithDetailsById(existingDraftEvent.id)
                return@withTransaction BookkeepingRepository.EventSaveResult(
                    eventId = existingDraftEvent.id,
                    transactionIds = details?.transactions?.map { it.id } ?: emptyList()
                )
            }
            val validLedgerIds = db.ledgerDao().getAllLedgers().map { it.id }.toSet()
            val ledgerIds = draft.ledgerIds.distinct().filter { it in validLedgerIds }
            val title = draft.title.trim()
            val eventId = db.eventDao().insertEvent(
                EventEntity(
                    title = title,
                    occurredAtMillis = draft.occurredAtMillis,
                    note = draft.note.trim(),
                    createdAtMillis = nowMillis,
                    sourceDraftId = draft.sourceDraftId?.takeIf { it.isNotBlank() }
                )
            )
            if (ledgerIds.isNotEmpty()) {
                db.eventDao().insertLedgerRefs(ledgerIds.map { EventLedgerCrossRef(eventId, it) })
            }
            val participantIds = db.eventDao().insertParticipants(
                draft.participants.mapIndexed { idx, p ->
                    EventParticipantEntity(
                        eventId = eventId,
                        name = p.name.trim(),
                        personId = p.personId,
                        isSelf = p.isSelf,
                        sortOrder = idx
                    )
                }
            )
            val selfIndex = draft.participants.indexOfFirst { it.isSelf }
            val paymentCategoryId = resolveEventPaymentCategoryId()
            val txIds = mutableListOf<Long>()
            var attachmentAttached = false

            draft.items.forEachIndexed { index, itemDraft ->
                val itemId = db.eventDao().insertItems(
                    listOf(
                        EventItemEntity(
                            eventId = eventId,
                            categoryId = itemDraft.categoryId,
                            title = itemDraft.title.trim(),
                            totalCents = itemDraft.totalCents,
                            payerParticipantId = participantIds[itemDraft.payerIndex],
                            note = itemDraft.note.trim(),
                            sortOrder = index,
                            rootType = itemDraft.rootType
                        )
                    )
                ).first()
                db.eventDao().insertShares(
                    itemDraft.shares.mapIndexed { pIdx, amount ->
                        EventItemShareEntity(
                            eventId = eventId,
                            itemId = itemId,
                            participantId = participantIds[pIdx],
                            amountCents = amount
                        )
                    }
                )
                val selfShare = itemDraft.shares[selfIndex]
                if (selfShare > 0L) {
                    val attachHere = !attachmentAttached && draft.attachmentPaths.isNotEmpty()
                    val posting = TransactionEntity(
                        rootType = itemDraft.rootType,
                        amountCents = selfShare,
                        categoryId = itemDraft.categoryId,
                        occurredAtMillis = draft.occurredAtMillis,
                        merchant = title,
                        platformId = draft.selfPlatformId,
                        paymentAccountId = draft.selfPaymentAccountId,
                        note = itemDraft.note.trim().ifBlank { itemDraft.title.trim() },
                        createdByAi = false,
                        createdAtMillis = nowMillis,
                        stableId = TransactionUid.random().value,
                        sourceDraftId = "event:$eventId:item:$index",
                        eventId = eventId,
                        eventItemId = itemId
                    )
                    val postingId = db.transactionDao().insertTransaction(
                        posting.copy(dedupFingerprint = BillFingerprint.compute(posting))
                    )
                    if (ledgerIds.isNotEmpty()) {
                        db.transactionDao().insertLedgerRefs(
                            ledgerIds.map { TransactionLedgerCrossRef(postingId, it) }
                        )
                    }
                    if (attachHere) {
                        db.transactionDao().insertAttachments(
                            draft.attachmentPaths.mapIndexed { attIdx, path ->
                                TransactionAttachmentEntity(
                                    transactionId = postingId,
                                    localPath = path,
                                    sortOrder = attIdx
                                )
                            }
                        )
                        attachmentAttached = true
                    }
                    txIds += postingId
                }
            }

            val payments = EventAccounting.effectivePayments(draft)
            payments.forEachIndexed { index, payDraft ->
                val fromId = participantIds[payDraft.fromIndex]
                val toId = payDraft.toIndex?.let { participantIds[it] }
                val occurredAt = payDraft.occurredAtMillis ?: draft.occurredAtMillis
                val involvesSelf = when (payDraft.kind) {
                    EventPaymentKind.ADVANCE -> payDraft.fromIndex == selfIndex
                    EventPaymentKind.SETTLEMENT -> payDraft.fromIndex == selfIndex || payDraft.toIndex == selfIndex
                }
                val paymentId = db.eventDao().insertPayments(
                    listOf(
                        EventPaymentEntity(
                            eventId = eventId,
                            kind = payDraft.kind,
                            fromParticipantId = fromId,
                            toParticipantId = toId,
                            amountCents = payDraft.amountCents,
                            paymentAccountId = payDraft.paymentAccountId
                                ?: draft.selfPaymentAccountId.takeIf { involvesSelf },
                            platformId = payDraft.platformId
                                ?: draft.selfPlatformId.takeIf { involvesSelf },
                            occurredAtMillis = occurredAt,
                            note = payDraft.note.trim(),
                            createdAtMillis = nowMillis
                        )
                    )
                ).first()
                if (!involvesSelf) return@forEachIndexed
                val fromName = draft.participants[payDraft.fromIndex].name.trim()
                val toName = payDraft.toIndex?.let { draft.participants[it].name.trim() }.orEmpty()
                val fromIsSelf = payDraft.fromIndex == selfIndex
                val (merchant, noteText) = when (payDraft.kind) {
                    EventPaymentKind.ADVANCE -> title to buildString {
                        append("活动垫付 · ")
                        append(title)
                        if (payDraft.note.isNotBlank()) {
                            append(" · ")
                            append(payDraft.note.trim())
                        }
                    }
                    EventPaymentKind.SETTLEMENT -> if (fromIsSelf) {
                        toName to "活动结算 · $title → $toName"
                    } else {
                        fromName to "活动回款 · $title ← $fromName"
                    }
                }
                val paymentTx = TransactionEntity(
                    rootType = RootType.EXCLUDED,
                    amountCents = payDraft.amountCents,
                    categoryId = paymentCategoryId,
                    occurredAtMillis = occurredAt,
                    merchant = merchant,
                    platformId = payDraft.platformId ?: draft.selfPlatformId,
                    paymentAccountId = payDraft.paymentAccountId ?: draft.selfPaymentAccountId,
                    note = noteText,
                    createdByAi = false,
                    createdAtMillis = nowMillis,
                    stableId = TransactionUid.random().value,
                    sourceDraftId = "event:$eventId:payment:$index",
                    eventId = eventId,
                    eventPaymentId = paymentId
                )
                val paymentTxId = db.transactionDao().insertTransaction(
                    paymentTx.copy(dedupFingerprint = BillFingerprint.compute(paymentTx))
                )
                if (ledgerIds.isNotEmpty()) {
                    db.transactionDao().insertLedgerRefs(
                        ledgerIds.map { TransactionLedgerCrossRef(paymentTxId, it) }
                    )
                }
                db.eventDao().setPaymentLinkedTransaction(paymentId, paymentTxId)
                txIds += paymentTxId
            }
            BookkeepingRepository.EventSaveResult(eventId = eventId, transactionIds = txIds)
        }
    }

    /**
     * 编辑已有活动：保留活动 ID、参与者/项目 ID 与已有结算流水及其不计收支流水；
     * 已有分项入账流水原地更新（保留 stableId/附件），新增/删除项目同步增删分项流水，
     * 垫付流水按最新项目与付款人重建。结算与修订后的分摊仍挂在同一活动下，超出部分自动转为反向往来。
     */
    private suspend fun updateEventInTransaction(
        draft: EventDraft,
        nowMillis: Long
    ): BookkeepingRepository.EventSaveResult {
        require(draft.payments.none { it.kind == EventPaymentKind.SETTLEMENT }) {
            "编辑活动时结算请通过登记/撤销结算维护"
        }
        val existing = db.eventDao().getWithDetailsById(draft.id)
            ?: throw IllegalStateException("活动不存在或已被彻底删除")
        require(existing.event.deletedAtMillis == null) { "回收站中的活动请先还原再编辑" }
        val existingParticipants = existing.participants.associateBy { it.id }
        val existingItems = existing.items.associateBy { it.id }
        val existingSelfId = existing.participants.firstOrNull { it.isSelf }?.id
            ?: throw IllegalStateException("原活动缺少“我”参与者")
        val draftParticipantIds = mutableSetOf<Long>()
        draft.participants.forEach { participant ->
            if (participant.id != 0L) {
                require(participant.id in existingParticipants) { "参与者 ID ${participant.id} 不属于当前活动" }
                require(draftParticipantIds.add(participant.id)) { "参与者 ID 重复" }
            }
        }
        require(draft.participants.any { it.id == existingSelfId && it.isSelf }) { "编辑活动不能移除“我”" }
        val removedParticipantIds = existingParticipants.keys - draftParticipantIds
        removedParticipantIds.forEach { pid ->
            val participant = existingParticipants.getValue(pid)
            if (EventAccounting.hasSettlementForParticipant(existing, pid)) {
                throw IllegalStateException(
                    "参与者「${participant.name}」已有结算流水，请先在活动详情撤销结算后再移除"
                )
            }
        }
        val keptItemIds = mutableSetOf<Long>()
        draft.items.forEach { item ->
            if (item.id != 0L) {
                require(item.id in existingItems) { "项目 ID ${item.id} 不属于当前活动" }
                require(keptItemIds.add(item.id)) { "项目 ID 重复" }
            }
        }
        val removedItemIds = existingItems.keys - keptItemIds
        val validLedgerIds = db.ledgerDao().getAllLedgers().map { it.id }.toSet()
        val ledgerIds = (if (draft.ledgerIds.isNotEmpty()) draft.ledgerIds else existing.ledgers.map { it.id })
            .distinct()
            .filter { it in validLedgerIds }
        val title = draft.title.trim()
        val newSelfIndex = draft.participants.indexOfFirst { it.isSelf }
        val preservedAttachmentPaths = existing.transactions
            .flatMap { tx -> db.transactionDao().getAttachmentsForTransaction(tx.id) }
            .sortedBy { it.sortOrder }
            .map { it.localPath }
        val attachmentPaths = if (draft.attachmentPaths.isNotEmpty()) draft.attachmentPaths else preservedAttachmentPaths
        val existingPostings = existing.transactions
            .filter { it.eventItemId != null }
            .associateBy { it.eventItemId!! }

        // 重建垫付流水：删除旧垫付记录及本人垫付对应的不计收支流水；已有结算流水保留。
        existing.payments
            .filter { it.kind == EventPaymentKind.ADVANCE }
            .forEach { payment ->
                payment.linkedTransactionId?.let { txId -> db.transactionDao().hardDeleteById(txId) }
                db.eventDao().deletePaymentById(payment.id)
            }
        // 删除被移除项目与本人份额归零项目的分项支出流水。
        removedItemIds.forEach { itemId ->
            existingPostings[itemId]?.let { posting -> db.transactionDao().hardDeleteById(posting.id) }
        }
        draft.items.forEach { item ->
            if (item.id != 0L && item.shares[newSelfIndex] <= 0L) {
                existingPostings[item.id]?.let { posting -> db.transactionDao().hardDeleteById(posting.id) }
            }
        }

        db.eventDao().updateEvent(
            existing.event.copy(
                title = title,
                occurredAtMillis = draft.occurredAtMillis,
                note = draft.note.trim()
            )
        )
        if (draft.ledgerIds.isNotEmpty()) {
            db.eventDao().clearLedgerRefs(draft.id)
            if (ledgerIds.isNotEmpty()) {
                db.eventDao().insertLedgerRefs(ledgerIds.map { EventLedgerCrossRef(draft.id, it) })
            }
        }

        // 参与者保留原 ID；先清空分摊与子项，再按草稿重建。
        db.eventDao().deleteSharesForEvent(draft.id)
        db.eventDao().deleteItemsForEvent(draft.id)
        db.eventDao().deleteParticipantsForEvent(draft.id)
        val participantIds = db.eventDao().insertParticipants(
            draft.participants.mapIndexed { idx, participant ->
                EventParticipantEntity(
                    id = participant.id,
                    eventId = draft.id,
                    name = participant.name.trim(),
                    personId = participant.personId,
                    isSelf = participant.isSelf,
                    sortOrder = idx
                )
            }
        )
        val itemIds = db.eventDao().insertItems(
            draft.items.mapIndexed { idx, item ->
                EventItemEntity(
                    id = item.id,
                    eventId = draft.id,
                    categoryId = item.categoryId,
                    title = item.title.trim(),
                    totalCents = item.totalCents,
                    payerParticipantId = participantIds[item.payerIndex],
                    note = item.note.trim(),
                    sortOrder = idx,
                    rootType = item.rootType
                )
            }
        )
        val shareRows = mutableListOf<EventItemShareEntity>()
        draft.items.forEachIndexed { index, item ->
            item.shares.forEachIndexed { pIdx, amount ->
                shareRows += EventItemShareEntity(
                    eventId = draft.id,
                    itemId = itemIds[index],
                    participantId = participantIds[pIdx],
                    amountCents = amount
                )
            }
        }
        if (shareRows.isNotEmpty()) db.eventDao().insertShares(shareRows)

        // 分项支出流水：已有项目原地更新并保留 stableId/附件关联；新项目新建流水。
        val postingIds = mutableListOf<Long>()
        draft.items.forEachIndexed { index, itemDraft ->
            val itemId = itemIds[index]
            val selfShare = itemDraft.shares[newSelfIndex]
            if (selfShare <= 0L) return@forEachIndexed
            val oldPosting = itemDraft.id.takeIf { it != 0L }?.let { existingPostings[it] }
            val postingId = if (oldPosting != null) {
                val updated = oldPosting.copy(
                    rootType = itemDraft.rootType,
                    amountCents = selfShare,
                    categoryId = itemDraft.categoryId,
                    occurredAtMillis = draft.occurredAtMillis,
                    merchant = title,
                    platformId = draft.selfPlatformId ?: oldPosting.platformId,
                    paymentAccountId = draft.selfPaymentAccountId ?: oldPosting.paymentAccountId,
                    note = itemDraft.note.trim().ifBlank { itemDraft.title.trim() },
                    deletedAtMillis = null,
                    eventId = draft.id,
                    eventItemId = itemId
                )
                db.transactionDao().updateTransaction(
                    updated.copy(dedupFingerprint = BillFingerprint.compute(updated))
                )
                oldPosting.id
            } else {
                val posting = TransactionEntity(
                    rootType = itemDraft.rootType,
                    amountCents = selfShare,
                    categoryId = itemDraft.categoryId,
                    occurredAtMillis = draft.occurredAtMillis,
                    merchant = title,
                    platformId = draft.selfPlatformId,
                    paymentAccountId = draft.selfPaymentAccountId,
                    note = itemDraft.note.trim().ifBlank { itemDraft.title.trim() },
                    createdByAi = false,
                    createdAtMillis = nowMillis,
                    stableId = TransactionUid.random().value,
                    sourceDraftId = "event:${draft.id}:item:$itemId",
                    eventId = draft.id,
                    eventItemId = itemId
                )
                db.transactionDao().insertTransaction(
                    posting.copy(dedupFingerprint = BillFingerprint.compute(posting))
                )
            }
            if (draft.ledgerIds.isNotEmpty()) {
                db.transactionDao().clearLedgerRefs(postingId)
                if (ledgerIds.isNotEmpty()) {
                    db.transactionDao().insertLedgerRefs(
                        ledgerIds.map { TransactionLedgerCrossRef(postingId, it) }
                    )
                }
            }
            postingIds += postingId
        }

        // 按最新项目重建垫付记录与本人垫付不计收支流水。
        val paymentCategoryId = resolveEventPaymentCategoryId()
        val payments = EventAccounting.effectivePayments(draft)
        payments.forEachIndexed { index, payDraft ->
            val fromId = participantIds[payDraft.fromIndex]
            val toId = payDraft.toIndex?.let { participantIds[it] }
            val occurredAt = payDraft.occurredAtMillis ?: draft.occurredAtMillis
            val involvesSelf = payDraft.fromIndex == newSelfIndex || payDraft.toIndex == newSelfIndex
            val paymentId = db.eventDao().insertPayments(
                listOf(
                    EventPaymentEntity(
                        eventId = draft.id,
                        kind = payDraft.kind,
                        fromParticipantId = fromId,
                        toParticipantId = toId,
                        amountCents = payDraft.amountCents,
                        paymentAccountId = payDraft.paymentAccountId
                            ?: draft.selfPaymentAccountId.takeIf { involvesSelf },
                        platformId = payDraft.platformId
                            ?: draft.selfPlatformId.takeIf { involvesSelf },
                        occurredAtMillis = occurredAt,
                        note = payDraft.note.trim(),
                        createdAtMillis = nowMillis
                    )
                )
            ).first()
            if (!involvesSelf) return@forEachIndexed
            val paymentTx = TransactionEntity(
                rootType = RootType.EXCLUDED,
                amountCents = payDraft.amountCents,
                categoryId = paymentCategoryId,
                occurredAtMillis = occurredAt,
                merchant = title,
                platformId = payDraft.platformId ?: draft.selfPlatformId,
                paymentAccountId = payDraft.paymentAccountId ?: draft.selfPaymentAccountId,
                note = buildString {
                    append("活动垫付 · ")
                    append(title)
                    if (payDraft.note.isNotBlank()) {
                        append(" · ")
                        append(payDraft.note.trim())
                    }
                },
                createdByAi = false,
                createdAtMillis = nowMillis,
                stableId = TransactionUid.random().value,
                sourceDraftId = "event:${draft.id}:payment:$index",
                eventId = draft.id,
                eventPaymentId = paymentId
            )
            val paymentTxId = db.transactionDao().insertTransaction(
                paymentTx.copy(dedupFingerprint = BillFingerprint.compute(paymentTx))
            )
            if (ledgerIds.isNotEmpty()) {
                db.transactionDao().insertLedgerRefs(
                    ledgerIds.map { TransactionLedgerCrossRef(paymentTxId, it) }
                )
            }
            db.eventDao().setPaymentLinkedTransaction(paymentId, paymentTxId)
        }

        // 附件只在首个有效分项流水上保存；活动编辑不删除用户原附件文件。
        db.transactionDao().getAllByEvent(draft.id).forEach { tx ->
            db.transactionDao().clearAttachments(tx.id)
        }
        postingIds.firstOrNull()?.let { firstPostingId ->
            if (attachmentPaths.isNotEmpty()) {
                db.transactionDao().insertAttachments(
                    attachmentPaths.mapIndexed { idx, path ->
                        TransactionAttachmentEntity(
                            transactionId = firstPostingId,
                            localPath = path,
                            sortOrder = idx
                        )
                    }
                )
            }
        }

        val activeIds = db.transactionDao().getAllByEvent(draft.id)
            .filter { it.deletedAtMillis == null }
            .map { it.id }
        return BookkeepingRepository.EventSaveResult(eventId = draft.id, transactionIds = activeIds)
    }

    /**
     * 登记活动往来结算：只允许按当前方向冲减未结金额；
     * 本人付款/收款生成不计收支流水并关联支付记录，不重复计入支出或收入。
     */
    suspend fun settleEventBalance(
        eventId: Long,
        participantId: Long,
        amountCents: Long,
        accountId: Long,
        occurredAtMillis: Long = System.currentTimeMillis(),
        platformId: Long? = null,
        note: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        settleEventBalanceInTransaction(
            eventId = eventId,
            participantId = participantId,
            amountCents = amountCents,
            accountId = accountId,
            occurredAtMillis = occurredAtMillis,
            platformId = platformId,
            note = note,
            nowMillis = nowMillis
        )
    }

    /** 事务内版本：不切换 Dispatcher，供 Room 事务内的 Harness 能力执行器直接复用当前事务线程。 */
    internal suspend fun settleEventBalanceInTransaction(
        eventId: Long,
        participantId: Long,
        amountCents: Long,
        accountId: Long,
        occurredAtMillis: Long = System.currentTimeMillis(),
        platformId: Long? = null,
        note: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): Long = db.withTransaction {
            val event = db.eventDao().getWithDetailsById(eventId)
                ?: throw IllegalStateException("活动不存在")
            require(event.event.deletedAtMillis == null) { "活动已在回收站，无法登记结算" }
            val balance = EventAccounting.computeBalances(event)
                .firstOrNull { it.participantId == participantId }
                ?: throw IllegalStateException("该参与者在活动中没有往来")
            val fromSelf = balance.direction == EventBalanceDirection.PAYABLE
            val validationError = EventAccounting.validateSettlement(balance, amountCents, fromSelf)
            require(validationError == null) { validationError ?: "结算无效" }
            val accountExists = db.paymentAccountDao().getAllAccounts().any { it.id == accountId }
            require(accountExists) { "请选择有效的收/付款账户" }
            val self = event.selfParticipant ?: throw IllegalStateException("活动缺少“我”")
            val other = event.participants.firstOrNull { it.id == participantId }
                ?: throw IllegalStateException("参与者不存在")
            val fromId: Long
            val toId: Long
            val baseNote = if (fromSelf) {
                fromId = self.id
                toId = participantId
                "活动结算 · ${event.event.title} → ${other.name}（${FormatUtils.formatPlainYuan(amountCents)} 元）"
            } else {
                fromId = participantId
                toId = self.id
                "活动回款 · ${event.event.title} ← ${other.name}（${FormatUtils.formatPlainYuan(amountCents)} 元）"
            }
            val noteText = if (note.isBlank()) baseNote else "$baseNote · ${note.trim()}"
            val paymentId = db.eventDao().insertPayments(
                listOf(
                    EventPaymentEntity(
                        eventId = eventId,
                        kind = EventPaymentKind.SETTLEMENT,
                        fromParticipantId = fromId,
                        toParticipantId = toId,
                        amountCents = amountCents,
                        paymentAccountId = accountId,
                        platformId = platformId,
                        occurredAtMillis = occurredAtMillis,
                        note = noteText,
                        createdAtMillis = nowMillis
                    )
                )
            ).first()
            val paymentTx = TransactionEntity(
                rootType = RootType.EXCLUDED,
                amountCents = amountCents,
                categoryId = resolveEventPaymentCategoryId(),
                occurredAtMillis = occurredAtMillis,
                merchant = other.name,
                platformId = platformId,
                paymentAccountId = accountId,
                note = noteText,
                createdByAi = false,
                createdAtMillis = nowMillis,
                stableId = TransactionUid.random().value,
                sourceDraftId = "event-settle:$paymentId",
                eventId = eventId,
                eventPaymentId = paymentId
            )
            val txId = db.transactionDao().insertTransaction(
                paymentTx.copy(dedupFingerprint = BillFingerprint.compute(paymentTx))
            )
            val ledgerIds = event.ledgers.map { it.id }.ifEmpty {
                listOfNotNull(
                    db.ledgerDao().getActiveLedgers().firstOrNull { it.isDefault }?.id
                        ?: db.ledgerDao().getActiveLedgers().firstOrNull()?.id
                )
            }
            if (ledgerIds.isNotEmpty()) {
                db.transactionDao().insertLedgerRefs(
                    ledgerIds.distinct().map { TransactionLedgerCrossRef(txId, it) }
                )
            }
            db.eventDao().setPaymentLinkedTransaction(paymentId, txId)
            txId
    }

    /** 撤销一笔活动结算：删除结算支付记录与其关联的不计收支流水，往来按当前分摊重新推导。 */
    suspend fun voidEventSettlement(eventId: Long, paymentId: Long) = withContext(Dispatchers.IO) {
        val attachmentPaths = mutableListOf<String>()
        db.withTransaction {
            val event = db.eventDao().getWithDetailsById(eventId)
                ?: throw IllegalStateException("活动不存在")
            require(event.event.deletedAtMillis == null) { "活动已在回收站，无法撤销结算" }
            val payment = event.payments.firstOrNull { it.id == paymentId }
                ?: throw IllegalStateException("结算流水不存在")
            require(payment.kind == EventPaymentKind.SETTLEMENT) { "只能撤销活动结算流水" }
            payment.linkedTransactionId?.let { txId ->
                val tx = db.transactionDao().getById(txId)
                if (tx != null) {
                    attachmentPaths += db.transactionDao().getAttachmentsForTransaction(txId).map { it.localPath }
                    personalMemory.removeEvidenceForTransaction(tx.stableId)
                    db.transactionDao().hardDeleteById(txId)
                }
            }
            db.eventDao().deletePaymentById(paymentId)
        }
        staleAttachmentCleaner(attachmentPaths)
    }

    suspend fun deleteEvent(eventId: Long, waiveUnsettled: Boolean = false) = withContext(Dispatchers.IO) {
        deleteEventInTransaction(eventId, waiveUnsettled)
    }

    /** 事务内版本：不切换 Dispatcher，供 Room 事务内的 Harness 能力执行器直接复用当前事务线程。 */
    internal suspend fun deleteEventInTransaction(eventId: Long, waiveUnsettled: Boolean = false) {
        db.withTransaction {
            val event = db.eventDao().getWithDetailsById(eventId)
                ?: throw IllegalStateException("活动不存在")
            if (event.event.deletedAtMillis != null) return@withTransaction
            val openCount = EventAccounting.computeBalances(event).count { it.openCents > 0L }
            if (openCount > 0 && !waiveUnsettled) {
                throw IllegalStateException("该活动还有 $openCount 笔未结清往来，请先结清或确认放弃往来后删除")
            }
            val now = System.currentTimeMillis()
            db.eventDao().softDeleteEvent(eventId, now)
            db.transactionDao().softDeleteByEvent(eventId, now)
            event.transactions.forEach { personalMemory.removeEvidenceForTransaction(it.stableId) }
        }
    }

    suspend fun restoreEvent(eventId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val event = db.eventDao().getEventById(eventId)
                ?: throw IllegalStateException("活动不存在或已被彻底删除")
            if (event.deletedAtMillis == null) return@withTransaction
            db.eventDao().restoreEvent(eventId)
            db.transactionDao().restoreByEvent(eventId)
        }
    }

    suspend fun permanentlyDeleteEvent(eventId: Long) = withContext(Dispatchers.IO) {
        val paths = mutableListOf<String>()
        db.withTransaction {
            db.eventDao().getEventById(eventId) ?: return@withTransaction
            val childTxs = db.transactionDao().getAllByEvent(eventId)
            childTxs.forEach { tx ->
                paths += db.transactionDao().getAttachmentsForTransaction(tx.id).map { it.localPath }
                personalMemory.removeEvidenceForTransaction(tx.stableId)
            }
            db.transactionDao().hardDeleteByEvent(eventId)
            db.eventDao().hardDeleteEvent(eventId)
        }
        staleAttachmentCleaner(paths)
    }

    private suspend fun resolveEventPaymentCategoryId(): Long {
        val excluded = db.categoryDao().getAllCategories().filter {
            it.rootType == RootType.EXCLUDED && !PendingCategories.isPendingCategoryId(it.id)
        }
        val l2 = excluded.filter { it.parentId != null }
        val advanceParent = excluded.firstOrNull { it.parentId == null && it.name.contains("往来") }
        val target = l2.firstOrNull { it.name.contains("AA") || it.name.contains("垫付") || it.name.contains("代付") }
            ?: advanceParent?.let { p -> l2.firstOrNull { it.parentId == p.id } }
            ?: l2.firstOrNull()
        return target?.id ?: PendingCategories.idFor(RootType.EXCLUDED)
    }
}
