package com.tuanji.bookkeeping.engine.bookkeeping

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

enum class ParsedAssetKind {
    SUBSCRIPTION,
    DURABLE_ASSET
}

data class ParsedAssetDraft(
    val kind: ParsedAssetKind,
    val name: String,
    val amountCents: Long,
    val cycleDays: Int,
    val billingCycleLabel: String,
    val categoryLabel: String,
    val startDateIso: String,
    val accountLabel: String = "",
    val paymentAccountName: String = "",
    val autoRenew: Boolean = true,
    val alsoRecordTransaction: Boolean = false,
    val note: String = ""
)

sealed interface AssetParseResult {
    data class Draft(val draft: ParsedAssetDraft, val reply: String) : AssetParseResult
    data class NeedsClarification(val reply: String) : AssetParseResult
    data class Rejected(val reply: String) : AssetParseResult
}

/**
 * 纯 Kotlin 智记订阅/高价值物品解析器：
 * - 覆盖主流 AI 工具订阅（默认 1 个月周期、提取账号/身份标签、拒绝 API/中转站作为 AI 订阅）；
 * - 覆盖 ≥¥1000 高价值数码物品（提取金额、分摊周期、购入日期与付款账户）；
 * - 资产余额与盘点文本交给 AssetSnapshotTextParser，最终仍由资产命令执行。
 */
object AssetAndSubscriptionParser {
    const val USD_TO_CNY_RATE = 7.2
    private const val HIGH_VALUE_THRESHOLD_CENTS = 100_000L

    private val aiToolPatterns: List<Pair<Regex, String>> = listOf(
        Regex("""(?i)\bchatgpt\s*pro\b""") to "ChatGPT Pro",
        Regex("""(?i)\bchatgpt\s*plus\b""") to "ChatGPT Plus",
        Regex("""(?i)\bchatgpt\b""") to "ChatGPT",
        Regex("""(?i)\bclaude\s*max\b""") to "Claude Max",
        Regex("""(?i)\bclaude\s*pro\b""") to "Claude Pro",
        Regex("""(?i)\bclaude\b""") to "Claude",
        Regex("""(?i)\bgoogle\s*ai\s*ultra\b""") to "Google AI Ultra",
        Regex("""(?i)\bgoogle\s*ai\s*pro\b""") to "Google AI Pro",
        Regex("""(?i)\bgemini\s*ultra\b""") to "Google AI Ultra",
        Regex("""(?i)\bgemini\s*(?:advanced|pro)\b""") to "Google AI Pro",
        Regex("""(?i)\bgemini\b""") to "Google AI Pro",
        Regex("""(?i)\bcursor\s*ultra\b""") to "Cursor Ultra",
        Regex("""(?i)\bcursor\s*pro\b""") to "Cursor Pro",
        Regex("""(?i)\bcursor\b""") to "Cursor",
        Regex("""(?i)\b(?:github\s*)?copilot\s*pro\b""") to "GitHub Copilot Pro",
        Regex("""(?i)\bgithub\s*copilot\b""") to "GitHub Copilot Pro",
        Regex("""(?i)\bperplexity\s*pro\b""") to "Perplexity Pro",
        Regex("""(?i)\bperplexity\b""") to "Perplexity"
    )

