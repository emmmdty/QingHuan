package com.tuanji.bookkeeping.engine.memory

/**
 * 本地自然语言记忆指令解析器（纯 Kotlin，仅在本机运行，永不外发至在线模型）。
 *
 * 严格边界（docs/design.md §4）：
 * 1) 不误触发普通记账（含具体消费金额且无习惯/别名框架，或“把这笔/刚才那笔改成…”单笔修正）。
 * 2) 明确拒绝高危字段（金额、收支方向、退款/报销、活动分摊）。
 * 3) 只解析意图与目标提示，真正目录消歧、开关校验、容量控制与撤销快照由执行层完成。
 */
sealed interface MemoryCommand {
    /** 写入或更新固定偏好规则（或由执行层根据目录判断为别名/规则）。 */
    data class UpsertPreference(
        val subject: String,
        val targetHint: String,
        val fieldHint: MemoryField? = null,
        val explicitAlias: Boolean = false,
        val preferAliasIfNoCatalogMatch: Boolean = false
    ) : MemoryCommand

    /** 删除/忘记指定对象的偏好、规则、别名或学习证据。 */
    data class DeleteMemory(
        val subject: String?,
        val fieldHint: MemoryField? = null,
        val aliasOnly: Boolean = false
    ) : MemoryCommand

    /** 命中高危字段（金额/方向/退款/分摊），显式拒绝且不落盘。 */
    data class RejectedHighRisk(val reason: String) : MemoryCommand
}

object MemoryCommandParser {
    private val singleBillRefRegex = Regex("""(?:这笔|那笔|刚才那笔|上笔|刚刚那笔|上一笔|这单|那单)""")
    private val highRiskAmountRegex = Regex(
        """(?:以后|默认|每次|总是|一直|都(?:记|算|填|按|设)).*(?:[¥￥\$]\s*\d+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?\s*(?:元|块|毛|角|分|rmb|cny|usd|美元|美金|港币|日元|欧元|\$)|[一二两三四五六七八九十百千万]+(?:元|块|美元|美金|港币|日元|欧元))""",
        RegexOption.IGNORE_CASE
    )
    private val highRiskFinanceRegex = Regex(
        """(?:以后|默认|每次|都(?:记|算|归|按)).*(?:退款|报销|冲减|分摊|均摊|AA|aa|算收入|记收入|记为收入|算支出|记支出|记为支出|记成收入|记成支出)"""
    )

    private val deleteRegexes = listOf(
        // “忘掉瑞幸的分类习惯” / “忘记星巴克的偏好” / “删除老王家的别名” / “清除咖啡的记账习惯”
        Regex("""^(?:请|帮我)?(?:忘掉|忘记|别再记|不要再记|不要记住|取消记住|删除|删掉|清除|移除)(?:我的)?(.+?)(?:的)?(分类|消费平台|平台|账本|支付账户|账户|关联人|别名|词典)?(?:习惯|偏好|规则|记忆|映射|别名)?[。！!？?]*$"""),
        // “别再记这个偏好” / “忘掉这个习惯”
        Regex("""^(?:请|帮我)?(?:忘掉|忘记|别再记|不要再记|删除|清除)(?:这个|这条|刚才这个|刚才的)(分类|消费平台|平台|账本|支付账户|账户|关联人|别名)?(?:习惯|偏好|规则|记忆)[。！!？?]*$""")
    )

    // 显式别名：“把老王家记作老王面馆” / “老王家的别名是老王面馆” / “把老王家简称设为老王面馆”
    private val explicitAliasRegexes = listOf(
        Regex("""^(?:以后|今后)?(?:请|帮我)?把(.+?)(?:改名为|改名叫|记作|记为|映射为|映射到|别名设为|简称设为|别名改为|叫作|叫做|叫)(.+?)[。！!]*$"""),
        Regex("""^(?:以后|今后)?(.+?)的(?:别名|简称)(?:是|设为|改为)(.+?)[。！!]*$"""),
        Regex("""^(?:以后|今后)(.+?)(?:就是|指的就是|指的是)(.+?)[。！!]*$""")
    )

    // “把星巴克改成咖啡” / “把星巴克归类到奶茶咖啡” / “把瑞幸记到日常账本”
    private val replaceOrAssignRegex = Regex(
        """^(?:以后|今后)?(?:请|帮我)?把(.+?)(?:都)?(?:改到|改成|改为|归类到|归类为|归到|归为|记到|记成|记为|记在|算作|算成|默认用|默认记到|默认记成)(.+?)[。！!]*$"""
    )

