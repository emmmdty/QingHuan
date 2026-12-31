package com.tuanji.bookkeeping.ui.theme

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsSubway
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Elderly
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalBar
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalGroceryStore
import androidx.compose.material.icons.rounded.LocalMall
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RamenDining
import androidx.compose.material.icons.rounded.Recycling
import androidx.compose.material.icons.rounded.Redeem
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SoupKitchen
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class CartoonIconDef(
    val key: String,
    val vector: ImageVector,
    val label: String,
    val defaultColor: Long,
    val group: String = "日常消费"
)

/**
 * 全应用统一矢量图标目录（彻底废弃系统彩色 Emoji），
 * 与 4 套主题容器形制自动适配。
 */
object CartoonIconCatalog {
    private val originalIcons: List<CartoonIconDef> = listOf(
        // 餐饮
        CartoonIconDef("food_rice", Icons.Rounded.Restaurant, "餐饮", 0xFF2E7866, "日常消费"),
        CartoonIconDef("food_bento", Icons.Rounded.RamenDining, "正餐", 0xFF3E8470, "日常消费"),
        CartoonIconDef("food_coffee", Icons.Rounded.LocalCafe, "奶茶咖啡", 0xFFB38534, "日常消费"),
        CartoonIconDef("food_fruit", Icons.Rounded.Eco, "水果零食", 0xFF4D8E66, "日常消费"),
        CartoonIconDef("food_hotpot", Icons.Rounded.SoupKitchen, "聚餐火锅", 0xFFC24B42, "日常消费"),
        CartoonIconDef("food_veggie", Icons.Rounded.LocalGroceryStore, "买菜做饭", 0xFF3F8763, "日常消费"),
        CartoonIconDef("food_cake", Icons.Rounded.Cake, "甜品烘焙", 0xFFC06A6A, "日常消费"),

        // 交通
        CartoonIconDef("transport_car", Icons.Rounded.DirectionsCar, "出行", 0xFF4C6F8C, "日常消费"),
        CartoonIconDef("transport_subway", Icons.Rounded.DirectionsSubway, "地铁公交", 0xFF3F6A8C, "日常消费"),
        CartoonIconDef("transport_taxi", Icons.Rounded.LocalTaxi, "打车", 0xFFB08439, "日常消费"),
        CartoonIconDef("transport_flight", Icons.Rounded.Flight, "高铁机票", 0xFF546B9A, "日常消费"),
        CartoonIconDef("transport_fuel", Icons.Rounded.LocalGasStation, "加油停车", 0xFF2F7A70, "日常消费"),

        // 购物与居家
        CartoonIconDef("shop_bag", Icons.Rounded.ShoppingBag, "购物", 0xFFB55D6E, "购物居家"),
        CartoonIconDef("shop_daily", Icons.Rounded.LocalMall, "日用百货", 0xFF9F5A74, "购物居家"),
        CartoonIconDef("shop_clothes", Icons.Rounded.Checkroom, "服饰鞋包", 0xFF7D5C99, "购物居家"),
        CartoonIconDef("shop_digital", Icons.Rounded.Laptop, "数码电脑", 0xFF566B9A, "购物居家"),
        CartoonIconDef("shop_phone", Icons.Rounded.PhoneAndroid, "手机平板", 0xFF4C6A94, "购物居家"),
        CartoonIconDef("shop_beauty", Icons.Rounded.Spa, "美妆护肤", 0xFFC26C7E, "购物居家"),
        CartoonIconDef("home_house", Icons.Rounded.Home, "居家", 0xFF2F7A70, "购物居家"),
        CartoonIconDef("home_rent", Icons.Rounded.Key, "房租房贷", 0xFF3A7B6D, "购物居家"),
        CartoonIconDef("home_utility", Icons.Rounded.Lightbulb, "水电燃气", 0xFF3F7E9C, "购物居家"),
        CartoonIconDef("home_wifi", Icons.Rounded.Wifi, "话费宽带", 0xFF526A99, "购物居家"),
        CartoonIconDef("home_repair", Icons.Rounded.Build, "物业维修", 0xFF7D6B5D, "购物居家"),

        // 订阅与娱乐/医疗/社交/宠物
        CartoonIconDef("sub_sparkle", Icons.Rounded.AutoAwesome, "订阅", 0xFF6B5FA6, "娱乐生活"),
        CartoonIconDef("sub_ai", Icons.Rounded.SmartToy, "AI订阅", 0xFF5F5EA8, "娱乐生活"),
        CartoonIconDef("sub_video", Icons.Rounded.Movie, "影音会员", 0xFFB55A6E, "娱乐生活"),
        CartoonIconDef("sub_cloud", Icons.Rounded.Cloud, "云盘软件", 0xFF4A78A8, "娱乐生活"),
        CartoonIconDef("fun_game", Icons.Rounded.SportsEsports, "游戏娱乐", 0xFF6D5BA3, "娱乐生活"),
        CartoonIconDef("fun_movie", Icons.Rounded.LocalMovies, "电影演出", 0xFFB3863C, "娱乐生活"),
        CartoonIconDef("fun_travel", Icons.Rounded.CameraAlt, "旅行摄影", 0xFF2E8594, "娱乐生活"),
        CartoonIconDef("fun_sport", Icons.Rounded.FitnessCenter, "运动健身", 0xFF3D8563, "娱乐生活"),
        CartoonIconDef("health_pill", Icons.Rounded.Medication, "医疗买药", 0xFFC2524C, "娱乐生活"),
        CartoonIconDef("health_heart", Icons.Rounded.Favorite, "体检健康", 0xFFC25B6B, "娱乐生活"),
        CartoonIconDef("social_gift", Icons.Rounded.CardGiftcard, "礼物红包", 0xFFC2524C, "娱乐生活"),
        CartoonIconDef("social_dinner", Icons.Rounded.LocalBar, "请客社交", 0xFFB86A42, "娱乐生活"),
        CartoonIconDef("social_family", Icons.Rounded.Elderly, "孝敬长辈", 0xFFB5724A, "娱乐生活"),
        CartoonIconDef("pet_paw", Icons.Rounded.Pets, "宠物口粮", 0xFF7D6959, "娱乐生活"),
        CartoonIconDef("pet_care", Icons.Rounded.Pets, "萌宠洗护", 0xFFB08446, "娱乐生活"),

        // 收入与不计收支
        CartoonIconDef("income_salary", Icons.Rounded.Payments, "工资", 0xFF227B63, "收入资金"),
        CartoonIconDef("income_bonus", Icons.Rounded.EmojiEvents, "奖金", 0xFFB38636, "收入资金"),
        CartoonIconDef("income_side", Icons.Rounded.RocketLaunch, "副业", 0xFF3C8462, "收入资金"),
        CartoonIconDef("income_invest", Icons.Rounded.TrendingUp, "理财收益", 0xFF4272A0, "收入资金"),
        CartoonIconDef("income_dividend", Icons.Rounded.Diamond, "利息分红", 0xFF2E8290, "收入资金"),
        CartoonIconDef("income_redpacket", Icons.Rounded.Redeem, "红包礼金", 0xFFC24F48, "收入资金"),
        CartoonIconDef("income_resale", Icons.Rounded.Recycling, "闲置二手", 0xFF4B8468, "收入资金"),
        CartoonIconDef("income_refund", Icons.AutoMirrored.Rounded.Undo, "退款报销", 0xFF367E66, "收入资金"),
        CartoonIconDef("excluded_repay", Icons.Rounded.CreditCard, "还款", 0xFF5D7278, "收入资金"),
        CartoonIconDef("excluded_huabei", Icons.Rounded.AccountBalanceWallet, "花呗白条", 0xFF3D769A, "收入资金"),
        CartoonIconDef("excluded_transfer", Icons.Rounded.SwapHoriz, "账户互转", 0xFF556C96, "收入资金"),
        CartoonIconDef("excluded_fund", Icons.Rounded.AccountBalance, "转入理财", 0xFF2E796D, "收入资金"),
        CartoonIconDef("excluded_cash", Icons.Rounded.Savings, "提现充值", 0xFF7D6B5D, "收入资金"),
        CartoonIconDef("excluded_advance", Icons.Rounded.Handshake, "垫付代付", 0xFF7B5D96, "收入资金"),
        CartoonIconDef("excluded_loan", Icons.AutoMirrored.Rounded.ReceiptLong, "借还往来", 0xFF635E99, "收入资金"),

        // 账本与关联人
        CartoonIconDef("ledger_daily", Icons.Rounded.Book, "日常账本", 0xFF2E7866, "账本人物"),
        CartoonIconDef("ledger_travel", Icons.Rounded.Luggage, "旅行账本", 0xFF3F779C, "账本人物"),
        CartoonIconDef("ledger_social", Icons.Rounded.Redeem, "人情账本", 0xFFB86C52, "账本人物"),
        CartoonIconDef("ledger_tech", Icons.Rounded.Laptop, "数码账本", 0xFF5A6B99, "账本人物"),
        CartoonIconDef("ledger_work", Icons.Rounded.Work, "工作报销", 0xFF3A7B70, "账本人物"),
        CartoonIconDef("person_family", Icons.Rounded.Group, "家人", 0xFFB36373, "账本人物"),
        CartoonIconDef("person_dad", Icons.Rounded.Person, "爸爸", 0xFF4674A0, "账本人物"),
        CartoonIconDef("person_mom", Icons.Rounded.Face, "妈妈", 0xFFB56978, "账本人物"),
        CartoonIconDef("person_love", Icons.Rounded.Favorite, "伴侣", 0xFFC2586E, "账本人物"),
        CartoonIconDef("person_friend", Icons.Rounded.Group, "朋友", 0xFF48749E, "账本人物"),
        CartoonIconDef("person_buddy", Icons.Rounded.Group, "发小", 0xFF5A6C9C, "账本人物"),
        CartoonIconDef("person_foodbuddy", Icons.Rounded.RamenDining, "饭搭子", 0xFFB3823D, "账本人物"),
        CartoonIconDef("person_work", Icons.Rounded.Work, "同事", 0xFF327A6E, "账本人物"),
        CartoonIconDef("person_team", Icons.Rounded.Celebration, "团队", 0xFFB38840, "账本人物"),

        // 消费平台与支付账户
        CartoonIconDef("plat_offline", Icons.Rounded.Storefront, "线下门店", 0xFF2E7A6E, "平台账户"),
        CartoonIconDef("plat_meituan", Icons.Rounded.LocalMall, "美团", 0xFFB58A28, "平台账户"),
        CartoonIconDef("plat_taobao", Icons.Rounded.ShoppingBag, "淘宝天猫", 0xFFC4642E, "平台账户"),
        CartoonIconDef("plat_jd", Icons.Rounded.ShoppingCart, "京东", 0xFFC24B48, "平台账户"),
        CartoonIconDef("plat_pdd", Icons.Rounded.LocalMall, "拼多多", 0xFFC25252, "平台账户"),
        CartoonIconDef("plat_douyin", Icons.Rounded.MusicNote, "抖音", 0xFF46555C, "平台账户"),
        CartoonIconDef("plat_fresh", Icons.Rounded.LocalGroceryStore, "山姆盒马", 0xFF25808E, "平台账户"),
        CartoonIconDef("plat_ride", Icons.Rounded.DirectionsCar, "网约车", 0xFFB8792A, "平台账户"),
        CartoonIconDef("plat_app", Icons.Rounded.Smartphone, "App官网", 0xFF665D9E, "平台账户"),
        CartoonIconDef("plat_direct", Icons.Rounded.Bolt, "直转", 0xFF3A8258, "平台账户"),
        CartoonIconDef("pay_wechat", Icons.Rounded.AccountBalanceWallet, "微信", 0xFF1F8757, "平台账户"),
        CartoonIconDef("pay_wechat_fund", Icons.Rounded.Savings, "零钱通", 0xFF2D7D6E, "平台账户"),
        CartoonIconDef("pay_alipay", Icons.Rounded.AccountBalanceWallet, "支付宝", 0xFF2A6EC4, "平台账户"),
        CartoonIconDef("pay_yuebao", Icons.Rounded.Savings, "余额宝", 0xFFC26444, "平台账户"),
        CartoonIconDef("pay_licaitong", Icons.Rounded.ShowChart, "理财通", 0xFF327AA8, "平台账户"),
        CartoonIconDef("pay_ant_wealth", Icons.Rounded.TrendingUp, "蚂蚁理财", 0xFF2B6EB5, "平台账户"),
        CartoonIconDef("pay_huabei", Icons.Rounded.CreditCard, "花呗", 0xFF2682B5, "平台账户"),
        CartoonIconDef("pay_baitiao", Icons.Rounded.CreditCard, "白条", 0xFFC24B48, "平台账户"),
        CartoonIconDef("pay_cash", Icons.Rounded.Payments, "现金", 0xFF42845A, "平台账户"),
        CartoonIconDef("bank_cmb", Icons.Rounded.AccountBalance, "招行", 0xFFC24C48, "平台账户"),
        CartoonIconDef("bank_icbc", Icons.Rounded.AccountBalance, "工行", 0xFFB54242, "平台账户"),
        CartoonIconDef("bank_ccb", Icons.Rounded.AccountBalance, "建行", 0xFF2B62A8, "平台账户"),
        CartoonIconDef("bank_abc", Icons.Rounded.AccountBalance, "农行", 0xFF1E7B6B, "平台账户"),
        CartoonIconDef("bank_boc", Icons.Rounded.AccountBalance, "中行", 0xFFA83E3E, "平台账户"),
        CartoonIconDef("bank_bocom", Icons.Rounded.AccountBalance, "交行", 0xFF384B8C, "平台账户"),
        CartoonIconDef("card_credit", Icons.Rounded.CreditCard, "信用卡", 0xFFB8546E, "平台账户"),
        CartoonIconDef("card_visa", Icons.Rounded.Public, "Visa", 0xFF2F3E7A, "平台账户"),
        CartoonIconDef("card_mastercard", Icons.Rounded.CreditCard, "万事达", 0xFFC26A26, "平台账户"),
        CartoonIconDef("card_stored", Icons.Rounded.ConfirmationNumber, "储值卡", 0xFFB88332, "平台账户"),
        CartoonIconDef("card_coffee", Icons.Rounded.LocalCafe, "餐饮卡", 0xFF7D665B, "平台账户")
    )

