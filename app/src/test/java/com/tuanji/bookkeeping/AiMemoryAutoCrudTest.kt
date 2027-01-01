package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiMemoryActionMeta
import com.tuanji.bookkeeping.ai.AiPromptBuilder
import com.tuanji.bookkeeping.ai.AiPromptCatalogs
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.MemoryPrefill
import com.tuanji.bookkeeping.domain.MemoryPrefillCatalog
import com.tuanji.bookkeeping.data.repository.MemoryCommandExecutor
import com.tuanji.bookkeeping.data.repository.MemoryCommandGateway
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.PersonalMemoryStore
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.MemoryCommand
import com.tuanji.bookkeeping.engine.memory.MemoryCommandParser
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceQuery
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * AI 记账自然语言自动记忆读写删 + 边界与隐私合规全覆盖测试：
 * - 写入/更新/重复无操作/删除/无损撤销
 * - 词典别名规范化后规则挂载到规范商户
 * - 歧义候选不猜测、高危字段拒绝（金额/方向/退款/分摊/关联人自动预填）
 * - 暂停学习阻止写入但允许删除、分字段开关拦截
 * - 200 条有界容量淘汰、清除代数后旧快照不复活
 * - 隐私隔离：记忆对话轮次绝不进入外发历史与在线提示词
 */
class AiMemoryAutoCrudTest {