    // “以后咖啡都记餐饮” / “以后打车默认用支付宝” / “以后买菜都记到家庭账本” / “以后瑞幸都在美团”
    private val futureHabitRegexes = listOf(
        Regex("""^(?:以后|今后|之后|下次起|默认)(?:每次)?(?:买|喝|吃|去)?(.+?)(?:的)?(分类|消费平台|平台|账本|支付账户|账户|关联人)?(?:都|一律|默认|统一|全部)?(?:都在|记成|记为|记到|记在|记作|算成|算作|归到|归为|归类到|归类为|走|用|记|算)(.+?)[。！!]*$"""),
        Regex("""^(?:记住|帮我记住|记一下)[：:，,\s]*(?:以后|今后)?(.+?)(?:都|默认|统一)?(?:记成|记为|记到|记在|算成|算作|归到|归为|用|记|算)(.+?)[。！!]*$""")
    )

    private val habitTriggerKeywords = listOf(
        "以后", "今后", "默认", "习惯", "偏好", "别名", "简称", "忘掉", "忘记",
        "别再记", "不要再记", "归类", "改名", "记作", "记住"
    )

    private val privateIntent = Regex(
        """(?:习惯|偏好|别名|词典|记忆|暂停学习|恢复学习|记住|忘掉|忘记|别再记|不要再记|(?:以后|今后|下次起|默认|之后|每次)[\s\S]*?(?:都在|记|算|归|用|分摊|金额|退款|就是|指的是)|(?:把|将)[^。]{1,60}(?:改为|改成|归到|归类|记作|记到|映射为|简称|改名))"""
    )
    // 批量/历史账单范围词（如“把上周三笔打车改成交通出行”“把去年所有星巴克改成饮品”），若无显式永久习惯词则交给整本整理 Harness，不误写永久习惯。
    private val historicalBulkScopeRegex = Regex(
        """(?:批量|回收站|(?:那)?[一二两三四五六七八九十\d]+\s*[笔条次]|(?:上周|本周|这周|上个月|上月|这个月|本月|今年|去年|前年|最近\d+[天周月]))"""
    )
    private val bulkLedgerScopeRegex = Regex(
        """(?:批量|回收站|全部|所有|(?:那)?[一二两三四五六七八九十\d]+\s*[笔条次]|(?:上周|本周|这周|上个月|上月|这个月|本月|今年|去年|前年|最近\d+[天周月]))"""
    )
    private val explicitPermanentHabitKeywords = listOf(
        "以后", "今后", "下次起", "默认", "习惯", "偏好", "别名", "简称", "词典", "记忆",
        "记住", "忘掉", "忘记", "别再记", "不要再记"
    )
    private val unsafeTarget = Regex(
        """退款|报销|冲减|分摊|均摊|金额|方向|收入|支出|(?i:AA)|[¥￥\$]\s*\d+(?:\.\d{1,2})?|[0-9]+(?:\.\d+)?(?:元|块|毛|角|分|rmb|cny|usd|美元|美金|港币|日元|欧元|\$)|[一二两三四五六七八九十百千万]+(?:元|块|美元|美金|港币|日元|欧元)""",
        RegexOption.IGNORE_CASE
    )
    private val multiClauseSeparatorRegex = Regex("""[,，;；]""")
    // 裸“记住午饭20 / 记住明天还信用卡2000”无习惯框架词时交给普通记账，不误截胡
    private val plainRememberExpenseRegex = Regex(
        """^(?:请|帮我)?记住[：:，,\s]*(?!.*(?:以后|今后|默认|习惯|偏好|别名|简称|归类|归到|记作|记为|都记|都算|都用)).*\d+(?:\.\d{1,2})?(?:\s*(?:元|块|毛|角|分))?\s*$"""
    )

