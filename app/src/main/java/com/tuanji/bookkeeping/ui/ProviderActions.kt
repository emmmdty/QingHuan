package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.ai.LlmCallResult
import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal class ProviderActions(
    private val runtime: LedgerRuntime,
    private val uiState: StateFlow<TuanJiUiState>,
    private val sessions: ChatSessions
) {
    val providerTestResult = MutableStateFlow<Pair<Long, LlmCallResult>?>(null)
    val isTestingProvider = MutableStateFlow(false)
    val modelFetchState = MutableStateFlow(ModelFetchUiState())
    /** 导入账单向导状态常驻 ViewModel，横竖屏/切后台/配置重建不再丢失解析预览与修改。 */

    fun saveAiProvider(entity: AiProviderEntity, onResult: (Boolean) -> Unit = {}) {
        val shouldActivate = entity.isActive && entity.apiKey.isNotBlank()
        val currentActiveId = uiState.value.activeProvider?.id
        if (shouldActivate || (entity.id != 0L && entity.id == currentActiveId)) {
            sessions.cancelChatGeneration()
        }
        runtime.scope.launch {
            val repo = runtime.awaitRepo()
            if (repo == null) {
                onResult(false)
                return@launch
            }
            runCatchingCancellable {
                val repoActiveId = repo.getActiveAiProvider()?.id
                if (shouldActivate || (entity.id != 0L && entity.id == repoActiveId)) {
                    sessions.cancelChatGeneration()
                }
                if (sessions.localLedgerHarnessEnabled.value && (shouldActivate || entity.id == repoActiveId)) {
                    repo.revokeLocalHarnessAccess()
                    sessions.localLedgerHarnessEnabled.value = false
                }
                repo.saveAiProvider(entity.copy(isEnabled = true, isActive = shouldActivate))
                shouldActivate
            }.onSuccess { activated ->
                runtime.showToast(
                    when {
                        activated -> "AI 服务商已保存并设为当前默认"
                        entity.apiKey.isNotBlank() -> "配置已保存，点列表行即可切换启用"
                        else -> "AI 服务商配置已保存"
                    }
                )
                onResult(true)
            }.onFailure { err ->
                runtime.showToast("保存 AI 服务商失败：${err.message ?: "未知错误"}")
                onResult(false)
            }
        }
    }

    fun setActiveAiProvider(id: Long) {
        val target = uiState.value.aiProviders.firstOrNull { it.id == id }
        if (target == null) {
            runtime.showToast("所选服务商不存在，请刷新后重试")
            return
        }
        if (target.apiKey.isBlank()) {
            runtime.showToast("请先为「${target.name}」填写 API Key 后再切换")
            return
        }
        sessions.cancelChatGeneration()
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable {
                if (repo.getActiveAiProvider()?.id != id) {
                    repo.revokeLocalHarnessAccess()
                    sessions.localLedgerHarnessEnabled.value = false
                }
                repo.setActiveAiProvider(id)
            }.onSuccess { switched ->
                if (switched) runtime.showToast("已切换至「${target.name}」")
                else runtime.showToast("请先为「${target.name}」配置有效 API Key")
            }.onFailure { err ->
                runtime.showToast("切换 AI 服务商失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun clearActiveAiProvider() {
        sessions.cancelChatGeneration()
        sessions.setAiEnabled(false)
    }

    fun setAiProviderEnabled(id: Long, enabled: Boolean) {
        val target = uiState.value.aiProviders.firstOrNull { it.id == id }
        if (!enabled && target?.isActive == true) {
            runtime.showToast("当前正在使用的服务商不能取消勾选，请先启用其他服务商")
            return
        }
        runtime.runRepoWrite("更新 AI 服务商失败") { repo -> repo.setAiProviderEnabled(id, enabled) }
    }

    fun deleteAiProvider(entity: AiProviderEntity) {
        if (entity.isActive || uiState.value.activeProvider?.id == entity.id) {
            sessions.cancelChatGeneration()
        }
        runtime.runRepoWrite("删除 AI 服务商失败", "已删除自定义服务商") { repo ->
            if (repo.getActiveAiProvider()?.id == entity.id) {
                sessions.cancelChatGeneration()
                repo.revokeLocalHarnessAccess()
                sessions.localLedgerHarnessEnabled.value = false
            }
            repo.deleteAiProvider(entity)
        }
    }

    fun testAiProvider(provider: AiProviderEntity) {
        if (isTestingProvider.value) return
        runtime.scope.launch {
            isTestingProvider.value = true
            providerTestResult.value = null
            try {
                val res = LlmHttpClient.testConnection(provider)
                providerTestResult.value = provider.id to res
            } finally {
                isTestingProvider.value = false
            }
        }
    }

    fun fetchModelsForProvider(provider: AiProviderEntity) {
        if (modelFetchState.value.isLoading) return
        runtime.scope.launch {
            modelFetchState.value = ModelFetchUiState(providerId = provider.id, isLoading = true, result = null)
            val res = LlmHttpClient.fetchAvailableModels(provider)
            modelFetchState.value = ModelFetchUiState(providerId = provider.id, isLoading = false, result = res)
        }
    }

    fun clearModelFetchState() {
        modelFetchState.value = ModelFetchUiState()
    }
}
