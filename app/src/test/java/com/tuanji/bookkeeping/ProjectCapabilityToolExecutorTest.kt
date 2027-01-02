package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.LocalLedgerHarnessExecutor
import com.tuanji.bookkeeping.domain.AssetToolAction
import com.tuanji.bookkeeping.domain.CatalogToolAction
import com.tuanji.bookkeeping.domain.CatalogToolKind
import com.tuanji.bookkeeping.domain.CreateCheckpointCommand
import com.tuanji.bookkeeping.domain.EventToolAction
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.ManageAssetCommand
import com.tuanji.bookkeeping.domain.ManageCatalogCommand
import com.tuanji.bookkeeping.domain.ManageEventCommand
import com.tuanji.bookkeeping.domain.ManageMemoryCommand
import com.tuanji.bookkeeping.domain.ManageRecurringCommand
import com.tuanji.bookkeeping.domain.ManageTemplateCommand
import com.tuanji.bookkeeping.domain.ReconcileCommand
import com.tuanji.bookkeeping.domain.RecurringToolAction
import com.tuanji.bookkeeping.domain.RunSelfCheckCommand
import com.tuanji.bookkeeping.domain.TemplateToolAction
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * 全项目能力工具执行器（ProjectCapabilityToolExecutor）专项回归测试：
 * - ManageAssetCommand.autoRenew 可空透传与 status 状态流转（ACTIVE/PAUSED/RETIRED/SOLD）
 * - handleAccountCatalog(CREATE) 显式属性优先消费与卡组织/银行歧义拒绝（AMBIGUOUS_ACCOUNT_TYPE）
 * - parseRecurringCycle / categoryName / CREATE_SNAPSHOT 参数静默回退收紧
 * - 全能力写动作 operationId 幂等回放（含破坏性确认重试与 TemplateToolAction.APPLY 原子一致）
 */
class ProjectCapabilityToolExecutorTest {

    private val catDining = CategoryEntity(1L, RootType.EXPENSE, null, "餐饮美食", "food", 0xFFFF8A65)
    private val catCoffee = CategoryEntity(2L, RootType.EXPENSE, 1L, "奶茶咖啡", "coffee", 0xFF8D6E63)
    private val catMilkTea = CategoryEntity(3L, RootType.EXPENSE, 1L, "奶茶甜品", "tea", 0xFFFFB74D)
    private val defaultLedger = LedgerEntity(1L, "日常账本", "book", 0xFF4F8A7B, isDefault = true)
    private val activeGrant = LedgerAuthorizationGrant("grant-cap-1", 1_767_000_000_000L)
    private val session = LedgerHarnessSession("session-cap-1", activeGrant)

