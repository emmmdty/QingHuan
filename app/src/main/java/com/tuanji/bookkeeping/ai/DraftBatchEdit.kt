package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.BatchEditPlan
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.core.model.MoneyParseResult
import java.text.Normalizer
import java.util.Locale

private const val SEPARATOR_CHARS = "，,。；;！!？?、"
private const val MAX_AMOUNT_CENTS = MoneyParser.MAX_CENTS

private const val ARABIC_NUMBER_PATTERN = "[0-9]+"
private const val CHINESE_NUMBER_PATTERN = "[零〇一二两三四五六七八九十百千万亿]+"
private const val CHINESE_NUMBER_CHARS = "零〇一二两三四五六七八九十百千万亿"
private val ORDINAL_NUMBER_PATTERN = "(?:$ARABIC_NUMBER_PATTERN|$CHINESE_NUMBER_PATTERN)"
private val TARGET_PATTERN =
    "(?:最后(?:一|1)?笔|倒数第\\s*$ORDINAL_NUMBER_PATTERN\\s*笔|第\\s*$ORDINAL_NUMBER_PATTERN\\s*笔)"

private const val BOUNDARY_PATTERN = "(?=\$|[\\s，,。；;！!？?、])"
private const val MODAL_PATTERN = "(?:吧|啊|呀|哦|呗)?"
private const val FIELD_PATTERN = "金额|付款账户|支付账户|账户|付款方式|支付方式"
private const val EDIT_VERB_PATTERN = "改成|改为|换成|换到|改到|设为|设置为|用|走"
private const val CANCEL_VERB_PATTERN = "删掉|删除(?:掉)?|删了|删去|去掉|去除|取消(?:掉)?|不要(?:了)?|作废|撤销"
private const val ARABIC_AMOUNT_PATTERN = "(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]{1,2})?"
private const val CHINESE_AMOUNT_PATTERN = "[零〇一二两三四五六七八九十百千万亿]+(?:点[零〇一二两三四五六七八九]{1,2})?"
private val AMOUNT_PATTERN = "(?:$ARABIC_AMOUNT_PATTERN|$CHINESE_AMOUNT_PATTERN)"
private const val MONEY_UNIT_PATTERN = "(?:块钱|块|元|圆)"
private val AMOUNT_LIKE_VALUE = Regex("^[+-]?(?:[0-9][0-9,.]*|[零〇一二两三四五六七八九十百千万亿点]+)(?:元|块钱|块|圆)?$")

private val CONFIRM_FIRST = Regex(
    "^\\s*(?:把|将)?\\s*(?:剩下的?|剩余的?|其余的?|其他的?|别的)(?:那|这|几)?(?:笔)?\\s*" +
        "(?:都|全部|全|均|一并)?\\s*(?:确认|入账|记账)(?:一下)?(?:入账|记账)?\\s*" +
        "$MODAL_PATTERN$BOUNDARY_PATTERN"
)
private val CONFIRM_REVERSE = Regex(
    "^\\s*(?:确认|入账|记账)\\s*(?:一下)?\\s*(?:剩下的?|剩余的?|其余的?|其他的?|别的)(?:那|这|几)?(?:笔)?\\s*" +
        "$MODAL_PATTERN$BOUNDARY_PATTERN"
)
private val CANCEL_TARGET_FIRST = Regex(
    "^\\s*(?:把|将)?\\s*(?<target>$TARGET_PATTERN)\\s*(?:这笔|那笔)?\\s*(?:给\\s*)?(?<verb>$CANCEL_VERB_PATTERN)" +
        "(?:了)?\\s*$MODAL_PATTERN$BOUNDARY_PATTERN"
)
private val CANCEL_VERB_FIRST = Regex(
    "^\\s*(?:把|将)?\\s*(?<verb>$CANCEL_VERB_PATTERN)\\s*(?<target>$TARGET_PATTERN)\\s*(?:了)?\\s*" +
        "$MODAL_PATTERN$BOUNDARY_PATTERN"
)
private val EDIT_AMOUNT = Regex(
    "^\\s*(?:把|将)?\\s*(?<target>$TARGET_PATTERN)\\s*(?:的\\s*)?(?<field>$FIELD_PATTERN)?\\s*" +
        "(?:[，,]\\s*)?(?<verb>$EDIT_VERB_PATTERN)\\s*(?<amount>$AMOUNT_PATTERN)\\s*$MONEY_UNIT_PATTERN\\s*" +
        "$MODAL_PATTERN$BOUNDARY_PATTERN"
)
private val EDIT_ACCOUNT = Regex(
    "^\\s*(?:把|将)?\\s*(?<target>$TARGET_PATTERN)\\s*(?:的\\s*)?(?<field>$FIELD_PATTERN)?\\s*" +
        "(?:[，,]\\s*)?(?<verb>$EDIT_VERB_PATTERN)\\s*(?<value>[^\\s，,。；;！!？?、]+?)\\s*" +
        "$MODAL_PATTERN$BOUNDARY_PATTERN"
)