    private val categories = listOf(
        CategoryEntity(id = 1, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "food", colorHex = 0xFFFF8A65),
        CategoryEntity(id = 11, rootType = RootType.EXPENSE, parentId = 1, name = "三餐正餐", iconKey = "food", colorHex = 0xFFFF8A65),
        CategoryEntity(id = 12, rootType = RootType.EXPENSE, parentId = 1, name = "奶茶咖啡", iconKey = "coffee", colorHex = 0xFF8D6E63),
        CategoryEntity(id = 2, rootType = RootType.EXPENSE, parentId = null, name = "交通出行", iconKey = "car", colorHex = 0xFF42A5F5),
        CategoryEntity(id = 21, rootType = RootType.EXPENSE, parentId = 2, name = "地铁公交", iconKey = "bus", colorHex = 0xFF42A5F5),
        CategoryEntity(id = 22, rootType = RootType.EXPENSE, parentId = 2, name = "打车网约车", iconKey = "taxi", colorHex = 0xFF42A5F5)
    )
    private val ledgers = listOf(
        LedgerEntity(id = 1, name = "日常账本", iconKey = "book", colorHex = 0xFF4F8A7B, isDefault = true),
        LedgerEntity(id = 2, name = "差旅账本", iconKey = "flight", colorHex = 0xFF42A5F5, isDefault = false)
    )
    private val platforms = listOf(
        PlatformEntity(id = 1, name = "美团", iconKey = "plat_meituan", colorHex = 0xFFFFC107),
        PlatformEntity(id = 2, name = "饿了么", iconKey = "plat_eleme", colorHex = 0xFF2196F3)
    )
    private val accounts = listOf(
        PaymentAccountEntity(id = 1, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信", iconKey = "pay_wechat", colorHex = 0xFF07C160),
        PaymentAccountEntity(id = 2, name = "招商信用卡", groupType = AccountGroupType.CREDIT, institution = "招行", iconKey = "pay_card", colorHex = 0xFFE53935, isLiability = true)
    )

    private class FakeMemoryGateway(
        var settings: MemorySettings = MemorySettings()
    ) : MemoryCommandGateway {
        private var nextRuleId = 1L
        private var nextAliasId = 1L
        val rules = mutableListOf<PreferenceRule>()
        val aliases = mutableListOf<AliasEntry>()
        val evidence = mutableListOf<EvidenceRecord>()

        override suspend fun getMemorySettings(): MemorySettings = settings
        override suspend fun getAllMemoryRules(): List<PreferenceRule> = rules.toList()
        override suspend fun getAllMemoryAliases(): List<AliasEntry> = aliases.toList()
        override suspend fun getAllMemoryEvidence(): List<EvidenceRecord> = evidence.toList()

        override suspend fun saveMemoryRule(rule: PreferenceRule): Long {
            val id = if (rule.id > 0L) rule.id else nextRuleId++
            val saved = rule.copy(id = id)
            rules.removeAll { it.id == id }
            rules.add(saved)
            while (rules.size > PersonalMemoryStore.MAX_STORED_RULES) {
                rules.removeAt(0)
            }
            return id
        }

        override suspend fun deleteMemoryRule(id: Long): Int {
            val before = rules.size
            rules.removeAll { it.id == id }
            return before - rules.size
        }

        override suspend fun saveMemoryAlias(entry: AliasEntry): Long {
            val id = if (entry.id > 0L) entry.id else nextAliasId++
            val saved = entry.copy(id = id)
            aliases.removeAll { it.id == id }
            aliases.add(saved)
            while (aliases.size > PersonalMemoryStore.MAX_STORED_ALIASES) {
                aliases.removeAt(0)
            }
            return id
        }

        override suspend fun deleteMemoryAlias(id: Long): Int {
            val before = aliases.size
            aliases.removeAll { it.id == id }
            return before - aliases.size
        }

        override suspend fun deleteMemoryEvidenceRecords(records: List<EvidenceRecord>) {
            val keys = records.map { Triple(it.transactionStableId, it.field, it.merchantKey) }.toSet()
            evidence.removeAll { Triple(it.transactionStableId, it.field, it.merchantKey) in keys }
        }

        override suspend fun restoreMemoryEvidenceRecords(records: List<EvidenceRecord>) {
            evidence.addAll(records)
        }
    }

    @Test
    fun upsertUpdateDeleteAndLosslessUndo_fullLifecycle() = runBlocking {
        val gw = FakeMemoryGateway()

        // 1. 新增分类习惯
        val createCmd = MemoryCommandParser.parse("以后咖啡都记奶茶咖啡")!!
        val createRes = MemoryCommandExecutor.execute(createCmd, gw, categories, ledgers, platforms, accounts)
        assertNotNull(createRes.undoSnapshot)
        assertEquals(1, gw.rules.size)
        assertEquals(12L, gw.rules.single().targetValue)

        // 2. 更新到另一个分类
        val updateCmd = MemoryCommandParser.parse("以后咖啡都记三餐正餐")!!
        val updateRes = MemoryCommandExecutor.execute(updateCmd, gw, categories, ledgers, platforms, accounts)
        assertNotNull(updateRes.undoSnapshot)
        assertEquals(1, gw.rules.size)
        assertEquals(11L, gw.rules.single().targetValue)
        assertTrue(updateRes.replyText.contains("原为「奶茶咖啡」"))

        // 3. 撤销更新 -> 无损恢复到 12L（奶茶咖啡）
        assertTrue(MemoryCommandExecutor.undo(updateRes.undoSnapshot!!, gw))
        assertEquals(1, gw.rules.size)
        assertEquals(12L, gw.rules.single().targetValue)

        // 4. 加入一条相关学习证据，然后删除「咖啡」习惯
        gw.evidence.add(
            EvidenceRecord(
                transactionStableId = "tx-1",
                ledgerId = 1L,
                direction = "EXPENSE",
                merchantKey = MemoryEngine.normalizeKey("咖啡")!!,
                scene = null,
                field = MemoryField.CATEGORY,
                targetValue = 12L,
                confirmedAtMillis = 1_000L,
                localDate = LocalDate.of(2026, 12, 25),
                origin = EvidenceOrigin.USER_ACTIVE
            )
        )
        val delCmd = MemoryCommandParser.parse("忘掉咖啡的分类习惯")!!
        val delRes = MemoryCommandExecutor.execute(delCmd, gw, categories, ledgers, platforms, accounts)
        assertNotNull(delRes.undoSnapshot)
        assertTrue(gw.rules.isEmpty())
        assertTrue(gw.evidence.isEmpty())

        // 5. 撤销删除 -> 规则与证据完整恢复
        assertTrue(MemoryCommandExecutor.undo(delRes.undoSnapshot!!, gw))
        assertEquals(1, gw.rules.size)
        assertEquals(12L, gw.rules.single().targetValue)
        assertEquals(1, gw.evidence.size)
    }

    @Test
    fun onlyAppliedValuesExplainTheirSourceAndUndoStopsNewHints() = runBlocking {
        val gw = FakeMemoryGateway()
        val cmd = MemoryCommandParser.parse("以后老王家都记三餐正餐")!!
        val change = MemoryCommandExecutor.execute(cmd, gw, categories, ledgers, platforms, accounts)
        val catalog = MemoryPrefillCatalog(categories, ledgers, platforms, accounts)
        val draft = AiTransactionDraft("local", amountYuan = 28.0, merchant = "老王家")
        fun prefill(input: AiTransactionDraft = draft): AiTransactionDraft {
            val rec = MemoryEngine.recommend(PreferenceQuery(1L, "EXPENSE", input.merchant, null),
                aliases = gw.aliases, rules = gw.rules, evidence = gw.evidence, nowMillis = 2000L, settings = gw.settings)
            return MemoryPrefill.applyToAiDraft(input, rec, catalog)
        }
        val result = prefill()
        assertEquals(listOf("分类 → 三餐正餐（固定规则）"), result.memoryBasis)
        assertEquals(result, result.forConfirmation(result))
        assertTrue(result.copy(categoryName = "饮料").forConfirmation(result).memoryBasis.isEmpty())
        assertEquals(emptyList<String>(), prefill(draft.copy(categoryName = "奶茶咖啡")).memoryBasis)
        val card = AiChatMessageEntity(role = ChatRole.ASSISTANT, content = "已入账",
            payloadType = ChatPayloadType.DRAFT_TRANSACTIONS, payloadJson = AiDraftPayloadCodec.encodeDrafts(listOf(result)))
        assertEquals(listOf("已入账"), AiChatHistoryFilter.buildOnlineHistory(listOf(card)).map { it.text })
        gw.settings = MemorySettings(preferencesEnabled = false)
        assertEquals(draft, prefill())
        gw.settings = MemorySettings(learningPaused = true)
        assertEquals(result, prefill())
        assertTrue(MemoryCommandExecutor.undo(change.undoSnapshot!!, gw))
        assertEquals(draft, prefill())
    }

    @Test
    fun aliasNormalizationAndRuleMounting_workTogether() = runBlocking {
        val gw = FakeMemoryGateway()

        // 先建立个人词典别名：把老王家改成老王面馆
        val aliasCmd = MemoryCommandParser.parse("把老王家改成老王面馆")!!
        val aliasRes = MemoryCommandExecutor.execute(aliasCmd, gw, categories, ledgers, platforms, accounts)
        assertNotNull(aliasRes.undoSnapshot)
        assertEquals(1, gw.aliases.size)
        assertEquals(MemoryEngine.normalizeKey("老王面馆"), gw.aliases.single().targetMerchantKey)

        // 再设老王家的分类习惯 -> 自动挂载到规范商户「老王面馆」
        val ruleCmd = MemoryCommandParser.parse("以后老王家都记三餐正餐")!!
        val ruleRes = MemoryCommandExecutor.execute(ruleCmd, gw, categories, ledgers, platforms, accounts)
        assertNotNull(ruleRes.undoSnapshot)
        assertEquals(1, gw.rules.size)
        assertEquals(MemoryEngine.normalizeKey("老王面馆"), gw.rules.single().merchantKey)

        // 验证 MemoryEngine 推荐：用「老王家」查询能通过别名命中「三餐正餐」
        val rec = MemoryEngine.recommend(
            query = PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "老王家", scene = null),
            aliases = gw.aliases,
            rules = gw.rules,
            evidence = gw.evidence,
            settings = gw.settings,
            nowMillis = 2_000L
        )
        assertEquals(11L, rec.fields[MemoryField.CATEGORY]?.value)
    }

