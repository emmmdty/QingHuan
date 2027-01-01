package com.tuanji.bookkeeping.ui

import android.app.Application
import android.net.Uri
import com.tuanji.bookkeeping.data.preferences.AccessibilityDiagnosticsStore
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.repository.ReviewDraftStore
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal class BackupActions(
    private val runtime: LedgerRuntime,
    private val appContext: Application,
    private val themePrefs: ThemePreferences,
    private val sessions: ChatSessions
) {
    private val accessibilityDiagnosticsStore by lazy { AccessibilityDiagnosticsStore.getInstance(appContext) }

    val safetySnapshotCount = MutableStateFlow(0)

    fun refreshSafetySnapshotCount(repo: BookkeepingRepository) {
        runtime.scope.launch {
            safetySnapshotCount.value = runCatchingCancellable { repo.listSafetySnapshots().size }.getOrDefault(0)
        }
    }

    /** 换机加密备份导出：用户自设密码，加密信封才写入目标文件。 */
    fun exportEncryptedBackupToUri(uri: Uri, password: String) {
        if (password.length < 6) {
            runtime.showToast("备份密码至少 6 位")
            return
        }
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable {
                val encryptedText = repo.exportEncryptedBackupJson(password)
                repo.writeTextToUri(uri, encryptedText).getOrThrow()
                val txCount = repo.countActiveTransactions()
                themePrefs.setLastBackupSnapshot(System.currentTimeMillis(), txCount)
            }.onSuccess {
                runtime.showToast("已导出加密换机备份 ✅ 请牢记密码")
            }.onFailure { err ->
                runtime.showToast("备份失败：${err.message ?: "未知错误"}")
            }
        }
    }

    /** 明文 JSON 导出：仅经界面明文风险确认后调用。 */
    fun exportBackupToUri(uri: Uri) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable {
                val jsonText = repo.exportBackupJson()
                repo.writeTextToUri(uri, jsonText).getOrThrow()
                val txCount = repo.countActiveTransactions()
                themePrefs.setLastBackupSnapshot(System.currentTimeMillis(), txCount)
            }.onSuccess {
                runtime.showToast("明文备份已导出，请注意保管文件")
            }.onFailure { err ->
                runtime.showToast("备份失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun importBackupFromUri(
        uri: Uri,
        password: String? = null,
        onComplete: (String?) -> Unit = {}
    ) {
        sessions.cancelChatGeneration()
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: run { onComplete("账本还在加载中，请稍后再试"); return@launch }
            runCatchingCancellable {
                val raw = repo.readTextFromUri(uri).getOrThrow()
                repo.importBackupJson(raw, password)
            }.onSuccess { summary ->
                resetAfterReplacement()
                refreshSafetySnapshotCount(repo)
                runtime.showToast("恢复成功：${summary.transactionCount} 笔账单 · ${summary.snapshotCount} 期盘点 · ${summary.amortizationCount} 件物品")
                onComplete(null)
            }.onFailure { err ->
                val message = err.message ?: "文件格式错误"
                runtime.showToast("恢复失败：$message")
                onComplete(message)
            }
        }
    }

    fun restoreLatestSafetySnapshot() {
        sessions.cancelChatGeneration()
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable {
                repo.restoreLatestSafetySnapshot()
            }.onSuccess { res ->
                if (res == null) {
                    runtime.showToast("暂无可恢复的本地自动快照")
                } else {
                    val (_, summary) = res
                    resetAfterReplacement()
                    runtime.showToast("已从本地快照恢复 ${summary.transactionCount} 笔账单 · ${summary.snapshotCount} 期盘点")
                }
            }.onFailure { err ->
                runtime.showToast("快照恢复失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun exportCsvToUri(uri: Uri) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable {
                val csv = repo.exportBillsCsv()
                repo.writeTextToUri(uri, csv).getOrThrow()
            }.onSuccess {
                runtime.showToast("账单 CSV 已导出，可直接用 Excel 打开 ✅")
            }.onFailure { err ->
                runtime.showToast("导出失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun loadDemoData() {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.populateDemoData() }
                .onSuccess { runtime.showToast("已载入体验示例数据") }
                .onFailure { err -> runtime.showToast("载入失败：${err.message ?: "未知错误"}") }
        }
    }

    fun clearAllUserRecords() {
        sessions.cancelChatGeneration()
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable {
                repo.clearUserRecordsOnly()
            }.onSuccess {
                sessions.activeSessionId.value = null
                resetAfterReplacement()
                refreshSafetySnapshotCount(repo)
                runtime.showToast("已清空记录（清空前已自动留存本机加密快照）")
            }.onFailure { err ->
                runtime.showToast("清空已取消：${err.message ?: "自动快照保护失败"}")
            }
        }
    }

    private fun resetAfterReplacement() {
        sessions.resetChatConversationContext()
        ReviewDraftStore.getInstance(appContext).clearAll()
        accessibilityDiagnosticsStore.clear()
    }
}
