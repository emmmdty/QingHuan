package com.tuanji.bookkeeping.engine.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** A08 本地个人记忆纯算法测试：覆盖 T05、T06 与规则/词典/隐私边界。 */
class A08PersonalMemoryTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun at(date: String, hour: Int = 12): Long =
        LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun weakNamesPersonHintsAndConflictsCannotSupplyAMerchant() {
        val now = at("2026-12-05")
        for ((name, note) in mapOf("饭" to "晚饭 28", "楼下" to "楼下买水 5", "超市" to "超市买水果 15")) {
            val query = PreferenceQuery(1, "EXPENSE", localNote = note)
            val record = EvidenceRecord("only", MemoryField.CATEGORY, 1, "EXPENSE", name, targetValue = 11,
                confirmedAtMillis = now, localDate = LocalDate.of(2026, 12, 5))
            val oneDay = (1..4).map { record.copy(transactionStableId = "tx$it") }
            val person = PreferenceRule(ledgerId = 1, direction = "EXPENSE", merchantKey = name,
                field = MemoryField.PERSON, targetValue = 17)
            val rule = person.copy(field = MemoryField.CATEGORY)
            for (rec in listOf(
                MemoryEngine.recommend(query, now, zone, listOf(record)),
                MemoryEngine.recommend(query, now, zone, oneDay),
                MemoryEngine.recommend(query, now, zone, rules = listOf(person)),
                MemoryEngine.recommend(query, now, zone, rules = listOf(rule, rule.copy(targetValue = 18))),
                MemoryEngine.recommend(query, now, zone, listOf(record), listOf(rule.copy(merchantKey = null)))
            )) {
                assertNull(note, rec.matchedMerchant)
                assertNull(note, rec.canonicalMerchant)
            }
        }
    }

    @Test fun blankMerchantUsesOnlyUniqueLocalNamesWithinScope() {
        val now = at("2026-12-05")
        val query = PreferenceQuery(1, "EXPENSE", localNote = "老王家 28")
        val rule = PreferenceRule(ledgerId = 1, direction = "EXPENSE", merchantKey = "老王家",
            field = MemoryField.PLATFORM, targetValue = 42)
        val alias = AliasEntry(ledgerId = 1, alias = "老王家", aliasKey = "老王家",
            targetMerchant = "老王面馆", targetMerchantKey = "老王面馆")
        val rules = listOf(rule, rule.copy(merchantKey = "老王"), rule.copy(merchantKey = "老李家"))
        fun match(q: PreferenceQuery, settings: MemorySettings = MemorySettings()) =
            MemoryEngine.recommend(q, now, zone, rules = rules, settings = settings)
        assertEquals("老王家", match(query).matchedMerchant)
        assertEquals(42L, match(query).fields[MemoryField.PLATFORM]?.value)
        assertNull(match(query.copy(localNote = "老王家 老李家 28")).matchedMerchant)
        assertNull(match(query.copy(ledgerId = 2)).matchedMerchant)
        assertNull(match(query.copy(direction = "INCOME")).matchedMerchant)
        assertNull(match(query.copy(merchant = "已有商户")).matchedMerchant)
        assertNull(match(query, MemorySettings(preferencesEnabled = false)).matchedMerchant)
        assertEquals("老王面馆", MemoryEngine.recommend(query, now, zone, aliases = listOf(alias)).canonicalMerchant)
        val conflict = alias.copy(targetMerchant = "老王酒店", targetMerchantKey = "老王酒店")
        assertNull(MemoryEngine.recommend(query, now, zone, aliases = listOf(alias, conflict)).matchedMerchant)
        val records = (1..4).map {
            EvidenceRecord("t$it", MemoryField.PLATFORM, 1, "EXPENSE", "老王家",
                targetValue = 42, confirmedAtMillis = now, localDate = LocalDate.of(2026, 12, it))
        }
        val recent = MemoryEngine.recommend(query, now, zone, records)
        assertTrue(recent.fields.getValue(MemoryField.PLATFORM).prefill)
        assertEquals("老王家", recent.matchedMerchant)
        assertNull(MemoryEngine.recommend(query, now, zone, records,
            settings = MemorySettings(platformLearningEnabled = false)).matchedMerchant)
        assertNull(MemoryEngine.recommend(query, at("2027-04-10"), zone, records).matchedMerchant)
    }

    @Test fun specificNoteRuleOrAliasAppliesEvenWithBroadMerchantAndRevertsWhenDisabled() {
        val now = at("2026-12-25")
        val note = "闲鱼购买 Apple 土区礼品卡花费 67.5"
        val query = PreferenceQuery(1, "EXPENSE", merchant = "闲鱼", localNote = note)
        // 无用户规则时不得猜测
        assertTrue(MemoryEngine.recommend(query, now, zone).fields.isEmpty())

        val rule = PreferenceRule(
            id = 1L, ledgerId = 1L, direction = "EXPENSE",
            merchantKey = MemoryEngine.normalizeKey("Apple 土区礼品卡"),
            field = MemoryField.CATEGORY, targetValue = 88L, enabled = true
        )
        val matched = MemoryEngine.recommend(query, now, zone, rules = listOf(rule))
        assertEquals(88L, matched.fields[MemoryField.CATEGORY]?.value)
        assertEquals("EXPLICIT_RULE", matched.fields[MemoryField.CATEGORY]?.source)
        assertTrue(matched.fields[MemoryField.CATEGORY]?.prefill == true)

        // 停用规则或关闭总开关后立即回退不猜测
        assertTrue(MemoryEngine.recommend(query, now, zone, rules = listOf(rule.copy(enabled = false))).fields.isEmpty())
        assertTrue(MemoryEngine.recommend(query, now, zone, rules = listOf(rule),
            settings = MemorySettings(preferencesEnabled = false)).fields.isEmpty())

        // 个人词典别名 + 规则同样生效
        val alias = AliasEntry(
            id = 2L, ledgerId = 1L, alias = "Apple 土区礼品卡",
            aliasKey = MemoryEngine.normalizeKey("Apple 土区礼品卡")!!,
            targetMerchant = "ChatGPT", targetMerchantKey = "chatgpt", enabled = true
        )
        val chatRule = rule.copy(id = 3L, merchantKey = "chatgpt")
        val viaAlias = MemoryEngine.recommend(query, now, zone, rules = listOf(chatRule), aliases = listOf(alias))
        assertEquals("ChatGPT", viaAlias.canonicalMerchant)
        assertEquals(88L, viaAlias.fields[MemoryField.CATEGORY]?.value)
        assertTrue(MemoryEngine.recommend(query, now, zone, rules = listOf(chatRule),
            aliases = listOf(alias.copy(enabled = false))).fields.isEmpty())
    }

    private fun facts(
        stableId: String,
        ledgerIds: List<Long> = listOf(1L),
        merchant: String? = "面馆",
        direction: String? = "EXPENSE",
        categoryId: Long? = 10L,
        platformId: Long? = null,
        paymentAccountId: Long? = null,
        personId: Long? = null,
        explicitScope: Long? = null,
        scene: String? = null
    ) = MemoryFacts(
        transactionStableId = stableId,
        direction = direction,
        ledgerIds = ledgerIds,
        merchant = merchant,
        categoryId = categoryId,
        platformId = platformId,
        paymentAccountId = paymentAccountId,
        personId = personId,
        scene = scene,
        explicitLearningScopeLedgerId = explicitScope
    )

    private fun save(
        state: List<EvidenceRecord>,
        previous: MemoryFacts?,
        current: MemoryFacts,
        nowMillis: Long,
        settings: MemorySettings = MemorySettings(),
        options: LearningOptions = LearningOptions()
    ): List<EvidenceRecord> {
        val mutation = MemoryEngine.planTransactionMutation(previous, current, options, settings, nowMillis, zone)
        return MemoryEngine.applyMutation(state, mutation, nowMillis, zone, settings)
    }

    private fun group(
        field: MemoryField = MemoryField.CATEGORY,
        ledgerId: Long? = 1L,
        merchantKey: String? = "面馆",
        direction: String? = "EXPENSE",
        scene: String? = null
    ) = GroupKey(ledgerId, direction, merchantKey, scene, field)

    private fun alias(
        ledgerId: Long?,
        alias: String,
        target: String,
        locked: Boolean = false,
        enabled: Boolean = true,
        id: Long = 0
    ) = AliasEntry(
        id = id,
        ledgerId = ledgerId,
        alias = alias,
        aliasKey = MemoryEngine.normalizeKey(alias)!!,
        targetMerchant = target,
        targetMerchantKey = MemoryEngine.normalizeKey(target)!!,
        locked = locked,
        enabled = enabled
    )

    // ===== T05：学习门槛、窗口与纠错 =====

    @Test
    fun crossDayFourActiveChoices_prefillsOnlyAfterFourthWithThreeDates() {
        var state = emptyList<EvidenceRecord>()
        state = save(state, null, facts("t1"), at("2026-12-01"))
        val s1 = MemoryEngine.summarize(group(), state, at("2026-12-01"), zone)
        assertEquals(PreferenceStatus.WEAK_CANDIDATE, s1.status)
        assertNull(s1.prefillValue)

        state = save(state, null, facts("t2"), at("2026-12-02"))
        state = save(state, null, facts("t3"), at("2026-12-03"))
        val s3 = MemoryEngine.summarize(group(), state, at("2026-12-03"), zone)
        assertEquals(3, s3.candidates.single().count)
        assertEquals(PreferenceStatus.CANDIDATE, s3.status)
        assertNull(s3.prefillValue)

        state = save(state, null, facts("t4"), at("2026-12-04"))
        val s4 = MemoryEngine.summarize(group(), state, at("2026-12-04"), zone)
        assertEquals(4, s4.candidates.single().count)
        assertEquals(4, s4.candidates.single().distinctLocalDates)
        assertEquals(PreferenceStatus.PREFILL, s4.status)
        assertEquals(10L, s4.prefillValue)
    }

    @Test
    fun fourChoicesSameDay_neverMeetDistinctDateThreshold() {
        var state = emptyList<EvidenceRecord>()
        for (i in 1..6) {
            state = save(state, null, facts("t$i"), at("2026-12-19", hour = 8 + i))
        }
        val summary = MemoryEngine.summarize(group(), state, at("2026-12-19", 20), zone)
        assertEquals(5, summary.recentEvidence.size) // 每组最多保留最近 5 条
        assertEquals(5, summary.candidates.single().count)
        assertEquals(1, summary.candidates.single().distinctLocalDates)
        assertEquals(PreferenceStatus.CANDIDATE, summary.status)
        assertNull(summary.prefillValue)
    }

    @Test
    fun duplicateSubmissionAndUnchangedReconfirm_doNotAddVotes() {
        var state = emptyList<EvidenceRecord>()
        state = save(state, null, facts("same"), at("2026-12-01"))
        val before = state
        // 同一稳定 ID 重复提交
        state = save(state, null, facts("same"), at("2026-12-02"))
        assertEquals(before.size, state.size)
        assertEquals(
            at("2026-12-01"),
            state.single { it.field == MemoryField.CATEGORY }.confirmedAtMillis
        )

        // 修改备注/再次保存但可学习字段未变：不更新贡献时间
        val mutation = MemoryEngine.planTransactionMutation(
            previous = facts("same"),
            current = facts("same"),
            options = LearningOptions(),
            settings = MemorySettings(),
            confirmedAtMillis = at("2026-12-03"),
            zone = zone
        )
        assertTrue(mutation.incoming.isEmpty())
        assertNull(MemoryEngine.summarize(group(), before, at("2026-12-03"), zone).prefillValue)
    }

    @Test
    fun latestReverseCorrectionImmediatelyDowngrades_andRepeatedBRecovers() {
        var state = emptyList<EvidenceRecord>()
        listOf("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04").forEachIndexed { index, date ->
            state = save(state, null, facts("a${index + 1}", categoryId = 10L), at(date))
        }
        assertEquals(10L, MemoryEngine.summarize(group(), state, at("2026-12-04"), zone).prefillValue)

        // 最近一次改为 B：A 仍有 4 次但最近一次不支持，立即降为候选。
        state = save(state, null, facts("b1", categoryId = 20L), at("2026-12-05"))
        val afterB = MemoryEngine.summarize(group(), state, at("2026-12-05"), zone)
        assertNull(afterB.prefillValue)
        assertEquals(PreferenceStatus.CANDIDATE, afterB.status)
        val top = afterB.candidates.first()
        assertEquals(10L, top.value)
        assertFalse(top.supportsLatest)
        assertTrue(afterB.candidates.any { it.value == 20L && it.supportsLatest })

        // 随后连续选 B 四次（跨 3 天），最近 5 条滚动后 B 成为唯一获胜值。
        listOf("2026-12-06", "2026-12-07", "2026-12-08").forEachIndexed { index, date ->
            state = save(state, null, facts("b${index + 2}", categoryId = 20L), at(date))
        }
        // 现在日期 12-08，窗口内最后 5 条为 A(12-02?) 被窗口淘汰到只剩 1 条 A + 4 条 B
        val afterB4 = MemoryEngine.summarize(group(), state, at("2026-12-08"), zone)
        assertEquals(20L, afterB4.prefillValue)
        assertEquals(PreferenceStatus.PREFILL, afterB4.status)
    }

    @Test
    fun ninetyDayBoundaryIsInclusive_andOlderEvidenceExpires() {
        // 证据落在 2026-09-19，查询日 2026-12-18：相差 90 天，包含；2026-12-19 相差 91 天，过期。
        var state = emptyList<EvidenceRecord>()
        state = save(state, null, facts("t1"), at("2026-09-19"))
        val at90 = MemoryEngine.summarize(group(), state, at("2026-12-18"), zone)
        assertEquals(1, at90.candidates.single().count)
        assertEquals(PreferenceStatus.WEAK_CANDIDATE, at90.status)
        val at91 = MemoryEngine.summarize(group(), state, at("2026-12-19"), zone)
        assertEquals(PreferenceStatus.NO_EVIDENCE, at91.status)
        assertTrue(MemoryEngine.compactEvidence(state, at("2026-12-19"), zone).isEmpty())
    }

    @Test
    fun archivedOrInvalidTarget_isIgnoredBeforeThresholdCheck() {
        var state = emptyList<EvidenceRecord>()
        listOf("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04").forEachIndexed { index, date ->
            state = save(state, null, facts("t${index + 1}", categoryId = 10L), at(date))
        }
        val archived = MemoryEngine.summarize(
            groupKey = group(),
            evidence = state,
            nowMillis = at("2026-12-04"),
            zone = zone,
            isValid = { _, value -> value != 10L }
        )
        assertEquals(PreferenceStatus.NO_EVIDENCE, archived.status)
        assertNull(archived.prefillValue)
        val rec = MemoryEngine.recommend(
            query = PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "面馆"),
            nowMillis = at("2026-12-04"),
            zone = zone,
            evidence = state,
            isValid = { _, value -> value != 10L }
        )
        assertNull(rec.fields[MemoryField.CATEGORY])
    }

    @Test
    fun capacityLimit_evictsOldestGroupAndKeepsNewestTwoHundred() {
        val base = at("2026-12-01")
        val records = (1..201).map { i ->
            EvidenceRecord(
                transactionStableId = "tx$i",
                field = MemoryField.CATEGORY,
                ledgerId = 1L,
                direction = "EXPENSE",
                merchantKey = "商户$i",
                targetValue = i.toLong(),
                confirmedAtMillis = base + i * 1_000L,
                localDate = LocalDate.parse("2026-12-01"),
                origin = EvidenceOrigin.USER_ACTIVE
            )
        }
        val compacted = MemoryEngine.compactEvidence(records, at("2026-12-10"), zone)
        assertEquals(200, compacted.map { it.merchantKey }.distinct().size)
        assertTrue(compacted.none { it.merchantKey == "商户1" })
        assertTrue(compacted.any { it.merchantKey == "商户201" })
    }

    @Test
    fun evidenceIsTiedToLedgerMerchantDirectionAndScene() {
        var state = emptyList<EvidenceRecord>()
        state = save(state, null, facts("t1", ledgerIds = listOf(1L)), at("2026-12-01"))
        state = save(state, null, facts("t2", ledgerIds = listOf(2L)), at("2026-12-02"))
        state = save(state, null, facts("t3", merchant = "奶茶店"), at("2026-12-03"))
        state = save(state, null, facts("t4", direction = "INCOME"), at("2026-12-04"))
        state = save(state, null, facts("t5", scene = "代付"), at("2026-12-05"))

        assertEquals(
            1,
            state.count {
                it.field == MemoryField.CATEGORY && it.ledgerId == 1L &&
                    it.merchantKey == "面馆" && it.direction == "EXPENSE" && it.scene == null
            }
        )
        assertEquals(1, state.count { it.field == MemoryField.CATEGORY && it.ledgerId == 2L && it.merchantKey == "面馆" })
        // 不同账本/商户/方向/场景各算一组，不会把 5 条并成一组凑到 4 次。
        assertEquals(PreferenceStatus.WEAK_CANDIDATE, MemoryEngine.summarize(group(), state, at("2026-12-05"), zone).status)
        val ledger2 = MemoryEngine.summarize(group(ledgerId = 2L), state, at("2026-12-05"), zone)
        assertEquals(PreferenceStatus.WEAK_CANDIDATE, ledger2.status)
    }

    // ===== T06：纠错撤回、跨账本、暂停、单次不记住、清除与恢复 =====

    @Test
    fun editCategory_replacesOldContributionOnlyOnce() {
        var state = emptyList<EvidenceRecord>()
        state = save(state, null, facts("t1", categoryId = 10L), at("2026-12-01"))
        state = save(
            state,
            previous = facts("t1", categoryId = 10L),
            current = facts("t1", categoryId = 20L),
            nowMillis = at("2026-12-02")
        )
        val categories = state.filter { it.field == MemoryField.CATEGORY }
        assertEquals(1, categories.size)
        val record = categories.single()
        assertEquals(20L, record.targetValue)
        assertEquals(EvidenceOrigin.USER_CORRECTION, record.origin)
        assertEquals(at("2026-12-02"), record.confirmedAtMillis)
        // 再次保存未变化的分类不追加贡献
        val state2 = save(
            state,
            previous = facts("t1", categoryId = 20L),
            current = facts("t1", categoryId = 20L),
            nowMillis = at("2026-12-03")
        )
        assertEquals(state.size, state2.size)
        assertEquals(at("2026-12-02"), state2.single { it.field == MemoryField.CATEGORY }.confirmedAtMillis)
    }

    @Test
    fun singleUserCorrection_prefillsNextMatchingTransaction_withoutLoweringNormalHistoryThreshold() {
        var state = emptyList<EvidenceRecord>()
        val original = facts("t1", categoryId = 10L).copy(scene = "支付宝直转", generated = true)
        state = save(state, null, original, at("2026-12-01"))
        state = save(
            state,
            previous = original,
            current = original.copy(categoryId = 20L),
            nowMillis = at("2026-12-02")
        )

        val summary = MemoryEngine.summarize(group().copy(scene = original.scene), state, at("2026-12-02"), zone)
        assertEquals(PreferenceStatus.PREFILL, summary.status)
        assertEquals(20L, summary.prefillValue)
        assertTrue(summary.reason.contains("纠正"))
    }

    @Test
    fun catalogDirectTransferUsesOnlyUnambiguousWalletCorrections() {
        val now = at("2026-12-04")
        val row = facts("a", scene = "支付宝直转").copy(generated = true)
        val wechat = row.copy(transactionStableId = "w", scene = "微信直转")
        val alipayOnly = save(emptyList(), row, row.copy(categoryId = 20), now)
        val both = save(alipayOnly, wechat, wechat.copy(categoryId = 30), now)
        fun category(records: List<EvidenceRecord>, scene: String = "微信/支付宝直转") =
            MemoryEngine.recommend(PreferenceQuery(1, "EXPENSE", "面馆", scene), now, zone, evidence = records)
                .fields[MemoryField.CATEGORY]?.value
        assertEquals(20L, category(alipayOnly))
        assertEquals(30L, category(both.filter { it.scene == "微信直转" }))
        assertNull(category(both))
        assertEquals(20L, category(both, "支付宝直转"))
        assertEquals(30L, category(both, "微信直转"))
    }

    @Test
    fun captureCorrectionIsScopedAndLastExplicitChangeWins() {
        val now = at("2026-12-04")
        val row = facts("c1", scene = "支付宝直转", platformId = 4).copy(generated = true)
        val first = save(emptyList(), row, row.copy(categoryId = 20), now - 100)
        assertEquals(MemoryField.CATEGORY, first.single().field)
        val next = row.copy(transactionStableId = "c2")
        val state = save(first, next, next.copy(categoryId = 30), now)
        val query = PreferenceQuery(1, "EXPENSE", "面馆", row.scene)
        fun result(q: PreferenceQuery) = MemoryEngine.recommend(q, now, zone, evidence = state).fields[MemoryField.CATEGORY]?.value
        assertEquals(30L, result(query))
        assertNull(result(query.copy(ledgerId = 2)))
        assertNull(result(query.copy(scene = "微信直转")))
        assertNull(result(query.copy(direction = "INCOME")))
        assertNull(result(query.copy(merchant = "另一家")))
        assertTrue(save(first, row, row.copy(merchant = "新店"), now).isEmpty())
        assertTrue(save(emptyList(), row, row.copy(paymentAccountId = 5), now).isEmpty())
        assertTrue(save(emptyList(), row, row.copy(categoryId = 12), now, MemorySettings(learningPaused = true)).isEmpty())
    }

    @Test
    fun sparseUnidentifiablePartiesCannotUseSingleCorrection() {
        val now = at("2026-12-04")
        for (name in listOf(null, "支付宝", "王*", "10086")) {
            val row = facts("c", merchant = name, scene = "支付宝直转")
            val state = save(emptyList(), row, row.copy(categoryId = 11), now)
            assertNull(MemoryEngine.summarize(state.single().groupKey(), state, now, zone).prefillValue)
        }
    }

    @Test
    fun changeMerchant_movesContributionToNewGroupAndWithdrawsOldGroup() {
        var state = emptyList<EvidenceRecord>()
        val original = facts("t1", merchant = "老面馆", categoryId = 10L, platformId = 5L)
        state = save(state, null, original, at("2026-12-01"))
        assertEquals(3, state.size) // 分类 + 平台 + 账本
        val edited = facts("t1", merchant = "新面馆", categoryId = 10L, platformId = 5L)
        state = save(state, previous = original, current = edited, nowMillis = at("2026-12-02"))
        assertEquals(3, state.size)
        assertTrue(state.all { it.merchantKey == MemoryEngine.normalizeKey("新面馆") })
        assertTrue(state.all { it.origin == EvidenceOrigin.USER_CORRECTION })
        val oldGroup = MemoryEngine.summarize(group(merchantKey = "老面馆"), state, at("2026-12-02"), zone)
        val newGroup = MemoryEngine.summarize(group(merchantKey = "新面馆"), state, at("2026-12-02"), zone)
        assertEquals(PreferenceStatus.NO_EVIDENCE, oldGroup.status)
        assertEquals(1, newGroup.candidates.single().count)
        assertEquals(PreferenceStatus.WEAK_CANDIDATE, newGroup.status)
        assertNull(newGroup.prefillValue)
        assertEquals(1, state.count { it.field == MemoryField.CATEGORY })
        assertEquals(1, state.count { it.field == MemoryField.PLATFORM })
    }

    @Test
    fun changeLedger_movesContributionAndDoesNotLeakAcrossLedgers() {
        var state = emptyList<EvidenceRecord>()
        val original = facts("t1", ledgerIds = listOf(1L), categoryId = 10L)
        state = save(state, null, original, at("2026-12-01"))
        val moved = facts("t1", ledgerIds = listOf(2L), categoryId = 10L)
        state = save(state, previous = original, current = moved, nowMillis = at("2026-12-02"))
        assertTrue(state.isNotEmpty())
        assertTrue(state.all { it.ledgerId == 2L })
        assertEquals(PreferenceStatus.NO_EVIDENCE, MemoryEngine.summarize(group(ledgerId = 1L), state, at("2026-12-02"), zone).status)
        assertEquals(PreferenceStatus.WEAK_CANDIDATE, MemoryEngine.summarize(group(ledgerId = 2L), state, at("2026-12-02"), zone).status)
    }

    @Test
    fun multiLedgerTransaction_onlyVotesOnceWithExplicitScope() {
        val multi = facts("t1", ledgerIds = listOf(1L, 2L), categoryId = 10L)
        val unresolved = save(emptyList(), null, multi, at("2026-12-01"))
        assertTrue(unresolved.isEmpty())

        val scoped = facts("t1", ledgerIds = listOf(1L, 2L), categoryId = 10L, explicitScope = 2L)
        val state = save(emptyList(), null, scoped, at("2026-12-01"))
        assertEquals(2, state.size) // 分类 + 账本，且只记一次
        assertTrue(state.all { it.ledgerId == 2L })
        assertEquals(1, state.count { it.transactionStableId == "t1" && it.field == MemoryField.CATEGORY })
    }

    @Test
    fun deleteAndUndoRemoveContribution_restoreDoesNotReVote() {
        var state = save(emptyList(), null, facts("t1"), at("2026-12-01"))
        assertTrue(state.any { it.field == MemoryField.CATEGORY })
        val removed = MemoryEngine.applyMutation(
            existing = state,
            mutation = MemoryMutation("t1", removeAllForTransaction = true),
            nowMillis = at("2026-12-02"),
            zone = zone
        )
        assertTrue(removed.isEmpty())
        // 恢复账单不调用学习写入；导入来源也不会投票重建（“恢复时不重复投票”）。
        val restoredNoVote = save(
            removed,
            null,
            facts("t1"),
            at("2026-12-03"),
            options = LearningOptions(origin = EvidenceOrigin.IMPORT_HISTORY)
        )
        assertTrue(restoredNoVote.isEmpty())
    }

    @Test
    fun pauseStopsNewAndReplace_butDeleteStillRemoves() {
        val paused = MemorySettings(learningPaused = true)
        var state = save(emptyList(), null, facts("t1", categoryId = 10L), at("2026-12-01"))
        state = save(state, null, facts("t2", categoryId = 20L), at("2026-12-02"), settings = paused)
        assertTrue(state.isNotEmpty())
        assertTrue(state.all { it.transactionStableId == "t1" })

        // 暂停期间纠正分类：不新增也不替换，原证据保持。
        state = save(
            state,
            previous = facts("t1", categoryId = 10L),
            current = facts("t1", categoryId = 30L),
            nowMillis = at("2026-12-03"),
            settings = paused
        )
        assertEquals(10L, state.single { it.field == MemoryField.CATEGORY }.targetValue)

        // 删除/撤销仍生效
        state = MemoryEngine.applyMutation(
            existing = state,
            mutation = MemoryMutation("t1", removeAllForTransaction = true),
            nowMillis = at("2026-12-04"),
            zone = zone,
            settings = paused
        )
        assertTrue(state.isEmpty())
    }

    @Test
    fun singleTimeNotRemember_savesNothingAndWithdrawsOldContribution() {
        val options = LearningOptions(remember = false)
        val fresh = save(emptyList(), null, facts("t1"), at("2026-12-01"), options = options)
        assertTrue(fresh.isEmpty())

        val existing = save(emptyList(), null, facts("t2", categoryId = 10L), at("2026-12-01"))
        val afterEdit = save(
            existing,
            previous = facts("t2", categoryId = 10L),
            current = facts("t2", categoryId = 20L),
            nowMillis = at("2026-12-02"),
            options = options
        )
        assertTrue(afterEdit.isEmpty())
    }

    @Test
    fun nonActiveOriginsNeverVote() {
        val nonVoting = listOf(
            EvidenceOrigin.UNCHANGED_RECOMMENDATION,
            EvidenceOrigin.BATCH_CONFIRM,
            EvidenceOrigin.IMPORT_HISTORY,
            EvidenceOrigin.MODEL_BACKFILL
        )
        nonVoting.forEach { origin ->
            val state = save(
                emptyList(),
                null,
                facts("t1"),
                at("2026-12-01"),
                options = LearningOptions(origin = origin)
            )
            assertTrue("来源 $origin 不应投票", state.isEmpty())
        }
    }

    @Test
    fun clearRemovesEvidenceRulesAliases_andDisabledQueryReturnsNothing() {
        var state = save(emptyList(), null, facts("t1"), at("2026-12-01"))
        val rules = listOf(PreferenceRule(id = 1, field = MemoryField.CATEGORY, targetValue = 99))
        val aliases = listOf(alias(1L, "老王家", "面馆"))
        val query = PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "老王家")
        val before = MemoryEngine.recommend(query, at("2026-12-01"), zone, state, rules, aliases)
        assertEquals(99L, before.fields[MemoryField.CATEGORY]?.value)

        // 清除后状态为空；关闭使用后不查询偏好与词典。
        state = emptyList()
        val disabled = MemoryEngine.recommend(
            query, at("2026-12-01"), zone, state, rules, aliases,
            settings = MemorySettings(preferencesEnabled = false)
        )
        assertTrue(disabled.fields.isEmpty())
        assertEquals(AliasStatus.NONE, disabled.aliasStatus)
    }

    // ===== 个人词典、显式规则与字段开关 =====

    @Test
    fun accountAndPersonLearningOffByDefault_personOnlyRecommended() {
        val full = facts("t1", categoryId = 10L, platformId = 5L, paymentAccountId = 7L, personId = 8L)
        val defaultState = save(emptyList(), null, full, at("2026-12-01"))
        assertEquals(setOf(MemoryField.CATEGORY, MemoryField.PLATFORM, MemoryField.LEDGER), defaultState.map { it.field }.toSet())
        assertFalse(defaultState.any { it.field == MemoryField.PAYMENT_ACCOUNT || it.field == MemoryField.PERSON })

        val enabled = MemorySettings(accountLearningEnabled = true, personLearningEnabled = true)
        val state = save(emptyList(), null, full, at("2026-12-01"), settings = enabled)
        assertTrue(state.any { it.field == MemoryField.PAYMENT_ACCOUNT })
        assertTrue(state.any { it.field == MemoryField.PERSON })

        val rec = MemoryEngine.recommend(
            query = PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "面馆"),
            nowMillis = at("2026-12-01"),
            zone = zone,
            evidence = state,
            settings = enabled
        )
        assertNotNull(rec.fields[MemoryField.PAYMENT_ACCOUNT]?.candidates?.single())
        assertNull(rec.fields[MemoryField.PERSON]?.value)
        val person = rec.fields[MemoryField.PERSON]
        assertNotNull(person)
        assertFalse(person!!.prefill)
        assertEquals(listOf(8L), person.candidates)
    }

    @Test
    fun explicitRuleBeatsPreference_andOneTimeExceptionDoesNotRewriteRule() {
        var state = emptyList<EvidenceRecord>()
        listOf("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04").forEachIndexed { index, date ->
            state = save(state, null, facts("t${index + 1}", categoryId = 10L), at(date))
        }
        val rule = PreferenceRule(
            id = 1,
            ledgerId = 1L,
            merchantKey = MemoryEngine.normalizeKey("面馆"),
            field = MemoryField.CATEGORY,
            targetValue = 99L
        )
        val query = PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "面馆")
        val ruled = MemoryEngine.recommend(query, at("2026-12-04"), zone, state, listOf(rule))
        val cat = ruled.fields.getValue(MemoryField.CATEGORY)
        assertEquals(99L, cat.value)
        assertTrue(cat.prefill)
        assertEquals("EXPLICIT_RULE", cat.source)

        // 一次例外选择 10，只增加一条普通证据，不改写固定规则。
        state = save(state, null, facts("exception", categoryId = 10L), at("2026-12-05"))
        val stillRuled = MemoryEngine.recommend(query, at("2026-12-05"), zone, state, listOf(rule))
        assertEquals(99L, stillRuled.fields.getValue(MemoryField.CATEGORY).value)

        // 停用规则后回退到自动偏好。
        val disabledRule = rule.copy(enabled = false)
        val fallback = MemoryEngine.recommend(query, at("2026-12-05"), zone, state, listOf(disabledRule))
        assertEquals(10L, fallback.fields.getValue(MemoryField.CATEGORY).value)
        assertEquals("RECENT_PREFERENCE", fallback.fields.getValue(MemoryField.CATEGORY).source)
    }

    @Test
    fun conflictingExplicitRulesAreReportedNotPrefilled() {
        val rules = listOf(
            PreferenceRule(id = 1, field = MemoryField.CATEGORY, targetValue = 10L),
            PreferenceRule(id = 2, field = MemoryField.CATEGORY, targetValue = 20L)
        )
        val rec = MemoryEngine.recommend(
            PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "面馆"),
            at("2026-12-01"), zone, rules = rules
        )
        val cat = rec.fields.getValue(MemoryField.CATEGORY)
        assertNull(cat.value)
        assertTrue(cat.conflict)
        assertEquals(listOf(10L, 20L), cat.candidates)
    }

    @Test
    fun aliasIsScopedByLedgerAndAmbiguousSameScopeRequiresChoice() {
        val aliases = listOf(
            alias(1L, "老王家", "老王面馆", id = 1),
            alias(2L, "老王家", "老王烧烤", id = 2),
            alias(null, "老王", "老王面馆", id = 3)
        )
        val ledger1 = MemoryEngine.resolveAlias("老 王 家", 1L, aliases)
        assertEquals(AliasResolution.Resolved("老王面馆", false), ledger1)
        assertEquals(AliasResolution.Resolved("老王烧烤", false), MemoryEngine.resolveAlias("老王家", 2L, aliases))
        assertEquals(AliasResolution.None, MemoryEngine.resolveAlias("老王家", 3L, aliases))
        assertEquals(AliasResolution.Resolved("老王面馆", false), MemoryEngine.resolveAlias("老王", 3L, aliases))

        // 同账本两个不同目标：歧义，不猜测也不返回字段建议。
        val ambiguous = aliases + alias(1L, "老王家", "另一家面馆", id = 4)
        val resolution = MemoryEngine.resolveAlias("老王家", 1L, ambiguous)
        assertTrue(resolution is AliasResolution.Ambiguous)
        val rec = MemoryEngine.recommend(
            PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "老王家"),
            at("2026-12-01"), zone, aliases = ambiguous
        )
        assertEquals(AliasStatus.AMBIGUOUS, rec.aliasStatus)
        assertTrue(rec.fields.isEmpty())
    }

    @Test
    fun aliasResolvesCanonicalMerchantBeforePreferenceLookup() {
        var state = emptyList<EvidenceRecord>()
        listOf("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04").forEachIndexed { index, date ->
            state = save(state, null, facts("t${index + 1}", merchant = "老王面馆", categoryId = 10L), at(date))
        }
        val aliases = listOf(alias(1L, "老王家", "老王面馆"))
        val rec = MemoryEngine.recommend(
            PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "老王家"),
            at("2026-12-04"), zone, evidence = state, aliases = aliases
        )
        assertEquals(AliasStatus.RESOLVED, rec.aliasStatus)
        assertEquals("老王面馆", rec.canonicalMerchant)
        assertEquals(10L, rec.fields.getValue(MemoryField.CATEGORY).value)
        assertTrue(rec.fields.getValue(MemoryField.CATEGORY).prefill)
        // 只返回分类/平台/账本等允许字段，不包含金额或方向。
        assertTrue(rec.fields.keys.all { it in MemoryField.entries })
    }

    @Test
    fun explicitAccountRuleCanPrefillEvenWhenAccountLearningDisabled() {
        val rule = PreferenceRule(
            id = 1,
            merchantKey = MemoryEngine.normalizeKey("面馆"),
            field = MemoryField.PAYMENT_ACCOUNT,
            targetValue = 7L
        )
        val rec = MemoryEngine.recommend(
            PreferenceQuery(ledgerId = 1L, direction = "EXPENSE", merchant = "面馆"),
            at("2026-12-01"), zone, rules = listOf(rule)
        )
        val account = rec.fields.getValue(MemoryField.PAYMENT_ACCOUNT)
        assertEquals(7L, account.value)
        assertTrue(account.prefill)
    }
}
