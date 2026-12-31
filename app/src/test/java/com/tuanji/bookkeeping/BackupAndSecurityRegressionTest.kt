package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.repository.BackupLedgerDto
import com.tuanji.bookkeeping.data.repository.BackupBudgetDto
import com.tuanji.bookkeeping.data.repository.BackupCategoryDto
import com.tuanji.bookkeeping.data.repository.BackupTransactionDto
import com.tuanji.bookkeeping.data.repository.BackupManager
import com.tuanji.bookkeeping.data.repository.TuanJiBackupPayload
import com.tuanji.bookkeeping.data.security.PinAttemptLimiter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupAndSecurityRegressionTest {
    @Test
    fun activeRefundsCannotWrapPastOriginalAmount() {
        val rows = listOf(normalTx(1, Long.MAX_VALUE),
            normalTx(2, Long.MAX_VALUE, offsetTargetId = 1, offsetKind = "REFUND"),
            normalTx(3, 1, offsetTargetId = 1, offsetKind = "REFUND"))
        assertThrows(IllegalArgumentException::class.java) { BackupManager.validate(payload(transactions = rows)) }
        BackupManager.validate(payload(transactions = rows.dropLast(1) + rows.last().copy(deletedAtMillis = 1)))
    }

    @Test
    fun backupRejectsOverwrittenDictionaryRowsAndDanglingLedgerRefs() {
        val original = payload()
        val category = original.categories.single()
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(original.copy(categories = listOf(category, category.copy(name = "重复"))))
        }
        val legacy = payload(transactions = listOf(normalTx(1).copy(ledgerIds = listOf(42L))))
        BackupManager.validate(legacy)
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(legacy.copy(ledgers = listOf(BackupLedgerDto(1, "日常", "book", 1))))
        }
    }

    private fun normalTx(
        id: Long,
        amount: Long = 10_000L,
        rootType: String = "EXPENSE",
        offsetTargetId: Long? = null,
        offsetKind: String? = null,
        deletedAtMillis: Long? = null
    ) = BackupTransactionDto(
        id = id,
        rootType = rootType,
        amountCents = amount,
        categoryId = 11L,
        occurredAtMillis = 1_700_000_000_000L + id,
        merchant = "商户$id",
        offsetTargetId = offsetTargetId,
        offsetKind = offsetKind,
        deletedAtMillis = deletedAtMillis
    )

    private fun payload(
        schemaVersion: Int = BackupManager.CURRENT_SCHEMA_VERSION,
        transactions: List<BackupTransactionDto> = listOf(
            normalTx(1L, amount = 10_000L),
            normalTx(2L, amount = 3_000L, offsetTargetId = 1L, offsetKind = "REFUND"),
            normalTx(3L, amount = 50_000L, rootType = "INCOME")
        ),
        budgets: List<BackupBudgetDto> = listOf(BackupBudgetDto(0L, 300_000L, 1L, "2026-12"))
    ) = TuanJiBackupPayload(
        schemaVersion = schemaVersion,
        categories = listOf(
            BackupCategoryDto(1L, "EXPENSE", null, "餐饮美食", "food_rice", 0xFFFF8A65)
        ),
        transactions = transactions,
        budgets = budgets
    )

    @Test
    fun backupParseAndValidate_acceptsCurrentPayload() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val encoded = json.encodeToString(payload())
        val parsed = BackupManager.parseAndValidate(encoded)
        assertEquals(3, parsed.transactions.size)
        assertEquals(3_000L, parsed.transactions[1].amountCents)
    }

    @Test
    fun backupValidator_rejectsInvalidPayloadsBeforeTouchingData() {
        val tooNew = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(payload(schemaVersion = BackupManager.CURRENT_SCHEMA_VERSION + 1))
        }
        assertTrue(tooNew.message.orEmpty().contains("版本不兼容"))
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(payload(schemaVersion = 0))
        }
        // 内容为空
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(TuanJiBackupPayload(schemaVersion = BackupManager.CURRENT_SCHEMA_VERSION))
        }
        // 重复账单 ID
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(payload(transactions = listOf(normalTx(1L), normalTx(1L))))
        }
        // 金额非法 / 收支类型非法
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(payload(transactions = listOf(normalTx(1L, amount = 0L))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(payload(transactions = listOf(normalTx(1L, rootType = "BOGUS"))))
        }
        // 冲减找不到原支出
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(transactions = listOf(normalTx(2L, offsetTargetId = 99L, offsetKind = "REFUND")))
            )
        }
        // 冲减缺少类型 / 冲减对象不是普通支出
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(transactions = listOf(normalTx(1L), normalTx(2L, offsetTargetId = 1L, offsetKind = null)))
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(
                    transactions = listOf(
                        normalTx(1L),
                        normalTx(2L, amount = 1_000L, offsetTargetId = 1L, offsetKind = "REFUND"),
                        normalTx(3L, amount = 500L, offsetTargetId = 2L, offsetKind = "REFUND")
                    )
                )
            )
        }
        // 多笔冲减合计超过原金额
        val over = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(
                    transactions = listOf(
                        normalTx(1L, amount = 5_000L),
                        normalTx(2L, amount = 3_000L, offsetTargetId = 1L, offsetKind = "REFUND"),
                        normalTx(3L, amount = 2_500L, offsetTargetId = 1L, offsetKind = "REIMBURSEMENT")
                    )
                )
            )
        }
        assertTrue(over.message.orEmpty().contains("超过原金额"))
        // 预算月份格式非法
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(budgets = listOf(BackupBudgetDto(0L, 100_000L, 0L, "2026-13")))
            )
        }
    }

    @Test
    fun backupValidator_acceptsOldBackupWithoutStableIdsAndRejectsDuplicateStableIds() {
        // 旧备份没有 stableId/sourceDraftId：默认空值仍可通过校验，恢复时补发稳定 ID。
        val oldStyle = BackupTransactionDto(
            id = 1L,
            rootType = "EXPENSE",
            amountCents = 1_000L,
            categoryId = 11L,
            occurredAtMillis = 1_700_000_000_000L
        )
        assertEquals("", oldStyle.stableId)
        assertNull(oldStyle.sourceDraftId)
        BackupManager.validate(payload(transactions = listOf(oldStyle)))

        // 备份内稳定 ID / 来源草稿 ID 必须唯一。
        val dupStable = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(
                    transactions = listOf(
                        normalTx(1L).copy(stableId = "same"),
                        normalTx(2L, amount = 1_000L).copy(stableId = "same")
                    )
                )
            )
        }
        assertTrue(dupStable.message.orEmpty().contains("重复的稳定标识"))
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(
                    transactions = listOf(
                        normalTx(1L).copy(sourceDraftId = "draft-1"),
                        normalTx(2L, amount = 1_000L).copy(sourceDraftId = "draft-1")
                    )
                )
            )
        }
    }

    @Test
    fun backupValidator_t01ExcludesDeletedOffsetsFromQuotaButKeepsStructure() {
        // 原支出 100，回收站退款 80，有效退款 50：有效合计 50 ≤ 100，应通过。
        val payloadWithDeleted = payload(
            transactions = listOf(
                normalTx(1L, amount = 10_000L),
                normalTx(2L, amount = 8_000L, offsetTargetId = 1L, offsetKind = "REFUND", deletedAtMillis = 1_700_000_001_000L),
                normalTx(3L, amount = 5_000L, offsetTargetId = 1L, offsetKind = "REFUND")
            )
        )
        BackupManager.validate(payloadWithDeleted)
        val roundTrip = Json { encodeDefaults = true; ignoreUnknownKeys = true }
            .encodeToString(payloadWithDeleted)
        val parsed = BackupManager.parseAndValidate(roundTrip)
        assertEquals(1_700_000_001_000L, parsed.transactions.first { it.id == 2L }.deletedAtMillis)

        // 有效退款 80 + 50 > 100：仍应拒绝。
        val activeOver = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(
                    transactions = listOf(
                        normalTx(1L, amount = 10_000L),
                        normalTx(2L, amount = 8_000L, offsetTargetId = 1L, offsetKind = "REFUND"),
                        normalTx(3L, amount = 5_000L, offsetTargetId = 1L, offsetKind = "REFUND")
                    )
                )
            )
        }
        assertTrue(activeOver.message.orEmpty().contains("超过原金额"))

        // 回收站冲减也必须指向有效的普通支出，结构校验不能跳过。
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(
                payload(
                    transactions = listOf(
                        normalTx(1L, amount = 10_000L),
                        normalTx(2L, amount = 1_000L, offsetTargetId = 99L, offsetKind = "REFUND", deletedAtMillis = 123L)
                    )
                )
            )
        }
    }

    @Test
    fun backupParseAndValidate_rejectsMalformedJsonWithReadableMessage() {
        val err = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.parseAndValidate("{ not valid json")
        }
        assertTrue(err.message.orEmpty().startsWith("备份文件不是有效的 JSON"))
    }

    @Test
    fun pinAttemptLimiter_backsOffExponentiallyAndCapsAtTenMinutes() {
        assertEquals(0L, PinAttemptLimiter.lockoutMillisFor(0))
        assertEquals(0L, PinAttemptLimiter.lockoutMillisFor(4))
        assertEquals(30_000L, PinAttemptLimiter.lockoutMillisFor(5))
        assertEquals(60_000L, PinAttemptLimiter.lockoutMillisFor(6))
        assertEquals(120_000L, PinAttemptLimiter.lockoutMillisFor(7))
        assertEquals(240_000L, PinAttemptLimiter.lockoutMillisFor(8))
        assertEquals(480_000L, PinAttemptLimiter.lockoutMillisFor(9))
        assertEquals(600_000L, PinAttemptLimiter.lockoutMillisFor(10))
        assertEquals(600_000L, PinAttemptLimiter.lockoutMillisFor(15))

        assertEquals(5, PinAttemptLimiter.freeAttemptsRemaining(0))
        assertEquals(1, PinAttemptLimiter.freeAttemptsRemaining(4))
        assertEquals(0, PinAttemptLimiter.freeAttemptsRemaining(5))
    }
}
