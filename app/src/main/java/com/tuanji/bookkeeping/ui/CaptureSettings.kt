package com.tuanji.bookkeeping.ui

import android.app.Application
import com.tuanji.bookkeeping.data.preferences.CaptureSettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal class CaptureSettings(
    private val runtime: LedgerRuntime,
    private val uiState: StateFlow<TuanJiUiState>,
    private val appContext: Application
) {
    val captureSettingsStore by lazy { CaptureSettingsStore.getInstance(appContext) }

    val listenerAuthorizedState = MutableStateFlow(false)
    val accessibilityAuthorizedState = MutableStateFlow(false)

    private val _reviewOpenRequest = MutableStateFlow<Long?>(null)
    val reviewOpenRequest: StateFlow<Long?> = _reviewOpenRequest

    fun refreshCaptureAuthorization() {
        listenerAuthorizedState.value = CaptureSettingsStore.isNotificationListenerAuthorized(appContext)
        accessibilityAuthorizedState.value = CaptureSettingsStore.isAccessibilityServiceAuthorized(appContext)
    }

    fun setAccessibilityCaptureEnabled(enabled: Boolean) {
        captureSettingsStore.setAccessibilityCaptureEnabled(enabled)
        refreshCaptureAuthorization()
        runtime.showToast(
            when {
                !enabled -> "已关闭无障碍自动记账，不再读取任何页面"
                !accessibilityAuthorizedState.value -> "已开启无障碍自动记账，还需在系统设置授予无障碍权限"
                captureSettingsStore.settings.value.accessibilityAllowedPackages.isEmpty() ->
                    "已开启，请至少勾选一个允许自动记账的应用"
                else -> "已开启无障碍自动记账：支付成功页直接入账并弹出小票"
            }
        )
    }

    fun setAccessibilityAllowedPackage(packageName: String, allowed: Boolean) {
        if (packageName == appContext.packageName) return
        captureSettingsStore.setAccessibilityPackageAllowed(packageName, allowed)
    }

    fun setAccessibilityAiClassifyEnabled(enabled: Boolean) {
        val state = uiState.value
        val provider = state.onlineProvider
        if (enabled && (provider == null || provider.apiKey.isBlank() || !provider.supportsVision ||
                !state.aiSendScopes.sendImages || !state.aiSendScopes.sendCategories)) {
            runtime.showToast("请先配置识图服务商，并开启图片识图和账本目录上下文")
            return
        }
        captureSettingsStore.setAccessibilityAiClassifyEnabled(enabled)
        runtime.showToast(
            if (enabled) "已开启，保存前会把支付页截图、分类名录与本地识别线索发给「${provider?.name}」"
            else "已关闭自动记账 AI 判断，仅使用本地规则"
        )
    }

    fun setAccessibilityAllowDetailPage(enabled: Boolean) {
        captureSettingsStore.setAccessibilityAllowDetailPage(enabled)
        runtime.showToast(
            if (enabled) "已开启账单详情页补录（按单号或交易时间去重）"
            else "已关闭账单详情页补录，后台仅识别实时支付结果页"
        )
    }

    fun setFloatingBallTapScreenCapture(enabled: Boolean) {
        captureSettingsStore.setFloatingBallTapScreenCapture(enabled)
        runtime.showToast(
            if (enabled) "悬浮球单击已切换为「不离屏静默识屏记账」"
            else "悬浮球单击已恢复为打开「记一笔」面板"
        )
    }

    fun setNotificationCaptureEnabled(enabled: Boolean) {
        captureSettingsStore.setNotificationCaptureEnabled(enabled)
        refreshCaptureAuthorization()
        runtime.showToast(
            when {
                !enabled -> "已关闭通知捕获，不再读取任何通知"
                !listenerAuthorizedState.value -> "已开启通知捕获，还需在系统设置授予通知使用权"
                captureSettingsStore.settings.value.notificationAllowedPackages.isEmpty() ->
                    "已开启，请至少选择一个允许捕获的应用"
                else -> "已开启通知捕获：只解析所选应用的支付通知为待核对草稿"
            }
        )
    }

    fun setNotificationAllowedPackage(packageName: String, allowed: Boolean) {
        if (packageName == appContext.packageName) return
        captureSettingsStore.setPackageAllowed(packageName, allowed)
    }

    fun consumeReviewOpenRequest() {
        _reviewOpenRequest.value = null
    }
}
