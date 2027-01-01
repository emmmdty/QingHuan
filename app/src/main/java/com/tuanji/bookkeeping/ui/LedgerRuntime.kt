package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class ToastEvent(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

internal class LedgerRuntime(val scope: CoroutineScope) {
    private val repoDeferred = CompletableDeferred<BookkeepingRepository>()

    fun attach(repo: BookkeepingRepository) { repoDeferred.complete(repo) }

    private val _toastEvent = MutableStateFlow<ToastEvent?>(null)
    /** 独立于 TuanJiUiState：弹/消 Snackbar（含可撤销动作）不触发整个主树和 5 个 Tab 重组。 */
    val toastEvent: StateFlow<ToastEvent?> = _toastEvent

    suspend fun awaitRepo(): BookkeepingRepository? =
        runCatchingCancellable { repoDeferred.await() }.getOrNull()

    fun clearToast(eventId: Long? = null) {
        if (eventId == null || _toastEvent.value?.id == eventId) {
            _toastEvent.value = null
        }
    }

    fun showToast(msg: String) {
        _toastEvent.value = ToastEvent(message = msg)
    }

    fun showUndoToast(msg: String, actionLabel: String = "撤销", onAction: () -> Unit) {
        _toastEvent.value = ToastEvent(
            message = msg,
            actionLabel = actionLabel,
            onAction = onAction
        )
    }

    /** 统一承接写操作异常，避免 SQLite/Keystore/磁盘异常在 scope 中直接崩溃。 */
    fun runRepoWrite(
        failureLabel: String,
        successMessage: String? = null,
        block: suspend (BookkeepingRepository) -> Unit
    ) {
        scope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { block(repo) }
                .onSuccess { if (successMessage != null) showToast(successMessage) }
                .onFailure { err -> showToast("$failureLabel：${err.message ?: "未知错误"}") }
        }
    }
}
