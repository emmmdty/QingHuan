package com.tuanji.bookkeeping

import android.app.Application
import android.net.Uri
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tuanji.bookkeeping.domain.AiSendScope
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.ui.TuanJiViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** 在有快照的离线模拟器上运行。只监听回环地址，收到连接立即关闭，不读取任何请求内容。 */
@RunWith(AndroidJUnit4::class)
class ChatImagePrivacyTest {
    @Test
    fun imagePermissionOffStopsBeforeSendingCaption() =
        checkImageSend(vision = true, imagesAllowed = false)

    @Test
    fun textOnlyProviderCannotReceiveCaptionWithoutPreview() =
        checkImageSend(vision = false, imagesAllowed = true)

    @Test
    fun confirmedImageReadFailureDoesNotFallBackToText() =
        checkImageSend(vision = true, imagesAllowed = true)

    private fun checkImageSend(vision: Boolean, imagesAllowed: Boolean) = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = withContext(Dispatchers.Main) { TuanJiViewModel(app) }
        val repo = BookkeepingRepository(app, TuanJiDatabase.getInstance(app))
        val prefs = ThemePreferences(app)
        val initial = withTimeout(20_000) { vm.uiState.first { !it.isLoading } }
        check(initial.initError == null && repo.getActiveAiProvider() == null)
        val sessions = repo.chatSessions.first()
        val messages = repo.getAllChatMessagesForHistory()
        val connections = AtomicInteger()
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val listener = thread(isDaemon = true) {
            try {
                while (!server.isClosed) server.accept().use { connections.incrementAndGet() }
            } catch (e: SocketException) {
                if (!server.isClosed) throw e
            }
        }
        val provider = AiProviderEntity(
            name = "回环测试", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local-test",
            baseUrl = "https://127.0.0.1:${server.localPort}/v1", apiKey = UUID.randomUUID().toString(),
            isActive = true, isEnabled = true, isBuiltIn = false, supportsVision = vision
        )
        var id = 0L
        try {
            // 通过同一个 ViewModel 保存，确保其密钥缓存版本与服务商列表同步刷新。
            val saved = CompletableDeferred<Boolean>()
            withContext(Dispatchers.Main) { vm.providers.saveAiProvider(provider) { saved.complete(it) } }
            check(withTimeout(10_000) { saved.await() })
            id = checkNotNull(repo.getActiveAiProvider()).id
            withContext(Dispatchers.Main) { vm.sessions.setAiEnabled(true) }
            withTimeout(10_000) { vm.uiState.first { it.aiEnabled } }
            prefs.setAiSendScope(AiSendScope.IMAGES, imagesAllowed)
            withTimeout(10_000) {
                vm.uiState.first { it.activeProvider?.id == id && it.aiSendScopes.sendImages == imagesAllowed }
            }
            val text = "合成测试午餐28元"
            val missing = Uri.parse("content://${app.packageName}.fileprovider/camera_captures/${UUID.randomUUID()}.jpg")
            withContext(Dispatchers.Main) {
                vm.runtime.clearToast()
                vm.chat.sendChatPrompt(text, missing)
            }
            if (vision && imagesAllowed) {
                withTimeout(5_000) { vm.uiState.first { it.pendingAiSendPreview != null } }
                assertEquals(0, connections.get())
                withContext(Dispatchers.Main) {
                    assertEquals(missing, vm.sessions.cancelAiSend())
                    vm.sessions.consumeRestoredAiInput()
                    vm.chat.sendChatPrompt(text, missing)
                    vm.chat.confirmAiSend()
                }
            }
            val result = withTimeout(10_000) {
                vm.uiState.first { !it.isAiThinking && (it.restoredAiInputText != null || it.activeSessionId != null) }
            }
            assertEquals("禁止降级为在线纯文字", 0, connections.get())
            assertEquals(text, result.restoredAiInputText)
            assertNull(result.pendingAiSendPreview)
            withTimeout(3_000) { vm.runtime.toastEvent.first { it != null } }
            assertTrue(sessions == repo.chatSessions.first())
            assertTrue(messages == repo.getAllChatMessagesForHistory())
            // 文字单独重发仍必须经过预览。
            withContext(Dispatchers.Main) { vm.chat.sendChatPrompt(text, null) }
            withTimeout(5_000) { vm.uiState.first { it.pendingAiSendPreview != null } }
            withContext(Dispatchers.Main) {
                val before = vm.sessions.chatComposerGeneration.value
                vm.sessions.startNewChatSession()
                assertEquals(before + 1, vm.sessions.chatComposerGeneration.value)
                assertNull(vm.sessions.cancelAiSend())
            }
            withTimeout(5_000) {
                val next = vm.uiState.first { it.pendingAiSendPreview == null }
                assertNull("新会话不得带入旧草稿", next.restoredAiInputText)
            }
            assertEquals(0, connections.get())
        } finally {
            vm.viewModelScope.cancel()
            server.close()
            listener.join(1_000)
            if (!initial.aiEnabled) repo.revokeLocalHarnessAccess()
            if (id != 0L) repo.deleteAiProvider(provider.copy(id = id))
            prefs.setAiSendScope(AiSendScope.IMAGES, initial.aiSendScopes.sendImages)
        }
    }
}
