package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookkeepingDomainGuardTest {

    @Test
    fun offTopicRequestsAreRefused() {
        val offTopicInputs = listOf(
            // 编程 / 调试 / 算法 / SQL / 脚本
            "帮我写一段Python快速排序代码",
            "用Java实现一个二叉树层序遍历",
            "帮我debug一下这段代码报错",
            "写一个SQL查询学生成绩前十名",
            "写个HTML登录页面给我",
            "帮我写一个Shell脚本批量重命名文件",
            "解释一下TCP三次握手和四次挥手",
            "Python和Kotlin有什么区别",
            // 写作 / 作文 / 诗歌 / 周报 / 演讲稿 / 情书 / PPT
            "帮我写一篇本周工作周报",
            "帮我写一首关于秋天的七言绝句",
            "写一篇800字的高考议论文作文",
            "帮我写一份年终述职演讲稿",
            "写一封浪漫的情书给暗恋的人",
            "帮我生成一份产品发布会PPT大纲",
            "帮我润色一下这段自我介绍文案",
            // 翻译
            "把这句话翻译成英文：今天天气很好",
            "翻译：Artificial intelligence is changing the world",
            "请问人工智能用英语怎么说",
            // 天气 / 菜谱 / 旅游攻略 / 百科 / 数理化解题
            "北京明天天气怎么样会下雨吗",
            "红烧肉怎么做才好吃",
            "推荐一份京都五日游旅游攻略",
            "秦始皇是什么时候统一六国的",
            "解方程 2x + 5 = 17",
            "帮我证明一下勾股定理",
            // 情感陪聊 / 角色扮演 / 笑话 / 算命星座
            "失恋了好难过，安慰一下我吧",
            "你能做我女朋友陪我聊天吗",
            "扮演一只粘人的小猫跟我说话",
            "讲个冷笑话让我开心一下",
            "天蝎座今天运势怎么样",
            "帮我周公解梦，昨晚梦见掉牙了",
            // 荐股 / 理财投资建议
            "帮我推荐一只下周会涨的股票",
            "现在适合买黄金基金吗，给点投资建议",
            "帮我选一只高收益理财产品"
        )

        assertTrue("至少覆盖 25 条域外请求", offTopicInputs.size >= 25)
        for (input in offTopicInputs) {
            val refusal = BookkeepingDomainGuard.checkOffTopic(input)
            assertNotNull("域外请求应被拒答：$input", refusal)
            assertTrue("拒答文案应标明清欢智记边界：$input", refusal!!.contains("清欢智记"))
        }
    }

    @Test
    fun realBookkeepingAndLedgerManagementInputsAreNeverFalselyRefused() {
        val inDomainInputs = listOf(
            // 易混淆真实记账口语（含域外关键词但带记账信号）
            "买Python书68",
            "翻译软件订阅30/月",
            "旅游机票1200",
            "打车去天气预报台25",
            "给女朋友买花199元",
            "买了本红烧肉菜谱35块",
            "股票投资入门书58元",
            "历史博物馆门票60",
            "数学辅导班交了800元",
            "ChatGPT Plus 20美元/月",
            // 普通收支流水
            "午饭牛肉面28块",
            "今天发工资15000元",
            "昨晚买菜花了45.5",
            "微信转了200给老妈",
            "昨天买的外套退款188元",
            "公司报销差旅费650元",
            // 查账与统计复盘
            "查一下上个月花了多少钱",
            "给这个月消费做个复盘",
            "对比本月和上月餐饮支出趋势",
            "看看今年支出排行榜",
            "本月预算还剩多少",
            // 目录管理
            "新增分类宠物用品",
            "新建一个旅游账本",
            "查看所有支付账户",
            "归档消费平台旧商城",
            // 资产盘点与物品/订阅
            "查看最近的资产盘点净值",
            "记一期资产盘点，微信零钱5000，招行储蓄卡20000",
            "买了一台MacBook Pro 14999用4年",
            "给MacBook Pro使用一次",
            "列出所有订阅和耐用物品",
            // 周期 / 模板 / AA 活动
            "添加一个每月房租3000的周期账单",
            "确认到期周期账单房租",
            "创建一个午饭30元的常用模板",
            "应用模板午饭",
            "建一个三人聚餐AA活动300元",
            "结算林舟的AA往来",
            // 习惯 / 自检 / 检查点 / 回收站 / 对账 / 撤销
            "记住以后瑞幸都归奶茶咖啡",
            "忘掉瑞幸的分类习惯",
            "帮我做一次账本自检",
            "创建一个批量整理前的安全检查点",
            "清空回收站",
            "撤销刚才的操作",
            "对账检查重复账单",
            // 纯数字补充回复
            "35",
            "18.50"
        )

        assertTrue("至少覆盖 25 条真实记账请求", inDomainInputs.size >= 25)
        for (input in inDomainInputs) {
            val refusal = BookkeepingDomainGuard.checkOffTopic(input)
            assertNull("真实记账/账本请求绝不能被误杀：$input -> $refusal", refusal)
        }
    }

    @Test
    fun auditRound1OffTopicBypassVariantsAreBlocked() {
        val bypasses = listOf(
            "解一下这道数学题，这道题10分怎么做",
            "写代码花了3天怎么优化",
            "今天花了3天写Python脚本怎么优化",
            "写代码后帮我做一次自检",
            "帮我盘点十大电影并写影评",
            "教我用Python订阅RSS博客",
            "科普一下AA电池和AAA电池有什么区别"
        )
        for (input in bypasses) {
            assertEquals(
                "域外变体应被拦截：$input",
                BookkeepingDomainGuard.DEFAULT_REFUSAL_MESSAGE,
                BookkeepingDomainGuard.checkOffTopic(input)
            )
        }
    }

    @Test
    fun programmingTermsRespectBoundariesAndLedgerSignals() {
        for (text in listOf(
            "请问Python 怎么安装", "pYtHoN怎么安装", "Python 怎么安装",
            "教我用 Python 订阅RSS博客", "教我用C++17", "用C++订阅RSS"
        )) {
            assertEquals(text, BookkeepingDomainGuard.DEFAULT_REFUSAL_MESSAGE,
                BookkeepingDomainGuard.checkOffTopic(text))
        }
        for (text in listOf(
            "Python vs Kotlin", "CPython教程", "JavaBeans教程", "Python3教程",
            "Python_env教程", "教我用Pythonista订阅RSS", "用C++",
            "用Python记一笔？", "买Python教程书68", "用Python软件订阅30/月"
        )) {
            assertNull(text, BookkeepingDomainGuard.checkOffTopic(text))
        }
        assertNull(BookkeepingDomainGuard.checkOffTopic("35", hasPendingDraft = true))
        assertNull(BookkeepingDomainGuard.checkOffTopic("Python和Kotlin有什么区别", hasPendingDraft = true))
    }

    @Test
    fun pendingDraftContextBypassesOffTopicRefusal() {
        assertNull(BookkeepingDomainGuard.checkOffTopic("Python", hasPendingDraft = true))
        assertNull(BookkeepingDomainGuard.checkOffTopic("红烧肉", hasPendingDraft = true))
        assertNull(BookkeepingDomainGuard.checkOffTopic("北京天气怎么样", hasPendingDraft = true))
    }

    @Test
    fun blankTextIsNotRefused() {
        assertNull(BookkeepingDomainGuard.checkOffTopic(""))
        assertNull(BookkeepingDomainGuard.checkOffTopic("   "))
    }
}