    fun parse(rawText: String): MemoryCommand? {
        val text = rawText.trim()
        if (text.length < 3) return null
        if (plainRememberExpenseRegex.matches(text)) return null
        if (bulkLedgerScopeRegex.containsMatchIn(text)) {
            if (explicitPermanentHabitKeywords.none { text.contains(it) }) {
                return null
            }
            if (historicalBulkScopeRegex.containsMatchIn(text) &&
                (text.startsWith("把") || multiClauseSeparatorRegex.containsMatchIn(text))
            ) {
                return MemoryCommand.RejectedHighRisk("请将历史账单批量修改与以后默认习惯分开表达，避免误改习惯。")
            }
        }
        val unclear = MemoryCommand.RejectedHighRisk("未修改本机习惯。请用简短指令说明商户和唯一目标，或在「我的 → 记账习惯」管理。")
        if (text.length > 80) {
            val hasCue = habitTriggerKeywords.any { text.contains(it) } ||
                listOf("记忆", "词典", "今后", "下次起", "暂停学习", "之后", "习惯").any { text.contains(it) }
            return if (hasCue) unclear else null
        }
        // 单笔账单修正（如“把这笔改成支付宝”）交给对话修正引擎，绝不误判为永久习惯。
        val privateRequest = privateIntent.containsMatchIn(text)
        if (!privateRequest && (text.endsWith("以后要报销") || text.endsWith("以后报销"))) return null
        if (singleBillRefRegex.containsMatchIn(text)) {
            return if (listOf("习惯", "记忆", "偏好", "别名", "记住", "以后").any { text.contains(it) }) unclear else null
        }
        if (privateRequest && (text.contains("还是") || text.contains("或者") ||
                text.endsWith("吗") || text.contains('？') || text.contains('?'))) return unclear

        val hasPutIntoPattern = text.startsWith("把") &&
            (text.contains("改成") || text.contains("改为") || text.contains("改到") ||
                text.contains("归到") || text.contains("归类") || text.contains("记成") ||
                text.contains("记到") || text.contains("记作") || text.contains("算作"))
        if (!privateRequest && !hasPutIntoPattern && habitTriggerKeywords.none { text.contains(it) }) {
            return null
        }

        // 高危字段硬拦截：金额、收支方向、退款/报销、分摊永远不可设为自动习惯。
        if (highRiskAmountRegex.containsMatchIn(text)) {
            return MemoryCommand.RejectedHighRisk("金额需按每笔实际消费填写，不支持设为自动习惯。")
        }
        if (highRiskFinanceRegex.containsMatchIn(text)) {
            return MemoryCommand.RejectedHighRisk("收支方向、退款与分摊属于账务核心字段，不支持设为自动习惯。")
        }

        // 1. 删除/忘记指令（优先于写入，避免“别再记星巴克”误触发）
        parseDelete(text)?.let { return it }

        if (unsafeTarget.containsMatchIn(text)) {
            return MemoryCommand.RejectedHighRisk("金额、收支方向、退款与分摊不能设为自动习惯。")
        }

        // 2. 显式别名
        for (regex in explicitAliasRegexes) {
            val m = regex.matchEntire(text) ?: continue
            val subject = cleanSubject(m.groupValues[1])
            val target = cleanTarget(m.groupValues[2])
            if (multiClauseSeparatorRegex.containsMatchIn(target)) return unclear
            if (subject.isNotEmpty() && target.isNotEmpty() && subject != target) {
                return MemoryCommand.UpsertPreference(
                    subject = subject,
                    targetHint = target,
                    fieldHint = null,
                    explicitAlias = true,
                    preferAliasIfNoCatalogMatch = true
                )
            }
        }

        // 3. “把 X 改成/归到/记到 Y”
        replaceOrAssignRegex.matchEntire(text)?.let { m ->
            val subject = cleanSubject(m.groupValues[1])
            val rawTarget = cleanTarget(m.groupValues[2])
            if (multiClauseSeparatorRegex.containsMatchIn(rawTarget) || historicalBulkScopeRegex.containsMatchIn(subject)) {
                return unclear
            }
            if (subject.isNotEmpty() && rawTarget.isNotEmpty() && subject != rawTarget) {
                val (fieldHint, target) = extractFieldAndTarget(text, rawTarget)
                val isRenamePhrase = text.contains("改成") || text.contains("改为")
                return MemoryCommand.UpsertPreference(
                    subject = subject,
                    targetHint = target,
                    fieldHint = fieldHint,
                    explicitAlias = false,
                    preferAliasIfNoCatalogMatch = isRenamePhrase
                )
            }
        }

        // 4. “以后 X 都记/默认用 Y”
        for (regex in futureHabitRegexes) {
            val m = regex.matchEntire(text) ?: continue
            val subject = cleanSubject(m.groupValues[1])
            val explicitFieldWord = if (m.groupValues.size >= 4) m.groupValues[2] else ""
            val rawTarget = cleanTarget(m.groupValues.last())
            if (multiClauseSeparatorRegex.containsMatchIn(rawTarget)) return unclear
            if (subject.isEmpty() || rawTarget.isEmpty() || subject == rawTarget) continue
            // 若句尾或主体里带有裸数字消费金额（例如“以后记一下午餐28”），不误抢普通记账
            if (Regex("""\d+(?:\.\d{1,2})?""").containsMatchIn(rawTarget) && !rawTarget.contains("账本") && !rawTarget.contains("卡")) {
                return MemoryCommand.RejectedHighRisk("金额需按每笔实际消费填写，不支持设为自动习惯。")
            }
            val (inferredField, target) = extractFieldAndTarget(text, rawTarget)
            val fieldHint = parseFieldWord(explicitFieldWord) ?: inferredField
            return MemoryCommand.UpsertPreference(
                subject = subject,
                targetHint = target,
                fieldHint = fieldHint,
                explicitAlias = false,
                preferAliasIfNoCatalogMatch = false
            )
        }

        return if (privateRequest) unclear else null
    }

