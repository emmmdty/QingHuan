package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.CatalogAdapters
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueCatalog
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueDraft
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueEngine
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueInput
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueOutcome
import com.tuanji.bookkeeping.engine.bookkeeping.QueryContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

data class LocalConversationResult(
    val outcome: DialogueOutcome,
    val drafts: List<AiTransactionDraft>,
    val updatedDraft: AiTransactionDraft?,
    val query: QueryContext?
)

/**
 * app 实体 -> 纯引擎目录/草稿的适配层；不访问数据库，可在 JVM 测试中直接重放 T07 多轮场景。
 */
object LocalConversation {

    fun handle(
        text: String,
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        people: List<PersonEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>,
        today: String,
        referenceTimeMillis: Long? = null,
        zoneId: String = ZoneId.systemDefault().id,
        state: ConversationState = ConversationState(),
        sessionId: Long? = state.sessionId,
        ledgerEpoch: Long = state.ledgerEpoch,
        newDraftId: () -> String = { UUID.randomUUID().toString().take(8) }
    ): LocalConversationResult {
        val referenceDate = runCatching { LocalDate.parse(today) }.getOrElse { LocalDate.now() }
        val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() }
        val referenceMillis = referenceTimeMillis
            ?: referenceDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val catalog = buildCatalog(categories, ledgers, people, platforms, accounts)
        val outcome = DialogueEngine.handle(
            input = DialogueInput(
                text = text,
                referenceDate = referenceDate,
                referenceTimeMillis = referenceMillis,
                zoneId = zone.id,
                sessionId = sessionId,
                ledgerEpoch = ledgerEpoch
            ),
            catalog = catalog,
            state = state,
            newDraftId = newDraftId
        )
        return LocalConversationResult(
            outcome = outcome,
            drafts = outcome.drafts.map { toAiDraft(it) },
            updatedDraft = outcome.updatedDraft?.let { toAiDraft(it) },
            query = outcome.query
        )
    }

    fun buildCatalog(
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        people: List<PersonEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>
    ): DialogueCatalog = CatalogAdapters.dialogueCatalog(categories, ledgers, people, platforms, accounts)

    fun toAiDraft(draft: DialogueDraft): AiTransactionDraft = AiTransactionDraft(
        draftId = draft.draftId ?: UUID.randomUUID().toString().take(8),
        rootType = runCatching { RootType.valueOf(draft.rootType.trim().uppercase(Locale.ROOT)) }
            .getOrDefault(RootType.EXPENSE),
        amountYuan = (draft.amountCents ?: 0L) / 100.0,
        categoryName = draft.categoryName,
        ledgerNames = draft.ledgerNames,
        merchant = draft.merchant,
        platformName = draft.platformName,
        paymentAccountName = draft.paymentAccountName,
        personName = draft.personName,
        personId = draft.personId,
        note = draft.note,
        occurredDate = draft.occurredDate,
        occurredTime = draft.occurredTime
    )

    fun toDialogueDraft(draft: AiTransactionDraft): DialogueDraft = DialogueDraft(
        draftId = draft.draftId,
        rootType = draft.rootType.name,
        amountCents = FormatUtils.yuanDoubleToCents(draft.amountYuan),
        categoryName = draft.categoryName,
        ledgerNames = draft.ledgerNames,
        merchant = draft.merchant,
        platformName = draft.platformName,
        paymentAccountName = draft.paymentAccountName,
        personId = draft.personId,
        personName = draft.personName,
        personCandidates = emptyList(),
        occurredDate = draft.occurredDate,
        occurredTime = draft.occurredTime,
        note = draft.note,
        sourceText = draft.note
    )
}
