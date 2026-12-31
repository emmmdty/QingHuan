package com.tuanji.bookkeeping.data.local

import androidx.room.TypeConverter
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.EventBalanceStatus
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.model.ThinkingEffort

class Converters {
    @TypeConverter fun fromRootType(v: RootType): String = v.name
    @TypeConverter fun toRootType(v: String): RootType = RootType.valueOf(v)

    @TypeConverter fun fromOffsetKind(v: OffsetKind?): String? = v?.name
    @TypeConverter fun toOffsetKind(v: String?): OffsetKind? =
        v?.takeIf { it.isNotBlank() }?.let { runCatching { OffsetKind.valueOf(it) }.getOrNull() }

    @TypeConverter fun fromAccountGroup(v: AccountGroupType): String = v.name
    @TypeConverter fun toAccountGroup(v: String): AccountGroupType = AccountGroupType.valueOf(v)

    @TypeConverter fun fromAmortizationType(v: AmortizationItemType): String = v.name
    @TypeConverter fun toAmortizationType(v: String): AmortizationItemType = AmortizationItemType.valueOf(v)

    @TypeConverter fun fromAmortizationStatus(v: AmortizationStatus): String = v.name
    @TypeConverter fun toAmortizationStatus(v: String): AmortizationStatus = AmortizationStatus.valueOf(v)

    @TypeConverter fun fromProviderCategory(v: AiProviderCategory): String = v.name
    @TypeConverter fun toProviderCategory(v: String): AiProviderCategory = AiProviderCategory.valueOf(v)

    @TypeConverter fun fromProtocol(v: AiProtocol): String = v.name
    @TypeConverter fun toProtocol(v: String): AiProtocol = AiProtocol.valueOf(v)

    @TypeConverter fun fromChatRole(v: ChatRole): String = v.name
    @TypeConverter fun toChatRole(v: String): ChatRole = ChatRole.valueOf(v)

    @TypeConverter fun fromPayloadType(v: ChatPayloadType): String = v.name
    @TypeConverter fun toPayloadType(v: String): ChatPayloadType = ChatPayloadType.valueOf(v)

    @TypeConverter fun fromThinkingEffort(v: ThinkingEffort): String = v.name
    @TypeConverter fun toThinkingEffort(v: String): ThinkingEffort = ThinkingEffort.valueOf(v)

    @TypeConverter fun fromRecurringCycle(v: RecurringCycle): String = v.name
    @TypeConverter fun toRecurringCycle(v: String): RecurringCycle =
        runCatching { RecurringCycle.valueOf(v) }.getOrDefault(RecurringCycle.MONTHLY)

    @TypeConverter fun fromRecurringOccurrenceStatus(v: RecurringOccurrenceStatus): String = v.name
    @TypeConverter fun toRecurringOccurrenceStatus(v: String): RecurringOccurrenceStatus =
        runCatching { RecurringOccurrenceStatus.valueOf(v) }.getOrDefault(RecurringOccurrenceStatus.PENDING)

    @TypeConverter fun fromEventPaymentKind(v: EventPaymentKind): String = v.name
    @TypeConverter fun toEventPaymentKind(v: String): EventPaymentKind = EventPaymentKind.valueOf(v)

    @TypeConverter fun fromEventBalanceStatus(v: EventBalanceStatus): String = v.name
    @TypeConverter fun toEventBalanceStatus(v: String): EventBalanceStatus = EventBalanceStatus.valueOf(v)
}