    val allIcons: List<CartoonIconDef> = originalIcons + iconNames.filterKeys { it.startsWith("motif_") }.map { (key, name) ->
        CartoonIconDef(key, Icons.Rounded.HelpOutline, name, 0xFF34796A, iconArt.getValue(name).group)
    }
    val groups = allIcons.map { it.group }.distinct()

    fun search(query: String, group: String): List<CartoonIconDef> {
        val term = query.trim()
        if (term.isEmpty()) return allIcons.filter { it.group == group }
        return allIcons.filter { icon ->
            icon.label.contains(term, true) || icon.key.contains(term, true) ||
                iconNames[icon.key]?.let { iconArt[it]?.keywords?.contains(term, true) } == true
        }
    }

    private val byKey: Map<String, CartoonIconDef> = allIcons.associateBy { it.key }

    fun vectorFor(key: String): ImageVector = when (key) {
        "pending_help" -> Icons.Rounded.HelpOutline
        else -> byKey[key]?.vector ?: Icons.AutoMirrored.Rounded.ReceiptLong
    }

    val swatches = linkedMapOf(
        0xFF2E7866L to "玉青", 0xFF4C6F8CL to "雾蓝", 0xFFB38534L to "金黄", 0xFFC24B42L to "朱红",
        0xFF3D8563L to "松绿", 0xFF2E8594L to "湖蓝", 0xFF566B9AL to "靛蓝", 0xFF6B5FA6L to "藤紫",
        0xFF9F5A74L to "玫红", 0xFFB86A42L to "赭橙", 0xFF7D6959L to "栗棕", 0xFF5D7278L to "青灰"
    )
    val candyColors: List<Long> = swatches.keys.toList()
}

