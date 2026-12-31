package com.tuanji.bookkeeping.ui.screens

import androidx.compose.ui.text.style.TextAlign
import com.tuanji.bookkeeping.BuildConfig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.ui.components.SettingsGroup
import com.tuanji.bookkeeping.ui.components.SettingsGroupTitle
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign

private data class GuideSection(
    val id: String,
    val title: String,
    val summary: String,
    val bullets: List<String>,
    val actionLabel: String? = null
)

/**
 * 「我的 → 使用指南」：完整的新手与进阶操作手册，支持关键词检索与一键重播新手引导。
 */
@Composable
fun UserGuidePage(
    versionLabel: String = "v${BuildConfig.VERSION_NAME}",
    onBack: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onOpenAiProviders: () -> Unit,
    onOpenAutoBookkeeping: () -> Unit,
    onOpenDataManagement: () -> Unit,
    onOpenPrivacySecurity: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(listOf("quickstart")) }

    val sections = remember {
        listOf(
            GuideSection(
                id = "quickstart",
                title = "1. 快速上手与五栏导航",
                summary = "账单 · 统计 · 智记 · 资产 · 我的，左右滑动切换",
                bullets = listOf(
                    "打开就是「清欢智记」。输入「午饭 28 微信付」，单笔信息齐全时直接入账，卡片可撤销或编辑。一次说「午饭 28，奶茶 12」，先核对两笔再确认。",
                    "五个主页面支持左右横滑切换；在「资产」页内先切换「资金 / 物品 / 订阅」，滑到边界自动切入相邻主页面；点击非相邻页签直接直达。",
                    "在账单页点击右上角「+」可打开内置计算器的记账面板，支持凑单加减、两级分类、账户互转（归入「不计收支」），保存或取消均留在原页。"
                )
            ),
            GuideSection(
                id = "voice_ai",
                title = "2. 配置智记、说话、识图与读文件",
                summary = "先试本地指令，或配置自己的模型再开启外部 AI",
                bullets = listOf(
                    "点智记顶部「本地规则」，或到「我的 → AI 与语音 → AI 服务商」。选择 OpenCode Go 的 DeepSeek、HY4 Flash 或 DeepSeek 官方。其他兼容接口用右上角添加。",
                    "填入自己的 API Key，核对地址和模型，保存为默认后再打开「启用外部 AI」。换服务商后需重新开启。关闭时仍能用本地基础指令和手工记账。",
                    "可试「本月一共花了多少」「把本月总预算设为 3000 元」「打开无障碍设置」。智记按需调用本机工具，系统权限由你自己授予。",
                    "按住智记说话，松开停录。空框点右侧麦克风开始，再点停止。未开口等 6 秒，说完等 2 秒会自动停录。语音在本机转成文字，修改后点发送。首次使用需下载离线语音包。",
                    "输入后右侧切换为发送。长文可展开编辑，回车换行。点相册选图，长按拍照，点缩略图可放大。",
                    "点回形针选 TXT、MD、CSV、TSV、XLSX 或 PDF。文件先在本机预览，确认后才发给在线模型。文件账单核对后再入账。",
                    "联网失败不会自动改用本地指令或直接入账。附件发送后会从输入框清除，重试请重新选择并确认。纯文字可核对后重发，或主动关闭外部 AI 再发送。也可以到「账单」点加号手工填写。",
                    "识图未读到整单实付或金额不一致时，先核对草稿再入账。本机数据库不会自动整库上传。你确认发送的文件文字或整页图片可能含完整账单明细、姓名等信息，画面和文字不会自动遮盖或过滤，请先自行核对。",
                    "首次给服务商发文字会提示发送范围，图片与文件每次需确认。可在隐私安全调整字段与清除授权。点回复下方一行用量可展开，累计数据在「AI 服务商 → 智记用量」。"
                ),
                actionLabel = "前往 AI 服务商设置"
            ),
            GuideSection(
                id = "search_sessions",
                title = "3. 全字段组合搜索与会话管理",
                summary = "账单与智记会话共用一套空格多条件精准搜索",
                bullets = listOf(
                    "在账单页搜索框或「我的 → AI 与语音 → 会话管理」中，输入空格分隔的关键词可同时命中同一笔记录，例如：`微信 餐饮 268`、`2026-12-23 饭店`、`6218 AI`。",
                    "金额按精确数值匹配（搜 `68` 不会误命中 `268`），支持 `-268` 仅搜支出、`+500` 仅搜收入，也支持银行卡后 4 位尾号直接检索。",
                    "在同一会话中可以继续补充要求。点「新对话」开始独立任务，或在「会话管理」点「清空当前上下文」保留记录。会话保存在本机，可置顶、重命名和删除，已入账账单会保留。",
                    "确认保存的偏好可以跨会话使用。在「我的 → 记账习惯」查看、修改或删除。清空任务上下文不会删除这些偏好。"
                )
            ),
            GuideSection(
                id = "auto_capture",
                title = "4. 自动无感记账与悬浮小票",
                summary = "支付成功页自动入账，4.5 秒悬浮小票直达改分类/撤销",
                bullets = listOf(
                    "在「我的 → 自动记账」开启无障碍服务并勾选白名单支付应用（默认关闭，不会未经授权启用）。",
                    "无障碍服务识别所选应用的支付或收款成功页后直接入账。通知捕获只生成待核对草稿。授权后若持续显示服务未连接，可在系统设置中关闭对应权限再重新开启。",
                    "入账后屏幕顶部弹出 4.5 秒悬浮小票，点「改分类」可以修改分类和支付账户。点「撤销」会把这笔账单移到回收站，保留 30 天。在「我的 → 回收站」可恢复误删账单。"
                ),
                actionLabel = "前往自动记账设置"
            ),
            GuideSection(
                id = "ledgers_assets",
                title = "5. 账本分层、退款冲减与资产盘点",
                summary = "正在使用 / 历史账本分离，资产与物品/订阅独立核算",
                bullets = listOf(
                    "在「我的 → 账本管理」中可指定默认账本，并将已结束的阶段性账本（如历史学期、过往旅行）移入「历史账本」。",
                    "历史账本不会干扰日常记账选项，但在账单页下拉列表和统计中随时可查累计支出，也能一键「重新启用」。",
                    "收到退款或报销时，点开原支出账单详情选择「退款 / 报销」做冲减，避免虚增收入和支出。",
                    "在「资产」页定期录入各账户余额形成净资产趋势；大件物品与订阅支持按天/按次折算真实使用成本，还可从订阅一键生成周期提醒。"
                )
            ),
            GuideSection(
                id = "backup_privacy",
                title = "6. 历史账单导入、加密换机备份与隐私安全",
                summary = "SQLCipher 整库加密、.tjbak 加密信封与三项独立隐私开关",
                bullets = listOf(
                    "换机或导入历史数据时，前往「我的 → 数据管理」：支持导入支付宝/微信/标准 CSV 账单（自动去重与跨来源对账），也支持一键恢复加密备份包（.tjbak）或 JSON 备份。",
                    "恢复备份会覆盖当前数据，请先导出一份加密备份并单独保存密码。换机前确认备份可用，升级请覆盖安装，不要先卸载。",
                    "在「我的 → 隐私安全」可分别开关应用锁（支持 PIN 与生物识别）、防截屏和多任务隐藏。Android 12 及以下开启多任务隐藏时也会阻止截屏。"
                ),
                actionLabel = "前往数据管理与备份"
            ),
            GuideSection(
                id = "review",
                title = "7. 查账、统计与预算",
                summary = "切月份、看分类、查明细，给开销设置上限",
                bullets = listOf(
                    "点「账单」切换账本与月份，选中流水可修改分类、备注和账户。进入「统计」查看收支趋势，点分类下钻到对应流水。",
                    "打开预算设置本月总额与分类额度。需要备份提示与预算进度提醒时，在「AI 服务商」打开「智记提醒」，默认关闭。",
                    "问「这个月打车花了多少钱」时，模型按需查询汇总或候选明细。结果不符合预期时，补充日期、账本或商户再查。"
                )
            ),
            GuideSection(
                id = "organize",
                title = "8. 整理账本与日常工具",
                summary = "周期账单、模板、AA 活动、待核对和回收站",
                bullets = listOf(
                    "重复支出可保存成常用模板，固定日期的房租可设周期账单。到期后在待确认列表核对或跳过。多人分摊用 AA 活动，结清后再核对待收款。",
                    "在「我的」管理账本、收支分类、支付账户、平台与关联人。切换主题、设置桌面小组件或悬浮球，也可从这里进入。",
                    "批量修改先看影响笔数和修改内容，再确认。账户合并、清空回收站等高风险操作需再次确认。回收站可恢复误删的普通账单，永久清除后不能撤销。"
                )
            )
        )
    }

    val filtered = remember(sections, query) {
        val q = query.trim()
        if (q.isEmpty()) sections
        else sections.filter { sec ->
            sec.title.contains(q, ignoreCase = true) ||
                sec.summary.contains(q, ignoreCase = true) ||
                sec.bullets.any { it.contains(q, ignoreCase = true) }
        }
    }

    SettingsScaffold(
        title = "使用指南",
        subtitle = "从智记开始 · 手工操作与隐私设置",
        onBack = onBack
    ) {
        Surface(
            shape = RoundedCornerShape(design.cardCorner),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, ext.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.padding(14.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.widthIn(max = 260.dp)) {
                    Text(
                        "第一次使用清欢账本？",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "30 秒互动引导带你挑主题、熟悉 4 种记账方式与历史账单导入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onReplayOnboarding,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(design.buttonCorner),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("重播引导", maxLines = 1, softWrap = false)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("搜索指南，如：语音 / 历史账本 / 备份 / 搜索") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空")
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(design.buttonCorner),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (filtered.isEmpty()) {
                Text("没有找到相关说明，换个关键词试试", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
            filtered.forEach { sec ->
                val isOpen = sec.id in expanded || query.isNotBlank()
                Surface(
                    shape = RoundedCornerShape(design.cardCorner),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(design.cardCorner))
                                .clickable { expanded = if (isOpen) expanded - sec.id else expanded + sec.id }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sec.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    sec.summary,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (isOpen) "收起" else "展开",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AnimatedVisibility(visible = isOpen) {
                            Column(
                                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                sec.bullets.forEach { bullet ->
                                    Text(
                                        "• $bullet",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                sec.actionLabel?.let { label ->
                                    OutlinedButton(
                                        onClick = {
                                            when (sec.id) {
                                                "voice_ai" -> onOpenAiProviders()
                                                "auto_capture" -> onOpenAutoBookkeeping()
                                                "backup_privacy" -> onOpenDataManagement()
                                                else -> onOpenPrivacySecurity()
                                            }
                                        },
                                        shape = RoundedCornerShape(design.buttonCorner),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(label)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

/**
 * 「我的 → 关于清欢账本」：独立呈现版本、离线加密原则、自动记账边界与系统权限说明。
 */
@Composable
fun AboutAppPage(
    versionLabel: String = "v${BuildConfig.VERSION_NAME}",
    onBack: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    SettingsScaffold(
        title = "关于清欢账本",
        subtitle = "离线优先 · 无账号 · 单一人民币",
        onBack = onBack
    ) {
        Surface(
            shape = RoundedCornerShape(design.cardCorner),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, ext.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.qinghuan_mascot),
                    contentDescription = "清欢账本",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
                Text(
                    "清欢账本",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                TuanJiTag(
                    text = versionLabel,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "消费流水 × 资产盘点 × 物品与订阅均摊",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SettingsGroupTitle("数据与隐私保护")
        SettingsGroup {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "本机加密存储",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "账单、加密附件与密钥均保存在本机加密数据库（SQLCipher）与系统安全区，无账号体系，默认纯离线运行，不会自动上传数据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "明文 JSON / CSV 导出不加密，导出前会二次确认风险；换机建议优先使用加密备份（.tjbak）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SettingsGroupTitle("自动记账与权限边界")
        SettingsGroup {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "无障碍自动记账只处理白名单应用。手动一键识屏针对当前页面，不受自动记账白名单限制。最近识别记录不保存屏幕原文。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "开启外部 AI 并允许图片与分类后，自动辅助判断或手动一键识屏可直接将整页截图和分类名录发给自配视觉服务商。若本机已识别支付，辅助分类失败或超时仍可按本地规则入账。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "无障碍、通知使用权、悬浮窗与麦克风权限均可随时在系统设置中撤回；拍照直接调用系统相机。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
