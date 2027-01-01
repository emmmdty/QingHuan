package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.MemoryPrefill
import com.tuanji.bookkeeping.domain.MemoryPrefillCatalog
import com.tuanji.bookkeeping.engine.memory.AliasStatus
import com.tuanji.bookkeeping.engine.memory.FieldRecommendation
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.PreferenceQuery
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

/** 任务 3：本地习惯/词典预填统一接入 AI 草稿与 CSV 预览，只补空值、不覆盖已识别字段。 */
class MemoryPrefillTest {

    private val catalog = MemoryPrefillCatalog(
        categories = listOf(
            CategoryEntity(id = 10L, rootType = RootType.EXPENSE, name = "餐饮美食", iconKey = "food", colorHex = 0L),
            CategoryEntity(id = 11L, rootType = RootType.EXPENSE, parentId = 10L, name = "奶茶咖啡", iconKey = "coffee", colorHex = 0L),
            CategoryEntity(id = 12L, rootType = RootType.INCOME, name = "工资薪水", iconKey = "salary", colorHex = 0L)
        ),
        ledgers = listOf(
            LedgerEntity(id = 1L, name = "日常账本", iconKey = "book", colorHex = 0L, isDefault = true),
            LedgerEntity(id = 2L, name = "数码与订阅", iconKey = "book", colorHex = 0L)
        ),
        platforms = listOf(
            PlatformEntity(id = 5L, name = "美团", iconKey = "p", colorHex = 0L)
        ),
        paymentAccounts = listOf(
            PaymentAccountEntity(
                id = 7L,
                name = "花呗",
                groupType = AccountGroupType.CREDIT,
                institution = "",
                iconKey = "a",
                colorHex = 0L
            )
        )
    )

    private fun recommendation(
        canonical: String? = null,
        aliasStatus: AliasStatus = AliasStatus.NONE,
        fields: Map<MemoryField, FieldRecommendation> = emptyMap()
    ) = MemoryRecommendation(
        canonicalMerchant = canonical,
        aliasStatus = aliasStatus,
        fields = fields
    )

    private fun prefill(vararg field: MemoryField, value: Long = 0L): Map<MemoryField, FieldRecommendation> =
        field.associateWith { f ->
            FieldRecommendation(field = f, value = value, prefill = true, source = "PREFERENCE", reason = "习惯")
        }

    @Test
    fun aiDraft_fillsEmptyAndFallbackFieldsFromLocalMemory() {
        val draft = AiTransactionDraft(
            draftId = "ai-1",
            rootType = RootType.EXPENSE,
            amountYuan = 28.0,
            categoryName = "待分类",
            ledgerNames = listOf("日常账本"),
            merchant = "星巴克",
            platformName = "",
            paymentAccountName = ""
        )
        val rec = recommendation(
            fields = mapOf(
                MemoryField.CATEGORY to FieldRecommendation(MemoryField.CATEGORY, 11L, prefill = true, reason = "习惯"),
                MemoryField.PLATFORM to FieldRecommendation(MemoryField.PLATFORM, 5L, prefill = true, reason = "习惯"),
                MemoryField.PAYMENT_ACCOUNT to FieldRecommendation(MemoryField.PAYMENT_ACCOUNT, 7L, prefill = true, reason = "习惯"),
                MemoryField.LEDGER to FieldRecommendation(MemoryField.LEDGER, 2L, prefill = true, reason = "习惯"),
                MemoryField.PERSON to FieldRecommendation(MemoryField.PERSON, 99L, prefill = true, reason = "不应自动预填")
            )
        )
        val result = MemoryPrefill.applyToAiDraft(draft, rec, catalog)
        assertEquals("奶茶咖啡", result.categoryName)
        assertEquals("美团", result.platformName)
        assertEquals("花呗", result.paymentAccountName)
        assertEquals(listOf("数码与订阅"), result.ledgerNames)
        assertEquals("", result.personName)
        assertNull(result.personId)
        // 金额、方向、备注不被记忆改写
        assertEquals(28.0, result.amountYuan, 0.0)
        assertEquals(RootType.EXPENSE, result.rootType)
        assertEquals("待分类", draft.categoryName)
    }

    @Test
    fun aiDraft_keepsExplicitRecognizedValuesAndIgnoresConflictCandidates() {
        val draft = AiTransactionDraft(
            draftId = "ai-2",
            rootType = RootType.EXPENSE,
            amountYuan = 15.0,
            categoryName = "奶茶咖啡",
            ledgerNames = listOf("数码与订阅"),
            merchant = "某商户",
            platformName = "美团",
            paymentAccountName = "花呗"
        )
        val rec = recommendation(
            fields = mapOf(
                MemoryField.CATEGORY to FieldRecommendation(MemoryField.CATEGORY, 10L, prefill = true),
                MemoryField.PLATFORM to FieldRecommendation(MemoryField.PLATFORM, 5L, prefill = true),
                MemoryField.PAYMENT_ACCOUNT to FieldRecommendation(MemoryField.PAYMENT_ACCOUNT, 7L, prefill = true),
                MemoryField.LEDGER to FieldRecommendation(MemoryField.LEDGER, 2L, prefill = true)
            )
        )
        val result = MemoryPrefill.applyToAiDraft(draft, rec, catalog)
        assertEquals(draft, result)

        val conflict = recommendation(
            fields = mapOf(
                MemoryField.CATEGORY to FieldRecommendation(
                    MemoryField.CATEGORY, 11L, prefill = true, conflict = true
                )
            )
        )
        val blank = draft.copy(categoryName = "")
        assertEquals("", MemoryPrefill.applyToAiDraft(blank, conflict, catalog).categoryName)
    }