    @Test
    fun pausedLearningAndFieldSwitchesAndAmbiguity_enforceStrictBoundaries() = runBlocking {
        val gw = FakeMemoryGateway(
            settings = MemorySettings(
                preferencesEnabled = true,
                learningPaused = true,
                accountLearningEnabled = false
            )
        )
        // 预先放入一条已有规则
        gw.saveMemoryRule(
            PreferenceRule(
                id = 0L,
                ledgerId = 1L,
                direction = "EXPENSE",
                merchantKey = MemoryEngine.normalizeKey("瑞幸")!!,
                scene = null,
                field = MemoryField.CATEGORY,
                targetValue = 12L
            )
        )

        // 暂停学习时：拒绝新增，但允许删除！
        val blockedUpsert = MemoryCommandExecutor.execute(
            MemoryCommandParser.parse("以后星巴克都记奶茶咖啡")!!,
            gw, categories, ledgers, platforms, accounts
        )
        assertNull(blockedUpsert.undoSnapshot)
        assertEquals(1, gw.rules.size)

        val allowedDelete = MemoryCommandExecutor.execute(
            MemoryCommandParser.parse("忘掉瑞幸的分类习惯")!!,
            gw, categories, ledgers, platforms, accounts
        )
        assertNotNull(allowedDelete.undoSnapshot)
        assertTrue(gw.rules.isEmpty())

        // 恢复学习但关闭账户学习开关 -> 账户规则被拒，分类规则允许
        gw.settings = MemorySettings(learningPaused = false, accountLearningEnabled = false)
        val blockedAcc = MemoryCommandExecutor.execute(
            MemoryCommandParser.parse("以后星巴克默认用微信零钱付")!!,
            gw, categories, ledgers, platforms, accounts
        )
        assertNull(blockedAcc.undoSnapshot)
        assertTrue(gw.rules.isEmpty())
        assertTrue(blockedAcc.replyText.contains("支付账户学习"))

        // 歧义目标不猜测（“车”同时匹配地铁公交不匹配，换“餐”同时匹配餐饮美食与三餐正餐 -> 测试多分类歧义）
        val ambiguousCats = categories + CategoryEntity(
            id = 99,
            rootType = RootType.EXPENSE,
            parentId = 1,
            name = "精品咖啡",
            iconKey = "coffee",
            colorHex = 0xFF795548
        )
        val ambRes = MemoryCommandExecutor.execute(
            MemoryCommandParser.parse("以后瑞幸都记咖啡")!!,
            gw, ambiguousCats, ledgers, platforms, accounts
        )
        assertNull(ambRes.undoSnapshot)
        assertTrue(gw.rules.isEmpty())
        assertTrue(ambRes.replyText.contains("对应多个候选项"))

        // 高危字段拒绝 & 关联人自动预填拒绝
        val highRisk = MemoryCommandExecutor.execute(
            MemoryCommandParser.parse("以后咖啡默认记28元")!!,
            gw, categories, ledgers, platforms, accounts
        )
        assertNull(highRisk.undoSnapshot)
        assertTrue(gw.rules.isEmpty())

        val personBlocked = MemoryCommandExecutor.execute(
            MemoryCommand.UpsertPreference(subject = "聚餐", targetHint = "小明", fieldHint = MemoryField.PERSON),
            gw, categories, ledgers, platforms, accounts
        )
        assertNull(personBlocked.undoSnapshot)
        assertTrue(personBlocked.replyText.contains("关联人"))
    }

