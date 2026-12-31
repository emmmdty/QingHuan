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
                RuntimeException("open failed", Exception("SQLCipher: HMAC check failed"))
            )
        )
    }

    @Test
    fun openFailureClassification_doesNotQuarantineMigrationErrors() {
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
    }
}