    private fun parseDelete(text: String): MemoryCommand.DeleteMemory? {
        val hasDeleteCue = listOf("忘掉", "忘记", "别再记", "不要再记", "不要记住", "取消记住", "删除", "删掉", "清除", "移除")
            .any { text.contains(it) }
        if (!hasDeleteCue) return null
        val hasMemoryObjectCue = listOf("习惯", "偏好", "规则", "记忆", "别名", "词典", "忘掉", "忘记", "别再记", "不要再记")
            .any { text.contains(it) }
        if (!hasMemoryObjectCue) return null

        // “忘掉这个习惯” / “别再记这个偏好”
        deleteRegexes[1].matchEntire(text)?.let { m ->
            val fw = m.groupValues[1]
            return MemoryCommand.DeleteMemory(
                subject = null,
                fieldHint = parseFieldWord(fw),
                aliasOnly = fw == "别名"
            )
        }

        deleteRegexes[0].matchEntire(text)?.let { m ->
            val rawSub = m.groupValues[1].trim().removeSuffix("记账")
            val fw = m.groupValues[2].trim()
            if (rawSub in setOf("这个", "这条", "刚才", "刚才的", "我的", "它", "这个的")) {
                return MemoryCommand.DeleteMemory(
                    subject = null,
                    fieldHint = parseFieldWord(fw),
                    aliasOnly = fw == "别名" || text.contains("别名")
                )
            }
            // Strip trailing field words accidentally captured in subject (e.g. "瑞幸的分类")
            val (subject, extraField, isAlias) = stripTrailingFieldFromSubject(rawSub)
            val cleaned = cleanSubject(subject)
            if (cleaned.isEmpty()) return null
            return MemoryCommand.DeleteMemory(
                subject = cleaned,
                fieldHint = parseFieldWord(fw) ?: extraField,
                aliasOnly = fw == "别名" || isAlias || text.contains("别名")
            )
        }
        return null
    }

    private fun stripTrailingFieldFromSubject(raw: String): Triple<String, MemoryField?, Boolean> {
        var s = raw.trim().trimEnd('的')
        val pairs = listOf(
            "消费平台" to MemoryField.PLATFORM,
            "支付账户" to MemoryField.PAYMENT_ACCOUNT,
            "分类" to MemoryField.CATEGORY,
            "平台" to MemoryField.PLATFORM,
            "账本" to MemoryField.LEDGER,
            "账户" to MemoryField.PAYMENT_ACCOUNT,
            "关联人" to MemoryField.PERSON
        )
        if (s.endsWith("别名")) {
            return Triple(s.removeSuffix("别名").trim().trimEnd('的'), null, true)
        }
        for ((suffix, field) in pairs) {
            if (s.endsWith(suffix) && s.length > suffix.length) {
                return Triple(s.removeSuffix(suffix).trim().trimEnd('的'), field, false)
            }
        }
        return Triple(s, null, false)
    }

    private fun parseFieldWord(word: String): MemoryField? = when (word.trim()) {
        "分类" -> MemoryField.CATEGORY
        "消费平台", "平台" -> MemoryField.PLATFORM
        "账本" -> MemoryField.LEDGER
        "支付账户", "账户" -> MemoryField.PAYMENT_ACCOUNT
        "关联人" -> MemoryField.PERSON
        else -> null
    }

    private fun extractFieldAndTarget(fullText: String, rawTarget: String): Pair<MemoryField?, String> {
        val cleaned = rawTarget.trim()
            .removePrefix("到").removePrefix("成").removePrefix("为").removePrefix("在")
            .removeSuffix("分类").removeSuffix("类").removeSuffix("里").removeSuffix("中")
            .removeSuffix("付款").let { if (it.endsWith("支付") || it.endsWith("闪付")) it else it.removeSuffix("付") }
            .trim()
        val finalTarget = cleaned.ifBlank { rawTarget.trim() }
        val hint = when {
            fullText.contains("分类") || fullText.contains("归类") -> MemoryField.CATEGORY
            fullText.contains("账本") -> MemoryField.LEDGER
            fullText.contains("账户") || fullText.contains("用") && (fullText.contains("付") || fullText.contains("扣")) ->
                MemoryField.PAYMENT_ACCOUNT
            fullText.contains("平台") -> MemoryField.PLATFORM
            fullText.contains("关联人") -> MemoryField.PERSON
            else -> null
        }
        return hint to finalTarget
    }

    private fun cleanSubject(raw: String): String = raw.trim()
        .trim('「', '」', '“', '”', '"', '\'', '《', '》')
        .removePrefix("所有的").removePrefix("所有").removePrefix("每次").removePrefix("我的")
        .removeSuffix("消费").removeSuffix("支出").removeSuffix("账单").removeSuffix("记录")
        .removeSuffix("的")
        .trim()

    private fun cleanTarget(raw: String): String = raw.trim()
        .trim('「', '」', '“', '”', '"', '\'', '《', '》', '。', '！', '!', '？', '?')
        .trim()
}
