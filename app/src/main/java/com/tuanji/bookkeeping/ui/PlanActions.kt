package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.DraftSnapshotEntry
import com.tuanji.bookkeeping.domain.EventBalance
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.domain.RecurringBillMath
import com.tuanji.bookkeeping.domain.RecurringCycleKind
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

internal class PlanActions(
    private val runtime: LedgerRuntime,
    private val uiState: StateFlow<TuanJiUiState>,
    private val themePrefs: ThemePreferences,
    private val review: ReviewActions
) {
    private val confirmingTemplateKeys = ConcurrentHashMap.newKeySet<Long>()

    fun saveTemplate(template: TemplateEntity, done: (Boolean) -> Unit = {}) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch done(false)
            runCatchingCancellable { repo.saveTemplate(template) }
                .onSuccess { done(true); runtime.showToast("已保存为常用模板") }
                .onFailure { err -> done(false); runtime.showToast("模板保存失败：${err.message ?: "未知错误"}") }
        }
    }

    fun deleteTemplate(id: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteTemplate(id) }
                .onSuccess { runtime.showToast("已删除该常用模板") }
                .onFailure { err -> runtime.showToast("删除模板失败：${err.message ?: "未知错误"}") }
        }
    }

    fun touchTemplate(id: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.markTemplateUsed(id) }
        }
    }

    fun quickAddTemplate(template: TemplateEntity) {
        if (!confirmingTemplateKeys.add(template.id)) return
        runtime.scope.launch {
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                val state = uiState.value
                val catalog = DraftCatalog(
                    categories = state.categories.filterNot { it.isArchived },
                    ledgers = state.ledgers.filterNot { it.isArchived },
                    platforms = state.platforms.filterNot { it.isArchived },
                    paymentAccounts = state.paymentAccounts.filterNot { it.isArchived },
                    people = state.people.filterNot { it.isArchived }
                )
                val now = System.currentTimeMillis()
                val transactionDraft = TransactionDraftFactory.fromTemplate(template, catalog, now)
                val id = runCatchingCancellable {
                    repo.saveDraft(
                        draft = transactionDraft,
                        learning = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL)
                    )
                }.getOrElse { err ->
                    runtime.showToast("快捷记账失败：${err.message ?: "未知错误"}")
                    return@launch
                }
                repo.markTemplateUsed(template.id)
                val saved = runCatchingCancellable { repo.getTransactionById(id) }.getOrNull()
                if (saved != null) {
                    runCatchingCancellable {
                        review.reconcileAfterConfirmedSources(
                            repo = repo,
                            confirmedEntries = listOf(
                                ReconciliationAdapters.fromTransaction(
                                    tx = saved,
                                    categoryNames = state.allCategories.associate { it.id to it.name },
                                    accountNames = state.allPaymentAccounts.associate { it.id to it.name }
                                )
                            ),
                            epoch = repo.currentLedgerEpoch()
                        )
                    }
                }
                runtime.showToast("已按模板「${template.name}」记一笔 ${FormatUtils.formatYuan(template.amountCents)}")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("快捷记账失败：${err.message ?: "未知错误"}")
            } finally {
                confirmingTemplateKeys.remove(template.id)
            }
        }
    }

    fun refreshRecurringOccurrences() {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.generateDueRecurringOccurrences() }
        }
    }

    fun saveRecurringBill(rule: RecurringBillEntity, onSuccess: () -> Unit = {}) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.saveRecurringBill(rule) }
                .onSuccess {
                    runtime.showToast("周期账单已保存，到期会先生成待确认预期")
                    onSuccess()
                }
                .onFailure { err -> runtime.showToast("周期账单保存失败：${err.message ?: "未知错误"}") }
        }
    }

    fun confirmRecurringOccurrence(occurrence: RecurringOccurrenceEntity, actualAmountCents: Long? = null) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.confirmRecurringOccurrence(occurrence.id, actualAmountCents = actualAmountCents) }
                .onSuccess { runtime.showToast("预期已确认入账 ✅") }
                .onFailure { err -> runtime.showToast("确认入账失败：${err.message ?: "未知错误"}") }
        }
    }

    fun undoRecurringOccurrence(occurrence: RecurringOccurrenceEntity) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.undoRecurringOccurrence(occurrence.id) }
                .onSuccess { done ->
                    runtime.showToast(if (done) "已撤销本期入账，预期恢复待确认" else "只有已入账的预期可以撤销")
                }
                .onFailure { err -> runtime.showToast("撤销失败：${err.message ?: "未知错误"}") }
        }
    }

    fun skipRecurringOccurrence(occurrence: RecurringOccurrenceEntity) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.skipRecurringOccurrence(occurrence.id) }
                .onSuccess { runtime.showToast("已跳过本期预期，不写入正式账本") }
                .onFailure { err -> runtime.showToast("跳过失败：${err.message ?: "未知错误"}") }
        }
    }

    fun cancelRecurringBill(rule: RecurringBillEntity) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.cancelRecurringBill(rule.id) }
                .onSuccess { runtime.showToast("已取消续费/周期规则，后续不再生成预期") }
                .onFailure { err -> runtime.showToast("取消失败：${err.message ?: "未知错误"}") }
        }
    }

    /** 从独立资产盘点的订阅生成周期规则：盘点保持独立，续费到期先生成预期，不自动入账。 */
    fun createRecurringFromSubscription(item: AmortizationItemEntity) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            val state = uiState.value
            val categoryId = state.categories.firstOrNull {
                it.rootType == RootType.EXPENSE &&
                    (it.name.contains(item.categoryLabel) || item.categoryLabel.contains(it.name))
            }?.id
                ?: state.categories.firstOrNull {
                    it.rootType == RootType.EXPENSE &&
                        (it.name.contains("AI") && item.categoryLabel.contains("AI", ignoreCase = true))
                }?.id
                ?: state.categories.firstOrNull { it.rootType == RootType.EXPENSE && it.name.contains("订阅") }?.id
                ?: PendingCategories.idFor(RootType.EXPENSE)
            val mappedCycle = RecurringBillMath.cycleForDays(item.cycleDays)
            if (mappedCycle == null) {
                runtime.showToast("订阅周期 ${item.cycleDays} 天暂不支持自动映射，请在「周期账单」手动新增")
                return@launch
            }
            if (item.purchasePriceCents <= 0L) {
                runtime.showToast("订阅金额必须大于 0 才能生成周期规则")
                return@launch
            }
            val cycle = when (mappedCycle.first) {
                RecurringCycleKind.DAILY -> com.tuanji.bookkeeping.data.model.RecurringCycle.DAILY
                RecurringCycleKind.WEEKLY -> com.tuanji.bookkeeping.data.model.RecurringCycle.WEEKLY
                RecurringCycleKind.MONTHLY -> com.tuanji.bookkeeping.data.model.RecurringCycle.MONTHLY
                RecurringCycleKind.QUARTERLY -> com.tuanji.bookkeeping.data.model.RecurringCycle.QUARTERLY
                RecurringCycleKind.YEARLY -> com.tuanji.bookkeeping.data.model.RecurringCycle.YEARLY
                RecurringCycleKind.CUSTOM_DAYS -> com.tuanji.bookkeeping.data.model.RecurringCycle.CUSTOM_DAYS
            }
            val nextDue = runCatching { AmortizationCalculator.calculate(item).nextRenewalDateMillis }.getOrNull()
                ?: System.currentTimeMillis()
            val defaultLedgerId = state.ledgers.firstOrNull { it.isDefault }?.id ?: state.ledgers.firstOrNull()?.id
            val rule = RecurringBillEntity(
                title = item.name,
                rootType = RootType.EXPENSE,
                amountCents = item.purchasePriceCents,
                categoryId = categoryId,
                merchant = item.name,
                paymentAccountId = state.lastPaymentAccountId,
                ledgerId = defaultLedgerId,
                cycle = cycle,
                intervalCount = mappedCycle.second,
                startAtMillis = nextDue,
                sourceAmortizationItemId = item.id,
                accountLabel = item.accountLabel
            )
            runCatchingCancellable { repo.saveRecurringBill(rule) }
                .onSuccess { runtime.showToast("续费周期规则已就绪：到期先生成预期，确认后才入账") }
                .onFailure { err -> runtime.showToast("生成周期规则失败：${err.message ?: "未知错误"}") }
        }
    }

    fun saveEvent(draft: EventDraft, onComplete: (Boolean) -> Unit = {}) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: run { onComplete(false); return@launch }
            val stateBefore = uiState.value
            runCatchingCancellable { repo.saveEvent(draft) }
                .onSuccess { result ->
                    val savedTxs = result.transactionIds.mapNotNull { id ->
                        runCatchingCancellable { repo.getTransactionById(id) }.getOrNull()
                    }
                    if (savedTxs.isNotEmpty()) {
                        runCatchingCancellable {
                            review.reconcileAfterConfirmedSources(
                                repo = repo,
                                confirmedEntries = savedTxs.map { saved ->
                                    ReconciliationAdapters.fromTransaction(
                                        tx = saved,
                                        categoryNames = stateBefore.allCategories.associate { it.id to it.name },
                                        accountNames = stateBefore.allPaymentAccounts.associate { it.id to it.name }
                                    )
                                },
                                epoch = repo.currentLedgerEpoch()
                            )
                        }
                    }
                    if (draft.selfPaymentAccountId != null) {
                        themePrefs.setLastPaymentAccountId(draft.selfPaymentAccountId)
                    }
                    val successText = if (draft.id != 0L) {
                        "活动已更新（${draft.items.size} 个项目）"
                    } else {
                        "活动已保存（${draft.items.size} 个项目）"
                    }
                    runtime.showToast(successText)
                    onComplete(true)
                }
                .onFailure { err ->
                    runtime.showToast(err.message ?: "保存失败")
                    onComplete(false)
                }
        }
    }

    fun settleEventBalance(
        balance: EventBalance,
        amountCents: Long,
        accountId: Long,
        occurredAtMillis: Long? = null,
        platformId: Long? = null,
        note: String = ""
    ) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable {
                repo.settleEventBalance(
                    eventId = balance.eventId,
                    participantId = balance.participantId,
                    amountCents = amountCents,
                    accountId = accountId,
                    occurredAtMillis = occurredAtMillis ?: System.currentTimeMillis(),
                    platformId = platformId,
                    note = note
                )
            }
                .onSuccess {
                    val action = if (balance.direction == EventBalanceDirection.PAYABLE) "付款" else "回款"
                    runtime.showToast("已登记活动$action ${FormatUtils.formatYuan(amountCents)}（不计收支）")
                }
                .onFailure { err -> runtime.showToast("登记结算失败：${err.message ?: "未知错误"}") }
        }
    }

    fun voidEventSettlement(eventId: Long, paymentId: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.voidEventSettlement(eventId, paymentId) }
                .onSuccess { runtime.showToast("已撤销该笔结算，往来已重新计算") }
                .onFailure { err -> runtime.showToast("撤销结算失败：${err.message ?: "未知错误"}") }
        }
    }

    fun deleteEvent(eventId: Long, waiveUnsettled: Boolean = false) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteEvent(eventId, waiveUnsettled) }
                .onSuccess {
                    runtime.showToast(if (waiveUnsettled) "已放弃未结清往来并删除活动（30 天内可还原）" else "活动已移入回收站（30 天内可还原）")
                }
                .onFailure { err -> runtime.showToast(err.message ?: "删除失败") }
        }
    }

    fun restoreEvent(eventId: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.restoreEvent(eventId) }
                .onSuccess { runtime.showToast("已还原活动及其分项") }
                .onFailure { err -> runtime.showToast(err.message ?: "恢复失败") }
        }
    }

    fun permanentlyDeleteEvent(eventId: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.permanentlyDeleteEvent(eventId) }
                .onSuccess { runtime.showToast("已彻底删除该活动") }
                .onFailure { err -> runtime.showToast("删除失败：${err.message ?: "未知错误"}") }
        }
    }

    fun saveSnapshotPeriod(
        periodId: Long?,
        title: String,
        recordedAtMillis: Long,
        note: String,
        entries: List<DraftSnapshotEntry>,
        onSaved: (Long) -> Unit
    ) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.saveSnapshotPeriod(periodId, title, recordedAtMillis, note, entries) }
                .onSuccess {
                    onSaved(it)
                    val net = entries.sumOf { if (it.isLiability) -it.balanceCents else it.balanceCents }
                    val amount = if (uiState.value.hideAssetAmounts) "" else " · 净资产 ${FormatUtils.formatYuan(net)}"
                    runtime.showToast("已保存盘点「$title」$amount")
                }
                .onFailure { err -> runtime.showToast("保存失败：${err.message ?: "未知错误"}") }
        }
    }

    fun deleteSnapshotPeriod(period: AssetSnapshotPeriodEntity) =
        runtime.runRepoWrite("删除盘点失败", "已删除该期盘点") { repo -> repo.deleteSnapshotPeriod(period) }

    fun saveAmortizationItem(item: AmortizationItemEntity, onSaved: (Long) -> Unit) {
        val kind = if (item.itemType == com.tuanji.bookkeeping.data.model.AmortizationItemType.SUBSCRIPTION) "订阅" else "物品"
        val amount = if (uiState.value.hideAssetAmounts) "" else " · ${FormatUtils.formatYuan(item.purchasePriceCents)}"
        val action = if (item.id == 0L) "已添加" else "已更新"
        runtime.runRepoWrite("保存${kind}失败", "$action$kind「${item.name}」$amount") { repo ->
            onSaved(repo.saveAmortizationItem(item))
        }
    }

    fun deleteAmortizationItem(item: AmortizationItemEntity) =
        runtime.runRepoWrite("移除物品失败", "已移除物品") { repo -> repo.deleteAmortizationItem(item) }

    fun incrementUsage(itemId: Long) =
        runtime.runRepoWrite("打卡失败", "打卡 +1 次 ✨") { repo -> repo.incrementAmortizationUsage(itemId) }
}
