package com.tuanji.bookkeeping.ui.screens

import androidx.compose.ui.graphics.toArgb
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.tuanji.bookkeeping.ui.theme.TuanJiFilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.EventBalance
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventEditorSeed
import com.tuanji.bookkeeping.domain.EventItemDraft
import com.tuanji.bookkeeping.domain.EventParticipantDraft
import com.tuanji.bookkeeping.domain.EventPaymentDraft
import com.tuanji.bookkeeping.domain.EventSplitCalculator
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiDateSelectorRow
import java.util.UUID

private data class EventItemForm(
    val key: String = UUID.randomUUID().toString(),
    val id: Long = 0L,
    val title: String = "",
    val categoryId: Long = 0L,
    val totalText: String = "",
    val note: String = "",
    val payerIndex: Int = 0,
    val shareTexts: List<String> = emptyList(),
    val sharesEdited: Boolean = false,
    /** 项目实际支付金额（可选）；为空按项目总额。显式资金流水非空时不使用。 */
    val paidText: String = ""
)

private data class EventParticipantForm(
    val id: Long = 0L,
    val name: String,
    val isSelf: Boolean = false,
    val personId: Long? = null
)

private data class EventPaymentForm(
    val payerIndex: Int = 0,
    val amountText: String = "",
    val note: String = ""
)

private fun parseCentsOrNull(text: String): Long? =
    when (val result = MoneyParser.parseToCents(text.trim())) {
        is MoneyParseResult.Ok -> result.cents
        is MoneyParseResult.Rejected -> null
    }