private val HARD_CONJUNCTIONS = Regex("然后|接着|并且|同时|另外|还有|以及")
private val THEN_BEFORE_COMMAND = Regex("再(?=\\s*(?:把|将|第|最后|倒数|剩下|剩余|其余|其他|别的|删|取消))")
private val TARGET_IN_TEXT = Regex(TARGET_PATTERN)
private val TARGET_BEFORE_ACTION = Regex(
    "(?:改|换|删|删掉|删除|删去|去掉|去除|取消|作废|撤销|不要)(?:掉|一下)?\\s*(?:把|将)?\\s*$"
)
private val CONFIRM_INTENT = Regex(
    "(?:剩下的?|剩余的?|其余的?|其他的?|别的).{0,6}(?:确认|入账)|" +
        "(?:确认|入账).{0,4}(?:剩下的?|剩余的?|其余的?|其他的?|别的)"
)
private val EDIT_CANCEL_INTENT_ANYWHERE = Regex(
    "(?:$TARGET_PATTERN|(?:前|后|最后|剩下|剩余|其余|其他|别的|全部|所有|这|那)?\\s*" +
        "(?:[一二两三四五六七八九十0-9]+|几)?\\s*笔)[^。；;！!？?\\n]{0,16}?" +
        "(?:改成|改为|换成|换到|改到|设为|设置为|删掉|删除|删去|去掉|去除|取消|作废|撤销|不要|改一下|换一下)"
)

private val ACCOUNT_SPACE = Regex("\\s+")
private val GENERIC_ACCOUNT_SUFFIX = Regex("^(?:支付|付款|账户|账号|卡|银行卡|信用卡|储蓄卡|借记卡|钱包)*$")
private val BANK_ALIAS_GROUPS = listOf(
    listOf("招商银行", "招行"),
    listOf("工商银行", "工行"),
    listOf("建设银行", "建行"),
    listOf("农业银行", "农行"),
    listOf("中国银行", "中行"),
    listOf("交通银行", "交行"),
    listOf("邮储银行", "邮政储蓄银行", "邮储"),
    listOf("浙江农商银行", "浙江农商")
)

private val KEEP_ROW = Regex("^\\s*(?<target>$TARGET_PATTERN)\\s*(?:保持不变|不变|不动)$MODAL_PATTERN$BOUNDARY_PATTERN")
private val SPOKEN_TENTHS = Regex("($CHINESE_NUMBER_PATTERN)块([零一二三四五六七八九])毛?$BOUNDARY_PATTERN")
private enum class CommandKind { EDIT, CANCEL, CONFIRM, KEEP }

private data class RawCommand(
    val kind: CommandKind,
    val target: String = "",
    val field: String? = null,
    val value: String = "",
    val amountValue: Boolean = false
)

private data class CommandMatch(val command: RawCommand, val consumed: Int)

private data class ParsedCommands(val commands: List<RawCommand>, val leftover: String?)

private sealed interface TargetResolution {
    data class Resolved(val index: Int, val ordinal: Int) : TargetResolution
    data class Rejected(val message: String) : TargetResolution
}

private sealed interface AccountLookup {
    data class Found(val account: PaymentAccountEntity) : AccountLookup
    data class Rejected(val message: String) : AccountLookup
}

