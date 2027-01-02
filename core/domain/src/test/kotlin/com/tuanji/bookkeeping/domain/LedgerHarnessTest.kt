package com.tuanji.bookkeeping.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerHarnessTest {

    private fun sampleGrant() = LedgerAuthorizationGrant(
        grantId = "grant-local-1",
        grantedAtMillis = 1_767_000_000_000L
    )

    private fun sampleRowInput(
        stableId: String = "tx-1",
        categoryId: Long = 10L,
        amountCents: Long = 3500L,
        ledgerIds: List<Long> = listOf(1L, 2L),
        linkedOffsetDigests: List<String> = emptyList()
    ) = LedgerRowDigestInput(
        stableId = stableId,
        rootKind = LedgerRootKind.EXPENSE,
        amountCents = amountCents,
        categoryId = categoryId,
        occurredAtMillis = 1_766_800_000_000L,
        merchant = "滴滴出行",
        note = "加班打车",
        ledgerIds = ledgerIds,
        paymentAccountId = 3L,
        transferAccountId = null,
        platformId = 4L,
        personId = null,
        deletedAtMillis = null,
        eventId = null,
        offsetTargetStableId = null,
        offsetKind = null,
        linkedOffsetDigests = linkedOffsetDigests
    )

    @Test
    fun sessionRequiresExplicitAuthorizationGrant() {
        val grant = sampleGrant()
        val session = LedgerHarnessSession(sessionId = "s-1", authorization = grant)

        assertEquals("grant-local-1", session.authorization.grantId)
        assertEquals(1_767_000_000_000L, session.authorization.grantedAtMillis)
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankGrantIdIsRejected() {
        LedgerAuthorizationGrant(grantId = "  ", grantedAtMillis = 1L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonPositiveGrantTimestampIsRejected() {
        LedgerAuthorizationGrant(grantId = "grant-1", grantedAtMillis = 0L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankSessionIdIsRejected() {
        LedgerHarnessSession(sessionId = " ", authorization = sampleGrant())
    }

    @Test
    fun queryAndGetAreReadOnlyWhileRollbackAndPurgeAreDestructive() {
        val query = QueryLedgerCommand("op-q", LedgerQueryFilter(merchantKeyword = "打车"))
        val get = GetTransactionCommand("op-g", "tx-1")
        val rollback = RollbackCheckpointCommand("op-rb", "cp-1")
        val purge = PurgeTrashCommand("op-p", purgeAll = true)

        assertTrue(query.isReadOnly())
        assertTrue(get.isReadOnly())
        assertFalse(rollback.isReadOnly())
        assertTrue(rollback.requiresDestructiveConfirmation())
        assertTrue(purge.requiresDestructiveConfirmation())
    }

    @Test
    fun ordinaryMutationsAndUndoRemainReversible() {
        val patch = TransactionPatch(categoryId = FieldUpdate.Set(20L))
        val target = RowTarget("tx-1", "digest-1")
        val commands = listOf<LedgerToolCommand>(
            CreateTransactionCommand(
                operationId = "op-1",
                draftId = "draft-1",
                payload = TransactionCreatePayload(
                    rootKind = LedgerRootKind.EXPENSE,
                    amountCents = 2800L,
                    occurredAtMillis = 1_766_900_000_000L,
                    merchant = "午饭"
                )
            ),
            UpdateTransactionCommand("op-2", target, patch),
            BulkEditCommand("op-3", BulkTarget.ExactRows(listOf(target)), patch),
            BulkEditCommand(
                "op-4",
                BulkTarget.Snapshot(QuerySnapshotRef("snap-1", expectedCount = 120, setDigest = "set-abc")),
                patch
            ),
            DeleteToTrashCommand("op-5", listOf(target)),
            RestoreTransactionCommand("op-6", listOf("tx-1")),
            UndoOperationCommand("op-7", "undo-1", UndoConflictPolicy.ABORT_ON_CONFLICT),
            UndoOperationCommand("op-8", "undo-1", UndoConflictPolicy.SKIP_CONFLICTS),
            ImportCsvCommand("op-9", "账单.csv", "sha256"),
            ReconcileCommand("op-10", listOf("tx-1")),
            ManageMemoryCommand("op-11", "记住瑞幸归饮品"),
            CreateCheckpointCommand("op-12", "批量整理前")
        )

        assertTrue(commands.all { it.risk == LedgerOperationRisk.REVERSIBLE })
        assertTrue(commands.none { it.requiresDestructiveConfirmation() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyPatchIsRejected() {
        TransactionPatch()
    }

    @Test(expected = IllegalArgumentException::class)
    fun clearingRequiredCategoryInPatchIsRejected() {
        TransactionPatch(categoryId = FieldUpdate.Clear)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonPositiveAmountInPatchIsRejected() {
        TransactionPatch(amountCents = FieldUpdate.Set(0L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateStableIdsInBulkExactRowsAreRejected() {
        BulkTarget.ExactRows(
            listOf(
                RowTarget("tx-1", "d1"),
                RowTarget("tx-1", "d2")
            )
        )
    }

    @Test
    fun rowAndSetDigestsAreDeterministicAndOrderIndependentForCollections() {
        val d1 = LedgerDigests.rowDigest(sampleRowInput(ledgerIds = listOf(2L, 1L, 2L)))
        val d2 = LedgerDigests.rowDigest(sampleRowInput(ledgerIds = listOf(1L, 2L)))
        val changedCategory = LedgerDigests.rowDigest(sampleRowInput(categoryId = 20L))
        val changedAmount = LedgerDigests.rowDigest(sampleRowInput(amountCents = 4200L))
        val withOffset = LedgerDigests.rowDigest(sampleRowInput(linkedOffsetDigests = listOf("off-1")))

        assertEquals(64, d1.length)
        assertEquals(d1, d2)
        assertNotEquals(d1, changedCategory)
        assertNotEquals(d1, changedAmount)
        assertNotEquals(d1, withOffset)

        val setA = LedgerDigests.setDigest(listOf(RowTarget("tx-2", "b"), RowTarget("tx-1", "a")))
        val setB = LedgerDigests.setDigest(listOf(RowTarget("tx-1", "a"), RowTarget("tx-2", "b")))
        assertEquals(setA, setB)
    }

    @Test
    fun queryPayloadSupportsAggregateCandidatesAndSnapshotSummary() {
        val row = LedgerQueryRow(
            stableId = "tx-1",
            rowDigest = LedgerDigests.rowDigest(sampleRowInput()),
            rootKind = LedgerRootKind.EXPENSE,
            amountCents = 3500L,
            occurredAtMillis = 1_766_800_000_000L,
            timePrecision = LedgerTimePrecision.MINUTE,
            categoryId = 10L,
            categoryName = "待分类",
            merchant = "滴滴出行",
            note = "加班打车"
        )
        val aggregate = LedgerQueryPayload.Aggregate(
            scopeLabel = "上周支出",
            matchedOriginalCount = 3,
            matchedOffsetCount = 0,
            netAmountCents = 10500L,
            buckets = listOf(LedgerAggregateBucket("cat-10", "待分类", 3, 10500L))
        )
        val candidates = LedgerQueryPayload.Candidates(
            scopeLabel = "上周打车",
            totalMatchedCount = 4,
            rows = listOf(row),
            ambiguousReason = "查到 4 笔，与用户所说的 3 笔不符"
        )
        val snapshot = LedgerQueryPayload.SnapshotSummary(
            scopeLabel = "去年星巴克",
            snapshot = QuerySnapshotRef("snap-sbux", expectedCount = 120, setDigest = "set-120"),
            netAmountCents = 420000L,
            sampleRows = listOf(row)
        )

        assertEquals(3, aggregate.matchedOriginalCount)
        assertEquals(4, candidates.totalMatchedCount)
        assertEquals(120, snapshot.snapshot.expectedCount)
    }

    @Test
    fun resultInvariantsEnforceConfirmationConflictAndReplayRules() {
        val confirmationResult = LedgerToolResult(
            operationId = "op-purge",
            tool = LedgerToolName.PURGE_TRASH,
            status = LedgerToolStatus.REQUIRES_CONFIRMATION,
            confirmation = ConfirmationChallenge(
                confirmationId = "cfm-1",
                title = "清空回收站",
                summary = "将永久删除 3 笔流水及关联附件",
                affectedCount = 3,
                irreversible = true
            )
        )
        val partialUndoHint = LedgerToolResult(
            operationId = "op-undo",
            tool = LedgerToolName.UNDO_OPERATION,
            status = LedgerToolStatus.REJECTED,
            conflicts = listOf(
                LedgerConflict(
                    entityType = "transaction",
                    entityId = "tx-2",
                    expectedDigest = "after-2",
                    actualDigest = "manual-edit-2",
                    reason = "该笔已被用户手动修改"
                )
            ),
            canPartiallyUndo = true,
            errorCode = "UNDO_CONFLICT",
            message = "第 2 笔已被修改，可选择仅撤销未改动的其余 2 笔"
        )
        val replayResult = LedgerToolResult(
            operationId = "op-bulk-1",
            tool = LedgerToolName.BULK_EDIT,
            status = LedgerToolStatus.SUCCEEDED,
            idempotentReplay = true,
            changes = listOf(LedgerChange("transaction", "tx-1", "before-1", "after-1")),
            undoToken = "undo-1"
        )

        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, confirmationResult.status)
        assertTrue(partialUndoHint.canPartiallyUndo)
        assertTrue(replayResult.idempotentReplay)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectedResultCannotCarryAppliedChanges() {
        LedgerToolResult(
            operationId = "op-bad",
            tool = LedgerToolName.BULK_EDIT,
            status = LedgerToolStatus.REJECTED,
            changes = listOf(LedgerChange("transaction", "tx-1", "a", "b"))
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun confirmationRequiredResultMustProvideChallenge() {
        LedgerToolResult(
            operationId = "op-bad-confirm",
            tool = LedgerToolName.ROLLBACK_CHECKPOINT,
            status = LedgerToolStatus.REQUIRES_CONFIRMATION
        )
    }

    @Test
    fun projectCapabilityCommandsEnforceReadOnlyReversibleAndDestructiveRisks() {
        val readOnlyCommands = listOf<LedgerToolCommand>(
            ManageCatalogCommand("op-c-list", CatalogToolAction.LIST, CatalogToolKind.CATEGORY),
            ManageAssetCommand("op-a-list-s", AssetToolAction.LIST_SNAPSHOTS),
            ManageAssetCommand("op-a-list-i", AssetToolAction.LIST_ITEMS),
            ManageRecurringCommand("op-r-list", RecurringToolAction.LIST),
            ManageTemplateCommand("op-t-list", TemplateToolAction.LIST),
            ManageEventCommand("op-e-list", EventToolAction.LIST),
            RunSelfCheckCommand("op-sc")
        )
        assertTrue(readOnlyCommands.all { it.isReadOnly() })
        assertTrue(readOnlyCommands.none { it.requiresDestructiveConfirmation() })

        val reversibleCommands = listOf<LedgerToolCommand>(
            ManageCatalogCommand("op-c-add", CatalogToolAction.CREATE, CatalogToolKind.LEDGER, name = "旅游账本"),
            ManageCatalogCommand("op-c-ren", CatalogToolAction.RENAME, CatalogToolKind.CATEGORY, name = "餐饮", newName = "美食"),
            ManageCatalogCommand("op-c-arc", CatalogToolAction.ARCHIVE, CatalogToolKind.PLATFORM, name = "旧平台"),
            ManageCatalogCommand("op-c-upd", CatalogToolAction.UPDATE, CatalogToolKind.ACCOUNT, name = "招行储蓄卡", newName = "招行储蓄卡 8848", lastFour = "8848"),
            ManageAssetCommand("op-a-snap", AssetToolAction.CREATE_SNAPSHOT, snapshotEntries = mapOf("微信零钱" to 50000L)),
            ManageAssetCommand("op-a-add", AssetToolAction.CREATE_ITEM, name = "ChatGPT Plus", amountCents = 14500L),
            ManageAssetCommand("op-a-upd", AssetToolAction.UPDATE_ITEM, name = "ChatGPT Plus", amountCents = 15000L),
            ManageAssetCommand("op-a-use", AssetToolAction.INCREMENT_USE, name = "MacBook Pro"),
            ManageRecurringCommand("op-r-add", RecurringToolAction.CREATE, name = "房租", amountCents = 300000L),
            ManageRecurringCommand("op-r-cfm", RecurringToolAction.CONFIRM_DUE, name = "房租"),
            ManageRecurringCommand("op-r-skip", RecurringToolAction.SKIP_DUE, name = "房租"),
            ManageTemplateCommand("op-t-add", TemplateToolAction.CREATE, name = "午饭", amountCents = 3000L),
            ManageTemplateCommand("op-t-apply", TemplateToolAction.APPLY, name = "午饭"),
            ManageEventCommand("op-e-add", EventToolAction.CREATE, title = "聚餐", amountCents = 30000L, participants = listOf("我", "张三")),
            ManageEventCommand("op-e-settle", EventToolAction.SETTLE, title = "聚餐", counterpartName = "张三"),
            ManageEventCommand("op-e-del-settled", EventToolAction.DELETE, title = "聚餐", waiveUnsettled = false)
        )
        assertTrue(reversibleCommands.all { it.risk == LedgerOperationRisk.REVERSIBLE })
        assertTrue(reversibleCommands.none { it.requiresDestructiveConfirmation() })

        val destructiveCommands = listOf<LedgerToolCommand>(
            ManageAssetCommand("op-a-del", AssetToolAction.DELETE_ITEM, name = "ChatGPT Plus"),
            ManageRecurringCommand("op-r-cancel", RecurringToolAction.CANCEL, name = "房租"),
            ManageTemplateCommand("op-t-del", TemplateToolAction.DELETE, name = "午饭"),
            ManageEventCommand("op-e-del-waive", EventToolAction.DELETE, title = "聚餐", waiveUnsettled = true)
            ,ManageCatalogCommand("op-c-merge", CatalogToolAction.MERGE, CatalogToolKind.ACCOUNT, accountIds = listOf(1L, 2L), targetAccountId = 1L)
        )
        assertTrue(destructiveCommands.all { it.requiresDestructiveConfirmation() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankOperationIdInProjectCapabilityCommandIsRejected() {
        RunSelfCheckCommand("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankConfirmationIdInDestructiveCapabilityCommandIsRejected() {
        ManageTemplateCommand("op-t-del", TemplateToolAction.DELETE, name = "午饭", confirmationId = " ")
    }

    @Test
    fun toolResultSupportsOptionalDataSummary() {
        val result = LedgerToolResult(
            operationId = "op-sc-1",
            tool = LedgerToolName.RUN_SELF_CHECK,
            status = LedgerToolStatus.SUCCEEDED,
            message = "账本自检通过",
            dataSummary = "检查总数：42；异常数：0"
        )
        assertEquals("检查总数：42；异常数：0", result.dataSummary)
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownOffsetKindInCreatePayloadIsRejected() {
        TransactionCreatePayload(
            rootKind = LedgerRootKind.EXPENSE,
            amountCents = 1000L,
            occurredAtMillis = 1_766_900_000_000L,
            offsetTargetStableId = "orig-1",
            offsetKind = "CASHBACK"
        )
    }

    @Test
    fun manageAssetCommandLeavesAutoRenewAndStatusNullableByDefault() {
        val cmd = ManageAssetCommand(
            operationId = "op-a-upd-null",
            action = AssetToolAction.UPDATE_ITEM,
            name = "iCloud",
            status = "PAUSED"
        )
        assertEquals(null, cmd.autoRenew)
        assertEquals("PAUSED", cmd.status)
    }
}
