package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.domain.DraftSnapshotEntry
import com.tuanji.bookkeeping.engine.bookkeeping.AccountMatcher
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId

@Serializable
data class AiSnapshotDraft(
    val draftId: String,
    val day: String,
    val entries: Map<String, Long>,
    val inherited: Set<String> = emptySet(),
    val accountIds: Map<String, Long> = emptyMap(),
    val accountNames: Map<String, String> = emptyMap(),
    val liabilities: Set<String> = emptySet(),
    val periodId: Long? = null,
    val savedEpoch: Long? = null,
    val savedSignature: String? = null,
    val localInput: Boolean = false
) {
    val title get() = "$day 资产盘点"
    fun recordedAt() = LocalDate.parse(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun withAccounts(accounts: List<PaymentAccountEntity>): AiSnapshotDraft {
        val targets = entries.keys.zip(resolve(accounts)).toMap()
        return copy(
            accountIds = targets.mapValues { it.value.accountId },
            accountNames = targets.mapValues { it.value.accountName },
            liabilities = targets.filterValues { it.isLiability }.keys
        )
    }

    fun resolve(accounts: List<PaymentAccountEntity>): List<DraftSnapshotEntry> {
        val active = accounts.filterNot { it.isArchived }
        val catalog = CatalogAdapters.accounts(active)
        val used = mutableSetOf<Long>()
        return entries.map { (label, cents) ->
            val alias = when (label) {
                "微信" -> "微信零钱"
                "支付宝" -> "支付宝余额"
                else -> label
            }
            val exact = active.filter { it.name.equals(label, true) }
            val candidates = exact.ifEmpty {
                val matched = AccountMatcher.snapshotCandidates(alias, catalog)
                active.filter { a -> matched.any { it.id == a.id } }
            }
            require(candidates.size <= 1) { "有多个$label 账户，请用完整账户名重新盘点。" }
            val account = candidates.singleOrNull()
            require(account == null || used.add(account.id)) { "$label 与另一个账户重复，请核对。" }
            require(account != null || !AccountMatcher.isDigitalRmbHint(label)) { "请先选择$label 对应的账户。" }
            val group = account?.groupType ?: when {
                "理财" in label || "基金" in label -> AccountGroupType.INVESTMENT
                "信用" in label || "花呗" in label -> AccountGroupType.CREDIT
                "银行" in label || "储蓄" in label -> AccountGroupType.DEBIT_CARD
                label == "现金" -> AccountGroupType.CASH
                else -> AccountGroupType.E_WALLET
            }
            val debt = account?.let { AccountMatcher.effectiveLiability(CatalogAdapters.accounts(listOf(it)).single()) }
                ?: group.defaultLiability
            require(accountIds.isEmpty() || (accountIds[label] == (account?.id ?: 0L) &&
                accountNames[label] == (account?.name ?: label) && (label in liabilities) == debt)) {
                "账户已变化，请重新盘点并核对。"
            }
            DraftSnapshotEntry(account?.id ?: 0L, account?.name ?: label, group, account?.iconKey ?: "wallet",
                account?.colorHex ?: 0xFF4F8A7BL, cents, debt,
                note = if (label in inherited) "沿用上期" else "", inheritedFromPrevious = label in inherited)
        }
    }
}

enum class SnapshotAction { CONFIRM, CANCEL, UNDO }

internal fun SnapshotPeriodWithEntries.chatSignature(): String {
    val content = period.toString() + entries.sortedBy { it.id }.joinToString()
    return java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray()).joinToString("") { "%02x".format(it) }
}
