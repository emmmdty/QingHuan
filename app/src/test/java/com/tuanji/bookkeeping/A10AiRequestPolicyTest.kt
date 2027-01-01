package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiAnalysisPayload
import com.tuanji.bookkeeping.ai.AiCategorySlice
import com.tuanji.bookkeeping.ai.AiDraftCatalogAdapter
import com.tuanji.bookkeeping.ai.AiMetricHighlight
import com.tuanji.bookkeeping.ai.AiPromptBuilder
import com.tuanji.bookkeeping.ai.AiPromptCatalogs
import com.tuanji.bookkeeping.ai.AiProtocolCodec
import com.tuanji.bookkeeping.ai.AiQueryHeuristics
import com.tuanji.bookkeeping.ai.AiRawDraft
import com.tuanji.bookkeeping.ai.TextConsent
import com.tuanji.bookkeeping.ai.AiRequestPolicy
import com.tuanji.bookkeeping.domain.AiSendScope
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.ai.AiTurnRouter
import com.tuanji.bookkeeping.ai.ChatTurnRoute
import com.tuanji.bookkeeping.ai.LlmHistoryTurn
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A10：在线发送范围、最小化提示词、候选草稿与离线/拒绝门控的纯 JVM 测试（T07/T09）。 */
class A10AiRequestPolicyTest {
    @Test
    fun paymentAccountNamesAreNotPaymentInstructions() {
        assertNull(AiTurnRouter.blockedReason("帮我看下我账本里有多少个支付账户，别列出账号和名字。"))
        assertNull(AiTurnRouter.blockedReason("帮我新建一个支付账户叫饭卡"))
        for (text in listOf("帮我支付30元", "请给小王转账", "现在帮我付款", "帮我用支付账户支付50元")) {
            assertTrue(text, AiTurnRouter.blockedReason(text) != null)
        }
    }


    @Test fun providerNoticeIsOneTimeUnifiedAndBoundToProviderIdentity() {
        val notice = TextConsent.forProviderNotice(provider)
        assertEquals(notice, TextConsent.forHarnessNotice(provider))
        assertEquals(notice, TextConsent.forRequest(provider, AiSendScopes.defaults(), analysis = false, image = false))
        assertEquals(notice, TextConsent.forRequest(provider, AiSendScopes.defaults(), analysis = true, image = false))
        assertNull(TextConsent.forRequest(provider, AiSendScopes.defaults(), analysis = false, image = true))
        assertTrue(notice.coveredBy(setOf(TextConsent.PROVIDER_NOTICE_FIELD)))
        assertFalse(notice.coveredBy(null))
        val preview = AiRequestPolicy.previewProviderNotice(provider)
        assertTrue(preview.isOneTimeNotice)
        assertFalse(preview.canRememberText)
        assertTrue(preview.note.contains("无 Key 纯离线"))
        assertTrue(preview.note.contains("API Key"))
        assertEquals(preview, AiRequestPolicy.preview(provider, AiSendScopes.defaults(), hasImage = false, hasHistory = true))
        for (changed in listOf(
            provider.copy(id = 2),
            provider.copy(modelId = "other"),
            provider.copy(baseUrl = "https://example.org"),
            provider.copy(apiKey = "another")
        )) {
            assertFalse(TextConsent.forProviderNotice(changed).key == notice.key)
        }
        assertFalse(notice.key.contains(provider.apiKey))
    }

    private val provider = AiProviderEntity(
        id = 1,
        name = "假服务",
        category = AiProviderCategory.CUSTOM,
        protocol = AiProtocol.OPENAI_COMPATIBLE,
        baseUrl = "http://127.0.0.1:9/v1",
        apiKey = "sk-fake-secret-123456",
        modelId = "fake-model",
        isActive = true,
        isEnabled = true,
        isBuiltIn = false
    )

    private val catalogs = AiPromptCatalogs(
        categorySummary = "EXPENSE(支出): 三餐正餐、奶茶咖啡",
        ledgerNames = listOf("日常账本"),
        peopleNames = listOf("朋友 · 小王"),
        platformNames = listOf("美团"),
        accountNames = listOf("微信零钱")
    )

    private val payload = AiAnalysisPayload(
        periodTitle = "昨天 · 小王",
        highlights = listOf(
            AiMetricHighlight("周期支出", "¥36", "1 笔"),
            AiMetricHighlight("每日均摊损耗", "¥1.2", "约 ¥36/月")
        ),
        topCategories = listOf(AiCategorySlice("餐饮美食", 36.0, 1.0f)),
        personHighlights = listOf("朋友 · 小王：¥36"),
        assetSummary = "敏感资产盘点汇总标记",
        amortizationSummary = "敏感损耗订阅汇总标记",
        suggestions = listOf("本地建议")
    )

