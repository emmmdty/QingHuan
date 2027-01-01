package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.CatalogAdapters
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.AccountMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.CategoryMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.ChannelMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.MerchantNormalizer
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/**
 * 把在线模型返回的原始草稿（按名称传字段）归一化为可核对入账的草稿：
 * 只信目录里真实存在的未归档项，分类以商户/备注证据为准，未知统一留“待分类”。
 */
object AiDraftCatalogAdapter {

    val PENDING_CATEGORY: String = PendingCategories.NAME

    /** 用原句逐笔复核数币来源，不允许模型或习惯把指定银行替换成现金。 */
    internal fun verifyDigitalPayment(
        source: String, draft: AiTransactionDraft, accounts: List<PaymentAccountEntity>
    ): AiTransactionDraft {
        if (!AccountMatcher.isDigitalRmbHint(source)) return draft
        val account = AccountMatcher.match(source, accounts = CatalogAdapters.accounts(accounts))
        val clearPlatform = AccountMatcher.isDigitalRmbHint(draft.platformName)
        return draft.copy(
            merchant = draft.merchant.takeUnless(AccountMatcher::isDigitalRmbHint)
                ?: MerchantNormalizer.canonicalMerchant(source),
            platformName = if (clearPlatform) "" else draft.platformName,
            platformId = if (clearPlatform) null else draft.platformId,
            paymentAccountId = account?.id,
            paymentAccountName = account?.name.orEmpty(),
            memoryBasis = draft.memoryBasis.filterNot { it.startsWith("账户 → ") || (clearPlatform && it.startsWith("平台 → ")) }
        )
    }

    fun normalize(
        raw: AiRawDraft,
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        people: List<PersonEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>,
        today: String
    ): AiTransactionDraft {
        val rootType = runCatching {
            RootType.valueOf(raw.rootType.trim().uppercase(Locale.ROOT))
        }.getOrDefault(RootType.EXPENSE)

        val catalogCategories = CatalogAdapters.categories(categories)
        val catalogPlatforms = CatalogAdapters.platforms(platforms)
        val catalogAccounts = CatalogAdapters.accounts(accounts)

        val rawCategoryName = raw.categoryName.trim()
        val explicitCategory = if (rawCategoryName.isEmpty()) {
            null
        } else {
            val exact = catalogCategories.filter {
                !it.archived &&
                    it.rootType.equals(rootType.name, ignoreCase = true) &&
                    it.name.trim() == rawCategoryName
            }
            exact.firstOrNull { it.parentId != null } ?: exact.firstOrNull()
        }
        val evidenceCategory = CategoryMatcher.match(
            rootType = rootType.name,
            hints = listOf(raw.merchant, raw.note),
            categories = catalogCategories
        )
        // 匹配器能从商户/备注得出明确结论且与模型不同时，以证据为准；无结论才保留合法显式分类。
        val matchedCategory = evidenceCategory ?: explicitCategory
        val categoryName = matchedCategory?.name ?: PENDING_CATEGORY
        val categoryId = matchedCategory?.id

        val rawMerchant = raw.merchant.trim().takeUnless(AccountMatcher::isDigitalRmbHint).orEmpty()
        val merchant = if (rawMerchant.isEmpty()) {
            MerchantNormalizer.canonicalMerchant(raw.note)
        } else {
            MerchantNormalizer.canonicalMerchant(rawMerchant).ifEmpty { rawMerchant }
        }

        val rawPlatform = raw.platformName.trim().takeUnless(AccountMatcher::isDigitalRmbHint).orEmpty()
        val exactPlatform = if (rawPlatform.isEmpty()) {
            null
        } else {
            platforms.firstOrNull { !it.isArchived && it.name.trim() == rawPlatform }
        }
        val matchedPlatform = exactPlatform?.let { it.id to it.name }
            ?: ChannelMatcher.match(
                hints = listOf(rawPlatform, rawMerchant, raw.note),
                platforms = catalogPlatforms,
                sourceChannel = null
            )?.let { it.id to it.name }
        val platformName = matchedPlatform?.second.orEmpty()
        val platformId = matchedPlatform?.first

        val matchedAccount = AccountMatcher.match(
            rawHint = listOf(raw.paymentAccountName, raw.platformName, raw.merchant, raw.note)
                .firstOrNull(AccountMatcher::isDigitalRmbHint) ?: raw.paymentAccountName,
            sourceChannel = null,
            accounts = catalogAccounts
        )
        val paymentAccountName = matchedAccount?.name.orEmpty()
        val paymentAccountId = matchedAccount?.id

        val rawPerson = raw.personName.trim()
        val personMatches = if (rawPerson.isEmpty()) {
            emptyList()
        } else {
            people.filter { !it.isArchived && it.name.trim() == rawPerson }.distinctBy { it.id }
        }
        val matchedPerson = personMatches.singleOrNull()
        val personName = matchedPerson?.name ?: ""
        val personId = matchedPerson?.id

        val matchedLedgers = raw.ledgerNames.mapNotNull { rawName ->
            val trimmed = rawName.trim()
            if (trimmed.isEmpty()) {
                null
            } else {
                ledgers.firstOrNull { !it.isArchived && it.name.trim() == trimmed }
            }
        }.distinctBy { it.id }.ifEmpty {
            listOfNotNull(ledgers.firstOrNull { !it.isArchived && it.isDefault })
        }
        val ledgerNames = matchedLedgers.map { it.name }
        val ledgerIds = matchedLedgers.map { it.id }.takeIf { it.isNotEmpty() }

        val occurredDate = runCatching { LocalDate.parse(raw.occurredDate.trim()).toString() }
            .getOrNull() ?: today

        return AiTransactionDraft(
            draftId = UUID.randomUUID().toString().take(8),
            rootType = rootType,
            amountYuan = raw.amountYuan,
            categoryName = categoryName,
            ledgerNames = ledgerNames,
            merchant = merchant,
            platformName = platformName,
            paymentAccountName = paymentAccountName,
            personName = personName,
            personId = personId,
            note = raw.note,
            occurredDate = occurredDate,
            occurredTime = ReceiptEvidence.validTime(raw.occurredTime),
            categoryId = categoryId,
            paymentAccountId = paymentAccountId,
            platformId = platformId,
            ledgerIds = ledgerIds
        )
    }
}
