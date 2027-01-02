package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.security.DatabaseEncryptionManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupDatabaseRecoveryTest {

    @Test
    fun openFailureClassification_matchesKeyOrCorruptionErrors() {
        assertTrue(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("file is not a database")
            )
        )
        assertTrue(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                RuntimeException("file is encrypted or is not a database")
            )
        )
        assertTrue(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                RuntimeException("open failed", Exception("SQLCipher: HMAC check failed"))
            )
        )
        assertTrue(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                RuntimeException("sqlite error: database disk image is malformed")
            )
        )
        assertTrue(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                RuntimeException("storage header corrupt")
            )
        )
    }

    @Test
    fun openFailureClassification_doesNotQuarantineMigrationOrGenericSqlcipherErrors() {
        // 移除泛词 sqlcipher 后，非文件损坏的 SQLCipher/SQLite 异常不应误触发隔离
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("SQLCipher failed to acquire connection pool")
            )
        )
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                RuntimeException("sqlcipher initialization timeout")
            )
        )
        // 显式排除 Room 迁移与 Schema 完整性校验异常
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("Migration didn't properly handle: transactions(TransactionEntity).")
            )
        )
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException(
                    "Room cannot verify the data integrity. Looks like you've changed schema but forgot to update the version number."
                )
            )
        )
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("A migration from 7 to 8 was required but not found.")
            )
        )
        // 即使 Room 迁移报错中包含字段名含 corrupt，也不得误判为文件损坏
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("Migration didn't properly handle: column corrupt_flag missing")
            )
        )
        // 通用 IllegalStateException / SQL 语法或锁库错误不得触发隔离
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("malformed SQL statement near SELECT")
            )
        )
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("duplicate column name: rootType")
            )
        )
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("no such table: transactions")
            )
        )
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("database is locked")
            )
        )
    }
}
