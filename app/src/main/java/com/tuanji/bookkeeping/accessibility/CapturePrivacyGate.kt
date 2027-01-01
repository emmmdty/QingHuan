package com.tuanji.bookkeeping.accessibility

import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * 在线识图前置门禁状态。
 */
internal sealed interface VisionGateCheck {
    data class Ready(val provider: AiProviderEntity) : VisionGateCheck
    data object UnsupportedDevice : VisionGateCheck
    data object MissingVisionProvider : VisionGateCheck
    data object MissingPrivacyScope : VisionGateCheck
}

/**
 * 经过截屏、外发授权与窗口一致性前后双检、临时文件清理后的执行结果。
 */
internal sealed interface VisionGateExecution<out T> {
    data class Success<T>(val value: T) : VisionGateExecution<T>
    data class Blocked(val reason: VisionGateCheck) : VisionGateExecution<Nothing>
    data object ContextChanged : VisionGateExecution<Nothing>
    data object ScreenshotFailed : VisionGateExecution<Nothing>
    data object AiFailedOrTimeout : VisionGateExecution<Nothing>
}

/**
 * 无障碍自动识屏、手动一键识屏与文本辅助分类共用的隐私门禁：
 * 统一收口「在线视觉服务商校验 + supportsVision + sendImages/sendCategories 授权开关 +
 * 窗口一致性前后核验 + 临时截图文件清理」。
 */
internal class CapturePrivacyGate(
    private val screenshotSupported: () -> Boolean,
    private val themePreferences: ThemePreferences,
    private val captureScreenshot: suspend () -> File?
) {
    /** 读取当前 AI 外发授权范围；读取失败时保守视为未授权。 */
    suspend fun currentScopes(): AiSendScopes? =
        runCatchingCancellable { themePreferences.userPrefs.first().aiSendScopes }.getOrNull()

    /** 校验是否同时具备图片外发与分类名录外发两项授权。 */
    suspend fun hasVisionScopes(): Boolean {
        val scopes = currentScopes()
        return scopes?.sendImages == true && scopes.sendCategories
    }

    /** 校验设备截屏能力、当前启用的视觉模型与外发授权。 */
    suspend fun checkVisionReady(repo: BookkeepingRepository): VisionGateCheck {
        if (!screenshotSupported()) return VisionGateCheck.UnsupportedDevice
        if (repo.getLocalHarnessGrant() == null) return VisionGateCheck.MissingPrivacyScope
        val provider = repo.getActiveAiProvider()
        if (provider == null || provider.apiKey.isBlank() || !provider.supportsVision) {
            return VisionGateCheck.MissingVisionProvider
        }
        if (!hasVisionScopes()) {
            return VisionGateCheck.MissingPrivacyScope
        }
        return VisionGateCheck.Ready(provider)
    }

    /**
     * 执行受隐私门禁保护的截屏 + AI 请求：
     * 1) 校验设备能力、在线视觉 provider、`supportsVision` 与外发授权；
     * 2) 截屏前检查窗口/开关一致性；
     * 3) 截屏并读取活跃分类后、上传前再次核对授权与窗口一致性；
     * 4) 调用在线视觉模型（支持单步或总超时限制）；
     * 5) 返回后再次核对授权与上下文有效性，期间撤权或切页则丢弃结果；
     * 6) 无论成功、失败、超时还是协程取消，finally 均删除临时截图文件。
     */
    suspend fun <T> runVisionTask(
        repo: BookkeepingRepository,
        screenshotTimeoutMs: Long,
        aiTimeoutMs: Long? = null,
        totalTimeoutMs: Long? = null,
        isContextValid: () -> Boolean,
        isPostReturnValid: () -> Boolean = isContextValid,
        onBeforeScreenshot: (() -> Unit)? = null,
        invokeAi: suspend (provider: AiProviderEntity, categories: List<CategoryEntity>, screenshotPath: String) -> T?
    ): VisionGateExecution<T> {
        val ready = when (val check = checkVisionReady(repo)) {
            is VisionGateCheck.Ready -> check
            else -> return VisionGateExecution.Blocked(check)
        }
        if (!isContextValid()) return VisionGateExecution.ContextChanged

        var screenshotFile: File? = null
        try {
            suspend fun execute(): VisionGateExecution<T> {
                onBeforeScreenshot?.invoke()
                val shot = withTimeoutOrNull(screenshotTimeoutMs) { captureScreenshot() }
                    ?: return VisionGateExecution.ScreenshotFailed
                screenshotFile = shot

                val categories = repo.getAllCategoriesForAi()
                fun sameProviderEndpoint(a: AiProviderEntity, b: AiProviderEntity): Boolean =
                    a.id == b.id &&
                        a.protocol == b.protocol &&
                        a.baseUrl == b.baseUrl &&
                        a.modelId == b.modelId &&
                        a.apiKey == b.apiKey &&
                        a.supportsVision
                val recheck = checkVisionReady(repo)
                if (recheck !is VisionGateCheck.Ready ||
                    !sameProviderEndpoint(recheck.provider, ready.provider) ||
                    !isContextValid()
                ) {
                    return VisionGateExecution.ContextChanged
                }

                val result = if (aiTimeoutMs != null) {
                    withTimeoutOrNull(aiTimeoutMs) {
                        runCatchingCancellable {
                            invokeAi(recheck.provider, categories, shot.absolutePath)
                        }.getOrNull()
                    }
                } else {
                    runCatchingCancellable {
                        invokeAi(recheck.provider, categories, shot.absolutePath)
                    }.getOrNull()
                }

                val postCheck = checkVisionReady(repo)
                if (postCheck !is VisionGateCheck.Ready ||
                    !sameProviderEndpoint(postCheck.provider, ready.provider) ||
                    !isPostReturnValid()
                ) {
                    return VisionGateExecution.ContextChanged
                }
                return if (result != null) {
                    VisionGateExecution.Success(result)
                } else {
                    VisionGateExecution.AiFailedOrTimeout
                }
            }

            return if (totalTimeoutMs != null) {
                withTimeoutOrNull(totalTimeoutMs) { execute() } ?: VisionGateExecution.AiFailedOrTimeout
            } else {
                execute()
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } finally {
            runCatching { screenshotFile?.delete() }
        }
    }
}