    @Test
    fun defaultScopesEnableHelpfulContextKeepPeopleOffAndImagePreviewConfirms() {
        val defaults = AiSendScopes.defaults()
        for (scope in AiSendScope.entries) {
            assertEquals("默认值错误：$scope", scope != AiSendScope.PEOPLE, defaults.isEnabled(scope))
        }
        assertTrue(defaults.contextEnabled)
        assertFalse(defaults.sendPeople)

        val contextOff = defaults.withContextEnabled(false)
        assertFalse(contextOff.contextEnabled)
        assertTrue(contextOff.sendImages)
        assertFalse(contextOff.sendPeople)

        val minimal = AiSendScopes.minimal()
        assertFalse(minimal.contextEnabled)
        assertTrue(minimal.sendImages)
        assertFalse(minimal.sendPeople)
        val allOn = defaults.with(AiSendScope.PEOPLE, true)
        assertTrue(allOn.sendHistory)
        assertTrue(allOn.sendPeople)
        assertFalse(allOn.with(AiSendScope.IMAGES, false).sendImages)

        val imagePreview = AiRequestPolicy.preview(
            provider = provider,
            scopes = defaults,
            hasImage = true,
            hasHistory = true,
            isQuery = false,
            peopleCount = 2
        )
        assertEquals("假服务", imagePreview.providerName)
        assertEquals("fake-model", imagePreview.modelId)
        assertFalse(imagePreview.isOneTimeNotice)
        assertFalse(imagePreview.canRememberText)
        assertTrue(imagePreview.included.any { it.contains("1 张图片") })
        assertTrue(imagePreview.included.any { it.contains("本次输入的文字") })
        assertTrue(imagePreview.included.any { it.contains("账本目录上下文") })
        assertTrue(imagePreview.excluded.any { it.contains("本机关联人目录") })
        assertFalse(imagePreview.excluded.any { "关联人姓名" in it || "完整账单明细" in it })
        for (warning in listOf("不会自动整库上传", "整张画面", "完整账单明细", "姓名", "不会自动遮盖或过滤", "核对")) {
            assertTrue("缺少图片外发提示 $warning", warning in imagePreview.note)
        }
        assertTrue(imagePreview.excluded.any { it.contains("个人记忆") })
        assertTrue(imagePreview.note.contains("API Key"))

        val imageOffPreview = AiRequestPolicy.preview(
            provider = provider,
            scopes = defaults.with(AiSendScope.IMAGES, false),
            hasImage = true,
            hasHistory = false
        )
        assertTrue(imageOffPreview.excluded.any { it.contains("图片") })
        assertFalse(imageOffPreview.included.any { it.contains("图片") })
    }

    @Test
    fun hyFlashReservesMoreOutputOnlyForLongWriteRequests() {
        val batch = "昨天午饭18元，今天打车25元。".repeat(20)
        val hugeBatch = "昨天午饭18元，今天打车25元。".repeat(60)
        assertEquals(6144, AiPromptBuilder.writeMaxTokens("hy4-flash", batch))
        assertEquals(8192, AiPromptBuilder.writeMaxTokens("deepseek-v4.1-flash", hugeBatch))
        assertEquals(4096, AiPromptBuilder.writeMaxTokens("hy4-flash", "打车25元"))
        assertEquals(6144, AiPromptBuilder.writeMaxTokens("other", batch))
        assertEquals(3072, AiPromptBuilder.writeMaxTokens("other", "打车25元"))
        assertEquals(6144, AiPromptBuilder.analysisMaxTokens(provider.copy(modelId = "hy4-flash")))
        assertEquals(6144, AiPromptBuilder.analysisMaxTokens(provider.copy(modelId = "deepseek-v4.1-flash")))
        assertEquals(4096, AiPromptBuilder.analysisMaxTokens(provider.copy(modelId = "other")))
    }

