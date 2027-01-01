package com.tuanji.bookkeeping.ui

import android.net.Uri
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillImportParseResult
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.BillsCsvCodec
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.domain.ExternalBillSelectionPolicy
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class BillImportActions(
    private val runtime: LedgerRuntime,
    private val uiState: StateFlow<TuanJiUiState>,
    private val review: ReviewActions
) {
    private val _billImportWizardState = MutableStateFlow(BillImportWizardState())
    val billImportWizardState: StateFlow<BillImportWizardState> = _billImportWizardState

    fun setImportWizardSource(source: BillImportSource) {
        _billImportWizardState.value = _billImportWizardState.value.copy(selectedSource = source)
    }

    fun setImportWizardTargetLedger(ledgerId: Long?) {
        _billImportWizardState.value = _billImportWizardState.value.copy(targetLedgerId = ledgerId)
    }

    fun parseImportWizardFile(uri: Uri) {
        val source = _billImportWizardState.value.selectedSource
        runtime.scope.launch {
            _billImportWizardState.value = _billImportWizardState.value.copy(
                isParsing = true,
                parseError = null
            )
            val res = parseExternalBillUri(uri, source)
            _billImportWizardState.value = _billImportWizardState.value.copy(
                isParsing = false,
                parseError = res.errorMessage,
                skippedCount = res.skippedCount,
                previewItems = res.items
            )
        }
    }

    fun setImportWizardItemSelected(index: Int, selected: Boolean) {
        val items = _billImportWizardState.value.previewItems
        if (index !in items.indices) return
        val next = items.toMutableList().also { it[index] = it[index].copy(selected = selected) }
        _billImportWizardState.value = _billImportWizardState.value.copy(previewItems = next)
    }

    fun toggleImportWizardSelectAll() {
        val items = _billImportWizardState.value.previewItems
        if (items.isEmpty()) return
        val target = !items.all { it.selected }
        _billImportWizardState.value = _billImportWizardState.value.copy(
            previewItems = items.map { it.copy(selected = target) }
        )
    }

    fun updateImportWizardItem(index: Int, updated: ImportedBillPreview, existingFingerprints: Set<String>) {
        val items = _billImportWizardState.value.previewItems
        if (index !in items.indices) return
        val updatedList = items.toMutableList().also { it[index] = updated }
        val marked = BillFingerprint.recheckAfterEdit(updatedList, existingFingerprints, index)
        _billImportWizardState.value = _billImportWizardState.value.copy(previewItems = marked)
    }

    fun clearImportWizardState() {
        val current = _billImportWizardState.value
        _billImportWizardState.value = BillImportWizardState(
            selectedSource = current.selectedSource,
            targetLedgerId = current.targetLedgerId
        )
    }

    suspend fun loadExistingFingerprints(): Set<String> = runtime.awaitRepo()?.getActiveFingerprints().orEmpty()

    suspend fun parseExternalBillUri(uri: Uri, preferredSource: BillImportSource?): BillImportParseResult {
        val repo = runtime.awaitRepo() ?: return BillImportParseResult(
            detectedSource = preferredSource ?: BillImportSource.GENERIC,
            items = emptyList(),
            skippedCount = 0,
            errorMessage = "账本还在初始化，请稍后再试"
        )
        val bytes = repo.readBytesFromUri(uri).getOrElse { err ->
            return BillImportParseResult(
                detectedSource = preferredSource ?: BillImportSource.GENERIC,
                items = emptyList(),
                skippedCount = 0,
                errorMessage = "读取文件失败：${err.message}"
            )
        }
        val snap = uiState.value
        // 解码与逐行解析放到后台线程，避免大 CSV 卡住主线程
        val parsed = withContext(Dispatchers.Default) {
            val rawText = BillsCsvCodec.decode(bytes)
            ExternalBillImporter.parseCsv(
                rawText = rawText,
                preferredSource = preferredSource,
                categories = snap.categories,
                accounts = snap.paymentAccounts,
                platforms = snap.platforms
            )
        }
        // 本地习惯/词典预填：只在本机补空分类/平台/账户/账本并规范商户，不改变 CSV 原文与外发规则。
        val prefilledItems = if (parsed.items.isEmpty()) {
            parsed.items
        } else {
            repo.prefillCsvPreviewsWithMemory(parsed.items)
        }
        val existingFingerprints = repo.getActiveFingerprints()
        val marked = BillFingerprint.markInitialDuplicates(prefilledItems, existingFingerprints)
        if (marked.isEmpty()) return parsed.copy(items = marked)

        return parsed.copy(items = review.annotateImports(repo, marked, snap))
    }

    fun importExternalBills(items: List<ImportedBillPreview>, targetLedgerId: Long?) {
        val selection = ExternalBillSelectionPolicy.prepare(items)
        if (!selection.hasImportableSelected) {
            runtime.showToast("请先勾选至少一条要导入的账单")
            return
        }
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            val snap = uiState.value
            val ledgerIds = buildList {
                if (targetLedgerId != null) add(targetLedgerId)
                else snap.ledgers.firstOrNull { it.isDefault }?.id?.let { add(it) }
            }
            runCatchingCancellable { repo.importBillPreviews(selection.itemsForPlanner, ledgerIds) }
                .onSuccess { outcome ->
                    val selectedPreviews = items.filter { it.selected && it.amountCents > 0L }
                    val confirmedEntries = selectedPreviews.mapIndexed { index, preview ->
                        ReconciliationAdapters.fromPreview(preview, index).copy(
                            key = "csvimport:${preview.sourceRecordId ?: index}:${preview.fingerprint.take(8)}",
                            confirmed = true
                        )
                    }
                    val merged = runCatchingCancellable {
                        review.reconcileAfterConfirmedSources(repo, confirmedEntries, repo.currentLedgerEpoch())
                    }.getOrDefault(0)
                    val parts = mutableListOf<String>()
                    parts += "成功导入 ${outcome.importedCount} 笔账单"
                    if (outcome.importedOffsetCount > 0) parts += "含 ${outcome.importedOffsetCount} 笔冲减"
                    if (outcome.skippedOffsetCount > 0) {
                        parts += "跳过 ${outcome.skippedOffsetCount} 笔冲减（原支出未找到或超出可冲减额度）"
                    }
                    if (selection.pendingCategoryCount > 0) {
                        parts += "其中 ${selection.pendingCategoryCount} 笔未匹配分类，已按“待分类”入账"
                    }
                    if (merged > 0) parts += "并合并 $merged 条重复候选"
                    runtime.showToast(parts.joinToString("，"))
                }
                .onFailure { err ->
                    runtime.showToast("导入失败：${err.message ?: "未知错误"}")
                }
        }
    }
}