private fun equalShareTexts(totalText: String, count: Int): List<String> {
    if (count <= 0) return emptyList()
    val cents = parseCentsOrNull(totalText)
    if (cents == null || cents <= 0L) return List(count) { "" }
    val split = runCatching { EventSplitCalculator.splitEqual(cents, count) }.getOrNull()
        ?: return List(count) { "" }
    return split.map { FormatUtils.formatPlainYuan(it) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventEditorDialog(
    state: TuanJiUiState,
    seed: EventEditorSeed,
    editingEvent: EventWithDetails? = null,
    onDismiss: () -> Unit,
    onSave: (EventDraft, (Boolean) -> Unit) -> Unit
) {
    val ext = LocalTuanJiColors.current
    val eventCats = remember(state.categories) {
        state.categories.filter {
            (it.rootType == RootType.EXPENSE || it.rootType == RootType.INCOME) &&
                !PendingCategories.isPendingCategoryId(it.id)
        }
    }
    val pendingExpenseId = PendingCategories.idFor(RootType.EXPENSE)
    val defaultCategoryId = remember(eventCats, seed.categoryId) {
        seed.categoryId?.takeIf { id -> eventCats.any { it.id == id } }
            ?: pendingExpenseId
    }
    val participants = remember(editingEvent) {
        mutableStateListOf<EventParticipantForm>().apply {
            if (editingEvent != null) {
                editingEvent.orderedParticipants.forEach {
                    add(EventParticipantForm(id = it.id, name = it.name, isSelf = it.isSelf, personId = it.personId))
                }
            } else {
                add(EventParticipantForm(name = "我", isSelf = true))
                add(EventParticipantForm(name = "同行人1"))
                add(EventParticipantForm(name = "同行人2"))
            }
        }
    }
    val initialParticipantCount = participants.size
    val itemForms = remember(editingEvent) {
        mutableStateListOf<EventItemForm>().apply {
            if (editingEvent != null) {
                val orderedParticipants = editingEvent.orderedParticipants
                editingEvent.orderedItems.forEach { item ->
                    val payerIdx = orderedParticipants.indexOfFirst { it.id == item.payerParticipantId }.coerceAtLeast(0)
                    add(
                        EventItemForm(
                            id = item.id,
                            title = item.title,
                            categoryId = item.categoryId,
                            totalText = FormatUtils.formatPlainYuan(item.totalCents),
                            note = item.note,
                            payerIndex = payerIdx,
                            shareTexts = orderedParticipants.map { participant ->
                                FormatUtils.formatPlainYuan(
                                    editingEvent.shares.firstOrNull {
                                        it.itemId == item.id && it.participantId == participant.id
                                    }?.amountCents ?: 0L
                                )
                            },
                            sharesEdited = true
                        )
                    )
                }
            } else {
                val totalText = seed.amountCents?.takeIf { it > 0L }?.let { FormatUtils.formatPlainYuan(it) }.orEmpty()
                add(
                    EventItemForm(
                        title = eventCats.firstOrNull { it.id == defaultCategoryId }?.name ?: "项目 1",
                        categoryId = defaultCategoryId,
                        totalText = totalText,
                        shareTexts = equalShareTexts(totalText, initialParticipantCount)
                    )
                )
            }
        }
    }
    val paymentForms = remember(editingEvent) {
        mutableStateListOf<EventPaymentForm>().apply {
            val event = editingEvent ?: return@apply
            val ordered = event.orderedParticipants
            val advances = event.payments
                .filter { it.kind == EventPaymentKind.ADVANCE }
                .sortedBy { it.id }
            val items = event.orderedItems
            // 仅当现有流水不是“按项目自动生成”时才回填为自定义覆盖，避免普通编辑被误当自定义。
            val matchesDefaultAdvances = advances.size == items.size &&
                advances.zip(items).all { (payment, item) ->
                    val payerIdx = ordered.indexOfFirst { it.id == item.payerParticipantId }
                    val payIdx = ordered.indexOfFirst { it.id == payment.fromParticipantId }
                    payIdx == payerIdx && payment.amountCents == item.totalCents
                }
            if (matchesDefaultAdvances) return@apply
            advances.forEach { payment ->
                val idx = ordered.indexOfFirst { it.id == payment.fromParticipantId }
                add(
                    EventPaymentForm(
                        payerIndex = idx.coerceAtLeast(0),
                        amountText = FormatUtils.formatPlainYuan(payment.amountCents),
                        note = payment.note
                    )
                )
            }
        }
    }
    var personPickerIndex by remember { mutableStateOf<Int?>(null) }
    var eventTitle by remember(editingEvent) {
        mutableStateOf(editingEvent?.event?.title ?: seed.title.ifBlank { "活动分账" })
    }
    var eventNote by remember(editingEvent) {
        mutableStateOf(
            editingEvent?.event?.note
                ?: if (seed.note == seed.title) "" else seed.note
        )
    }
    var occurredAtMillis by remember(editingEvent) {
        mutableLongStateOf(editingEvent?.event?.occurredAtMillis ?: seed.occurredAtMillis)
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var selectedAccountId by remember(editingEvent) {
        mutableStateOf(
            editingEvent?.let { event ->
                val selfId = event.selfParticipant?.id
                event.payments.firstOrNull {
                    it.paymentAccountId != null &&
                        (it.fromParticipantId == selfId || it.toParticipantId == selfId)
                }?.paymentAccountId
                    ?: event.transactions.firstOrNull { it.eventItemId != null }?.paymentAccountId
            }
                ?: seed.accountId
                ?: state.lastPaymentAccountId?.takeIf { id -> state.paymentAccounts.any { it.id == id } }
                ?: state.paymentAccounts.firstOrNull()?.id
        )
    }
    val selectedPlatformId = remember(editingEvent) {
        editingEvent?.let { event ->
            val selfId = event.selfParticipant?.id
            event.payments.firstOrNull {
                it.platformId != null && (it.fromParticipantId == selfId || it.toParticipantId == selfId)
            }?.platformId
                ?: event.transactions.firstOrNull { it.eventItemId != null }?.platformId
        } ?: seed.platformId
    }
    val orderedAccounts = remember(state.paymentAccounts, selectedAccountId) {
        val selected = state.paymentAccounts.firstOrNull { it.id == selectedAccountId }
        if (selected != null) listOf(selected) + state.paymentAccounts.filter { it.id != selected.id }
        else state.paymentAccounts
    }
    var categoryPickerItemKey by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val sourceDraftId = remember(editingEvent) {
        if (editingEvent != null) null else UUID.randomUUID().toString()
    }

    fun refreshSharesForAllItems() {
        itemForms.indices.forEach { index ->
            val form = itemForms[index]
            if (form.sharesEdited) {
                val adjusted = form.shareTexts.toMutableList()
                while (adjusted.size < participants.size) adjusted.add("")
                while (adjusted.size > participants.size) adjusted.removeAt(adjusted.lastIndex)
                itemForms[index] = form.copy(shareTexts = adjusted)
            } else {
                itemForms[index] = form.copy(
                    shareTexts = equalShareTexts(form.totalText, participants.size),
                    sharesEdited = false
                )
            }
        }
    }

    fun updateItem(index: Int, transform: (EventItemForm) -> EventItemForm) {
        errorMessage = null
        if (index in itemForms.indices) itemForms[index] = transform(itemForms[index])
    }

    fun buildDraft(): EventDraft? {
        val trimmedTitle = eventTitle.trim()
        if (trimmedTitle.isBlank()) {
            errorMessage = "请填写活动名称"
            return null
        }
        val names = participants.map { it.name.trim() }
        if (names.any { it.isBlank() }) {
            errorMessage = "参与者姓名不能为空"
            return null
        }
        val draftParticipantIds = participants.map { it.id }.toSet()
        if (editingEvent != null) {
            val settlementParticipants = editingEvent.payments
                .filter { it.kind == EventPaymentKind.SETTLEMENT }
                .flatMap { listOfNotNull(it.fromParticipantId, it.toParticipantId) }
                .toSet()
            val blocked = editingEvent.participants.firstOrNull {
                it.id !in draftParticipantIds && it.id in settlementParticipants
            }
            if (blocked != null) {
                errorMessage = "参与者「${blocked.name}」已有结算流水，请先在活动详情撤销结算后再移除"
                return null
            }
        }
        val participantDrafts = names.mapIndexed { index, name ->
            EventParticipantDraft(
                name = name,
                personId = if (index == 0) null else participants[index].personId,
                isSelf = index == 0,
                id = participants[index].id
            )
        }
        val itemDrafts = mutableListOf<EventItemDraft>()
        itemForms.forEachIndexed { index, form ->
            val total = parseCentsOrNull(form.totalText)
            if (total == null || total <= 0L) {
                errorMessage = "第 ${index + 1} 个项目总额需为大于 0 且最多两位小数的数字"
                return null
            }
            val paid = form.paidText.trim().let { text ->
                if (text.isEmpty()) null else parseCentsOrNull(text)
            }
            if (form.paidText.isNotBlank() && (paid == null || paid <= 0L)) {
                errorMessage = "第 ${index + 1} 个项目的实际支付金额需为大于 0 的数字"
                return null
            }
            val shares = mutableListOf<Long>()
            form.shareTexts.forEach { text ->
                val share = if (text.isBlank()) 0L else parseCentsOrNull(text)
                if (share == null || share < 0L) {
                    errorMessage = "第 ${index + 1} 个项目的分摊金额格式不正确"
                    return null
                }
                shares += share
            }
            if (shares.size != participantDrafts.size) {
                errorMessage = "第 ${index + 1} 个项目的分摊人数与参与者不一致，请重新平均分摊"
                return null
            }
            val category = state.allCategories.firstOrNull { it.id == form.categoryId }
            val itemRootType = category?.rootType ?: RootType.EXPENSE
            itemDrafts += EventItemDraft(
                categoryId = form.categoryId,
                title = form.title.trim().ifBlank { eventCats.firstOrNull { it.id == form.categoryId }?.name ?: "项目 ${index + 1}" },
                totalCents = total,
                payerIndex = form.payerIndex.coerceIn(0, participantDrafts.lastIndex),
                shares = shares,
                note = form.note.trim(),
                id = form.id,
                rootType = itemRootType,
                paidCents = if (paymentForms.isEmpty()) paid else null
            )
        }
        val paymentDrafts = mutableListOf<EventPaymentDraft>()
        paymentForms.forEachIndexed { index, form ->
            val amount = parseCentsOrNull(form.amountText)
            if (amount == null || amount <= 0L) {
                errorMessage = "第 ${index + 1} 笔资金流水金额需为大于 0 的数字"
                return null
            }
            paymentDrafts += EventPaymentDraft(
                kind = EventPaymentKind.ADVANCE,
                fromIndex = form.payerIndex.coerceIn(0, participantDrafts.lastIndex),
                amountCents = amount,
                paymentAccountId = selectedAccountId,
                occurredAtMillis = occurredAtMillis,
                note = form.note.trim()
            )
        }
        val draft = EventDraft(
            id = editingEvent?.event?.id ?: 0L,
            sourceDraftId = sourceDraftId,
            title = trimmedTitle,
            occurredAtMillis = occurredAtMillis,
            note = eventNote.trim(),
            ledgerIds = editingEvent?.ledgers?.map { it.id } ?: seed.ledgerIds,
            attachmentPaths = if (editingEvent != null) emptyList() else seed.attachmentPaths,
            participants = participantDrafts,
            items = itemDrafts,
            payments = paymentDrafts,
            selfPaymentAccountId = selectedAccountId,
            selfPlatformId = selectedPlatformId
        )
        val validationError = EventAccounting.validateDraft(draft)
        if (validationError != null) {
            errorMessage = validationError
            return null
        }
        errorMessage = null
        return draft
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (editingEvent != null) "编辑活动" else "活动分账",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "填写金额，选付款人",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                        enabled = !saving,
                        onClick = {
                            val draft = buildDraft() ?: return@Button
                            saving = true
                            onSave(draft) { ok ->
                                saving = false
                                if (ok) onDismiss()
                            }
                        }
                    ) {
                        Text(
                            when {
                                saving -> "保存中…"
                                editingEvent != null -> "保存修改"
                                else -> "保存活动"
                            }
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder)

                errorMessage?.let { message ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
                    ) {
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        TuanJiCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = eventTitle,
                                    onValueChange = {
                                        errorMessage = null
                                        eventTitle = it.take(30)
                                    },
                                    label = { Text("活动名称") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = { showDatePicker = true }) {
                                        Text(
                                            "${FormatUtils.formatFullDate(occurredAtMillis)} ${FormatUtils.formatTimeOnly(occurredAtMillis)}"
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text("活动发生时间", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedTextField(
                                    value = eventNote,
                                    onValueChange = { eventNote = it.take(200) },
                                    label = { Text("活动备注（可选）") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    item {
                        TuanJiCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("参与者", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                participants.forEachIndexed { index, participant ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (index == 0) {
                                            Surface(
                                                shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            ) {
                                                Text(
                                                    "我（记账人）",
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        } else {
                                            OutlinedTextField(
                                                value = participant.name,
                                                onValueChange = { newName ->
                                                    errorMessage = null
                                                    participants[index] = participant.copy(name = newName.take(12))
                                                },
                                                label = { Text("同行人 $index") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            val linkedPerson = participant.personId
                                                ?.let { pid -> state.people.firstOrNull { it.id == pid } }
                                            TextButton(
                                                onClick = { personPickerIndex = index },
                                                contentPadding = PaddingValues(horizontal = 4.dp)
                                            ) {
                                                Text(linkedPerson?.name ?: "关联人", maxLines = 1)
                                            }
                                            if (participants.size > 1) {
                                                TextButton(onClick = {
                                                    val removedIndex = index
                                                    participants.removeAt(index)
                                                    itemForms.indices.forEach { itemIndex ->
                                                        val form = itemForms[itemIndex]
                                                        val nextPayer = when {
                                                            form.payerIndex == removedIndex -> 0
                                                            form.payerIndex > removedIndex -> form.payerIndex - 1
                                                            else -> form.payerIndex
                                                        }
                                                        val adjustedShares = if (form.sharesEdited) {
                                                            form.shareTexts.toMutableList().also { shares ->
                                                                if (removedIndex in shares.indices) shares.removeAt(removedIndex)
                                                            }
                                                        } else form.shareTexts
                                                        itemForms[itemIndex] = form.copy(
                                                            payerIndex = nextPayer,
                                                            shareTexts = adjustedShares
                                                        )
                                                    }
                                                    for (pIdx in paymentForms.indices) {
                                                        val pf = paymentForms[pIdx]
                                                        val next = when {
                                                            pf.payerIndex == removedIndex -> 0
                                                            pf.payerIndex > removedIndex -> pf.payerIndex - 1
                                                            else -> pf.payerIndex
                                                        }
                                                        paymentForms[pIdx] = pf.copy(payerIndex = next)
                                                    }
                                                    if (personPickerIndex == removedIndex) personPickerIndex = null
                                                    refreshSharesForAllItems()
                                                }) { Text("移除") }
                                            }
                                        }
                                    }
                                }
                                if (participants.size < EventSplitCalculator.MAX_PARTICIPANTS) {
                                    OutlinedButton(
                                        shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                                        onClick = {
                                            participants.add(EventParticipantForm(name = "同行人${participants.size}"))
                                            refreshSharesForAllItems()
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("添加同行人")
                                    }
                                }
                                Text(
                                    "人数变化会按平均分摊重算未保存项目的分摊，可在项目里手动改金额。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    item {
                        TuanJiCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("我的实付/结算账户", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (state.paymentAccounts.isEmpty()) {
                                    Text("未配置支付账户：保存后实际流水将不带账户，可稍后在账户管理添加。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(orderedAccounts, key = { it.id }) { acc ->
                                            TuanJiFilterChip(
                                                selected = selectedAccountId == acc.id,
                                                onClick = { selectedAccountId = acc.id },
                                                label = { Text(acc.name, maxLines = 1) }
                                            )
                                        }
                                    }
                                }
                                Text(
                                    "用于本人垫付和之后结算的渠道流水；垫付/结算流水归入「不计收支」，可在对应账户渠道里对账。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    itemsIndexed(itemForms, key = { _, form -> form.key }) { index, form ->
                        TuanJiCard(contentPadding = PaddingValues(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("项目 ${index + 1}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    if (itemForms.size > 1) {
                                        TextButton(onClick = { itemForms.removeAt(index) }) {
                                            Text("删除项目", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = form.title,
                                    onValueChange = { value -> updateItem(index) { it.copy(title = value.take(20)) } },
                                    label = { Text("项目名称（如餐饮/打车）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "项目分类",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(eventCats, key = { it.id }) { cat ->
                                            TuanJiFilterChip(
                                                selected = form.categoryId == cat.id,
                                                onClick = { updateItem(index) { it.copy(categoryId = cat.id) } },
                                                label = {
                                                    Text(
                                                        if (cat.rootType == RootType.INCOME) "${cat.name}（收入）" else cat.name,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = form.totalText,
                                    onValueChange = { newText ->
                                        val filtered = newText.filter { ch -> ch.isDigit() || ch == '.' }.take(12)
                                        updateItem(index) { current ->
                                            val nextShares = if (!current.sharesEdited) {
                                                equalShareTexts(filtered, participants.size)
                                            } else {
                                                current.shareTexts
                                            }
                                            current.copy(totalText = filtered, shareTexts = nextShares)
                                        }
                                    },
                                    label = { Text("项目总额（元）") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                val isIncomeItem = state.allCategories.firstOrNull { it.id == form.categoryId }?.rootType == RootType.INCOME
                                if (paymentForms.isEmpty()) {
                                    OutlinedTextField(
                                        value = form.paidText,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        onValueChange = { newText ->
                                            val filtered = newText.filter { ch -> ch.isDigit() || ch == '.' }.take(12)
                                            updateItem(index) { it.copy(paidText = filtered) }
                                        },
                                        label = {
                                            Text(
                                                if (isIncomeItem) "实际到账（可选，默认=项目总额；券/优惠后到账可改）"
                                                else "实际支付（可选，默认=项目总额；券/优惠后实付可改）"
                                            )
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Text(
                                    if (isIncomeItem) "谁收款/代收了这个项目" else "谁垫付/实付了这个项目",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    participants.forEachIndexed { pIndex, participant ->
                                        TuanJiFilterChip(
                                            selected = form.payerIndex == pIndex,
                                            onClick = { updateItem(index) { it.copy(payerIndex = pIndex) } },
                                            label = { Text(if (pIndex == 0) "我" else participant.name.ifBlank { "同行人$pIndex" }, maxLines = 1) }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("每人分摊", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(onClick = {
                                        updateItem(index) {
                                            it.copy(
                                                shareTexts = equalShareTexts(it.totalText, participants.size),
                                                sharesEdited = false
                                            )
                                        }
                                    }) { Text("平均分摊") }
                                }
                                participants.forEachIndexed { pIndex, participant ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            if (pIndex == 0) "我" else participant.name.ifBlank { "同行人$pIndex" },
                                            modifier = Modifier.width(74.dp),
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        OutlinedTextField(
                                            value = form.shareTexts.getOrElse(pIndex) { "" },
                                            onValueChange = { newText ->
                                                val filtered = newText.filter { ch -> ch.isDigit() || ch == '.' }.take(12)
                                                updateItem(index) { current ->
                                                    val mutable = current.shareTexts.toMutableList()
                                                    while (mutable.size < participants.size) mutable.add("")
                                                    mutable[pIndex] = filtered
                                                    current.copy(shareTexts = mutable, sharesEdited = true)
                                                }
                                            },
                                            singleLine = true,
                                            label = { Text("金额（元）") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                val parsedShares = form.shareTexts.map { if (it.isBlank()) 0L else parseCentsOrNull(it) }
                                val sumShares = parsedShares.sumOf { it ?: 0L }
                                val totalCents = parseCentsOrNull(form.totalText)
                                val shareText = when {
                                    parsedShares.any { it == null } -> "分摊金额格式不正确"
                                    totalCents == null || totalCents <= 0L -> "请输入项目总额"
                                    sumShares != totalCents -> "分摊合计 ${FormatUtils.formatPlainYuan(sumShares)} 元 ≠ 项目总额 ${FormatUtils.formatPlainYuan(totalCents)} 元"
                                    else -> "分摊合计 ${FormatUtils.formatPlainYuan(sumShares)} 元，与项目总额一致"
                                }
                                Text(
                                    shareText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (totalCents != null && totalCents > 0L && parsedShares.none { it == null } && sumShares == totalCents) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                                OutlinedTextField(
                                    value = form.note,
                                    onValueChange = { value -> updateItem(index) { it.copy(note = value.take(120)) } },
                                    label = { Text("项目备注（如 252 元券 + 额外付 32 元）") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    item {
                        OutlinedButton(
                            shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                            onClick = {
                                itemForms.add(
                                    EventItemForm(
                                        title = "项目 ${itemForms.size + 1}",
                                        categoryId = pendingExpenseId,
                                        shareTexts = List(participants.size) { "" }
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("添加项目")
                        }
                    }

                    item {
                        TuanJiCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("自定义资金流水（可选）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "不填时按每个项目的付款人与实际支付金额自动生成；添加后覆盖自动生成，可登记多笔付款，或把多个项目合并成一笔支付。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                paymentForms.forEachIndexed { pIndex, pf ->
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            participants.forEachIndexed { payerIdx, participant ->
                                                TuanJiFilterChip(
                                                    selected = pf.payerIndex == payerIdx,
                                                    onClick = { paymentForms[pIndex] = pf.copy(payerIndex = payerIdx) },
                                                    label = { Text(if (payerIdx == 0) "我" else participant.name.ifBlank { "同行人$payerIdx" }, maxLines = 1) }
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedTextField(
                                                value = pf.amountText,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                onValueChange = { text ->
                                                    errorMessage = null
                                                    paymentForms[pIndex] = pf.copy(
                                                        amountText = text.filter { ch -> ch.isDigit() || ch == '.' }.take(12)
                                                    )
                                                },
                                                label = { Text("支付金额（元）") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { paymentForms.removeAt(pIndex) }) {
                                                Text("删除", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                        OutlinedTextField(
                                            value = pf.note,
                                            onValueChange = { text -> paymentForms[pIndex] = pf.copy(note = text.take(80)) },
                                            label = { Text("备注（可选）") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                OutlinedButton(
                                    shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                                    onClick = { paymentForms.add(EventPaymentForm(payerIndex = 0)) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("添加资金流水/合并支付")
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            "保存后会为每个项目记录分项入账流水（按分类决定支出或收入）；垫付/实付与结算流水归入不计收支，可在活动详情里看明细、结清挂账或放弃未结清往来后删除。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                }
            }
        }
    }

    if (showDatePicker) {
        TuanJiAlertDialog(
            onDismissRequest = { showDatePicker = false },
            title = { Text("选择活动日期") },
            text = {
                TuanJiDateSelectorRow(
                    label = "活动日期",
                    selectedMillis = occurredAtMillis,
                    onDateMillisChanged = { occurredAtMillis = it }
                )
            },
            confirmButton = {
                Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = { showDatePicker = false }) { Text("确定") }
            }
        )
    }

    personPickerIndex?.let { targetIndex ->
        val activePeople = state.people
            .filter { !it.isArchived && it.parentId != null }
            .sortedBy { it.name }
        TuanJiAlertDialog(
            onDismissRequest = { personPickerIndex = null },
            title = { Text("关联已有记账对象 · ${participants.getOrNull(targetIndex)?.name.orEmpty()}") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    item {
                        TextButton(onClick = {
                            participants.getOrNull(targetIndex)?.let { p ->
                                participants[targetIndex] = p.copy(personId = null)
                            }
                            personPickerIndex = null
                        }, modifier = Modifier.fillMaxWidth()) { Text("不关联（仅保留文本姓名）") }
                    }
                    items(activePeople, key = { "person_pick_${it.id}" }) { person ->
                        TextButton(
                            onClick = {
                                participants.getOrNull(targetIndex)?.let { p ->
                                    participants[targetIndex] = p.copy(personId = person.id)
                                }
                                personPickerIndex = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(person.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { personPickerIndex = null }) { Text("关闭") }
            }
        )
    }
}

@Composable
fun EventDetailSheet(
    state: TuanJiUiState,
    event: EventWithDetails,
    balances: List<EventBalance>,
    onDismiss: () -> Unit,
    onEdit: () -> Unit = {},
    onDelete: (Long, Boolean) -> Unit,
    onSettle: (EventBalance, Long, Long, Long, Long?, String) -> Unit,
    onVoidSettlement: (Long) -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 760.dp)
                    .clickable(enabled = false) {},
                shape = RoundedCornerShape(topStart = LocalTuanJiDesign.current.dialogCorner, topEnd = LocalTuanJiDesign.current.dialogCorner),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭")
                        }
                        Text("活动详情", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Group, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    EventDetailContent(
                        state = state,
                        event = event,
                        balances = balances,
                        onEdit = {
                            onDismiss()
                            onEdit()
                        },
                        onDelete = { eventId, waive ->
                            onDelete(eventId, waive)
                            onDismiss()
                        },
                        onSettle = onSettle,
                        onVoidSettlement = onVoidSettlement,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }
        }
    }
}

@Composable
fun EventDetailContent(
    state: TuanJiUiState,
    event: EventWithDetails,
    balances: List<EventBalance>,
    onDelete: (Long, Boolean) -> Unit,
    onSettle: (EventBalance, Long, Long, Long, Long?, String) -> Unit,
    modifier: Modifier = Modifier,
    showDeleteAction: Boolean = true,
    onEdit: (() -> Unit)? = null,
    onVoidSettlement: ((Long) -> Unit)? = null
) {
    val ext = LocalTuanJiColors.current
    val catMap = remember(state.allCategories) { state.allCategories.associateBy { it.id } }
    val accMap = remember(state.allPaymentAccounts) { state.allPaymentAccounts.associateBy { it.id } }
    val platMap = remember(state.allPlatforms) { state.allPlatforms.associateBy { it.id } }
    val participantMap = remember(event.participants) { event.participants.associateBy { it.id } }
    val self = event.selfParticipant
    val selfExpense = EventAccounting.selfExpenseCents(event)
    val selfIncome = EventAccounting.selfIncomeCents(event)
    val openBalanceCount = balances.count { it.openCents > 0L }
    var settlingBalance by remember { mutableStateOf<EventBalance?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingVoidSettlementId by remember { mutableStateOf<Long?>(null) }

    Column(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(event.event.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        FormatUtils.formatDateTime(event.event.occurredAtMillis),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        financialAmount(if (selfIncome > 0L) {
                            "本人支出 ${FormatUtils.formatYuan(selfExpense)} · 本人收入 ${FormatUtils.formatYuan(selfIncome)}"
                        } else {
                            "本人支出 ${FormatUtils.formatYuan(selfExpense)}"
                        }),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = ext.expenseColor
                    )
                    if (event.event.note.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(event.event.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (event.ledgers.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "账本：${event.ledgers.joinToString(" · ") { it.name }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (onEdit != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = onEdit) { Text("编辑活动") }
                    }
                }
            }

            item {
                TuanJiCard(contentPadding = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("参与者", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            event.orderedParticipants.forEach { p ->
                                TuanJiTag(
                                    if (p.isSelf) "我" else p.name,
                                    if (p.isSelf) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    if (p.isSelf) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                TuanJiCard(contentPadding = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("项目与分摊", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        event.orderedItems.forEach { item ->
                            val cat = catMap[item.categoryId]
                            val payer = participantMap[item.payerParticipantId]
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CartoonIconBadge(cat?.iconKey ?: "other", cat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 30.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            financialAmount("${cat?.name ?: "待分类"} · 项目总额 ${FormatUtils.formatYuan(item.totalCents)} · ${if (payer?.isSelf == true) "我" else payer?.name ?: "未知"}${if (item.rootType == RootType.INCOME) "代收/收款" else "垫付/实付"}"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (item.note.isNotBlank()) {
                                    Text("明细：${item.note}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                event.orderedParticipants.forEach { p ->
                                    val share = EventAccounting.participantShareCents(event, item.id, p.id)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            if (p.isSelf) "我（本人份额）" else p.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (p.isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(financialAmount(FormatUtils.formatYuan(share)), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                TuanJiCard(contentPadding = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("实付与代垫流水", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        event.payments.sortedBy { it.id }.forEach { payment ->
                            val from = participantMap[payment.fromParticipantId]
                            val to = payment.toParticipantId?.let { participantMap[it] }
                            val linkedTx = payment.linkedTransactionId?.let { id -> event.transactions.firstOrNull { it.id == id } }
                            val title = when (payment.kind) {
                                EventPaymentKind.ADVANCE -> "${if (from?.isSelf == true) "我" else from?.name ?: "?"} 垫付/收款 ${FormatUtils.formatYuan(payment.amountCents)}"
                                EventPaymentKind.SETTLEMENT -> "${if (from?.isSelf == true) "我" else from?.name ?: "?"} → ${if (to?.isSelf == true) "我" else to?.name ?: "?"} ${FormatUtils.formatYuan(payment.amountCents)}"
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(payment.kind.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        if (payment.kind == EventPaymentKind.SETTLEMENT && onVoidSettlement != null) {
                                            TextButton(
                                                onClick = { pendingVoidSettlementId = payment.id },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text("撤销结算", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                                val meta = buildList {
                                    add(FormatUtils.formatDateTime(payment.occurredAtMillis))
                                    payment.paymentAccountId?.let { accMap[it]?.name }?.let { add(it) }
                                    payment.platformId?.let { platMap[it]?.name }?.let { add(it) }
                                    if (linkedTx != null) add("已入账 · 不计收支") else if (payment.kind == EventPaymentKind.ADVANCE) add("代垫记录")
                                }.joinToString(" · ")
                                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (payment.note.isNotBlank()) {
                                    Text(payment.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            if (balances.isNotEmpty()) {
                item {
                    TuanJiCard(contentPadding = PaddingValues(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("往来挂账", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            balances.forEach { balance ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${balance.direction.label} · ${balance.participantName}",
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(balance.status.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(
                                        financialAmount("${balance.direction.label} ${FormatUtils.formatYuan(balance.originalCents)} · 已结 ${FormatUtils.formatYuan(balance.settledCents)} · 未结 ${FormatUtils.formatYuan(balance.openCents)}"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (balance.openCents > 0L && self != null) {
                                        OutlinedButton(
                                            shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                                            onClick = { settlingBalance = balance },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                if (balance.direction == EventBalanceDirection.PAYABLE) "登记付款/结清" else "登记回款/结清"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showDeleteAction) {
                item {
                    OutlinedButton(
                        shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("删除整个活动", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    settlingBalance?.let { balance ->
        EventSettleDialog(
            state = state,
            balance = balance,
            onDismiss = { settlingBalance = null },
            onConfirm = { amountCents, accountId, occurredAtMillis, platformId, note ->
                onSettle(balance, amountCents, accountId, occurredAtMillis, platformId, note)
                settlingBalance = null
            }
        )
    }

    if (showDeleteConfirm) {
        TuanJiConfirmDialog(
            title = if (openBalanceCount > 0) "放弃未结清往来并删除活动？" else "删除整个活动？",
            message = if (openBalanceCount > 0) {
                "该活动还有 $openBalanceCount 笔未结清往来。继续将放弃这些往来并与活动一起移入回收站 30 天，确认放弃并删除吗？"
            } else {
                "将删除「${event.event.title}」及其全部分项、实付/结算流水，并移入回收站 30 天。"
            },
            confirmText = if (openBalanceCount > 0) "放弃往来并删除" else "删除活动",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                onDelete(event.event.id, openBalanceCount > 0)
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    pendingVoidSettlementId?.let { paymentId ->
        TuanJiConfirmDialog(
            title = "撤销这笔结算？",
            message = "将删除该笔结算记录及其不计收支流水，往来会按当前项目分摊重新计算，确认撤销吗？",
            confirmText = "撤销结算",
            isDestructive = true,
            onConfirm = {
                pendingVoidSettlementId = null
                onVoidSettlement?.invoke(paymentId)
            },
            onDismiss = { pendingVoidSettlementId = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventSettleDialog(
    state: TuanJiUiState,
    balance: EventBalance,
    onDismiss: () -> Unit,
    onConfirm: (amountCents: Long, accountId: Long, occurredAtMillis: Long, platformId: Long?, note: String) -> Unit
) {
    val fromSelf = balance.direction == EventBalanceDirection.PAYABLE
    var amountText by remember(balance.participantId, balance.eventId, balance.openCents) {
        mutableStateOf(FormatUtils.formatPlainYuan(balance.openCents))
    }
    var occurredAtMillis by remember(balance.eventId) { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var selectedAccountId by remember {
        mutableStateOf(
            state.lastPaymentAccountId?.takeIf { id -> state.paymentAccounts.any { it.id == id } }
                ?: state.paymentAccounts.firstOrNull()?.id
        )
    }
    var note by remember { mutableStateOf("") }
    val orderedAccounts = remember(state.paymentAccounts, selectedAccountId) {
        val selected = state.paymentAccounts.firstOrNull { it.id == selectedAccountId }
        if (selected != null) listOf(selected) + state.paymentAccounts.filter { it.id != selected.id }
        else state.paymentAccounts
    }
    val cents = parseCentsOrNull(amountText)
    val validationError = when {
        cents == null || cents <= 0L -> "请输入大于 0 的金额"
        else -> EventAccounting.validateSettlement(balance, cents, fromSelf)
    }
    val actionLabel = if (fromSelf) "付款" else "回款"

    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("登记$actionLabel · ${balance.participantName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    financialAmount("活动：${balance.eventTitle}\n${balance.direction.label} ${FormatUtils.formatYuan(balance.originalCents)} · 未结 ${FormatUtils.formatYuan(balance.openCents)}"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { newValue ->
                        amountText = newValue.filter { it.isDigit() || it == '.' }.take(12)
                    },
                    label = { Text("$actionLabel 金额（元）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("日期：${FormatUtils.formatFullDate(occurredAtMillis)}")
                }
                if (state.paymentAccounts.isNotEmpty()) {
                    Text(if (fromSelf) "付款账户" else "到账账户", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(orderedAccounts, key = { it.id }) { acc ->
                            TuanJiFilterChip(
                                selected = selectedAccountId == acc.id,
                                onClick = { selectedAccountId = acc.id },
                                label = { Text(acc.name, maxLines = 1) }
                            )
                        }
                    }
                } else {
                    Text("请先在账户管理添加支付账户", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(80) },
                    label = { Text("备注（可选，如微信群收款）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "登记后生成不计收支流水，不重复计入支出/收入，并冲减对应${balance.direction.label}。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val shownError = validationError
                if (shownError != null) {
                    Text(shownError, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                enabled = validationError == null && selectedAccountId != null,
                onClick = {
                    val accountId = selectedAccountId ?: return@Button
                    val amount = cents ?: return@Button
                    onConfirm(amount, accountId, occurredAtMillis, null, note.trim())
                }
            ) { Text("登记$actionLabel") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    if (showDatePicker) {
        TuanJiAlertDialog(
            onDismissRequest = { showDatePicker = false },
            title = { Text("选择$actionLabel 日期") },
            text = {
                TuanJiDateSelectorRow(
                    label = "$actionLabel 日期",
                    selectedMillis = occurredAtMillis,
                    onDateMillisChanged = { occurredAtMillis = it }
                )
            },
            confirmButton = {
                Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = { showDatePicker = false }) { Text("确定") }
            }
        )
    }
}

@Composable
fun EventBalancesDialog(
    state: TuanJiUiState,
    onSaveEvent: (EventDraft, (Boolean) -> Unit) -> Unit,
    onSettle: (EventBalance, Long, Long, Long, Long?, String) -> Unit,
    onDismiss: () -> Unit
) {
    val open = state.eventBalances.filter { it.openCents > 0L }
        .sortedWith(compareBy<EventBalance> { it.direction != EventBalanceDirection.RECEIVABLE }.thenByDescending { it.occurredAtMillis })
    val closed = state.eventBalances.filter { it.openCents <= 0L }.take(8)
    var settling by remember { mutableStateOf<EventBalance?>(null) }
    var newEvent by remember { mutableStateOf<EventEditorSeed?>(null) }

    SettingsScaffold(
        title = "AA 往来",
        subtitle = "查看谁该付给谁，结算时不重复计算收支",
        onBack = onDismiss,
        scrollable = false,
        actions = {
            Box(Modifier.padding(end = 10.dp)) {
                com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                    text = "发起分账",
                    onClick = {
                        val ledger = state.ledgers.firstOrNull { it.isDefault } ?: state.ledgers.firstOrNull()
                        newEvent = EventEditorSeed(ledgerIds = listOfNotNull(ledger?.id))
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    horizontalPadding = 12.dp,
                    verticalPadding = 7.dp
                )
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (open.isEmpty()) {
                item {
                    TuanJiCard(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (closed.isEmpty()) "暂无待收或待付款项。聚餐或出游时记下分摊明细，即可自动跟踪结算进度。"
                            else "所有往来都已结清。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(open, key = { "${it.eventId}_${it.participantId}" }) { balance ->
                TuanJiCard(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                "${balance.direction.label} · ${balance.participantName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                balance.eventTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                financialAmount("${balance.direction.label} ${FormatUtils.formatYuan(balance.originalCents)} · 已结 ${FormatUtils.formatYuan(balance.settledCents)} · 未结 ${FormatUtils.formatYuan(balance.openCents)}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                            text = if (balance.direction == EventBalanceDirection.PAYABLE) "登记付款" else "登记回款",
                            onClick = { settling = balance },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            horizontalPadding = 12.dp,
                            verticalPadding = 8.dp
                        )
                    }
                }
            }
            if (closed.isNotEmpty()) {
                item {
                    Text(
                        "已结清",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(closed, key = { "closed_${it.eventId}_${it.participantId}" }) { balance ->
                    TuanJiCard(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${balance.direction.label} · ${balance.participantName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    financialAmount("${balance.eventTitle} · 共 ${FormatUtils.formatYuan(balance.originalCents)}"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TuanJiTag(
                                text = balance.status.label,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                compact = true
                            )
                        }
                    }
                }
            }
        }
    }

    newEvent?.let { seed ->
        EventEditorDialog(
            state = state,
            seed = seed,
            onDismiss = { newEvent = null },
            onSave = onSaveEvent
        )
    }

    settling?.let { balance ->
        EventSettleDialog(
            state = state,
            balance = balance,
            onDismiss = { settling = null },
            onConfirm = { amountCents, accountId, occurredAtMillis, platformId, note ->
                onSettle(balance, amountCents, accountId, occurredAtMillis, platformId, note)
                settling = null
            }
        )
    }
}