    @Test
    fun capacityBoundAndClearGeneration_neverExceedOrResurrect() = runBlocking {
        val gw = FakeMemoryGateway()
        for (i in 1..215) {
            gw.saveMemoryRule(
                PreferenceRule(
                    id = 0L,
                    ledgerId = 1L,
                    direction = "EXPENSE",
                    merchantKey = "merchant_$i",
                    scene = null,
                    field = MemoryField.CATEGORY,
                    targetValue = 12L
                )
            )
        }
        assertEquals(PersonalMemoryStore.MAX_STORED_RULES, gw.rules.size)
        assertFalse(gw.rules.any { it.merchantKey == "merchant_1" })
        assertTrue(gw.rules.any { it.merchantKey == "merchant_215" })
        val before = gw.rules.toList()
        val full = MemoryCommandExecutor.execute(
            MemoryCommandParser.parse("以后咖啡都记三餐正餐")!!, gw, categories, ledgers, platforms, accounts
        )
        assertNull(full.undoSnapshot)
        assertEquals(before, gw.rules)

        // 关闭偏好开关后不返回旧记忆，防止已停用/清除记忆渗入推荐
        val disabledRec = MemoryEngine.recommend(
            query = PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "merchant_215", scene = null),
            aliases = gw.aliases,
            rules = gw.rules,
            evidence = gw.evidence,
            settings = MemorySettings(preferencesEnabled = false),
            nowMillis = 50_000L
        )
        assertTrue(disabledRec.fields.isEmpty())
    }

    @Test
    fun platformPreferenceStaysLocalEvenWhenHistoryIsEnabled() {
        val text = "以后瑞幸都在美团"
        val command = MemoryCommandParser.parse(text) as MemoryCommand.UpsertPreference
        assertEquals("瑞幸", command.subject)
        assertEquals("美团", command.targetHint)
        val history = AiChatHistoryFilter.buildOnlineHistory(listOf(
            AiChatMessageEntity(id = 1, sessionId = 1, role = ChatRole.USER, content = text, payloadType = ChatPayloadType.TEXT)
        ))
        assertTrue(history.isEmpty())
        assertTrue(MemoryCommandParser.parse("以后瑞幸都在美团还是京东？") is MemoryCommand.RejectedHighRisk)
    }

    @Test
    fun privacyIsolation_memoryTurnsExcludedFromOnlineHistoryAndPrompt() {
        val memoryMeta = AiMessageCodec.encodeTextMeta(
            AiTextMessagePayload(memoryAction = AiMemoryActionMeta(summary = "已记住习惯：秘密小店 → 奶茶咖啡", undoToken = "tok1"))
        )
        val messages = listOf(
            AiChatMessageEntity(id = 1, sessionId = 1, role = ChatRole.USER, content = "午餐28", payloadType = ChatPayloadType.TEXT),
            AiChatMessageEntity(id = 2, sessionId = 1, role = ChatRole.ASSISTANT, content = "已入账", payloadType = ChatPayloadType.TEXT),
            AiChatMessageEntity(id = 3, sessionId = 1, role = ChatRole.USER, content = "以后秘密小店都记奶茶咖啡", payloadType = ChatPayloadType.TEXT),
            AiChatMessageEntity(id = 4, sessionId = 1, role = ChatRole.ASSISTANT, content = "已记住习惯：「秘密小店」分类 → 「奶茶咖啡」", payloadType = ChatPayloadType.TEXT, payloadJson = memoryMeta),
            AiChatMessageEntity(id = 5, sessionId = 1, role = ChatRole.USER, content = "咖啡19", payloadType = ChatPayloadType.TEXT)
        )
        val filteredHistory = AiChatHistoryFilter.buildOnlineHistory(messages)
        assertEquals(3, filteredHistory.size)
        assertTrue(filteredHistory.none { it.text.contains("秘密小店") })

        val prompt = AiPromptBuilder.buildWriteSystemPrompt(
            today = "2026-12-25",
            scopes = AiSendScopes.defaults(),
            catalogs = AiPromptCatalogs()
        )
        assertFalse(prompt.contains("秘密小店"))
    }

    @Test
    fun staleUndoCannotOverwriteLaterChanges() = runBlocking {
        val gw = FakeMemoryGateway()
        suspend fun apply(text: String) = MemoryCommandExecutor.execute(
            MemoryCommandParser.parse(text)!!, gw, categories, ledgers, platforms, accounts)
        val first = apply("以后咖啡都记奶茶咖啡")
        apply("以后咖啡都记三餐正餐")
        assertFalse(MemoryCommandExecutor.undo(first.undoSnapshot!!, gw))
        assertEquals(11L, gw.rules.single().targetValue)
    }

    @Test
    fun conflictingAliasesAndOtherLedgersAreProtected() = runBlocking {
        val gw = FakeMemoryGateway()
        suspend fun apply(text: String) = MemoryCommandExecutor.execute(
            MemoryCommandParser.parse(text)!!, gw, categories, ledgers, platforms, accounts)
        apply("把老王家改成老王面馆")
        gw.saveMemoryAlias(gw.aliases.single().copy(id = 0, ledgerId = null, targetMerchantKey = "另一家"))
        assertNull(apply("以后老王家都记三餐正餐").undoSnapshot)
        assertNull(apply("把老王家改成西餐厅").undoSnapshot)
        assertNull(apply("删除老王家的别名").undoSnapshot)
        assertEquals(2, gw.aliases.size)
        gw.aliases.clear()
        apply("以后咖啡都记奶茶咖啡")
        gw.saveMemoryRule(gw.rules.single().copy(id = 0, ledgerId = 2))
        assertNull(apply("忘掉咖啡的分类习惯").undoSnapshot)
        assertEquals(2, gw.rules.size)
    }

    @Test
    fun onlineHistoryNeverIncludesRawPayloadOrDamagedMemoryReply() {
        val input = AiChatMessageEntity(sessionId = 1, role = ChatRole.USER,
            content = "以后" + "秘密小店".repeat(2000) + "都记咖啡", payloadType = ChatPayloadType.TEXT)
        val damagedReply = input.copy(role = ChatRole.ASSISTANT, content = "秘密小店", payloadJson = "{")
        val draft = damagedReply.copy(content = "两笔", payloadType = ChatPayloadType.DRAFT_TRANSACTIONS,
            payloadJson = """{"merchant":"本机词典商户","savedStableUid":"private"}""")
        val history = AiChatHistoryFilter.buildOnlineHistory(listOf(input, damagedReply, draft))
        assertEquals(listOf("两笔"), history.map { it.text })
    }
}
