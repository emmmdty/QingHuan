package com.tuanji.bookkeeping.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 本地记忆设置与清除代数；固定单行 id=1。 */
@Entity(tableName = "memory_meta")
data class MemoryMetaEntity(
    @PrimaryKey val id: Int = 1,
    val preferencesEnabled: Boolean = true,
    val learningPaused: Boolean = false,
    val categoryLearningEnabled: Boolean = true,
    val platformLearningEnabled: Boolean = true,
    val ledgerLearningEnabled: Boolean = true,
    val accountLearningEnabled: Boolean = false,
    val personLearningEnabled: Boolean = false,
    val clearedGeneration: Long = 0L,
    val clearedAtMillis: Long? = null,
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "memory_aliases",
    indices = [Index("aliasKey"), Index("ledgerId")]
)
data class MemoryAliasEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ledgerId: Long? = null,
    val alias: String,
    val aliasKey: String,
    val targetMerchant: String,
    val targetMerchantKey: String,
    val locked: Boolean = false,
    val enabled: Boolean = true,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "memory_rules",
    indices = [Index("field"), Index("merchantKey")]
)
data class MemoryRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ledgerId: Long? = null,
    val direction: String? = null,
    val merchantKey: String? = null,
    val scene: String? = null,
    val field: String,
    val targetValue: Long,
    val locked: Boolean = false,
    val enabled: Boolean = true,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "memory_evidence",
    primaryKeys = ["transactionStableId", "field"],
    indices = [Index("ledgerId"), Index("merchantKey"), Index("confirmedAtMillis")]
)
data class MemoryEvidenceEntity(
    val transactionStableId: String,
    val field: String,
    val ledgerId: Long? = null,
    val direction: String? = null,
    val merchantKey: String? = null,
    val scene: String? = null,
    val targetValue: Long,
    val confirmedAtMillis: Long,
    val localDate: String,
    val origin: String
)
