package com.tuanji.bookkeeping.ui

import android.app.Application
import android.net.Uri
import android.widget.Toast
import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.domain.BudgetAlertLevel
import com.tuanji.bookkeeping.domain.BudgetMath
import com.tuanji.bookkeeping.domain.EditorSavePayload
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

internal class TransactionActions(
    private val runtime: LedgerRuntime,
    private val uiState: StateFlow<TuanJiUiState>,
    private val appContext: Application,
    private val themePrefs: ThemePreferences,
    private val review: ReviewActions
) {
    fun setBudget(yearMonth: String, categoryId: Long, cents: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            if (cents <= 0L) {
                repo.deleteBudget(yearMonth, categoryId)
                runtime.showToast(if (categoryId == 0L) "已关闭该月总预算" else "已移除该月分类预算")
            } else {
                repo.upsertBudget(yearMonth, categoryId, cents)
                runtime.showToast(if (categoryId == 0L) "该月总预算已设为 ${FormatUtils.formatYuan(cents)}" else "分类预算已保存")
            }
        }
    }

    fun copyBudgetsFromPreviousMonth(yearMonth: String) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.copyBudgetsFromPreviousMonth(yearMonth) }
                .onSuccess { copied ->
                    runtime.showToast(if (copied > 0) "已沿用上月预算（$copied 项），可继续修改本月" else "上月没有可沿用的预算")
                }
                .onFailure { err -> runtime.showToast("沿用失败：${err.message ?: "未知错误"}") }
        }
    }

    fun saveEditorPayload(
        payload: EditorSavePayload,
        onComplete: (Boolean) -> Unit = {}
    ) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: run { onComplete(false); return@launch }
            val draft = payload.draft
            val stateBefore = uiState.value
            val occurredMillis = draft.occurredAt.resolvedEpochMillis()
            val date = FormatUtils.toLocalDate(occurredMillis)
            val (monthStart, monthEnd) = FormatUtils.monthRange(date.year, date.monthValue - 1)
            // 只加载本次账单所在月份的轻量实体用于预算提示；加载失败则不提示，避免误报
            val beforeMonthTxs = runCatchingCancellable { repo.getEntitiesInRange(monthStart, monthEnd) }.getOrNull()
            val remember = payload.rememberForLearning && draft.transferAccountId == null
            val learning = LearningOptions(
                origin = EvidenceOrigin.USER_ACTIVE,
                remember = remember,
                excludedFields = payload.excludedFromLearning
            )
            runCatchingCancellable {
                repo.saveDraft(draft = draft, learning = learning)
            }
                .onSuccess { savedId ->
                    val saved = runCatchingCancellable { repo.getTransactionById(savedId) }.getOrNull()
                    if (saved != null) {
                        runCatchingCancellable {
                            review.reconcileAfterConfirmedSources(
                                repo = repo,
                                confirmedEntries = listOf(
                                    ReconciliationAdapters.fromTransaction(
                                        tx = saved,
                                        categoryNames = stateBefore.allCategories.associate { it.id to it.name },
                                        accountNames = stateBefore.allPaymentAccounts.associate { it.id to it.name }
                                    )
                                ),
                                epoch = repo.currentLedgerEpoch()
                            )
                        }
                    }
                    draft.paymentAccountId.value?.let { themePrefs.setLastPaymentAccountId(it) }
                    val alert = saved?.let { buildBudgetAlertMessage(stateBefore, beforeMonthTxs, it) }
                    val successText = when {
                        draft.transferAccountId != null -> "转账已记录（不计收支）"
                        draft.existingTransactionId == null -> "记账成功 🎉"
                        else -> "账单已更新"
                    }
                    // 编辑器是独立 Dialog 窗口，Activity 底部 Snackbar 会被遮住；用系统 Toast 保证可见。
                    Toast.makeText(appContext, alert ?: successText, Toast.LENGTH_SHORT).show()
                    QuickBookkeepingWidgetProvider.requestRefresh(appContext)
                    onComplete(true)
                }
                .onFailure { err ->
                    Toast.makeText(appContext, err.message ?: "保存失败", Toast.LENGTH_SHORT).show()
                    onComplete(false)
                }
        }
    }

    fun deleteTransaction(tx: TransactionEntity) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteTransaction(tx) }
                .onSuccess {
                    runtime.showUndoToast(
                        msg = "已移入回收站（30 天内可还原）",
                        actionLabel = "撤销",
                        onAction = { restoreTransaction(tx.id) }
                    )
                }
                .onFailure { err -> runtime.showToast(err.message ?: "删除失败") }
        }
    }

    fun restoreTransaction(txId: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            val state = uiState.value
            val deleted = state.deletedTransactions.firstOrNull { it.transaction.id == txId }?.transaction
                ?: repo.getTransactionById(txId)
            if (deleted?.offsetTargetId != null) {
                val target = repo.getTransactionById(deleted.offsetTargetId)
                if (target == null || target.deletedAtMillis != null) {
                    runtime.showToast("原支出已删除或不在账本中，无法恢复该冲减记录")
                    return@launch
                }
                val otherOffsets = repo.getActiveOffsetsForTarget(target.id).filter { it.id != deleted.id }
                val remaining = LedgerMath.remainingRefundableCents(target.amountCents, otherOffsets)
                if (deleted.amountCents > remaining) {
                    runtime.showToast("原支出剩余可冲减额度不足，无法恢复该冲减记录")
                    return@launch
                }
            }
            runCatchingCancellable { repo.restoreTransaction(txId) }
                .onSuccess { runtime.showToast("已撤销删除，账单已还原 ✅") }
                .onFailure { err -> runtime.showToast(err.message ?: "恢复失败") }
        }
    }

    /**
     * 保存支出后检查对应月份的总预算 / 一级分类预算是否跨过 80% 警告或超支线。
     * [beforeMonthTxs] 是保存前该月份的轻量账单（只加载单月，不再依赖全量账单）；为 null 时跳过提示。
     */
    private fun buildBudgetAlertMessage(
        state: TuanJiUiState,
        beforeMonthTxs: List<TransactionEntity>?,
        savedTx: TransactionEntity
    ): String? {
        if (beforeMonthTxs == null) return null
        if (!state.aiReminders || savedTx.rootType != RootType.EXPENSE || state.budgets.isEmpty()) return null
        val date = FormatUtils.toLocalDate(savedTx.occurredAtMillis)
        val monthKey = java.time.YearMonth.from(date).toString()
        val monthBudgets = state.budgets.filter { it.yearMonth == monthKey }
        if (monthBudgets.isEmpty()) return null
        val beforeTxs = beforeMonthTxs
        val afterTxs = beforeTxs.filter { it.id != savedTx.id } + savedTx
        val beforeSummary = LedgerMath.summarize(beforeTxs)
        val afterSummary = LedgerMath.summarize(afterTxs)

        val messages = mutableListOf<String>()
        val totalBudget = monthBudgets.firstOrNull { it.categoryId == 0L }?.amountCents ?: 0L
        BudgetMath.crossedAlertLevel(beforeSummary.netExpenseCents, afterSummary.netExpenseCents, totalBudget)?.let { level ->
            messages += budgetAlertText("本月总预算", level, afterSummary.netExpenseCents, totalBudget)
        }

        val catMap = state.allCategories.associateBy { it.id }
        val l1Id = LedgerMath.l1CategoryId(savedTx.categoryId, catMap)
        val catBudget = monthBudgets.firstOrNull { it.categoryId == l1Id && l1Id != 0L }?.amountCents ?: 0L
        if (catBudget > 0L) {
            val beforeByL1 = LedgerMath.categoryTotalsByL1(beforeTxs, catMap, RootType.EXPENSE)
                .firstOrNull { it.categoryId == l1Id }?.netAmountCents ?: 0L
            val afterByL1 = LedgerMath.categoryTotalsByL1(afterTxs, catMap, RootType.EXPENSE)
                .firstOrNull { it.categoryId == l1Id }?.netAmountCents ?: 0L
            BudgetMath.crossedAlertLevel(beforeByL1, afterByL1, catBudget)?.let { level ->
                val catName = catMap[l1Id]?.name ?: "分类"
                messages += budgetAlertText("「$catName」预算", level, afterByL1, catBudget)
            }
        }
        return messages.takeIf { it.isNotEmpty() }?.joinToString("；")
    }

    private fun budgetAlertText(label: String, level: BudgetAlertLevel, spentCents: Long, budgetCents: Long): String {
        val spent = spentCents.coerceAtLeast(0L)
        val percent = ((spent * 100L) / budgetCents).toInt()
        return when (level) {
            BudgetAlertLevel.OVER -> "$label 已超支 ${FormatUtils.formatYuan(spent - budgetCents)}（已用 $percent%）"
            BudgetAlertLevel.WARNING -> "$label 已用 $percent%，剩 ${FormatUtils.formatYuan(budgetCents - spent)}"
        }
    }

    fun permanentlyDeleteTransaction(txId: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.permanentlyDeleteTransaction(txId) }
                .onSuccess { runtime.showToast("已彻底删除该笔账单") }
                .onFailure { err -> runtime.showToast("删除失败：${err.message ?: "未知错误"}") }
        }
    }

    fun emptyRecycleBin() {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.emptyRecycleBin() }
                .onSuccess { count ->
                    runtime.showToast(if (count > 0) "已清空回收站（$count 笔）" else "回收站已经是空的")
                }
                .onFailure { err -> runtime.showToast("清空回收站失败：${err.message ?: "未知错误"}") }
        }
    }

    suspend fun copyAttachmentUri(uri: Uri): String? = runtime.awaitRepo()?.copyUriToPrivateAttachment(uri)

    fun deleteUnsavedAttachment(path: String) {
        if (path.isBlank()) return
        runtime.scope.launch {
            runCatchingCancellable { runtime.awaitRepo()?.deleteUnsavedAttachment(path) }
        }
    }

    fun observeTransactionsInRange(startMillis: Long, endMillis: Long): Flow<List<TransactionWithDetails>> = flow {
        val repo = runtime.awaitRepo() ?: return@flow
        emitAll(repo.observeTransactionsInRange(startMillis, endMillis))
    }

    fun observeEntitiesInRange(startMillis: Long, endMillis: Long, ledgerId: Long?): Flow<List<TransactionEntity>> = flow {
        val repo = runtime.awaitRepo() ?: return@flow
        emitAll(repo.observeEntitiesInRange(startMillis, endMillis, ledgerId))
    }

    fun observeStatsInRange(startMillis: Long, endMillis: Long, ledgerId: Long?): Flow<List<TransactionEntity>> = flow {
        val repo = runtime.awaitRepo() ?: return@flow
        emitAll(repo.observeStatsInRange(startMillis, endMillis, ledgerId))
    }

    fun observeOffsetTotalForTarget(targetId: Long, excludeOffsetId: Long? = null): Flow<Long> = flow {
        val repo = runtime.awaitRepo() ?: return@flow
        emitAll(repo.observeOffsetTotalForTarget(targetId, excludeOffsetId))
    }

    suspend fun loadTransaction(id: Long): TransactionWithDetails? = runtime.awaitRepo()?.getTransactionWithDetails(id)

    suspend fun loadReviewBills(lookup: BillLookup): List<TransactionEntity> =
        runtime.awaitRepo()?.let { lookup.load(it) }.orEmpty()

    suspend fun loadEntitiesBetween(startMillis: Long, endMillis: Long): List<TransactionEntity> =
        runtime.awaitRepo()?.getEntitiesInRange(startMillis, endMillis).orEmpty()

    fun observeTransactionsForLedger(ledgerId: Long): Flow<List<TransactionWithDetails>> = flow {
        val repo = runtime.awaitRepo()
        if (repo == null) emit(emptyList()) else emitAll(repo.observeTransactionsForLedger(ledgerId))
    }

    fun saveCategory(entity: CategoryEntity) =
        runtime.runRepoWrite("保存分类失败", "分类已保存") { repo -> repo.saveCategory(entity) }

    fun archiveCategory(id: Long) =
        runtime.runRepoWrite("删除分类失败", "分类已删除") { repo -> repo.archiveCategory(id) }

    fun saveLedger(entity: LedgerEntity) =
        runtime.runRepoWrite("保存账本失败", "账本已保存") { repo -> repo.saveLedger(entity) }

    fun setDefaultLedger(id: Long) =
        runtime.runRepoWrite("设置默认账本失败", "已设为默认账本") { repo -> repo.setDefaultLedger(id) }

    fun archiveLedger(id: Long) =
        runtime.runRepoWrite("停用账本失败", "已移入历史账本") { repo -> repo.archiveLedger(id) }

    fun unarchiveLedger(id: Long) =
        runtime.runRepoWrite("重新启用失败", "已重新启用该账本") { repo -> repo.unarchiveLedger(id) }

    fun savePerson(entity: PersonEntity) =
        runtime.runRepoWrite("保存关联人失败", "关联人已保存") { repo -> repo.savePerson(entity) }

    fun archivePerson(id: Long) =
        runtime.runRepoWrite("删除关联人失败", "关联人已删除") { repo -> repo.archivePerson(id) }

    fun savePlatform(entity: PlatformEntity) =
        runtime.runRepoWrite("保存平台失败", "消费平台已保存") { repo -> repo.savePlatform(entity) }

    fun archivePlatform(id: Long) =
        runtime.runRepoWrite("删除平台失败", "消费平台已删除") { repo -> repo.archivePlatform(id) }

    fun savePaymentAccount(entity: PaymentAccountEntity) =
        runtime.runRepoWrite("保存账户失败", "支付账户已保存") { repo -> repo.savePaymentAccount(entity) }

    fun archivePaymentAccount(id: Long) =
        runtime.runRepoWrite("删除账户失败", "支付账户已删除") { repo -> repo.archivePaymentAccount(id) }
}