/**
 * 纯函数：把“第二笔改成微信，最后一笔删掉，剩下的确认”这类中文批量指令解析成计划。
 *
 * - 序号始终按传入草稿列表的原始 1 起位置计算，已取消卡片仍占位、不重新编号；
 * - 有已保存草稿、序号越界、重复指定同一笔、账户歧义/不存在或任何未消费片段时整单拒绝，drafts 原样返回；
 * - 没有任何批量修改/确认意图时返回 null。
 */
internal fun planBatchEdit(
    text: String,
    drafts: List<AiTransactionDraft>,
    accounts: List<PaymentAccountEntity>
): BatchEditPlan? {
    val parsed = parseCommands(SPOKEN_TENTHS.replace(text) { "${it.groupValues[1]}点${it.groupValues[2]}元" })
    val leftover = parsed.leftover
    if (parsed.commands.isEmpty()) {
        return if (leftover != null && looksLikeBatchEditIntent(leftover)) {
            reject(
                drafts,
                "未能识别「${previewFragment(leftover)}」，请分开说明要改哪几笔。"
            )
        } else {
            null
        }
    }
    if (leftover != null) {
        return reject(drafts, "未能识别「${previewFragment(leftover)}」，未修改草稿。")
    }

    val savedIndex = drafts.indexOfFirst { it.saved }
    if (savedIndex >= 0) {
        return reject(drafts, "第${savedIndex + 1}笔已保存（已入账），这一组草稿不能批量修改，本次不执行。")
    }

    val updated = drafts.toMutableList()
    val touched = mutableMapOf<Int, Int>()
    val summaryEntries = mutableListOf<Pair<Int, String>>()
    var confirmRequested = false

    for (command in parsed.commands) {
        if (command.kind == CommandKind.CONFIRM) {
            confirmRequested = true
            continue
        }
        val resolved = when (val resolution = resolveTarget(command.target, drafts.size)) {
            is TargetResolution.Rejected -> return reject(drafts, resolution.message)
            is TargetResolution.Resolved -> resolution
        }
        if (touched.containsKey(resolved.index)) {
            return reject(drafts, "第${resolved.ordinal}笔被重复指定，本次不执行。")
        }
        val current = updated[resolved.index]
        if (current.cancelled) {
            return reject(drafts, "第${resolved.ordinal}笔已取消，不能再修改或取消，本次不执行。")
        }

        when (command.kind) {
            CommandKind.CANCEL -> {
                updated[resolved.index] = current.copy(cancelled = true, revision = current.revision + 1)
                summaryEntries.add(resolved.index to "第${resolved.ordinal}笔：取消（待确认 → 已取消）")
            }

            CommandKind.EDIT -> {
                val field = command.field
                val wantsAmount = field == "金额"
                val wantsAccount = !field.isNullOrBlank() && field != "金额"
                if (wantsAmount && !command.amountValue) {
                    return reject(
                        drafts,
                        "第${resolved.ordinal}笔指定修改金额，但「${command.value}」不是金额，请写成“改成X元”，本次不执行。"
                    )
                }
                if (wantsAccount && command.amountValue) {
                    return reject(
                        drafts,
                        "第${resolved.ordinal}笔指定修改${field}，但「${command.value}元」是金额，不是账户名，本次不执行。"
                    )
                }
                if (command.amountValue) {
                    val cents = parseAmountCents(command.value) ?: return reject(
                        drafts,
                        "第${resolved.ordinal}笔的金额「${command.value}元」无效：请输入大于 0、最多两位小数的金额，本次不执行。"
                    )
                    val newDraft = current.copy(amountYuan = cents / 100.0, revision = current.revision + 1, memoryBasis = emptyList())
                    updated[resolved.index] = newDraft
                    val before = formatYuanPlain(current.amountYuan)
                    val after = formatYuanPlain(newDraft.amountYuan)
                    val unchanged = if (before == after) "（不变）" else ""
                    summaryEntries.add(resolved.index to "第${resolved.ordinal}笔：金额 $before → $after$unchanged")
                } else {
                    if (AMOUNT_LIKE_VALUE.matches(command.value)) {
                        return reject(
                            drafts,
                            "第${resolved.ordinal}笔的金额「${command.value}」无效：请输入大于 0、最多两位小数且带“元”的金额，本次不执行。"
                        )
                    }
                    when (val lookup = resolveAccount(command.value, accounts)) {
                        is AccountLookup.Rejected -> return reject(
                            drafts,
                            "第${resolved.ordinal}笔：${lookup.message}"
                        )

                        is AccountLookup.Found -> {
                            val account = lookup.account
                            val newDraft = current.copy(
                                memoryBasis = emptyList(),
                                paymentAccountName = account.name,
                                paymentAccountId = account.id,
                                revision = current.revision + 1
                            )
                            updated[resolved.index] = newDraft
                            val before = current.paymentAccountName.ifBlank { "未指定" }
                            val unchanged = if (before == account.name && current.paymentAccountId == account.id) {
                                "（不变）"
                            } else {
                                ""
                            }
                            summaryEntries.add(
                                resolved.index to "第${resolved.ordinal}笔：付款账户 $before → ${account.name}$unchanged"
                            )
                        }
                    }
                }
            }

            CommandKind.CONFIRM, CommandKind.KEEP -> Unit
        }
        touched[resolved.index] = resolved.ordinal
    }

    if (parsed.commands.any { it.kind == CommandKind.KEEP } && (confirmRequested || summaryEntries.isEmpty())) {
        return reject(drafts, "请单独说明要修改的草稿，未改动或确认任何一笔。")
    }
    val summaryParts = summaryEntries.sortedBy { it.first }.map { it.second }.toMutableList()
    if (confirmRequested) {
        val remaining = mutableListOf<Int>()
        for (index in updated.indices) {
            val draft = updated[index]
            if (!draft.cancelled && !draft.saved) remaining.add(index + 1)
        }
        summaryParts.add(
            if (remaining.isEmpty()) {
                "确认剩余 0 笔（无）"
            } else {
                "确认剩余 ${remaining.size} 笔（第${remaining.joinToString("、")}笔）"
            }
        )
    }
    return BatchEditPlan(
        drafts = updated.toList(),
        confirm = confirmRequested,
        summary = summaryParts.joinToString("；"),
        error = null
    )
}