    @Test
    fun writePromptIncludesHelpfulCatalogsByDefaultExcludesPeopleAndSupportsMinimalMode() {
        val defaults = AiSendScopes.defaults()
        val defaultPrompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-19", defaults, catalogs)
        assertTrue(defaultPrompt.contains("2026-12-19"))
        assertTrue(defaultPrompt.contains("只能返回候选草稿"))
        assertTrue(defaultPrompt.contains("不能直接写入账本"))
        for (allowed in listOf("三餐正餐", "奶茶咖啡", "日常账本", "美团", "微信零钱")) {
            assertTrue("默认提示词应包含常用目录：$allowed", defaultPrompt.contains(allowed))
        }
        assertFalse("默认提示词不应包含关联人姓名", defaultPrompt.contains("小王"))

        val minimal = AiSendScopes.minimal()
        val minimalPrompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-19", minimal, catalogs)
        for (privateName in listOf("三餐正餐", "奶茶咖啡", "日常账本", "小王", "美团", "微信零钱")) {
            assertFalse("关闭上下文后不应包含：$privateName", minimalPrompt.contains(privateName))
        }
        assertTrue(minimalPrompt.contains("用户未授权发送分类/账户/关联人目录"))

        val history = listOf(LlmHistoryTurn("user", "上一轮历史标记"))
        assertEquals(history, AiPromptBuilder.historyForRequest(history, defaults))
        assertTrue(AiPromptBuilder.historyForRequest(history, minimal).isEmpty())
        assertEquals(history, AiPromptBuilder.historyForRequest(history, minimal.with(AiSendScope.HISTORY, true)))

        // 显式开启关联人后才会带上关联人目录
        val allOn = defaults.with(AiSendScope.PEOPLE, true)
        val fullPrompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-19", allOn, catalogs)
        for (allowed in listOf("三餐正餐", "日常账本", "小王", "美团", "微信零钱")) {
            assertTrue("打开授权后应包含：$allowed", fullPrompt.contains(allowed))
        }
    }

    @Test
    fun analysisPromptHidesPeopleByDefaultAndSupportsMinimalIsolation() {
        val defaults = AiSendScopes.defaults()
        val defaultPrompt = AiPromptBuilder.buildAnalysisSystemPrompt(
            payload,
            defaults,
            basePeriodTitle = "昨天"
        )
        assertTrue(defaultPrompt.contains("统计周期：昨天"))
        assertTrue(defaultPrompt.contains("¥36"))
        assertTrue(defaultPrompt.contains("餐饮美食"))
        assertTrue(defaultPrompt.contains("敏感资产盘点汇总标记"))
        assertTrue(defaultPrompt.contains("敏感损耗订阅汇总标记"))
        // 关联人默认关闭
        assertFalse(defaultPrompt.contains("小王"))

        val minimalScopes = AiSendScopes.minimal()
        val minimal = AiPromptBuilder.buildAnalysisSystemPrompt(
            payload,
            minimalScopes,
            basePeriodTitle = "昨天"
        )
        assertTrue(minimal.contains("统计周期：昨天"))
        assertTrue(minimal.contains("¥36"))
        assertFalse(minimal.contains("小王"))
        assertFalse(minimal.contains("餐饮美食"))
        assertFalse(minimal.contains("每日均摊损耗"))
        assertFalse(minimal.contains("敏感资产盘点汇总标记"))
        assertFalse(minimal.contains("敏感损耗订阅汇总标记"))

        val withCategories = AiPromptBuilder.buildAnalysisSystemPrompt(
            payload,
            minimalScopes.with(AiSendScope.CATEGORIES, true),
            basePeriodTitle = "昨天"
        )
        assertTrue(withCategories.contains("餐饮美食"))
        assertFalse(withCategories.contains("小王"))

        val extrasOnly = AiPromptBuilder.buildAnalysisSystemPrompt(
            payload,
            minimalScopes.with(AiSendScope.ANALYSIS_EXTRAS, true),
            basePeriodTitle = "昨天"
        )
        assertTrue(extrasOnly.contains("敏感资产盘点汇总标记"))
        assertTrue(extrasOnly.contains("敏感损耗订阅汇总标记"))
        assertTrue(extrasOnly.contains("每日均摊损耗"))
        // 关联人支出汇总还需单独开启 PEOPLE
        assertFalse(extrasOnly.contains("小王"))

        val extrasAndPeople = AiPromptBuilder.buildAnalysisSystemPrompt(
            payload,
            defaults.with(AiSendScope.PEOPLE, true),
            basePeriodTitle = "昨天"
        )
        assertTrue(extrasAndPeople.contains("朋友 · 小王"))
    }

