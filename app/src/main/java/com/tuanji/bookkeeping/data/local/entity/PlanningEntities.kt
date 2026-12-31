package com.tuanji.bookkeeping.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType

/** A17：常用记账模板，记录常用字段与使用次数，用于首页常用模板与一键快捷记账。 */
@Entity(
    tableName = "bookkeeping_templates",
    indices = [Index("useCount"), Index("lastUsedAtMillis")]
)
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val rootType: RootType,
    val amountCents: Long,
    val categoryId: Long,
    val merchant: String = "",
    val platformId: Long? = null,
    val paymentAccountId: Long? = null,
    val personId: Long? = null,
    val note: String = "",
    val ledgerId: Long? = null,
    val useCount: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val lastUsedAtMillis: Long? = null
)

/** A16：周期账单规则。只生成“预期”记录，确认后才写入正式账本。 */
@Entity(
    tableName = "recurring_bills",
    indices = [Index("enabled"), Index("cancelledAtMillis")]
)
data class RecurringBillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val rootType: RootType = RootType.EXPENSE,
    val amountCents: Long,
    val categoryId: Long,
    val merchant: String = "",
    val platformId: Long? = null,
    val paymentAccountId: Long? = null,
    val personId: Long? = null,
    val note: String = "",
    val ledgerId: Long? = null,
    val cycle: RecurringCycle = RecurringCycle.MONTHLY,
    val intervalCount: Int = 1,
    val startAtMillis: Long,
    val enabled: Boolean = true,
    val cancelledAtMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val lastGeneratedPeriodKey: String? = null,
    /** 可关联独立资产盘点里的订阅项；盘点本身保持独立，不自动写收支。 */
    val sourceAmortizationItemId: Long? = null,
    /** 可变金额：预期金额先留空，确认入账时填写实际金额。 */
    val variableAmount: Boolean = false,
    /** 订阅账号/身份标签（选填，建议脱敏），用于区分同一服务的多账号/多计划订阅。 */
    @ColumnInfo(defaultValue = "") val accountLabel: String = ""
)

@Entity(
    tableName = "recurring_occurrences",
    foreignKeys = [
        ForeignKey(
            entity = RecurringBillEntity::class,
            parentColumns = ["id"],
            childColumns = ["ruleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("ruleId"),
        Index("status"),
        Index(value = ["ruleId", "periodKey"], unique = true)
    ]
)
data class RecurringOccurrenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ruleId: Long,
    val periodKey: String,
    val dueAtMillis: Long,
    val title: String,
    val rootType: RootType,
    val amountCents: Long,
    val categoryId: Long,
    val status: RecurringOccurrenceStatus = RecurringOccurrenceStatus.PENDING,
    val transactionId: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val resolvedAtMillis: Long? = null
)

/** 活动账单元：一次聚会/多人交易，聚合多个项目、实付流水、参与者分摊与往来挂账。 */
@Entity(
    tableName = "events",
    indices = [
        Index("occurredAtMillis"),
        Index("deletedAtMillis"),
        Index(value = ["sourceDraftId"], unique = true)
    ]
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val occurredAtMillis: Long,
    val note: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val deletedAtMillis: Long? = null,
    /** 来源草稿 ID：同一活动草稿重复提交幂等。 */
    val sourceDraftId: String? = null
)

@Entity(
    tableName = "event_participants",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("eventId"),
        Index(value = ["eventId", "sortOrder"], unique = true)
    ]
)
data class EventParticipantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: Long,
    val name: String,
    val personId: Long? = null,
    val isSelf: Boolean = false,
    val sortOrder: Int = 0
)

/** 活动项目：一条餐饮/打车等实际项目，totalCents 为项目总账，分摊明细存 event_item_shares。 */
@Entity(
    tableName = "event_items",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("eventId"), Index("categoryId"), Index("payerParticipantId")]
)
data class EventItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: Long,
    val categoryId: Long,
    val title: String,
    val totalCents: Long,
    /** 该项目的实际付款/垫付参与者。 */
    val payerParticipantId: Long,
    val note: String = "",
    val sortOrder: Int = 0,
    /** 项目根类型：支出或收入（由分类决定，用于分摊/往来方向与入账流水）。 */
    val rootType: RootType = RootType.EXPENSE
)

@Entity(
    tableName = "event_item_shares",
    foreignKeys = [
        ForeignKey(
            entity = EventItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = EventParticipantEntity::class,
            parentColumns = ["id"],
            childColumns = ["participantId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("eventId"),
        Index("itemId"),
        Index("participantId"),
        Index(value = ["itemId", "participantId"], unique = true)
    ]
)
data class EventItemShareEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: Long,
    val itemId: Long,
    val participantId: Long,
    val amountCents: Long
)

/**
 * 活动资金流水：
 * - ADVANCE：某参与者向商户实际垫付/实付（他人垫付仅作展示；本人实付生成不计收支流水以便渠道对账）；
 * - SETTLEMENT：参与者之间结算，self 相关方向生成不计收支流水并冲减对应往来。
 */
@Entity(
    tableName = "event_payments",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("eventId"), Index("linkedTransactionId")]
)
data class EventPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: Long,
    val kind: EventPaymentKind,
    val fromParticipantId: Long,
    val toParticipantId: Long? = null,
    val amountCents: Long,
    val paymentAccountId: Long? = null,
    val platformId: Long? = null,
    val occurredAtMillis: Long,
    val note: String = "",
    val linkedTransactionId: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "event_ledgers",
    primaryKeys = ["eventId", "ledgerId"],
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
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
data class EventLedgerCrossRef(
    val eventId: Long,
    val ledgerId: Long
)

data class EventWithDetails(
    @Embedded val event: EventEntity,
    @Relation(parentColumn = "id", entityColumn = "eventId")
    val participants: List<EventParticipantEntity>,
    @Relation(parentColumn = "id", entityColumn = "eventId")
    val items: List<EventItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "eventId")
    val shares: List<EventItemShareEntity>,
    @Relation(parentColumn = "id", entityColumn = "eventId")
    val payments: List<EventPaymentEntity>,
    @Relation(parentColumn = "id", entityColumn = "eventId")
    val transactions: List<TransactionEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = EventLedgerCrossRef::class,
            parentColumn = "eventId",
            entityColumn = "ledgerId"
        )
    )
    val ledgers: List<LedgerEntity>
) {
    val selfParticipant: EventParticipantEntity?
        get() = participants.firstOrNull { it.isSelf }

    val orderedParticipants: List<EventParticipantEntity>
        get() = participants.sortedBy { it.sortOrder }

    val orderedItems: List<EventItemEntity>
        get() = items.sortedBy { it.sortOrder }
}
