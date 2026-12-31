"""Rebuild public tests from constants only. No workbook, clock or user input."""
from collections import Counter
from datetime import date, timedelta
from hashlib import sha256
import json
from pathlib import Path
import random
import sys

ROOT = Path(__file__).resolve().parents[1]
BILLS = "app/src/test/resources/real-bill/"
ASSETS = "app/src/androidTest/assets/"
CORPUS = "engine/bookkeeping/src/test/resources/bookkeeping-expressions.tsv"
SEED = 73019
TODAY = date(2025, 3, 18)
ZONE = "Asia/Shanghai"
LABELS = {"EXPENSE": "支出", "INCOME": "收入", "EXCLUDED": "不计收支"}

# Category vocabulary follows CategoryMatcher. Each scenario supplies the
# amount in cents, a date offset and independent wording for the parser.
SCENES = [
    ("餐饮美食", "奶茶咖啡", "月鲸馆", 1347, 0, "今天在月鲸馆喝咖啡花了{}元"),
    ("交通出行", "打车网约车", "云帆车社", 4672, 1, "昨天云帆车社打车{}元"),
    ("居家生活", "水电燃气", "星礁水站", 8314, 2, "前天星礁水站交水费{}元"),
    ("日用购物", "服饰鞋包", "绒云铺", 17326, 0, "绒云铺买鞋{}元用微信支付"),
    ("餐饮美食", "三餐正餐", "方舟食堂", 2120, 1, "昨天方舟食堂午餐{}元"),
    ("医疗健康", "看病买药", "蓝苔诊所", 7523, 2, "前天蓝苔诊所挂号费{}元"),
    ("交通出行", "打车网约车", "云帆车社", 3510, 2, "前天在云帆车社叫网约车花了{}元"),
    ("交通出行", "地铁公交", "光舟站", 430, 0, "今天在光舟站坐地铁扣了{}元"),
    ("教育学习", "学费培训", "雨弦学堂", 63500, 1, "昨天雨弦学堂课程花了{}元"),
    ("数字订阅", "云盘软件", "冬青盘", 1888, 0, "冬青盘云盘续费{}元"),
    ("休闲娱乐", "电影演出", "风贝剧场", 6512, 2, "前天风贝剧场买电影票{}元"),
    ("日用购物", "数码电子", "微光工房", 31709, 1, "昨天微光工房买耳机{}元"),
    ("餐饮美食", "买菜做饭", "云莓集", 3896, 0, "今天云莓集买菜支付宝付了{}元"),
    ("居家生活", "房租房贷", "木星小屋", 237500, 1, "昨天交木星小屋房租{}元"),
    ("交通出行", "打车网约车", "云帆车社", 1739, 0, "今天云帆车社出租车{}元"),
    ("餐饮美食", "聚餐宵夜", "绯月炉", 16450, 0, "绯月炉吃火锅花掉{}元"),
    ("保险保障", "商业保险", "萤光社", 41300, 2, "前天在萤光社交意外险{}元"),
    ("育儿成长", "母婴用品", "泡泡坊", 21745, 1, "昨天泡泡坊奶粉{}元"),
    ("休闲娱乐", "运动健身", "旋叶馆", 9920, 0, "在旋叶馆健身付了{}元"),
    ("交通出行", "加油停车", "月壤车场", 870, 1, "昨天在月壤车场停车花费{}元"),
    ("数字订阅", "影音会员", "纸舟台", 3199, 2, "前天纸舟台视频会员{}元"),
    ("日用购物", "日用百货", "沙漏便利店", 2711, 0, "沙漏便利店购物{}元"),
    ("居家生活", "话费宽带", "棉云通信", 5900, 1, "昨天棉云通信充话费{}元"),
    ("宠物育儿", "宠物口粮", "彗尾铺", 14112, 2, "前天彗尾铺买猫粮{}元"),
    ("人情社交", "孝敬长辈", "松塔家", 36100, 0, "在松塔家给爸妈生活费{}元"),
    ("日用购物", "美妆护肤", "雾彩屋", 10970, 17, "3月1日在雾彩屋买护肤品{}元"),
    ("职业收入", "工资薪水", "环月社", 731200, 1, "昨天环月社工资到账{}元"),
    ("职业收入", "奖金绩效", "画星组", 85300, 0, "今天收到画星组奖金{}元"),
    ("职业收入", "副业兼职", "云笛社", 43580, 2, "前天云笛社兼职收入{}元"),
    ("理财收益", "利息分红", "泡影行", 321, 0, "泡影行利息到账{}元"),
    ("信用还款", "信用卡还款", "风谷银行", 46800, 18, "2月28日在风谷银行还信用卡{}元"),
    ("资金划转", "提现充值", "纸月台", 64750, 1, "昨天纸月台提现{}元"),
]
EXCLUSIONS = [
    ("资金划转", "账户互转", "星屿转存"),
    ("信用还款", "信用卡还款", "风谷还款"),
    ("往来垫付", "帮人代付/AA垫付", "月船垫付"),
    ("冲减演练", "退款", "白帆退货"),
    ("冲减演练", "报销", "紫舟差旅"),
]
PAYMENTS = [
    ("微信支付", "月鲸零钱"), ("星卡通", "风谷借记卡(9401)"),
    ("支付宝", "星屿余额"), ("银联", "风谷信用卡(9402)"),
    ("现金", "云朵零钱包"), ("储值卡", "星霜会员卡"),
]