private fun reject(drafts: List<AiTransactionDraft>, reason: String): BatchEditPlan =
    BatchEditPlan(drafts = drafts, confirm = false, summary = "未执行：$reason", error = reason)

private fun normalizeConnectors(text: String): String {
    val withBreaks = HARD_CONJUNCTIONS.replace(text, "，")
    return THEN_BEFORE_COMMAND.replace(withBreaks, "，")
}

private fun skipSeparators(text: String, start: Int): Int {
    var index = start
    while (index < text.length) {
        val ch = text[index]
        if (!ch.isWhitespace() && SEPARATOR_CHARS.indexOf(ch) < 0) break
        index++
    }
    return index
}

private fun previewFragment(raw: String): String {
    val cleaned = raw.trim { it.isWhitespace() || SEPARATOR_CHARS.indexOf(it) >= 0 }
    val source = cleaned.ifEmpty { raw.trim() }
    return if (source.length <= 24) source else source.take(24) + "…"
}

private fun parseCommands(rawText: String): ParsedCommands {
    val text = normalizeConnectors(rawText)
    val commands = mutableListOf<RawCommand>()
    var index = 0
    while (true) {
        index = skipSeparators(text, index)
        if (index >= text.length) return ParsedCommands(commands, null)
        val rest = text.substring(index)
        val next = matchNextCommand(rest)
            ?: return ParsedCommands(commands, rest)
        commands.add(next.command)
        index += next.consumed
    }
}