    @Test
    fun merchantFromNoteRequiresAnAppliedMerchantSpecificField() {
        val draft = AiTransactionDraft("note", amountYuan = 28.0, note = "老王家 28", categoryName = "餐饮美食")
        val rec = MemoryEngine.recommend(
            PreferenceQuery(direction = "EXPENSE", localNote = draft.note), 0, ZoneId.of("Asia/Shanghai"),
            rules = listOf(
                PreferenceRule(merchantKey = "老王家", field = MemoryField.CATEGORY, targetValue = 11),
                PreferenceRule(field = MemoryField.PLATFORM, targetValue = 5)
            )
        )
        val explicit = MemoryPrefill.applyToAiDraft(draft, rec, catalog)
        assertEquals("", explicit.merchant)
        assertEquals(listOf("平台 → 美团（固定规则）"), explicit.memoryBasis)
        val filled = MemoryPrefill.applyToAiDraft(draft.copy(categoryName = ""), rec, catalog)
        assertEquals("老王家", filled.merchant)
        assertEquals(listOf("分类 → 奶茶咖啡（固定规则）", "平台 → 美团（固定规则）"), filled.memoryBasis)
    }

    @Test
    fun aliasDictionary_resolvesCanonicalMerchantOnlyWhenMatched() {
        val resolved = recommendation("星巴克", AliasStatus.RESOLVED)
        val draft = AiTransactionDraft("alias", amountYuan = 12.0, merchant = "星吧克")
        val result = MemoryPrefill.applyToAiDraft(draft, resolved.copy(fields = mapOf(
            MemoryField.CATEGORY to FieldRecommendation(MemoryField.CATEGORY, 11, prefill = true,
                source = "RECENT_PREFERENCE", reason = "近 90 天有效选择 4 次、覆盖 3 个日期")
        )), catalog)
        assertEquals("星巴克", result.merchant)
        assertEquals(listOf("个人词典 · 星吧克 → 星巴克", "分类 → 奶茶咖啡（近 90 天有效选择 4 次、覆盖 3 个日期）"),
            result.memoryBasis)
        assertEquals("星巴克", MemoryPrefill.canonicalMerchant(resolved, "星吧克"))
        assertNull(MemoryPrefill.canonicalMerchant(resolved, "星巴克"))
        assertNull(MemoryPrefill.canonicalMerchant(recommendation("星巴克", AliasStatus.AMBIGUOUS), "星吧克"))
        assertNull(MemoryPrefill.canonicalMerchant(recommendation("", AliasStatus.RESOLVED), "星吧克"))
    }

    @Test
    fun csvPreview_fillsOnlyMissingFieldsAndKeepsExistingMappings() {
        val unknown = ImportedBillPreview(
            occurredAtMillis = 1_798_000_000_000L,
            rootType = RootType.EXPENSE,
            amountCents = 2_800L,
            categoryId = 0L,
            categoryName = "待分类",
            merchant = "星巴克",
            note = "",
            paymentAccountId = null,
            paymentAccountName = null,
            platformId = null,
            fingerprint = "old"
        )
        val rec = recommendation(
            fields = mapOf(
                MemoryField.CATEGORY to FieldRecommendation(MemoryField.CATEGORY, 11L, prefill = true),
                MemoryField.PLATFORM to FieldRecommendation(MemoryField.PLATFORM, 5L, prefill = true),
                MemoryField.PAYMENT_ACCOUNT to FieldRecommendation(MemoryField.PAYMENT_ACCOUNT, 7L, prefill = true),
                MemoryField.LEDGER to FieldRecommendation(MemoryField.LEDGER, 2L, prefill = true)
            )
        )
        val result = MemoryPrefill.applyToCsvPreview(unknown, rec, catalog)
        assertEquals(11L, result.categoryId)
        assertEquals("奶茶咖啡", result.categoryName)
        assertEquals(5L, result.platformId)
        assertEquals(7L, result.paymentAccountId)
        assertEquals("花呗", result.paymentAccountName)
        assertEquals(listOf("数码与订阅"), result.ledgerNames)
        assertEquals(2_800L, result.amountCents)

        val known = unknown.copy(
            categoryId = 10L,
            categoryName = "餐饮美食",
            platformId = 5L,
            paymentAccountId = 7L,
            paymentAccountName = "花呗",
            ledgerNames = listOf("日常账本")
        )
        val kept = MemoryPrefill.applyToCsvPreview(known, rec, catalog)
        assertEquals(known, kept)
    }

    @Test
    fun csvPreview_rowsWithoutLedgerStillUseSelectedImportLedger() {
        // 预览 ledgerNames 为空时由记忆补充；若记忆无建议则保持为空，由导入向导目标账本兜底
        val preview = ImportedBillPreview(
            occurredAtMillis = 1L,
            rootType = RootType.EXPENSE,
            amountCents = 100L,
            categoryId = 0L,
            categoryName = "待分类",
            merchant = "x",
            note = "",
            paymentAccountId = null,
            paymentAccountName = null,
            platformId = null
        )
        val emptyRec = recommendation()
        assertEquals(preview, MemoryPrefill.applyToCsvPreview(preview, emptyRec, catalog))
    }
}
