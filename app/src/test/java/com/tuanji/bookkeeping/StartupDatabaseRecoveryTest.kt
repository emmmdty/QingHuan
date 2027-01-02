package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.security.DatabaseEncryptionManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupDatabaseRecoveryTest {

    private class SQLiteDatabaseCorruptException(message: String) : RuntimeException(message)
    private class CorruptCacheException(message: String) : RuntimeException(message)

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
                RuntimeException("SQLite database is corrupt")
            )
        )
        assertTrue(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                SQLiteDatabaseCorruptException("page checksum mismatch")
            )
        )
    }

    @Test
    fun openFailureClassification_doesNotQuarantineMigrationOrNonDatabaseCorruptErrors() {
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
        // 非数据库异常即使文案或类名含 corrupt，也不应误判为数据库损坏
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                RuntimeException("storage header corrupt")
            )
        )
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("preferences xml corrupt")
            )
        )
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                CorruptCacheException("cache payload corrupt")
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
        // 即使 Room 迁移报错中包含字段名含 corrupt 或 database，也不得误判为文件损坏
        assertFalse(
            DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(
                IllegalStateException("Migration didn't properly handle: database column corrupt_flag missing")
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
