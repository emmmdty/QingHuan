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
    private val captureScreenshot: suspend () -> File?,
    private val tempScreenshotDir: File? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val staleThresholdMillis: Long = DEFAULT_STALE_THRESHOLD_MILLIS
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

        cleanupStaleTempScreenshots(
            dir = tempScreenshotDir,
            nowMillis = nowMillis(),
            staleThresholdMillis = staleThresholdMillis
        )

        val taskStartedAt = nowMillis()
        var screenshotFile: File? = null
        var completedWithoutTimeoutOrCancel = false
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

            val execution = if (totalTimeoutMs != null) {
                withTimeoutOrNull(totalTimeoutMs) { execute() }
            } else {
                execute()
            }
            if (execution != null && execution != VisionGateExecution.ScreenshotFailed) {
                completedWithoutTimeoutOrCancel = true
            }
            return execution ?: VisionGateExecution.AiFailedOrTimeout
        } catch (cancel: CancellationException) {
            throw cancel
        } finally {
            val deleted = screenshotFile?.let { file ->
                deleteTempFile(file, allowedDir = tempScreenshotDir)
            } ?: true
            val sweepDir = tempScreenshotDir
                ?: screenshotFile?.parentFile?.takeIf { it.name == TEMP_SCREENSHOT_DIR_NAME }
            cleanupStaleTempScreenshots(
                dir = sweepDir,
                nowMillis = nowMillis(),
                staleThresholdMillis = staleThresholdMillis,
                includeNewerThanMillis = if (!completedWithoutTimeoutOrCancel || !deleted) taskStartedAt else null
            )
        }
    }

    companion object {
        const val TEMP_SCREENSHOT_DIR_NAME = "a11y_vision_tmp"
        const val TEMP_SCREENSHOT_PREFIX = "a11y_ai_"
        const val TEMP_SCREENSHOT_SUFFIX = ".jpg"
        const val DEFAULT_STALE_THRESHOLD_MILLIS = 5 * 60 * 1000L

        fun tempScreenshotDir(cacheDir: File): File = File(cacheDir, TEMP_SCREENSHOT_DIR_NAME)

        internal fun isDirectlyInsideAllowedTempDir(file: File, allowedDir: File): Boolean {
            val canonicalAllowed = runCatching { allowedDir.canonicalFile }.getOrNull() ?: return false
            if (canonicalAllowed.name != TEMP_SCREENSHOT_DIR_NAME) return false
            val canonicalFile = runCatching { file.canonicalFile }.getOrNull() ?: return false
            // 严禁删除目录本身、../ 越界路径或符号链接指向外部目录的文件
            return canonicalFile.parentFile == canonicalAllowed
        }

        internal fun deleteTempFile(
            file: File,
            allowedDir: File? = null
        ): Boolean {
            if (allowedDir != null && !isDirectlyInsideAllowedTempDir(file, allowedDir)) {
                return false
            }
            if (!file.exists()) return true
            val firstTry = runCatching { file.delete() }.getOrDefault(false)
            if (firstTry || !file.exists()) return true
            val retry = runCatching { file.delete() }.getOrDefault(false)
            if (retry || !file.exists()) return true
            runCatching { file.deleteOnExit() }.getOrNull()
            return false
        }

        /**
         * 仅清理专属临时截屏目录（TEMP_SCREENSHOT_DIR_NAME）下的临时截图文件，
         * 严禁触碰用户附件目录或任何非临时截图文件。
         */
        internal fun cleanupStaleTempScreenshots(
            dir: File?,
            nowMillis: Long = System.currentTimeMillis(),
            staleThresholdMillis: Long = DEFAULT_STALE_THRESHOLD_MILLIS,
            includeNewerThanMillis: Long? = null
        ): Int {
            if (dir == null || !dir.exists() || !dir.isDirectory || dir.name != TEMP_SCREENSHOT_DIR_NAME) {
                return 0
            }
            val files = runCatching { dir.listFiles() }.getOrNull() ?: return 0
            var removed = 0
            for (file in files) {
                if (!file.isFile) continue
                val name = file.name
                if (!name.startsWith(TEMP_SCREENSHOT_PREFIX) || !name.endsWith(TEMP_SCREENSHOT_SUFFIX)) {
                    continue
                }
                val lastMod = runCatching { file.lastModified() }.getOrDefault(0L)
                val isStale = nowMillis - lastMod >= staleThresholdMillis
                val isCurrentResidual = includeNewerThanMillis != null && lastMod >= includeNewerThanMillis
                if (isStale || isCurrentResidual) {
                    if (deleteTempFile(file, allowedDir = dir)) {
                        removed++
                    }
                }
            }
            return removed
        }
    }
}