    private val apiOrRelayRegex = Regex(
        """(?i)(?:\bapi\b|中转站|中转|按量|token\s*充值|额度充值|接口充值|new\s*api|one\s*api|openrouter|硅基流动)"""
    )
    private val subscriptionCueRegex = Regex(
        """(?i)(?:订阅|续费|每月|按月|月付|/月|每季|按季|季付|每年|按年|/年|年付|包年|每周|按周|会员|套餐|到期|账号|主号|副号|工作号|个人号|小号|plus|pro|max|ultra|advanced)"""
    )
    private val assetBalanceMutationRegex = Regex(
        """(?:(?:余额|净资产).{0,6}(?:改成|改为|设为|更新为|更新成|调成|调整为|修改为|变更为)|(?:修改|更新|调整).{0,6}(?:账户)?余额|(?:记|新增|创建)一期(?:资产)?盘点)"""
    )
    private val durableExplicitCueRegex = Regex(
        """(?:记入物品|加入物品|大件(?:物品)?|物品损耗|分摊|折旧|服役|预计用\s*\d+\s*(?:年|个月)|用\s*\d+\s*(?:年|个月))"""
    )
    private val durableBuyVerbRegex = Regex("""(?:买了?一?[台部个件套块只]|购入|入手|买了)""")
    private val digitalDeviceRegex = Regex(
        """(?i)(?:macbook(?:\s*(?:pro|air))?|iphone\s*\d*(?:\s*(?:pro\s*max|pro|plus|air))?|ipad(?:\s*(?:pro|air|mini))?|thinkpad|小新\s*\w*|airpods(?:\s*(?:pro|max))?|apple\s*watch|sony\s*\w*|canon\s*\w*|nikon\s*\w*|switch|ps5|笔记本(?:电脑)?|轻薄本|游戏本|电脑|手机|平板|相机|微单|单反|镜头|耳机|显示器|智能手表|手表|显卡|主机|键盘)"""
    )
    private val usdRegex = Regex("""(?i)(?:\$\s*(\d+(?:\.\d{1,2})?)|(\d+(?:\.\d{1,2})?)\s*(?:美元|美金|刀|usd\b))""")
    private val emailRegex = Regex("""[A-Za-z0-9._*+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val explicitAccountRegex = Regex("""(?:订阅账号|所属账号|账号标签|账号|账户名)[：:\s]*([A-Za-z0-9\u4e00-\u9fa5._*@-]{1,32})""")
    private val namedAccountTagRegex = Regex("""(主号|副号|工作号|个人号|公司号|测试号|家庭号|小号|大号|美区号|日区号|账号[A-Za-z0-9一二三四五]+)""")
    private val isoDateRegex = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""")
    private val monthDayRegex = Regex("""(\d{1,2})\s*月\s*(\d{1,2})\s*[日号]""")
    private val renewalDayOfMonthRegex = Regex("""(?:每月|每期)?\s*(\d{1,2})\s*[日号]\s*(?:扣费|续费|到期)""")
    private val customDaysRegex = Regex("""每\s*(\d{1,4})\s*天""")
    private val serviceYearsRegex = Regex("""(?:预计|打算|准备|计划|分摊)?\s*(?:用|使用|服役|分摊)?\s*(\d{1,2})\s*年""")
    private val serviceMonthsRegex = Regex("""(?:预计|打算|准备|计划|分摊)?\s*(?:用|使用|服役|分摊)?\s*(\d{1,3})\s*个?月""")

    fun isAssetBalanceMutation(text: String): Boolean =
        assetBalanceMutationRegex.containsMatchIn(text.trim())

    fun parse(
        text: String,
        today: LocalDate,
        accounts: List<CatalogAccount> = emptyList(),
        categories: List<CatalogCategory> = emptyList()
    ): AssetParseResult? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        if (IntentClassifier.classify(trimmed) == ParseIntent.QUERY) return null
        if (DialogueEngine.noWriteReply(trimmed) != null) return null

        // 1. 资产余额变动交给资产盘点命令，不在这里拒绝自然语言请求
        if (assetBalanceMutationRegex.containsMatchIn(trimmed)) {
            return null
        }

        // 2. API / 中转站：不识别为 AI 工具订阅
        if (apiOrRelayRegex.containsMatchIn(trimmed)) {
            val asksSubscription = Regex("""(?:订阅|月卡|年卡|季卡|会员|续费)""").containsMatchIn(trimmed)
            return if (asksSubscription) {
                AssetParseResult.Rejected(
                    "API 充值与中转站按量额度不作为 AI 工具订阅记入；如需记录本次花费，请直接按普通支出流水记账。"
                )
            } else {
                null
            }
        }