/**
 * 随 4 套主题自动切换容器形制的矢量图标徽章（零系统 Emoji）：
 * - JADE_MIST（云岫玉露）：柔圆玉雾底 + 极细青玉描边
 * - STAR_ORBIT（玄天星象）：深玄正圆星轨环 + 月白/色光矢量图标
 * - INK_SEAL（素笺道卷）：方圆宣纸印章框 + 1dp 细墨边 + 克制松烟/竹青矢量图标
 * - LIQUID_DROP（青碧琉璃）：通透圆润琉璃滴 + 高对比度纯色图标
 */
@Composable
fun CartoonIconBadge(
    iconKey: String,
    colorHex: Long,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val baseColor = categoryColor(colorHex)


    when (design.iconBadgeStyle) {
        IconBadgeStyle.JADE_MIST -> {
            // 云岫玉露：青瓷暖白立体浮釉（顶高光 + 底层暖影 + 彩釉主图标）
            val shape = RoundedCornerShape(size * 0.34f)
            Box(
                modifier = modifier
                    .size(size)
                    .shadow(
                        elevation = 3.dp,
                        shape = shape,
                        ambientColor = baseColor.copy(alpha = 0.25f),
                        spotColor = baseColor.copy(alpha = 0.28f)
                    )
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                design.iconBadgeBg,
                                baseColor.copy(alpha = 0.10f),
                                baseColor.copy(alpha = 0.22f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                design.iconBadgeBg.copy(alpha = 0.95f),
                                design.iconBadgeBorder ?: baseColor.copy(alpha = 0.32f)
                            )
                        ),
                        shape = shape
                    ),
                contentAlignment = Alignment.Center
            ) {
                LayeredMotif(iconKey, baseColor, size, design.iconBadgeStyle)
            }
        }

        IconBadgeStyle.STAR_ORBIT -> {
            // 玄天星象：黑曜圆章 + 鎏金浮雕双层高光
            val goldTint = design.iconBadgeBorder ?: ext.goldAccent
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(design.iconBadgeBg, design.iconBadgeBgEnd)
                        )
                    )
                    .border(
                        width = 1.1.dp,
                        brush = Brush.linearGradient(
                            listOf(goldTint.copy(alpha = 0.72f), ext.cardBorder, goldTint.copy(alpha = 0.35f))
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                LayeredMotif(iconKey, baseColor, size, design.iconBadgeStyle)
            }
        }

        IconBadgeStyle.INK_SEAL -> {
            // 素笺道卷：宣纸方玺 + 1dp 细墨框 + 松烟墨/朱砂立体落印
            val shape = RoundedCornerShape(size * 0.16f)
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            listOf(design.iconBadgeBg, design.iconBadgeBgEnd)
                        )
                    )
                    .border(1.dp, design.iconBadgeBorder ?: ext.cardBorder, shape),
                contentAlignment = Alignment.Center
            ) {
                LayeredMotif(iconKey, baseColor, size, design.iconBadgeStyle)
            }
        }

        IconBadgeStyle.LIQUID_DROP -> {
            // 青碧琉璃：半透明冰青折射晶滴 + 顶部亮斑
            Box(
                modifier = modifier
                    .size(size)
                    .shadow(
                        elevation = 3.dp,
                        shape = CircleShape,
                        ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        spotColor = ext.goldAccent.copy(alpha = 0.25f)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                design.iconBadgeBg,
                                baseColor.copy(alpha = 0.16f),
                                ext.goldAccent.copy(alpha = 0.20f)
                            )
                        )
                    )
                    .border(
                        1.1.dp,
                        Brush.verticalGradient(
                            listOf(
                                design.iconBadgeBg.copy(alpha = 0.95f),
                                design.iconBadgeBorder ?: MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            )
                        ),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                LayeredMotif(iconKey, baseColor, size, design.iconBadgeStyle)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconAndColorPickerSection(
    selectedIconKey: String,
    selectedColorHex: Long,
    onIconSelected: (String) -> Unit,
    onColorSelected: (Long) -> Unit
) {
    val design = LocalTuanJiDesign.current
    val initialGroup = remember(selectedIconKey) {
        CartoonIconCatalog.allIcons.firstOrNull { it.key == selectedIconKey }?.group
            ?: CartoonIconCatalog.groups.first()
    }
    var selectedGroup by remember { mutableStateOf(initialGroup) }
    var query by remember { mutableStateOf("") }
    val groupIcons = remember(selectedGroup, query) {
        CartoonIconCatalog.search(query, selectedGroup)
    }

    Column {
        Text("选择配色", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CartoonIconCatalog.swatches.forEach { (hex, name) ->
                val isSelected = hex == selectedColorHex
                Box(
                    Modifier.size(48.dp)
                        .semantics { contentDescription = name }
                        .selectable(isSelected, role = Role.RadioButton) { onColorSelected(hex) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape)
                            .border(if (isSelected) design.cardBorderWidth * 3 else design.cardBorderWidth,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                            .padding(5.dp).clip(CircleShape).background(categoryColor(hex))
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        androidx.compose.material3.OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text("搜图标、别名或编号") }, modifier = Modifier.fillMaxWidth()
        )
        if (groupIcons.isEmpty()) Text("未找到匹配图标")
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CartoonIconCatalog.groups.forEach { grp ->
                TuanJiFilterChip(
                    selected = query.isBlank() && selectedGroup == grp,
                    onClick = { selectedGroup = grp; query = "" },
                    label = { Text(grp, maxLines = 1, softWrap = false) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            groupIcons.forEach { def ->
                val isSelected = def.key == selectedIconKey
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .border(
                            width = if (isSelected) design.cardBorderWidth * 2 else 0.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = MaterialTheme.shapes.small
                        )
                        .semantics { contentDescription = def.label }
                        .selectable(isSelected, role = Role.RadioButton) { onIconSelected(def.key) },
                    contentAlignment = Alignment.Center
                ) {
                    CartoonIconBadge(iconKey = def.key, colorHex = selectedColorHex, size = 40.dp)
                }
            }
        }
    }
}