def make_bills():
    rng = random.Random(SEED)
    rows, cases = [], []

    def add(root, category, merchant, cents, day, payment):
        channel, account = payment
        row = dict(sampleId=f"orbit-{len(rows)+1:03}", date=day.isoformat(), direction=root,
                   amountCents=cents, merchant=merchant, account=account, channel=channel,
                   categoryL1=category[0], categoryL2=category[1])
        rows.append(row)
        return row

    def direction(parent):
        if parent in {"信用还款", "资金划转"}:
            return "EXCLUDED"
        return "INCOME" if parent in {"职业收入", "理财收益"} else "EXPENSE"

    for index, (parent, leaf, shop, cents, offset, template) in enumerate(SCENES):
        payment = rng.choice(PAYMENTS)
        if "微信" in template:
            payment = PAYMENTS[0]
        elif "支付宝" in template:
            payment = PAYMENTS[2]
        elif parent == "信用还款":
            payment = PAYMENTS[3]
        row = add(direction(parent), (parent, leaf), shop, cents, TODAY - timedelta(days=offset), payment)
        cases.append(dict(id=f"say-{index+1:02}", text=template.format(f"{cents//100}.{cents%100:02}"),
                          expected=dict(rootType=row["direction"], amountCents=row["amountCents"],
                                        categoryName=row["categoryL2"], occurredDate=row["date"]),
                          source={key: row[key] for key in ("sampleId", "merchant", "categoryL2")}))

    # Include sparse months, both sides of two boundaries and missing merchants.
    days = [date(2024, 12, 31), date(2025, 1, 1), date(2025, 2, 28), date(2025, 3, 1)]
    days += [date(year, month, rng.randint(1, 17)) for year, month in
             [(2023, 6), (2024, 4), (2024, 12), (2025, 1), (2025, 2), (2025, 3)] for _ in range(34)]
    for i, day in enumerate(days):
        parent, leaf, shop, *_ = SCENES[i % len(SCENES)]
        root = direction(parent)
        if i % 7 == 0:
            parent, leaf, shop = EXCLUSIONS[(i // 7) % len(EXCLUSIONS)]
            root = "EXCLUDED"  # Offset requests must never inflate ordinary income.
        elif i % 19 == 0:
            parent, leaf, shop = "待核星区", "紫月票", ""
        elif day == date(2025, 2, 28):
            parent, leaf, shop = "日用购物", "数码电子", "织星商城"
        cents = rng.randint(1, 4900) * 100 if i % 4 == 0 else rng.randint(1, 84000)
        add(root, (parent, leaf), shop, cents, day, rng.choice(PAYMENTS))
    rejects = [
        ("云莓集昨天那笔退款到账13.27元", "REJECTED", "退款关联原单"),
        ("紫舟差旅报销到账321.65元", "REJECTED", "报销冲减"),
        ("从微信转了461元到自己的银行卡", "REJECTED", "本人划转"),
        ("从支付宝转了八百到银行卡", "REJECTED", "本人划转大写金额"),
        ("云帆车社车费91.27元，三人AA", "REJECTED", "不自动分摊"),
        ("星绘课程231元，暂不记账", "REJECTED", "明确不要写入"),
    ]
    return rows, dict(fixtureVersion=2, referenceDate=TODAY.isoformat(), referenceTime="12:00",
                      timezone=ZONE, bookkeepingCases=cases,
                      rejectionCases=[dict(id=f"skip-{i}", text=text, localAction=action,
                                           modelExpectedAction="chat", reason=reason)
                                      for i, (text, action, reason) in enumerate(rejects, 1)])


def encode(data):
    return (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode()


def summarize(rows):
    def buckets(width):
        result = {}
        for row in rows:
            group = result.setdefault(row["date"][:width], dict.fromkeys(["count", *LABELS], 0))
            group["count"] += 1
            group[row["direction"]] += row["amountCents"]
        return result

    def totals(group):
        return dict(count=len(group), amountCents=sum(r["amountCents"] for r in group))

    def values(key):
        return [r[key] for r in rows if r[key] != ""]

    by_root = {key: [r for r in rows if r["direction"] == key] for key in LABELS}
    dates, amounts = values("date"), values("amountCents")
    stats = dict(count=len(rows), directionCounts=Counter(values("direction")),
                 directionAmountsCents={k: totals(group)["amountCents"] for k, group in by_root.items()},
                 monthly=buckets(7), channelCounts=Counter(values("channel")),
                 l1Counts=Counter(r["direction"] + ":" + r["categoryL1"] for r in rows),
                 merchantDistinct=len(set(values("merchant"))), dateMin=min(dates), dateMax=max(dates),
                 rowsSha256=sha256(encode(rows)).hexdigest())
    sample = encode(dict(fixtureVersion=2, seed=SEED, count=len(rows), stats=stats, rows=rows))
    dataset = dict(
        fixtureVersion=2, sourceFile="synthetic:sample_rows.json", sourceSha256=sha256(sample).hexdigest(),
        rowCount=len(rows), columns=[dict(name=k, filled=len(values(k)), distinct=len(set(values(k))),
                                         types={"integer" if k == "amountCents" else "string": len(values(k))})
                                     for k in rows[0]],
        date=dict(min=min(dates), max=max(dates), formats={"yyyy-MM-dd": len(rows)},
                  yearCounts=Counter(d[:4] for d in dates)),
        directions={LABELS[k]: totals(group) for k, group in by_root.items()},
        amount=dict(minCents=min(amounts), maxCents=max(amounts), totalCents=sum(amounts),
                    zeroCount=amounts.count(0), negativeCount=sum(c < 0 for c in amounts),
                    integerCount=sum(c % 100 == 0 for c in amounts), moreThanTwoDecimalsCount=0,
                    buckets=Counter(f"10^{len(str(c))-1} cents" for c in amounts)),
        yearly=buckets(4), monthly=buckets(7),
        l1ByDirection={k: [dict(name=name, **totals([r for r in group if r["categoryL1"] == name]))
                           for name in sorted({r["categoryL1"] for r in group})]
                       for k, group in by_root.items()})
    return sample, encode(dataset)


# The alias targets (e.g. 饮品) must be the engine's literal vocabulary.
CATEGORIES = """EXPENSE 餐饮食品 做饭食材 饮品 水果 饭店 预制代餐 外卖
EXPENSE 通讯数码 数码产品 话费 网费 星图配件
EXPENSE 居住生活 房租房贷 露台修整 灯具耗材 暖房杂支
EXPENSE 日用购物 日用百货 家具家电 星港包裹 织物清洗
EXPENSE 交通出行 打车 公交地铁 火车 飞艇租用
EXPENSE 服饰美妆 服饰鞋包 舞台妆品 布艺配饰 头饰材料
EXPENSE 云端服务 AI工具 软件服务 星图存储 模拟机时
EXPENSE 健康舱 药品器械 看病诊疗 护目配镜 太空体检
EXPENSE 学苑 学杂费 琴谱课本 纸张文具 模拟实验
EXPENSE 防护舱 保险费 护具更换 灭火器材 防风装备
EXPENSE 礼遇 礼金红包 纪念徽章 节庆礼盒 访客招待
EXPENSE 微型农场 育苗箱 灌溉管 营养土 种球包
EXPENSE 观星社 镜片滤光 天幕租赁 星空底片 户外营灯
EXPENSE 布偶工坊 棉线耗材 布偶填芯 设计草图 染色试片
EXPENSE 休息舱 舞台演出 复古玩具 桌游租赁 光影展览
INCOME 工作报酬 工资收入 试演酬金 手作酬劳 编曲酬金
INCOME 校园补助 奖助学金 星港补贴 工坊津贴
INCOME 展品流转 原画售出 玩偶寄售 乐谱授权 云朵印章
INCOME 其他入账 作品分成 宇航资助 云端礼金
EXCLUDED 舱间调度 卡包移存 票券移存 备用金调度
EXCLUDED 代办款项 垫付回款 代收票款 集体订货
EXCLUDED 内部核销 工具借还 场租核销 展位核销
"""

ACCOUNTS = """DEBIT_CARD 星港农业银行储蓄卡(0911) 星港农业银行储蓄卡(0912) 星港建设银行储蓄卡(0913) 星港工商银行储蓄卡(0914) 星港招商银行储蓄卡(0915) 星港招商银行储蓄卡(0916) 星港招商银行储蓄卡(0917)
CREDIT 星港工商银行信用卡(0918) 星港招商银行万事达信用卡 星港花呗 星港京东白条 星港抖音月付 星港分期
E_WALLET 星港微信零钱 星港支付宝余额 星港零钱通 星港白鸽钱包 星港绿萤钱包 星港蓝鲸钱包 星港珊瑚钱包
INVESTMENT 星港余额宝 星港理财通 星港月光计划 星港纸舟计划
STORED_VALUE 星港京东超市卡 星港影券卡 星港餐票卡 星港停车卡 星港茶饮卡
CASH 星港现金 月岛备用金 飞船零用金
"""

NOTES = """2025年02月01日 08:16
商品名称 规格 数量 实付(￥) 原价(￥)
月影萝卜 袋 x1 3.52 4.70
云纹番茄 盒 ×2 7.28 8.10
星果蓝莓 袋 x1 8.10 9.60
银叶菠菜 把 x1 3.20 3.70
卷云菇 盒 x1 5.00 6.00
环形豆腐 包 x1 4.60 5.50
星屑豆芽 袋 x1 2.50 3.20
2025年02月01日 08:16
费用项目 实付(￥)
配送费 2.35
包装费 0.45

2025年02月04日 09:21
淘宝买星绘礼品卡花了81.26元，用于购买 Claude，支付宝农行卡支付

2025年02月07日 10:33
星港助学金收到735元，工行卡入账

2025年02月09日 11:08
美团订外卖花费23.86元，微信农行卡付

2025年02月10日 12:06
喜茶买矿泉水0.73元，用微信建行卡

2025年02月11日 13:04
星巴克牛奶实付4.26元，支付宝建行卡支付

2025年02月12日 14:02
在小行星馆吃火锅花了98.52元，用农行卡

2025年02月13日 15:43
给阿弦发礼金红包315元，用微信农行卡支付

2025年02月14日 16:28
星图软件续费42.36元，招行万事达支付

2025年02月15日 17:16
蜜雪冰城买水0.88元，微信建行卡付款

2025年02月16日 18:24
喜茶奶茶花了12.07元，建行卡扣款

2025年02月17日 19:17
买燕麦21.63元，用星港京东超市卡支付

2025年02月18日 20:22
买全麦面包花了26.44元，用星港京东超市卡

2025年02月19日 21:03
天猫买牛奶花费45.67元，通过支付宝农行卡支付

2025年02月20日 22:55
拼多多买香蕉13.82元，花呗支付
"""


def expressions():
    """Independent parser examples. Each tuple describes one utterance and its oracle."""
    lines = ["id\tgroup\ttext\toutcome\tintent\tamounts_cents\tdirections\tdates\tprecisions\tnote"]
    groups = ["daily", "income", "time", "quantity", "discount", "multi", "colloquial_decimal", "counterexample"]
    counts = Counter()
    seen = set()

    def emit(group, text, *fields):
        if text in seen:
            raise ValueError("duplicate expression")
        seen.add(text)
        counts[group] += 1
        code = "JKLNPURW"[groups.index(group)] + f"{counts[group]:02}"
        lines.append("\t".join([code, group, text, *fields, f"星港演练-{group}"]))

    def book(group, text, cents, direction="EXPENSE", day="2026-12-19", precision="DATE_ONLY"):
        emit(group, text, "BOOK", "CREATE", str(cents), direction, day, precision)

    for text, cents in [
        ("木星港买花土27元", 2700), ("给云舟修灯花了63.42元", 6342),
        ("星鲸馆门票￥137", 13700), ("白砂站地铁扣费4.83", 483),
        ("纸鸢社租琴支付56块", 5600), ("星空毯花掉146元", 14600),
        ("微信付星绘展板82.13元", 8213), ("给木偶换线12元整", 1200),
        ("绒叶铺买外套花了271", 27100), ("星港夜市烤饼7.4块", 740),
        ("火星车停车花费11元", 1100), ("支付宝扫了29.75买滤镜", 2975),
        ("小月台早饭是16.23元", 1623), ("流星集买牛奶8.6元", 860),
        ("花了307元买星图仪", 30700), ("交云港水费￥93.2", 9320),
        ("耳机维修支出48块钱", 4800), ("月湾打车共计22.45元", 2245),
        ("买灯罩付款71元", 7100), ("云顶食堂午餐人民币15.07元", 1507),
        ("书摊买光谱图花掉42.56", 4256), ("游船票花费一百二十元", 12000),
        ("月湾挂号费二十六块", 2600), ("补缴星链宽带315.6元", 31560),
        ("现金买风铃花87块", 8700), ("星丘旅舍房租1,982元", 198200),
        ("记下纸船码头摆渡费5.32元", 532), ("星河球馆场租一共273元", 27300),
    ]:
        book("daily", text, cents)

    for text, cents in [
        ("月舟社工资6483元", 648300), ("星绘奖金到账834.7元", 83470),
        ("画稿收入274.16元", 27416), ("星象课收到助学金919元", 91900),
        ("云萝铺卖出旧灯94块", 9400), ("星环乐团发薪三千七百元", 370000),
        ("进账17.63元来自纸雕摊", 1763), ("演奏收款325元", 32500),
        ("卖出星空贴纸赚了72.9元", 7290), ("绘图兼职到账618元", 61800),
        ("收到船票补贴182元", 18200), ("晨光组发放奖金765块", 76500),
        ("云岛分红392.02元", 39202), ("工坊收益53.48元", 5348),
        ("星盘租用收入共215元", 21500), ("铃兰社工资打来6288元", 628800),
        ("手工课酬劳到账93.7元", 9370), ("画册版税收入8,316元", 831600),
        ("收到云图社稿酬一千元", 100000), ("星桥商亭收款49.08元", 4908),
        ("收到飞船模型尾款312元", 31200), ("摊位今天进账189元", 18900),
        ("手绘周边赚了295块", 29500), ("银月社工资补发663元", 66300),
        ("云卷计划收益0.47元", 47), ("星港展位收入158,620.35元", 15862035),
    ]:
        book("income", text, cents, "INCOME")

    for when, purpose, day, precision in [
        ("昨天下午三点半", "修星图", "2026-12-18", "MINUTE"),
        ("前天早上八点", "寄画册", "2026-12-17", "MINUTE"),
        ("今天晚上九点半", "装门铃", "2026-12-19", "MINUTE"),
        ("2026年1月1日 13:22", "交会费", "2026-01-01", "MINUTE"),
        ("2024-02-29 16:45", "贴窗膜", "2024-02-29", "MINUTE"),
        ("2025年12月31日 20:09", "吃年糕", "2025-12-31", "MINUTE"),
        ("3月6号上午十点半", "打车去星港", "2026-03-06", "MINUTE"),
        ("9月17日 09:20", "配门卡", "2026-09-17", "MINUTE"),
        ("2026-11-08 08:51", "蒸点心", "2026-11-08", "MINUTE"),
        ("11:26", "买卷纸", "2026-12-19", "MINUTE"),
        ("前天07:08:39", "印照片", "2026-12-17", "SECOND"),
        ("昨天14:26", "买花盆", "2026-12-18", "MINUTE"),
        ("2025-02-29", "买乐谱", "INVALID", "DATE_ONLY"),
        ("2026年4月31日", "交停车费", "INVALID", "DATE_ONLY"),
    ]:
        n = 47 + counts["time"]
        book("time", f"{when} {purpose}花费{n}.18元", n * 100 + 18, day=day, precision=precision)
        book("time", f"{when} 星舟{purpose}补贴到账{n+10}元", (n+10) * 100, "INCOME", day, precision)

    items = ["瓶星河汽水", "张月轮票", "盒微光笔", "杯云岛茶", "份火星饭", "个纸星球",
             "包星盐", "件风衣", "本航行志", "袋灯芯", "支画笔", "套茶具", "斤山莓"]
    for i, item in enumerate(items, 1):
        unit, product = item[0], item[1:]
        if unit in "瓶张盒杯份个包件本袋支斤":
            book("quantity", f"买{i+1}{item}每{unit}{i+4}.5元", (i+1)*((i+4)*100+50))
        else:
            book("quantity", f"买{i}{item}总共{11*i+2}元", (11*i+2)*100)
        if i % 3 == 0:
            book("quantity", f"星港{product}单价{i+8}元，数量{15-i}", (i+8)*(15-i)*100)
        else:
            book("quantity", f"星港订了{15-i}{item}，合计{8*i+9}.54元", (8*i+9)*100+54)
        price = 33 + i * 7
        offer = ["积分抵扣", "优惠", "满30减"][i % 3]
        book("discount", f"{product}原价{price}元{offer}{i}元，实付{price-i}元", (price-i)*100)
        if i % 2:
            book("discount", f"{product}标价{price}元打8折，实付{price*8//10}.{price*8%10}元", price*80)
        else:
            book("discount", f"星港买{product}标价{price}.8元，用券减5元，实际支付{price-5}.8元", (price-5)*100+80)
        book("multi", f"昨天买{item[1:]}{price}元，今天摆渡{2+i}.3元",
             f"{price*100}|{(2+i)*100+30}", "EXPENSE|EXPENSE", "2026-12-18|2026-12-19", "DATE_ONLY|DATE_ONLY")
        book("multi", f"星舟奖金{price*3}元，买{item[1:]}{price}元，地铁{3+i}元",
             f"{price*300}|{price*100}|{(3+i)*100}", "INCOME|EXPENSE|EXPENSE",
             "2026-12-19|2026-12-19|2026-12-19", "DATE_ONLY|DATE_ONLY|DATE_ONLY")

    for text, cents in [
        ("云台烤饼六块七", 670), ("月港拼车二十三块四", 2340),
        ("星帆外卖三十一块八毛", 3180), ("雨叶咖啡十七元六角", 1760),
        ("半月面包八块五毛二分", 852), ("小舟买水三块零六分", 306),
        ("放映票花了四十七块", 4700), ("茶点摊付了五角", 50),
        ("打字纸九毛钱", 90), ("织布线付一块二毛", 120),
        ("云顶纪念章四块八", 480), ("天幕布一百三十六元", 13600),
        ("星港餐费二百零三块", 20300), ("飞行服两千四百元", 240000),
        ("雾灯电池37块6", 3760), ("星球钥匙扣5块2毛", 520),
        ("太空豆0.08块", 8), ("沙漏果汁六元三角", 630),
        ("星河书页一元五角三分", 153), ("云猫粮一百二十一块九", 12190),
        ("小纸船八毛六分", 86), ("月光剧座门票46.80块", 4680),
        ("付了十九块七买蜡烛", 1970), ("给飞船打气九块九毛", 990),
        ("星港拌面13块5毛7分", 1357), ("纸灯罩花了七十二块三", 7230),
    ]:
        book("colloquial_decimal", text, cents)

    book("counterexample", "订单号0000000000000000 星台午饭实付31.45元", 3145)
    book("counterexample", "星舟还信用卡823元", 82300, "EXCLUDED")
    book("counterexample", "星环互转621元", 62100, "EXCLUDED")
    book("counterexample", "给云港社垫付98.61元", 9861, "EXCLUDED")
    for intent, texts in {
        "QUERY": ["月港晚餐大约47到63元", "星港今年餐饮花了多少", "哪天买的折叠梯", "上周地铁一共几笔", "查一下云舟消费明细",
                  "月湾昨天有多少支出", "统计灯塔租金", "什么时候交的船费", "这个月收入超过317元了吗"],
        "UPDATE": ["把云港早饭改为21.46元", "更正星台车费为61元", "上一笔应该是9.36元", "把日期改成前天",
                   "不对，是77块8", "修正刚才的星舟付款", "金额改为一百零六元"],
        "REFUND": ["云舟退款39.36元", "收到退款122元来自蓝岛", "星港展位退费531元", "纸灯店已退41块",
                   "星帆报销到账513元", "银沙站退钱19.73元", "蓝鲸退款申请通过"],
        "UNKNOWN": ["订单号000000000000000000000000", "星际早安", "云雀的羽毛", "灯塔刚刚关门", "星轨说明待补", "这是一条试写", "纸船进港",
                    "星港模型暂存", "云顶花房开业"],
        "CREATE": ["星港午饭8.173元", "星舟咖啡实付4.668元", "星饼5元或6元",
                   "买桌布32元和45元", "云港停车费6.207元"],
    }.items():
        for text in texts:
            emit("counterexample", text, "REJECT", intent, "-", "-", "-", "-")
    if len(seen) != 227:
        raise ValueError("expected 227 expressions")
    return ("\n".join(lines) + "\n").encode()


def generate():
    rows, cases = make_bills()
    sample, stats = summarize(rows)
    outputs = {
        CORPUS: expressions(),
        BILLS + "sample_rows.json": sample,
        BILLS + "dataset_stats.json": stats,
        BILLS + "natural_cases.json": encode(cases),
        ASSETS + "recent-accounts.txt": ACCOUNTS.encode(),
        ASSETS + "recent-categories.txt": CATEGORIES.encode(),
        ASSETS + "recent-notes.txt": NOTES.encode(),
    }
    manifest = dict(version=2, seed=SEED, referenceDate=TODAY.isoformat(), timezone=ZONE,
                    sha256={key: sha256(content).hexdigest() for key, content in outputs.items()})
    outputs[BILLS + "synthetic_manifest.json"] = encode(manifest)
    return outputs


def main():
    if sys.argv[1:] not in ([], ["--check"]):
        # Never echo an attempted local import path to a build log.
        print("usage: generate_synthetic_fixtures.py [--check]", file=sys.stderr)
        raise SystemExit(2)
    verify_only = bool(sys.argv[1:])
    outputs = generate()
    paths = [ROOT / key for key in outputs]
    for path in paths:
        if path.resolve() != path or not path.parent.is_dir() or (path.exists() and
                (not path.is_file() or path.stat().st_nlink != 1)):
            raise SystemExit("unsafe fixture destination")
    for path, data in zip(paths, outputs.values()):
        if verify_only:
            if not path.is_file() or path.read_bytes().replace(b"\r\n", b"\n") != data:
                raise SystemExit(f"fixture mismatch: {path.name}")
        else:
            path.write_bytes(data)
    print(f"synthetic fixtures: {len(outputs)} files, seed {SEED}")


if __name__ == "__main__":
    main()