        // 3. 主流 AI 工具订阅
        val matchedTool = aiToolPatterns.firstOrNull { (rx, _) -> rx.containsMatchIn(trimmed) }
        if (matchedTool != null) {
            val toolName = matchedTool.second
            val isSubIntent = subscriptionCueRegex.containsMatchIn(trimmed) ||
                trimmed.equals(toolName, ignoreCase = true) ||
                trimmed.replace(matchedTool.first, "").trim().isEmpty()
            if (isSubIntent) {
                return parseAiSubscription(trimmed, toolName, today, accounts, categories)
            }
        }

        // 4. 高价值耐用物品（≥¥1000 或显式“记入物品/分摊/用X年”）
        val explicitDurable = durableExplicitCueRegex.containsMatchIn(trimmed)
        val deviceMatch = digitalDeviceRegex.find(trimmed)
        if (explicitDurable || (deviceMatch != null && durableBuyVerbRegex.containsMatchIn(trimmed))) {
            return parseDurableItem(trimmed, explicitDurable, deviceMatch?.value, today, accounts, categories)
        }

        return null
    }

    private fun parseAiSubscription(
        text: String,
        toolName: String,
        today: LocalDate,
        accounts: List<CatalogAccount>,
        categories: List<CatalogCategory>
    ): AssetParseResult {
        val (amountCents, usdNote) = extractAmountCents(text, accounts)
        if (amountCents == null || amountCents <= 0L) {
            return AssetParseResult.NeedsClarification(
                "请补充「$toolName」的每期金额（如 145 元/月或 20 美元/月），可附带账号标签（如 主号/工作号），确认后再记入订阅。"
            )
        }
        val (cycleDays, cycleLabel) = extractSubscriptionCycle(text)
        val accountLabel = extractAccountLabel(text)
        val startDate = extractDate(text, today)
        val paymentAccount = matchPaymentAccount(text, accounts)
        val categoryLabel = resolveCategoryLabel(categories, listOf("AI工具", "AI 工具订阅", "软件服务"), "AI工具")
        val autoRenew = !Regex("""(?:到期不续|不自动续费|手动续费|关闭自动续费)""").containsMatchIn(text)
        val notes = listOfNotNull(
            usdNote,
            paymentAccount.takeIf { it.isNotBlank() }?.let { "付款账户：$it" }
        ).joinToString(" · ")

        val draft = ParsedAssetDraft(
            kind = ParsedAssetKind.SUBSCRIPTION,
            name = toolName,
            amountCents = amountCents,
            cycleDays = cycleDays,
            billingCycleLabel = cycleLabel,
            categoryLabel = categoryLabel,
            startDateIso = startDate.toString(),
            accountLabel = accountLabel,
            paymentAccountName = paymentAccount,
            autoRenew = autoRenew,
            alsoRecordTransaction = false,
            note = notes
        )
        val acctPart = if (accountLabel.isNotBlank()) "（账号：$accountLabel）" else ""
        return AssetParseResult.Draft(
            draft = draft,
            reply = "已识别 AI 订阅「$toolName」$acctPart，核对无误后点击「确认记入」才会写入订阅列表。"
        )
    }

    private fun parseDurableItem(
        text: String,
        explicitDurable: Boolean,
        matchedDevice: String?,
        today: LocalDate,
        accounts: List<CatalogAccount>,
        categories: List<CatalogCategory>
    ): AssetParseResult? {
        val (amountCents, usdNote) = extractAmountCents(text, accounts)
        if (amountCents == null || amountCents <= 0L) {
            return if (explicitDurable) {
                AssetParseResult.NeedsClarification(
                    "请补充这件物品的购入金额（元）及预计使用年限（如用 3 年），确认后再记入物品与支出。"
                )
            } else null
        }
        if (!explicitDurable && amountCents < HIGH_VALUE_THRESHOLD_CENTS) {
            return null
        }
        val (cycleDays, cycleLabel) = extractServiceLife(text)
        val startDate = extractDate(text, today)
        val paymentAccount = matchPaymentAccount(text, accounts)
        val itemName = extractItemName(text, matchedDevice, paymentAccount)
        val categoryLabel = resolveCategoryLabel(categories, listOf("数码产品", "数码电子", "家具家电"), "数码产品")
        val notes = listOfNotNull(
            usdNote,
            paymentAccount.takeIf { it.isNotBlank() }?.let { "付款账户：$it" }
        ).joinToString(" · ")

        val draft = ParsedAssetDraft(
            kind = ParsedAssetKind.DURABLE_ASSET,
            name = itemName,
            amountCents = amountCents,
            cycleDays = cycleDays,
            billingCycleLabel = cycleLabel,
            categoryLabel = categoryLabel,
            startDateIso = startDate.toString(),
            paymentAccountName = paymentAccount,
            autoRenew = false,
            alsoRecordTransaction = true,
            note = notes
        )
        return AssetParseResult.Draft(
            draft = draft,
            reply = "已识别高价值物品「$itemName」（$cycleLabel），核对无误后点击「确认记入」才会写入物品与关联支出。"
        )
    }

    private fun extractAmountCents(text: String, accounts: List<CatalogAccount>): Pair<Long?, String?> {
        val usd = usdRegex.find(text)
        if (usd != null) {
            val rawNum = usd.groupValues[1].ifBlank { usd.groupValues[2] }
            val usdVal = rawNum.toBigDecimalOrNull()
            if (usdVal != null && usdVal > BigDecimal.ZERO) {
                val cnyCents = usdVal
                    .multiply(BigDecimal.valueOf(USD_TO_CNY_RATE))
                    .movePointRight(2)
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact()
                val usdDisplay = usdVal.stripTrailingZeros().toPlainString()
                return cnyCents to "原价 \$$usdDisplay（按 1 USD≈$USD_TO_CNY_RATE CNY 估算，请以实际扣款为准）"
            }
        }
        // 避免把“15号续费”“用4年”“账号2”和银行卡尾号“(6218)”当金额
        var sanitized = text
            .replace(renewalDayOfMonthRegex, " ")
            .replace(isoDateRegex, " ")
            .replace(monthDayRegex, " ")
            .replace(explicitAccountRegex, " ")
            .replace(namedAccountTagRegex, " ")
            .replace(serviceYearsRegex, " ")
            .replace(serviceMonthsRegex, " ")
            .replace(Regex("""[(（]\d{4}[)）]"""), " ")
        accounts.forEach { acc ->
            if (!acc.archived && acc.name.isNotBlank()) {
                sanitized = sanitized.replace(acc.name, " ", ignoreCase = true)
            }
        }
        // 英文产品名后紧跟人民币金额（如 “Claude Pro 150元”“MacBook Pro 14999元”）优先直接匹配，
        // 避免 AmountExtractor 因前邻拉丁字母将其视作型号数字跳过。
        val explicitCny = Regex("""(?i)(?:[¥￥]\s*(\d+(?:\.\d{1,2})?)|(\d+(?:\.\d{1,2})?)\s*(?:块钱|元|块|rmb|cny))""")
            .find(sanitized)
        if (explicitCny != null) {
            val rawNum = explicitCny.groupValues[1].ifBlank { explicitCny.groupValues[2] }
            val cents = runCatching {
                BigDecimal(rawNum).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
            }.getOrNull()
            if (cents != null && cents > 0L) return cents to null
        }
        val extracted = AmountExtractor.extract(sanitized)
        val actual = extracted.firstOrNull { it.role == AmountRole.ACTUAL_PAID && it.cents != null && it.cents > 0L }
            ?: extracted.firstOrNull { it.role != AmountRole.QUANTITY && it.cents != null && it.cents > 0L }
        return actual?.cents to null
    }

    private fun extractSubscriptionCycle(text: String): Pair<Int, String> {
        customDaysRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..3660 }?.let {
            return it to "每 $it 天"
        }
        return when {
            Regex("""(?:每年|按年|/年|年付|包年)""").containsMatchIn(text) -> 365 to "按年"
            Regex("""(?:每季|按季|/季|季付)""").containsMatchIn(text) -> 90 to "按季"
            Regex("""(?:每周|按周|/周|周付)""").containsMatchIn(text) -> 7 to "按周"
            else -> 30 to "按月"
        }
    }

    private fun extractServiceLife(text: String): Pair<Int, String> {
        serviceYearsRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..30 }?.let { y ->
            return (y * 365) to "预期 ${y} 年"
        }
        serviceMonthsRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..360 }?.let { m ->
            return (m * 30) to "预期 ${m} 个月"
        }
        return 1095 to "预期 3 年"
    }

    private fun extractAccountLabel(text: String): String {
        emailRegex.find(text)?.value?.let { return it.take(48) }
        explicitAccountRegex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            return if (raw.length == 1 && raw[0].isLetterOrDigit()) "账号$raw" else raw.take(48)
        }
        namedAccountTagRegex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }?.let {
            return it.take(48)
        }
        return ""
    }

    private fun extractDate(text: String, today: LocalDate): LocalDate {
        isoDateRegex.find(text)?.let { m ->
            val y = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val d = m.groupValues[3].toInt()
            runCatching { LocalDate.of(y, mo, d) }.getOrNull()?.let { return it }
        }
        monthDayRegex.find(text)?.let { m ->
            val mo = m.groupValues[1].toInt()
            val d = m.groupValues[2].toInt()
            runCatching { LocalDate.of(today.year, mo, d) }.getOrNull()?.let { return it }
        }
        renewalDayOfMonthRegex.find(text)?.let { m ->
            val day = m.groupValues[1].toInt()
            val ym = YearMonth.from(today)
            val clamped = day.coerceIn(1, ym.lengthOfMonth())
            return ym.atDay(clamped)
        }
        return when {
            text.contains("前天") -> today.minusDays(2)
            text.contains("昨天") -> today.minusDays(1)
            else -> today
        }
    }

    private fun matchPaymentAccount(text: String, accounts: List<CatalogAccount>): String {
        if (accounts.isEmpty()) return ""
        accounts
            .filter { !it.archived && it.name.isNotBlank() && text.contains(it.name, ignoreCase = true) }
            .maxByOrNull { it.name.length }
            ?.let { return it.name }
        return AccountMatcher.match(rawHint = text, sourceChannel = null, accounts = accounts)?.name.orEmpty()
    }

    private fun resolveCategoryLabel(
        categories: List<CatalogCategory>,
        preferredNames: List<String>,
        fallback: String
    ): String {
        val activeExpense = categories.filter { !it.archived && it.rootType.equals("EXPENSE", ignoreCase = true) }
        for (name in preferredNames) {
            activeExpense.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it.name }
        }
        return fallback
    }

    private fun extractItemName(text: String, matchedDevice: String?, paymentAccount: String): String {
        if (!matchedDevice.isNullOrBlank()) {
            // 尽量保留型号前后修饰词（如 “Sony A7C2 相机” / “MacBook Pro” / “iPhone 16 Pro”）
            var cleaned = text
                .replace(Regex("""(?:今天|昨天|前天|刚才|记入物品|加入物品|记为物品|顺便|帮我|请)"""), " ")
                .replace(durableBuyVerbRegex, " ")
                .replace(usdRegex, " ")
                .replace(Regex("""[¥￥]?\s*\d+(?:\.\d{1,2})?\s*(?:元|块钱|块|RMB|CNY)?"""), " ")
                .replace(serviceYearsRegex, " ")
                .replace(serviceMonthsRegex, " ")
                .replace(Regex("""(?:用|使用|付款|支付|刷|走)?\s*${Regex.escape(paymentAccount)}"""), " ")
                .replace(Regex("""[，,。；;、]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleaned.length in 2..36 && cleaned.contains(matchedDevice, ignoreCase = true)) {
                return cleaned
            }
            return matchedDevice.trim()
        }
        return "高价值物品"
    }
}