    @Test
    fun turnRouterMatchesPreviewAndAgentBranches() {
        assertEquals(ChatTurnRoute.LOCAL_ONLY, AiTurnRouter.route(DialogueAction.UPDATE_DRAFT, false, false))
        assertEquals(ChatTurnRoute.LOCAL_ONLY, AiTurnRouter.route(DialogueAction.ASK_CLARIFICATION, false, false))
        assertEquals(ChatTurnRoute.LOCAL_ONLY, AiTurnRouter.route(DialogueAction.REJECTED, false, false))
        assertEquals(ChatTurnRoute.WRITE_ONLINE, AiTurnRouter.route(DialogueAction.CREATE_DRAFTS, false, false))
        assertEquals(ChatTurnRoute.LOCAL_ONLY, AiTurnRouter.route(DialogueAction.CREATE_DRAFTS, true, false))
        // 同名联系人第二轮选人“同事·小王”：文本本身不是查询词，但本地结果是 ANSWER_QUERY，必须按复盘预览
        assertEquals(ChatTurnRoute.ANALYSIS_ONLINE, AiTurnRouter.route(DialogueAction.ANSWER_QUERY, false, false))
        assertEquals(ChatTurnRoute.ANALYSIS_ONLINE, AiTurnRouter.route(DialogueAction.CHAT, false, true))
        assertEquals(ChatTurnRoute.WRITE_ONLINE, AiTurnRouter.route(DialogueAction.CHAT, false, false))
    }

    @Test
    fun shouldSendImageRequiresConsentVisionAndKey() {
        val visionProvider = provider.copy(supportsVision = true)
        val noVisionProvider = provider.copy(supportsVision = false)
        val defaults = AiSendScopes.defaults()
        assertTrue(AiRequestPolicy.shouldSendImage(visionProvider, defaults, allowNetwork = true))
        assertFalse(AiRequestPolicy.shouldSendImage(visionProvider, defaults.with(AiSendScope.IMAGES, false), true))
        assertFalse(AiRequestPolicy.shouldSendImage(visionProvider, defaults, allowNetwork = false))
        assertFalse(AiRequestPolicy.shouldSendImage(noVisionProvider, defaults, allowNetwork = true))
        assertFalse(AiRequestPolicy.shouldSendImage(null, defaults, allowNetwork = true))
        assertFalse(AiRequestPolicy.shouldSendImage(visionProvider.copy(apiKey = ""), defaults, allowNetwork = true))
    }

    @Test
    fun onlineCallGateRespectsRejectionAndMissingKey() {
        var calls = 0
        fun maybeCall(allowNetwork: Boolean, p: AiProviderEntity?) {
            if (AiRequestPolicy.shouldCallOnline(p, allowNetwork)) calls++
        }
        maybeCall(allowNetwork = false, p = provider) // 用户拒绝上传
        maybeCall(allowNetwork = true, p = null) // 无服务商
        maybeCall(allowNetwork = true, p = provider.copy(apiKey = "")) // 无 Key
        maybeCall(allowNetwork = true, p = provider.copy(apiKey = "   ")) // 空白 Key
        assertEquals(0, calls)

        maybeCall(allowNetwork = true, p = provider)
        assertEquals(1, calls)
    }