    private fun createEnv(): Triple<
        LedgerHarnessExecutorTest.FakeHarnessGateway,
        LedgerHarnessExecutorTest.FakeProjectCapabilityPort,
        LocalLedgerHarnessExecutor
    > {
        var now = 1_767_000_000_000L
        var seq = 1
        val gw = LedgerHarnessExecutorTest.FakeHarnessGateway(
            categories = mutableListOf(catDining, catCoffee, catMilkTea),
            ledgers = mutableListOf(defaultLedger),
            activeGrant = activeGrant
        )
        val port = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gw)
        gw.customCapabilityPort = port
        val exec = LocalLedgerHarnessExecutor(
            gateway = gw,
            clock = { now += 1_000L; now },
            zoneId = { ZoneId.of("Asia/Shanghai") },
            idGenerator = { "cap_${seq++}" }
        )
        return Triple(gw, port, exec)
    }

    @Test
    fun manageAssetAutoRenewIsNullableAndStatusTransitionsWork() = runBlocking {
        val (_, port, exec) = createEnv()

        // 1. AiLedgerHarnessBridge 解码 MANAGE_ASSET：省略 autoRenew 透传 null，不默认 true；透传 status
        val decodedUpdate = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "MANAGE_ASSET",
            operationId = "op-decode-1",
            args = Json.parseToJsonElement(
                """{"action":"UPDATE_ITEM","name":"iCloud","note":"改备注","status":"PAUSED"}"""
            ).jsonObject
        ) as ManageAssetCommand
        assertNull(decodedUpdate.autoRenew)
        assertEquals("PAUSED", decodedUpdate.status)

        val decodedCreate = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "MANAGE_ASSET",
            operationId = "op-decode-2",
            args = Json.parseToJsonElement(
                """{"action":"CREATE_ITEM","itemType":"SUBSCRIPTION","name":"iCloud","amountCents":600,"autoRenew":false}"""
            ).jsonObject
        ) as ManageAssetCommand
        assertEquals(false, decodedCreate.autoRenew)

        // 2. 创建关闭自动续费的订阅，再仅更新备注（autoRenew = null）绝不能静默翻开 autoRenew
        val created = exec.execute(session, decodedCreate.copy(operationId = "op-item-create-1"))
        assertEquals(LedgerToolStatus.SUCCEEDED, created.status)
        assertFalse(port.items.single().autoRenew)
        assertEquals(AmortizationStatus.ACTIVE, port.items.single().status)

        val updatedNoteOnly = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-item-update-note",
                action = AssetToolAction.UPDATE_ITEM,
                name = "iCloud",
                note = "升级空间"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, updatedNoteOnly.status)
        assertFalse("未传 autoRenew 时严禁静默改回 true", port.items.single().autoRenew)
        assertEquals("升级空间", port.items.single().note)

        // 3. status 支持 PAUSED -> IDLE、RETIRED -> RETIRED(记录 endDateMillis)、ACTIVE -> ACTIVE(清空 endDateMillis)
        val paused = exec.execute(
            session,
            ManageAssetCommand("op-item-pause", AssetToolAction.UPDATE_ITEM, name = "iCloud", status = "PAUSED")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, paused.status)
        assertEquals(AmortizationStatus.IDLE, port.items.single().status)

        val retired = exec.execute(
            session,
            ManageAssetCommand("op-item-retire", AssetToolAction.UPDATE_ITEM, name = "iCloud", status = "RETIRED")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, retired.status)
        assertEquals(AmortizationStatus.RETIRED, port.items.single().status)
        assertNotNull(port.items.single().endDateMillis)

        val resumed = exec.execute(
            session,
            ManageAssetCommand("op-item-resume", AssetToolAction.UPDATE_ITEM, name = "iCloud", status = "ACTIVE")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, resumed.status)
        assertEquals(AmortizationStatus.ACTIVE, port.items.single().status)
        assertNull(port.items.single().endDateMillis)

        // 非法状态明确拒绝
        val badStatus = exec.execute(
            session,
            ManageAssetCommand("op-item-bad-status", AssetToolAction.UPDATE_ITEM, name = "iCloud", status = "UNKNOWN_ST")
        )
        assertEquals(LedgerToolStatus.REJECTED, badStatus.status)
        assertEquals("INVALID_ARGUMENT", badStatus.errorCode)

        // 4. 创建订阅未传 autoRenew 默认 true；耐用物始终 false
        val defaultSub = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-sub-default",
                action = AssetToolAction.CREATE_ITEM,
                itemType = "SUBSCRIPTION",
                name = "Apple Music",
                amountCents = 1_100L
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, defaultSub.status)
        assertTrue(port.items.single { it.name == "Apple Music" }.autoRenew)

        val durable = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-durable-1",
                action = AssetToolAction.CREATE_ITEM,
                itemType = "DURABLE_ASSET",
                name = "降噪耳机",
                amountCents = 120_000L,
                autoRenew = true
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, durable.status)
        val durableItem = port.items.single { it.name == "降噪耳机" }
        assertEquals(AmortizationItemType.DURABLE_ASSET, durableItem.itemType)
        assertFalse(durableItem.autoRenew)

        // 5. itemType 空白默认 SUBSCRIPTION；未知非空值明确拒绝 INVALID_ARGUMENT
        val blankType = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-item-blank-type",
                action = AssetToolAction.CREATE_ITEM,
                itemType = "  ",
                name = "音乐会员",
                amountCents = 1_500L
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, blankType.status)
        assertEquals(AmortizationItemType.SUBSCRIPTION, port.items.single { it.name == "音乐会员" }.itemType)

        val badType = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-item-bad-type",
                action = AssetToolAction.CREATE_ITEM,
                itemType = "CRYPTO_TOKEN",
                name = "未知项",
                amountCents = 1_500L
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, badType.status)
        assertEquals("INVALID_ARGUMENT", badType.errorCode)
    }

    @Test
    fun accountCreateRequiresExplicitAccountGroupWithoutNameInference() = runBlocking {
        val (_, port, exec) = createEnv()
        val initialCount = port.accounts.size

        // 1. 未显式提供 accountGroup 时，任何账户名（无论银行/卡组织/余额宝/花呗/现金）都禁止按名称推断
        for ((idx, name) in listOf("招行万事达", "招商银行万事达信用卡", "Visa卡", "工行储蓄卡", "余额宝", "蚂蚁花呗", "家庭现金").withIndex()) {
            val res = exec.execute(
                session,
                ManageCatalogCommand(
                    operationId = "op-amb-acc-$idx",
                    action = CatalogToolAction.CREATE,
                    kind = CatalogToolKind.ACCOUNT,
                    name = name
                )
            )
            assertEquals("未传 accountGroup 时严禁按名称推断: $name", LedgerToolStatus.REJECTED, res.status)
            assertEquals("AMBIGUOUS_ACCOUNT_TYPE", res.errorCode)
        }
        // 仅传 liability 但未传 accountGroup 同样要求明确 accountGroup
        val liabilityOnly = exec.execute(
            session,
            ManageCatalogCommand(
                operationId = "op-acc-liab-only",
                action = CatalogToolAction.CREATE,
                kind = CatalogToolKind.ACCOUNT,
                name = "中行Visa",
                liability = true
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, liabilityOnly.status)
        assertEquals("AMBIGUOUS_ACCOUNT_TYPE", liabilityOnly.errorCode)

        // 未知 accountGroup 返回 INVALID_ARGUMENT
        val unknownGroup = exec.execute(
            session,
            ManageCatalogCommand(
                operationId = "op-acc-bad-group",
                action = CatalogToolAction.CREATE,
                kind = CatalogToolKind.ACCOUNT,
                name = "测试卡",
                accountGroup = "UNKNOWN_GROUP"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, unknownGroup.status)
        assertEquals("INVALID_ARGUMENT", unknownGroup.errorCode)
        assertEquals(initialCount, port.accounts.size)

        // 2. 显式提供 accountGroup / institution / lastFour / liability -> 严格消费并创建
        val explicitDebit = exec.execute(
            session,
            ManageCatalogCommand(
                operationId = "op-acc-master-debit",
                action = CatalogToolAction.CREATE,
                kind = CatalogToolKind.ACCOUNT,
                name = "招商银行万事达卡",
                accountGroup = "DEBIT_CARD",
                institution = "招商银行",
                lastFour = "8848",
                liability = false
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, explicitDebit.status)
        val createdDebit = port.accounts.single { it.name == "招商银行万事达卡" }
        assertEquals(AccountGroupType.DEBIT_CARD, createdDebit.groupType)
        assertEquals("招商银行", createdDebit.institution)
        assertEquals("8848", createdDebit.lastFour)
        assertFalse(createdDebit.isLiability)

        // 3. 显式提供 accountGroup = CREDIT 未传 liability -> 使用 group.defaultLiability (true)
        val explicitCredit = exec.execute(
            session,
            ManageCatalogCommand(
                operationId = "op-acc-visa-credit",
                action = CatalogToolAction.CREATE,
                kind = CatalogToolKind.ACCOUNT,
                name = "中行Visa",
                accountGroup = "CREDIT",
                institution = "中国银行",
                lastFour = "4321"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, explicitCredit.status)
        val createdCredit = port.accounts.single { it.name == "中行Visa" }
        assertEquals(AccountGroupType.CREDIT, createdCredit.groupType)
        assertTrue(createdCredit.isLiability)
        assertEquals("4321", createdCredit.lastFour)

        // 4. 显式提供 accountGroup = CASH -> 创建现金账户
        val cash = exec.execute(
            session,
            ManageCatalogCommand(
                operationId = "op-acc-cash",
                action = CatalogToolAction.CREATE,
                kind = CatalogToolKind.ACCOUNT,
                name = "家庭现金",
                accountGroup = "CASH"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, cash.status)
        val createdCash = port.accounts.single { it.name == "家庭现金" }
        assertEquals(AccountGroupType.CASH, createdCash.groupType)
        assertFalse(createdCash.isLiability)
    }

    @Test
    fun recurringTemplateAndSnapshotRejectUnknownOrAmbiguousArguments() = runBlocking {
        val (_, port, exec) = createEnv()

        // 1. parseRecurringCycle：未知非空 frequency 拒绝，空白默认 MONTHLY，非正 intervalDays 拒绝
        val badFreq = exec.execute(
            session,
            ManageRecurringCommand(
                operationId = "op-rec-bad-freq",
                action = RecurringToolAction.CREATE,
                name = "宽带费",
                amountCents = 6_600L,
                frequency = "BIWEEKLY"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, badFreq.status)
        assertEquals("INVALID_ARGUMENT", badFreq.errorCode)

        val badInterval = exec.execute(
            session,
            ManageRecurringCommand(
                operationId = "op-rec-bad-int",
                action = RecurringToolAction.CREATE,
                name = "宽带费",
                amountCents = 6_600L,
                frequency = "",
                intervalDays = 0
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, badInterval.status)
        assertEquals("INVALID_ARGUMENT", badInterval.errorCode)

        val blankFreq = exec.execute(
            session,
            ManageRecurringCommand(
                operationId = "op-rec-blank-freq",
                action = RecurringToolAction.CREATE,
                name = "宽带费",
                amountCents = 6_600L,
                frequency = "   "
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, blankFreq.status)
        assertEquals(RecurringCycle.MONTHLY, port.recurringBills.single().cycle)

        // 2. RecurringToolAction.CREATE 显式 categoryName 未匹配或歧义拒绝，不再静默落待分类
        val recMissingCat = exec.execute(
            session,
            ManageRecurringCommand(
                operationId = "op-rec-miss-cat",
                action = RecurringToolAction.CREATE,
                name = "物业费",
                amountCents = 20_000L,
                categoryName = "不存在分类"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, recMissingCat.status)
        assertEquals("NOT_FOUND", recMissingCat.errorCode)

        val recAmbigCat = exec.execute(
            session,
            ManageRecurringCommand(
                operationId = "op-rec-amb-cat",
                action = RecurringToolAction.CREATE,
                name = "每日奶茶",
                amountCents = 2_000L,
                categoryName = "奶茶"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, recAmbigCat.status)
        assertEquals("AMBIGUOUS_TARGET", recAmbigCat.errorCode)

        // 3. TemplateToolAction.CREATE 显式 categoryName 未匹配或歧义拒绝
        val tplMissingCat = exec.execute(
            session,
            ManageTemplateCommand(
                operationId = "op-tpl-miss-cat",
                action = TemplateToolAction.CREATE,
                name = "早餐",
                amountCents = 800L,
                categoryName = "不存在分类"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, tplMissingCat.status)
        assertEquals("NOT_FOUND", tplMissingCat.errorCode)

        val tplAmbigCat = exec.execute(
            session,
            ManageTemplateCommand(
                operationId = "op-tpl-amb-cat",
                action = TemplateToolAction.CREATE,
                name = "下午茶",
                amountCents = 1_800L,
                categoryName = "奶茶"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, tplAmbigCat.status)
        assertEquals("AMBIGUOUS_TARGET", tplAmbigCat.errorCode)

        // TemplateToolAction.CREATE 显式 accountName 未匹配或歧义拒绝，不再静默写 null
        val tplMissingAccount = exec.execute(
            session,
            ManageTemplateCommand(
                operationId = "op-tpl-miss-acct",
                action = TemplateToolAction.CREATE,
                name = "通勤地铁",
                amountCents = 500L,
                categoryName = "餐饮美食",
                accountName = "不存在账户"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, tplMissingAccount.status)
        assertEquals("NOT_FOUND", tplMissingAccount.errorCode)
        assertTrue(port.templates.isEmpty())

        // EventToolAction.CREATE 显式 categoryName 未匹配或歧义拒绝，不再静默回退首个支出分类
        val evMissingCat = exec.execute(
            session,
            ManageEventCommand(
                operationId = "op-ev-miss-cat",
                action = EventToolAction.CREATE,
                title = "露营AA",
                amountCents = 30_000L,
                participants = listOf("我", "张三"),
                categoryName = "不存在分类"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, evMissingCat.status)
        assertEquals("NOT_FOUND", evMissingCat.errorCode)

        val evAmbigCat = exec.execute(
            session,
            ManageEventCommand(
                operationId = "op-ev-amb-cat",
                action = EventToolAction.CREATE,
                title = "喝奶茶AA",
                amountCents = 6_000L,
                participants = listOf("我", "张三"),
                categoryName = "奶茶"
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, evAmbigCat.status)
        assertEquals("AMBIGUOUS_TARGET", evAmbigCat.errorCode)
        assertTrue(port.events.isEmpty())

        // EventToolAction.CREATE categoryName 留空仍走默认支出分类
        val evBlankCat = exec.execute(
            session,
            ManageEventCommand(
                operationId = "op-ev-blank-cat",
                action = EventToolAction.CREATE,
                title = "默认分类聚餐",
                amountCents = 20_000L,
                participants = listOf("我", "张三"),
                categoryName = ""
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, evBlankCat.status)
        assertEquals(1, port.events.size)

        // 4. AssetToolAction.CREATE_SNAPSHOT 未匹配账户或重复指向同一账户均拒绝，严禁写入 accountId = 0
        val unknownSnap = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-snap-unknown",
                action = AssetToolAction.CREATE_SNAPSHOT,
                snapshotEntries = mapOf("微信零钱" to 10_000L, "幽灵账户" to 5_000L)
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, unknownSnap.status)
        assertEquals("NOT_FOUND", unknownSnap.errorCode)
        assertTrue(port.snapshots.isEmpty())

        val dupSnap = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-snap-dup",
                action = AssetToolAction.CREATE_SNAPSHOT,
                snapshotEntries = mapOf("微信" to 10_000L, "微信零钱" to 20_000L)
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, dupSnap.status)
        assertEquals("INVALID_ARGUMENT", dupSnap.errorCode)
        assertTrue(port.snapshots.isEmpty())
    }

    @Test
    fun capabilityWritesEnforceOperationIdIdempotencyWhileReadOnlyOpsDoNotPersist() = runBlocking {
        val (gw, port, exec) = createEnv()

        // 1. 只读操作不落盘 harness_operations
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(session, ManageCatalogCommand("op-ro-cat", CatalogToolAction.LIST, CatalogToolKind.CATEGORY)).status
        )
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(session, ManageAssetCommand("op-ro-item", AssetToolAction.LIST_ITEMS)).status
        )
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(session, RunSelfCheckCommand("op-ro-sc")).status
        )
        gw.seedTransaction("rec-1", 1_000L, catDining.id, "咖啡", 1_767_000_000_000L)
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(session, ReconcileCommand("op-ro-reconcile", listOf("rec-1"))).status
        )
        assertTrue("只读能力动作不应落盘 harness_operations", gw.operations.isEmpty())

        // 2. 非破坏性写动作：同 operationId 重放，不重复执行副作用
        val createItemCmd = ManageAssetCommand(
            operationId = "op-idem-item-add",
            action = AssetToolAction.CREATE_ITEM,
            name = "Switch",
            itemType = "DURABLE_ASSET",
            amountCents = 200_000L
        )
        val item1 = exec.execute(session, createItemCmd)
        val item2 = exec.execute(session, createItemCmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, item1.status)
        assertFalse(item1.idempotentReplay)
        assertEquals(LedgerToolStatus.SUCCEEDED, item2.status)
        assertTrue(item2.idempotentReplay)
        assertEquals(1, port.items.size)

        val useCmd = ManageAssetCommand("op-idem-use", AssetToolAction.INCREMENT_USE, name = "Switch")
        val use1 = exec.execute(session, useCmd)
        val use2 = exec.execute(session, useCmd)
        assertFalse(use1.idempotentReplay)
        assertTrue(use2.idempotentReplay)
        assertEquals(1, port.items.single().usageCount)

        val cpCmd = CreateCheckpointCommand("op-idem-cp", "备份前")
        val cp1 = exec.execute(session, cpCmd)
        val cp2 = exec.execute(session, cpCmd)
        assertFalse(cp1.idempotentReplay)
        assertTrue(cp2.idempotentReplay)
        assertEquals(cp1.checkpointId, cp2.checkpointId)
        assertEquals(1, port.checkpoints.size)

        val memCmd = ManageMemoryCommand("op-idem-mem", "以后瑞幸都归到奶茶咖啡")
        val mem1 = exec.execute(session, memCmd)
        val mem2 = exec.execute(session, memCmd)
        assertFalse(mem1.idempotentReplay)
        assertTrue(mem2.idempotentReplay)
        assertEquals(1, port.memoryRules.size)

        val evCmd = ManageEventCommand(
            operationId = "op-idem-ev",
            action = EventToolAction.CREATE,
            title = "团建聚餐",
            amountCents = 20_000L,
            participants = listOf("我", "张三"),
            categoryName = "餐饮美食"
        )
        val ev1 = exec.execute(session, evCmd)
        val ev2 = exec.execute(session, evCmd)
        assertFalse(ev1.idempotentReplay)
        assertTrue(ev2.idempotentReplay)
        assertEquals(1, port.events.size)

        // 3. 破坏性确认操作：先查幂等再消费确认；同 operationId 重试直接回放成功，不误报 INVALID_CONFIRMATION 或 NOT_FOUND
        val delChallenge = exec.execute(
            session,
            ManageAssetCommand("op-idem-del-challenge", AssetToolAction.DELETE_ITEM, name = "Switch")
        )
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, delChallenge.status)
        val delConfirmCmd = ManageAssetCommand(
            operationId = "op-idem-del-confirm",
            action = AssetToolAction.DELETE_ITEM,
            name = "Switch",
            confirmationId = delChallenge.confirmation!!.confirmationId
        )
        val del1 = exec.execute(session, delConfirmCmd)
        val del2 = exec.execute(session, delConfirmCmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, del1.status)
        assertFalse(del1.idempotentReplay)
        assertEquals(LedgerToolStatus.SUCCEEDED, del2.status)
        assertTrue(del2.idempotentReplay)
        assertTrue(port.items.isEmpty())

        // 4. TemplateToolAction.APPLY：记账与 markTemplateUsed 原子一致；重试回放不重复记账也不重复 +1
        val tplCreate = exec.execute(
            session,
            ManageTemplateCommand(
                operationId = "op-idem-tpl-create",
                action = TemplateToolAction.CREATE,
                name = "通勤午饭",
                amountCents = 2_800L,
                categoryName = "餐饮美食",
                merchant = "食堂"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, tplCreate.status)
        val txCountBeforeApply = gw.transactions.size
        val applyCmd = ManageTemplateCommand("op-idem-tpl-apply", TemplateToolAction.APPLY, name = "通勤午饭")
        val apply1 = exec.execute(session, applyCmd)
        val apply2 = exec.execute(session, applyCmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, apply1.status)
        assertFalse(apply1.idempotentReplay)
        assertTrue(apply1.message!!.contains("通勤午饭"))
        assertEquals(LedgerToolStatus.SUCCEEDED, apply2.status)
        assertTrue(apply2.idempotentReplay)
        assertEquals(apply1.undoToken, apply2.undoToken)
        assertEquals(apply1.message, apply2.message)
        assertEquals(txCountBeforeApply + 1, gw.transactions.size)
        assertEquals(1, port.templates.single().useCount)
    }

    @Test
    fun createCheckpointRunsDiskIoOutsideDbTransactionAndReplaysIdempotently() = runBlocking {
        val (gw, basePort, exec) = createEnv()
        var observedTxDepthDuringCheckpoint = -1
        var checkpointCalls = 0
        gw.customCapabilityPort = object : com.tuanji.bookkeeping.data.repository.ProjectCapabilityPort by basePort {
            override suspend fun createSafetyCheckpoint(label: String): com.tuanji.bookkeeping.data.security.SafetySnapshotInfo {
                checkpointCalls++
                observedTxDepthDuringCheckpoint = gw.activeTransactionDepth
                return basePort.createSafetyCheckpoint(label)
            }
        }

        val cmd = CreateCheckpointCommand("op-cp-outside-tx", "事务外快照")
        val first = exec.execute(session, cmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, first.status)
        assertFalse(first.idempotentReplay)
        assertEquals("磁盘 I/O 不得持有数据库写事务锁", 0, observedTxDepthDuringCheckpoint)
        assertEquals(1, checkpointCalls)

        val replay = exec.execute(session, cmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, replay.status)
        assertTrue(replay.idempotentReplay)
        assertEquals(first.checkpointId, replay.checkpointId)
        assertEquals("幂等回放不得重复写磁盘快照", 1, checkpointCalls)
    }
}
