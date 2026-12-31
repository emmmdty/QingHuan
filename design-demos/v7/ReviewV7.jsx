// v7 Finalized Interactive Prototype — 1:1 Android Jetpack Compose Implementable.
// Finalized Decisions: Mine = Direct 3 Groups (14 items), Providers = Tap-row Switch + Right Edit,
// Bills = Same-row Month Pager + Calendar + 4-Tool Bar, Stats = Large Centered Chart + Top5 Progress Bars,
// Xuantian Star Mandala = High-contrast Concentric Star Orbits + Centered Core Metric (No dark-on-dark Yin-Yang).
{
  const seals = [
    ['招行 招商银行', 'gift', 'M7 8H17M7 12H17M7 16H17M10 8V16'],
    ['工行 工商银行', 'shop', 'M8 8H16M8 16H16M12 8V16'],
    ['建行 建设银行', 'subway', 'M16 8H9L7 12L9 16H16M12 12H17'],
    ['农行 农业银行', 'home', 'M12 18V7M8 9L12 12L16 9M8 13L12 16L16 13'],
    ['中行 中国银行', 'health', 'M8 9H16V15H8ZM12 6V18'],
    ['交行 交通银行', 'edu', 'M7 15L12 8L17 15M10 16L12 13L14 16'],
  ];
  collection('银行', seals.map(([name, pal, mark]) => [name, pal, oval(12, 12, 10), null, mark]));
  const badges = ['小叶', '星徽', '圆扣', '山岚', '小花', '双环', '月牙', '水纹'];
  const markings = [
    'M9 19Q8 12 16 13Q16 20 9 19M9 19L13 16',
    'M12 12L13 15H16L14 17L15 20L12 18L9 20L10 17L8 15H11Z',
    oval(12, 16, 2.5),
    'M6 19L11 13L15 18L17 16L19 19',
    'M12 16Q5 12 12 12Q19 12 12 16Q19 20 12 20Q5 20 12 16',
    oval(10, 16, 2.5) + oval(14, 16, 2.5),
    'M12 13Q9 18 16 18Q9 23 8 16Q8 13 12 13',
    'M7 15Q9 13 12 15T17 15M7 18Q9 16 12 18T17 18',
  ];
  collection(
    '成员',
    badges.map((label, i) => [
      label + ' 成员 头像 关联人',
      ['home', 'income', 'subway', 'edu', 'charity', 'shop', 'health', 'sub'][i],
      'M3 20C3 8 21 8 21 20Q12 23 3 20Z',
      oval(12, 6.5, 5),
      'M10 5L11 4',
      markings[i],
    ]),
  );

  const ICON_MAP = {
    food_rice: '饭店', food_bento: '面条', food_coffee: '咖啡', food_fruit: '苹果',
    food_hotpot: '聚餐', food_veggie: '菜篮', food_cake: '蛋糕', transport_car: '汽车',
    transport_subway: '公交', transport_taxi: '出租车', transport_flight: '飞机', transport_fuel: '加油',
    shop_bag: '手袋', shop_daily: '纸巾', shop_clothes: '上衣', shop_digital: '电脑',
    shop_phone: '手机', shop_beauty: '口红', home_house: '沙发', home_rent: '钥匙',
    home_utility: '水滴', home_wifi: '路由器', home_repair: '工具', sub_sparkle: '星星',
    sub_ai: '芯片', sub_video: '播放', sub_cloud: '云盘', fun_game: '游戏',
    fun_movie: '电影票', fun_travel: '山峰', fun_sport: '哑铃', health_pill: '胶囊',
    health_heart: '心电图', social_gift: '礼盒', social_dinner: '聚餐', social_family: '家人',
    pet_paw: '爪印', pet_care: '爪印', income_salary: '工资', income_bonus: '奖杯',
    income_side: '公文包', income_invest: '金条', income_dividend: '硬币', income_redpacket: '红包',
    income_resale: '吊牌', income_refund: '回款', excluded_repay: '收据', excluded_huabei: '花瓣',
    excluded_transfer: '双卡', excluded_fund: '存钱罐', excluded_cash: '取款', excluded_advance: '购物车',
    excluded_loan: '信封', ledger_daily: '书本', ledger_travel: '旅行箱', ledger_social: '礼盒',
    ledger_tech: '芯片', ledger_work: '公文包', person_family: '家人', person_dad: '工牌',
    person_mom: '花束', person_love: '爱心', person_friend: '气球', person_buddy: '篮球',
    person_foodbuddy: '餐桌', person_work: '公文包', person_team: '分账', plat_offline: '饭店',
    plat_meituan: '外卖', plat_taobao: '手袋', plat_jd: '包裹', plat_pdd: '购物车',
    plat_douyin: '音符', plat_fresh: '菜篮', plat_ride: '出租车', plat_app: '手机',
    plat_direct: '汇款', pay_wechat: '钱包', pay_wechat_fund: '存钱罐', pay_alipay: '双卡',
    pay_yuebao: '金袋', pay_licaitong: '硬币', pay_ant_wealth: '金条', pay_huabei: '花瓣',
    pay_baitiao: '收据', pay_cash: '返现', bank_cmb: '招行', bank_icbc: '工行',
    bank_ccb: '建行', bank_abc: '农行', bank_boc: '中行', bank_bocom: '交行',
    card_credit: '信用卡', card_visa: '双卡', card_mastercard: '信用卡', card_stored: '储物柜',
    card_coffee: '咖啡', pending_help: '收纳盒',
  };
  for (const key of Object.keys(CATALOG)) {
    if (!Object.hasOwn(ICON_MAP, key) || !Object.hasOwn(MINIATURES, ICON_MAP[key])) throw Error('图标缺失 ' + key);
  }

  const MOODS = [
    { id: 'HAPPY', emoji: '😊', label: '开心' },
    { id: 'SATISFIED', emoji: '😌', label: '满足' },
    { id: 'NEUTRAL', emoji: '😐', label: '平静' },
    { id: 'HESITANT', emoji: '🤔', label: '纠结' },
    { id: 'PAINFUL', emoji: '😣', label: '心疼' },
  ];

  const INITIAL_PROVIDERS = [
    { id: 'deepseek', logo: 'deepseek', name: 'DeepSeek', protocol: 'OPENAI_COMPATIBLE', baseUrl: 'https://api.deepseek.com/v1', apiKey: 'sk-demo-••••••••3a8f', model: 'deepseek-chat', vision: false, effort: '自动', enabled: true, builtIn: true, price: '¥0.5/M', models: ['deepseek-chat', 'deepseek-reasoner'] },
    { id: 'qwen', logo: 'qwen', name: '通义千问', protocol: 'OPENAI_COMPATIBLE', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', apiKey: '', model: 'qwen-vl-plus', vision: true, effort: '自动', enabled: true, builtIn: true, price: '¥0.4/M', models: ['qwen-vl-plus', 'qwen-plus', 'qwen-turbo'] },
    { id: 'doubao', logo: 'doubao', name: '豆包', protocol: 'OPENAI_COMPATIBLE', baseUrl: 'https://ark.cn-beijing.volces.com/api/v3', apiKey: '', model: 'doubao-1.5-vision-pro', vision: true, effort: '自动', enabled: true, builtIn: true, price: '¥0.3/M', models: ['doubao-1.5-vision-pro', 'doubao-1.5-pro-32k'] },
    { id: 'openai', logo: 'openai', name: 'OpenAI', protocol: 'OPENAI_COMPATIBLE', baseUrl: 'https://api.openai.com/v1', apiKey: '', model: 'gpt-4o-mini', vision: true, effort: '低', enabled: true, builtIn: true, price: '¥1.1/M', models: ['gpt-4o-mini', 'gpt-4.1-mini', 'gpt-4.1'] },
    { id: 'claude', logo: 'claude', name: 'Claude', protocol: 'ANTHROPIC', baseUrl: 'https://api.anthropic.com/v1', apiKey: '', model: 'claude-sonnet-4', vision: true, effort: '中', enabled: true, builtIn: true, price: '¥21/M', models: ['claude-sonnet-4', 'claude-3-5-haiku'] },
    { id: 'gemini', logo: 'gemini', name: 'Gemini', protocol: 'GEMINI', baseUrl: 'https://generativelanguage.googleapis.com/v1beta', apiKey: '', model: 'gemini-2.5-flash', vision: true, effort: '低', enabled: true, builtIn: true, price: '¥1/M', models: ['gemini-2.5-flash', 'gemini-2.5-pro'] },
    { id: 'zhipu', logo: 'qwen', name: '智谱 GLM', protocol: 'OPENAI_COMPATIBLE', baseUrl: 'https://open.bigmodel.cn/api/paas/v4', apiKey: '', model: 'glm-4v-flash', vision: true, effort: '自动', enabled: false, builtIn: true, price: '¥0.2/M', models: ['glm-4v-flash', 'glm-4-plus'] },
    { id: 'moonshot', logo: 'openai', name: 'Kimi / Moonshot', protocol: 'OPENAI_COMPATIBLE', baseUrl: 'https://api.moonshot.cn/v1', apiKey: '', model: 'moonshot-v1-8k', vision: false, effort: '自动', enabled: false, builtIn: true, price: '¥1.2/M', models: ['moonshot-v1-8k', 'moonshot-v1-32k'] },
  ];

  const PROTOCOL_FALLBACK_MODELS = {
    OPENAI_COMPATIBLE: ['gpt-4o-mini', 'deepseek-chat', 'qwen-vl-plus'],
    ANTHROPIC: ['claude-sonnet-4', 'claude-3-5-haiku'],
    GEMINI: ['gemini-2.5-flash', 'gemini-2.5-pro'],
  };

  const PROTOCOLS = [
    ['OPENAI_COMPATIBLE', 'OpenAI 兼容接口'],
    ['ANTHROPIC', 'Anthropic Messages'],
    ['GEMINI', 'Google Gemini API'],
  ];
  const EFFORTS = [['自动', '自动'], ['低', '低（更快）'], ['中', '中（均衡）'], ['高', '高（深度）']];

  const NAV_GROUPS = [
    {
      label: '主页面与引导',
      items: [
        ['onboarding', '新手引导'], ['ai', '智记'], ['editor', '记一笔'],
        ['bills', '账单'], ['stats', '统计'], ['assets', '资产'], ['mine', '我的'],
      ],
    },
    {
      label: 'AI、安全与系统设置',
      items: [
        ['providers', 'AI 服务商'], ['providerEdit', '服务商编辑'], ['privacy', '隐私与安全'],
        ['automation', '自动记账'], ['voice', '离线语音'], ['sessions', '会话管理'], ['themes', '外观主题'],
      ],
    },
    {
      label: '目录、数据与进阶工具',
      items: [
        ['ledgers', '账本管理'], ['directory', '分类与目录'], ['library', '图标库'],
        ['habits', '记账习惯'], ['data', '数据管理'], ['review', '待核对'],
        ['recurring', '周期账单'], ['events', 'AA 活动'], ['templates', '常用模板'], ['guide', '指南与关于'],
      ],
    },
  ];

  const COMPOSE_MAP = {
    onboarding: { file: 'OnboardingGuideOverlay.kt', note: '阶段0 全屏4主题选卡(唯一跳过) → 阶段1 onGloballyPositioned+Canvas(EvenOdd)单层镂空+虚线气泡(锁底栏/横滑，返回键逐级回退)。' },
    ai: { file: 'AiChatScreen.kt + AiChatCards.kt + VoiceAndCameraHelpers.kt', note: '居中72dp空态、多笔合并入账卡、四主题输入栏、长按中轴遵循真实语音4态；所有联网/语音/识图发送均走外发预览，本地/联网严格分流。' },
    editor: { file: 'TransactionEditorSheet.kt + TransactionEditorDialogs.kt', note: '顶栏分类36dp(带换图笔)+金融金额、5列一级+独立二级网格、4槽底栏+商户/备注+默认平静心情(再记保留心情)、互转双账户。' },
    bills: { file: 'BillsScreen.kt + RecordDetailSheets.kt', note: '空库隐藏全零Hero；A版4项工具条去重预算、B版Hero保留待核对角标；模板套用/秒记、待核对改分类/忽略、周期可变金额全闭环。' },
    stats: { file: 'StatsAndCalendarScreens.kt', note: '顶栏含主色+、同行周/月/年+切月、四主题主图(素笺整幅色谱带)、A/B均支持展开全部长尾分类与点击下钻、圆头竖柱趋势图。' },
    assets: { file: 'AssetsAndAmortizationScreen.kt', note: '顶栏眼睛遮挡+主色+、3等分嵌套横滑、全3页实色Hero+完整盘点余额录入与物品/订阅编辑保存。' },
    mine: { file: 'ManageAndSettingsScreen.kt', note: '顶栏头像+名称+总天数/笔数；零「今日已记录N笔」零杂页脚；A(三组全直达含消费平台)/B(极简3组不丢任何子页)对照。' },
    providers: { file: 'ManageAndSettingsDialogs.kt (AiProvidersManagerDialog)', note: '单行当前服务商卡(无伪用量无双触发)；无Key点切换直达配置页；品牌标+识图标+切换/编辑清晰分离；底部直达隐私与安全。' },
    providerEdit: { file: 'ManageAndSettingsDialogs.kt (AiProviderEditPage)', note: '显式字段标签、保存校验、HTTP拦截、API Key显隐、按协议拉取模型(无Key拦截)、思考深度、设为默认可关退回本地、测连通。' },
    providerMore: { file: 'ManageAndSettingsDialogs.kt (MoreProvidersChecklist)', note: '勾选启用更多内置服务商，计数与列表严格按 enabled 一致。' },
    privacy: { file: 'SecurityAndRecycleDialogs.kt (LocalSecurityDialog)', note: '唯一保护与外发中心：①访问保护(应用锁/PIN/生物识别/防截屏/隐藏预览) ②AI外发授权(4开关) ③本地安全(SQLCipher/安全区/保护快照)。' },
    automation: { file: 'CaptureSettingsDialogs.kt', note: '无障碍+通知状态、白名单、AI辅助判断强制校验「识图服务商+图片与分类双授权」、最近20条元数据诊断、4.5s悬浮小票。' },
    voice: { file: 'ManageAndSettingsScreen.kt + OfflineVoicePluginManager.kt', note: '魔搭按需下载 SenseVoice；通过侧栏可切换4态验收(产品页内无调试钮)，水平单行取消，完整麦克风权限状态机。' },
    sessions: { file: 'AiChatScreen.kt (ChatHistoryPage)', note: '右上角共N个、全字段搜索、置顶/最近分组、当前会话描边+当前标、右侧「⋯」底抽屉。' },
    themes: { file: 'ManageAndSettingsDialogs.kt (AppearancePage)', note: '4套独立形制主题预览卡(WCAG ≥4.5:1，青碧用高透白玉替代实时模糊)+桌面小组件与悬浮球。' },
    ledgers: { file: 'ManageAndSettingsDialogs.kt (TaxonomySection.LEDGERS)', note: '默认账本Hero+搜索+正在使用/历史账本+行内启停Toggle+设默认+轻点封面换图。' },
    directory: { file: 'DirectoryPickers.kt + ManageAndSettingsDialogs.kt', note: '收支分类/支付账户/关联人/消费平台统一分层目录，含搜索无果空态。' },
    library: { file: 'CartoonIcons.kt + IconArt.kt + IconPaths.kt', note: '134款分层矢量立体图标，四主题换装，含搜索无果空态与单独换图。' },
    habits: { file: 'HabitMemoryDialog.kt', note: '本地习惯学习开关、分字段开关、商户别名词典与显式规则(不进提示词)。' },
    data: { file: 'DataManagementPage.kt + BillImportWizardSheet.kt', note: '换机加密备份(TJBACKUP1)、明文导出应用锁PIN复核+禁点空白确认、CSV导入、30天回收站、账本自检。' },
    review: { file: 'ReviewInboxDialog.kt', note: '通知捕获待核对：确认入账 / 改分类 / 忽略，不静默落账。' },
    recurring: { file: 'RecurringAndReceivableDialogs.kt', note: '周期账单规则与待确认预期，支持可变金额填写实付后确认入账。' },
    events: { file: 'EventScreens.kt', note: 'AA活动分账：本人份额只计一次支出，垫付/回款走不计收支对账。' },
    templates: { file: 'TemplateManagerPage.kt', note: '常用模板：「套用」预填手记面板，「秒记」直接写入账单。' },
    guide: { file: 'UserGuidePage.kt', note: '使用指南、重播新手引导、版本号(v2.1.0，已从「我的」迁入)与离线加密说明。' },
  };

  const types = { EXPENSE: '支出', INCOME: '收入', EXCLUDED: '不计收支' };
  const sets = { categories: '分类', ledgers: '账本', accounts: '账户', platforms: '平台', people: '关联人' };
  const shades = ['#1F6959', '#3D629C', '#A66F27', '#7F568D', '#BE4037', '#3E717A', '#87643E'];
  const money = (n) => '¥' + (Math.abs(n) / 100).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  const pad = (n) => String(n).padStart(2, '0');
  const iso = (ms) => new Date(ms + 28800000).toISOString().slice(0, 10);
  const stamp = (s) => Date.parse(s + 'T12:00:00+08:00');
  const cmdDate = (ym, n) => iso(stamp(ym + '-01') + n * 86400000);
  const dateLabel = (s) => s.slice(0, 4) + '年' + Number(s.slice(5, 7)) + '月';
  const int = (n) => n.toLocaleString('zh-CN');
  const vals = (arr) => Object.fromEntries(arr.map((v) => [v.id, v]));
  const clock = (ms) => new Date(ms + 28800000).toISOString().slice(11, 16);
  const today = () => iso(Date.now());
  const nextId = (items) => items.reduce((n, x) => Math.max(n, x.id), 0) + 1;
  const numeric = (v) => /^\d{1,8}(\.\d{1,2})?$/.test(v) && Number(v) > 0;
  const cents = (v) => Math.round(Number(v) * 100);
  const isTransfer = (c) => c?.rootType === 'EXCLUDED' && (c.name === '账户互转' || c.transfer === true);

  // Unified financial amount component — single source of truth for sign, tabular-nums, and small decimals
  const Amount = ({ cents: n, rootType, signed = false, className = '' }) => {
    const sign = signed
      ? rootType === 'INCOME'
        ? '+'
        : rootType === 'EXPENSE'
          ? '−'
          : n < 0
            ? '−'
            : ''
      : n < 0
        ? '−'
        : '';
    const [integer, decimal] = money(Math.abs(n)).slice(1).split('.');
    return (
      <span className={'figure ' + (rootType || '') + ' ' + className}>
        {sign}
        <sup>¥</sup>
        {integer}
        <sub>.{decimal}</sub>
      </span>
    );
  };

  function seed(example) {
    const d = { transactions: [] };
    for (const key of Object.keys(sets)) d[key] = SEEDS[key].map((v, i) => ({ id: i + 1, ...v }));
    d.ledgers[0].isDefault = true;
    if (!example) return d;
    d.categories = d.categories.filter((c) => !(c.parentId && c.iconKey === 'excluded_loan'));
    d.platforms = d.platforms.slice(0, 9);
    d.people = Array.from({ length: 50 }, (_, i) => ({
      id: i + 1,
      name: i < 5 ? ['家人', '朋友', '同事', '同学', '其他'][i] : '示例成员 ' + pad(i - 4),
      parentId: i < 5 ? null : (i % 5) + 1,
      iconKey: ['person_family', 'person_friend', 'person_work', 'person_team', 'person_buddy'][i % 5],
    }));
    for (let i = 0; i < 13; i++) {
      d.accounts.push({
        id: 21 + i, groupType: 'DEBIT_CARD', lastFour: String(1062 + i * 37),
        name: '示例卡 ' + pad(i + 1),
        iconKey: ['bank_cmb', 'bank_icbc', 'bank_ccb', 'bank_abc', 'bank_boc', 'bank_bocom'][i % 6],
      });
    }
    const extras = [
      ['EXPENSE', '通勤早餐 旅行摄影 咖啡茶饮 户外活动 生活杂费', 'food_bento fun_travel food_coffee fun_sport shop_daily', 72],
      ['INCOME', '实习补贴 零工收入 利息 礼金 稿费 津贴 返现 项目奖金 奖学金 闲置物品', 'income_side income_salary income_dividend income_redpacket', 30],
      ['EXCLUDED', '', '', 6],
    ];
    for (const [rootType, names, keys, num] of extras) {
      const arts = keys.split(' ');
      names.split(' ').filter(Boolean).forEach((name, i) =>
        d.categories.push({ name, rootType, id: d.categories.length + 1, iconKey: arts[i % arts.length] }),
      );
      const parents = d.categories.filter((c) => c.rootType === rootType && !c.parentId);
      for (let i = d.categories.filter((c) => c.rootType === rootType && c.parentId).length; i < num; i++) {
        const parent = parents[i % parents.length];
        d.categories.push({
          name: parent.name + ' ' + pad(i + 1), id: d.categories.length + 1,
          iconKey: parent.iconKey, rootType, parentId: parent.id,
        });
      }
    }
    d.ledgers = Array.from({ length: 12 }, (_, i) => ({
      id: i + 1,
      name: i === 0 ? '日常账本' : i === 1 ? '通勤日记' : i === 2 ? '毕业旅行' : i === 3 ? '合租水电' : `${2026 - Math.floor((i - 3) / 2)} · ${i % 2 ? '上半年' : '下半年'}`,
      isDefault: i === 0, isArchived: i >= 4,
      iconKey: i === 2 ? 'ledger_travel' : i === 1 ? 'ledger_work' : 'ledger_daily',
    }));
    d.snapshotPeriods = [
      {
        id: 1, title: '冬月盘点', recordedAtMillis: stamp('2026-12-20'),
        entries: [
          { accountId: 1, balanceCents: 316020 },
          { accountId: 7, balanceCents: 2628300 },
          { accountId: 13, balanceCents: 68000, isLiability: true },
        ],
      },
      { id: 2, title: '十一月盘点', recordedAtMillis: stamp('2026-11-30'), entries: [{ accountId: 7, balanceCents: 2522000 }] },
    ];
    d.amortizationItems = [
      ['轻薄笔记本', 'shop_digital', 680000],
      ['随身手机', 'shop_phone', 358800],
      ['云端空间', 'sub_cloud', 6800, 30],
      ['影音会员', 'sub_video', 19800, 365],
    ].map(([name, iconKey, purchasePriceCents, cycleDays], i) => ({
      id: i + 1, name, iconKey, purchasePriceCents, cycleDays,
      itemType: cycleDays ? 'SUBSCRIPTION' : 'DURABLE_ASSET',
      purchaseDateMillis: stamp(cycleDays ? '2026-12-08' : '2025-05-01'),
      status: 'ACTIVE', autoRenew: true,
    }));
    const sample = [
      ['瑞幸咖啡 · 生椰拿铁', 'food_coffee', 2850],
      ['地铁出行 · 2号线', 'transport_subway', 600],
      ['海底捞火锅', 'food_hotpot', 26800],
      ['霸王茶姬 · 伯牙绝弦', 'food_coffee', 3400],
      ['AI 工具月度订阅', 'sub_ai', 14800],
      ['山姆生鲜采购', 'food_veggie', 18640],
      ['月度工资', 'income_salary', 1680000],
      ['夜班打车', 'transport_taxi', 3200],
      ['山谷影城', 'fun_movie', 5800],
    ];
    const ids = sample.map(([, k]) => d.categories.find((x) => x.iconKey === k)?.id || 1);
    for (let i = 0; i < 168; i++) {
      const idx = i < 6 ? i : i % 28 === 14 ? 6 : i % sample.length;
      const [merchant, , amount] = sample[idx];
      const date = i < 48 ? cmdDate('2026-12', 24 - Math.floor(i / 2)) : cmdDate('2026-01', 330 - i * 2);
      const bookId = i % 11 === 0 ? 2 : i % 19 === 0 ? 5 : 1;
      d.transactions.push({
        id: i + 1, merchant, rootType: idx === 6 ? 'INCOME' : 'EXPENSE',
        occurredAtMillis: stamp(date) + (5 - (i % 9)) * 3600000,
        amountCents: amount + (i > 6 && idx !== 6 ? (i * 43) % 900 : 0),
        categoryId: ids[idx], paymentAccountId: 1 + (i % 5),
        ledgerIds: [bookId], mood: 'NEUTRAL', createdByAi: i % 3 === 0,
      });
    }
    return d;
  }

  const keywords = Object.entries(MINIATURES)
    .flatMap(([name, item]) => item.keywords.split(' ').filter((w) => w.length >= 2).map((w) => [w, name]))
    .sort((a, b) => b[0].length - a[0].length);
  function glyph(row, custom) {
    if (custom) return custom;
    if (row.parentId && !row.rootType && ['social_family', 'person_friend', 'person_family', 'person_buddy', 'person_work', 'person_team'].includes(row.iconKey)) {
      return badges[Math.abs(row.id) % badges.length];
    }
    if (row.parentId && row.rootType && row.name) {
      const m = keywords.find(([word]) => row.name.includes(word));
      if (m) return m[1];
    }
    return ICON_MAP[row.iconKey] || '收纳盒';
  }
  function facts(d) {
    const ledgers = vals(d.ledgers), categories = vals(d.categories),
      people = vals(d.people), accounts = vals(d.accounts), platforms = vals(d.platforms);
    const rows = d.transactions.map((t) => {
      const cat = categories[t.categoryId], parent = categories[cat?.parentId] || cat, date = iso(t.occurredAtMillis);
      const acct = accounts[t.paymentAccountId], person = people[t.personId], platform = platforms[t.platformId];
      const title = t.merchant?.trim() || t.note?.trim() || cat?.name || '待分类';
      const fields = [
        title, t.note, cat?.name, parent?.name, acct?.name, acct?.lastFour, acct?.institution,
        accounts[t.transferAccountId]?.name, clock(t.occurredAtMillis), t.mood, platform?.name,
        person?.name, people[person?.parentId]?.name, ...t.ledgerIds.map((id) => ledgers[id]?.name),
        types[t.rootType], t.createdByAi ? '智记' : '手动',
      ].filter((x) => x != null).map(searchText);
      return { ...t, date, cat, parent, acct, person, platform, title, fields };
    }).sort((a, b) => b.occurredAtMillis - a.occurredAtMillis);
    return { rows, ledgers, last: rows[0]?.date || today() };
  }
  function filterRows(rows, query) {
    const parts = searchText(query).replace(/(\d),(?=\d{3}(?:\D|$))/g, '$1').split(/\s+/).filter(Boolean).map((q) => {
      const day = q.match(/^(?:(\d{4})[-/.年])?(\d{1,2})[-/.月](\d{1,2})日?$/);
      if (day) return (r) => r.date.endsWith((day[1] || '') + '-' + pad(day[2]) + '-' + pad(day[3]));
      const amount = q.match(/^([-+]?)¥?(\d+(?:\.\d{1,2})?)元?$/);
      if (amount) {
        const rx = /^\d+$/.test(q) ? new RegExp('(^|[^\\d.])' + q + '($|[^\\d.])') : null;
        return (r) =>
          (r.amountCents === Math.round(Number(amount[2]) * 100) &&
            (!amount[1] || r.rootType === (amount[1] === '-' ? 'EXPENSE' : 'INCOME'))) ||
          (rx && r.fields.some((f) => rx.test(f)));
      }
      return (r) => r.fields.some((f) => f.includes(q));
    });
    return parts.length ? rows.filter((r) => parts.every((fn) => fn(r))) : rows;
  }
  const total = (rows, type = 'EXPENSE') => rows.reduce((s, r) => s + (r.rootType === type ? r.amountCents : 0), 0);
  const U = ({ name, size = 18 }) => <UiIcon name={name} size={size} />;

  function assetData(d) {
    const data = {
      资金: (d.snapshotPeriods || []).map((x) => ({
        id: x.id, name: x.title, date: iso(x.recordedAtMillis),
        entries: x.entries.map((e) => ({
          id: e.accountId, name: e.accountNameSnapshot, iconKey: e.iconKeySnapshot,
          liability: e.isLiability, amount: e.balanceCents,
        })),
      })).sort((a, b) => b.date.localeCompare(a.date)),
      物品: [], 订阅: [],
    };
    for (const a of d.amortizationItems || []) {
      data[a.itemType === 'SUBSCRIPTION' ? '订阅' : '物品'].push({
        id: a.id, name: a.name, iconKey: a.iconKey, price: String(a.purchasePriceCents / 100),
        extra: (a.extraCostCents || 0) - (a.resaleValueCents || 0), date: iso(a.purchaseDateMillis),
        cycle: Number.isInteger(a.cycleDays) && a.cycleDays > 0 ? a.cycleDays : 30,
        active: !a.status || a.status === 'ACTIVE', auto: a.autoRenew !== false,
      });
    }
    return data;
  }

  // Exact 4-theme center motif for Landscape NavigationRail (1:1 with portrait bottom bar)
  function RailCenterMotif({ theme: t }) {
    if (t.scroll) {
      return <img src={window.__QH_JADE_SEAL__} alt="智记" style={{ width: 34, height: 34, objectFit: 'contain' }} />;
    }
    if (t.dark) {
      return (
        <svg width="34" height="34" viewBox="0 0 40 40" aria-label="智记">
          <circle cx="20" cy="20" r="17" fill="#101B21" stroke="#DFC080" strokeWidth="1.5" />
          <ellipse cx="20" cy="20" rx="13" ry="6" transform="rotate(-28 20 20)" fill="none" stroke="#DFC080" strokeWidth="1" opacity="0.7" />
          <ellipse cx="20" cy="20" rx="13" ry="6" transform="rotate(28 20 20)" fill="none" stroke="#6DB8A6" strokeWidth="1" opacity="0.65" />
          <path d="M20 11L22 18L29 20L22 22L20 29L18 22L11 20L18 18Z" fill="#DFC080" />
        </svg>
      );
    }
    if (t.glass) {
      return (
        <svg width="34" height="34" viewBox="0 0 40 40" aria-label="智记">
          <defs><linearGradient id="railGlass" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stopColor={t.primary} /><stop offset="100%" stopColor={t.secondary} /></linearGradient></defs>
          <circle cx="20" cy="20" r="17" fill="url(#railGlass)" opacity="0.18" />
          <path d="M20 6L23.5 16.5L34 20L23.5 23.5L20 34L16.5 23.5L6 20L16.5 16.5Z" fill="url(#railGlass)" />
          <circle cx="28" cy="11" r="2.2" fill="#46B8DA" />
        </svg>
      );
    }
    // Yunxiu Kaiyuan bronze coin + dual jade arcs
    return (
      <svg width="34" height="34" viewBox="0 0 40 40" aria-label="智记">
        <circle cx="20" cy="20" r="18" fill="none" stroke="#1F6959" strokeWidth="1.4" strokeDasharray="18 10" />
        <circle cx="20" cy="20" r="14" fill="#9A7E4A" stroke="#6D5429" strokeWidth="1.2" />
        <rect x="16" y="16" width="8" height="8" rx="1" fill="#EFF6F3" stroke="#6D5429" strokeWidth="1" />
      </svg>
    );
  }

  function ComposerText({value, ...props}) {
    const editor = useRef(null);
    React.useLayoutEffect(() => {
      const field = editor.current, bar = field.parentElement;
      let width;
      const fit = () => {
        width = bar.clientWidth;
        // 按单行可用宽度测量，避免换行后又退回原布局。
        bar.classList.remove('multiline');
        field.style.height = 'auto';
        if (field.scrollHeight > field.clientHeight || value.includes('\n') || field.clientWidth < 88) {
          bar.classList.add('multiline');
          field.style.height = field.scrollHeight + 'px';
        }
      };
      fit();
      const resize = new ResizeObserver(() => { if (width !== bar.clientWidth) fit(); });
      resize.observe(bar);
      return () => resize.disconnect();
    }, [value]);
    return <textarea ref={editor} rows={1} value={value} {...props} />;
  }

  function Phone({ theme: t, mode, data: initial, onLoad, page, jump, themeSet, voiceSim, setVoiceSim, onRouteChange }) {
    const screenRef = useRef(null), deviceRef = useRef(null), swipe = useRef(null), scrollMemory = useRef({});
    const [d, setD] = useState(initial);
    const [route, setRouteInternal] = useState(page);
    const [book, setBook] = useState(null);
    const [q, query] = useState(''), [finding, search] = useState(false), [limit, more] = useState(30);
    const [unit, period] = useState('月'), [detail, select] = useState(null), [metric, metricSet] = useState('EXPENSE');
    const [open, expand] = useState(false), [scope, scopeSet] = useState('categories');
    const [custom, paint] = useState({}), [target, pick] = useState(null);
    const [catalog, group] = useState('全部'), [chosen, choose] = useState(null), [draft, edit] = useState(null);
    const [numpad, amount] = useState(''), [calc, calculate] = useState(null);
    const [focus, setFocus] = useState(''), [kind, typeSet] = useState('EXPENSE'), [field, setField] = useState('');
    const [drill, inspect] = useState(null), [source, setSource] = useState('bills');
    const [trash, discard] = useState([]), [budget, setBudget] = useState({ '2026-12': 300000 }), [day, setDay] = useState('');
    const [spotlightRect, setSpotlightRect] = useState(null);
    const [providerSource, setProviderSource] = useState('mine');
    const [editChoices, setEditChoices] = useState([]);
    const [deleteTemplate, setDeleteTemplate] = useState(null);
    const [assetTab, setAssetTab] = useState('资金'), [masked, mask] = useState(false), [assetDraft, prepare] = useState(null);
    const [wealth, record] = useState(() => assetData(initial));
    const [returnTo, origin] = useState('mine'), [term, lookup] = useState('');
    const [selectedLandscapeId, setSelectedLandscapeId] = useState(null);

    // v7-R2 interactive states
    const [obPhase, setObPhase] = useState(0);
    const [obStep, setObStep] = useState(0);
    const [providers, setProviders] = useState(INITIAL_PROVIDERS);
    const [activeProvId, setActiveProvId] = useState(mode === 'public' ? '' : 'deepseek');
    const [editingProv, setEditingProv] = useState(INITIAL_PROVIDERS[0]);
    const [provHint, setProvHint] = useState('');
    const [provErr, setProvErr] = useState('');
    const [showKey, setShowKey] = useState(false);
    const [fetchedModels, setFetchedModels] = useState(false);
    const [modelFilter, setModelFilter] = useState('');
    const [testStatus, setTestStatus] = useState({ ok: false, text: '' });
    const [privacy, setPrivacy] = useState({
      appLock: mode !== 'public', biometric: true, noShot: false, hideRecent: false,
      sendImages: true, sendCategories: false, sendHistory: false, sendSummary: false,
    });
    const [autoCfg, setAutoCfg] = useState({ a11y: true, notify: true, aiAssist: false, 微信: true, 支付宝: true, 云闪付: true, 京东: false, 美团: false });
    const [autoWarn, setAutoWarn] = useState('');
    const [receiptPreview, setReceiptPreview] = useState(false);
    const [voiceOpen, setVoiceOpen] = useState(false);
    const [dictation, setDictation] = useState(null);
    const [seconds, setSeconds] = useState(0);
    const [voicePermChecking, setVoicePermChecking] = useState(false);
    const [voiceText, setVoiceText] = useState('午餐海底捞268微信付，顺便买两杯霸王茶姬34');
    const [usageOpen, setUsageOpen] = useState(false);
    const [coffeeRule, setCoffeeRule] = useState('');
    const [memoryUndo, setMemoryUndo] = useState(null);
    const [outboundSheet, setOutboundSheet] = useState(null);
    const [visionBlockedModal, setVisionBlockedModal] = useState(false);
    const [sampleBill, showSampleBill] = useState(false);
    const [sessionActionSheet, setSessionActionSheet] = useState(null);
    const [moodSheet, setMoodSheet] = useState(false);
    const [plaintextRiskModal, setPlaintextRiskModal] = useState(false);
    const [exportPin, setExportPin] = useState('');
    const [exportPinErr, setExportPinErr] = useState('');
    const [backupPwd, setBackupPwd] = useState('');
    const [habits, setHabits] = useState({ enabled: true, learnCat: true, learnAcct: false, learnPerson: false });
    const [reviewItems, setReviewItems] = useState(mode === 'public' ? [] : [
      { id: 1, title: '美团外卖 · 轻食沙拉', amountCents: 3650, time: '12:18', account: '微信零钱', cat: '餐饮食品 · 外卖' },
      { id: 2, title: '中国移动话费充值', amountCents: 5000, time: '昨天 19:40', account: '支付宝', cat: '居家水电 · 通讯' },
    ]);
    const [recurringItems, setRecurringItems] = useState(mode === 'public' ? [] : [
      { id: 1, name: '房租月付', amountCents: 280000, cycle: '每月 1 日', variable: false, status: '待确认', inputVal: '' },
      { id: 2, name: '水电燃气费', amountCents: 0, cycle: '每月 15 日 · 可变金额', variable: true, status: '待填实付', inputVal: '' },
    ]);
    const [templates, setTemplates] = useState(mode === 'public' ? [] : [
      { id: 1, name: '工作日瑞幸生椰拿铁', amountCents: 1890, catIcon: 'food_coffee', cat: '饮品', icon: '咖啡', acctId: 1, acct: '微信零钱', count: 24 },
      { id: 2, name: '早晚通勤地铁', amountCents: 600, catIcon: 'transport_subway', cat: '公交地铁', icon: '公交', acctId: 1, acct: '交通卡', count: 62 },
    ]);

    const initialThreads = useMemo(() => {
      if (mode === 'public') return [{ id: 1, title: '', draft: '', pin: false, updated: '刚刚', messages: [] }];
      return [
        {
          id: 1, title: '聚餐与本月开销', draft: '', pin: false, updated: '09:40',
          messages: [
            { id: 101, raw: '昨晚和朋友吃海底捞 268 微信付，顺便买两杯霸王茶姬 34', ids: [3, 4], tokens: 'DeepSeek · 在线识别完成' },
            { id: 102, raw: '这个月餐饮和订阅各花了多少？', queryReply: [{ label: '餐饮食品 · 38%', val: 93800 }, { label: '订阅数码 · 18%', val: 44400 }] },
          ],
        },
        { id: 2, title: '杭州出行', draft: '', pin: true, updated: '昨天', messages: [{ id: 201, raw: '去杭州的车票和住宿分别花了多少？', queryReply: [{ label: '交通出行', val: 42000 }, { label: '旅行住宿', val: 68000 }] }] },
        { id: 3, title: '订阅整理', draft: '', pin: false, updated: '12月22日', messages: [{ id: 301, raw: '看看本月软件和影音会员开销', queryReply: [{ label: '订阅数码', val: 26600 }] }] },
      ];
    }, [mode]);
    const [chatId, switchChat] = useState(1);
    const [threads, chat] = useState(initialThreads);

    const { rows, ledgers, last } = useMemo(() => facts(d), [d]);
    const [ym, month] = useState(last.slice(0, 7)), [weekEnd, setWeek] = useState(last);
    const def = d.ledgers.find((x) => x.isDefault) || d.ledgers[0], current = ledgers[book];
    const summaryActive = book === 'active';
    const subset = useMemo(
      () => book == null ? rows : rows.filter((r) => summaryActive ? r.ledgerIds.some((id) => ledgers[id] && !ledgers[id].isArchived) : r.ledgerIds.includes(book)),
      [rows, book, ledgers, summaryActive],
    );
    const isStats = ['stats', 'breakdown'].includes(route), isArchive = current?.isArchived && !isStats;
    const match = useMemo(() => filterRows(subset, q), [subset, q]);
    const visible = useMemo(
      () => !isStats && q.trim() ? match : isArchive ? subset : subset.filter((x) => {
        if (isStats && unit === '周') return x.date <= weekEnd && stamp(x.date) > stamp(weekEnd) - 7 * 86400000;
        return x.date.startsWith(isStats && unit === '年' ? ym.slice(0, 4) : ym);
      }),
      [subset, match, ym, unit, isStats, isArchive, q, weekEnd],
    );
    const expense = total(visible), income = total(visible, 'INCOME');
    const icon = (key, row) => glyph(row, custom[key + row.id]);
    const pic = (name, size = 34) => <Icon3D themeId={t.id} name={name} size={size} />;
    const dir = (key, row, size = 34) => pic(icon(key, row), size);
    const activeProvider = providers.find((p) => p.id === activeProvId && p.enabled && p.apiKey?.trim()) || null;
    const canEnableAiAssist = Boolean(activeProvider?.vision && privacy.sendImages && privacy.sendCategories);

    // Revoking vision provider, disabling active provider, or revoking either outbound permission immediately clears AI assist flag
    React.useEffect(() => {
      if (!canEnableAiAssist && autoCfg.aiAssist) {
        setAutoCfg((prev) => ({ ...prev, aiAssist: false }));
      }
    }, [canEnableAiAssist, autoCfg.aiAssist]);

    function navigate(to) {
      if (screenRef.current && ['bills', 'stats', 'mine', 'ledgers', 'breakdown'].includes(route)) {
        scrollMemory.current[route] = { top: screenRef.current.scrollTop, limit };
      }
      if (to === 'providers' && ['mine','ai','automation'].includes(route)) setProviderSource(route);
      if (to !== 'templates') setDeleteTemplate(null);
      setRouteInternal(to);
      if (onRouteChange) onRouteChange(to);
      lookup(''); group('全部'); choose(null); expand(false);
      setSessionActionSheet(null); setAutoWarn('');
      more(scrollMemory.current[to]?.limit || 30);
    }

    React.useLayoutEffect(() => {
      if (page === 'providerEdit') {
        const targetProv = activeProvider || providers[0];
        setEditingProv({ ...targetProv, setAsActive: targetProv.id === activeProvId });
        setFetchedModels(false); setTestStatus({ ok: false, text: '' }); setProvHint(''); setProvErr('');
      }
      if (page === 'onboarding') { setObPhase(0); setObStep(0); }
      navigate(page);
      delete scrollMemory.current[page];
      more(30); pick(null); edit(null); amount(''); calculate(null); setVoiceOpen(false); setDictation(null);
    }, [page, jump]);

    const tag = (label, fn, symbol = 'chevron') => (
      <button className="soft" onClick={fn}><span>{label}</span><U name={symbol} size={15} /></button>
    );
    const circle = (label, name, fn, active = false) => (
      <button aria-label={label} title={label} className={'round ' + (active ? 'main' : '')} style={{ minWidth: 48, minHeight: 48 }} onClick={fn}><U name={name} size={19} /></button>
    );
    const top = (label, fn, right) => (
      <header>{circle('返回', 'back', fn)}<b>{label}</b><span className="filler" />{right}</header>
    );
    const row = (img, label, hint, fn, sub) => (
      <button className="line" onClick={fn} key={label}>
        {img}
        <span className="grow"><strong>{label}</strong>{sub && <small>{sub}</small>}</span>
        {hint && <small>{hint}</small>}
        <U name="chevron" size={16} />
      </button>
    );
    const title = (name, action) => <div className="section"><b>{name}</b>{action}</div>;
    const blank = (img, label, sub, action) => <div className="empty">{img}<h3>{label}</h3><p>{sub}</p>{action}</div>;
    const find = (s, v, fn) => (
      <label className="find">
        <U name="search" />
        <input placeholder={s} value={v} onChange={(e) => fn(e.target.value)} />
        {v && <button aria-label="清除" onClick={() => fn('')}><U name="close" /></button>}
      </label>
    );
    const stack = (buttons, active, set) => (
      <div className="seg">
        {buttons.map((x) => <button key={x} aria-pressed={x === active} onClick={() => set(x)}>{x}</button>)}
      </div>
    );
    const formInput = (label, value, change, type = 'text', extra = {}) => (
      <label className="formField"><span>{label}</span><input aria-label={label} type={type} value={value ?? ''} onChange={(e) => change(e.target.value)} {...extra} /></label>
    );
    const optionRow = (label, value, choices, change) => (
      <label className="formField">
        <span>{label}</span>
        <select aria-label={label} value={value ?? ''} onChange={(e) => change(e.target.value)}>
          {choices.map(([k, name]) => <option key={k} value={k}>{name}</option>)}
        </select>
      </label>
    );
    const list = (key, back = 'mine', editing = '') => {
      setFocus(''); setField(editing); typeSet('EXPENSE'); scopeSet(key); origin(back); navigate('directory');
    };
    const change = (key, r, back) => { pick({ key, r, back }); navigate('library'); };

    const createDraft = (r, back) => {
      const now = today(), ymDay = ym === now.slice(0, 7) ? now : ym + '-01';
      const direction = r?.rootType || 'EXPENSE';
      const pending = { rootType: direction, id: null, name: '待分类', iconKey: 'pending_help' };
      const fallback = r ? pending : d.categories.find((c) => !c.isArchived && c.rootType === direction && c.parentId) || pending;
      return {
        back, id: r?.id, cat: r?.cat || fallback, merchant: r?.merchant || '', note: r?.note || '',
        person: r?.personId, platform: r?.platformId,
        book: r?.ledgerIds?.[0] || (current && !current.isArchived && book) || def.id,
        extra: r?.ledgerIds?.slice(1) || [],
        acct: r ? r.paymentAccountId : d.accounts.find((x) => !x.isArchived)?.id,
        to: r?.transferAccountId, originalCat: r?.categoryId,
        mood: r?.mood || 'NEUTRAL',
        date: r?.date || (back === 'calendar' ? day : back === 'ai' ? now : ymDay),
        time: clock(r?.occurredAtMillis ?? Date.now()),
      };
    };
    const enter = (r = null, back = route, preset = null) => {
      const base = createDraft(r, back);
      if (preset) Object.assign(base, preset);
      edit(base); calculate(null);
      amount(preset?.amountYuan ? preset.amountYuan : r ? String(r.amountCents / 100) : '');
      navigate('editor');
    };
    const removeRows = (ids) => {
      discard([...d.transactions.filter((x) => ids.includes(x.id)), ...trash]);
      setD({ ...d, transactions: d.transactions.filter((x) => !ids.includes(x.id)) });
    };
    const save = (a, value) => {
      const existing = d.transactions.find((x) => x.id === a.id);
      const merch = a.merchant.trim() || a.note.trim();
      const tx = {
        ...existing, id: a.id ?? nextId([...d.transactions, ...trash]),
        amountCents: cents(value), merchant: merch, note: a.note.trim(),
        rootType: a.cat.rootType, categoryId: a.cat.id, paymentAccountId: a.acct,
        personId: a.person, platformId: a.platform, mood: a.mood || 'NEUTRAL',
        transferAccountId: isTransfer(a.cat) ? a.to : null,
        ledgerIds: [...new Set([a.book, ...a.extra])],
        occurredAtMillis: existing && iso(existing.occurredAtMillis) === a.date ? existing.occurredAtMillis : Date.parse(a.date + 'T' + a.time + ':00+08:00'),
      };
      setD({ ...d, transactions: existing ? d.transactions.map((x) => (x.id === a.id ? tx : x)) : [tx, ...d.transactions] });
      if (a.reviewId) {
        setReviewItems((prev) => prev.filter((item) => item.id !== a.reviewId));
      }
    };

    const startBook = () => { origin(route); navigate('switch'); };
    const resetBill = () => { query(''); search(false); more(30); };
    const openBook = (id) => { setBook(id); delete scrollMemory.current[returnTo]; resetBill(); navigate(returnTo); };
    const bookName = summaryActive ? '在用汇总' : current?.name || '全部账本';
    const bookButton = tag(bookName, startBook, 'down');
    const stepMonth = (delta) => {
      more(30);
      if (isStats && unit === '周') { setWeek(iso(stamp(weekEnd) + 604800000 * delta)); return; }
      const dt = new Date(ym + '-01T12:00:00Z');
      dt.setUTCMonth(dt.getUTCMonth() + delta * (isStats && unit === '年' ? 12 : 1));
      if (route === 'calendar') setDay(iso(+dt).slice(0, 7) + '-01');
      month(iso(+dt).slice(0, 7));
    };
    const latestYearPrefix = last.slice(0, 5);
    const shortMonth = (m) => (m.startsWith(latestYearPrefix) ? `${+m.slice(5)}月` : `${m.slice(2, 4)}/${+m.slice(5)}月`);
    const pager = (
      <div className="pager">
        <button aria-label="上一期" onClick={() => stepMonth(-1)}><U name="left" /></button>
        <b>{isStats && unit === '年' ? ym.slice(0, 4) + '年' : isStats && unit === '周' ? '截至 ' + weekEnd : isStats ? dateLabel(ym) : shortMonth(ym)}</b>
        <button aria-label="下一期" onClick={() => stepMonth(1)}><U name="chevron" /></button>
      </div>
    );
    const bookHero = (a, b, c) => <div className="hero"><span>{a}</span><strong>{b}</strong>{c}</div>;
    const trio = (
      <div className="summary">
        {[['支出', expense, 'EXPENSE'], ['收入', income, 'INCOME'], ['结余', income - expense, '']].map(([label, v, rt]) => (
          <div key={label}><small>{label}</small><b><Amount cents={v} rootType={rt} /></b></div>
        ))}
      </div>
    );
    const activeChat = threads.find((x) => x.id === chatId) || threads[0];
    const updateChat = (patch) => chat(threads.map((x) => (x.id === activeChat.id ? { ...x, ...patch } : x)));

    // Dedicated Local Offline Parser (0 Token, zero network)
    function runLocalOfflineParser(raw) {
      if (/多少|汇总|复盘|花了/.test(raw)) {
        updateChat({
          title: activeChat.title || raw.slice(0, 16), draft: '',
          messages: [...activeChat.messages, {
            id: Date.now(), raw,
            queryReply: [{ label: '本月净支出', val: expense }, { label: '本月收入', val: income }],
            tokens: '本地离线查询 · 零联网',
          }],
        });
        return;
      }
      const pattern = /([^\d.,，。;；、+\-]+?)\s*(\d{1,8}(?:\.\d{1,2})?)元?/g;
      const matches = [...raw.matchAll(pattern)];
      if (!matches.length) {
        updateChat({
          title: activeChat.title || raw.slice(0, 16), draft: '',
          messages: [...activeChat.messages, {
            id: Date.now(), raw,
            queryReply: [{ label: '本地解析提示', text: '请按「事项 金额」输入，如 午餐28 咖啡19' }],
          }],
        });
        return;
      }
      const first = nextId([...d.transactions, ...trash]);
      const tx = matches.map((m, i) => {
        const merchant = m[1].trim();
        const isInc = /收入|工资|奖金/.test(merchant);
        const rootType = isInc ? 'INCOME' : 'EXPENSE';
        const key = isInc ? 'income_salary' : /咖啡|奶茶|茶姬/.test(merchant) ? 'food_coffee' : /地铁|公交/.test(merchant) ? 'transport_subway' : /海底捞|火锅|饭|餐/.test(merchant) ? 'food_hotpot' : 'food_bento';
        const cat = d.categories.find((c) => c.rootType === rootType && c.iconKey === key && !c.isArchived) || d.categories.find((c) => c.rootType === rootType && c.parentId);
        return {
          id: first + i, merchant, amountCents: cents(m[2]), rootType, categoryId: cat?.id,
          occurredAtMillis: Date.now(), createdByAi: true, mood: 'NEUTRAL',
          paymentAccountId: d.accounts[0]?.id, ledgerIds: [def.id],
        };
      });
      setD({ ...d, transactions: [...tx, ...d.transactions] });
      updateChat({
        title: activeChat.title || raw.slice(0, 18), draft: '',
        messages: [...activeChat.messages, {
          id: Date.now(), raw, ids: tx.map((x) => x.id),
          tokens: '本地离线解析 · 零联网',
        }],
      });
    }

    // Dedicated Online LLM Request Handler (re-verifies enabled provider & ALL live privacy scopes at send time!)
    function runOnlineLlmRequest(previewPayload) {
      const liveProv = providers.find((p) => p.id === previewPayload.provider.id && p.enabled && p.apiKey?.trim());
      if (!liveProv || (previewPayload.isImage && (!liveProv.vision || !privacy.sendImages))) {
        runLocalOfflineParser(previewPayload.raw);
        return;
      }
      const liveScopes = [
        previewPayload.isImage && privacy.sendImages && '小票图片',
        privacy.sendCategories && '分类名录',
        privacy.sendHistory && '对话上下文',
        privacy.sendSummary && '月度汇总',
      ].filter(Boolean);
      const scopesTag = liveScopes.length ? ` · 含${liveScopes.join('/')}` : '';
      if (/多少|汇总|复盘|花了/.test(previewPayload.raw)) {
        updateChat({
          title: activeChat.title || previewPayload.raw.slice(0, 16), draft: '',
          messages: [...activeChat.messages, {
            id: Date.now(), raw: previewPayload.raw,
            queryReply: [{ label: '本月净支出', val: expense }, { label: '本月收入', val: income }],
            tokens: `${liveProv.name} · 在线汇总${scopesTag}`,
          }],
        });
        return;
      }
      const raw = previewPayload.isImage ? '瑞幸咖啡 28.50' : previewPayload.raw;
      const pattern = /([^\d.,，。;；、+\-]+?)\s*(\d{1,8}(?:\.\d{1,2})?)元?/g;
      const matches = [...raw.matchAll(pattern)];
      if (!matches.length) {
        updateChat({
          title: activeChat.title || previewPayload.raw.slice(0, 16), draft: '',
          messages: [...activeChat.messages, {
            id: Date.now(), raw: previewPayload.raw,
            queryReply: [{ label: `${liveProv.name} 回复`, text: '未识别到有效金额，请补充后重试。' }],
            tokens: `${liveProv.name} · 在线回复${scopesTag}`,
          }],
        });
        return;
      }
      const first = nextId([...d.transactions, ...trash]);
      const tx = matches.map((m, i) => {
        const merchant = m[1].trim();
        const isInc = /收入|工资|奖金/.test(merchant);
        const rootType = isInc ? 'INCOME' : 'EXPENSE';
        const key = isInc ? 'income_salary' : /咖啡|奶茶|茶姬/.test(merchant) ? 'food_coffee' : /地铁|公交/.test(merchant) ? 'transport_subway' : /海底捞|火锅|饭|餐/.test(merchant) ? 'food_hotpot' : 'food_bento';
        const cat = d.categories.find((c) => c.rootType === rootType && c.iconKey === key && !c.isArchived) || d.categories.find((c) => c.rootType === rootType && c.parentId);
        return {
          id: first + i, merchant, amountCents: cents(m[2]), rootType, categoryId: cat?.id,
          occurredAtMillis: Date.now(), createdByAi: true, mood: 'NEUTRAL',
          paymentAccountId: d.accounts[0]?.id, ledgerIds: [def.id],
        };
      });
      setD({ ...d, transactions: [...tx, ...d.transactions] });
      updateChat({
        title: activeChat.title || previewPayload.raw.slice(0, 18), draft: '',
        messages: [...activeChat.messages, {
          id: Date.now(), raw: previewPayload.raw, ids: tx.map((x) => x.id),
          tokens: `${liveProv.name} · 在线识别完成${scopesTag}`,
        }],
      });
    }

    function commitAiText(rawText, { forceLocal = false } = {}) {
      const raw = (rawText || activeChat.draft).trim();
      if (!raw) return;
      // 原型仅演示分类指令，所有记忆管理输入都留在本地。
      if (/以后|习惯|偏好|记忆|别名|记住|忘掉|忘记/.test(raw)) {
        const match = raw.match(/^以后咖啡都记(奶茶咖啡|三餐正餐)$/);
        const forget = /^忘掉咖啡的分类习惯$/.test(raw);
        const next = forget ? '' : match && habits.enabled && habits.learnCat ? match[1] : null;
        const id = Date.now();
        const changed = next !== null && next !== coffeeRule;
        if (changed) {
          setMemoryUndo({ id, previous: coffeeRule });
          setCoffeeRule(next);
        }
        const text = changed ? (forget ? '已忘记咖啡的分类习惯' : '咖啡 → ' + next)
          : '未修改。示例「以后咖啡都记奶茶咖啡」需开启分类偏好。';
        updateChat({ draft: '', messages: [...activeChat.messages, {
          id, raw, memory: true, queryReply: [{ label: '仅保存在本机', text }],
        }] });
        return;
      }
      if (forceLocal || !activeProvider) {
        runLocalOfflineParser(raw);
        return;
      }
      const scopes = [
        privacy.sendCategories && '分类名录',
        privacy.sendHistory && '对话上下文',
        privacy.sendSummary && '月度汇总',
      ].filter(Boolean);
      setOutboundSheet({ raw, provider: activeProvider, isImage: false, scopes });
    }

    function openProviderEditor(p, hintText = '', forceActivate = false) {
      setEditingProv({ ...p, setAsActive: forceActivate || p.id === activeProvId });
      setProvHint(hintText); setProvErr(''); setShowKey(false); setFetchedModels(false); setModelFilter(''); setTestStatus({ ok: false, text: '' });
      navigate('providerEdit');
    }

    function trySwitchProvider(p) {
      if (!p.apiKey?.trim() || !p.model?.trim()) {
        openProviderEditor(p, '请先填写 API Key 与模型名称，保存后将自动设为当前服务商。', true);
        return;
      }
      setActiveProvId(p.id);
    }

    function renderOnboarding() {
      if (obPhase === 0) {
        return (
          <>
            <header>
              <img className="portrait" src={MASCOT_DATA_URL} alt="" />
              <b>欢迎来到清欢账本</b>
              <span className="filler" />
              <button className="v7-btn-sm" onClick={() => navigate('ai')}>跳过</button>
            </header>
            <p className="hint" style={{ paddingTop: 4, paddingBottom: 4 }}>
              先挑一套顺眼的主题风格，选完直接进入应用上手引导。
            </p>
            <div className="v7-onboard-theme-grid">
              {Object.values(THEMES).map((x) => (
                <button
                  key={x.id}
                  className="v7-theme-pick"
                  aria-pressed={x.id === t.id}
                  style={{ background: x.canvas, color: x.text }}
                  onClick={() => themeSet(x.id)}
                >
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%' }}>
                    <Icon3D name="调色盘" themeId={x.id} size={32} />
                    {x.id === t.id && <span className="v7-badge solid">已选</span>}
                  </div>
                  <strong style={{ fontSize: 14, color: x.text }}>{x.name}</strong>
                  <small style={{ color: x.textSub, fontSize: 11 }}>{x.dark ? '黑曜鎏金星盘' : x.scroll ? '宣纸朱砂玉玺' : x.glass ? '冰青琉璃星芒' : '青瓷玉露方孔钱'}</small>
                </button>
              ))}
            </div>
            <button className="primary wide" onClick={() => { setObPhase(1); setObStep(0); }}>
              选好了，开始上手引导
            </button>
          </>
        );
      }
      return obStep === 0 ? renderAi() : obStep === 1 ? renderBills() : renderAssets();
    }

    function beginDictation(source) {
      if (dictation) return;
      if (voiceSim !== 'recording') { setVoiceOpen(true); return; }
      navigate('ai');
      setSeconds(0);
      setDictation({ source, original: activeChat.draft, id: activeChat.id });
    }
    function endDictation(discard = false) {
      if (!dictation) return;
      if (discard) setDictation(null);
      else setDictation({ ...dictation, source: 'finishing' });
    }
    React.useEffect(() => {
      if (!dictation) return;
      if (route !== 'ai' || activeChat.id !== dictation.id) { setDictation(null); return; }
      if (dictation.source === 'finishing') {
        const id = setTimeout(() => {
          updateChat({ draft: dictation.original + voiceText });
          setDictation(null);
        }, 350);
        return () => clearTimeout(id);
      }
      const id = setInterval(() => setSeconds(s => s + 1), 1000);
      const timeout = setTimeout(() => endDictation(), dictation.source === 'hold' ? 30000 : 4000);
      return () => { clearInterval(id); clearTimeout(timeout); };
    }, [dictation, route, activeChat.id]);
    function renderAi() {
      const selected = current && !current.isArchived ? current : def;
      const badgeTitle = t.dark ? '星轨入账' : t.scroll ? '朱砂落印' : t.glass ? '实时入账' : '玉签入账';
      const linked = (m) => (m.ids || []).map((id) => rows.find((r) => r.id === id)).filter(Boolean);
      const newChat = () => {
        const id = nextId(threads);
        chat([{ id, title: '', draft: '', pin: false, updated: '刚刚', messages: [] }, ...threads]);
        switchChat(id);
      };
      const triggerCamera = () => {
        if (!activeProvider || !activeProvider.vision || !privacy.sendImages) {
          setVisionBlockedModal(true);
          return;
        }
        const scopes = ['小票图片', privacy.sendCategories && '分类名录'].filter(Boolean);
        setOutboundSheet({ raw: '小票图片 · 瑞幸咖啡', previewCents: 2850, isImage: true, provider: activeProvider, scopes });
      };
      return (
        <>
          <header>
            <img className="portrait" src={MASCOT_DATA_URL} alt="" />
            <b>清欢智记</b>
            <button className="v7-badge" style={{ minHeight: 48 }} onClick={() => navigate('providers')}>
              {activeProvider ? activeProvider.name : '本地模式'}
            </button>
            <span className="filler" />
            {circle('历史会话', 'history', () => { origin('ai'); navigate('sessions'); })}
            {circle('新建会话', 'newChat', newChat)}
          </header>
          <div className="strip chatBook">
            {tag(selected.name, startBook, 'down')}
            <small>月支 <b><Amount cents={expense} /></b></small>
          </div>
          {!activeChat.messages.length ? (
            <div className="empty" style={{ paddingTop: 26 }}>
              <img src={MASCOT_DATA_URL} alt="" style={{ width: 72, height: 72 }} />
              <h3>记下今天的小事</h3>
              <p>支持空格拆分多笔，或长按底栏中轴直启本机离线语音。</p>
              <div className="tags" style={{ justifyContent: 'center' }}>
                <button onClick={() => commitAiText('午餐28 咖啡19', { forceLocal: true })}>试试「午餐28 咖啡19」</button>
                <button onClick={() => commitAiText('这个月花了多少', { forceLocal: true })}>这个月花了多少</button>
                {!rows.length && <button onClick={() => { setObPhase(0); navigate('onboarding'); }}>新手引导</button>}
              </div>
            </div>
          ) : (
            activeChat.messages.map((m) => {
              const entries = linked(m);
              return (
                <React.Fragment key={m.id}>
                  <div className="bubble">{m.raw}</div>
                  {m.queryReply ? (
                    <div className="panel v7-chat-reply">
                      <div className="v7-chat-metrics">
                        {m.queryReply.map((qItem) => (
                          <div key={qItem.label} style={{ background: 'var(--bg)', borderRadius: 'var(--btn-r)', padding: '8px 10px' }}>
                            <small>{qItem.label}</small>
                            <strong style={{ display: 'block', marginTop: 3 }}>
                              {qItem.text ? qItem.text : <Amount cents={qItem.val} />}
                            </strong>
                          </div>
                        ))}
                      </div>
                      {m.memory && memoryUndo?.id === m.id && (
                        <button className="v7-btn-sm" style={{ minHeight: 48 }} onClick={() => {
                          setCoffeeRule(memoryUndo.previous);
                          setMemoryUndo(null);
                          updateChat({ messages: activeChat.messages.map(x => x.id === m.id
                            ? { ...x, queryReply: [{ label: '仅保存在本机', text: '已撤销本次习惯变更' }] } : x) });
                        }}>撤销习惯变更</button>
                      )}
                      {m.tokens && <small style={{ display: 'block', marginTop: 8 }}>{m.tokens}</small>}
                    </div>
                  ) : (
                    <div className="v7-ai-card">
                      <div className="v7-ai-card-head">
                        <span>{badgeTitle} · {selected.name}</span>
                        <span className={'v7-badge ' + (entries.length ? 'ok' : '')}>{entries.length ? '✓ 已入账' : '已撤销'}</span>
                      </div>
                      {entries.map((x) => (
                        <button key={x.id} className="line" style={{ minHeight: 54, padding: '8px 12px' }} onClick={() => enter(x, 'ai')}>
                          {dir('categories', x.cat || {}, 34)}
                          <span className="grow">
                            <strong>{x.title}</strong>
                            <small>{[x.cat?.name || '待分类', x.acct?.name].filter(Boolean).join(' · ')}</small>
                          </span>
                          <b><Amount cents={x.amountCents} rootType={x.rootType} signed /></b>
                        </button>
                      ))}
                      {entries.length > 0 && (
                        <div className="v7-ai-actions">
                          <button className="undo-btn" onClick={() => removeRows(entries.map((e) => e.id))}>↩ {entries.length > 1 ? "撤销全部" : "撤销"}</button>
                          <button className="edit-btn" onClick={() => {
                            if (entries.length === 1) enter(entries[0], 'ai');
                            else { setEditChoices(entries); navigate('chooseEdit'); }
                          }}>✎ 编辑</button>
                        </div>
                      )}
                      {m.tokens && <div className="v7-ai-meta"><span>{m.tokens}</span><span>点击单笔可细改</span></div>}
                    </div>
                  )}
                  {m.tokens?.includes('在线') && (
                    <button className="v7-btn-sm" style={{ minHeight: 48 }} onClick={() => setUsageOpen(true)}>
                      输入 409 · 输出 400 · 809 tok · 明细
                    </button>
                  )}
                </React.Fragment>
              );
            })
          )}
          <div className="v7-composer">
            {dictation && <div className="dictation-state" role="status">
              {dictation.source === 'finishing' ? '已停录 · 正在校正文字…' :
                '听写 00:' + String(seconds).padStart(2, '0') + (dictation.source === 'hold' ? '   松开停止 · 上滑取消' : '   说完自动停止')}
            </div>}
            <div className="v7-composer-bar">
              <button className="v7-composer-icon" aria-label="记一笔" onClick={() => enter(null, 'ai')}><U name="keypad" size={16} /></button>
              <button className="v7-composer-icon" aria-label="选择账单文件" disabled={!!dictation} onClick={() => showSampleBill(true)}>
                <svg aria-hidden="true" width="19" height="19" viewBox="0 0 24 24" fill="currentColor">
                  <path fillRule="evenodd" d="M6 2h8l6 6v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2Zm7 2v5h5Zm-5 8v2h8v-2Zm0 4v2h6v-2Z"/>
                </svg>
              </button>
              <ComposerText
                placeholder="记账或查账"
                readOnly={!!dictation}
                value={dictation ? dictation.original + voiceText.slice(0, seconds * 5) : activeChat.draft}
                onChange={(e) => updateChat({ draft: e.target.value })}
                onKeyDown={(e) => {
                  if (!dictation && e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
                    e.preventDefault();
                    commitAiText();
                  }
                }}
              />
              <button className="v7-composer-icon" aria-label="拍小票" disabled={!!dictation} onClick={triggerCamera}><U name="camera" size={19} /></button>
              {dictation ? <button className="v7-composer-icon" aria-label="停止语音输入" disabled={dictation.source === 'finishing'} onClick={() => endDictation()}>■</button> :
                activeChat.draft.trim() ? <button className="v7-btn-sm primary-sm" aria-label="发送" style={{ minWidth: 48, minHeight: 48 }} onClick={() => commitAiText()}>
                  {t.scroll ? '记下' : '↑'}
                </button> :
                <button className="v7-composer-icon" aria-label="离线语音" onClick={() => beginDictation('tap')}><U name="mic" size={16} /></button>}
            </div>
          </div>
        </>
      );
    }

    function transactionList(items, from) {
      return (
        <>
          <div className="panel">
            {items.slice(0, limit).map((x) => (
              <button className="line tx" key={x.id} onClick={() => { setSelectedLandscapeId(x.id); if (mode !== 'landscape') { setSource(from); select(x); navigate('detail'); } }}>
                {dir('categories', x.cat || {})}
                <span className="grow">
                  <strong>{x.title}</strong>
                  <small>{x.date} · {x.cat?.name || '待分类'}</small>
                </span>
                <b><Amount cents={x.amountCents} rootType={x.rootType} signed /></b>
              </button>
            ))}
          </div>
          {items.length > limit && <button className="link" onClick={() => more(limit + 30)}>查看更多流水</button>}
        </>
      );
    }

    function renderBills() {
      const dates = new Map(), daily = new Map();
      visible.slice(0, limit).forEach((x) => {
        if (!dates.has(x.date)) dates.set(x.date, []);
        dates.get(x.date).push(x);
      });
      for (const r of visible) {
        if (!daily.has(r.date)) daily.set(r.date, {});
        daily.get(r.date)[r.rootType] = (daily.get(r.date)[r.rootType] || 0) + r.amountCents;
      }
      const bAmt = budget[ym] || 0;
      const bPct = bAmt > 0 ? Math.min(999, Math.round((expense * 100) / bAmt)) : 0;

      return (
        <>
          <header data-ob-anchor="bills-header">
            {bookButton}
            <span className="filler" />
            {!isArchive && !finding && pager}
            {!finding && circle('日历', 'calendar', () => { setDay(ym + '-01'); navigate('calendar'); })}
            {circle(finding ? '关闭搜索' : '搜索账单', finding ? 'close' : 'search', () => finding ? resetBill() : search(true))}
            {circle('记一笔', 'plus', () => enter(null, 'bills'), true)}
          </header>

          {finding ? (
            <>
              {find('空格组合：金额、商户、卡号尾号、日期…', q, (s) => { query(s); more(30); })}
              {q.trim() && (
                <>
                  <div className="strip"><small>跨全量命中 {int(visible.length)} 笔</small></div>
                  <div className="summary panel">
                    {Object.entries(types).map(([k, label]) => visible.some((x) => x.rootType === k) && (
                      <div key={k}><small>{label}</small><b><Amount cents={total(visible, k)} rootType={k} /></b></div>
                    ))}
                  </div>
                </>
              )}
            </>
          ) : rows.length > 0 ? (
            <div className="hero">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <span>{isArchive ? '历史账本 · 累计支出' : ym === last.slice(0, 7) ? '本月净支出' : `${dateLabel(ym)}净支出`}</span>
              </div>
              <strong><Amount cents={expense} /></strong>
              <div className="heroFoot">
                <button style={{ color: 'inherit', display: 'block', textAlign: 'left', minHeight: 48 }} onClick={() => navigate('budget')}>
                  <span style={{ opacity: 0.85, fontSize: 11 }}>预算</span>
                  <b>{bAmt > 0 ? `${bPct}%` : '去设置'}</b>
                </button>
                <span>收入 <b><Amount cents={income} /></b></span>
                <span>结余 <b><Amount cents={income - expense} /></b></span>
              </div>
            </div>
          ) : null}

          {!finding && (
            <div className="v7-pill-row">
              <button className={reviewItems.length ? 'active' : ''} onClick={() => navigate('review')}>待核对{reviewItems.length > 0 ? ` (${reviewItems.length})` : ''}</button>
              <button onClick={() => navigate('recurring')}>周期账单</button>
              <button onClick={() => navigate('events')}>AA 活动</button>
              <button onClick={() => navigate('templates')}>常用模板</button>
            </div>
          )}

          {!visible.length ? (
            !rows.length ? blank(
              <img src={MASCOT_DATA_URL} alt="" style={{ width: 88, height: 88 }} />,
              '从第一笔开始',
              '空库不展示全零卡片，直接记一笔或导入旧账本。',
              <>
                <button className="primary" onClick={() => enter(null, 'bills')}>记第一笔</button>
                <button className="link" onClick={onLoad}>导入历史账单</button>
              </>,
            ) : blank(pic('日历', 52), '本期暂无符合条件的账单', '换个月份或账本看看', tag('查看全部账本', () => { setBook(null); month(last.slice(0, 7)); resetBill(); }))
          ) : (
            [...dates].map(([dayKey, items]) => (
              <React.Fragment key={dayKey}>
                {title(
                  (finding || isArchive ? dayKey : dayKey.slice(5).replace('-', '月') + '日') + (dayKey === last ? ' · 最近' : ''),
                  <small style={{ display: 'inline-flex', gap: 8 }}>
                    {Object.entries(types).filter(([k]) => daily.get(dayKey)[k]).map(([k, label]) => (
                      <span key={k}>{label} <Amount cents={daily.get(dayKey)[k]} /></span>
                    ))}
                  </small>,
                )}
                <div className="panel">
                  {items.map((x) => (
                    <button className="line tx" key={x.id} onClick={() => { setSelectedLandscapeId(x.id); if (mode !== 'landscape') { setSource('bills'); select(x); navigate('detail'); } }}>
                      {dir('categories', x.cat || {})}
                      <span className="grow">
                        <strong>{x.title}</strong>
                        <small>{[x.cat?.name || '待分类', x.acct?.name].filter(Boolean).join(' · ')}</small>
                      </span>
                      <b><Amount cents={x.amountCents} rootType={x.rootType} signed /></b>
                    </button>
                  ))}
                </div>
              </React.Fragment>
            ))
          )}
        </>
      );
    }

    function renderChart(summary, whole, palette) {
      const label = t.dark ? '同心星盘' : t.scroll ? '节气色谱' : t.glass ? '琉璃晶弧' : '青瓷玉环';
      let offset = 0;
      const segments = summary.map(([name, v], i) => {
        const size = (100 * v) / whole, start = offset;
        offset += size;
        return { name, size, start, color: palette[i] };
      });
      const first = segments[0];
      const goldAccent = '#DFC080';
      const stars = Array.from({ length: 24 }, (_, i) => (
        <path key={i} transform={'rotate(' + 15 * i + ' 80 80)'} d={'M80 2v' + (i % 6 ? 3 : 7)} stroke={goldAccent} opacity={i % 6 ? 0.44 : 0.94} />
      ));
      return (
        <div className="composition" data-chart={label}>
          {t.scroll ? (
            <>
              <div className="ribbonTitle"><strong>{first.name}</strong><b>{first.size.toFixed(1)}%</b><span>占比</span></div>
              <svg viewBox="0 0 300 44">
                <path d="M0 3H300M0 41H300" stroke="currentColor" opacity=".45" />
                {segments.map((s) => <rect key={s.name} x={3 * s.start} width={3 * s.size} y="9" height="26" fill={s.color} />)}
                {Array.from({ length: 23 }, (_, i) => <path key={i} d={'M' + 12.5 * (i + 1) + ' 9v' + (i % 6 === 5 ? 26 : 6)} stroke={t.surfaceSolid} />)}
              </svg>
            </>
          ) : (
            <>
              <svg viewBox="0 0 160 160">
                {t.dark && stars}
                {t.dark && <circle cx="80" cy="80" r="72" stroke={goldAccent} strokeWidth="0.8" opacity=".28" fill="none" />}
                {t.glass && <circle cx="80" cy="80" r="76" stroke="#76cbe0" opacity=".6" strokeDasharray="1 4" fill="none" />}
                {segments.map((s, i) => {
                  const r = t.dark ? 67 - i * 6.5 : 60;
                  const gap = segments.length === 1 || t.dark ? 0 : Math.min(s.size * 0.2, t.glass ? 4.4 : 0.9);
                  return (
                    <g key={s.name} transform="rotate(-90 80 80)" fill="none">
                      {t.dark && <circle cx="80" cy="80" r={r} stroke={s.color} strokeWidth="4.2" opacity=".16" />}
                      <circle cx="80" cy="80" r={r} pathLength="100" stroke={s.color} strokeWidth={t.dark ? 4.2 : t.glass ? 14 : 25} strokeLinecap={t.dark || t.glass ? 'round' : 'butt'} strokeDasharray={s.size - gap + ' 100'} strokeDashoffset={t.dark ? 0 : -s.start - gap / 2} />
                    </g>
                  );
                })}
                {t.dark && <circle cx="80" cy="80" r="34" stroke={goldAccent} strokeWidth="0.9" strokeDasharray="2 3" opacity=".34" fill="none" />}
              </svg>
              <div className="core"><small>{first.name}</small><b>{first.size.toFixed(1)}%</b></div>
            </>
          )}
        </div>
      );
    }

    function renderStats() {
      const groups = new Map();
      for (const x of visible) if (x.rootType === metric) {
        const name = x.parent?.name || '待分类';
        groups.set(name, (groups.get(name) || 0) + x.amountCents);
      }
      const sorted = [...groups].sort((a, b) => b[1] - a[1]), whole = total(visible, metric);
      const summary = sorted.length <= 5 ? sorted : sorted.slice(0, 4).concat([['其余分类', sorted.slice(4).reduce((n, a) => n + a[1], 0)]]);
      const palette = t.dark ? ['#F1CE86', '#83D2C1', '#AEACE6', '#D49989', '#779EB7'] : t.scroll ? [t.expense, '#C08632', '#4D6D5E', '#756249', '#9E907C'] : t.glass ? ['#0B7080', '#187CB8', '#6D4FA0', '#18968C', '#7CA9BC'] : shades;
      const entries = visible.filter((x) => x.rootType === metric);
      const openGroup = (name) => { inspect(name); navigate('breakdown'); };
      if (route === 'breakdown') {
        const hits = entries.filter((x) => (x.parent?.name || '待分类') === drill);
        return (
          <>
            {top(drill, () => navigate('stats'), <small>{hits.length} 笔</small>)}
            {bookHero(types[metric], <Amount cents={total(hits, metric)} />, <p>{bookName}</p>)}
            {transactionList(hits, 'breakdown')}
          </>
        );
      }
      const bars = Array.from({ length: unit === '年' ? 12 : unit === '月' ? new Date(+ym.slice(0, 4), +ym.slice(5), 0).getDate() : 7 }, () => 0);
      for (const x of visible) if (x.rootType === metric) {
        const slot = unit === '年' ? +x.date.slice(5, 7) - 1 : unit === '周' ? Math.max(0, Math.min(6, 6 - Math.floor((stamp(weekEnd) - stamp(x.date)) / 86400000))) : +x.date.slice(8) - 1;
        if (slot >= 0 && slot < bars.length) bars[slot] += x.amountCents;
      }
      return (
        <>
          <header>
            <b>{t.dark ? '星盘统计' : t.scroll ? '岁时统计' : '收支统计'}</b>
            <span className="filler" />
            {bookButton}
            {circle('记一笔', 'plus', () => enter(null, 'stats'), true)}
          </header>
          <div className="strip">{stack(['周', '月', '年'], unit, period)}{pager}</div>
          <div className="panel summaryBox">{trio}</div>
          {title('分类构成', stack(['支出', '收入'], types[metric], (k) => metricSet(k === '支出' ? 'EXPENSE' : 'INCOME')))}
          {whole > 0 ? (
            <>
              <div className="panel chart">
                <div className="v7-chart-hero">{renderChart(summary, whole, palette)}</div>
                {summary.map(([name, v], i) => (
                  <button key={name} className="v7-prog-row" onClick={() => (name === '其余分类' ? expand(true) : openGroup(name))}>
                    <div className="strip" style={{ padding: 0, minHeight: 20 }}>
                      <strong style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                        <i className="v7-dot" style={{ background: palette[i % palette.length] }} />
                        {name} · {((v * 100) / whole).toFixed(1)}%
                      </strong>
                      <b><Amount cents={v} /></b>
                    </div>
                    <div className="v7-prog-track"><div className="v7-prog-fill" style={{ width: `${(v * 100) / whole}%`, background: palette[i % palette.length] }} /></div>
                  </button>
                ))}
                <button className="link" onClick={() => expand(!open)}>
                  {open ? '收起全部' : `全部 ${sorted.length} 个分类及金额`} <U name="down" size={14} />
                </button>
                {open && sorted.map(([name, v]) => (
                  <button key={name} className="strip wide" onClick={() => openGroup(name)}>
                    <span>{name}</span><b><Amount cents={v} /> ›</b>
                  </button>
                ))}
              </div>
              {title(types[metric] + '趋势', <small>{int(entries.length)} 笔流水</small>)}
              <div className="panel trend">
                <div>{bars.map((v, i) => <i aria-label={`第 ${i + 1} 项`} key={i} style={{ height: (v ? Math.max(4, (v / Math.max(...bars, 1)) * 100) : 0) + '%' }} />)}</div>
                <small>{unit === '年' ? '1 月至 12 月' : unit === '月' ? `1 日至 ${bars.length} 日` : '最近七天'}</small>
              </div>
              {title('单笔排行', <small>前 5 笔</small>)}
              {transactionList([...entries].sort((a, b) => b.amountCents - a.amountCents).slice(0, 5), 'stats')}
            </>
          ) : blank(pic('计算器', 52), '本周期暂无' + types[metric], '记一笔后会展示分类构成与趋势图。', tag('记一笔', () => enter(null, 'stats')))}
        </>
      );
    }

    function renderAssets() {
      const fund = assetTab === '资金', sub = assetTab === '订阅', items = wealth[assetTab], accounts = vals(d.accounts);
      const display = (v, rootType) => (masked ? '••••' : <Amount cents={v} rootType={rootType} />);
      const summary = (entries) => {
        const sum = (debt) => entries.reduce((s, e) => s + (!!e.liability === debt ? e.amount : 0), 0);
        const positive = sum(false), debt = sum(true);
        return { positive, debt, net: positive - debt };
      };
      const days = (x) => Math.max(1, 1 + Math.round((stamp(today()) - stamp(x.date)) / 86400000));
      const daily = (x) => (cents(x.price) + (x.extra || 0)) / (sub ? x.cycle : days(x));
      if (route === 'assetDetail' && assetDraft) {
        const x = items.find((entry) => entry.id === assetDraft.id) || assetDraft;
        const hasRule = recurringItems.some((r) => r.subscription === x.id);
        return <>
          {top(assetTab + '详情', () => navigate('assets'))}
          <div className="panel v7-asset-details">
            <div className="line">{pic(glyph(x))}<h3 className="grow">{x.name}</h3></div>
            <p>{x.active ? (sub ? '订阅中' : '在用') : x.paused ? '已暂停' : '已结束'}</p>
            <p>{sub ? '每期费用' : '购入金额'} <Amount cents={cents(x.price)} /></p>
            <p>{sub ? '订阅开始日期' : '购入日期'} · {x.date}</p>
            {sub && <p>每 {x.cycle} 天 {x.active && (x.auto ? '· 自动续费' : '· 到期不续')}</p>}
          </div>
          {sub && x.active && <button className="v7-btn-sm wide" disabled={hasRule} onClick={() =>
            setRecurringItems([...recurringItems, { id: nextId(recurringItems), subscription: x.id,
              name: x.name, amountCents: cents(x.price), cycle: '每 ' + x.cycle + ' 天', status: '待确认' }])
          }>{hasRule ? '已加入周期账单' : '添加到周期账单'}</button>}
          <button className="primary wide" onClick={() => start(x)}>编辑{assetTab}</button>
        </>;
      }
      function start(item = null) {
        if (masked) return;
        prepare(item ? { ...item, newAcctId: d.accounts[0]?.id, newAmt: '' } : {
          date: today(), name: fund ? '本期盘点' : '', entries: [], cycle: 30, price: '', active: true, auto: true,
          iconKey: sub ? 'sub_video' : 'shop_digital', newAcctId: d.accounts[0]?.id, newAmt: '',
        });
        navigate('assetEdit');
      };
      if (route === 'assetEdit') {
        const a = assetDraft || { date: today(), name: '', entries: [], cycle: 30, price: '', active: true, auto: true, newAcctId: d.accounts[0]?.id, newAmt: '' };
        const update = (patch) => prepare({ ...a, ...patch });
        const validCycle = !sub || (Number.isInteger(a.cycle) && a.cycle > 0);
        const canSave = a.name.trim() && !!a.date && validCycle && (fund ? a.entries.length > 0 : numeric(a.price));
        const back = () => navigate(!fund && a.id ? 'assetDetail' : 'assets');
        const commitAsset = () => {
          const entry = { ...a, id: a.id ?? nextId(items) };
          delete entry.newAcctId; delete entry.newAmt;
          const next = [entry, ...items.filter((x) => x.id !== entry.id)].sort((x, y) => y.date.localeCompare(x.date));
          record({ ...wealth, [assetTab]: next });
          back();
        };
        return (
          <>
            {top((a.id ? '编辑' : '新增') + (fund ? '盘点' : assetTab), back)}
            <div className="panel">
              {formInput('名称', a.name, (name) => update({ name }))}
              {formInput(fund ? '盘点日期' : '起始日期', a.date, (date) => update({ date }), 'date')}
              {fund ? (
                <>
                  {optionRow('选择账户', a.newAcctId || d.accounts[0]?.id, d.accounts.map((ac) => [ac.id, ac.name + (ac.isLiability ? '（负债）' : '')]), (v) => update({ newAcctId: +v }))}
                  <div className="v7-field-block">
                    <label>余额 / 待还金额（元）</label>
                    <div className="v7-inline-input-row">
                      <input placeholder="0.00" value={a.newAmt || ''} onChange={(e) => update({ newAmt: e.target.value })} />
                      <button className="v7-btn-sm primary-sm" disabled={!numeric(a.newAmt || '')} onClick={() => {
                        const accObj = accounts[a.newAcctId || d.accounts[0]?.id];
                        if (!accObj) return;
                        update({
                          entries: [...a.entries.filter((e) => e.id !== accObj.id), { id: accObj.id, name: accObj.name, liability: accObj.isLiability, amount: cents(a.newAmt) }],
                          newAmt: '',
                        });
                      }}>计入本期</button>
                    </div>
                  </div>
                </>
              ) : (
                <>
                  {formInput(sub ? '每期费用（元）' : '购入金额（元）', a.price, (price) => update({ price }))}
                  {sub && formInput('周期天数', a.cycle, (cycle) => update({ cycle: cycle ? Number(cycle) : '' }), 'number')}
                  {!validCycle && <p role="alert">请输入大于 0 的整数天数</p>}
                  {sub && a.active && (
                    <div className="line"><span className="grow"><strong>自动续费</strong></span><Toggle theme={t} label="自动续费" checked={!!a.auto} onChange={(auto) => update({ auto })} /></div>
                  )}
                  {sub ? stack(['订阅中', '已暂停', '已结束'], a.active ? '订阅中' : a.paused ? '已暂停' : '已结束',
                    (label) => update({ active: label === '订阅中', paused: label === '已暂停' }))
                    : <div className="line"><span className="grow"><strong>物品在用中</strong></span><Toggle theme={t} label="状态" checked={!!a.active} onChange={(active) => update({ active })} /></div>}
                </>
              )}
            </div>
            {fund && a.entries.length > 0 && (
              <>
                {title(`已计入 ${a.entries.length} 个账户`, <Amount cents={summary(a.entries).net} />)}
                <div className="panel">
                  {a.entries.map((e) => (
                    <div className="line" key={e.id}>
                      <span className="grow"><strong>{e.name || accounts[e.id]?.name}</strong><small>{e.liability ? '负债' : '余额'}</small></span>
                      <b><Amount cents={e.liability ? -e.amount : e.amount} rootType={e.liability ? 'EXPENSE' : ''} /></b>
                      <button className="v7-btn-sm" onClick={() => update({ entries: a.entries.filter((x) => x.id !== e.id) })}>移除</button>
                    </div>
                  ))}
                </div>
              </>
            )}
            <button className="primary wide" disabled={!canSave} onClick={commitAsset}>保存{fund ? '盘点' : assetTab}</button>
          </>
        );
      }
      const cur = items[0], active = items.filter((x) => x.active);
      const val = fund ? summary(cur?.entries || []) : null;
      const perDay = fund ? 0 : active.reduce((s, x) => s + daily(x), 0);
      const raw = active.reduce((s, x) => s + cents(x.price || 0), 0);
      const emptyTitle = fund ? '暂无盘点记录' : sub ? '暂无订阅记录' : '暂无在用物品';
      const ctaLabel = fund ? '记第一期盘点' : sub ? '添加订阅' : '添加物品';
      return (
        <>
          <header>
            <b>资产</b>
            <span className="filler" />
            {circle(masked ? '显示金额' : '隐藏金额', 'eye', () => mask(!masked), masked)}
            {!masked && circle('新增' + (fund ? '盘点' : assetTab), 'plus', () => start(), true)}
          </header>
          <div data-ob-anchor="assets-seg">{stack(['资金', '物品', '订阅'], assetTab, setAssetTab)}</div>
          {bookHero(
            fund ? '净资产' : sub ? '每 30 天均摊' : '在用物品原值',
            !cur ? (fund ? '待盘点' : '暂无记录') : display(fund ? val.net : sub ? Math.round(perDay * 30) : raw),
            cur ? (
              <div className="heroFoot">
                <span>{fund ? '总资产' : sub ? '生效' : '在用'} <b>{fund ? display(val.positive) : active.length + (sub ? ' 项' : ' 件')}</b></span>
                <span>{fund ? '负债' : sub ? '年计' : '日均成本'} <b>{display(fund ? val.debt : Math.round(perDay * (sub ? 365 : 1)))}</b></span>
              </div>
            ) : (
              <p>{fund ? '按实际余额盘点，流水不会自动折算成资产。' : sub ? '按续费周期换算每月成本。' : '从购入日开始计算每天的使用成本。'}</p>
            ),
          )}
          {!cur ? (
            blank(pic(fund ? '钱包' : sub ? '播放' : '电脑', 52), emptyTitle, fund ? '可先录入常用账户实际余额。' : '只用于成本分析，不重复记账。', <button className="primary" onClick={() => start()}>{ctaLabel}</button>)
          ) : fund ? (
            <>
              {title(cur.date, !masked && tag('编辑本期', () => start(cur), 'edit'))}
              <div className="panel">
                {cur.entries.map((x) => (
                  <div className="line" key={x.id}>
                    {dir('accounts', accounts[x.id] || x)}
                    <span className="grow"><strong>{x.name || accounts[x.id]?.name || '历史账户'}</strong><small>{x.liability ? '负债' : '余额'}</small></span>
                    <b>{display(x.liability ? -x.amount : x.amount, x.liability ? 'EXPENSE' : '')}</b>
                  </div>
                ))}
              </div>
              {items.length > 1 && (
                <details><summary>历史盘点 · {items.length - 1} 期</summary>
                  <div className="panel">{items.slice(1).map((x) => row(pic('日历'), x.name, masked ? '••••' : <Amount cents={summary(x.entries).net} />, () => start(x), x.date))}</div>
                </details>
              )}
            </>
          ) : (
            <>
              {title(sub ? '续费计划' : '物品清单')}
              <div className="panel">
                {items.map((x) => row(pic(glyph(x)), x.name, masked ? '••••' : <Amount cents={sub ? cents(x.price) : Math.round(daily(x))} />, () => { if (!masked) { prepare(x); navigate('assetDetail'); } }, !x.active ? (x.paused ? '已暂停' : '已结束') : sub ? `每 ${x.cycle} 天 · ${x.auto ? '自动续费' : '手动续费'}` : `已用 ${days(x)} 天 · 日均`))}
              </div>
            </>
          )}
          {fund && <button className="link" onClick={() => list('accounts', 'assets')}>账户管理</button>}
        </>
      );
    }

    function renderEditor() {
      const a = draft || createDraft(null, 'bills');
      const update = (patch) => edit({ ...a, ...patch });
      const choice = a.cat, root = choice.rootType;
      const active = d.categories.filter((c) => !c.isArchived);
      const parents = active.filter((c) => c.rootType === root && !c.parentId), parent = choice.parentId || choice.id;
      const children = active.filter((c) => c.parentId === parent);
      const transfer = isTransfer(choice);
      const curMood = MOODS.find((m) => m.id === (a.mood || 'NEUTRAL')) || MOODS[2];
      const value = calc && numpad ? String((calc.base + calc.sign * cents(numpad)) / 100) : numpad;
      const valid = numeric(value) && (!transfer || (a.acct && a.to && a.acct !== a.to));
      const commit = (again) => {
        if (a.newTemplate) {
          setTemplates([...templates, { id: nextId(templates), name: a.merchant || a.note || choice.name,
            amountCents: cents(value), catIcon: choice.iconKey, categoryId: choice.id, cat: choice.name,
            icon: '收据', acctId: a.acct, count: 0, preset: { merchant: a.merchant, note: a.note, acct: a.acct, book: a.book, platform: a.platform, person: a.person } }]);
          edit(null); calculate(null); amount(''); navigate('templates'); return;
        }
        save(a, value); calculate(null); amount('');
        // Keep selected mood when tapping 再记!
        if (again) edit({ ...createDraft(null, a.back), date: a.date, book: a.book, acct: a.acct, cat: a.cat, mood: a.mood });
        else { edit(null); navigate(a.back); }
      };
      if (route === 'attributes') {
        return (
          <>
            {top('更多字段', () => navigate('editor'))}
            <div className="panel">
              {formInput('日期', a.date, (date) => update({ date }), 'date')}
              {formInput('时间', a.time, (time) => update({ time }), 'time')}
              {formInput('商户', a.merchant, (merchant) => update({ merchant }))}
              {formInput('备注', a.note, (note) => update({ note }))}
              {row(pic('家人'), '关联人', vals(d.people)[a.person]?.name || '本人', () => list('people', 'attributes', 'person'))}
              {row(pic('购物车'), '消费平台', vals(d.platforms)[a.platform]?.name || '未选择', () => list('platforms', 'attributes', 'platform'))}
              {row(pic('书本'), '账本管理', `${1 + a.extra.length} 本`, () => navigate('editBook'))}
              {row(pic('星星'), '记账心情', `${curMood.emoji} ${curMood.label}`, () => setMoodSheet(true))}
              {row(pic('分账'), '转为 AA 活动分账', '多人分摊', () => navigate('events'))}
            </div>
            <button className="primary wide" onClick={() => navigate('editor')}>完成</button>
          </>
        );
      }
      const keypress = (key) => {
        if (key === '退格' && !numpad && calc) { amount(String(calc.base / 100)); calculate(null); return; }
        const val = key === '退格' ? numpad.slice(0, -1) : key === '.' && !numpad ? '0.' : numpad + key;
        if (/^\d{0,8}(\.\d{0,2})?$/.test(val)) amount(val);
      };
      return (
        <>
          <header>
            {tag(ledgers[a.book]?.name || def.name, () => { edit(a); navigate('editBook'); }, 'down')}
            <div style={{ flex: 1, margin: '0 4px' }}>
              {stack(['支出', '收入', '不计'], root === 'EXCLUDED' ? '不计' : types[root], (v) => {
                const rt = v === '不计' ? 'EXCLUDED' : v === '收入' ? 'INCOME' : 'EXPENSE';
                const c = active.find((x) => x.rootType === rt && x.parentId) || active.find((x) => x.rootType === rt);
                if (c) update({ cat: c });
              })}
            </div>
            {circle('关闭', 'close', () => { edit(null); amount(''); navigate(a.back); })}
          </header>
          <div className="panel line entry">
            <button aria-label="更换分类图标" onClick={() => { edit(a); change('categories', choice, 'editor'); }} style={{ position: 'relative', minWidth: 48, minHeight: 48 }}>
              {dir('categories', choice, 36)}
              <span style={{ position: 'absolute', right: 0, bottom: 0, width: 16, height: 16, borderRadius: 'var(--pill-r)', background: 'var(--accent)', color: 'var(--on)', fontSize: 10, display: 'grid', placeItems: 'center' }}>✎</span>
            </button>
            <span className="grow">
              <strong>{parents.find((p) => p.id === parent)?.name}</strong>
              <small>{choice.name}</small>
            </span>
            {calc && <small><Amount cents={calc.base} /> {calc.sign === 1 ? '+' : '−'}</small>}
            <b><Amount cents={cents(numpad || '0')} rootType={root} /></b>
          </div>
          <div className="catScroll">
            <div className="grid6">
              {parents.map((p) => (
                <button key={p.id} aria-pressed={p.id === parent} onClick={() => update({ cat: p.id === parent ? choice : active.find((x) => x.parentId === p.id) || p })}>
                  {dir('categories', p, 32)}<span>{p.name}</span>
                </button>
              ))}
              <button onClick={() => { edit(a); list('categories', 'editor'); typeSet(root); }}><U name="settings" />管理</button>
            </div>
            <div className="tags subs" style={{ gridTemplateColumns: children.length === 4 ? '1fr 1fr' : 'repeat(3,1fr)' }}>
              {children.map((c) => (
                <button key={c.id} aria-pressed={choice.id === c.id} onClick={() => update({ cat: c })}>
                  {dir('categories', c, 26)}{c.name}
                </button>
              ))}
            </div>
          </div>
          <div className="v7-pill-row" style={{ paddingTop: 6 }}>
            {!a.newTemplate && <button onClick={() => { edit(a); navigate('attributes'); }}>📅 {a.date === today() ? '今天' : a.date.slice(5)}</button>}
            <button onClick={() => { edit(a); list('accounts', 'editor', 'acct'); }}>
              💳 {transfer ? '转出 · ' : ''}{vals(d.accounts)[a.acct]?.name || '选账户'}
            </button>
            {transfer ? (
              <button className="active" onClick={() => { edit(a); list('accounts', 'editor', 'to'); }}>
                → {vals(d.accounts)[a.to]?.name || '选转入账户'}
              </button>
            ) : (
              <button onClick={() => { edit(a); list('people', 'editor', 'person'); }}>
                👥 {vals(d.people)[a.person]?.name || '关联人'}
              </button>
            )}
            <button onClick={() => { edit(a); navigate('attributes'); }}>⋯ 更多</button>
          </div>
          <div className="strip inputs" style={{ paddingTop: 2, paddingBottom: 6 }}>
            <input placeholder="商户或备注（选填）…" value={a.merchant || a.note} onChange={(e) => update({ merchant: e.target.value, note: e.target.value })} />
            {!a.newTemplate && <button className="v7-mood-chip" onClick={() => setMoodSheet(true)} title="记账心情（默认平静）">
              {curMood.emoji} {curMood.label}
            </button>}
          </div>
          <div className="keys">
            {['7', '8', '9', '4', '5', '6', '1', '2', '3', '.', '0', '退格'].map((k) => (
              <button key={k} onClick={() => keypress(k)}>{k === '退格' ? <U name="backspace" /> : k}</button>
            ))}
            {['+', '−'].map((k, i) => (
              <button key={k} style={{ gridArea: i + 1 + '/4' }} disabled={!numeric(value)} onClick={() => { calculate({ base: cents(value), sign: i ? -1 : 1 }); amount(''); }}>{k}</button>
            ))}
            {!a.newTemplate && <button className="again" disabled={!valid} onClick={() => commit(true)}>再记</button>}
            <button className="main" style={a.newTemplate ? { gridArea: "3 / 4 / 5 / 5", fontSize: 13 } : undefined} disabled={!valid || (a.newTemplate && transfer)} onClick={() => commit(false)}>{a.newTemplate ? '保存模板' : '完成'}</button>
          </div>
        </>
      );
    }

    function renderMine() {
      const enabledApps = ['微信', '支付宝', '云闪付', '京东', '美团'].filter((k) => autoCfg[k]).length;
      const autoText = autoCfg.a11y ? `已开启 · ${enabledApps} 个应用` : '未开启';
      const voiceLabel = voiceSim === 'not_installed' ? '未下载' : voiceSim === 'downloading' ? '下载中 64%' : voiceSim === 'no_perm' ? '需麦克风权限' : '已下载';
      const privText = [privacy.appLock && '应用锁', privacy.noShot && '防截屏', privacy.hideRecent && '隐藏预览'].filter(Boolean).join(' · ') || '未开启';
      const daysRecorded = rows.length ? new Set(rows.map((r) => r.date)).size : 0;

      return (
        <>
          <div className="profile">
            <img src={MASCOT_DATA_URL} alt="" />
            <div>
              <h2>清欢账本</h2>
              <p>{daysRecorded} 天 · {int(rows.length)} 笔</p>
            </div>
          </div>

          {/* Group 1: Intelligence */}
          {title('智能记账与语音')}
          <div className="panel">
            {row(pic('闪电', 32), '自动记账', autoText, () => navigate('automation'))}
            {row(pic('芯片', 32), 'AI 服务商', activeProvider ? activeProvider.name : '本地离线', () => navigate('providers'))}
            {row(pic('纸飞机', 32), '会话管理', `${threads.filter((x) => x.messages.length).length} 个`, () => { origin('mine'); navigate('sessions'); })}
            {row(pic('耳机', 32), '离线语音', voiceLabel, () => navigate('voice'))}
          </div>

          {/* Group 2: Ledgers & Directory (Complete Direct Access) */}
          {title('账本与资料')}
          <div className="panel">
            {row(pic('书本', 32), '账本管理', `默认 · ${def.name}`, () => navigate('ledgers'))}
            {row(pic('调色盘', 32), '外观主题', t.name, () => navigate('themes'))}
            {row(pic('档案', 32), '收支分类', `${d.categories.filter((c) => !c.isArchived).length} 个`, () => list('categories'))}
            {row(pic('钱包', 32), '支付账户', `${d.accounts.length} 个`, () => list('accounts'))}
            {row(pic('家人', 32), '关联人', `${d.people.filter((p) => p.parentId).length} 人`, () => list('people'))}
            {row(pic('购物车', 32), '消费平台', `${d.platforms.length} 个`, () => list('platforms'))}
          </div>
          {/* Group 3: Habits, Data & Privacy */}
          {title('习惯、数据与安全')}
          <div className="panel">
            {row(pic('星星', 32), '记账习惯', habits.enabled ? '已开启' : '已暂停', () => navigate('habits'))}
            {row(pic('云盘', 32), '数据管理', '导入与备份', () => navigate('data'))}
            {row(pic('收纳盒', 32), '回收站', `${trash.length} 笔待恢复`, () => { origin('mine'); navigate('trash'); })}
            {row(pic('储物柜', 32), '隐私与安全', privText, () => { origin('mine'); navigate('privacy'); })}
            {row(pic('地球', 32), '使用指南与关于', '上手与版本', () => navigate('guide'))}
          </div>
        </>
      );
    }

    function renderProviders() {
      const enabledList = providers.filter((p) => p.enabled || p.id === activeProvId);
      const hiddenCount = providers.filter((p) => !p.enabled && p.id !== activeProvId).length;
      return (
        <>
          {top('AI 服务商', () => navigate(providerSource), circle('新增自定义服务商', 'plus', () => openProviderEditor({
            id: 'custom_' + Date.now(), logo: 'openai', name: '我的自定义 AI', protocol: 'OPENAI_COMPATIBLE',
            baseUrl: 'https://', apiKey: '', model: '', vision: true, effort: '自动', enabled: true, builtIn: false, price: '自定义', models: [],
          }), true))}

          {/* Single-row Current Provider Summary Card — zero fake metrics, zero bubbling double-click */}
          <div className="panel v7-provider-head">
            <div className="v7-provider-top">
              {activeProvider ? <ProviderLogo id={activeProvider.logo} size={32} /> : pic('芯片', 32)}
              <div className="grow">
                <strong style={{ display: 'block', fontSize: 15 }}>{activeProvider ? activeProvider.name : '仅本地离线模式'}</strong>
                <small>{activeProvider ? `当前模型 · ${activeProvider.model}` : '默认离线解析 · 零联网请求'}</small>
              </div>
              {activeProvider ? (
                <button className="v7-btn-sm" onClick={() => openProviderEditor(activeProvider)}>配置</button>
              ) : (
                <span className="v7-badge ok">离线</span>
              )}
            </div>
          </div>

          <div className="panel">
            <div className={'v7-provider-row ' + (!activeProvider ? 'active-row' : '')}>
              <button className="row-main" onClick={() => setActiveProvId('')}>
                {pic('芯片', 28)}
                <div className="grow">
                  <strong style={{ fontSize: 14 }}>仅本地离线（默认）</strong>
                  <small>断网可用 · 账单完全不出设备</small>
                </div>
              </button>
              {!activeProvider ? <span className="v7-badge solid">使用中</span> : <button className="v7-btn-sm" onClick={() => setActiveProvId('')}>切换</button>}
            </div>

            {enabledList.map((p) => {
              const isCur = activeProvider?.id === p.id;
              const hasKey = Boolean(p.apiKey?.trim());
              return (
                <div key={p.id} className={'v7-provider-row ' + (isCur ? 'active-row' : '')}>
                  <button
                    className="row-main"
                    onClick={() => trySwitchProvider(p)}
                  >
                    <ProviderLogo id={p.logo} size={28} />
                    <div className="grow">
                      <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                        <strong style={{ fontSize: 14 }}>{p.name}</strong>
                        {p.vision && <span className="v7-badge">识图</span>}
                      </div>
                      <small>{hasKey ? `已配密钥 · ${p.model || '未选模型'}` : `未填密钥 · 点此配置 · ${p.price}`}</small>
                    </div>
                  </button>
                  {isCur && <span className="v7-badge solid">使用中</span>}
                  <button className="v7-btn-sm" onClick={() => openProviderEditor(p)}>编辑</button>
                </div>
              );
            })}
          </div>

          <div className="v7-btn-pair" style={{ marginTop: 6 }}>
            <button className="ghost" onClick={() => navigate('providerMore')}>更多服务商 ({hiddenCount})</button>
            <button className="ghost" onClick={() => { origin('providers'); navigate('privacy'); }}>隐私与安全 ›</button>
          </div>
        </>
      );
    }

    function renderProviderEdit() {
      const p = editingProv || providers[0];
      const patch = (o) => { setEditingProv({ ...p, ...o }); setProvErr(''); };
      const isHttp = /^http:\/\//i.test(p.baseUrl || '');
      const hasKey = Boolean(p.apiKey?.trim());
      const saveProv = () => {
        if (!p.name?.trim()) { setProvErr('请填写服务商名称'); return; }
        if (!/^https?:\/\/\S+/.test(p.baseUrl?.trim() || '')) { setProvErr('请填写有效的接口地址（需以 https:// 开头）'); return; }
        if (isHttp) { setProvErr('正式版禁用明文 HTTP，请改用 HTTPS 地址'); return; }
        if (!p.model?.trim()) { setProvErr('请填写或拉取一个可用模型名称'); return; }
        if (p.setAsActive && !hasKey) { setProvErr('设为默认服务商前请先填写 API Key'); return; }
        const exists = providers.some((x) => x.id === p.id);
        setProviders(exists ? providers.map((x) => (x.id === p.id ? { ...p, enabled: true } : x)) : [...providers, { ...p, enabled: true }]);
        if (p.setAsActive) setActiveProvId(p.id);
        else if (activeProvId === p.id) setActiveProvId('');
        navigate('providers');
      };
      const protoModels = p.models?.length ? p.models : PROTOCOL_FALLBACK_MODELS[p.protocol] || [];
      const availModels = protoModels.filter((m) => !modelFilter.trim() || m.toLowerCase().includes(modelFilter.toLowerCase()));

      return (
        <>
          {top(`配置 ${p.name || '服务商'}`, () => navigate('providers'))}
          {provHint && <div className="panel" style={{ padding: '10px 12px', fontSize: 12, color: 'var(--accent)' }}>{provHint}</div>}
          {provErr && <div className="panel" style={{ padding: '10px 12px', fontSize: 12, color: 'var(--expense)' }}>⚠ {provErr}</div>}

          <div className="panel">
            {formInput('服务商名称', p.name, (name) => patch({ name }))}
            {optionRow('接口协议', p.protocol, PROTOCOLS, (protocol) => patch({ protocol, models: PROTOCOL_FALLBACK_MODELS[protocol] || [] }))}
            {formInput('接口地址 (Base URL)', p.baseUrl, (baseUrl) => patch({ baseUrl }))}
            {isHttp && <p className="hint" style={{ color: 'var(--expense)', padding: '6px 12px' }}>⚠ 正式版禁用明文 HTTP，请改用 HTTPS 地址。</p>}

            <div className="v7-field-block">
              <label>密钥 (API Key · 仅存系统安全区)</label>
              <div className="v7-inline-input-row">
                <input type={showKey ? 'text' : 'password'} placeholder="粘贴 API Key" value={p.apiKey} onChange={(e) => patch({ apiKey: e.target.value })} />
                <button className="v7-btn-sm" onClick={() => setShowKey(!showKey)}>{showKey ? '隐藏' : '显示'}</button>
              </div>
            </div>

            <div className="v7-field-block">
              <label>模型名称</label>
              <div className="v7-inline-input-row">
                <input placeholder="如 deepseek-chat / claude-sonnet-4" value={p.model} onChange={(e) => patch({ model: e.target.value })} />
                <button
                  className="v7-btn-sm primary-sm"
                  onClick={() => {
                    if (!hasKey) { setProvErr('请先填写 API Key 再拉取可用模型'); return; }
                    setFetchedModels(true);
                  }}
                >
                  拉取模型
                </button>
              </div>
              {fetchedModels && (
                <div style={{ marginTop: 8 }}>
                  <small style={{ display: 'block', marginBottom: 6 }}>已按 {p.protocol} 拉取 {availModels.length} 个模型（点选填入）</small>
                  <input
                    placeholder="筛选模型…"
                    value={modelFilter}
                    onChange={(e) => setModelFilter(e.target.value)}
                    style={{ width: '100%', minHeight: 48, padding: '0 10px', borderRadius: 'var(--btn-r)', background: 'var(--bg)', border: '1px solid var(--edge)', marginBottom: 6 }}
                  />
                  <div className="tags" style={{ marginTop: 4 }}>
                    {availModels.map((mId) => (
                      <button key={mId} aria-pressed={p.model === mId} onClick={() => patch({ model: mId })}>{mId}</button>
                    ))}
                  </div>
                </div>
              )}
            </div>

            {optionRow('思考深度', p.effort || '自动', EFFORTS, (effort) => patch({ effort }))}

            <div className="line" style={{ minHeight: 54 }}>
              <span className="grow"><strong>支持图片 / 小票识图</strong></span>
              <Toggle theme={t} label="支持识图" checked={!!p.vision} onChange={(vision) => patch({ vision })} />
            </div>
            <div className="line" style={{ minHeight: 54 }}>
              <span className="grow"><strong>设为当前默认服务商</strong><small>关闭将回退本地离线模式</small></span>
              <Toggle theme={t} label="设为默认" checked={!!p.setAsActive} onChange={(setAsActive) => patch({ setAsActive })} />
            </div>
          </div>

          {testStatus.text && (
            <div className="panel" style={{ padding: '10px 12px', fontSize: 12, color: testStatus.ok ? 'var(--income)' : 'var(--expense)' }}>
              {testStatus.text}
            </div>
          )}

          <div className="v7-sticky-foot">
            <div className="v7-btn-pair" style={{ marginTop: 0 }}>
              <button className="ghost" onClick={() => {
                if (!hasKey) { setTestStatus({ ok: false, text: '✗ 连通测试失败：尚未填写 API Key' }); return; }
                setTestStatus({ ok: true, text: `✓ 连接正常 · ${p.model || protoModels[0]} 响应稳定` });
              }}>测试连通</button>
              <button className="solid" onClick={saveProv}>保存配置</button>
            </div>
          </div>
          {!p.builtIn && (
            <button className="link" style={{ color: 'var(--expense)' }} onClick={() => {
              setProviders(providers.filter((x) => x.id !== p.id));
              if (activeProvId === p.id) setActiveProvId('');
              navigate('providers');
            }}>删除自定义服务商</button>
          )}
        </>
      );
    }

    function renderProviderMore() {
      return (
        <>
          {top('选择启用的服务商', () => navigate('providers'))}
          <div className="panel">
            {providers.map((p) => (
              <div className="line" key={p.id}>
                <ProviderLogo id={p.logo} size={26} />
                <span className="grow"><strong>{p.name}</strong><small>{p.model} · {p.price}</small></span>
                <Toggle theme={t} label={p.name} checked={!!p.enabled} onChange={(enabled) => {
                  setProviders(providers.map((x) => (x.id === p.id ? { ...x, enabled } : x)));
                  if (!enabled && activeProvId === p.id) setActiveProvId('');
                }} />
              </div>
            ))}
          </div>
        </>
      );
    }

    function renderPrivacy() {
      const sw = (key, label, sub) => (
        <div className="line" key={key}>
          <span className="grow"><strong>{label}</strong>{sub && <small>{sub}</small>}</span>
          <Toggle theme={t} label={label} checked={!!privacy[key]} onChange={(v) => setPrivacy({ ...privacy, [key]: v })} />
        </div>
      );
      return (
        <>
          {top('隐私与安全', () => navigate(returnTo))}
          {title('访问保护')}
          <div className="panel">
            {sw('appLock', '应用锁', privacy.appLock ? '已启用 6 位 PIN 保护' : '打开应用或明文导出需验证')}
            {privacy.appLock && sw('biometric', '指纹 / 面容解锁')}
            {sw('noShot', '防截屏')}
            {sw('hideRecent', '多任务隐藏')}
          </div>
          {title('AI 外发授权')}
          <div className="panel">
            {sw('sendImages', '小票图片', '仅主动传图或开启自动识图辅助时')}
            {sw('sendCategories', '分类名录', '提高自动分类准确度')}
            {sw('sendHistory', '对话上下文', '多轮追问上下文')}
            {sw('sendSummary', '月度汇总', '仅汇总数字，不含逐笔流水')}
          </div>
          {title('本地安全')}
          <div className="panel">
            <div className="line"><span className="grow"><strong>数据库加密</strong></span><small style={{ color: 'var(--income)', fontWeight: 700 }}>已启用（本地全库加密）</small></div>
            <div className="line"><span className="grow"><strong>密钥存储</strong></span><small style={{ color: 'var(--income)', fontWeight: 700 }}>系统安全区</small></div>
            {row(pic('收据', 28), '本机保护快照', '回滚最近快照', () => navigate('data'))}
          </div>
        </>
      );
    }

    function renderLedgers() {
      const switching = route === 'switch', changing = route === 'editBook';
      const all = d.ledgers.filter((l) => !(changing || (switching && returnTo === 'ai')) || !l.isArchived);
      const hit = (l) => !term || searchText(l.name).includes(searchText(term));
      const active = all.filter((l) => !l.isArchived && hit(l)), arch = all.filter((l) => l.isArchived && hit(l));
      const ledgerStats = new Map(all.map((l) => [l.id, { n: 0, v: 0 }]));
      for (const x of rows) for (const id of x.ledgerIds) {
        const a = ledgerStats.get(id); if (a) { a.n++; if (x.rootType === 'EXPENSE') a.v += x.amountCents; }
      }
      const cover = (l) => <LedgerCover3D themeId={t.id} width={38} height={44} ledger={{ ...l, color: shades[l.id % shades.length], icon: icon('ledgers', l) }} />;
      const toggleLedger = (l) => {
        if (l.isDefault) return;
        setD({ ...d, ledgers: d.ledgers.map((a) => (a.id === l.id ? { ...a, isArchived: !a.isArchived } : a)) });
      };
      const item = (l) => {
        const st = ledgerStats.get(l.id);
        return (
          <div key={l.id} className="line book">
            <button className="cover" aria-label={'换封面 ' + l.name} onClick={() => change('ledgers', l, route)}>{cover(l)}</button>
            <button className="grow" onClick={() => {
              if (changing) { edit({ ...draft, book: l.id }); navigate('editor'); }
              else if (switching) openBook(l.id);
              else { setBook(l.id); resetBill(); navigate('bills'); }
            }}>
              <strong>{l.name} {l.isDefault && <em style={{ marginLeft: 4 }}>默认</em>}</strong>
              <small>{int(st.n)} 笔{st.n ? <> · <Amount cents={st.v} /></> : ''}</small>
            </button>
            {!switching && !changing && !l.isDefault && !l.isArchived && (
              <button className="v7-btn-sm" onClick={() => setD({ ...d, ledgers: d.ledgers.map((a) => ({ ...a, isDefault: a.id === l.id })) })}>设默认</button>
            )}
            {!switching && !changing && !l.isDefault && (
              <Toggle theme={t} label={'启用 ' + l.name} checked={!l.isArchived} onChange={() => toggleLedger(l)} />
            )}
          </div>
        );
      };
      return (
        <>
          {top(changing ? '记入账本' : switching ? '切换账本' : '账本管理', () => navigate(changing ? 'editor' : switching ? returnTo : 'mine'), <small>共 {all.length} 本</small>)}
          {!switching && !changing && !term && bookHero('默认账本', def.name, <p>{int(ledgerStats.get(def.id)?.n || 0)} 笔 · {active.length} 本在用 · {arch.length} 本历史</p>)}
          {find('搜索账本', term, lookup)}
          {switching && !term && <div className="panel">{row(pic('档案', 30), '全部账本', int(rows.length) + ' 笔', () => openBook(null))}</div>}
          {active.length > 0 && <>{title('正在使用')}<div className="panel">{active.sort((a, b) => Number(!!b.isDefault) - Number(!!a.isDefault)).map(item)}</div></>}
          {arch.length > 0 && <>{title('历史账本')}<div className="panel">{arch.map(item)}</div></>}
          {!active.length && !arch.length && blank(pic('书本', 48), '未找到匹配账本', '换个关键词试试。')}
        </>
      );
    }

    function renderSessions() {
      const found = threads.filter((x) => x.messages.length && (!term || searchText(x.title + ' ' + x.messages.map((m) => m.raw).join(' ')).includes(searchText(term))));
      const pinned = found.filter((x) => x.pin), recentList = found.filter((x) => !x.pin);
      const card = (x) => (
        <div key={x.id} className={'line ' + (x.id === activeChat.id ? 'v7-session-active' : '')}>
          <button className="grow" onClick={() => { switchChat(x.id); navigate('ai'); }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <strong>{x.title || '未命名会话'}</strong>
              {x.id === activeChat.id && <span className="v7-badge">当前</span>}
            </div>
            <small>{x.messages.at(-1)?.raw || '暂无消息'}</small>
          </button>
          <small>{x.updated}</small>
          <button className="round" style={{ minWidth: 48, minHeight: 48 }} aria-label="更多操作" onClick={() => setSessionActionSheet(x)}>⋯</button>
        </div>
      );
      return (
        <>
          {top('会话管理', () => navigate(returnTo === 'ai' ? 'ai' : 'mine'), <small>共 {found.length} 个</small>)}
          {find('标题、消息、金额、分类…', term, lookup)}
          {pinned.length > 0 && <>{title('📌 置顶')}<div className="panel">{pinned.map(card)}</div></>}
          {recentList.length > 0 && <>{title('最近')}<div className="panel">{recentList.map(card)}</div></>}
          {!found.length && blank(pic('纸飞机', 48), '暂无匹配会话', '在智记发第一条消息后自动进入历史。')}
        </>
      );
    }

    function renderAutomation() {
      return (
        <>
          {top('自动记账', () => navigate('mine'))}
          {autoWarn && (
            <div className="panel" style={{ padding: '10px 12px', fontSize: 12, color: 'var(--expense)' }}>
              <div>⚠ {autoWarn}</div>
              <div className="v7-btn-pair" style={{ marginTop: 8 }}>
                <button className="ghost" onClick={() => navigate('providers')}>去配识图服务商</button>
                <button className="ghost" onClick={() => { origin('automation'); navigate('privacy'); }}>去开双授权</button>
              </div>
            </div>
          )}
          <div className="panel">
            <div className="line">
              <span className="grow"><strong>无障碍自动入账</strong><small>识别支付成功页直接入账，不存原文</small></span>
              <Toggle theme={t} label="无障碍" checked={autoCfg.a11y} onChange={(a11y) => setAutoCfg({ ...autoCfg, a11y })} />
            </div>
            <div className="line">
              <span className="grow"><strong>通知捕获（待核对）</strong><small>进入账单页「待核对」人工确认</small></span>
              <Toggle theme={t} label="通知捕获" checked={autoCfg.notify} onChange={(notify) => setAutoCfg({ ...autoCfg, notify })} />
            </div>
            <div className="line">
              <span className="grow"><strong>AI 辅助判断（默认关闭）</strong><small>需同时配置识图服务商 + 开启「小票图片」与「分类名录」双授权</small></span>
              <Toggle theme={t} label="AI辅助" checked={autoCfg.aiAssist && canEnableAiAssist} onChange={(want) => {
                if (want && !canEnableAiAssist) {
                  setAutoWarn('开启失败：请先配置支持识图的在线服务商，并在「隐私与安全」同时开启「小票图片」和「分类名录」授权。');
                  return;
                }
                setAutoWarn('');
                setAutoCfg({ ...autoCfg, aiAssist: want });
              }} />
            </div>
          </div>
          {title('应用白名单')}
          <div className="panel">
            {['微信', '支付宝', '云闪付', '京东', '美团'].map((app) => (
              <div className="line" key={app}>
                <span className="grow"><strong>{app}</strong></span>
                <Toggle theme={t} label={app} checked={!!autoCfg[app]} onChange={(v) => setAutoCfg({ ...autoCfg, [app]: v })} />
              </div>
            ))}
          </div>
          <button className="primary wide" onClick={() => setReceiptPreview(true)}>预览自动入账悬浮小票</button>
          {title('最近识别诊断（仅元数据）')}
          <div className="panel">
            <div className="line"><span className="grow"><strong>微信 · 支付成功页</strong><small>12:18 · 命中本地规则入账</small></span><span className="v7-badge ok">成功</span></div>
            <div className="line"><span className="grow"><strong>支付宝 · 账单详情页</strong><small>10:05 · 已拦截旧账单详情</small></span><span className="v7-badge">跳过</span></div>
          </div>
        </>
      );
    }

    function renderVoicePage() {
      return (
        <>
          {top('离线语音', () => navigate('mine'))}
          <div className="panel" style={{ padding: 14 }}>
            <div className="v7-provider-top">
              {pic('耳机', 36)}
              <div className="grow">
                <strong style={{ display: 'block' }}>SenseVoice 多语种离线模型</strong>
                <small>Sherpa-ONNX · 魔搭国内源 · 228 MB · 断网可用</small>
              </div>
            </div>
            {voiceSim === 'not_installed' && (
              <button className="primary wide" style={{ marginTop: 12 }} onClick={() => setVoiceSim('downloading')}>下载离线语音插件（228 MB）</button>
            )}
            {voiceSim === 'downloading' && (
              <div style={{ marginTop: 12 }}>
                <div className="strip" style={{ padding: 0 }}><small>正在从魔搭源下载…</small><b>64% · 146/228 MB</b></div>
                <div className="v7-prog-track"><div className="v7-prog-fill" style={{ width: '64%', background: 'var(--accent)' }} /></div>
                <div className="v7-btn-pair">
                  <button className="ghost" onClick={() => setVoiceSim('not_installed')}>取消</button>
                </div>
              </div>
            )}
            {voiceSim === 'recording' && (
              <div className="v7-btn-pair" style={{ marginTop: 12 }}>
                <button className="solid" onClick={() => setVoiceOpen(true)}>立即试测语音</button>
                <button className="ghost" style={{ color: 'var(--expense)' }} onClick={() => setVoiceSim('not_installed')}>卸载模型</button>
              </div>
            )}
            {voiceSim === 'no_perm' && (
              <div style={{ marginTop: 12 }}>
                <small style={{ color: 'var(--expense)', display: 'block', marginBottom: 8 }}>模型已就绪（228 MB），但系统尚未授予「麦克风」权限。</small>
                <button className="primary wide" onClick={() => setVoiceOpen(true)}>查看权限开启引导</button>
              </div>
            )}
          </div>
          <p className="hint">按住中轴进入智记听写，松开停止，上滑取消。录音仅在本机处理，转写可修改后发送。</p>
        </>
      );
    }

    function renderDirectory() {
      const items = d[scope] || d.categories, name = sets[scope] || '分类';
      const isCat = scope === 'categories', people = scope === 'people', account = scope === 'accounts';
      const active = items.filter((x) => !x.isArchived && (!isCat || x.rootType === kind));
      const parents = active.filter((x) => !x.parentId);
      const filtered = active.filter((x) => !term || searchText(x.name + ' ' + (x.institution || '') + ' ' + (x.lastFour || '')).includes(searchText(term)));
      const listItems = isCat || people ? parents.filter((p) => !term || searchText(p.name).includes(searchText(term)) || active.some((c) => c.parentId === p.id && searchText(c.name).includes(searchText(term)))) : filtered;

      return (
        <>
          {top(field ? '选择' + name : name + '管理', () => navigate(field ? (returnTo === 'attributes' ? 'attributes' : 'editor') : (returnTo || 'mine')))}
          <div className="v7-pill-row">
            {Object.entries(sets).filter(([k]) => k !== 'ledgers').map(([k, label]) => (
              <button key={k} className={scope === k ? 'active' : ''} onClick={() => { scopeSet(k); setFocus(''); }}>{label}</button>
            ))}
          </div>
          {isCat && stack(['支出', '收入', '不计收支'], types[kind], (n) => typeSet(Object.keys(types).find((k) => types[k] === n)))}
          {find('搜索' + name, term, lookup)}
          {!listItems.length ? blank(pic('档案', 48), `未找到匹配的${name}`, '换个关键词试试。') : (
            <div className="panel">
              {listItems.slice(0, 14).map((x) => {
                const children = active.filter((c) => c.parentId === x.id && (!term || searchText(c.name).includes(searchText(term)) || searchText(x.name).includes(searchText(term))));
                const exp = focus === x.id || !!term;
                return (
                  <React.Fragment key={x.id}>
                    <button className="line" onClick={() => {
                      if (field) { edit({ ...draft, [field]: x.id }); navigate(returnTo === 'attributes' ? 'attributes' : 'editor'); }
                      else if (children.length) setFocus(exp ? '' : x.id);
                      else change(scope, x, 'directory');
                    }}>
                      {dir(scope, x, 32)}
                      <span className="grow">
                        <strong>{x.name}</strong>
                        <small>{account ? [x.institution, x.lastFour && '尾号 ' + x.lastFour].filter(Boolean).join(' · ') : children.length ? children.slice(0, 3).map((c) => c.name).join(' · ') : '点此换图'}</small>
                      </span>
                      {children.length > 0 && <small>{children.length}</small>}
                      <U name={children.length ? (exp ? 'down' : 'chevron') : 'edit'} size={16} />
                    </button>
                    {exp && children.map((c) => (
                      <button key={c.id} className="line" style={{ paddingLeft: 34, minHeight: 48 }} onClick={() => field ? (edit({ ...draft, [field]: c.id }), navigate(returnTo === 'attributes' ? 'attributes' : 'editor')) : change(scope, c, 'directory')}>
                        {dir(scope, c, 26)}<span className="grow"><strong>{c.name}</strong></span><U name="edit" size={14} />
                      </button>
                    ))}
                  </React.Fragment>
                );
              })}
            </div>
          )}
        </>
      );
    }

    function renderLibrary() {
      const shown = Object.keys(MINIATURES).filter((n) => (catalog === '全部' || catalog === MINIATURES[n].group) && (!term || searchText(n + ' ' + MINIATURES[n].keywords).includes(searchText(term))));
      const base = target && icon(target.key, target.r);
      return (
        <>
          {top(target ? '更换图标' : '立体图标库', () => { navigate(target?.back || 'mine'); pick(null); }, <small>{shown.length} 款</small>)}
          {target && (
            <div className="panel line">
              {pic(chosen || base, 38)}<b className="grow">{target.r.name}</b>
              <button className="v7-btn-sm" onClick={() => choose(glyph(target.r))}>还原</button>
              <button className="v7-btn-sm primary-sm" onClick={() => { paint({ ...custom, [target.key + target.r.id]: chosen || base }); navigate(target.back); pick(null); }}>应用</button>
            </div>
          )}
          {find('搜索图标，如咖啡、招行、飞机…', term, lookup)}
          <div className="tags groups">
            {['全部', ...Object.keys(ICON_GROUPS)].map((g) => <button key={g} aria-pressed={catalog === g} onClick={() => group(g)}>{g}</button>)}
          </div>
          {!shown.length ? blank(pic('收纳盒', 48), '没有匹配的图标', '换个关键词或分组试试。') : (
            <div className="grid6">
              {shown.map((name) => (
                <button key={name} data-glyph={name} aria-pressed={name === (chosen || base)} onClick={() => choose(name)}>
                  {pic(name, 36)}<span>{name}</span>
                </button>
              ))}
            </div>
          )}
        </>
      );
    }

    function renderSubPage() {
      if (route === 'onboarding') return renderOnboarding();
      if (route === 'chooseEdit') return <>
        {top('选择要编辑的账单', () => navigate('ai'))}
        <div className="panel">{editChoices.map((x, i) => row(
          dir('categories', x.cat || {}, 34), '第' + (i + 1) + '笔 · ' + x.title,
          <Amount cents={x.amountCents} rootType={x.rootType} signed />, () => enter(x, 'ai'), x.date
        ))}</div>
      </>;
      if (route === 'ai') return renderAi();
      if (route === 'bills') return renderBills();
      if (route === 'stats' || route === 'breakdown') return renderStats();
      if (route === 'assets' || route === 'assetEdit' || route === 'assetDetail') return renderAssets();
      if (route === 'editor' || route === 'attributes') return renderEditor();
      if (route === 'mine') return renderMine();
      if (route === 'providers') return renderProviders();
      if (route === 'providerEdit') return renderProviderEdit();
      if (route === 'providerMore') return renderProviderMore();
      if (route === 'privacy') return renderPrivacy();
      if (route === 'ledgers' || route === 'switch' || route === 'editBook') return renderLedgers();
      if (route === 'sessions') return renderSessions();
      if (route === 'automation') return renderAutomation();
      if (route === 'voice') return renderVoicePage();
      if (route === 'directory') return renderDirectory();
      if (route === 'library') return renderLibrary();

      if (route === 'themes') {
        return (
          <>
            {top('外观主题与快捷', () => navigate('mine'))}
            <div className="v7-onboard-theme-grid">
              {Object.values(THEMES).map((x) => (
                <button key={x.id} className="v7-theme-pick" aria-pressed={x.id === t.id} style={{ background: x.canvas, color: x.text }} onClick={() => themeSet(x.id)}>
                  <Icon3D name="调色盘" themeId={x.id} size={32} />
                  <strong style={{ fontSize: 14, color: x.text }}>{x.name}</strong>
                  <small style={{ color: x.textSub, fontSize: 11 }}>{x.id === t.id ? '使用中' : '点按切换'}</small>
                </button>
              ))}
            </div>
            {title('快捷记账入口')}
            <div className="panel">
              {row(pic('手机', 30), '添加桌面小组件', '一键直达记一笔', () => {})}
              {row(pic('星星', 30), '全局悬浮球', '已关闭', () => {})}
            </div>
          </>
        );
      }
      if (route === 'habits') {
        return (
          <>
            {top('我的记账习惯', () => navigate('mine'))}
            <div className="panel">
              <div className="line"><span className="grow"><strong>启用本地习惯推荐</strong><small>仅在本机补空字段，绝不进入 AI 提示词</small></span><Toggle theme={t} label="习惯学习" checked={habits.enabled} onChange={(enabled) => setHabits({ ...habits, enabled })} /></div>
              <div className="line"><span className="grow"><strong>学习分类偏好</strong></span><Toggle theme={t} label="分类偏好" checked={habits.learnCat} onChange={(learnCat) => setHabits({ ...habits, learnCat })} /></div>
              <div className="line"><span className="grow"><strong>学习支付账户（默认关）</strong></span><Toggle theme={t} label="账户偏好" checked={habits.learnAcct} onChange={(learnAcct) => setHabits({ ...habits, learnAcct })} /></div>
            </div>
            {title('商户别名词典与显式规则')}
            {coffeeRule && <div className="line"><strong>咖啡 → {coffeeRule}</strong></div>}
            <div className="panel">
              <div className="line"><span className="grow"><strong>瑞幸 → 餐饮食品 · 饮品</strong><small>显式规则 · 命中 24 次</small></span><span className="v7-badge ok">生效</span></div>
              <div className="line"><span className="grow"><strong>山姆会员店 → 日用购物 · 生鲜</strong><small>近期习惯 · 5 天一致</small></span><span className="v7-badge">推荐</span></div>
            </div>
          </>
        );
      }
      if (route === 'data') {
        return (
          <>
            {top('数据管理', () => navigate('mine'))}
            <div className="panel">
              {row(pic('档案', 30), '导入账单', 'CSV / JSON', onLoad)}
              {row(pic('云盘', 30), '加密换机备份', '加密备份文件', () => navigate('backup'))}
              {row(pic('收纳盒', 30), '回收站', `${trash.length} 笔 · 保留 30 天`, () => { origin('data'); navigate('trash'); })}
              {row(pic('计算器', 30), '账本自检', '核对结构一致性', () => navigate('selfcheck'))}
            </div>
            <p className="hint">所有导出与备份永久免费完整，换机默认使用密码加密信封，明文导出需二次风险确认。</p>
          </>
        );
      }
      if (route === 'backup') {
        return (
          <>
            {top('数据备份与导出', () => navigate('data'))}
            <div className="panel" style={{ padding: 14 }}>
              <strong style={{ display: 'block', marginBottom: 4 }}>加密换机备份（推荐）</strong>
              <small style={{ display: 'block', marginBottom: 10 }}>使用口令高强度加密封装，换机恢复时需输入同一口令。</small>
              <input type="password" placeholder="设置备份加密口令（至少 6 位）" value={backupPwd} onChange={(e) => setBackupPwd(e.target.value)} style={{ width: '100%', minHeight: 48, padding: '0 10px', borderRadius: 'var(--btn-r)', background: 'var(--bg)', border: '1px solid var(--edge)', marginBottom: 10 }} />
              <button className="primary wide" disabled={backupPwd.length < 6} onClick={() => navigate('data')}>生成加密备份文件</button>
            </div>
            <div className="panel">
              {row(pic('收据', 30), '导出明文 JSON / CSV', '需风险确认', () => { setExportPin(''); setExportPinErr(''); setPlaintextRiskModal(true); })}
            </div>
          </>
        );
      }
      if (route === 'trash') {
        return (
          <>
            {top('回收站', () => navigate(returnTo === 'mine' ? 'mine' : 'data'), <small>{trash.length} 笔</small>)}
            {!trash.length ? blank(pic('收纳盒', 48), '回收站是空的', '删错的账单会保留 30 天，随时可撤销恢复。') : (
              <div className="panel">
                {trash.map((x) => (
                  <div className="line" key={x.id}>
                    <span className="grow"><strong>{x.merchant || x.note || '未命名'}</strong><small><Amount cents={x.amountCents} /></small></span>
                    <button className="v7-btn-sm primary-sm" onClick={() => { setD({ ...d, transactions: [x, ...d.transactions] }); discard(trash.filter((y) => y.id !== x.id)); }}>撤销</button>
                  </div>
                ))}
              </div>
            )}
          </>
        );
      }
      if (route === 'selfcheck') {
        return (
          <>
            {top('账本自检', () => navigate('data'))}
            <div className="panel" style={{ padding: 14 }}>
              <strong style={{ color: 'var(--income)' }}>✓ 账本结构健康</strong>
              <p className="hint" style={{ padding: '6px 0 0' }}>已核对 {rows.length} 笔流水、{d.ledgers.length} 本账本与账本关联，0 条异常冲减或孤立记录。</p>
            </div>
          </>
        );
      }
      if (route === 'review') {
        return (
          <>
            {top('待核对', () => navigate('bills'), <small>{reviewItems.length} 条</small>)}
            {!reviewItems.length ? blank(pic('收据', 48), '全部已核对', '通知捕获的消费草稿会先停在这里等你确认。') : (
              <div className="panel">
                {reviewItems.map((r) => (
                  <div className="line" key={r.id} style={{ flexWrap: 'wrap' }}>
                    <span className="grow"><strong>{r.title}</strong><small>{r.time} · {r.cat} · {r.account}</small></span>
                    <b><Amount cents={r.amountCents} rootType="EXPENSE" signed /></b>
                    <div className="v7-btn-pair" style={{ width: '100%', marginTop: 6 }}>
                      <button className="ghost" onClick={() => setReviewItems(reviewItems.filter((x) => x.id !== r.id))}>忽略</button>
                      <button className="ghost" onClick={() => enter(null, 'review', { merchant: r.title, amountYuan: String(r.amountCents / 100), reviewId: r.id })}>改分类</button>
                      <button className="solid" onClick={() => {
                        setD({ ...d, transactions: [{ id: nextId([...d.transactions, ...trash]), merchant: r.title, amountCents: r.amountCents, rootType: 'EXPENSE', categoryId: d.categories[1]?.id, occurredAtMillis: Date.now(), paymentAccountId: d.accounts[0]?.id, ledgerIds: [def.id], mood: 'NEUTRAL' }, ...d.transactions] });
                        setReviewItems(reviewItems.filter((x) => x.id !== r.id));
                      }}>确认入账</button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </>
        );
      }
      if (route === 'recurring') {
        return (
          <>
            {top('周期账单', () => navigate('bills'))}
            {!recurringItems.length && <p>还没有周期账单</p>}
            <div className="panel">
              {recurringItems.map((r) => (
                <div className="line" key={r.id} style={{ flexWrap: 'wrap' }}>
                  {pic('日历', 30)}
                  <span className="grow"><strong>{r.name}</strong><small>{r.cycle}{!r.variable ? <> · <Amount cents={r.amountCents} /></> : ''}</small></span>
                  {r.status === '已入账' ? <span className="v7-badge ok">已入账</span> : !r.variable ? (
                    <button className="v7-btn-sm primary-sm" onClick={() => {
                      setD({ ...d, transactions: [{ id: nextId([...d.transactions, ...trash]), merchant: r.name, note: r.cycle, amountCents: r.amountCents, rootType: 'EXPENSE', categoryId: d.categories[1]?.id, occurredAtMillis: Date.now(), paymentAccountId: d.accounts[0]?.id, ledgerIds: [def.id], mood: 'NEUTRAL' }, ...d.transactions] });
                      setRecurringItems(recurringItems.map((x) => (x.id === r.id ? { ...x, status: '已入账' } : x)));
                    }}>确认入账</button>
                  ) : (
                    <div className="v7-inline-input-row" style={{ width: '100%', marginTop: 6 }}>
                      <input placeholder="填写本期实付金额（元）" value={r.inputVal || ''} onChange={(e) => setRecurringItems(recurringItems.map((x) => (x.id === r.id ? { ...x, inputVal: e.target.value } : x)))} />
                      <button className="v7-btn-sm primary-sm" disabled={!numeric(r.inputVal || '')} onClick={() => {
                        const actual = cents(r.inputVal);
                        setD({ ...d, transactions: [{ id: nextId([...d.transactions, ...trash]), merchant: r.name, note: r.cycle, amountCents: actual, rootType: 'EXPENSE', categoryId: d.categories[1]?.id, occurredAtMillis: Date.now(), paymentAccountId: d.accounts[0]?.id, ledgerIds: [def.id], mood: 'NEUTRAL' }, ...d.transactions] });
                        setRecurringItems(recurringItems.map((x) => (x.id === r.id ? { ...x, amountCents: actual, status: '已入账' } : x)));
                      }}>入账</button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          </>
        );
      }
      if (route === 'events') {
        return (
          <>
            {top('AA 活动分账', () => navigate('bills'))}
            <div className="panel">
              <div className="line">
                {pic('聚餐', 34)}
                <span className="grow">
                  <strong>周五海底捞聚餐 · 3 人</strong>
                  <small>垫付 <Amount cents={30000} /> · 本人份额 <Amount cents={10000} /> · 待收 <Amount cents={20000} /></small>
                </span>
                <span className="v7-badge warn">待结</span>
              </div>
            </div>
            <p className="hint">活动内本人份额只计一次支出，垫付/结算回款记入不计收支用于渠道对账，不重复计支出。</p>
          </>
        );
      }
      if (route === 'templates') {
        return (
          <>
            {top('常用模板', () => navigate('bills'))}
            <button className="primary wide" onClick={() => enter(null, 'templates', { newTemplate: true })}>新增模板</button>
            {deleteTemplate && <div className="panel" style={{ padding: 12 }}>
              <p>删除「{deleteTemplate.name}」后无法恢复，已记的账单会保留。</p>
              <div className="v7-btn-pair">
                <button className="ghost" onClick={() => setDeleteTemplate(null)}>取消</button>
                <button className="solid" onClick={() => {
                  setTemplates(templates.filter((t) => t.id !== deleteTemplate.id)); setDeleteTemplate(null);
                }}>确认删除</button>
              </div>
            </div>}
            <div className="panel">
              {templates.map((tp) => {
                const tplCat = d.categories.find((c) => c.id === tp.categoryId) ||
                  d.categories.find((c) => c.iconKey === tp.catIcon && c.parentId) ||
                  { id: null, rootType: 'EXPENSE', name: '待分类', iconKey: 'pending_help' };
                return (
                  <div className="line v7-template" key={tp.id}>
                    <button className="v7-btn-sm danger-sm" aria-label={'删除模板 ' + tp.name} onClick={() => setDeleteTemplate(tp)}>删除</button>
                    <span className="grow"><strong>{tp.name}</strong><small><Amount cents={tp.amountCents} /> · {tp.cat} · 已用 {tp.count} 次</small></span>
                    <div className="v7-btn-pair">
                      <button className="ghost" onClick={() => enter(null, 'templates', { merchant: tp.name, note: tp.name, ...tp.preset, cat: tplCat, acct: tp.acctId, amountYuan: String(tp.amountCents / 100) })}>套用</button>
                      <button className="solid" onClick={() => {
                        setD({ ...d, transactions: [{ id: nextId([...d.transactions, ...trash]), merchant: tp.preset?.merchant ?? tp.name, note: tp.preset?.note ?? tp.name, personId: tp.preset?.person, platformId: tp.preset?.platform, amountCents: tp.amountCents, rootType: tplCat.rootType, categoryId: tplCat?.id, occurredAtMillis: Date.now(), paymentAccountId: tp.acctId, ledgerIds: [tp.preset?.book || def.id], mood: 'NEUTRAL' }, ...d.transactions] });
                        setTemplates(templates.map((x) => (x.id === tp.id ? { ...x, count: x.count + 1 } : x)));
                      }}>秒记</button>
                    </div>
                  </div>
                );
              })}
            </div>
          </>
        );
      }
      if (route === 'calendar') {
        const offset = (new Date(ym + '-01').getUTCDay() + 6) % 7;
        const daysInM = new Date(+ym.slice(0, 4), +ym.slice(5), 0).getDate();
        return (
          <>
            {top('记账日历', () => navigate('bills'), circle('补记一笔', 'plus', () => enter(null, 'calendar'), true))}
            <div className="strip">{bookName}{pager}</div>
            <div className="panel calendar">
              {[...'一二三四五六日'].map((n) => <small key={n}>{n}</small>)}
              {Array.from({ length: daysInM }, (_, i) => {
                const dt = ym + '-' + pad(i + 1);
                return (
                  <button key={i} style={{ gridColumnStart: i ? undefined : offset + 1 }} aria-pressed={dt === day} onClick={() => setDay(dt)}>
                    {i + 1}{visible.some((x) => x.date === dt) && <i />}
                  </button>
                );
              })}
            </div>
            {title(day || ym + '-01')}
            {transactionList(visible.filter((x) => x.date === (day || ym + '-01')), 'calendar')}
          </>
        );
      }
      if (route === 'budget') {
        return (
          <>
            {top('月度预算', () => navigate('bills'))}
            {title(dateLabel(ym), <small>按全部账本统计</small>)}
            <div className="panel">{formInput('预算金额（元）', term || String((budget[ym] || 300000) / 100), lookup)}</div>
            <button className="primary wide" onClick={() => { if (numeric(term || '3000')) setBudget({ ...budget, [ym]: cents(term || '3000') }); navigate('bills'); }}>保存预算</button>
          </>
        );
      }
      if (route === 'detail' && detail) {
        const md = MOODS.find((m) => m.id === (detail.mood || 'NEUTRAL')) || MOODS[2];
        return (
          <>
            {top('账单详情', () => navigate(source), circle('编辑', 'edit', () => enter(detail, source)))}
            <div className="panel detail">
              {dir('categories', detail.cat || {}, 52)}
              <h3>{detail.title}</h3>
              <h2><Amount cents={detail.amountCents} rootType={detail.rootType} signed /></h2>
              {[['日期', detail.date + ' ' + clock(detail.occurredAtMillis)], ['分类', detail.cat?.name || '待分类'], ['账本', detail.ledgerIds.map((id) => ledgers[id]?.name).join('、')], ['账户', detail.acct?.name], ['心情', `${md.emoji} ${md.label}`], ['备注', detail.note]]
                .filter(([, v]) => v).map(([k, v]) => <div key={k} className="strip"><small>{k}</small><span>{v}</span></div>)}
            </div>
            <div className="v7-btn-pair">
              <button className="ghost" onClick={() => enter(detail, source)}>退款 / 冲减</button>
              <button className="ghost" style={{ color: 'var(--expense)' }} onClick={() => { removeRows([detail.id]); navigate(source); }}>移入回收站</button>
            </div>
          </>
        );
      }
      return (
        <>
          {top('使用指南与关于', () => navigate('mine'))}
          <div className="panel" style={{ padding: 14, textAlign: 'center' }}>
            <img src={MASCOT_DATA_URL} alt="" style={{ width: 58, height: 58, borderRadius: '50%' }} />
            <h3 style={{ marginTop: 8 }}>清欢账本</h3>
            <small style={{ display: 'block', marginTop: 2 }}>v2.1.0 · 离线优先加密个人记账</small>
            <button className="primary" style={{ marginTop: 12 }} onClick={() => { setObPhase(0); setObStep(0); navigate('onboarding'); }}>重播新手引导</button>
          </div>
          <div className="panel">
            <div className="line"><span className="grow"><strong>数据与隐私承诺</strong><small>无账号、零广告、本地整库加密、导出永久免费完整</small></span></div>
            <div className="line"><span className="grow"><strong>快捷上手</strong><small>点底栏中轴智记，长按直启本机离线语音；账单支持空格多字段查账</small></span></div>
          </div>
        </>
      );
    }

    const inOnboarding = route === 'onboarding';
    const inSpotlight = inOnboarding && obPhase === 1;
    const nav = MAIN_TABS.includes(route) || inSpotlight;
    const activeTabForBar = inOnboarding ? (obStep === 0 ? 'ai' : obStep === 1 ? 'bills' : 'assets') : route;

    // Live DOM measurement of spotlight target anchor (mirrors Compose onGloballyPositioned + boundsInRoot; zero hardcoded fallback!)
    React.useLayoutEffect(() => {
      if (!inSpotlight || !deviceRef.current) { setSpotlightRect(null); return; }
      const dev = deviceRef.current.getBoundingClientRect();
      const sel = obStep === 0
        ? (mode === 'landscape' ? '[data-ob-anchor="rail-center"]' : '.nav-center, [aria-label="智记"]')
        : obStep === 1
          ? '[data-ob-anchor="bills-header"]'
          : '[data-ob-anchor="assets-seg"]';
      const el = deviceRef.current.querySelector(sel);
      if (el) {
        const r = el.getBoundingClientRect();
        setSpotlightRect({
          top: Math.max(4, Math.round(r.top - dev.top - 4)),
          left: Math.max(4, Math.round(r.left - dev.left - 4)),
          width: Math.round(r.width + 8),
          height: Math.round(r.height + 8),
        });
      } else {
        setSpotlightRect(null);
      }
    }, [inSpotlight, obStep, mode, t.id]);

    const OB_CALLOUTS = [
      {
        title: '1/3 · 点中轴智记，长按直启语音',
        desc: '轻点进入清欢智记。按住说话，松开停止，上滑取消。检查文字后再发送。',
      },
      {
        title: '2/3 · 同行切月 + 空格组合查账',
        desc: '账单顶栏同行切换账本与月份，点搜索支持「商户 金额 卡号尾号 日期」空格组合检索。',
      },
      {
        title: '3/3 · 资产独立盘点 & 旧账导入',
        desc: '资金/物品/订阅三页支持顺滑横滑；已有旧账本可随时在「数据管理」一键导入加密备份。',
      },
    ];

    // Semantic CSS variables share the Android role table.
    const themeVars = {
      '--txt': t.text,
      '--muted': t.textSub,
      '--bg': t.canvas,
      '--paper': t.surfaceSolid,
      '--card': t.surface,
      '--edge': t.border,
      '--accent': t.primary,
      '--pale': t.primarySoft,
      '--on': t.onPrimary,
      '--expense': t.expense,
      '--income': t.income,
    };

    const selectedLandscapeTx = rows.find((x) => x.id === selectedLandscapeId) || rows[0];
    const activeScopesList = [
      privacy.sendImages && '小票图片',
      privacy.sendCategories && '分类名录',
      privacy.sendHistory && '对话上下文',
      privacy.sendSummary && '月度汇总',
    ].filter(Boolean);

    // Shared overlay modals rendered in BOTH portrait & landscape!
    const overlays = (
      <>
        {inSpotlight && (
          <div className="v7-spotlight-layer" style={!spotlightRect ? { background: 'var(--scrim)', justifyContent: 'center', padding: 16 } : undefined}>
            {spotlightRect && <div className="v7-spotlight-ring" style={spotlightRect} />}
            <div className="v7-callout-card">
              <h4>{OB_CALLOUTS[obStep].title}</h4>
              <p>{OB_CALLOUTS[obStep].desc}</p>
              <div className="v7-callout-foot">
                <button className="v7-btn-sm" onClick={() => obStep > 0 ? setObStep(obStep - 1) : setObPhase(0)}>上一步</button>
                <button className="link" style={{ margin: 0, minHeight: 48, padding: '0 12px', display: 'inline-flex', alignItems: 'center' }} onClick={() => navigate('ai')}>跳过</button>
                <button className="v7-btn-sm primary-sm" onClick={() => obStep < 2 ? setObStep(obStep + 1) : navigate('ai')}>
                  {obStep < 2 ? '下一步' : '开始记账'}
                </button>
              </div>
            </div>
          </div>
        )}

        {receiptPreview && (
          <div className="v7-receipt-toast">
            <div className="strip" style={{ padding: 0, minHeight: 24 }}>
              <span className="v7-badge ok">自动入账 · 微信支付</span>
              <button aria-label="关闭小票" style={{ minWidth: 48, minHeight: 48 }} onClick={() => setReceiptPreview(false)}>✕</button>
            </div>
            <div className="strip" style={{ paddingTop: 4 }}>
              <strong>瑞幸咖啡 · 饮品</strong>
              <b><Amount cents={1890} rootType="EXPENSE" signed /></b>
            </div>
            <div className="v7-btn-pair" style={{ marginTop: 6 }}>
              <button className="ghost" onClick={() => { setReceiptPreview(false); enter(rows[0], 'bills'); }}>改分类</button>
              <button className="ghost" style={{ color: 'var(--expense)' }} onClick={() => setReceiptPreview(false)}>撤销</button>
            </div>
          </div>
        )}

        {voiceOpen && (
          <div className="v7-sheet-mask" onClick={() => setVoiceOpen(false)}>
            <div className="v7-sheet" onClick={(e) => e.stopPropagation()}>
              <div className="v7-sheet-handle" />
              <div className="strip" style={{ padding: 0, minHeight: 24 }}>
                <span className="v7-badge ok">● SenseVoice · 本机离线</span>
              </div>
              {voiceSim === 'not_installed' ? (
                <div style={{ marginTop: 12 }}>
                  <strong>尚未下载离线语音插件</strong>
                  <p className="hint" style={{ padding: '6px 0' }}>需从国内魔搭源按需下载 SenseVoice 量化模型（228 MB），下载后断网可用。</p>
                  <div className="v7-btn-pair">
                    <button className="ghost" onClick={() => setVoiceOpen(false)}>取消</button>
                    <button className="solid" onClick={() => setVoiceSim('downloading')}>立即下载</button>
                  </div>
                </div>
              ) : voiceSim === 'downloading' ? (
                <div style={{ marginTop: 12 }}>
                  <strong>正在下载 SenseVoice 离线模型（64%）</strong>
                  <div className="v7-prog-track"><div className="v7-prog-fill" style={{ width: '64%', background: 'var(--accent)' }} /></div>
                  <div className="v7-btn-pair">
                    <button className="ghost" onClick={() => { setVoiceSim('not_installed'); setVoiceOpen(false); }}>取消</button>
                  </div>
                </div>
              ) : voiceSim === 'no_perm' ? (
                <div style={{ marginTop: 12 }}>
                  <strong>需要麦克风权限才能语音记账</strong>
                  <p className="hint" style={{ padding: '6px 0' }}>
                    {voicePermChecking
                      ? '已从系统设置返回，请确认麦克风授权结果（返回应用后自动复检）：'
                      : '模型已安装（228 MB）。录音仅在本机内存识别，不落盘不上传；请前往系统应用设置开启「麦克风」后返回自动复检。'}
                  </p>
                  {voicePermChecking ? (
                    <div className="v7-btn-pair">
                      <button className="ghost" onClick={() => setVoicePermChecking(false)}>仍未授权（留在无权态）</button>
                      <button className="solid" onClick={() => { setVoicePermChecking(false); setVoiceSim('recording'); }}>已授权，开始录音</button>
                    </div>
                  ) : (
                    <div className="v7-btn-pair">
                      <button className="ghost" onClick={() => setVoiceOpen(false)}>取消</button>
                      <button className="solid" onClick={() => setVoicePermChecking(true)}>去系统设置开启权限</button>
                    </div>
                  )}
                </div>
              ) : (
                <>
                  <div className="v7-wave">{[14, 28, 38, 24, 42, 30, 36, 20, 14].map((h, i) => <i key={i} style={{ height: h }} />)}</div>
                  <input value={voiceText} onChange={(e) => setVoiceText(e.target.value)} style={{ width: '100%', minHeight: 48, padding: '0 12px', borderRadius: 'var(--btn-r)', background: 'var(--card)', border: '1px solid var(--sheet-border)' }} />
                  <div className="v7-btn-pair">
                    <button className="ghost" onClick={() => setVoiceOpen(false)}>取消</button>
                    <button className="solid" onClick={() => { setVoiceOpen(false); navigate('ai'); commitAiText(voiceText); }}>发送给智记</button>
                  </div>
                </>
              )}
            </div>
          </div>
        )}

        {sampleBill && route === 'ai' && (
          <div className="v7-sheet-mask">
            <div className="v7-sheet" role="dialog" aria-label="账单文件示例">
              <strong>午餐和咖啡.csv</strong>
              <p>示例账单 · 2 笔</p>
              <p>午餐 ¥28.00　咖啡 ¥19.50</p>
              <div className="v7-btn-pair">
                <button className="ghost" onClick={() => showSampleBill(false)}>取消</button>
                <button className="solid" onClick={() => {
                  updateChat({draft: [activeChat.draft, '午餐28 咖啡19.5'].filter(Boolean).join('\n')});
                  showSampleBill(false);
                }}>填入示例文字</button>
              </div>
            </div>
          </div>
        )}
        {visionBlockedModal && (
          <div className="v7-sheet-mask">
            <div className="v7-sheet">
              <div className="v7-sheet-handle" />
              <strong>尚未就绪小票识图</strong>
              <p className="hint" style={{ padding: '6px 0' }}>
                小票识图需配置支持识图的在线服务商，并在「隐私与安全」开启「小票图片」外发授权。
              </p>
              <div className="v7-btn-pair">
                <button className="ghost" onClick={() => { setVisionBlockedModal(false); origin('ai'); navigate('privacy'); }}>去隐私授权</button>
                <button className="solid" onClick={() => { setVisionBlockedModal(false); navigate('providers'); }}>去配置服务商</button>
              </div>
              <button className="link" onClick={() => setVisionBlockedModal(false)}>取消</button>
            </div>
          </div>
        )}

        {usageOpen && (
          <div className="v7-sheet-mask">
            <div className="v7-sheet" role="dialog" aria-label="本次与会话 Token 用量">
              <strong>本次与会话 Token 用量</strong>
              <p>输入 409 · 缓存命中 256（62%）</p>
              <p>输出 400 · 其中思考 296</p>
              <p>本次合计 809 tok · 耗时 3.5 秒</p>
              <p>本会话累计 {activeChat.messages.filter(x => x.tokens?.includes('在线')).length * 809} tok</p>
              <p className="hint">原型示例数据，仅供参考，不代表实际账单扣费。</p>
              <button className="solid" onClick={() => setUsageOpen(false)}>知道了</button>
            </div>
          </div>
        )}
        {outboundSheet && (
          <div className="v7-sheet-mask">
            <div className="v7-sheet">
              <div className="v7-sheet-handle" />
              <strong>外发内容确认</strong>
              <p className="hint" style={{ padding: '6px 0' }}>
                目标服务商：{outboundSheet.provider.name}（{outboundSheet.provider.model}）<br />
                已授权附加字段：{activeScopesList.length ? activeScopesList.join('、') : '无（仅本次输入）'}<br />
                不含个人记忆、完整账单与 API Key。
              </p>
              <div style={{ padding: 10, borderRadius: 'var(--btn-r)', background: 'var(--card)', border: '1px solid var(--sheet-border)', fontSize: 12 }}>
                {outboundSheet.raw}{outboundSheet.previewCents ? <> <Amount cents={outboundSheet.previewCents} /></> : null}
              </div>
              <div className="v7-btn-pair">
                <button className="ghost" onClick={() => { const r = outboundSheet.raw; setOutboundSheet(null); runLocalOfflineParser(r); }}>仅本地处理</button>
                <button className="solid" onClick={() => { const pld = outboundSheet; setOutboundSheet(null); runOnlineLlmRequest(pld); }}>确认发送</button>
              </div>
              <button className="link" onClick={() => setOutboundSheet(null)}>取消</button>
            </div>
          </div>
        )}

        {sessionActionSheet && (
          <div className="v7-sheet-mask" onClick={() => setSessionActionSheet(null)}>
            <div className="v7-sheet" onClick={(e) => e.stopPropagation()}>
              <div className="v7-sheet-handle" />
              <strong>{sessionActionSheet.title}</strong>
              <div className="v7-sheet-list">
                {row(pic('星星', 26), sessionActionSheet.pin ? '取消置顶' : '置顶会话', '', () => {
                  chat(threads.map((x) => (x.id === sessionActionSheet.id ? { ...x, pin: !x.pin } : x)));
                  setSessionActionSheet(null);
                })}
                {row(pic('纸飞机', 26), '重命名会话', '', () => setSessionActionSheet(null))}
                {row(pic('收纳盒', 26), '删除会话（保留已入账账单）', '', () => {
                  chat(threads.filter((x) => x.id !== sessionActionSheet.id));
                  setSessionActionSheet(null);
                })}
              </div>
            </div>
          </div>
        )}

        {moodSheet && (
          <div className="v7-sheet-mask" onClick={() => setMoodSheet(false)}>
            <div className="v7-sheet" onClick={(e) => e.stopPropagation()}>
              <div className="v7-sheet-handle" />
              <strong>记账心情（默认：平静）</strong>
              <div className="v7-pill-row" style={{ justifyContent: 'space-between', marginTop: 10 }}>
                {MOODS.map((m) => (
                  <button
                    key={m.id}
                    className={(draft?.mood || 'NEUTRAL') === m.id ? 'active' : ''}
                    onClick={() => { if (draft) edit({ ...draft, mood: m.id }); setMoodSheet(false); }}
                  >
                    {m.emoji} {m.label}
                  </button>
                ))}
              </div>
            </div>
          </div>
        )}

        {plaintextRiskModal && (
          <div className="v7-sheet-mask">
            <div className="v7-sheet">
              <div className="v7-sheet-handle" />
              <strong style={{ color: 'var(--expense)' }}>明文导出风险提示</strong>
              <p className="hint" style={{ padding: '6px 0' }}>
                明文 JSON / CSV 未经加密，任何拿到文件的人都能读取你的消费明细与余额。如仅需换机，建议使用加密备份。
              </p>
              {privacy.appLock && (
                <div style={{ marginBottom: 8 }}>
                  <input
                    type="password"
                    placeholder="请输入 6 位应用锁 PIN"
                    value={exportPin}
                    onChange={(e) => { setExportPin(e.target.value); setExportPinErr(''); }}
                    style={{ width: '100%', minHeight: 48, padding: '0 10px', borderRadius: 'var(--btn-r)', background: 'var(--card)', border: '1px solid var(--sheet-border)' }}
                  />
                  {exportPinErr && <small style={{ color: 'var(--expense)' }}>{exportPinErr}</small>}
                </div>
              )}
              <div className="v7-btn-pair">
                <button className="ghost" onClick={() => setPlaintextRiskModal(false)}>取消</button>
                <button className="solid" style={{ background: 'var(--expense)', color: t.dark ? '#141D21' : '#FFFFFF' }} onClick={() => {
                  if (privacy.appLock && exportPin !== '123456') { setExportPinErr('PIN 校验未通过'); return; }
                  setPlaintextRiskModal(false);
                }}>确认导出明文</button>
              </div>
            </div>
          </div>
        )}
      </>
    );

    if (mode === 'landscape') {
      return (
        <div className="frame v7-landscape-frame" data-mode="landscape" data-theme={t.id} style={themeVars}>
          <div className="device v7-landscape-device" ref={deviceRef}>
            <ThemeBackdrop theme={t} />
            <div className="v7-rail">
              <img src={MASCOT_DATA_URL} alt="清欢" style={{ width: 36, height: 36, borderRadius: '50%' }} />
              <div style={{ display: 'flex', flexDirection: 'column', gap: 4, alignItems: 'center' }}>
                <button aria-pressed={route === 'bills'} onClick={() => !inOnboarding && navigate('bills')}><U name="bills" size={18} />账单</button>
                <button aria-pressed={route === 'stats'} onClick={() => !inOnboarding && navigate('stats')}><U name="stats" size={18} />统计</button>
                <button data-ob-anchor="rail-center" aria-pressed={route === 'ai'} onClick={() => !inOnboarding && navigate('ai')} title="智记" style={{ padding: 4 }}><RailCenterMotif theme={t} /></button>
                <button aria-pressed={route === 'assets'} onClick={() => !inOnboarding && navigate('assets')}><U name="assets" size={18} />资产</button>
                <button aria-pressed={route === 'mine'} onClick={() => !inOnboarding && navigate('mine')}><U name="mine" size={18} />我的</button>
              </div>
              <small style={{ fontSize: 10 }}>双栏</small>
            </div>
            <div className="v7-two-pane" data-route={route}>
              <div className="v7-pane-left screen" ref={screenRef}>{renderSubPage()}</div>
              <div className="v7-pane-right screen">
                {selectedLandscapeTx ? (
                  <>
                    {title('账单详情')}
                    <div className="panel detail">
                      {dir('categories', selectedLandscapeTx.cat || {}, 48)}
                      <h3>{selectedLandscapeTx.title}</h3>
                      <h2><Amount cents={selectedLandscapeTx.amountCents} rootType={selectedLandscapeTx.rootType} signed /></h2>
                      <div className="strip"><small>日期</small><span>{selectedLandscapeTx.date}</span></div>
                      <div className="strip"><small>分类</small><span>{selectedLandscapeTx.cat?.name || '待分类'}</span></div>
                      <div className="strip"><small>账户</small><span>{selectedLandscapeTx.acct?.name || '默认账户'}</span></div>
                      <button className="primary wide" style={{ marginTop: 12 }} onClick={() => enter(selectedLandscapeTx, route)}>编辑此笔</button>
                    </div>
                  </>
                ) : blank(pic('书本', 46), '选择左侧账单查看详情', '')}
              </div>
            </div>
            {overlays}
          </div>
        </div>
      );
    }

    return (
      <div className="frame" data-mode={mode} data-theme={t.id} style={themeVars}>
        <div className="device" ref={deviceRef}>
          <ThemeBackdrop theme={t} />
          <StatusBar theme={t} />
          <div
            ref={screenRef}
            className={'screen no-sb ' + (route === 'editor' ? 'editing' : '')}
            data-route={route}
            onTouchStart={(e) => {
              if (inSpotlight) return;
              swipe.current = e.touches.length === 1 && !e.target.closest('input,select,.tags,.catScroll') ? e.touches[0] : null;
            }}
            onTouchEnd={(e) => {
              const start = swipe.current; swipe.current = null;
              if (!start || !nav || inSpotlight) return;
              const x = e.changedTouches[0].clientX - start.clientX, y = e.changedTouches[0].clientY - start.clientY;
              if (Math.abs(x) < 60 || Math.abs(y) > Math.abs(x) / 2) return;
              const delta = x < 0 ? 1 : -1;
              const tabs = ['资金', '物品', '订阅'];
              if (route === 'assets' && tabs[tabs.indexOf(assetTab) + delta]) { setAssetTab(tabs[tabs.indexOf(assetTab) + delta]); return; }
              const to = MAIN_TABS[MAIN_TABS.indexOf(route) + delta];
              if (to) navigate(to);
            }}
          >
            {renderSubPage()}
          </div>
          {nav && (
            <ThemeBottomBar
              currentTab={activeTabForBar}
              theme={t}
              onSelectTab={(tab) => { if (!inSpotlight) navigate(tab); }}
              onVoiceTrigger={() => { if (!inSpotlight) beginDictation('hold'); }}
              onVoiceEnd={discard => { if (dictation?.source === 'hold') endDictation(discard); }}
            />
          )}
          {overlays}
        </div>
      </div>
    );
  }

  function ReviewV7() {
    const [jump, visit] = useState(0);
    const [theme, themeSet] = useState('yunxiu');
    const [page, change] = useState('ai');
    const [liveRoute, setLiveRoute] = useState('ai');
    const [mode, layout] = useState(window.innerWidth < 960 ? 'personal' : 'pair');
    const [voiceSim, setVoiceSim] = useState('recording');
    const [initial] = useState(() => seed(false));
    const [sample] = useState(() => seed(true));
    const [revision, update] = useState(0);

    const mapping = COMPOSE_MAP[liveRoute] || COMPOSE_MAP[page] || COMPOSE_MAP.ai;

    return (
      <main className="review">
        <aside>
          <div className="brand" style={{ marginBottom: 14 }}>
            <img src={MASCOT_DATA_URL} alt="" />
            <span>清欢账本</span>
            <em>v7</em>
          </div>

          <div className="switches" style={{ marginBottom: 10 }}>
            {[['pair', '双景对照'], ['public', '首次使用'], ['personal', '个人数据'], ['landscape', '横屏双栏']].map(([k, l]) => (
              <button key={k} aria-pressed={mode === k} onClick={() => layout(k)}>{l}</button>
            ))}
          </div>

          <div className="themes" style={{ margin: '10px 0' }}>
            {Object.values(THEMES).map((x) => (
              <button key={x.id} aria-pressed={theme === x.id} onClick={() => themeSet(x.id)}>
                <i style={{ background: x.primaryGrad }} />{x.name}
              </button>
            ))}
          </div>

          {NAV_GROUPS.map((g) => (
            <React.Fragment key={g.label}>
              <div className="v7-group-label">{g.label}</div>
              <div className="v7-nav-grid">
                {g.items.map(([k, label]) => (
                  <button key={k} aria-pressed={page === k} onClick={() => { change(k); setLiveRoute(k); visit((n) => n + 1); }}>{label}</button>
                ))}
              </div>
            </React.Fragment>
          ))}

          <div className="v7-ab-box">
            <div className="v7-group-label" style={{ margin: 0 }}>v7 已定稿方案</div>
            <div className="v7-spec-summary">
              <span>我的：全直达 3 组</span>
              <span>服务商：行切右编</span>
              <span>账单：4 项工具条</span>
              <span>统计：大图 + 进度条</span>
            </div>
            <div className="v7-ab-row" style={{ paddingTop: 6, borderTop: '1px solid #00000012' }}>
              <span>语音状态</span>
              <div className="v7-ab-seg">
                {[['not_installed', '未装'], ['downloading', '下载'], ['recording', '就绪'], ['no_perm', '无权']].map(([k, l]) => (
                  <button key={k} aria-pressed={voiceSim === k} onClick={() => setVoiceSim(k)}>{l}</button>
                ))}
              </div>
            </div>
          </div>

          <div className="v7-compose-card">
            <strong>Android Compose 1:1 映射</strong>
            <div><code>{mapping.file}</code></div>
            <div style={{ marginTop: 4 }}>{mapping.note}</div>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', alignItems: 'center', marginTop: 8 }}>
            <button className="v7-btn-sm" onClick={() => update((v) => v + 1)}>重置状态</button>
          </div>
        </aside>

        <div className="stage">
          {mode === 'landscape' ? (
            <section>
              <div className="caption"><i />横屏 / 折叠屏双栏（NavigationRail 1:1 主题中轴）</div>
              <Phone
                key={'land-' + revision}
                themeSet={themeSet} theme={THEMES[theme]} mode="landscape"
                page={page} jump={jump}
                voiceSim={voiceSim} setVoiceSim={setVoiceSim}
                onRouteChange={setLiveRoute} onLoad={() => {}} data={sample}
              />
            </section>
          ) : (
            ['public', 'personal'].map((k) => (
              <section hidden={mode !== 'pair' && k !== mode} key={k}>
                <div className="caption">
                  <i />{k === 'public' ? '发布版 · 首次空库' : '个人版 · 模拟数据'}
                  <button onClick={() => update((v) => v + 1)}>重置</button>
                </div>
                <Phone
                  key={k + '-' + revision}
                  themeSet={themeSet} theme={THEMES[theme]} mode={k}
                  page={page} jump={jump}
                  voiceSim={voiceSim} setVoiceSim={setVoiceSim}
                  onRouteChange={k === 'personal' ? setLiveRoute : undefined}
                  onLoad={() => {}} data={k === 'public' ? initial : sample}
                />
              </section>
            ))
          )}
        </div>
      </main>
    );
  }

  ReactDOM.createRoot(document.getElementById('root')).render(<ReviewV7 />);
}