private fun matchNextCommand(rest: String): CommandMatch? {
    KEEP_ROW.find(rest)?.let { match ->
        return CommandMatch(RawCommand(CommandKind.KEEP, target = match.groupValue("target")), match.value.length)
    }
    CONFIRM_FIRST.find(rest)?.let { match ->
        return CommandMatch(RawCommand(kind = CommandKind.CONFIRM), match.value.length)
    }
    CONFIRM_REVERSE.find(rest)?.let { match ->
        return CommandMatch(RawCommand(kind = CommandKind.CONFIRM), match.value.length)
    }
    CANCEL_TARGET_FIRST.find(rest)?.let { match ->
        return CommandMatch(
            RawCommand(
                kind = CommandKind.CANCEL,
                target = match.groupValue("target")
            ),
            match.value.length
        )
    }
    CANCEL_VERB_FIRST.find(rest)?.let { match ->
        return CommandMatch(
            RawCommand(
                kind = CommandKind.CANCEL,
                target = match.groupValue("target")
            ),
            match.value.length
        )
    }
    EDIT_AMOUNT.find(rest)?.let { match ->
        return CommandMatch(
            RawCommand(
                kind = CommandKind.EDIT,
                target = match.groupValue("target"),
                field = match.groups["field"]?.value?.takeIf { it.isNotBlank() },
                value = match.groupValue("amount"),
                amountValue = true
            ),
            match.value.length
        )
    }
    EDIT_ACCOUNT.find(rest)?.let { match ->
        return CommandMatch(
            RawCommand(
                kind = CommandKind.EDIT,
                target = match.groupValue("target"),
                field = match.groups["field"]?.value?.takeIf { it.isNotBlank() },
                value = match.groupValue("value"),
                amountValue = false
            ),
            match.value.length
        )
    }
    return null
}

private fun MatchResult.groupValue(name: String): String =
    groups[name]?.value.orEmpty()

private fun looksLikeBatchEditIntent(text: String): Boolean {
    if (CONFIRM_INTENT.containsMatchIn(text)) return true
    if (EDIT_CANCEL_INTENT_ANYWHERE.containsMatchIn(text)) return true
    for (target in TARGET_IN_TEXT.findAll(text)) {
        val before = text.substring(0, target.range.first).takeLast(12)
        if (TARGET_BEFORE_ACTION.containsMatchIn(before)) return true
    }
    return false
}

private fun resolveTarget(targetText: String, draftCount: Int): TargetResolution {
    val compact = targetText.filterNot { it.isWhitespace() }
    if (compact == "最后一笔" || compact == "最后1笔" || compact == "最后笔") {
        if (draftCount <= 0) return TargetResolution.Rejected("当前没有可修改的草稿，无法定位最后一笔。")
        val index = draftCount - 1
        return TargetResolution.Resolved(index, index + 1)
    }
    if (compact.startsWith("倒数第") && compact.endsWith("笔")) {
        val raw = compact.substring(3, compact.length - 1)
        val offset = parseOrdinalNumber(raw)
            ?: return TargetResolution.Rejected("无法识别序号「$compact」，本次不执行。")
        if (offset <= 0L) return TargetResolution.Rejected("序号必须从 1 开始（收到「$compact」），本次不执行。")
        if (offset > draftCount.toLong()) {
            return TargetResolution.Rejected("倒数第${offset}笔超出范围（当前共${draftCount}笔），本次不执行。")
        }
        val index = draftCount - offset.toInt()
        return TargetResolution.Resolved(index, index + 1)
    }
    if (compact.startsWith("第") && compact.endsWith("笔")) {
        val raw = compact.substring(1, compact.length - 1)
        val ordinal = parseOrdinalNumber(raw)
            ?: return TargetResolution.Rejected("无法识别序号「$compact」，本次不执行。")
        if (ordinal <= 0L) {
            return TargetResolution.Rejected("序号必须从 1 开始（收到「$compact」），本次不执行。")
        }
        if (ordinal > draftCount.toLong()) {
            return TargetResolution.Rejected("第${ordinal}笔超出范围（当前共${draftCount}笔），本次不执行。")
        }
        val index = ordinal.toInt() - 1
        return TargetResolution.Resolved(index, index + 1)
    }
    return TargetResolution.Rejected("无法识别序号「$compact」，本次不执行。")
}

private fun parseOrdinalNumber(raw: String): Long? = when {
    raw.isNotEmpty() && raw.all { it in '0'..'9' } -> raw.toLongOrNull()
    raw.isNotEmpty() && raw.all { it in CHINESE_NUMBER_CHARS } -> parseChineseInteger(raw)
    else -> null
}

