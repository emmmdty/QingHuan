package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiMessageCodec
import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiDraftPayload
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.AiSendScope
import com.tuanji.bookkeeping.ai.AiUsageParser
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.security.AppLockStore
import com.tuanji.bookkeeping.ui.TuanJiViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.UUID

/** 仅在有快照的合成账本上执行，服务端在测试给出结束帧之前一直保持连接。 */
@RunWith(AndroidJUnit4::class)
class ChatGenerationTest {

    private fun readHttpRequestBody(socket: Socket): String {
        socket.soTimeout = 3000
        val reader = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
        val length = headers.first { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
        return ByteArray(length) { reader.read().toByte() }.decodeToString()
    }

    private fun Socket.sendFirstStreamDelta(content: String, partial: Boolean = false) {
        val envelope = """{"type":"final","reply":"$content"}"""
        val chunk = kotlinx.serialization.json.JsonPrimitive(if (partial) envelope.dropLast(2) else envelope)
        getOutputStream().write((
            "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n" +
                "data: {\"choices\":[{\"delta\":{\"content\":$chunk}}]}\n\n"
            ).toByteArray())
        getOutputStream().flush()
    }

    @Test
    fun noWriteStaysLocalAndProviderNoticeShowsOncePerProvider() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = TuanJiDatabase.getInstance(app)
        val repo = BookkeepingRepository(app, db)
        val vm = withContext(Dispatchers.Main) { TuanJiViewModel(app) }
        val server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5000 }
        val provider = AiProviderEntity(name = "OpenCode Go", category = AiProviderCategory.TOKEN_PLAN, helperHint = "旧版预设文案",
            protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local", apiKey = UUID.randomUUID().toString(),
            baseUrl = "http://127.0.0.1:${server.localPort}/v1", isActive = true, isEnabled = true, isBuiltIn = true)
        var providerId = 0L
        var session: Long? = null
        var sample: Long? = null
        try {
            withTimeout(30000) {
                vm.uiState.first { !it.isLoading }
                assertNull(repo.getActiveAiProvider())
                val saved = CompletableDeferred<Boolean>()
                withContext(Dispatchers.Main) { vm.providers.saveAiProvider(provider) { saved.complete(it) } }
                assertTrue(saved.await())
                withContext(Dispatchers.Main) { vm.sessions.setAiEnabled(true) }
                vm.uiState.first { it.aiEnabled }
                providerId = checkNotNull(repo.getActiveAiProvider()).id
                vm.uiState.first { it.activeProvider?.id == providerId }
                assertEquals(vm.uiState.value.activeProvider, repo.getActiveAiProvider())
                assertTrue(repo.getActiveAiProvider()?.helperHint != "旧版预设文案")
                val category = db.categoryDao().getAllCategories().first { it.rootType == RootType.EXPENSE }
                sample = db.transactionDao().insertTransaction(TransactionEntity(rootType = RootType.EXPENSE,
                    amountCents = 1234, categoryId = category.id, occurredAtMillis = System.currentTimeMillis() - 1000))
                val before = repo.countActiveTransactions()

                // 1) 不记账硬边界纯本地直出，不弹窗也不联网
                withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("不用记账", null) }
                val sid = vm.uiState.first { it.activeSessionId != null }.activeSessionId!!
                session = sid
                while (repo.getMessagesForSession(sid).count { it.role == ChatRole.ASSISTANT } < 1) {
                    delay(20)
                }
                vm.uiState.first { !it.isAiThinking }
                assertNull(vm.uiState.value.pendingAiSendPreview)
                assertEquals(ChatPayloadType.TEXT, repo.getMessagesForSession(sid).last().payloadType)

                // 2) 在线模型开启后，首次查账/复盘弹出一次性服务商告知；选择仅本地处理不发网络
                withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月收支", null) }
                val preview = vm.uiState.first { it.pendingAiSendPreview != null }.pendingAiSendPreview!!
                assertTrue(preview.isOneTimeNotice)
                withContext(Dispatchers.Main) { vm.chat.rejectAiSendUseLocal() }
                while (repo.getMessagesForSession(sid).count { it.role == ChatRole.ASSISTANT } < 2) {
                    delay(20)
                }
                vm.uiState.first { !it.isAiThinking && it.pendingAiSendPreview == null }
                val localReport = repo.getMessagesForSession(sid).last { it.role == ChatRole.ASSISTANT }
                assertEquals(ChatPayloadType.ANALYSIS_REPORT, localReport.payloadType)
                assertFalse(checkNotNull(AiMessageCodec.decodeAnalysis(localReport.payloadJson)).noMatches)

                // 3) 确认一次告知后，后续复盘不再重复弹窗
                withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月收支", null) }
                vm.uiState.first { it.pendingAiSendPreview != null }
                withContext(Dispatchers.Main) { vm.chat.confirmAiSend() }
                repeat(2) { round ->
                    if (round == 1) {
                        withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月支出", null) }
                    }
                    server.accept().use { socket ->
                        readHttpRequestBody(socket)
                        socket.sendFirstStreamDelta("本月正常")
                        socket.getOutputStream().write("data: [DONE]\n\n".toByteArray())
                        socket.getOutputStream().flush()
                    }
                    vm.uiState.first { !it.isAiThinking }
                    assertNull(vm.uiState.value.pendingAiSendPreview)
                    assertEquals("本月正常", repo.getMessagesForSession(sid).last().content)
                }

                // 4) 重置告知后再次联网会重新提示一次
                withContext(Dispatchers.Main) { vm.sessions.resetAiTextGrants() }
                withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月收支", null) }
                vm.uiState.first { it.pendingAiSendPreview != null }
                withContext(Dispatchers.Main) { vm.sessions.cancelAiSend() }
                assertEquals(before, repo.countActiveTransactions())
            }
        } finally {
            server.close()
            vm.viewModelScope.cancel()
            sample?.let { db.transactionDao().hardDeleteById(it) }
            session?.let { repo.deleteChatSession(it) }
            repo.revokeLocalHarnessAccess()
            if (providerId != 0L) repo.deleteAiProvider(provider.copy(id = providerId))
        }
    }

    @Test
    fun cancelPendingDraftsThroughNaturalLanguageKeepsSavedRowsUntouched() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = TuanJiDatabase.getInstance(app)
        val repo = BookkeepingRepository(app, db)
        val vm = withContext(Dispatchers.Main) { TuanJiViewModel(app) }
        var sessionId = 0L
        try {
            vm.uiState.first { !it.isLoading }
            sessionId = repo.createChatSessionWithMessage(
                "验收取消草稿",
                AiChatMessageEntity(role = ChatRole.USER, content = "生成两笔合成草稿")
            )
            val drafts = AiDraftPayload(
                drafts = listOf(
                    AiTransactionDraft(draftId = "cancel-a", amountYuan = 0.01),
                    AiTransactionDraft(draftId = "cancel-b", amountYuan = 0.02)
                )
            )
            repo.insertChatMessage(
                AiChatMessageEntity(
                    sessionId = sessionId,
                    role = ChatRole.ASSISTANT,
                    content = "待确认 2 笔",
                    payloadType = ChatPayloadType.DRAFT_TRANSACTIONS,
                    payloadJson = AiDraftPayloadCodec.encode(drafts)
                )
            )
            withContext(Dispatchers.Main) { vm.sessions.selectChatSession(sessionId) }
            withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("取消这两笔草稿", null) }
            withTimeout(10_000) {
                while (true) {
                    val messages = repo.getMessagesForSession(sessionId)
                    val card = messages.firstOrNull { it.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS }
                    val reply = messages.lastOrNull { it.role == ChatRole.ASSISTANT && it.content.contains("已取消 2 笔") }
                    if (card != null && reply != null) {
                        assertTrue(AiDraftPayloadCodec.decode(card.payloadJson)!!.drafts.all { it.cancelled })
                        break
                    }
                    delay(20)
                }
            }
        } finally {
            if (sessionId != 0L) repo.deleteChatSession(sessionId)
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun stoppedTurnsKeepOnlyUserTextAndNextReportCommitsOnce() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = withContext(Dispatchers.Main) { TuanJiViewModel(app) }
        val repo = BookkeepingRepository(app, TuanJiDatabase.getInstance(app))
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5000 }
        val provider = AiProviderEntity(
            name = "合成复盘", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local-test",
            baseUrl = "http://127.0.0.1:${server.localPort}/v1", apiKey = UUID.randomUUID().toString(),
            isActive = true, isEnabled = true, isBuiltIn = false
        )
        var providerId = 0L
        val sessions = mutableSetOf<Long>()
        try {
            withTimeout(30_000) {
                vm.uiState.first { !it.isLoading }
                assertNull(repo.getActiveAiProvider())
                val before = repo.countActiveTransactions()
                val saved = CompletableDeferred<Boolean>()
                withContext(Dispatchers.Main) { vm.providers.saveAiProvider(provider) { saved.complete(it) } }
                assertTrue(saved.await())
                withContext(Dispatchers.Main) { vm.sessions.setAiEnabled(true) }
                vm.uiState.first { it.aiEnabled }
                providerId = checkNotNull(repo.getActiveAiProvider()).id
                vm.uiState.first { it.activeProvider?.id == providerId }

                var noticed = false
                suspend fun request(prompt: String, analysis: Boolean, respond: suspend (Socket, Long) -> Unit) {
                    withContext(Dispatchers.Main) { vm.chat.sendChatPrompt(prompt, null) }
                    if (!noticed) {
                        val preview = vm.uiState.first { it.pendingAiSendPreview != null }.pendingAiSendPreview!!
                        assertTrue(preview.isOneTimeNotice)
                        withContext(Dispatchers.Main) { vm.chat.confirmAiSend() }
                        noticed = true
                    }
                    server.accept().use { socket ->
                        val body = readHttpRequestBody(socket)
                        assertTrue("在线请求统一使用流式保活", "\"stream\":true" in body)
                        val sid = vm.uiState.first { it.isAiThinking && it.activeSessionId != null }.activeSessionId!!
                        sessions.add(sid)
                        if (analysis) {
                            socket.sendFirstStreamDelta("本月", partial = true)
                            assertTrue("工具参数不能流入聊天气泡", vm.sessions.streamingReply.value.isNullOrEmpty())
                        } else assertEquals("", vm.sessions.streamingReply.value)
                        respond(socket, sid)
                    }
                    vm.uiState.first { !it.isAiThinking }
                    vm.sessions.streamingReply.first { it == null }
                }

                val query = "帮我复盘本月收支"
                val draft = "午饭28元"
                for (prompt in listOf(query, draft)) {
                    request(prompt, prompt == query) { socket, _ ->
                        withContext(Dispatchers.Main) { vm.sessions.stopChatGeneration() }
                        assertEquals("已停止生成", vm.runtime.toastEvent.value?.message)
                        socket.assertDisconnected()
                    }
                }
                val original = sessions.single()
                val messages = repo.getMessagesForSession(original)
                assertEquals(listOf(query, draft), messages.map { it.content })
                assertTrue(messages.all { it.role == ChatRole.USER })
                assertEquals(before, repo.countActiveTransactions())

                // 开启新会话时不中断原会话后台续跑，原会话照常完成落库，互不串话
                request(query, true) { socket, _ ->
                    withContext(Dispatchers.Main) { vm.sessions.startNewChatSession() }
                    vm.uiState.first { it.activeSessionId == null }
                    socket.getOutputStream().write((
                        "data: {\"choices\":[{\"delta\":{\"content\":\"后台续跑完成\\\"}\"}}]}\n\n" +
                            "data: [DONE]\n\n"
                        ).toByteArray())
                    socket.getOutputStream().flush()
                }
                withTimeout(5_000) {
                    while (repo.getMessagesForSession(original).none { it.role == ChatRole.ASSISTANT }) {
                        delay(20)
                    }
                }
                assertEquals(
                    "本月后台续跑完成",
                    repo.getMessagesForSession(original).last { it.role == ChatRole.ASSISTANT }.content
                )
                request(query, true) { socket, _ ->
                    socket.getOutputStream().write((
                        "data: {\"choices\":[{\"delta\":{\"content\":\"支出平稳\\\"}\"}}]}\n\n" +
                            "data: {\"choices\":[],\"usage\":{\"total_tokens\":20}}\n\ndata: [DONE]\n\n"
                        ).toByteArray())
                }
                val current = sessions.single { it != original }
                val report = repo.getMessagesForSession(current).single { it.role == ChatRole.ASSISTANT }
                assertEquals("本月支出平稳", report.content)
                assertEquals(20, AiUsageParser.extractMessageUsage(report)?.totalTokens)
                request(query, true) { socket, sid ->
                    withContext(Dispatchers.Main) { vm.sessions.deleteChatSession(sid) }
                    socket.assertDisconnected()
                }
                vm.uiState.first { it.activeSessionId == null }
                assertTrue(repo.getMessagesForSession(current).isEmpty())
                assertEquals(before, repo.countActiveTransactions())
            }
        } finally {
            server.close()
            vm.viewModelScope.cancel()
            sessions.forEach { repo.deleteChatSession(it) }
            repo.revokeLocalHarnessAccess()
            if (providerId != 0L) repo.deleteAiProvider(provider.copy(id = providerId))
        }
    }

    @Test
    fun rapidStreamingAndStopNeverLeavesZombieBubbleOrLocksThinking() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = withContext(Dispatchers.Main) { TuanJiViewModel(app) }
        val repo = BookkeepingRepository(app, TuanJiDatabase.getInstance(app))
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5000 }
        val provider = AiProviderEntity(
            name = "高频并发复盘", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local-race",
            baseUrl = "http://127.0.0.1:${server.localPort}/v1", apiKey = UUID.randomUUID().toString(),
            isActive = true, isEnabled = true, isBuiltIn = false
        )
        var providerId = 0L
        val sessions = mutableSetOf<Long>()
        val workerThreads = mutableListOf<Thread>()
        try {
            withTimeout(30_000) {
                vm.uiState.first { !it.isLoading }
                val saved = CompletableDeferred<Boolean>()
                withContext(Dispatchers.Main) { vm.providers.saveAiProvider(provider) { saved.complete(it) } }
                assertTrue(saved.await())
                withContext(Dispatchers.Main) { vm.sessions.setAiEnabled(true) }
                vm.uiState.first { it.aiEnabled }
                providerId = checkNotNull(repo.getActiveAiProvider()).id
                vm.uiState.first { it.activeProvider?.id == providerId }

                repeat(8) { round ->
                    withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月收支", null) }
                    if (round == 0) {
                        vm.uiState.first { it.pendingAiSendPreview != null }
                        withContext(Dispatchers.Main) { vm.chat.confirmAiSend() }
                    }
                    val socket = server.accept()
                    val streaming = CompletableDeferred<Unit>()
                    val t = Thread {
                        socket.use { s ->
                            try {
                                val reqBody = readHttpRequestBody(s)
                                check("\"stream\":true" in reqBody)
                                val out = s.getOutputStream()
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
                                streaming.complete(Unit)
                                repeat(400) {
                                    out.write("data: {\"choices\":[{\"delta\":{\"content\":\"流\"}}]}\n\n".toByteArray())
                                    out.flush()
                                    Thread.sleep(1)
                                }
                            } catch (_: Exception) {
                                // 客户端主动停止关闭连接属预期行为
                            }
                        }
                    }.apply { isDaemon = true; start() }
                    workerThreads.add(t)

                    streaming.await()
                    assertTrue(vm.sessions.streamingReply.value.isNullOrEmpty())
                    val sid = vm.uiState.first { it.activeSessionId != null }.activeSessionId!!
                    sessions.add(sid)
                    withContext(Dispatchers.Main) { vm.sessions.stopChatGeneration() }
                    vm.uiState.first { !it.isAiThinking }
                    vm.sessions.streamingReply.first { it == null }
                    delay(60)
                    assertNull("IO 线程不应在停止后复活流式气泡", vm.sessions.streamingReply.value)
                    assertFalse(vm.uiState.value.isAiThinking)
                }

                val sid = sessions.single()
                assertTrue(repo.getMessagesForSession(sid).all { it.role == ChatRole.USER })

                // 停止竞态后输入与新发送依然完全可用
                withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月支出", null) }
                server.accept().use { socket ->
                    readHttpRequestBody(socket)
                    socket.sendFirstStreamDelta("恢复正常")
                    socket.getOutputStream().write("data: [DONE]\n\n".toByteArray())
                    socket.getOutputStream().flush()
                }
                vm.uiState.first { !it.isAiThinking }
                assertNull(vm.sessions.streamingReply.value)
                assertEquals("恢复正常", repo.getMessagesForSession(sid).last { it.role == ChatRole.ASSISTANT }.content)
            }
        } finally {
            server.close()
            workerThreads.forEach {
                try {
                    it.interrupt()
                } catch (_: Exception) {
                    // ignore
                }
            }
            vm.viewModelScope.cancel()
            sessions.forEach { repo.deleteChatSession(it) }
            repo.revokeLocalHarnessAccess()
            if (providerId != 0L) repo.deleteAiProvider(provider.copy(id = providerId))
        }
    }

    @Test
    fun selectSessionGoOfflineRevokeAndLockCancelInFlightGeneration() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = withContext(Dispatchers.Main) { TuanJiViewModel(app) }
        val repo = BookkeepingRepository(app, TuanJiDatabase.getInstance(app))
        val lockStore = AppLockStore(app)
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5000 }
        val provider = AiProviderEntity(
            name = "生命周期取消", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local-cancel",
            baseUrl = "http://127.0.0.1:${server.localPort}/v1", apiKey = UUID.randomUUID().toString(),
            isActive = true, isEnabled = true, isBuiltIn = false
        )
        var providerId = 0L
        val sessions = mutableSetOf<Long>()
        val otherSid = repo.createChatSession("目标切换会话")
        sessions.add(otherSid)
        try {
            withTimeout(30_000) {
                vm.uiState.first { !it.isLoading }
                val saved = CompletableDeferred<Boolean>()
                withContext(Dispatchers.Main) { vm.providers.saveAiProvider(provider) { saved.complete(it) } }
                assertTrue(saved.await())
                withContext(Dispatchers.Main) { vm.sessions.setAiEnabled(true) }
                vm.uiState.first { it.aiEnabled }
                providerId = checkNotNull(repo.getActiveAiProvider()).id
                vm.uiState.first { it.activeProvider?.id == providerId }

                var needNotice = true
                suspend fun startStreamingAndTrigger(action: suspend (Long) -> Unit) {
                    withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月消费", null) }
                    if (needNotice) {
                        vm.uiState.first { it.pendingAiSendPreview != null }
                        withContext(Dispatchers.Main) { vm.chat.confirmAiSend() }
                        needNotice = false
                    }
                    server.accept().use { socket ->
                        readHttpRequestBody(socket)
                        val sid = vm.uiState.first { it.isAiThinking && it.activeSessionId != null }.activeSessionId!!
                        sessions.add(sid)
                        socket.sendFirstStreamDelta("进行中", partial = true)
                        assertTrue("工具参数不能流入聊天气泡", vm.sessions.streamingReply.value.isNullOrEmpty())
                        action(sid)
                        socket.assertDisconnected()
                    }
                    vm.uiState.first { !it.isAiThinking }
                    vm.sessions.streamingReply.first { it == null }
                }

                // 1) 切换到另一个既有会话：后台继续完成落库到原会话，不污染目标会话
                var firstSid = 0L
                withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月消费", null) }
                if (needNotice) {
                    vm.uiState.first { it.pendingAiSendPreview != null }
                    withContext(Dispatchers.Main) { vm.chat.confirmAiSend() }
                    needNotice = false
                }
                server.accept().use { socket ->
                    readHttpRequestBody(socket)
                    val sid = vm.uiState.first { it.isAiThinking && it.activeSessionId != null }.activeSessionId!!
                    firstSid = sid
                    sessions.add(sid)
                    socket.sendFirstStreamDelta("进行中", partial = true)
                    assertTrue("工具参数不能流入聊天气泡", vm.sessions.streamingReply.value.isNullOrEmpty())
                    withContext(Dispatchers.Main) { vm.sessions.selectChatSession(otherSid) }
                    vm.uiState.first { it.activeSessionId == otherSid }
                    socket.getOutputStream().write("data: {\"choices\":[{\"delta\":{\"content\":\"完成\\\"}\"}}]}\n\ndata: [DONE]\n\n".toByteArray())
                    socket.getOutputStream().flush()
                }
                withTimeout(5_000) {
                    while (repo.getMessagesForSession(firstSid).none { it.role == ChatRole.ASSISTANT }) {
                        delay(20)
                    }
                }
                assertEquals("进行中完成", repo.getMessagesForSession(firstSid).last { it.role == ChatRole.ASSISTANT }.content)
                assertTrue(repo.getMessagesForSession(otherSid).isEmpty())

                // 2) 切回本地离线
                startStreamingAndTrigger {
                    withContext(Dispatchers.Main) { vm.providers.clearActiveAiProvider() }
                }
                vm.uiState.first { !it.aiEnabled && it.onlineProvider == null }
                assertEquals(providerId, repo.getActiveAiProvider()?.id)
                assertTrue(repo.getMessagesForSession(otherSid).all { it.role == ChatRole.USER })

                // 重新启用服务商，开启分类外发后测试撤权
                withContext(Dispatchers.Main) { vm.sessions.setAiEnabled(true) }
                vm.uiState.first { it.aiEnabled }
                vm.uiState.first { it.activeProvider?.id == providerId }
                withContext(Dispatchers.Main) { vm.sessions.setAiSendScope(AiSendScope.CATEGORIES, true) }
                vm.uiState.first { it.aiSendScopes.sendCategories }

                // 3) 关闭外发开关撤权
                startStreamingAndTrigger {
                    withContext(Dispatchers.Main) { vm.sessions.setAiSendScope(AiSendScope.CATEGORIES, false) }
                }
                vm.uiState.first { !it.aiSendScopes.sendCategories }

                // 4) 重置服务商首次告知
                startStreamingAndTrigger {
                    withContext(Dispatchers.Main) { vm.sessions.resetAiTextGrants() }
                }
                needNotice = true

                // 5) 应用锁锁屏（遵循规则：固定测试 PIN 123456，测后立即关闭）
                lockStore.savePin("123456")
                lockStore.setLockEnabledMirror(true)
                startStreamingAndTrigger {
                    withContext(Dispatchers.Main) { vm.privacy.lockIfEnabled() }
                }
                vm.privacy.isAppLocked.first { it }
                assertTrue(repo.getMessagesForSession(otherSid).all { it.role == ChatRole.USER })
            }
        } finally {
            lockStore.clearPin()
            withContext(Dispatchers.Main) { vm.sessions.setAiSendScope(AiSendScope.CATEGORIES, true) }
            server.close()
            vm.viewModelScope.cancel()
            sessions.forEach { repo.deleteChatSession(it) }
            repo.revokeLocalHarnessAccess()
            if (providerId != 0L) repo.deleteAiProvider(provider.copy(id = providerId))
        }
    }

    @Test
    fun midStreamFailureKeepsInputWithoutFallbackAndDeletedSessionRejectsOrphanMessage() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = withContext(Dispatchers.Main) { TuanJiViewModel(app) }
        val repo = BookkeepingRepository(app, TuanJiDatabase.getInstance(app))
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5000 }
        val provider = AiProviderEntity(
            name = "半途断流回退", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local-fail",
            baseUrl = "http://127.0.0.1:${server.localPort}/v1", apiKey = UUID.randomUUID().toString(),
            isActive = true, isEnabled = true, isBuiltIn = false
        )
        var providerId = 0L
        var activeSid = 0L
        try {
            withTimeout(20_000) {
                vm.uiState.first { !it.isLoading }
                val saved = CompletableDeferred<Boolean>()
                withContext(Dispatchers.Main) { vm.providers.saveAiProvider(provider) { saved.complete(it) } }
                assertTrue(saved.await())
                withContext(Dispatchers.Main) { vm.sessions.setAiEnabled(true) }
                vm.uiState.first { it.aiEnabled }
                providerId = checkNotNull(repo.getActiveAiProvider()).id
                vm.uiState.first { it.activeProvider?.id == providerId }

                withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("帮我复盘本月消费", null) }
                vm.uiState.first { it.pendingAiSendPreview != null }
                withContext(Dispatchers.Main) { vm.chat.confirmAiSend() }
                server.accept().use { socket ->
                    assertTrue(readHttpRequestBody(socket).contains("QUERY_LEDGER"))
                    activeSid = vm.uiState.first { it.isAiThinking && it.activeSessionId != null }.activeSessionId!!
                    socket.sendFirstStreamDelta("半截不应保存", partial = true)
                    assertTrue("工具参数不能流入聊天气泡", vm.sessions.streamingReply.value.isNullOrEmpty())
                    // 半途断开，不能自动切换到本地，也不能展示未完成的回复。
                }
                vm.uiState.first { !it.isAiThinking }
                assertNull(vm.sessions.streamingReply.value)
                val report = repo.getMessagesForSession(activeSid).single { it.role == ChatRole.ASSISTANT }
                assertEquals(ChatPayloadType.TEXT, report.payloadType)
                assertTrue(AiMessageCodec.decodeTextMeta(report.payloadJson)?.retrySuggested == true)
                assertTrue(report.content, "未自动切换" in report.content)
                assertFalse(report.content, report.content.contains("半截不应保存"))
                assertNull(AiUsageParser.extractMessageUsage(report))

                // 事务内会话存在性复检：已删会话拒绝写入孤儿消息
                repo.deleteChatSession(activeSid)
                val orphanResult = repo.insertChatMessage(
                    AiChatMessageEntity(sessionId = activeSid, role = ChatRole.ASSISTANT, content = "孤儿消息")
                )
                assertEquals(-1L, orphanResult)
                assertTrue(repo.getMessagesForSession(activeSid).isEmpty())
                activeSid = 0L
            }
        } finally {
            server.close()
            vm.viewModelScope.cancel()
            if (activeSid != 0L) repo.deleteChatSession(activeSid)
            repo.revokeLocalHarnessAccess()
            if (providerId != 0L) repo.deleteAiProvider(provider.copy(id = providerId))
        }
    }

    @Test
    fun offlineAiDeleteSoftDeletesOnlyTargetAndUndoRestoresInRealRoom() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = TuanJiDatabase.getInstance(app)
        val repo = BookkeepingRepository(app, db)
        val vm = withContext(Dispatchers.Main) { TuanJiViewModel(app) }
        var coffeeId = 0L
        var keepId = 0L
        var sessionId: Long? = null
        try {
            withTimeout(25_000) {
                vm.uiState.first { !it.isLoading }
                assertFalse(vm.uiState.value.aiEnabled)
                val category = db.categoryDao().getAllCategories().first { it.rootType == RootType.EXPENSE }
                val now = System.currentTimeMillis()
                coffeeId = db.transactionDao().insertTransaction(
                    TransactionEntity(
                        rootType = RootType.EXPENSE,
                        amountCents = 123,
                        categoryId = category.id,
                        occurredAtMillis = now,
                        merchant = "测试咖啡删账样本",
                        note = "真库删账验证",
                        stableId = "test-del-coffee-${UUID.randomUUID()}"
                    )
                )
                keepId = db.transactionDao().insertTransaction(
                    TransactionEntity(
                        rootType = RootType.EXPENSE,
                        amountCents = 2800,
                        categoryId = category.id,
                        occurredAtMillis = now,
                        merchant = "保留样本餐馆",
                        note = "不得误删",
                        stableId = "test-keep-lunch-${UUID.randomUUID()}"
                    )
                )

                withContext(Dispatchers.Main) { vm.chat.sendChatPrompt("把今天1.23元那笔测试咖啡删账样本删掉", null) }
                val sid = vm.uiState.first { it.activeSessionId != null }.activeSessionId!!
                sessionId = sid
                while (repo.getMessagesForSession(sid).none { it.role == ChatRole.ASSISTANT }) {
                    delay(20)
                }
                vm.uiState.first { !it.isAiThinking }
                val reply = repo.getMessagesForSession(sid).last { it.role == ChatRole.ASSISTANT }
                val receipt = AiMessageCodec.decodeTextMeta(reply.payloadJson)?.harnessReceipt
                assertEquals("SUCCEEDED", receipt?.status)
                assertTrue("回复应提示移入回收站", reply.content.contains("回收站"))
                assertTrue("目标账单应已移入回收站", db.transactionDao().getById(coffeeId)?.deletedAtMillis != null)
                assertNull("无关账单绝不能被误删", db.transactionDao().getById(keepId)?.deletedAtMillis)

                val undoToken = checkNotNull(receipt?.undoToken)
                withContext(Dispatchers.Main) { vm.sessions.undoHarnessOperation(reply, undoToken, skipConflicts = false) }
                withTimeout(5_000) {
                    while (db.transactionDao().getById(coffeeId)?.deletedAtMillis != null) {
                        delay(20)
                    }
                }
                assertNull("撤销删除后账单应恢复生效", db.transactionDao().getById(coffeeId)?.deletedAtMillis)
            }
        } finally {
            vm.viewModelScope.cancel()
            if (coffeeId != 0L) db.transactionDao().hardDeleteById(coffeeId)
            if (keepId != 0L) db.transactionDao().hardDeleteById(keepId)
            sessionId?.let { repo.deleteChatSession(it) }
        }
    }

    private fun Socket.assertDisconnected() {
        try {
            assertEquals(-1, getInputStream().read())
        } catch (_: SocketException) {
            // 对端主动重置连接同样表示已断开。
        }
    }
}
