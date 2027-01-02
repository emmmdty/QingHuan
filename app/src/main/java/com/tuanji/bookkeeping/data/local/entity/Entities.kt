package com.tuanji.bookkeeping.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.model.ThinkingEffort

@Entity(
    tableName = "categories",
    indices = [Index("rootType"), Index("parentId")]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rootType: RootType,
    val parentId: Long? = null,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Entity(tableName = "ledgers")
data class LedgerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val description: String = "",
    val isDefault: Boolean = false,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Entity(
    tableName = "people",
    indices = [Index("parentId")]
)
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentId: Long? = null, // null = 一级分组(家人/朋友/同事), non-null = 二级具体关联人
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val note: String = "",
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Entity(tableName = "platforms")
data class PlatformEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Entity(tableName = "payment_accounts")
data class PaymentAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val groupType: AccountGroupType,
    val institution: String,
    val iconKey: String,
    val colorHex: Long,
    val lastFour: String = "",
    val isLiability: Boolean = groupType.defaultLiability,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Entity(
    tableName = "transactions",
    indices = [
        Index("occurredAtMillis"),
        Index("categoryId"),
        Index("platformId"),
        Index("paymentAccountId"),
        Index("personId"),
        Index("deletedAtMillis"),
        Index("offsetTargetId"),
        Index("dedupFingerprint"),
        Index("eventId"),
        Index("eventItemId"),
        Index("eventPaymentId"),
        Index(value = ["sourceDraftId"], unique = true),
        Index("stableId"),
        Index(value = ["deletedAtMillis", "occurredAtMillis", "id"]),
        Index(value = ["rootType", "amountCents", "paymentTimeMillis"])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rootType: RootType,
    val amountCents: Long,
    val categoryId: Long,
    val occurredAtMillis: Long,
    val merchant: String = "",
    val platformId: Long? = null,
    val paymentAccountId: Long? = null,
    val personId: Long? = null,
    val note: String = "",
    val mood: String = "",
    val amortizationItemId: Long? = null,
    val createdByAi: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val deletedAtMillis: Long? = null,
    // 非空表示这是一笔冲减记录（退款/报销），rootType 固定为 EXPENSE，金额存正数，统计时取负
    val offsetTargetId: Long? = null,
    val offsetKind: OffsetKind? = null,
    val dedupFingerprint: String? = null,
    /** 跨库稳定标识（UUID）；旧记录由迁移补齐，备份/恢复原样保留。 */
    val stableId: String = "",
    /** 来源草稿 ID：唯一索引保证同一草稿重复确认只入账一次。 */
    val sourceDraftId: String? = null,
    /** 页面或通知明示的支付时间，独立于用户可编辑的记账时间。 */
    val paymentTimeMillis: Long? = null,
    /** 仅在来源明确缺秒时为真，旧数据按秒核对。 */
    @ColumnInfo(defaultValue = "0") val paymentMinuteOnly: Boolean = false,
    /** 自动捕获来源场景，供本地匹配，不写入备注。 */
    val captureScene: String? = null,
    /** 来源订单号，用于跨来源核对。 */
    val orderRef: String? = null,
    /** A16：账户互转的转入账户（转出账户沿用 paymentAccountId），仅 rootType=EXCLUDED 时使用。 */
    val transferAccountId: Long? = null,
    /** 所属活动账单元；活动分项与活动实付/结算流水都归到活动详情中展示与校验。 */
    val eventId: Long? = null,
    /** 活动分项的来源项目 ID；普通流水为空。 */
    val eventItemId: Long? = null,
    /** 活动实付/结算流水的来源支付记录 ID；普通流水为空。 */
    val eventPaymentId: Long? = null
)

@Entity(tableName = "budgets", primaryKeys = ["yearMonth", "categoryId"])
data class BudgetEntity(
    // 形如 2026-12，每月独立保存；categoryId = 0 表示该月总预算，其余为支出一级分类 id
    val yearMonth: String,
    val categoryId: Long = 0L,
    val amountCents: Long,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "transaction_ledgers",
    primaryKeys = ["transactionId", "ledgerId"],
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = LedgerEntity::class,
            parentColumns = ["id"],
            childColumns = ["ledgerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("ledgerId")]
)
data class TransactionLedgerCrossRef(
    val transactionId: Long,
    val ledgerId: Long
)

@Entity(
    tableName = "transaction_attachments",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("transactionId")]
)
data class TransactionAttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val localPath: String,
    val caption: String = "",
    val sortOrder: Int = 0
)

@Entity(
    tableName = "asset_snapshot_periods",
    indices = [Index("recordedAtMillis")]
)
data class AssetSnapshotPeriodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val recordedAtMillis: Long,
    val note: String = ""
)