private fun parseAmountCents(raw: String): Long? {
    val cleaned = raw.trim().replace(",", "")
    if (cleaned.isEmpty()) return null
    val isArabic = cleaned.all { it in '0'..'9' || it == '.' }
    return if (isArabic) parseArabicAmountCents(cleaned) else parseChineseAmountCents(cleaned)
}

private fun parseArabicAmountCents(raw: String): Long? =
    (MoneyParser.parseToCents(raw) as? MoneyParseResult.Ok)?.cents?.takeIf { it > 0L }

private fun parseChineseAmountCents(raw: String): Long? {
    val parts = raw.split('点')
    if (parts.size > 2) return null
    val integerPart = parseChineseInteger(parts[0]) ?: return null
    if (integerPart < 0L || integerPart > MAX_AMOUNT_CENTS / 100L) return null
    val fractionCents = if (parts.size == 1) {
        0L
    } else {
        val fraction = parts[1]
        if (fraction.isEmpty() || fraction.length > 2) return null
        var value = 0L
        for (ch in fraction) {
            val digit = chineseDigit(ch) ?: return null
            value = value * 10L + digit
        }
        if (fraction.length == 1) value *= 10L
        value
    }
    val cents = integerPart * 100L + fractionCents
    return cents.takeIf { it in 1L..MAX_AMOUNT_CENTS }
}

private fun chineseDigit(ch: Char): Long? = when (ch) {
    '零', '〇' -> 0L
    '一' -> 1L
    '二', '两' -> 2L
    '三' -> 3L
    '四' -> 4L
    '五' -> 5L
    '六' -> 6L
    '七' -> 7L
    '八' -> 8L
    '九' -> 9L
    else -> null
}

/** 解析“二十五、一百零五、两千零二十、十二万三千”等中文整数；格式不合法时返回 null。 */
private fun parseChineseInteger(raw: String): Long? {
    if (raw.isEmpty()) return null
    if (raw == "零" || raw == "〇") return 0L
    var total = 0L
    var section = 0L
    var pendingDigit = 0L
    var hasPendingDigit = false
    var lastSmallUnit = 10_000L
    try {
        for (index in raw.indices) {
            val ch = raw[index]
            if (ch == '零' || ch == '〇') {
                if (hasPendingDigit) return null
                val next = raw.getOrNull(index + 1) ?: return null
                if (next == '零' || next == '〇' || next == '十' || next == '百' || next == '千' ||
                    next == '万' || next == '亿'
                ) {
                    return null
                }
                continue
            }
            val digit = chineseDigit(ch)
            if (digit != null) {
                if (hasPendingDigit) return null
                pendingDigit = digit
                hasPendingDigit = true
                continue
            }
            val smallUnit = when (ch) {
                '十' -> 10L
                '百' -> 100L
                '千' -> 1000L
                else -> 0L
            }
            if (smallUnit > 0L) {
                if (!hasPendingDigit) {
                    if (smallUnit == 10L && section == 0L) {
                        pendingDigit = 1L
                        hasPendingDigit = true
                    } else {
                        return null
                    }
                }
                if (smallUnit >= lastSmallUnit) return null
                section = Math.addExact(section, Math.multiplyExact(pendingDigit, smallUnit))
                pendingDigit = 0L
                hasPendingDigit = false
                lastSmallUnit = smallUnit
                continue
            }
            val sectionUnit = when (ch) {
                '万' -> 10_000L
                '亿' -> 100_000_000L
                else -> return null
            }
            if (hasPendingDigit) {
                section = Math.addExact(section, pendingDigit)
                pendingDigit = 0L
                hasPendingDigit = false
            }
            if (section == 0L) return null
            if (sectionUnit == 10_000L) {
                total = Math.addExact(total, Math.multiplyExact(section, 10_000L))
            } else {
                total = Math.multiplyExact(Math.addExact(total, section), 100_000_000L)
            }
            section = 0L
            lastSmallUnit = 10_000L
        }
        if (hasPendingDigit) section = Math.addExact(section, pendingDigit)
        total = Math.addExact(total, section)
        return total
    } catch (_: ArithmeticException) {
        return null
    }
}

