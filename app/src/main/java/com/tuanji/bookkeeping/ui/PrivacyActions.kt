package com.tuanji.bookkeeping.ui

import android.app.Application
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.security.AppLockStore
import com.tuanji.bookkeeping.data.security.PinAttemptLimiter
import com.tuanji.bookkeeping.data.security.PinVerifyResult
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal class PrivacyActions(
    private val runtime: LedgerRuntime,
    private val appContext: Application,
    private val themePrefs: ThemePreferences,
    private val appLockStore: AppLockStore,
    private val sessions: ChatSessions
) {
    private val _isAppLocked = MutableStateFlow(appLockStore.isLockEnabledSync())
    val isAppLocked: StateFlow<Boolean> = _isAppLocked
    private val _appLockNotice = MutableStateFlow<String?>(null)
    val appLockNotice: StateFlow<String?> = _appLockNotice

    fun lockIfEnabled() {
        if (!appLockStore.isLockEnabledSync()) return
        sessions.resetChatConversationContext()
        _isAppLocked.value = true
        // Keystore 解密出的 API Key 不能停留在进程内存里等锁屏期间被读取；
        // 放到 IO 线程，避免 onStop 路径被解密/清缓存阻塞。
        runtime.scope.launch(Dispatchers.IO) {
            runCatchingCancellable { runtime.awaitRepo()?.clearApiKeyCache() }
        }
    }

    private fun pinFailureMessage(result: PinVerifyResult): String = when {
        result.lockoutRemainingMillis > 0L -> {
            val seconds = ((result.lockoutRemainingMillis + 999L) / 1000L).coerceAtLeast(1L)
            "尝试次数过多，请 $seconds 秒后再试"
        }
        PinAttemptLimiter.freeAttemptsRemaining(result.failedAttempts) > 0 ->
            "PIN 码不正确，还可尝试 ${PinAttemptLimiter.freeAttemptsRemaining(result.failedAttempts)} 次"
        else -> "PIN 码不正确"
    }

    fun verifyUnlockPin(pin: String): Boolean {
        val result = appLockStore.verifyPinWithBackoff(pin)
        if (result.success) {
            _isAppLocked.value = false
            _appLockNotice.value = null
            return true
        }
        _appLockNotice.value = pinFailureMessage(result)
        return false
    }

    fun unlockByBiometric() {
        _isAppLocked.value = false
        _appLockNotice.value = null
        appLockStore.resetAttempts()
    }

    fun enableAppLockWithPin(pin: String, enableBiometric: Boolean) {
        appLockStore.savePin(pin)
        appLockStore.setLockEnabledMirror(true)
        _isAppLocked.value = false
        _appLockNotice.value = null
        // 开启应用锁后立即刷新桌面组件，隐藏金额（T09）。
        QuickBookkeepingWidgetProvider.requestRefresh(appContext)
        runtime.scope.launch {
            themePrefs.setAppLockEnabled(true)
            themePrefs.setBiometricUnlockEnabled(enableBiometric)
            runtime.showToast("应用锁已开启 🔒")
        }
    }

    fun changeAppLockPin(oldPin: String, newPin: String): String? {
        val result = appLockStore.verifyPinWithBackoff(oldPin)
        if (!result.success) return pinFailureMessage(result)
        appLockStore.savePin(newPin)
        _appLockNotice.value = null
        runtime.showToast("PIN 码已更新")
        return null
    }

    fun disableAppLockWithPin(currentPin: String): String? {
        val result = appLockStore.verifyPinWithBackoff(currentPin)
        if (!result.success) return pinFailureMessage(result)
        appLockStore.clearPin()
        _isAppLocked.value = false
        _appLockNotice.value = null
        QuickBookkeepingWidgetProvider.requestRefresh(appContext)
        runtime.scope.launch {
            themePrefs.setAppLockEnabled(false)
            themePrefs.setBiometricUnlockEnabled(false)
            runtime.showToast("已关闭应用锁")
        }
        return null
    }

    fun setBiometricUnlockEnabled(enabled: Boolean) {
        runtime.scope.launch {
            themePrefs.setBiometricUnlockEnabled(enabled)
            runtime.showToast(if (enabled) "已开启指纹/面容解锁" else "已关闭生物识别解锁")
        }
    }

    fun setBlockScreenshotsEnabled(enabled: Boolean) {
        runtime.scope.launch {
            themePrefs.setBlockScreenshotsEnabled(enabled)
            runtime.showToast(if (enabled) "已开启防截屏保护" else "已允许正常截屏")
        }
    }

    fun setHideInRecentsEnabled(enabled: Boolean) {
        runtime.scope.launch {
            themePrefs.setHideInRecentsEnabled(enabled)
            runtime.showToast(if (enabled) "已开启切后台多任务隐藏" else "已关闭切后台隐藏")
        }
    }
}