@Entity(
    tableName = "asset_snapshot_entries",
    foreignKeys = [
        ForeignKey(
            entity = AssetSnapshotPeriodEntity::class,
            parentColumns = ["id"],
            childColumns = ["periodId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("periodId"), Index("accountId")]
)
data class AssetSnapshotEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val periodId: Long,
    val accountId: Long,
    val accountNameSnapshot: String,
    val groupTypeSnapshot: AccountGroupType,
    val iconKeySnapshot: String,
    val colorHexSnapshot: Long,
    val balanceCents: Long,
    val isLiability: Boolean = false,
    val note: String = ""
)

@Entity(tableName = "amortization_items")
data class AmortizationItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val itemType: AmortizationItemType,
    val categoryLabel: String,
    val iconKey: String,
    val colorHex: Long,
    val purchasePriceCents: Long,
    val extraCostCents: Long = 0,
    val resaleValueCents: Long = 0,
    val purchaseDateMillis: Long,
    val endDateMillis: Long? = null,
    val cycleDays: Int = 30, // 订阅周期天数 或 大件预期服役天数
    val billingCycleLabel: String = "按月",
    val usageCount: Int = 0,
    val autoRenew: Boolean = true,
    val status: AmortizationStatus = AmortizationStatus.ACTIVE,
    val note: String = "",
    /** 订阅账号/身份标签（建议脱敏，如「主号」「工作号」「a***@example.com」），用于区分同工具多订阅。 */
    @ColumnInfo(defaultValue = "") val accountLabel: String = ""
)

@Entity(tableName = "ai_providers")
data class AiProviderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: AiProviderCategory,
    val protocol: AiProtocol,
    val baseUrl: String,
    val apiKey: String = "",
    val modelId: String,
    val thinkingEffort: ThinkingEffort = ThinkingEffort.OFF,
    val supportsVision: Boolean = true,
    val isActive: Boolean = false,
    val isEnabled: Boolean = false,
    val isBuiltIn: Boolean = true,
    val helperHint: String = "",
    val sortOrder: Int = 0
)

@Entity(
    tableName = "ai_chat_sessions",
    indices = [Index("updatedAtMillis")]
)
data class AiChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ai_chat_messages",
    indices = [
        Index("createdAtMillis"),
        Index("sessionId"),
        Index(value = ["sessionId", "createdAtMillis", "id"])
    ]
)
data class AiChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long = 1L,
    val role: ChatRole,
    val content: String,
    val imagePath: String? = null,
    val payloadType: ChatPayloadType = ChatPayloadType.TEXT,
    val payloadJson: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class TransactionWithDetails(
    @Embedded val transaction: TransactionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = TransactionLedgerCrossRef::class,
            parentColumn = "transactionId",
            entityColumn = "ledgerId"
        )
    )
    val ledgers: List<LedgerEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "transactionId"
    )
    val attachments: List<TransactionAttachmentEntity>
)

data class SnapshotPeriodWithEntries(
    @Embedded val period: AssetSnapshotPeriodEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "periodId"
    )
    val entries: List<AssetSnapshotEntryEntity>
)

/**
 * H3：本地 Harness 操作审计、幂等重放与持久化撤销快照表。
 * 仅记录本地执行元数据，不进入 JSON 备份，清空数据或恢复备份时同步清除。
 */
@Entity(
    tableName = "harness_operations",
    indices = [
        Index(value = ["undoToken"]),
        Index(value = ["createdAtMillis"])
    ]
)
data class HarnessOperationEntity(
    @PrimaryKey val operationId: String,
    val sessionId: String,
    val grantId: String,
    val tool: String,
    val status: String,
    val undoToken: String? = null,
    val undoConsumedAtMillis: Long? = null,
    val resultJson: String,
    val undoPayloadJson: String? = null,
    val createdAtMillis: Long
)

/**
 * H3：大范围查询结果集快照表（仅存目标 stableId 与行摘要），
 * 供批量整理直接按 snapshotId 在本机单事务执行，无需向模型搬运成批明细。
 */
@Entity(
    tableName = "harness_query_snapshots",
    indices = [Index(value = ["createdAtMillis"])]
)
data class HarnessQuerySnapshotEntity(
    @PrimaryKey val snapshotId: String,
    val sessionId: String,
    val scopeLabel: String,
    val expectedCount: Int,
    val setDigest: String,
    val targetsJson: String,
    val createdAtMillis: Long
)