private fun foldAccountText(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace(ACCOUNT_SPACE, "")

private fun buildAccountKeys(account: PaymentAccountEntity): List<String> {
    val bases = listOf(account.name, account.institution)
        .map { foldAccountText(it) }
        .filter { it.isNotEmpty() }
    val keys = LinkedHashSet<String>()
    for (base in bases) {
        keys.add(base)
        for (group in BANK_ALIAS_GROUPS) {
            if (group.any { base.contains(it) }) {
                for (alias in group) {
                    for (targetAlias in group) {
                        keys.add(base.replace(alias, targetAlias))
                    }
                }
            }
        }
    }
    return keys.toList()
}

private fun accountMatchScore(account: PaymentAccountEntity, target: String): Int {
    var best = 0
    for (key in buildAccountKeys(account)) {
        if (key.isEmpty()) continue
        when {
            key == target -> if (1000 + key.length > best) best = 1000 + key.length
            target.length >= 2 && key.contains(target) -> if (target.length > best) best = target.length
            key.length >= 2 && target.startsWith(key) -> {
                val remainder = target.substring(key.length)
                if (remainder.isEmpty() || GENERIC_ACCOUNT_SUFFIX.matches(remainder)) {
                    if (key.length > best) best = key.length
                }
            }
        }
    }
    return best
}

private fun resolveAccount(rawTarget: String, accounts: List<PaymentAccountEntity>): AccountLookup {
    val display = rawTarget.trim()
    val target = foldAccountText(rawTarget)
    if (target.isEmpty()) return AccountLookup.Rejected("账户名不能为空。")
    val active = accounts.filterNot { it.isArchived }.distinct()
    val archivedMatches = accounts.filter { it.isArchived }.distinct().filter { accountMatchScore(it, target) > 0 }
    if (active.isEmpty()) {
        return if (archivedMatches.isNotEmpty()) {
            AccountLookup.Rejected("账户「$display」已归档，不能用于批量修改。")
        } else {
            AccountLookup.Rejected("找不到唯一账户「$display」，请核对账户名称。")
        }
    }

    val exactNames = active.filter { foldAccountText(it.name) == target }
    if (exactNames.size == 1) return AccountLookup.Found(exactNames.single())
    if (exactNames.size > 1) return ambiguousAccount(display, exactNames)
    if (archivedMatches.any { foldAccountText(it.name) == target }) {
        return AccountLookup.Rejected("账户「$display」已归档，请指定在用账户的完整名称。")
    }

    val scored = mutableListOf<Pair<PaymentAccountEntity, Int>>()
    for (account in active) {
        val score = accountMatchScore(account, target)
        if (score > 0) scored.add(account to score)
    }
    if (scored.isEmpty()) {
        return if (archivedMatches.isNotEmpty()) {
            AccountLookup.Rejected("账户「$display」已归档，不能用于批量修改。")
        } else {
            AccountLookup.Rejected("找不到唯一账户「$display」，请核对账户名称。")
        }
    }
    var maxScore = 0
    for (item in scored) {
        if (item.second > maxScore) maxScore = item.second
    }
    val best = scored.filter { it.second == maxScore }.map { it.first }
    return if (best.size == 1) AccountLookup.Found(best.single()) else ambiguousAccount(display, best)
}

private fun ambiguousAccount(display: String, candidates: List<PaymentAccountEntity>): AccountLookup.Rejected {
    val labels = candidates.joinToString("、") { account ->
        val name = account.name.ifBlank { "未命名账户" }
        if (account.lastFour.isBlank()) name else "$name（尾号${account.lastFour}）"
    }
    return AccountLookup.Rejected("账户「$display」有歧义，匹配到多个账户（$labels），无法唯一确定。")
}

private fun formatYuanPlain(yuan: Double): String {
    if (!yuan.isFinite()) return "${yuan}元"
    val cents = FormatUtils.yuanDoubleToCents(yuan)
    return (cents / 100.0).toString() + "元"
}