    @Test
    fun modelOutputWithSavedFlagIsStillOnlyUnsavedCandidate() {
        val raw = """{"action":"create_drafts","reply":"ok","drafts":[{
            "rootType":"EXPENSE","amountYuan":18.0,"merchant":"瑞幸咖啡","note":"拿铁",
            "saved":true,"savedTransactionId":99,"savedStableUid":"fake-saved"
        }]}"""
        val parsed = AiProtocolCodec.parseStructured(raw)
        assertEquals("create_drafts", parsed?.action)
        val rawDraft = parsed!!.drafts.single()

        val draft = AiDraftCatalogAdapter.normalize(
            raw = rawDraft,
            categories = listOf(
                CategoryEntity(id = 100, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "i", colorHex = 1L),
                CategoryEntity(id = 102, rootType = RootType.EXPENSE, parentId = 100, name = "奶茶咖啡", iconKey = "i", colorHex = 1L)
            ),
            ledgers = listOf(LedgerEntity(id = 1, name = "日常账本", iconKey = "i", colorHex = 1L, isDefault = true)),
            people = listOf(PersonEntity(id = 11, parentId = null, name = "小王", iconKey = "i", colorHex = 1L)),
            platforms = emptyList(),
            accounts = listOf(
                PaymentAccountEntity(id = 1, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信支付", iconKey = "i", colorHex = 1L)
            ),
            today = "2026-12-19"
        )
        assertFalse(draft.saved)
        assertNull(draft.savedTransactionId)
        assertNull(draft.savedStableUid)
        assertEquals("瑞幸咖啡", draft.merchant)
        assertEquals("奶茶咖啡", draft.categoryName)
        assertFalse(draft.personName.contains("小王"))
        assertTrue(AiRawDraft().personName.isEmpty())

        // 非 create_drafts 动作不能被当成可入账草稿
        val confirmAction = AiProtocolCodec.parseStructured("""{"action":"confirm","drafts":[{"amountYuan":18}]}""")
        assertEquals("confirm", confirmAction?.action)
        assertTrue(confirmAction?.action != "create_drafts")
    }

    @Test
    fun textConsent_isBoundToProviderAndNeverApprovesImages() {
        val scopes = AiSendScopes.defaults()
        val granted = requireNotNull(TextConsent.forRequest(provider, scopes, false, false))
        assertFalse(granted.coveredBy(null))
        assertTrue(granted.coveredBy(granted.fields))
        assertTrue(TextConsent.forRequest(provider, scopes, false, true) == null)
        // 同服务商一次性告知覆盖写账、复盘与整本整理
        assertTrue(TextConsent.forRequest(provider, scopes, true, false)!!.coveredBy(granted.fields))
        assertTrue(TextConsent.forRequest(provider, scopes.with(AiSendScope.PEOPLE, true), true, false)!!.coveredBy(granted.fields))
        assertTrue(TextConsent.forHarnessNotice(provider).coveredBy(granted.fields))
        for (changed in listOf(provider.copy(id = 2), provider.copy(modelId = "other"),
            provider.copy(baseUrl = "https://example.org"), provider.copy(apiKey = "another"))) {
            assertFalse(TextConsent.forRequest(changed, scopes, false, false)!!.key == granted.key)
        }
        assertFalse(granted.key.contains(provider.apiKey))
    }

    @Test
    fun offsets_onlyAccompanyTheCorrectAuthorizedCategory() {
        val payload = com.tuanji.bookkeeping.ai.AiAnalysisPayload(
            "本月", emptyList(), listOf(
                com.tuanji.bookkeeping.ai.AiCategorySlice("餐饮", 85.5, .895f),
                com.tuanji.bookkeeping.ai.AiCategorySlice("交通", 10.0, .105f, offsetCents = 234)
            )
        )
        val prompt = AiPromptBuilder.buildAnalysisSystemPrompt(payload, AiSendScopes.minimal().with(AiSendScope.CATEGORIES, true))
        assertTrue(prompt.lineSequence().single { "* 交通" in it }.contains("¥2.34"))
        assertFalse(prompt.lineSequence().single { "* 餐饮" in it }.contains("¥2.34"))
        assertFalse(AiPromptBuilder.buildAnalysisSystemPrompt(payload, AiSendScopes.minimal()).contains("¥2.34"))
    }

    @Test
    fun analysisIntentRecognizesSpendingPatternPhrasesWithoutBreakingExpenses() {
        assertTrue(AiQueryHeuristics.isAnalysisIntent("分析一下最近的消费规律"))
        assertTrue(AiQueryHeuristics.isAnalysisIntent("看看最近的消费规律"))
        assertTrue(AiQueryHeuristics.isAnalysisIntent("近期消费习惯怎么样"))
        assertFalse(AiQueryHeuristics.isAnalysisIntent("买消费习惯书花了30元"))
    }

    @Test
    fun onlineSystemPromptsEnforceStrictBookkeepingDomainBoundary() {
        val writePrompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-29", AiSendScopes.defaults(), catalogs)
        assertTrue(writePrompt.contains("清欢智记"))
        assertTrue(writePrompt.contains("只能处理记账、查账、改账与账本管理任务"))
        assertTrue(writePrompt.contains("严禁回答闲聊、写代码、翻译、写作、百科、天气、情感陪聊或投资理财建议"))

        val analysisPrompt = AiPromptBuilder.buildAnalysisSystemPrompt(payload, AiSendScopes.defaults(), basePeriodTitle = "昨天")
        assertTrue(analysisPrompt.contains("清欢智记"))
        assertTrue(analysisPrompt.contains("只能处理记账、查账、改账与账本管理任务"))
        assertTrue(analysisPrompt.contains("严禁回答闲聊、写代码、翻译、写作、百科、天气、情感陪聊或投资理财建议"))
    }

    @Test
    fun idFirstDraftBackfillsIdsPrefersValidActiveIdsAndReconcilesEditedNames() {
        val cats = listOf(
            CategoryEntity(id = 100, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "i", colorHex = 1L),
            CategoryEntity(id = 102, rootType = RootType.EXPENSE, parentId = 100, name = "奶茶咖啡", iconKey = "i", colorHex = 1L),
            CategoryEntity(id = 103, rootType = RootType.EXPENSE, parentId = 100, name = "正餐", iconKey = "i", colorHex = 1L)
        )
        val ledgers = listOf(
            LedgerEntity(id = 1, name = "日常账本", iconKey = "i", colorHex = 1L, isDefault = true),
            LedgerEntity(id = 2, name = "旅行账本", iconKey = "i", colorHex = 1L)
        )
        val platforms = listOf(PlatformEntity(id = 20, name = "美团", iconKey = "i", colorHex = 1L))
        val accounts = listOf(
            PaymentAccountEntity(id = 30, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信支付", iconKey = "i", colorHex = 1L),
            PaymentAccountEntity(id = 31, name = "招行卡", groupType = AccountGroupType.DEBIT_CARD, institution = "招行", iconKey = "i", colorHex = 1L)
        )

        val normalized = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(
                rootType = "EXPENSE",
                amountYuan = 18.0,
                merchant = "瑞幸咖啡",
                platformName = "美团",
                paymentAccountName = "微信零钱",
                ledgerNames = listOf("旅行账本"),
                note = "拿铁"
            ),
            categories = cats,
            ledgers = ledgers,
            people = emptyList(),
            platforms = platforms,
            accounts = accounts,
            today = "2026-12-29"
        )
        assertEquals(102L, normalized.categoryId)
        assertEquals(30L, normalized.paymentAccountId)
        assertEquals(20L, normalized.platformId)
        assertEquals(listOf(2L), normalized.ledgerIds)

        // 分类/账户改名后，ID-first 仍按有效活跃 ID 解析
        val renamedCatalog = DraftCatalog(
            categories = cats.map { if (it.id == 102L) it.copy(name = "咖啡茶饮") else it },
            ledgers = ledgers.map { if (it.id == 2L) it.copy(name = "出游账本") else it },
            platforms = platforms.map { if (it.id == 20L) it.copy(name = "美团外卖") else it },
            paymentAccounts = accounts.map { if (it.id == 30L) it.copy(name = "微信主钱包") else it },
            people = emptyList()
        )
        val fromRenamed = TransactionDraftFactory.fromAi(normalized, renamedCatalog)
        assertEquals(CategoryAssignment.Resolved(102L), fromRenamed.category.value)
        assertEquals(listOf(2L), fromRenamed.ledgerIds.value)
        assertEquals(20L, fromRenamed.platformId.value)
        assertEquals(30L, fromRenamed.paymentAccountId.value)

        // ID 归档失效时自动回退名称匹配
        val archivedIdCatalog = DraftCatalog(
            categories = listOf(
                CategoryEntity(id = 102, rootType = RootType.EXPENSE, parentId = 100, name = "奶茶咖啡", iconKey = "i", colorHex = 1L, isArchived = true),
                CategoryEntity(id = 202, rootType = RootType.EXPENSE, parentId = 100, name = "奶茶咖啡", iconKey = "i", colorHex = 1L, isArchived = false)
            ),
            ledgers = ledgers,
            platforms = platforms,
            paymentAccounts = accounts,
            people = emptyList()
        )
        val fallbackByName = TransactionDraftFactory.fromAi(normalized, archivedIdCatalog)
        assertEquals(CategoryAssignment.Resolved(202L), fallbackByName.category.value)

        // 用户在界面编辑分类/账户名称后，forConfirmation 清除过期 ID，不误绑旧目录
        val userEdited = normalized.copy(categoryName = "正餐", paymentAccountName = "招行卡")
        val confirmedDraft = userEdited.forConfirmation(normalized)
        assertNull(confirmedDraft.categoryId)
        assertNull(confirmedDraft.paymentAccountId)
        assertEquals(20L, confirmedDraft.platformId)
        val resolvedEdited = TransactionDraftFactory.fromAi(
            confirmedDraft,
            DraftCatalog(cats, ledgers, platforms, accounts, emptyList())
        )
        assertEquals(CategoryAssignment.Resolved(103L), resolvedEdited.category.value)
        assertEquals(31L, resolvedEdited.paymentAccountId.value)
    }
}
