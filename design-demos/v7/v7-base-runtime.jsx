const { useState, useRef, useEffect, useMemo, useId } = React;
const MASCOT_DATA_URL = window.__QH_MASCOT__;
const AI_LOGOS = window.__AI_LOGOS__;
const ICON_SIZE = { category: 36, secondary: 28, list: 34, toolbar: 18, attribute: 13, provider: 28 };
/* ================================================================
   1. SPLIT-SCALE TABULAR AMOUNT COMPONENT (金融级数值排版)
================================================================ */
function AmountText({ value, sign = '', size = 26, weight = 800, color, style = {} }) {
  const num = Number(value || 0);
  const absStr = Math.abs(num).toFixed(2);
  const [intPart, decPart] = absStr.split('.');
  const formattedInt = Number(intPart).toLocaleString('zh-CN');
  return (
    <span className="tnum" style={{ display: 'inline-flex', alignItems: 'baseline', color, fontWeight: weight, lineHeight: 1.08, letterSpacing: size >= 24 ? -0.5 : -0.2, ...style }}>
      {sign && <span style={{ fontSize: Math.max(10, Math.round(size * 0.72)), marginRight: 1, fontWeight: Math.max(600, weight - 100) }}>{sign}</span>}
      <span style={{ fontSize: Math.max(10, Math.round(size * 0.56)), fontWeight: 600, opacity: 0.78, marginRight: 1.5, transform: 'translateY(-0.5px)' }}>¥</span>
      <span style={{ fontSize: size, fontWeight: weight }}>{formattedInt}</span>
      <span style={{ fontSize: Math.max(10, Math.round(size * 0.70)), fontWeight: Math.max(600, weight - 100), opacity: 0.80 }}>.{decPart}</span>
    </span>
  );
}

/* ================================================================
   2. MINIMAL UTILITY CHROME ICONS (仅用于底栏/按钮/小箭头)
================================================================ */
function UiIcon({ name, size = 18, color = 'currentColor', strokeWidth = 1.85 }) {
  const p = { width: size, height: size, viewBox: '0 0 24 24', fill: 'none', stroke: color, strokeWidth, strokeLinecap: 'round', strokeLinejoin: 'round', style: { display: 'block', flexShrink: 0 } };
  switch (name) {
    case 'bills': return <svg {...p}><rect x="5" y="3.5" width="14" height="17" rx="2.5"/><path d="M9 8.5h6M9 12.5h6M9 16.5h4"/></svg>;
    case 'stats': return <svg {...p}><path d="M12 3.5a8.5 8.5 0 1 0 8.5 8.5H12V3.5z"/><path d="M15.2 4.3a8.5 8.5 0 0 1 4.5 4.5"/></svg>;
    case 'assets': return <svg {...p}><rect x="3.5" y="6" width="17" height="12.5" rx="2.5"/><path d="M3.5 10.5h17"/><circle cx="16.5" cy="14.5" r="1.1" fill={color} stroke="none"/></svg>;
    case 'mine': return <svg {...p}><circle cx="12" cy="8.5" r="3.6"/><path d="M5.5 19.5c.8-3.4 3.4-5.2 6.5-5.2s5.7 1.8 6.5 5.2"/></svg>;
    case 'keypad': return <svg {...p}><rect x="3.5" y="4.5" width="17" height="15" rx="2.8"/><path d="M8 8.5h1M11.5 8.5h1M15 8.5h1M8 12h1M11.5 12h1M15 12h1M8 15.5h8"/></svg>;
    case 'camera': return <svg {...p}><path d="M6.3 6.5H8L9.5 4.5h5L16 6.5h1.7a2.8 2.8 0 0 1 2.8 2.8v7.4a2.8 2.8 0 0 1-2.8 2.8H6.3a2.8 2.8 0 0 1-2.8-2.8V9.3a2.8 2.8 0 0 1 2.8-2.8Z"/><circle cx="12" cy="12.6" r="3.45"/></svg>;
    case 'newChat': return <svg {...p}><path d="M7 4h10a3.5 3.5 0 0 1 3.5 3.5v7A3.5 3.5 0 0 1 17 18h-6l-5 3v-3.2a3.5 3.5 0 0 1-2.5-3.3v-7A3.5 3.5 0 0 1 7 4Z"/><path d="M9 11h6m-3-3v6"/></svg>;
    case 'pin': return <svg {...p}><path d="m9 6 9 9m-8-8 5-4 6 6-4 5m-7-7-5 4 8 8 4-5m-8 1-6 6"/></svg>;
    case 'more': return <svg {...p}>{[5,12,19].map(x=><circle key={x} cx={x} cy="12" r="1.6" fill={color} stroke="none"/>)}</svg>;
    case 'mic': return <svg {...p}><rect x="9" y="3.5" width="6" height="10.5" rx="3"/><path d="M6 11.5a6 6 0 0 0 12 0M12 17.5v3M9 20.5h6"/></svg>;
    case 'send': return <svg {...p}><path d="M12 19V5M6.5 10.5L12 5l5.5 5.5"/></svg>;
    case 'plus': return <svg {...p}><path d="M12 5.5v13M5.5 12h13"/></svg>;
    case 'close': return <svg {...p}><path d="M6.5 6.5l11 11M17.5 6.5l-11 11"/></svg>;
    case 'back': return <svg {...p}><path d="M15 5.5L8.5 12 15 18.5"/></svg>;
    case 'chevron': return <svg {...p}><path d="M9.5 6.5L15 12l-5.5 5.5"/></svg>;
    case 'down': return <svg {...p}><path d="M6.5 9.5L12 15l5.5-5.5"/></svg>;
    case 'left': return <svg {...p}><path d="M14.5 6.5L9 12l5.5 5.5"/></svg>;
    case 'search': return <svg {...p}><circle cx="10.8" cy="10.8" r="6.3"/><path d="M15.6 15.6L20 20"/></svg>;
    case 'calendar': return <svg {...p}><rect x="4" y="5.5" width="16" height="14.5" rx="2.5"/><path d="M8 3.5v3.5M16 3.5v3.5M4 10h16"/></svg>;
    case 'account': return <svg {...p}><rect x="3.5" y="6" width="17" height="12" rx="2.5"/><path d="M3.5 10.2h17M7.5 14.2h3.5"/></svg>;
    case 'person': return <svg {...p}><circle cx="9.5" cy="8.5" r="3"/><path d="M4.5 19c.6-2.9 2.6-4.4 5-4.4s4.4 1.5 5 4.4"/><path d="M15.5 11.2a2.4 2.4 0 1 0 0-4.8M17.2 14.7c1.6.4 2.8 1.6 3.3 3.8"/></svg>;
    case 'note': return <svg {...p}><path d="M4.5 19.5l3.5-.9L18.2 8.4a1.8 1.8 0 0 0-2.6-2.6L5.4 16l-.9 3.5z"/></svg>;
    case 'undo': return <svg {...p}><path d="M8.5 7.5L4 12l4.5 4.5"/><path d="M4 12h10.5a4.5 4.5 0 0 1 0 9H12"/></svg>;
    case 'edit': return <svg {...p}><path d="M4 20h4l10.2-10.2a1.8 1.8 0 0 0-2.6-2.6L5.4 17.4 4 20z"/></svg>;
    case 'check': return <svg {...p}><path d="M5.5 12.5l4.2 4.2 8.8-9.2"/></svg>;
    case 'newchat': return <svg {...p}><path d="M4.5 6.5A2 2 0 0 1 6.5 4.5h8.5"/><path d="M19.5 12v5.5a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2v-11"/><path d="M15 4.5l4.5 4.5-6.5 6.5H8.5V11L15 4.5z"/></svg>;
    case 'history': return <svg {...p}><path d="M4.5 12a7.5 7.5 0 1 0 2.2-5.3L4.5 9"/><path d="M4.5 4.5V9H9"/><path d="M12 8v4.2l2.8 1.8"/></svg>;
    case 'eye': return <svg {...p}><path d="M2.5 12s3.5-6 9.5-6 9.5 6 9.5 6-3.5 6-9.5 6-9.5-6-9.5-6z"/><circle cx="12" cy="12" r="2.6"/></svg>;
    case 'book': return <svg {...p}><path d="M5.5 4.5h11a2 2 0 0 1 2 2v13a1.5 1.5 0 0 1-1.5 1.5h-11a2 2 0 0 1-2-2v-12.5a2 2 0 0 1 2-2z"/><path d="M8.5 4.5v16.5"/></svg>;
    case 'star': return <svg {...p}><path d="M12 3.8l2.5 5.1 5.6.8-4 3.9.9 5.6L12 16.5l-5 2.7.9-5.6-4-3.9 5.6-.8L12 3.8z"/></svg>;
    case 'starFill': return <svg {...p} fill={color} stroke={color}><path d="M12 3.8l2.5 5.1 5.6.8-4 3.9.9 5.6L12 16.5l-5 2.7.9-5.6-4-3.9 5.6-.8L12 3.8z"/></svg>;
    case 'trash': return <svg {...p}><path d="M5 7h14M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M7 7l1 12.5a1.5 1.5 0 0 0 1.5 1.5h5a1.5 1.5 0 0 0 1.5-1.5L17 7"/></svg>;
    case 'swap': return <svg {...p}><path d="M5 8.5h14l-3.5-3.5M19 15.5H5l3.5 3.5"/></svg>;
    case 'backspace': return <svg {...p}><path d="M9.5 6.5h9.5a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H9.5l-5.5-5.5 5.5-5.5z"/><path d="M13 10l4 4M17 10l-4 4"/></svg>;
    default: return <svg {...p}><circle cx="12" cy="12" r="6"/></svg>;
  }
}

/* ================================================================
   3. GENUINE 6-LAYER VOLUMETRIC 3D ICON SYSTEM (Icon3D)
      4 Theme Material Shaders × Sculpted 3D Solid Objects
================================================================ */
const OBJECT_PALETTES = {
  food:     { hi: '#7AD4BC', mid: '#2D8A74', lo: '#195446', acc: '#E5A855', accLo: '#A66F24', glass: '#19A89C', glassAcc: '#F39C4F' },
  subway:   { hi: '#8ABCE6', mid: '#3B78B2', lo: '#214A75', acc: '#F7D27A', accLo: '#B88D2F', glass: '#2694E0', glassAcc: '#6EE2DA' },
  shop:     { hi: '#F29A90', mid: '#D45A50', lo: '#8E2E27', acc: '#FDE4C8', accLo: '#C49A70', glass: '#E85C6B', glassAcc: '#FFB58A' },
  home:     { hi: '#7CC6A6', mid: '#3A8B6B', lo: '#1F5742', acc: '#F4C97A', accLo: '#B58432', glass: '#1CA68A', glassAcc: '#F7C96E' },
  edu:      { hi: '#9AA8E8', mid: '#5265B8', lo: '#2F3B78', acc: '#F2B86B', accLo: '#B3782D', glass: '#4A7EE6', glassAcc: '#F2B86B' },
  sub:      { hi: '#B79FF0', mid: '#7456C4', lo: '#472F8A', acc: '#8AE8F5', accLo: '#3B9BB2', glass: '#28A6D6', glassAcc: '#7EC4F8' },
  health:   { hi: '#F49E98', mid: '#D64F4A', lo: '#8E2926', acc: '#FFFFFF', accLo: '#D9E5E2', glass: '#E05263', glassAcc: '#FFFFFF' },
  gift:     { hi: '#F4C67C', mid: '#CE8C38', lo: '#8C5618', acc: '#E05C52', accLo: '#9E2E26', glass: '#F09D42', glassAcc: '#E85668' },
  charity:  { hi: '#F59BB2', mid: '#D85276', lo: '#912948', acc: '#8CE0B8', accLo: '#3C8E6B', glass: '#EC5E82', glassAcc: '#67DFC8' },
  other:    { hi: '#88C4C2', mid: '#458786', lo: '#255556', acc: '#E2B96E', accLo: '#9E7630', glass: '#259DB0', glassAcc: '#7BD8E8' },
  income:   { hi: '#F8DC8E', mid: '#D6A13B', lo: '#8F6419', acc: '#5EC4A0', accLo: '#287A5F', glass: '#19A696', glassAcc: '#F5C45E' },
  transfer: { hi: '#7ACAE0', mid: '#2D85A8', lo: '#18516B', acc: '#F2C672', accLo: '#A87C2E', glass: '#1B95BA', glassAcc: '#6CE0D8' },
  bolt:     { hi: '#7FD6B8', mid: '#2A8A70', lo: '#165445', acc: '#F8D470', accLo: '#B68928', glass: '#13A3B0', glassAcc: '#F7D06B' },
  aiChip:   { hi: '#84B8EA', mid: '#3A74B8', lo: '#1E467A', acc: '#72E4D4', accLo: '#2A8C84', glass: '#1E94D8', glassAcc: '#6EEAE2' },
  chats3d:  { hi:'#92C6F5', mid:'#537DD2', lo:'#2B538F', acc:'#8FDCCD', accLo:'#36A28B', glass:'#228AD1', glassAcc:'#6FEFDC' },
  mic3d:    { hi: '#8DD2C6', mid: '#39887C', lo: '#1E554D', acc: '#F0C878', accLo: '#A87C30', glass: '#199AA8', glassAcc: '#8AE8F0' },
  theme3d:  { hi: '#E8A89A', mid: '#C8665A', lo: '#84342C', acc: '#6FC2AC', accLo: '#2D7B68', glass: '#229CD6', glassAcc: '#F08078' },
  ledger3d: { hi: '#82C8B2', mid: '#2E7E6A', lo: '#194F41', acc: '#E8BE6E', accLo: '#A37A2D', glass: '#1294A6', glassAcc: '#7ADCE8' },
  wallet3d: { hi: '#8EB6DE', mid: '#4576AD', lo: '#254A75', acc: '#F4C97A', accLo: '#AD8032', glass: '#228FD6', glassAcc: '#6BE2D6' },
  cloud3d:  { hi: '#A2D6EE', mid: '#4C98C8', lo: '#29628A', acc: '#FFFFFF', accLo: '#CFE5F2', glass: '#2CA2DE', glassAcc: '#FFFFFF' },
  shield3d: { hi: '#7ECBB4', mid: '#2A806B', lo: '#164F41', acc: '#F0C772', accLo: '#A37A2A', glass: '#0F94A2', glassAcc: '#80E6E0' },
};

// Original miniatures on a 24-unit artboard. Solid shapes are layered from back to front.
const ICON_GROUPS = {};
const MINIATURES = {};
function roundBox(x,y,w,h,r=2) {
  return `M${x+r} ${y}h${w-2*r}q${r} 0 ${r} ${r}v${h-2*r}q0 ${r} -${r} ${r}h-${w-2*r}q-${r} 0 -${r} -${r}v-${h-2*r}q0 -${r} ${r} -${r}Z`;
}
function oval(x,y,r,h=r) {
  return `M${x-r} ${y}a${r} ${h} 0 1 1 ${r*2} 0a${r} ${h} 0 1 1 -${r*2} 0Z`;
}
function collection(group, entries) {
  ICON_GROUPS[group] = [];
  for (const [keywords, palette, body, accent, enamel, engraving] of entries) {
    const name = keywords.split(' ')[0];
    ICON_GROUPS[group].push(name);
    MINIATURES[name] = { group, keywords, palette, body, accent, enamel, engraving };
  }
}
const starShape = 'M12 2L15 8 22 9 17 14 18 21 12 18 6 21 7 14 2 9 9 8Z';
const heartShape = 'M12 21C-8 9 7 -1 12 7C17 -1 32 9 12 21Z';
const wheels = oval(6,18,2.4)+oval(18,18,2.4);
const coinFace = 'M9 8L12 11 15 8M9 12H15M9 15H15M12 11V18';
const paper = roundBox(5,2,14,19,2);
const cardShape = roundBox(2,5,20,14,3);
const handleShape = 'M7 10V7C7 0 17 0 17 7V10H14V7C14 4 10 4 10 7V10Z';
const plusShape = 'M10 7H14V10H17V14H14V17H10V14H7V10H10Z';
const bankRoof = 'M1 9L12 2 23 9V11H1Z';
const envelope = roundBox(2,5,20,15,2);
const ribbon = 'M10 5H14V21H10ZM3 10H21V13H3Z';
collection('餐饮', [
  ['奶茶 饮品 珍珠 茶饮','gift','M5 8H19L17 21H7Z','M13 7L16 1H19L16 8Z'+roundBox(3,6,18,4), 'M8 11L9 15', 'M10 18h.1M13 16h.1M15 19h.1'],
  ['饭店 正餐 堂食 餐厅','subway','M3 16C3 2 21 2 21 16Z',oval(12,5,2)+roundBox(1,16,22,3,1.5),'M6 13Q7 9 10 9'],
  ['外卖 配送箱 快餐','gift',roundBox(2,7,20,13,3),handleShape+roundBox(2,8,20,4),'M10 13L15 15 10 17Z'],
  ['菜篮 买菜 蔬菜 生鲜','home','M2 10H22L19 20H5Z','M4 11Q0 1 9 9Q8 -2 14 5L13 11Q22 0 20 10Z'+roundBox(1,10,22,3,1.5),'M8 15V17M12 15V17M16 15V17'],
  ['苹果 零食水果 水果','shop','M12 8C0 1 1 23 10 20Q12 19 14 20C23 23 24 1 12 8Z','M12 7Q12 1 20 2Q19 7 12 7','M6 13Q6 10 8 10','M12 8L10 4'],
  ['咖啡 拿铁 美式 饮品','gift','M4 8H17V14Q17 20 10 20Q4 20 4 14Z'+oval(18,12,4,4),oval(11,8,7,2)+roundBox(2,19,18,2,1),'M8 5Q6 4 8 2M13 5Q11 4 13 2','M18 11Q22 12 18 14'],
  ['汉堡 快餐 早餐','gift','M3 10C3 0 21 0 21 10ZM3 16H21Q22 21 17 21H7Q2 21 3 16',roundBox(2,11,20,5), 'M8 7h.6M12 6h.6M16 8h.6','M4 14H20'],
  ['蛋糕 甜品 生日','charity','M3 10H21V20H3Z','M3 10L15 4 21 10V13Q18 10 15 13T9 13T3 13Z'+oval(13,5,3),'M5 16H19'],
  ['面条 拉面 夜宵','food','M2 11H22Q21 20 12 20Q3 20 2 11',oval(12,11,10,2),'M5 14Q6 17 10 18','M13 10L18 2M16 10L22 4'],
  ['啤酒 聚会 酒水','income',roundBox(4,6,14,15,3)+roundBox(15,9,7,9,3),oval(8,6,5,3)+oval(14,6,5,4),'M8 11V17M12 11V17','M18 11Q22 14 18 16'],
]);
collection('出行', [
  ['公交 公交地铁 巴士 通勤','food',roundBox(4,3,16,16,4),roundBox(6,6,12,6), 'M8 15h1M15 15h1','M7 19v2M17 19v2M12 7v4'],
  ['出租车 打车 网约车','income','M2 13L5 7Q6 6 8 6H16Q18 6 19 8L22 13V18H2Z',roundBox(9,3,6,3,1)+'M6 11L8 7H16L18 11Z','M5 15h2M17 15h2','M6 18v2M18 18v2'],
  ['高铁 火车高铁 列车 通勤','subway','M4 18V8Q4 2 12 2T20 8V18L12 21Z','M6 8Q6 5 12 5T18 8V12H6Z','M7 15L10 16M17 15L14 16','M5 21L8 18M19 21L16 18'],
  ['单车 骑行 自行车','home',oval(6,15,5)+oval(18,15,5),'M6 15L10 8H16L12 16Z','M6 15L10 9L12 15H6M12 15L16 9','M18 15L15 5H19M8 7H11'],
  ['飞机 机票 航班','subway','M2 13L10 8V5Q12 -2 14 5V8L22 13V16L14 13V18L17 20V22L12 21 7 22V20L10 18V13L2 16Z',oval(12,7,1.4,3),'M12 11V16'],
  ['加油 汽油 燃油','shop',roundBox(3,3,13,17)+roundBox(1,19,17,2,1),roundBox(5,5,9,6),'M8 15h3','M16 13Q19 12 19 16T22 16V9L19 5'],
  ['停车 车位 停车场','subway',roundBox(3,2,18,17,5),roundBox(10,17,4,5), 'M10 15V6H13C18 6 18 12 13 12H10'],
  ['汽车 私家车 用车','shop','M1 14L5 12 9 7H16L20 12 23 13V18H1Z',wheels,'M8 12L10 9H15L17 12Z'],
  ['轮船 船票 渡轮','transfer','M2 12L12 9 22 12 18 20H6Z',roundBox(6,5,12,6)+roundBox(10,2,4,4),'M12 12V18M8 8H16'],
  ['旅行箱 差旅报销 行李','gift',roundBox(4,6,16,14,3),handleShape,'M8 10V16M12 10V16M16 10V16','M7 20v1M17 20v1'],
]);
collection('购物', [
  ['纸巾 日用品 百货','subway','M2 10H22V20H2Z','M2 10L6 6H18L22 10Z','M9 9L8 4Q11 1 16 4L14 9ZM6 15H11'],
  ['上衣 服饰鞋包 衣服','sub','M8 3L2 7 5 12 8 10V21H17V10L20 12 23 7 16 3Q12 8 8 3Z','M8 3Q12 8 16 3Q15 12 8 3','M12 12H15'],
  ['口红 个护美妆 彩妆','shop','M8 11V6Q8 3 16 2V12Z'+roundBox(6,13,12,9),roundBox(7,10,10,5,1),'M10 6V9M9 17V19'],
  ['耳机 数码配件 音乐','sub','M3 16V11C3 -1 21 -1 21 11V16H18V11C18 3 6 3 6 11V16Z',roundBox(2,11,7,9,3)+roundBox(15,11,7,9,3),'M4 14V17M17 14V17'],
  ['包裹 快递 邮寄','gift','M2 7L12 2 22 7V17L12 22 2 17Z','M12 12L22 7V17L12 22Z','M7 5L17 10V14M5 13L8 14'],
  ['鞋子 球鞋 运动鞋','subway','M3 8L8 6Q13 13 20 13L22 18H2Z',roundBox(2,17,20,3,1),'M10 9L8 12M14 11L12 14'],
  ['手袋 包包 皮具','charity',roundBox(3,8,18,13,3),handleShape+roundBox(9,12,6,4,1),'M6 11V16'],
  ['香水 护肤','charity',roundBox(4,8,16,13,5),roundBox(8,2,8,6)+oval(12,15,4),'M7 12V15M10 4H13'],
  ['手表 配饰 钟表','edu',roundBox(8,1,8,21,2),oval(12,12,8),'M12 7V12L15 14'],
  ['钻戒 戒指 珠宝','income',oval(12,14,8),'M4 6L8 2H16L20 6 12 13Z','M6 6H18L12 12Z','M9 16Q12 19 15 16'],
]);
collection('居家', [
  ['钥匙 房租 租房','income',oval(8,8,6)+'M9 12L13 9 22 18 19 21 17 19 15 20 14 17Z',oval(7,7,2.5),'M12 12L18 18'],
  ['水滴 水电燃气 水费','transfer','M12 1Q-5 21 12 22Q29 21 12 1Z','M14 8L8 15H12L11 19 17 12H13Z','M7 13L9 9'],
  ['路由器 话费宽带 网络','edu',roundBox(2,13,20,7),oval(12,10,2),'M5 16H9M17 16h1','M4 13L3 5M20 13L21 5M8 7Q12 3 16 7'],
  ['扫帚 物业清洁 家政','gift','M2 18Q9 16 10 9L17 14 13 22Z','M10 9L13 7 19 12 17 15Z','M8 18L11 14','M16 9L21 2'],
  ['沙发 家具 客厅','home',roundBox(4,4,16,14,4),roundBox(1,11,5,8)+roundBox(18,11,5,8)+roundBox(5,14,14,5),'M12 6V12','M5 19v2M19 19v2'],
  ['台灯 照明 电费','gift','M8 3H16L21 13H3Z',roundBox(10,13,4,7)+roundBox(6,19,12,3,1),'M9 6L7 11','M18 13V17'],
  ['冰箱 电器','transfer',roundBox(5,1,14,21,3),roundBox(5,2,14,8),'M8 5V7M8 13V16'],
  ['洗衣机 干洗','subway',roundBox(3,2,18,20),oval(12,14,6),'M8 14Q11 12 13 15T17 14M6 5H10','M16 5h1'],
  ['盆栽 花草 园艺','home','M12 15Q-2 13 3 3Q13 3 12 15Q11 2 22 5Q21 16 12 15', 'M5 14H19L17 21H7Z','M6 7L10 11M18 8L15 11'],
  ['工具 维修 装修','subway','M4 2L17 4 21 9 14 8 13 11 7 9 8 7 3 7Z','M9 9L14 10 11 22 6 21Z','M6 4L14 5'],
]);
collection('学习', [
  ['书本 书籍 阅读','edu','M2 4Q8 2 12 6Q17 2 22 4V19Q16 17 12 21Q8 17 2 19Z','M12 6Q17 2 22 4V19Q16 17 12 21Z','M5 8L9 9M5 12L9 13M15 9L19 8'],
  ['学帽 课程考试 毕业 教育','sub','M5 9H19V17Q12 22 5 17Z','M1 8L12 2 23 8 12 14Z','M12 8L21 10V16'],
  ['打印机 文具打印','subway',roundBox(2,7,20,11),roundBox(6,2,12,7,1)+roundBox(6,14,12,8,1),'M5 11H7','M9 17H15M9 20H13'],
  ['档案 会员资料 文件夹','gift','M2 6Q2 3 5 3H10L13 6H21V19H2Z','M1 10H23L20 21H4Z','M6 13H13'],
  ['奖状 奖学金','income',paper,oval(15,15,5),'M8 6H16M8 9H13','M13 15L15 17 18 13'],
  ['铅笔 文具 绘画','gift','M2 22L4 15 16 3 21 8 9 20Z','M14 5L18 1 23 6 19 10Z','M7 15L14 8','M4 16L8 20'],
  ['地球 出国 留学','transfer',oval(12,10,8),'M6 5L13 4 15 8 11 10 12 14 8 12Z'+roundBox(7,19,10,3,1),'M15 9L18 11 15 15','M12 17V20'],
  ['书包 开学','shop',roundBox(4,5,16,17,5),handleShape+roundBox(6,13,12,7),'M8 10H16M9 16H14'],
  ['计算器 数学','food',roundBox(4,2,16,20,3),roundBox(7,5,10,5,1),'M8 14h.5M12 14h.5M16 14h.5M8 18h.5M12 18h.5M16 18h.5'],
  ['显微镜 科研 实验','subway','M5 4L10 2 15 12 10 14Z'+roundBox(4,19,17,3,1),oval(15,10,4),'M8 6L10 10','M17 12Q22 17 13 20M5 16H12'],
]);
collection('数码', [
  ['芯片 AI 工具 智能','sub',roundBox(4,4,16,16,4),roundBox(8,8,8,8),'M12 10V14M10 12H14','M8 2V4M16 2V4M2 9H4M2 15H4M20 9H22M20 15H22M8 20V22M16 20V22'],
  ['云盘 云存储 备份','transfer','M6 19C-1 19 0 10 5 10C5 1 18 1 18 9C25 9 25 19 18 19Z','M9 15L12 10 16 15H14V20H11V15Z','M7 9Q8 6 11 6'],
  ['播放 影音会员 视频 电影','shop',roundBox(1,5,22,15,5),'M10 8L17 12 10 17Z','M4 10Q4 7 8 7'],
  ['光盘 软件买断 应用','sub',oval(12,12,10),oval(12,12,4),'M5 10Q7 5 11 5M19 14Q18 17 15 18','M12 12h.1'],
  ['手机 通讯','subway',roundBox(6,1,12,22,3),roundBox(7,4,10,14),'M9 9L12 6M11 20H13'],
  ['电脑 笔记本','edu',roundBox(3,3,18,14)+roundBox(1,17,22,3,1),roundBox(5,5,14,10,1),'M8 11L11 8M12 12L16 8'],
  ['相机 摄影 拍照','food',roundBox(2,7,20,14,3)+roundBox(7,3,10,6),oval(13,14,5),'M11 13Q11 11 14 11M5 10h1','M13 14h.1'],
  ['游戏 手柄 娱乐','sub','M2 13Q3 3 10 7H14Q21 4 22 14Q24 25 16 17H8Q0 25 2 13',oval(17,11,2)+oval(14,14,1.5),'M5 12H10M7.5 10V14'],
  ['音符 音乐 唱歌','charity','M7 5L20 2V16H17V8L10 10V18H7Z',oval(6,18,4,3)+oval(16,16,4,3),'M10 6L17 4'],
  ['电池 充电 电源','home',roundBox(5,4,14,18,3)+roundBox(9,1,6,4,1),'M14 6L8 14H12L11 20 17 11H13Z','M7 8V12'],
]);
collection('健康', [
  ['胶囊 买药 药品','shop','M4 12L12 4C18 -2 26 6 20 12L12 20C6 26 -2 18 4 12Z','M4 12L8 8 16 16 12 20C6 26 -2 18 4 12Z','M12 7L15 4M5 15L7 13'],
  ['医院 挂号诊疗 看病','health',roundBox(4,3,16,18)+roundBox(1,11,22,10),plusShape,'M4 15V17M20 15V17','M10 20V18H14V20'],
  ['心电图 体检','charity',heartShape,'','M4 12H8L10 8 13 16 15 12H20'],
  ['哑铃 运动健身 健身房','edu',roundBox(1,9,22,6)+roundBox(4,4,5,16)+roundBox(15,4,5,16),roundBox(1,7,4,10)+roundBox(19,7,4,10),'M6 7V13M17 7V13'],
  ['牙齿 口腔 牙医','transfer','M3 9C1 1 8 1 12 4C21 -1 24 6 20 12L17 21Q14 24 13 15Q12 12 11 15Q8 27 6 19Z',oval(17,7,2),'M6 8Q5 5 8 5'],
  ['篮球 球类 体育','gift',oval(12,12,10),'','M6 6L8 5','M2 12H22M12 2V22M5 5Q13 12 5 19M19 5Q11 12 19 19'],
  ['游泳 泳池','subway',oval(17,7,4)+'M3 14L9 8 5 6 7 3 15 10 11 16Z','M1 16Q6 12 12 16T23 16V20Q18 23 12 20T1 20Z','M4 17Q7 15 10 17'],
  ['眼镜 验光','transfer',oval(6,13,5)+oval(18,13,5),roundBox(9,10,6,3,1),'M4 12L6 10M16 12L18 10','M2 11L4 5M22 11L20 5'],
  ['口罩 防护','subway','M4 6L12 4 20 6V16L12 20 4 16Z','M10 6H14V8H10Z','M7 11H17M7 14H17','M4 7Q-1 10 4 15M20 7Q25 10 20 15'],
  ['跑步 训练','home',oval(15,4,3)+'M8 7H14L17 12 22 11V14L15 15 13 12 11 15 16 18 15 22 7 17 3 21 1 18 7 13Z','M8 7L3 11 5 14 10 10Z','M10 10L8 13'],
]);
collection('人情', [
  ['聚餐 请客聚餐 吃饭','gift',oval(12,12,8),oval(12,12,5),'M10 11L13 9','M2 5V20M22 5V20M20 5V10H22'],
  ['礼盒 礼物红包 礼品','gift',roundBox(3,8,18,13)+roundBox(2,7,20,5),ribbon+oval(9,5,4,3)+oval(15,5,4,3),'M5 9H8'],
  ['家人 孝敬家人 父母','charity',oval(7,7,4)+oval(17,7,4)+roundBox(1,12,22,9,4),oval(12,12,3)+roundBox(8,16,8,6),'M5 6L6 5M15 6L16 5'],
  ['喜糖 随礼 婚礼','shop','M8 10L1 5V18L8 15ZM16 10L23 5V18L16 15Z',oval(12,12,7),'M9 8L14 16M13 8L16 13'],
  ['爱心 月捐 爱','charity',heartShape,oval(17,16,5),'M5 9Q6 6 9 7','M17 13V16L19 17'],
  ['幼苗 公益项目 公益捐赠','home','M11 18V12Q3 13 2 4Q10 2 12 10Q13 2 22 2Q22 12 14 12V18Z','M1 17Q7 14 13 17L22 14Q24 18 14 21H5Z','M5 6L9 9M16 8L19 5'],
  ['校舍 助学','gift',roundBox(3,9,18,12),bankRoof,'M6 13V16M18 13V16','M10 20V15H14V20M12 6V2H16'],
  ['红包 压岁红包 春节','shop',roundBox(5,2,14,20),oval(12,11,4),'M7 6L12 9 17 6','M12 10V12'],
  ['花束 礼金 鲜花','charity','M3 9L10 22H14L21 9Z',oval(6,8,4)+oval(12,5,4)+oval(18,8,4),'M7 15H17M10 18L14 13'],
  ['气球 庆祝 生日会','sub',oval(9,9,7,8),oval(17,12,5,6),'M5 9Q5 5 8 5','M9 17L12 22 17 18'],
]);
collection('收入', [
  ['工资 月薪 薪金','income',roundBox(2,7,20,14,3),handleShape+roundBox(2,8,20,6),'M10 13H14'],
  ['工牌 实习补贴 上班','subway',roundBox(4,5,16,17),roundBox(10,1,4,7)+oval(12,12,3),'M8 18Q12 15 16 18'],
  ['奖杯 绩效奖金 优胜','income','M5 3H19Q19 15 12 15T5 3Z'+roundBox(10,14,4,7),roundBox(6,19,12,3,1),'M8 6Q8 10 10 11','M5 5Q-1 5 5 12M19 5Q25 5 19 12'],
  ['奖牌 年终奖 奖励','gift','M2 2H9L15 13H9ZM15 2H22L15 13H9Z',oval(12,14,8),'M10 12L12 10V18'],
  ['公文包 外包项目 兼职','edu',roundBox(2,7,20,13,2),handleShape+roundBox(5,12,3,8,1)+roundBox(16,12,3,8,1),'M10 12H14'],
  ['钢笔 稿费咨询 写作','food','M2 22L5 10 12 7 17 12 14 19Z','M10 8L17 1 23 7 16 14Z','M13 8L18 3','M4 20L10 14'],
  ['吊牌 二手闲置 折扣','shop','M2 5Q2 2 5 2H13L23 12 13 22 2 12Z',oval(7,7,3),'M11 15L16 10'],
  ['钱包 生活费 家用','home',roundBox(2,6,20,15,3),'M4 8L16 2 19 8Z'+roundBox(13,11,10,7),'M16 14h1M5 10H10'],
  ['汇款 家人转账 转入','subway',envelope,'M3 6L12 14 21 6Z'+oval(18,17,5),'M16 17H20L18 15'],
  ['返现 补贴返现 现金','income',oval(12,12,10),'M3 12L8 7V10H15Q20 10 19 17Q16 13 13 14H8V17Z','M9 5L12 4'],
]);
collection('账务', [
  ['双卡 卡间互转 银行卡','subway',roundBox(1,3,17,12),roundBox(6,10,17,12),'M4 7H12M9 14H20M10 18H12'],
  ['取款 零钱提现 ATM','home',roundBox(2,3,20,11),'M6 9H18V21H6Z','M5 7H19','M10 13L12 16 14 13M12 16V19'],
  ['存钱罐 余额宝转入 储蓄','charity',oval(12,13,9,7)+'M5 8L4 3 11 7Z',oval(5,15,4,3)+oval(15,4,3),'M11 8H17','M8 11h.1M8 20v1M16 20v1'],
  ['花瓣 花呗还款','transfer',oval(12,6,4)+oval(6,12,4)+oval(18,12,4)+oval(12,18,4),oval(12,12,5),'M10 12L12 14 15 10'],
  ['信用卡 信用卡还款','sub',cardShape,roundBox(2,8,20,4,1)+roundBox(5,14,5,3,1),'M15 16H18'],
  ['收据 白条还款 票据','edu','M5 2H19V22L15 19 12 22 9 19 5 22Z',roundBox(7,5,10,4,1),'M8 12H16M8 15H13'],
  ['购物车 帮买代付','food','M3 6H23L19 16H7Z',wheels,'M8 9H18M10 12H16','M1 3H3L6 14'],
  ['餐桌 聚会垫付','gift',oval(12,10,11,5)+roundBox(10,12,4,9),oval(12,7,5,3)+roundBox(6,19,12,3,1),'M4 10H7M17 10H20'],
  ['分账 AA 回款 平摊','subway',oval(12,7,5)+roundBox(4,14,16,5),oval(5,17,5)+oval(19,17,5),'M10 7H14M5 15V19M19 15V19'],
  ['回款 垫付回款 退款','home',cardShape,'M8 11H16V8L22 14 16 20V17H8Z','M5 8H11'],
]);
collection('资金', [
  ['银行 活期转入','edu',bankRoof+roundBox(2,18,20,3,1),roundBox(4,10,4,9,1)+roundBox(10,10,4,9,1)+roundBox(16,10,4,9,1),'M12 6h.1'],
  ['硬币 活期赎回 钱币','income',oval(12,12,10),oval(12,12,8),'',coinFace],
  ['储物柜 定期调仓 保险箱','subway',roundBox(2,3,20,18,3),oval(10,12,6),'M18 8V16','M8 12H12M10 10V14'],
  ['纸飞机 借出','transfer','M1 10L23 2 16 22 10 16 6 19 7 13Z','M7 13L23 2 10 16 6 19Z','M6 10L13 7'],
  ['金袋 收回借款','income','M8 8L5 2 12 4 19 2 16 8Q29 23 12 22Q-5 23 8 8Z',roundBox(6,7,12,3,1),'M10 14H14M12 12V18'],
  ['信封 归还借款','gift',envelope,'M2 6H22L12 15Z','M4 17L8 13M16 13L20 17'],
  ['百分比 手续费 费用','shop',roundBox(3,3,18,18,6),oval(8,8,3)+oval(16,16,3),'M7 17L17 7'],
  ['闪电 临时支出 紧急','income','M14 1L3 14H10L8 23 22 9H14Z','M11 15L17 11 9 21Z','M8 11L12 6'],
  ['收纳盒 待分类 其他','food','M2 12L5 4H19L22 12V21H2Z','M2 12H8L10 15H14L16 12H22V20H2Z','M8 8H16'],
  ['金条 黄金','income','M2 16L5 9H12L15 16ZM11 20L14 13H21L23 20Z','M8 10L11 3H17L20 10Z','M12 6H16M6 12H10'],
]);
collection('休闲', [
  ['星星 收藏','income',starShape,oval(12,12,3),'M9 10L12 6'],
  ['电影票 影城','shop','M2 5H22V10Q17 12 22 15V20H2V15Q7 12 2 10Z',roundBox(7,8,7,9,1),'M17 8V9M17 12V13M17 16V17'],
  ['帐篷 露营 户外','home','M1 20L12 2 23 20Z','M12 2L22 20H14Z','M6 17L11 9','M12 13L9 20H14Z'],
  ['山峰 登山 旅行','subway','M1 20L10 2 19 20Z','M10 20L17 8 24 20Z','M7 10L10 5 13 10 10 9Z'],
  ['爪印 宠物 猫 狗','gift','M5 17Q12 4 19 17Q21 22 12 20Q3 22 5 17Z',oval(4,10,2.5,3)+oval(10,6,2.5,3)+oval(16,6,2.5,3)+oval(21,11,2.5,3),'M9 16L11 14'],
  ['雨伞 雨具','subway','M1 12Q12 -7 23 12Q18 10 16 13Q12 10 8 13Q5 10 1 12','M8 12Q12 -6 16 12Z','','M12 12V18Q12 23 7 19'],
  ['日历 计划 日期','shop',roundBox(3,4,18,17),roundBox(3,4,18,6),'M8 15L11 18 16 13','M8 2V6M16 2V6'],
  ['门票 乐园 摩天轮','sub',oval(12,10,9),oval(12,10,3)+'M11 13L6 21H18L13 13Z','M4 10H20M12 2V17M6 5L18 15M6 15L18 5'],
  ['月亮 睡眠 住宿','income','M14 2C10 12 16 16 22 13C17 28 -2 19 4 7Q7 2 14 2Z','M18 2L19 6 23 7 19 8 18 12 17 8 13 7 17 6Z','M6 11Q6 7 9 6'],
  ['调色盘 绘画 兴趣','charity','M12 2C-3 1 -1 23 11 21Q15 21 13 16Q12 12 18 14C26 16 22 2 12 2Z',oval(7,9,2)+oval(12,6,2)+oval(17,9,2),'M7 16L8 17'],
]);

const SUB_ICONS = {
  '饮品': '奶茶', '饭店': '饭店', '外卖': '外卖', '买菜': '菜篮', '零食水果': '苹果',
  '公交地铁': '公交', '打车': '出租车', '火车高铁': '高铁', '单车': '单车', '机票': '飞机',
  '日用品': '纸巾', '服饰鞋包': '上衣', '个护美妆': '口红', '数码配件': '耳机', '快递': '包裹',
  '房租': '钥匙', '水电燃气': '水滴', '话费宽带': '路由器', '物业清洁': '扫帚',
  '书籍': '书本', '课程考试': '学帽', '文具打印': '打印机', '会员资料': '档案',
  'AI 工具': '芯片', '云存储': '云盘', '影音会员': '播放', '软件买断': '光盘',
  '买药': '胶囊', '挂号诊疗': '医院', '体检': '心电图', '运动健身': '哑铃',
  '请客聚餐': '聚餐', '礼物红包': '礼盒', '孝敬家人': '家人', '随礼': '喜糖',
  '月捐': '爱心', '公益项目': '幼苗', '助学': '校舍',
  '手续费': '百分比', '临时支出': '闪电', '待分类': '收纳盒',
  '月薪': '工资', '实习补贴': '工牌', '绩效奖金': '奖杯', '年终奖': '奖牌',
  '外包项目': '公文包', '稿费咨询': '钢笔', '二手闲置': '吊牌',
  '生活费': '钱包', '压岁红包': '红包', '家人转账': '汇款',
  '差旅报销': '旅行箱', '垫付回款': '回款', '补贴返现': '返现',
  '奖学金': '奖状', '礼金': '花束',
  '卡间互转': '双卡', '零钱提现': '取款', '余额宝转入': '存钱罐',
  '花呗还款': '花瓣', '信用卡还款': '信用卡', '白条还款': '收据',
  '帮买代付': '购物车', '聚会垫付': '餐桌', 'AA 回款': '分账',
  '活期转入': '银行', '活期赎回': '硬币', '定期调仓': '储物柜',
  '借出': '纸飞机', '收回借款': '金袋', '归还借款': '信封',
};
function Miniature({ art, pal, main, accent, spec }) {
  const { body, accent: trim, enamel, engraving } = art;
  const depth = pal.stoneRelief ? 0.8 : 1.15;
  const layer = (d, fill, shade) => d && (
    <g strokeLinejoin="round">
      <path d={d} transform={`translate(.25 ${depth})`} fill={shade} stroke={shade} strokeWidth=".75" />
      <path d={d} fill={`url(#${fill})`} stroke={shade} strokeOpacity=".44" strokeWidth=".5" />
      <path d={d} fill="none" stroke={`url(#${spec})`} strokeWidth="1.05" opacity=".8" />
    </g>
  );
  return (
    <g transform="translate(0 -1) scale(2)" strokeLinecap="round" strokeLinejoin="round">
      <ellipse cx="12" cy="21.5" rx="8.5" ry="1.75" fill={pal.shadow} />
      {layer(body, main, pal.lo)}
      {layer(trim, accent, pal.accLo)}
      {enamel && <path d={enamel} fill="none" stroke="#fffefa" strokeWidth="1.55" opacity=".96" />}
      {engraving && <path d={engraving} fill="none" stroke={pal.lo} strokeWidth="1.65" />}
    </g>
  );
}

function resolveMaterialPalette(themeId, name) {
  const base = OBJECT_PALETTES[name] || OBJECT_PALETTES.other;
  if (themeId === 'yunxiu') {
    return { hi: base.hi, mid: base.mid, lo: base.lo, acc: base.acc, accLo: base.accLo, shadow: 'rgba(20,58,48,0.24)', glass: false };
  }
  if (themeId === 'xuantian') {
    // Brushed Champagne-Gold & Deep Obsidian Relief 3D with subtle enamel accent
    return { hi: '#FAE7B8', mid: '#D4B06A', lo: '#7B5C28', acc: base.hi, accLo: base.lo, shadow: 'rgba(0,0,0,0.52)', glass: false, goldRelief: true };
  }
  if (themeId === 'sujian') {
    // Carved Pine-Soot Stone Relief + Focal Cinnabar Lacquer Accent 3D
    return { hi: '#646D66', mid: '#353C37', lo: '#1D221F', acc: '#D25243', accLo: '#8A281E', shadow: 'rgba(30,25,18,0.26)', glass: false, stoneRelief: true };
  }
  // qingbi: Translucent Liquid-Glass Prismatic 3D
  return { hi: '#FFFFFF', mid: base.glass, lo: base.lo, acc: base.glassAcc, accLo: base.mid, shadow: `${base.glass}48`, glass: true };
}

function Icon3D({ name = 'food', themeId = 'yunxiu', size = 36, active = false }) {
  const rawId = useId();
  const uid = rawId.replace(/[^a-zA-Z0-9]/g, '');
  const art = MINIATURES[name];
  const pal = resolveMaterialPalette(themeId, art?.palette || name);
  const gMain = `m${uid}`;
  const gSide = `s${uid}`;
  const gAcc = `a${uid}`;
  const gSpec = `p${uid}`;

  // Plinth / Container styling per theme
  let wrapStyle = {
    width: size, height: size, position: 'relative', display: 'inline-flex',
    alignItems: 'center', justifyContent: 'center', flexShrink: 0,
    transition: 'transform 0.22s cubic-bezier(0.34,1.56,0.64,1)'
  };
  if (themeId === 'yunxiu') {
    wrapStyle = {
      ...wrapStyle,
      borderRadius: Math.round(size * 0.34),
      background: active
        ? 'linear-gradient(148deg, #FFFFFF 0%, #D9F0E8 58%, #C4E5DA 100%)'
        : 'linear-gradient(148deg, #FFFFFF 0%, #EEF7F4 62%, #E0EFEA 100%)',
      border: active ? '1.3px solid rgba(41,116,99,0.42)' : '1px solid rgba(41,116,99,0.14)',
      boxShadow: active
        ? '0 5px 12px rgba(41,116,99,0.20), inset 0 1.5px 1.5px rgba(255,255,255,0.95), inset 0 -2px 4px rgba(41,116,99,0.12)'
        : '0 3px 8px rgba(24,64,54,0.10), inset 0 1.5px 1px rgba(255,255,255,0.92), inset 0 -1.5px 3px rgba(41,116,99,0.08)',
    };
  } else if (themeId === 'xuantian') {
    wrapStyle = {
      ...wrapStyle,
      borderRadius: '50%',
      background: active
        ? 'radial-gradient(circle at 30% 24%, #263E47 0%, #14242B 64%, #0A1418 100%)'
        : 'radial-gradient(circle at 30% 24%, #1D3138 0%, #101D23 68%, #091216 100%)',
      border: active ? '1.2px solid rgba(223,192,128,0.68)' : '1px solid rgba(223,192,128,0.24)',
      boxShadow: active
        ? '0 5px 14px rgba(0,0,0,0.58), 0 0 10px rgba(223,192,128,0.18), inset 0 1px 1.5px rgba(255,244,210,0.28)'
        : '0 4px 10px rgba(0,0,0,0.45), inset 0 1px 1px rgba(255,244,210,0.16)',
    };
  } else if (themeId === 'sujian') {
    wrapStyle = {
      ...wrapStyle,
      borderRadius: 6,
      background: active
        ? 'linear-gradient(155deg, #FDF9F0 0%, #F1E7D2 100%)'
        : 'linear-gradient(155deg, #FBF6EC 0%, #EBE1CC 100%)',
      border: active ? `1.3px solid ${THEMES[themeId].expense}` : '1px solid #CBBFA6',
      boxShadow: 'none',
    };
  } else {
    // qingbi: Translucent Liquid-Glass Floating Prism (NO heavy opaque box — pure optical caustic puddle!)
    wrapStyle = {
      ...wrapStyle,
      borderRadius: Math.round(size * 0.38),
      background: active
        ? `radial-gradient(circle at 28% 22%, rgba(255,255,255,0.92) 0%, ${pal.mid}38 56%, rgba(36,155,224,0.28) 100%)`
        : `radial-gradient(circle at 28% 22%, rgba(255,255,255,0.84) 0%, ${pal.mid}22 60%, rgba(255,255,255,0.34) 100%)`,
      border: active ? '1.3px solid rgba(255,255,255,0.98)' : '1px solid rgba(255,255,255,0.82)',
      boxShadow: active
        ? `0 6px 15px ${pal.mid}46, inset 0 2px 2px rgba(255,255,255,0.96), inset 0 -2px 5px ${pal.mid}32`
        : `0 4px 11px ${pal.mid}2C, inset 0 1.5px 2px rgba(255,255,255,0.92), inset 0 -1.5px 4px ${pal.mid}20`,
    };
  }

  const renderObject = () => {
    switch (name) {
      case 'food': return (
        <>
          {/* L0 Cast shadow */}
          <ellipse cx="25" cy="39.5" rx="13.5" ry="3.2" fill={pal.shadow} />
          {/* L1 Extruded ceramic foot + side thickness */}
          <rect x="17" y="34" width="14" height="4.2" rx="2" fill={`url(#${gSide})`} />
          {/* Rice dome inside bowl */}
          <ellipse cx="24" cy="21.5" rx="12.5" ry="5.5" fill={themeId === 'xuantian' ? '#FBF3DF' : '#FFFDF9'} />
          <ellipse cx="24" cy="22" rx="12.5" ry="5" fill={`url(#${gAcc})`} opacity="0.32" />
          {/* L4 Sculpted diagonal chopsticks casting AO */}
          <path d="M13 13.5 L35.5 21.8 L34.8 24.1 L12.2 15.8 Z" fill="rgba(0,0,0,0.18)" transform="translate(0,1.6)" />
          <path d="M13.5 11.2 L36 18.8 L35.3 21.1 L12.8 13.5 Z" fill={`url(#${gAcc})`} />
          <path d="M17.5 8.5 L37.2 17.5 L36.4 19.6 L16.7 10.6 Z" fill={`url(#${gAcc})`} opacity="0.92" />
          {/* L2 Main glazed 3D ceramic bowl */}
          <path d="M9.5 22.5 C9.5 32.8 15.8 36.8 24 36.8 C32.2 36.8 38.5 32.8 38.5 22.5 Z" fill={`url(#${gMain})`} />
          {/* L3 AO rim shadow */}
          <ellipse cx="24" cy="22.8" rx="14.6" ry="3.2" fill={pal.lo} opacity="0.32" />
          {/* Thick ceramic rim lip */}
          <ellipse cx="24" cy="21.8" rx="14.5" ry="2.8" fill={`url(#${gMain})`} />
          <ellipse cx="24" cy="21.4" rx="13.2" ry="1.8" fill="#FFFFFF" opacity={pal.glass ? 0.55 : 0.25} />
          {/* L5 Specular crescent */}
          <path d="M13 26.2 C13.6 30.2 16 32.8 19.5 33.8" stroke="#FFFFFF" strokeWidth="2.3" strokeLinecap="round" opacity={pal.glass ? 0.85 : 0.62} />
        </>
      );
      case 'subway': return (
        <>
          <ellipse cx="24.5" cy="40" rx="13" ry="3" fill={pal.shadow} />
          {/* Extruded lower rail chassis */}
          <rect x="11.5" y="12.5" width="25" height="25.5" rx="8.5" fill={`url(#${gSide})`} />
          {/* Main sleek 3D bullet cab */}
          <rect x="11.5" y="9.5" width="25" height="25.5" rx="8.5" fill={`url(#${gMain})`} />
          {/* Recessed glossy windshield */}
          <rect x="14.5" y="14.2" width="19" height="9.2" rx="3.8" fill={themeId === 'xuantian' ? '#0D1C22' : '#193545'} opacity="0.88" />
          <path d="M16.2 16 L24.5 16 L21.2 21.8 L16.2 21.8 Z" fill="#FFFFFF" opacity="0.34" />
          {/* Glowing headlights */}
          <circle cx="17.2" cy="28.6" r="2.5" fill={`url(#${gAcc})`} />
          <circle cx="30.8" cy="28.6" r="2.5" fill={`url(#${gAcc})`} />
          <rect x="21.5" y="27.8" width="5" height="1.8" rx="0.9" fill="#FFFFFF" opacity="0.55" />
          {/* Top specular crescent */}
          <path d="M16.5 11.8 H29.5" stroke="#FFFFFF" strokeWidth="2" strokeLinecap="round" opacity="0.72" />
        </>
      );
      case 'shop': return (
        <>
          <ellipse cx="24.5" cy="40" rx="13.5" ry="3" fill={pal.shadow} />
          {/* Tubular U-handle */}
          <path d="M17.5 17.5 V12.5 C17.5 9.2 20.4 7.2 24 7.2 C27.6 7.2 30.5 9.2 30.5 12.5 V17.5" stroke={`url(#${gAcc})`} strokeWidth="3.6" strokeLinecap="round" fill="none" />
          {/* Right 3D angled gusset */}
          <path d="M33.5 17.5 L38 20.5 L36.5 36.8 L32.2 38.2 Z" fill={`url(#${gSide})`} />
          {/* Front sculpted trapezoid body */}
          <path d="M12.5 17.5 H33.5 L35 36.8 C35 38 34 38.8 32.5 38.8 H13.5 C12 38.8 11 38 11 36.8 Z" fill={`url(#${gMain})`} />
          {/* Handle AO shadow & embossed clasp */}
          <rect x="17.5" y="22.8" width="11" height="6.8" rx="2.8" fill="rgba(0,0,0,0.16)" transform="translate(0,1.2)" />
          <rect x="17.5" y="22.2" width="11" height="6.8" rx="2.8" fill={`url(#${gAcc})`} />
          <path d="M14 20.5 V34" stroke="#FFFFFF" strokeWidth="2.1" strokeLinecap="round" opacity="0.55" />
        </>
      );
      case 'home': return (
        <>
          <ellipse cx="24" cy="40" rx="14" ry="3" fill={pal.shadow} />
          {/* Chimney */}
          <rect x="30.5" y="11" width="5" height="10" rx="1.6" fill={`url(#${gSide})`} />
          {/* House extruded body */}
          <rect x="12.5" y="21.5" width="23" height="16.8" rx="3.8" fill={`url(#${gSide})`} />
          <rect x="12.5" y="20" width="21.5" height="16.8" rx="3.6" fill={`url(#${gMain})`} />
          {/* Roof underside AO shadow */}
          <path d="M8.5 23.2 L24 11.2 L39.5 23.2 L37 25.5 L24 15.2 L11 25.5 Z" fill="rgba(0,0,0,0.22)" />
          {/* Thick pitched 3D roof */}
          <path d="M7.8 21.8 L24 9 L40.2 21.8 C41 22.5 40.5 24 39.2 24 H36.5 L24 14 L11.5 24 H8.8 C7.5 24 7 22.5 7.8 21.8 Z" fill={`url(#${gAcc})`} />
          {/* Glowing arched doorway */}
          <path d="M20 36.8 V28.5 C20 26.4 21.8 24.8 24 24.8 C26.2 24.8 28 26.4 28 28.5 V36.8 Z" fill={themeId === 'xuantian' ? '#FFF4CE' : '#FFF8E8'} opacity="0.92" />
          <path d="M14.5 16.5 L23.5 10.2" stroke="#FFFFFF" strokeWidth="1.9" strokeLinecap="round" opacity="0.65" />
        </>
      );
      case 'edu': return (
        <>
          <ellipse cx="24.5" cy="40" rx="13.5" ry="3" fill={pal.shadow} />
          {/* Extruded white page stack */}
          <rect x="12" y="13.5" width="25" height="24.5" rx="4" fill="#F4EFE4" />
          <path d="M15 33.8 H35 M15 36 H34.5" stroke="#CFC6B4" strokeWidth="1.3" strokeLinecap="round" />
          {/* Book spine thickness */}
          <rect x="10.5" y="10" width="7" height="27.5" rx="3" fill={`url(#${gSide})`} />
          {/* Front tilted hardcover */}
          <rect x="12.5" y="9.5" width="24" height="23.5" rx="4" fill={`url(#${gMain})`} />
          {/* Protruding bookmark ribbon */}
          <path d="M27.5 29.5 H33 V39.5 L30.2 37.2 L27.5 39.5 Z" fill={`url(#${gAcc})`} />
          {/* Embossed title plate */}
          <rect x="17.5" y="15" width="13.5" height="4.2" rx="1.8" fill="#FFFFFF" opacity="0.45" />
          <path d="M15 12.2 V29" stroke="#FFFFFF" strokeWidth="1.9" strokeLinecap="round" opacity="0.52" />
        </>
      );
      case 'sub': return (
        <>
          <ellipse cx="24" cy="40" rx="12" ry="2.8" fill={pal.shadow} />
          {/* Tilted metallic orbital ring back */}
          <ellipse cx="24" cy="25" rx="16.5" ry="5.5" transform="rotate(-22 24 25)" fill="none" stroke={`url(#${gAcc})`} strokeWidth="2.8" opacity="0.72" />
          {/* 3D 4-faceted crystal prism */}
          <polygon points="24,7.5 34.5,24 24,38.5 13.5,24" fill={`url(#${gSide})`} />
          <polygon points="24,7.5 24,38.5 13.5,24" fill={`url(#${gMain})`} />
          <polygon points="24,7.5 34.5,24 24,22" fill="#FFFFFF" opacity={pal.glass ? 0.62 : 0.36} />
          {/* Front ring arc */}
          <path d="M10.5 31.2 C16 33.6 31.5 27.6 37.8 20.5" fill="none" stroke={`url(#${gAcc})`} strokeWidth="3" strokeLinecap="round" />
          <circle cx="20.5" cy="18" r="1.8" fill="#FFFFFF" opacity="0.88" />
        </>
      );
      case 'health': return (
        <>
          <ellipse cx="24" cy="40" rx="13.5" ry="3" fill={pal.shadow} />
          {/* Handle */}
          <path d="M18.5 14.5 V11.5 C18.5 9.8 19.8 8.8 21.5 8.8 H26.5 C28.2 8.8 29.5 9.8 29.5 11.5 V14.5" stroke={`url(#${gSide})`} strokeWidth="3.2" fill="none" />
          {/* Extruded medical kit case */}
          <rect x="9.5" y="15.5" width="29" height="22.5" rx="6.5" fill={`url(#${gSide})`} />
          <rect x="9.5" y="13.5" width="29" height="22" rx="6.5" fill={`url(#${gMain})`} />
          {/* Raised beveled 3D plus cross */}
          <path d="M21.2 18.2 H26.8 V22.2 H30.8 V27.8 H26.8 V31.8 H21.2 V27.8 H17.2 V22.2 H21.2 Z" fill="rgba(0,0,0,0.18)" transform="translate(0,1.4)" />
          <path d="M21.2 17.8 H26.8 V21.8 H30.8 V27.4 H26.8 V31.4 H21.2 V27.4 H17.2 V21.8 H21.2 Z" fill={`url(#${gAcc})`} />
          <path d="M14 16.2 H28" stroke="#FFFFFF" strokeWidth="2" strokeLinecap="round" opacity="0.62" />
        </>
      );
      case 'gift': return (
        <>
          <ellipse cx="24" cy="40" rx="13.5" ry="3" fill={pal.shadow} />
          {/* Box lower body */}
          <rect x="11.5" y="21.5" width="25" height="16.5" rx="3.8" fill={`url(#${gMain})`} />
          {/* AO strip under lid */}
          <rect x="11.5" y="21.5" width="25" height="3.2" fill="rgba(0,0,0,0.20)" />
          {/* Overhanging 3D lid */}
          <rect x="9.5" y="14.8" width="29" height="7.4" rx="3" fill={`url(#${gMain})`} />
          <rect x="9.5" y="14.8" width="29" height="2.6" rx="2" fill="#FFFFFF" opacity="0.32" />
          {/* Glossy vertical ribbon */}
          <rect x="21.2" y="14.8" width="5.6" height="23.2" fill={`url(#${gAcc})`} />
          {/* Sculpted 2-loop bow */}
          <ellipse cx="19" cy="12" rx="5.2" ry="3.4" transform="rotate(-20 19 12)" fill={`url(#${gAcc})`} />
          <ellipse cx="29" cy="12" rx="5.2" ry="3.4" transform="rotate(20 29 12)" fill={`url(#${gAcc})`} />
          <circle cx="24" cy="13.2" r="2.6" fill={`url(#${gAcc})`} />
        </>
      );
      case 'charity': return (
        <>
          <ellipse cx="24" cy="40" rx="12" ry="2.8" fill={pal.shadow} />
          {/* Extruded lower thickness */}
          <path d="M24 38.5 C24 38.5 9.5 30 9.5 19.8 C9.5 14.5 13.6 10.8 18.4 10.8 C21.2 10.8 23.1 12.2 24 13.8 C24.9 12.2 26.8 10.8 29.6 10.8 C34.4 10.8 38.5 14.5 38.5 19.8 C38.5 30 24 38.5 24 38.5 Z" fill={`url(#${gSide})`} />
          {/* Plump 3D heart cushion */}
          <path d="M24 36.2 C24 36.2 9.8 28 9.8 18.4 C9.8 13.4 13.8 9.8 18.5 9.8 C21.2 9.8 23.1 11.2 24 12.8 C24.9 11.2 26.8 9.8 29.5 9.8 C34.2 9.8 38.2 13.4 38.2 18.4 C38.2 28 24 36.2 24 36.2 Z" fill={`url(#${gMain})`} />
          {/* Inner sculpted leaf / warm core */}
          <path d="M24 27.5 C21 24.5 21 19.8 24 17.2 C27 19.8 27 24.5 24 27.5 Z" fill={`url(#${gAcc})`} />
          <path d="M14 15.5 C15 13.5 17 12.5 19 12.8" stroke="#FFFFFF" strokeWidth="2.3" strokeLinecap="round" opacity="0.72" />
        </>
      );
      case 'income': return (
        <>
          <ellipse cx="24" cy="40" rx="13.5" ry="3" fill={pal.shadow} />
          {/* Bottom coin stack */}
          <ellipse cx="24" cy="34.5" rx="13" ry="5" fill={`url(#${gSide})`} />
          <ellipse cx="24" cy="31.5" rx="13" ry="5" fill={`url(#${gMain})`} />
          {/* Middle coin */}
          <ellipse cx="24" cy="27" rx="13" ry="5" fill={`url(#${gSide})`} />
          <ellipse cx="24" cy="24" rx="13" ry="5" fill={`url(#${gMain})`} />
          {/* Top bright coin */}
          <ellipse cx="24" cy="18.8" rx="13" ry="5.2" fill={`url(#${gSide})`} />
          <ellipse cx="24" cy="16" rx="13" ry="5" fill={`url(#${gAcc})`} />
          <ellipse cx="24" cy="15.8" rx="8.5" ry="2.8" fill="none" stroke="#FFFFFF" strokeWidth="1.4" opacity="0.65" />
        </>
      );
      case 'transfer': return (
        <>
          <ellipse cx="24" cy="40" rx="13" ry="2.8" fill={pal.shadow} />
          {/* 3D circular pill disc */}
          <circle cx="24" cy="25" r="14.5" fill={`url(#${gSide})`} />
          <circle cx="24" cy="23" r="14.5" fill={`url(#${gMain})`} />
          {/* Dual sculpted arrows */}
          <path d="M15.5 20 H30.5 L27 16.5" stroke="#FFFFFF" strokeWidth="2.8" strokeLinecap="round" strokeLinejoin="round" fill="none" />
          <path d="M32.5 26.5 H17.5 L21 30" stroke={`url(#${gAcc})`} strokeWidth="2.8" strokeLinecap="round" strokeLinejoin="round" fill="none" />
          <path d="M15 13 C18 10.6 22 9.8 26 10.4" stroke="#FFFFFF" strokeWidth="1.9" strokeLinecap="round" opacity="0.65" />
        </>
      );
      case 'bolt': return (
        <>
          <ellipse cx="24" cy="40" rx="12" ry="2.8" fill={pal.shadow} />
          <path d="M24 8.5 L37.5 13.5 V24.5 C37.5 32.2 31.8 37.2 24 39.8 C16.2 37.2 10.5 32.2 10.5 24.5 V13.5 Z" fill={`url(#${gSide})`} />
          <path d="M24 7.5 L36.5 12.2 V23 C36.5 30.2 31.2 35 24 37.5 C16.8 35 11.5 30.2 11.5 23 V12.2 Z" fill={`url(#${gMain})`} />
          <polygon points="25.5,13 18.5,24.2 24,24.2 22.5,32.5 29.8,21 24.2,21" fill={`url(#${gAcc})`} />
          <path d="M14.5 14 L23 10.5" stroke="#FFFFFF" strokeWidth="1.8" strokeLinecap="round" opacity="0.62" />
        </>
      );
      case 'aiChip': return (
        <>
          <ellipse cx="24" cy="40" rx="13" ry="2.8" fill={pal.shadow} />
          {/* Metallic corner pins */}
          <rect x="8.5" y="17.5" width="31" height="3.2" rx="1.5" fill={`url(#${gAcc})`} />
          <rect x="8.5" y="25.5" width="31" height="3.2" rx="1.5" fill={`url(#${gAcc})`} />
          <rect x="17.5" y="8.5" width="3.2" height="31" rx="1.5" fill={`url(#${gAcc})`} />
          <rect x="25.5" y="8.5" width="3.2" height="31" rx="1.5" fill={`url(#${gAcc})`} />
          {/* Extruded processor die */}
          <rect x="12.5" y="13.5" width="23" height="23" rx="6" fill={`url(#${gSide})`} />
          <rect x="12.5" y="11.5" width="23" height="23" rx="6" fill={`url(#${gMain})`} />
          {/* Glowing core lens */}
          <circle cx="24" cy="23" r="5.6" fill="#FFFFFF" opacity="0.24" />
          <path d="M24 18 L25.8 21.8 L29.5 23 L25.8 24.2 L24 28 L22.2 24.2 L18.5 23 L22.2 21.8 Z" fill="#FFFFFF" />
        </>
      );
      case 'chats3d': return (
        <>
          <ellipse cx="24" cy="40" rx="15" ry="2.3" fill={pal.shadow}/>
          <path d="M14 22Q14 17 20 17H35Q41 17 41 23V31Q41 36 36 36V41L29 36H20Q14 36 14 31Z" fill={'url(#'+gAcc+')'}/>
          <path d="M6 18Q6 10 14 10H26Q34 10 34 18V24Q34 31 26 31H18L10 37V30Q6 28 6 24Z" fill={'url(#'+gSide+')'}/>
          <rect x="6" y="8" width="28" height="20" rx="8" fill={'url(#'+gMain+')'}/>
          <path d="M10 14Q11 10 17 10" stroke="white" opacity=".54" strokeWidth="1.6" strokeLinecap="round" fill="none"/>
          {[13,20,27].map(x=><circle key={x} cx={x} cy="18" r="2" fill="white"/>)}
        </>
      );
      case 'mic3d': return (
        <>
          <ellipse cx="24" cy="40" rx="10" ry="2.5" fill={pal.shadow} />
          <rect x="17" y="34.5" width="14" height="4" rx="2" fill={`url(#${gSide})`} />
          <rect x="22.4" y="29" width="3.2" height="6.5" fill={`url(#${gSide})`} />
          <path d="M14.5 21.5 A9.5 9.5 0 0 0 33.5 21.5" stroke={`url(#${gAcc})`} strokeWidth="3.2" strokeLinecap="round" fill="none" />
          <rect x="17.5" y="9" width="13" height="18.5" rx="6.5" fill={`url(#${gMain})`} />
          <path d="M20.5 14 H27.5 M20.5 17.5 H27.5" stroke="#FFFFFF" strokeWidth="1.6" strokeLinecap="round" opacity="0.58" />
          <path d="M20.5 11.5 V19" stroke="#FFFFFF" strokeWidth="1.8" strokeLinecap="round" opacity="0.65" />
        </>
      );
      case 'theme3d': return (
        <>
          <ellipse cx="24" cy="40" rx="13.5" ry="2.8" fill={pal.shadow} />
          <rect x="11" y="12.5" width="14" height="22" rx="4" transform="rotate(-14 18 23.5)" fill={`url(#${gSide})`} />
          <rect x="23" y="12.5" width="14" height="22" rx="4" transform="rotate(14 30 23.5)" fill={`url(#${gAcc})`} />
          <rect x="17" y="10.5" width="14" height="24" rx="4.2" fill={`url(#${gMain})`} />
          <circle cx="24" cy="28.5" r="2.4" fill="#FFFFFF" opacity="0.85" />
          <path d="M19.5 13.5 V24" stroke="#FFFFFF" strokeWidth="1.8" strokeLinecap="round" opacity="0.55" />
        </>
      );
      case 'ledger3d': return (
        <>
          <ellipse cx="24.5" cy="40" rx="13" ry="2.8" fill={pal.shadow} />
          {/* Cream stacked pages */}
          <rect x="14" y="11" width="23" height="26.5" rx="3.5" fill="#F5EFE2" />
          {/* Extruded spine */}
          <rect x="11" y="9.5" width="6.5" height="28.5" rx="2.5" fill={`url(#${gSide})`} />
          {/* Hardcover front */}
          <rect x="14" y="9.5" width="21" height="26.5" rx="3.2" fill={`url(#${gMain})`} />
          {/* Embossed gold/cinnabar badge */}
          <rect x="19" y="15.5" width="11" height="7" rx="2" fill={`url(#${gAcc})`} />
          <path d="M16.2 12 V33.5" stroke="#FFFFFF" strokeWidth="1.6" strokeLinecap="round" opacity="0.48" />
        </>
      );
      case 'wallet3d': return (
        <>
          <ellipse cx="24" cy="40" rx="14" ry="3" fill={pal.shadow} />
          {/* Protruding embossed card */}
          <rect x="14" y="10" width="21" height="13" rx="3.2" transform="rotate(-6 24 16)" fill={`url(#${gAcc})`} />
          {/* Extruded wallet sleeve */}
          <rect x="9.5" y="17.5" width="29" height="20" rx="5.5" fill={`url(#${gSide})`} />
          <rect x="9.5" y="15.8" width="29" height="19.5" rx="5.5" fill={`url(#${gMain})`} />
          {/* Clasp tab */}
          <rect x="27.5" y="22.5" width="11.5" height="6.8" rx="3.4" fill={`url(#${gAcc})`} />
          <circle cx="31.2" cy="25.9" r="1.5" fill="#FFFFFF" />
          <path d="M13.5 18.5 H25" stroke="#FFFFFF" strokeWidth="1.9" strokeLinecap="round" opacity="0.58" />
        </>
      );
      case 'people3d': return (
        <>
          <ellipse cx="24" cy="39" rx="16" ry="3" fill={pal.shadow} />
          <circle cx="32" cy="17" r="6" fill={`url(#${gAcc})`} />
          <path d="M23 34Q23 25 32 25T41 34Q41 37 38 37H26Q23 37 23 34" fill={`url(#${gAcc})`} />
          <circle cx="18" cy="15" r="8" fill={`url(#${gMain})`} />
          <path d="M6 35Q6 25 18 25T30 35Q30 39 26 39H10Q6 39 6 35" fill={`url(#${gMain})`} />
          <path d="M13 14Q14 11 17 11M10 32Q11 29 15 29" stroke="white" opacity=".6" strokeWidth="2" strokeLinecap="round" fill="none" />
        </>
      );
      case 'import3d': return (
        <>
          <ellipse cx="24" cy="40" rx="16" ry="3" fill={pal.shadow} />
          <rect x="7" y="25" width="34" height="14" rx="5" fill={`url(#${gMain})`} />
          <rect x="11" y="28" width="26" height="5" rx="2.5" fill={pal.lo} />
          <path d="M20 7H28V19H35L24 30 13 19H20Z" fill={`url(#${gAcc})`} stroke={pal.accLo} strokeLinejoin="round" />
          <path d="M22 10V19" stroke="white" opacity=".6" strokeWidth="2" strokeLinecap="round" />
        </>
      );
      case 'cloud3d': return (
        <>
          <ellipse cx="24" cy="40" rx="13.5" ry="2.8" fill={pal.shadow} />
          <path d="M14.5 34 H34.5 C38 34 40.5 31.4 40.5 28 C40.5 24.9 38.2 22.4 35.2 22 C34.5 15.8 29.4 11.5 23.2 11.5 C17.6 11.5 13 15.4 12 20.8 C9.2 21.6 7.5 24.2 7.5 27.2 C7.5 31 10.6 34 14.5 34 Z" fill={`url(#${gSide})`} transform="translate(0,1.6)" />
          <path d="M14.5 32.5 H34.5 C38 32.5 40.5 29.9 40.5 26.5 C40.5 23.4 38.2 20.9 35.2 20.5 C34.5 14.3 29.4 10 23.2 10 C17.6 10 13 13.9 12 19.3 C9.2 20.1 7.5 22.7 7.5 25.7 C7.5 29.5 10.6 32.5 14.5 32.5 Z" fill={`url(#${gMain})`} />
          <path d="M24 27.5 V18.5 M20.5 22 L24 18.5 L27.5 22" stroke={`url(#${gAcc})`} strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" fill="none" />
          <path d="M16.5 14.8 C18.5 12.8 21.2 12 24 12.4" stroke="#FFFFFF" strokeWidth="2" strokeLinecap="round" opacity="0.72" />
        </>
      );
      case 'shield3d': return (
        <>
          <ellipse cx="24" cy="40" rx="11.5" ry="2.6" fill={pal.shadow} />
          <path d="M24 8.5 L37.5 13.5 V24.5 C37.5 32.2 31.8 37.2 24 39.8 C16.2 37.2 10.5 32.2 10.5 24.5 V13.5 Z" fill={`url(#${gSide})`} />
          <path d="M24 7.5 L36.5 12.2 V23 C36.5 30.2 31.2 35 24 37.5 C16.8 35 11.5 30.2 11.5 23 V12.2 Z" fill={`url(#${gMain})`} />
          {/* Raised metallic padlock */}
          <path d="M20.5 21.5 V18.8 C20.5 16.9 22 15.5 24 15.5 C26 15.5 27.5 16.9 27.5 18.8 V21.5" stroke={`url(#${gAcc})`} strokeWidth="2.4" fill="none" />
          <rect x="18.5" y="21" width="11" height="8.5" rx="2.4" fill={`url(#${gAcc})`} />
          <circle cx="24" cy="25" r="1.4" fill={pal.lo} />
        </>
      );
      default: return (
        <>
          <ellipse cx="24" cy="40" rx="13" ry="2.8" fill={pal.shadow} />
          <rect x="10.5" y="21" width="13.5" height="13.5" rx="3.8" fill={`url(#${gMain})`} />
          <rect x="24" y="21" width="13.5" height="13.5" rx="3.8" fill={`url(#${gSide})`} />
          <rect x="17.2" y="10.5" width="13.5" height="13.5" rx="3.8" fill={`url(#${gAcc})`} />
          <path d="M20 13.2 H27.5" stroke="#FFFFFF" strokeWidth="1.9" strokeLinecap="round" opacity="0.65" />
        </>
      );
    }
  };

  return (
    <div data-icon={name} aria-hidden="true" style={wrapStyle}>
      <svg width={Math.round(size * 0.86)} height={Math.round(size * 0.86)} viewBox="0 0 48 48" style={{ display: 'block', overflow: 'visible' }}>
        <defs>
          <radialGradient id={gMain} cx="30%" cy="24%" r="78%">
            <stop offset="0%" stopColor={pal.hi} stopOpacity={pal.glass ? 0.95 : 1} />
            <stop offset="56%" stopColor={pal.mid} stopOpacity={pal.glass ? 0.86 : 1} />
            <stop offset="100%" stopColor={pal.lo} stopOpacity={pal.glass ? 0.92 : 1} />
          </radialGradient>
          <linearGradient id={gSide} x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor={pal.mid} />
            <stop offset="100%" stopColor={pal.lo} />
          </linearGradient>
          <linearGradient id={gAcc} x1="15%" y1="10%" x2="85%" y2="90%">
            <stop offset="0%" stopColor={pal.acc} />
            <stop offset="100%" stopColor={pal.accLo} />
          </linearGradient>
          <linearGradient id={gSpec} x1="0%" y1="0%" x2="0%" y2="100%">
            <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.9" />
            <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
          </linearGradient>
        </defs>
        {art ? <Miniature art={art} pal={pal} main={gMain} accent={gAcc} spec={gSpec} /> : renderObject()}
      </svg>
    </div>
  );
}

/* ================================================================
   4. MINI 3D HARDCOVER LEDGER COVER (账本 3D 硬壳书脊封面)
================================================================ */
function LedgerCover3D({ ledger, themeId, width = 46, height = 56 }) {
  const isGlass = themeId === 'qingbi';
  const isStar = themeId === 'xuantian';
  const isScroll = themeId === 'sujian';

  let coverBg = `linear-gradient(145deg, ${ledger.color}DD, ${ledger.color})`;
  let spineBg = ledger.color;
  let border = '1px solid rgba(255,255,255,0.38)';
  let shadow = '0 5px 12px rgba(20,50,42,0.20)';

  if (isStar) {
    coverBg = 'linear-gradient(145deg, #21363E, #0F1C22)';
    spineBg = '#0A1317';
    border = '1px solid rgba(223,192,128,0.45)';
    shadow = '0 6px 14px rgba(0,0,0,0.55)';
  } else if (isScroll) {
    coverBg = ledger.isDefault
      ? 'linear-gradient(155deg, #C64637, #9A2D22)'
      : 'linear-gradient(155deg, #383F3A, #222724)';
    spineBg = ledger.isDefault ? '#7C2018' : '#181C19';
    border = '1px solid rgba(255,248,235,0.22)';
    shadow = '2px 3px 0 rgba(40,34,24,0.18)';
  } else if (isGlass) {
    coverBg = ledger.isDefault
      ? 'linear-gradient(145deg, rgba(13,138,156,0.88), rgba(36,155,224,0.86))'
      : 'linear-gradient(145deg, rgba(255,255,255,0.82), rgba(190,235,245,0.72))';
    spineBg = ledger.isDefault ? '#096A7A' : 'rgba(13,133,150,0.34)';
    border = '1px solid rgba(255,255,255,0.92)';
    shadow = '0 6px 14px rgba(13,133,150,0.22)';
  }

  return (
    <div data-cover={ledger.id} style={{ width: width + 4, height, position: 'relative', flexShrink: 0 }}>
      {/* Right-edge cream stacked pages */}
      <div style={{
        position: 'absolute', right: 0, top: 3, bottom: 3, width: 5, borderRadius: '0 3px 3px 0',
        background: 'repeating-linear-gradient(90deg, #F6F0E4 0px, #F6F0E4 1px, #DDD4C2 1px, #DDD4C2 2px)',
        boxShadow: '1px 1px 3px rgba(0,0,0,0.12)',
      }} />
      {/* Hardcover front */}
      <div style={{
        position: 'absolute', left: 0, top: 0, bottom: 0, width,
        borderRadius: isScroll ? '3px 5px 5px 3px' : '4px 8px 8px 4px',
        background: coverBg, border, boxShadow: shadow, overflow: 'hidden',
        display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center',
      }}>
        {/* Left recessed spine groove */}
        <div style={{
          position: 'absolute', left: 0, top: 0, bottom: 0, width: 7,
          background: spineBg, borderRight: '1px solid rgba(255,255,255,0.22)',
        }} />
        {/* Thread-bound stitch marks for sujian */}
        {isScroll && (
          <div style={{ position: 'absolute', left: 2, top: 8, bottom: 8, width: 3, display: 'flex', flexDirection: 'column', justifyContent: 'space-between' }}>
            {[0,1,2,3].map(i => <span key={i} style={{ width: 4, height: 1.5, background: '#EAE2D0', opacity: 0.7 }} />)}
          </div>
        )}
        {/* Top-left sheen */}
        <div style={{
          position: 'absolute', inset: 0, pointerEvents: 'none',
          background: 'linear-gradient(135deg, rgba(255,255,255,0.28) 0%, rgba(255,255,255,0) 48%)',
        }} />
        <div style={{ marginLeft: 5, transform: 'scale(0.76)' }}>
          <Icon3D name={ledger.icon} themeId={themeId} size={30} active={ledger.isDefault} />
        </div>
      </div>
    </div>
  );
}

/* ================================================================
   5. OFFICIAL AI PROVIDER LOGOS
================================================================ */
function ProviderLogo({ id, size = 24 }) {
  const src = AI_LOGOS[id] || AI_LOGOS.deepseek;
  const needLightBg = id === 'openai' || id === 'kimi';
  return (
    <div style={{
      width: size, height: size, borderRadius: Math.round(size * 0.28),
      background: needLightBg ? '#FFFFFF' : 'transparent',
      display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
      padding: needLightBg ? 2 : 0, flexShrink: 0,
      boxShadow: needLightBg ? '0 1px 3px rgba(0,0,0,0.12)' : 'none',
    }}>
      <img src={src} alt={id} style={{ width: '100%', height: '100%', objectFit: 'contain', display: 'block' }} />
    </div>
  );
}

/* ================================================================
   6. STRICT 4-ROLE THEME PALETTES (Zero Color Clashes)
================================================================ */
const THEMES = {
  yunxiu: {
    id: 'yunxiu', name: '云岫玉露', subtitle: '青铜方孔钱 · 双层玉弧',
    dark: false, glass: false, scroll: false,
    canvas: '#EFF6F3',
    backdropCss: 'radial-gradient(circle at 12% 4%, rgba(168,224,205,0.44), transparent 44%), radial-gradient(circle at 90% 10%, rgba(232,216,178,0.34), transparent 42%), linear-gradient(180deg, #EAF5F1 0%, #F4FAF7 56%, #EBF4F0 100%)',
    surface: 'rgba(250,253,252,0.94)', surfaceSolid: '#FAFDFC', surfaceSoft: '#E3F0EB',
    primary: '#1F6959', onPrimary: '#FFFFFF', primarySoft: '#D7EDE7',
    primaryGrad: 'linear-gradient(135deg, #1F6959, #134F45)',
    userBubbleBg: 'linear-gradient(135deg, #1F6959, #134F45)', userBubbleText: '#FFFFFF', userBubbleBorder: 'none',
    highlight: '#B8924B',
    expense: '#AE3830', income: '#1A6B54', excluded: '#4E645F',
    text: '#152925', textSub: '#425E57', textMute: '#5F7B73',
    placeholder: 'rgba(66,94,87,0.62)',
    border: 'rgba(31,105,89,0.14)', borderStrong: 'rgba(31,105,89,0.24)',
    btnSecBg: '#EDF6F2', btnSecBorder: 'rgba(31,105,89,0.22)', btnSecText: '#234F44',
    cardRadius: 20, innerRadius: 14,
    cardShadow: '0 6px 20px rgba(24,62,53,0.06), inset 0 1px 0 rgba(255,255,255,0.88)',
    heroBg: 'linear-gradient(142deg, #134F45 0%, #206857 100%)', heroText: '#FFFFFF',
    navBg: 'rgba(250,253,252,0.96)', navBorder: 'rgba(31,105,89,0.12)',
    chartColors: ['#1F6959', '#41648B', '#906D2F', '#AE3830', '#607D75'],
  },
  xuantian: {
    id: 'xuantian', name: '玄天星象', subtitle: '黑曜鎏金 3D · 浑天星仪 · 星轨终端流',
    dark: true, glass: false, scroll: false,
    canvas: '#081115',
    backdropCss: 'radial-gradient(circle at 82% 8%, rgba(223,192,128,0.14), transparent 40%), radial-gradient(circle at 18% 22%, rgba(42,92,98,0.22), transparent 46%), linear-gradient(180deg, #071014 0%, #0C181E 54%, #081216 100%)',
    surface: 'rgba(17,30,36,0.95)', surfaceSolid: '#111E24', surfaceSoft: '#172830',
    primary: '#DFC080', onPrimary: '#141008', primarySoft: 'rgba(223,192,128,0.15)',
    primaryGrad: 'linear-gradient(135deg, #EAD096, #C9A45A)',
    userBubbleBg: 'linear-gradient(135deg, #1C3038, #132229)', userBubbleText: '#F4EFE4', userBubbleBorder: '1px solid rgba(223,192,128,0.44)',
    highlight: '#DFC080',
    expense: '#EA8478', income: '#6DB8A6', excluded: '#9BB4B2',
    text: '#F1F3EE', textSub: '#B8CCC9', textMute: '#96AEAB',
    placeholder: 'rgba(241,243,238,0.52)',
    border: 'rgba(223,192,128,0.16)', borderStrong: 'rgba(223,192,128,0.34)',
    btnSecBg: '#15252C', btnSecBorder: 'rgba(223,192,128,0.30)', btnSecText: '#DFC080',
    cardRadius: 18, innerRadius: 12,
    cardShadow: '0 8px 24px rgba(0,0,0,0.42), inset 0 1px 0 rgba(255,244,210,0.08)',
    heroBg: 'linear-gradient(145deg, #162830 0%, #0D191F 100%)', heroText: '#F1F3EE',
    navBg: 'rgba(11,21,26,0.96)', navBorder: 'rgba(223,192,128,0.18)',
    chartColors: ['#DFC080', '#6DB8A6', '#7FAEE0', '#EA8478', '#8EA8A3'],
  },
  sujian: {
    id: 'sujian', name: '素笺道卷', subtitle: '五龙玉玺 · 金镶一角',
    dark: false, glass: false, scroll: true,
    canvas: '#F5EFE2',
    backdropCss: 'linear-gradient(180deg, #F6F0E3 0%, #F1E9D8 100%)',
    surface: '#FBF8F0', surfaceSolid: '#FBF8F0', surfaceSoft: '#EDE5D4',
    primary: '#242A26', onPrimary: '#FAF7F0', primarySoft: '#E8E0CE',
    primaryGrad: 'linear-gradient(180deg, #2D342F, #1F2521)',
    userBubbleBg: '#242A26', userBubbleText: '#FAF7F0', userBubbleBorder: 'none',
    highlight: '#A8362A',
    expense: '#A8362A', income: '#316254', excluded: '#575E58',
    text: '#1E231F', textSub: '#505751', textMute: '#575E58',
    placeholder: 'rgba(80,87,81,0.60)',
    border: '#D6CCB7', borderStrong: '#BFAF93',
    btnSecBg: '#F2ECE0', btnSecBorder: '#C5B9A0', btnSecText: '#242A26',
    cardRadius: 8, innerRadius: 6,
    cardShadow: 'none',
    heroBg: '#FBF8F0', heroText: '#1E231F',
    navBg: '#F7F1E4', navBorder: '#D6CCB7',
    chartColors: ['#242A26', '#A8362A', '#316254', '#89652B', '#67746D'],
  },
  qingbi: {
    id: 'qingbi', name: '青碧琉璃', subtitle: '琉璃星芒 · 流光拖尾',
    dark: false, glass: true, scroll: false,
    canvas: '#E2F4F8',
    backdropCss: 'linear-gradient(168deg, #C2ECEB 0%, #D6EEFA 48%, #E6F2FF 100%)',
    surface: 'rgba(255,255,255,0.68)', surfaceSolid: 'rgba(255,255,255,0.84)', surfaceSoft: 'rgba(255,255,255,0.46)',
    primary: '#0B7080', secondary: '#0E639B', onPrimary: '#FFFFFF', primarySoft: 'rgba(11,112,128,0.14)',
    primaryGrad: 'linear-gradient(135deg, #0B7080 0%, #0E639B 100%)',
    userBubbleBg: 'linear-gradient(135deg, #0B7080, #0E639B)', userBubbleText: '#FFFFFF', userBubbleBorder: '1px solid rgba(255,255,255,0.48)',
    highlight: '#249BE0',
    expense: '#B22A38', income: '#07675E', excluded: '#476367',
    text: '#082930', textSub: '#1E4852', textMute: '#36606A',
    placeholder: 'rgba(30,72,82,0.62)',
    border: 'rgba(255,255,255,0.90)', borderStrong: 'rgba(11,112,128,0.26)',
    btnSecBg: 'rgba(255,255,255,0.78)', btnSecBorder: 'rgba(11,112,128,0.22)', btnSecText: '#083740',
    cardRadius: 24, innerRadius: 16,
    cardShadow: '0 10px 28px rgba(10,104,126,0.14), inset 0 1.5px 1.5px rgba(255,255,255,0.96)',
    heroBg: 'linear-gradient(138deg, #085967 0%, #1264A0 100%)', heroText: '#FFFFFF',
    navBg: 'rgba(255,255,255,0.72)', navBorder: 'rgba(255,255,255,0.96)',
    chartColors: ['#0B7080', '#126EA5', '#07675E', '#B22A38', '#477780'],
  },
};

/* ================================================================
   7. REALISTIC DATA MODEL (40 Ledgers + 63 Accounts + 45 People + L2 Categories)
================================================================ */
const INITIAL_LEDGERS = [
  // 正在使用
  { id: 'l1', name: '2026实习', icon: 'ledger3d', color: '#1F6959', isDefault: true, enabledForBookkeeping: true, count: 428, monthExp: 2468.70, totalExp: 18420.50, period: '2026 · 在用' },
  { id: 'l2', name: '日常账本', icon: 'home', color: '#3B78B2', isDefault: false, enabledForBookkeeping: true, count: 3120, monthExp: 912.40, totalExp: 64210.00, period: '长期 · 在用' },
  { id: 'l3', name: '毕业旅行', icon: 'subway', color: '#CE8C38', isDefault: false, enabledForBookkeeping: true, count: 64, monthExp: 1280.00, totalExp: 4860.00, period: '专项 · 在用' },
  { id: 'l4', name: '合租水电', icon: 'bolt', color: '#D45A50', isDefault: false, enabledForBookkeeping: true, count: 142, monthExp: 345.00, totalExp: 9240.00, period: '合租 · 在用' },
  // 历史账本
  { id: 'h1', name: '2025研二上', icon: 'edu', color: '#5265B8', isDefault: false, enabledForBookkeeping: false, count: 1184, monthExp: 0, totalExp: 21450.80, period: '2025.09–2026.01' },
  { id: 'h2', name: '2025研一下', icon: 'edu', color: '#458786', isDefault: false, enabledForBookkeeping: false, count: 1096, monthExp: 0, totalExp: 19320.40, period: '2025.02–2025.08' },
  { id: 'h3', name: '2024秋招季', icon: 'subway', color: '#B8924B', isDefault: false, enabledForBookkeeping: false, count: 528, monthExp: 0, totalExp: 11240.00, period: '2024.08–2024.12' },
  { id: 'h4', name: '2024暑期实习', icon: 'wallet3d', color: '#2D8A74', isDefault: false, enabledForBookkeeping: false, count: 612, monthExp: 0, totalExp: 14680.20, period: '2024.06–2024.08' },
  { id: 'h5', name: '2024研一上', icon: 'edu', color: '#7456C4', isDefault: false, enabledForBookkeeping: false, count: 1245, monthExp: 0, totalExp: 22190.00, period: '2024.01–2024.06' },
  { id: 'h6', name: '2023大四下', icon: 'gift', color: '#D85276', isDefault: false, enabledForBookkeeping: false, count: 980, monthExp: 0, totalExp: 17840.50, period: '2023.02–2023.07' },
  { id: 'h7', name: '2023云南行', icon: 'subway', color: '#3B8A76', isDefault: false, enabledForBookkeeping: false, count: 118, monthExp: 0, totalExp: 6420.00, period: '2023.05' },
  { id: 'h8', name: '2022大三学年', icon: 'ledger3d', color: '#5A7898', isDefault: false, enabledForBookkeeping: false, count: 1840, monthExp: 0, totalExp: 31200.00, period: '2022–2023' },
];

const CATEGORIES = {
  expense: [
    { id: 'food', name: '餐饮食品', icon: 'food', subs: ['饮品', '饭店', '外卖', '买菜', '零食水果'] },
    { id: 'subway', name: '交通出行', icon: 'subway', subs: ['公交地铁', '打车', '火车高铁', '单车', '机票'] },
    { id: 'shop', name: '日用购物', icon: 'shop', subs: ['日用品', '服饰鞋包', '个护美妆', '数码配件', '快递'] },
    { id: 'home', name: '居家水电', icon: 'home', subs: ['房租', '水电燃气', '话费宽带', '物业清洁'] },
    { id: 'edu', name: '教育成长', icon: 'edu', subs: ['书籍', '课程考试', '文具打印', '会员资料'] },
    { id: 'sub', name: '订阅数码', icon: 'sub', subs: ['AI 工具', '云存储', '影音会员', '软件买断'] },
    { id: 'health', name: '医疗健康', icon: 'health', subs: ['买药', '挂号诊疗', '体检', '运动健身'] },
    { id: 'gift', name: '人情往来', icon: 'gift', subs: ['请客聚餐', '礼物红包', '孝敬家人', '随礼'] },
    { id: 'charity', name: '公益捐赠', icon: 'charity', subs: ['月捐', '公益项目', '助学'] },
    { id: 'other', name: '其他支出', icon: 'other', subs: ['手续费', '临时支出', '待分类'] },
  ],
  income: [
    { id: 'salary', name: '工资薪金', icon: 'income', subs: ['月薪', '实习补贴', '绩效奖金', '年终奖'] },
    { id: 'parttime', name: '兼职副业', icon: 'wallet3d', subs: ['外包项目', '稿费咨询', '二手闲置'] },
    { id: 'family', name: '家庭支持', icon: 'home', subs: ['生活费', '压岁红包', '家人转账'] },
    { id: 'refund', name: '报销退款', icon: 'transfer', subs: ['差旅报销', '垫付回款', '补贴返现'] },
    { id: 'other_in', name: '其他收入', icon: 'gift', subs: ['奖学金', '礼金', '待分类'] },
  ],
  excluded: [
    { id: 'inner_tx', name: '账户互转', icon: 'transfer', subs: ['卡间互转', '零钱提现', '余额宝转入'] },
    { id: 'credit_repay', name: '信用还款', icon: 'wallet3d', subs: ['花呗还款', '信用卡还款', '白条还款'] },
    { id: 'advance', name: '垫付代付', icon: 'gift', subs: ['帮买代付', '聚会垫付', 'AA 回款'] },
    { id: 'wealth_move', name: '理财互转', icon: 'income', subs: ['活期转入', '活期赎回', '定期调仓'] },
    { id: 'loan', name: '借还往来', icon: 'charity', subs: ['借出', '收回借款', '归还借款'] },
  ],
};

const FREQ_ACCOUNTS = [
  { id: 'wx_lqt', name: '微信·零钱通', full: '微信支付-零钱通', group: '微信支付', freq: 3391 },
  { id: 'wx_lq', name: '微信·零钱', full: '微信支付-零钱', group: '微信支付', freq: 3346 },
  { id: 'ali_yeb', name: '支付宝·余额宝', full: '支付宝-余额宝', group: '支付宝', freq: 2267 },
  { id: 'icbc_6218', name: '工行储蓄(6218)', full: '支付宝-工商银行储蓄卡(6218)', group: '储蓄卡', freq: 1810 },
  { id: 'ali_ye', name: '支付宝·余额', full: '支付宝-余额', group: '支付宝', freq: 794 },
];
const ALL_ACCOUNTS = [
  ...FREQ_ACCOUNTS,
  { id: 'cmb_6842', name: '招行储蓄(6842)', full: '招商银行储蓄卡(6842)', group: '储蓄卡', freq: 412 },
  { id: 'ccb_2019', name: '建行储蓄(2019)', full: '建设银行储蓄卡(2019)', group: '储蓄卡', freq: 215 },
  { id: 'huabei', name: '支付宝·花呗', full: '支付宝-花呗', group: '信用账户', freq: 388 },
  { id: 'cmb_cc', name: '招行信用卡(9021)', full: '招商银行信用卡(9021)', group: '信用账户', freq: 274 },
  { id: 'jd_pay', name: '京东白条', full: '京东支付-白条', group: '信用账户', freq: 142 },
  { id: 'cash', name: '现金钱包', full: '现金钱包', group: '现金与校园卡', freq: 96 },
  { id: 'campus', name: '校园一卡通', full: '校园一卡通', group: '现金与校园卡', freq: 168 },
];

const FREQ_PEOPLE = [
  { id: 'none', name: '无', group: '默认' },
  { id: 'mom', name: '妈妈', group: '家庭' },
  { id: 'dad', name: '爸爸', group: '家庭' },
  { id: 'friend_a', name: '朋友A', group: '朋友' },
  { id: 'roommate', name: '室友B', group: '朋友' },
];
const ALL_PEOPLE = [
  ...FREQ_PEOPLE,
  { id: 'sis', name: '姐姐', group: '家庭' },
  { id: 'grandma', name: '外婆', group: '家庭' },
  { id: 'classmate', name: '同学C', group: '朋友' },
  { id: 'colleague', name: '同事D', group: '工作往来' },
  { id: 'mentor', name: '导师组', group: '工作往来' },
  { id: 'landlord', name: '房东', group: '其他人员' },
];

const INITIAL_BILLS = [
  { id: 'b1', day: '12月24日 · 今日', month: '2026年12月', title: '瑞幸咖啡 · 生椰拿铁', catId: 'food', catName: '餐饮食品', sub: '饮品', account: '微信·零钱通', person: '无', ledgerId: 'l1', ledgerName: '2026实习', amount: 28.50, type: 'expense', time: '09:39', source: '无感', note: '早班提神' },
  { id: 'b2', day: '12月24日 · 今日', month: '2026年12月', title: '地铁出行 · 2号线', catId: 'subway', catName: '交通出行', sub: '公交地铁', account: '微信·零钱', person: '无', ledgerId: 'l1', ledgerName: '2026实习', amount: 6.00, type: 'expense', time: '08:42', source: '手动', note: '' },
  { id: 'b3', day: '12月24日 · 今日', month: '2026年12月', title: '盒马鲜生 · 买菜', catId: 'food', catName: '餐饮食品', sub: '买菜', account: '支付宝·余额宝', person: '妈妈', ledgerId: 'l2', ledgerName: '日常账本', amount: 84.20, type: 'expense', time: '07:55', source: '手动', note: '青菜和水果' },
  { id: 'b4', day: '12月23日 · 昨日', month: '2026年12月', title: '海底捞火锅', catId: 'food', catName: '餐饮食品', sub: '饭店', account: '微信·零钱通', person: '朋友A', ledgerId: 'l1', ledgerName: '2026实习', amount: 268.00, type: 'expense', time: '20:18', source: '智记', note: '聚餐' },
  { id: 'b5', day: '12月23日 · 昨日', month: '2026年12月', title: '霸王茶姬 · 伯牙绝弦', catId: 'food', catName: '餐饮食品', sub: '饮品', account: '微信·零钱通', person: '无', ledgerId: 'l1', ledgerName: '2026实习', amount: 34.00, type: 'expense', time: '21:05', source: '智记', note: '两杯' },
  { id: 'b6', day: '12月23日 · 昨日', month: '2026年12月', title: 'AI 工具月度订阅', catId: 'sub', catName: '订阅数码', sub: 'AI 工具', account: '工行储蓄(6218)', person: '无', ledgerId: 'l1', ledgerName: '2026实习', amount: 148.00, type: 'expense', time: '10:00', source: '无感', note: '' },
  { id: 'b7', day: '12月20日 · 历史样例', month: '2026年12月', title: '高铁二等座 · 杭州东', catId: 'subway', catName: '交通出行', sub: '火车高铁', account: '支付宝·余额宝', person: '无', ledgerId: 'l3', ledgerName: '毕业旅行', amount: 186.00, type: 'expense', time: '14:15', source: '手动', note: '往返' },
  { id: 'b8', day: '2025年11月18日', month: '2025年11月', title: '论文打印与装订', catId: 'edu', catName: '教育成长', sub: '文具打印', account: '微信·零钱', person: '无', ledgerId: 'h1', ledgerName: '2025研二上', amount: 42.00, type: 'expense', time: '16:20', source: '历史', note: '开题材料' },
  { id: 'b9', day: '2025年11月14日', month: '2025年11月', title: '导师组聚餐', catId: 'food', catName: '餐饮食品', sub: '饭店', account: '支付宝·余额宝', person: '导师组', ledgerId: 'h1', ledgerName: '2025研二上', amount: 165.00, type: 'expense', time: '19:40', source: '历史', note: '组会后' },
];

const PROVIDERS = [
  { id: 'deepseek', name: 'DeepSeek', model: 'deepseek-chat', active: true, vision: false, inPrice: 0.5, cachePrice: 0.1, outPrice: 2.0 },
  { id: 'qwen', name: '通义千问', model: 'qwen-vl-plus', active: false, vision: true, inPrice: 0.4, cachePrice: 0.08, outPrice: 1.2 },
  { id: 'doubao', name: '豆包', model: 'doubao-1.5-vision', active: false, vision: true, inPrice: 0.3, cachePrice: 0.06, outPrice: 0.9 },
  { id: 'openai', name: 'OpenAI', model: 'gpt-4o-mini', active: false, vision: true, inPrice: 1.1, cachePrice: 0.55, outPrice: 4.3 },
  { id: 'claude', name: 'Claude', model: 'claude-sonnet-4', active: false, vision: true, inPrice: 21.0, cachePrice: 2.1, outPrice: 105.0 },
  { id: 'gemini', name: 'Gemini', model: 'gemini-2.5-flash', active: false, vision: true, inPrice: 1.0, cachePrice: 0.25, outPrice: 4.0 },
  { id: 'zhipu', name: '智谱 GLM', model: 'glm-4v-plus', active: false, vision: true, inPrice: 1.0, cachePrice: 0.2, outPrice: 3.0 },
  { id: 'kimi', name: 'Kimi', model: 'moonshot-v1-8k', active: false, vision: false, inPrice: 12.0, cachePrice: 2.4, outPrice: 12.0 },
];

const PAGES = [
  { id: 'ai', label: '智记' },
  { id: 'editor', label: '记一笔' },
  { id: 'bills', label: '账单' },
  { id: 'ledgers', label: '账本管理' },
  { id: 'stats', label: '统计' },
  { id: 'assets', label: '资产' },
  { id: 'mine', label: '我的' },
  { id: 'providers', label: 'AI 服务商' },
  { id: 'privacy', label: '隐私与安全' },
];
const MAIN_TABS = ['bills', 'stats', 'ai', 'assets', 'mine'];
const ASSET_SUBS = ['资金', '物品', '订阅'];

/* ================================================================
   8. GLASS & BACKDROP PRIMITIVES
================================================================ */
function ThemeBackdrop({ theme }) {
  return (
    <div style={{ position: 'absolute', inset: 0, background: theme.backdropCss, overflow: 'hidden', pointerEvents: 'none', zIndex: 0 }}>
      {theme.id === 'qingbi' && (
        <>
          <div style={{ position: 'absolute', top: -72, left: -56, width: 255, height: 255, borderRadius: '50%', background: 'radial-gradient(circle, rgba(56,214,206,0.72) 0%, rgba(56,214,206,0) 70%)', filter: 'blur(26px)' }} />
          <div style={{ position: 'absolute', top: 170, right: -64, width: 250, height: 250, borderRadius: '50%', background: 'radial-gradient(circle, rgba(64,178,246,0.58) 0%, rgba(64,178,246,0) 70%)', filter: 'blur(28px)' }} />
          <div style={{ position: 'absolute', bottom: 48, left: -42, width: 240, height: 240, borderRadius: '50%', background: 'radial-gradient(circle, rgba(84,218,224,0.48) 0%, rgba(84,218,224,0) 72%)', filter: 'blur(26px)' }} />
        </>
      )}
      {theme.id === 'xuantian' && (
        <svg style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', opacity: 0.42 }}>
          <circle cx="310" cy="112" r="96" fill="none" stroke="rgba(223,192,128,0.16)" strokeWidth="0.9" strokeDasharray="3 7" />
          <circle cx="310" cy="112" r="56" fill="none" stroke="rgba(223,192,128,0.11)" strokeWidth="0.8" />
          <circle cx="62" cy="252" r="1.4" fill="#DFC080" opacity="0.65" />
          <circle cx="298" cy="164" r="1.2" fill="#DFC080" opacity="0.55" />
          <circle cx="242" cy="86" r="1" fill="#F1F3EE" opacity="0.5" />
        </svg>
      )}
    </div>
  );
}

function StatusBar({ theme }) {
  const c = theme.dark ? '#F1F3EE' : theme.text;
  return (
    <div style={{ height: 42, padding: '12px 22px 0', display: 'flex', alignItems: 'center', justifyContent: 'space-between', position: 'relative', zIndex: 20, flexShrink: 0 }}>
      <span className="tnum" style={{ fontSize: 13, fontWeight: 700, color: c }}>09:41</span>
      <div style={{ width: 11, height: 11, borderRadius: '50%', background: '#111618', opacity: 0.88 }} />
      <div style={{ display: 'flex', alignItems: 'center', gap: 5, color: c }}>
        <svg width="14" height="10" viewBox="0 0 14 10" fill={c}><rect x="0" y="6" width="2.2" height="4" rx="0.6"/><rect x="3.4" y="4.2" width="2.2" height="5.8" rx="0.6"/><rect x="6.8" y="2.2" width="2.2" height="7.8" rx="0.6"/><rect x="10.2" y="0.4" width="2.2" height="9.6" rx="0.6"/></svg>
        <div style={{ width: 20, height: 10, borderRadius: 3, border: `1.2px solid ${c}`, padding: 1.5, display: 'flex', alignItems: 'center' }}>
          <div style={{ width: '78%', height: '100%', borderRadius: 1.2, background: c }} />
        </div>
      </div>
    </div>
  );
}

function Toggle({ label, checked, onChange, theme }) {
  const onBg = theme.scroll ? theme.highlight : theme.glass ? theme.primaryGrad : theme.primary;
  return (
    <button
      onClick={(e) => { e.stopPropagation(); onChange(!checked); }}
      aria-label={label} aria-pressed={checked}
      style={{ width: 48, height: 48, padding: 0, flexShrink: 0, display: 'grid', placeItems: 'center', background: 'transparent' }}
    >
      <span
      style={{
        width: 42, height: 24, borderRadius: theme.scroll ? 6 : 999, padding: 2.5,
        background: checked ? onBg : (theme.dark ? 'rgba(255,255,255,0.14)' : 'rgba(20,40,36,0.16)'),
        display: 'flex', alignItems: 'center',
        justifyContent: checked ? 'flex-end' : 'flex-start',
        transition: 'background 0.22s ease',
      }}
    >
        <span style={{ width: 19, height: 19, borderRadius: theme.scroll ? 4 : '50%', background: theme.dark && checked ? '#141D21' : '#FFFFFF', boxShadow: theme.scroll ? 'none' : '0 2px 5px rgba(0,0,0,0.22)' }} />
      </span>
    </button>
  );
}

/* ================================================================
   9. FOUR COMPLETELY DISTINCT CENTER AI BUTTONS + BOTTOM BAR
================================================================ */
// The two orbit groups rotate continuously. A separate rotation adds a short
// impulse without resetting their angles when the selected page changes.
function BronzeCoin() {
  const uid = useId().replace(/:/g, '');
  const paint = key => 'url(#' + uid + key + ')';
  const hole = 'M26 26H38V38H26Z';
  const disk = 'M32 11.4a20.6 20.6 0 1 1 0 41.2a20.6 20.6 0 1 1 0 -41.2Z' + hole;
  return (
    <svg className="qh-coin" viewBox="0 0 64 64" aria-hidden="true">
      <defs>
        <linearGradient id={uid+'rim'} x2=".65" y2="1">
          <stop stopColor="#fff1b0"/><stop offset=".22" stopColor="#cb9147"/>
          <stop offset=".46" stopColor="#ffe6a0"/><stop offset=".75" stopColor="#98602b"/><stop offset="1" stopColor="#e1ad5d"/>
        </linearGradient>
        <radialGradient id={uid+'bronze'} cx=".36" cy=".24" r=".8">
          <stop stopColor="#ae9055"/><stop offset=".45" stopColor="#92713a"/>
          <stop offset=".79" stopColor="#705834"/><stop offset="1" stopColor="#41492e"/>
        </radialGradient>
        <linearGradient id={uid+'jade'} x1="0" y1="0" x2="1" y2=".75">
          <stop stopColor="#0c675a"/><stop offset=".35" stopColor="#5bc5a4"/>
          <stop offset=".66" stopColor="#219178"/><stop offset="1" stopColor="#095747"/>
        </linearGradient>
        <linearGradient id={uid+'celadon'} x2=".9" y2=".25">
          <stop stopColor="#227e6c"/><stop offset=".55" stopColor="#8dddba"/><stop offset="1" stopColor="#288676"/>
        </linearGradient>
      </defs>
      {['jade','celadon'].map((material, i) => (
        <g key={material} className={'jade-orbit orbit-' + i}>
          <g className="jade-boost">
            {[0,180].map(angle => (
              <g key={angle} className="jade-arc" transform={'rotate(' + (angle + i*90) + ' 32 32)'}>
                <path d={i ? 'M10 20A25 25 0 0 1 54 20' : 'M6 18A29.55 29.55 0 0 1 58 18'}
                  fill="none" stroke={paint(material)} strokeLinecap="round" strokeWidth={i ? 1.55 : 2.1}/>
                <circle cx={i ? 54 : 58} cy={i ? 20 : 18} r={i ? .78 : 1.05} fill={paint('rim')}/>
              </g>
            ))}
          </g>
        </g>
      ))}
      <g className="cash-face" fillRule="evenodd">
        <path d={disk} transform="translate(0 1.05)" fill="#573e25"/>
        <path d={disk} fill={paint('bronze')} stroke="#69522d" strokeWidth=".8"/>
        <circle cx="32" cy="32" r="19.7" stroke={paint('rim')} strokeWidth="1.65" fill="none"/>
        <circle cx="32" cy="32" r="18.4" fill="none" stroke="#59432a" opacity=".66"/>
        <g fill="#317566">
          <path d="M15 26L17 22 19 21 18 24 23 23 21 26 19 25 18 28Z M38 48L43 42 45 43 41 47Z" opacity=".78"/>
          <path d="M41 17L46 21 45 25 42 21 39 22ZM13 35L17 38 18 43 15 40ZM24 46L28 48 27 50 22 47Z" opacity=".6"/>
          <circle cx="23" cy="29" r="1.2"/><circle cx="18" cy="34" r=".7"/><circle cx="45" cy="40" r=".9"/>
        </g>
        <path d="M25.9 25.9H38.1V38.1H25.9Z M27.3 27.3H36.7V36.7H27.3Z" fill={paint('rim')} stroke="#544025" strokeWidth=".65"/>
        <path d="M27.4 36.4V27.4H36.6" fill="none" stroke="#483822" strokeWidth="1.1"/>
        <path d="M27 37H37V27" stroke="#ffdf96" fill="none" strokeWidth=".65"/>
        {/* Four upright cast characters. Draw the shadow below the worn relief. */}
        <g className="serif" textAnchor="middle" fontSize="10.4" fontWeight="700">
          {[['開',32,24.3],['元',32,48.2],['寶',19.7,35.6],['通',44.4,35.6]].map(([char,x,y]) =>
            <g key={char}>
              <text x={x+.35} y={y+.85} stroke="#493622" strokeWidth=".72" fill="#513d23">{char}</text>
              <text x={x} y={y} fill="#f3d697">{char}</text>
            </g>
          )}
        </g>
      </g>

    </svg>
  );
}

function JadeSeal() {
  return (
    <svg className="qh-stamp" viewBox="0 0 64 64" aria-hidden="true">
      <ellipse className="stamp-shadow" cx="31" cy="57" rx="24" ry="4.1" fill="#58330f" opacity=".22"/>
      {/* Project the square impression along the front and right edges of the jade base. */}
      <g className="stamp-mark" transform="matrix(1.23 .022 -.24 .152 16 53.6)">
        <rect width="32" height="32" fill="#b52f1c"/>
        <path d="M3 3H29V29H3Z M7 7H14V15H7V25H14V20 M18 7H25V25H21 M18 26V13H21V18"
          fill="none" stroke="#fbefd4" strokeWidth="1.9"/>
      </g>
      <g className="stamp-lift">
        <g className="stamp-body">
          <image href={window.__QH_JADE_SEAL__} x="4" y="4" width="56" height="56"/>
        </g>
      </g>
    </svg>
  );
}

function CrystalStar() {
  const uid = useId().replace(/:/g, '');
  const star = 'M31 8Q33 22 46 24Q33 26 31 40Q28 26 15 24Q28 21 31 8Z';
  return (
    <svg className="qh-star" viewBox="0 0 52 52" aria-hidden="true">
      <defs>
        <linearGradient id={uid+'ice'} x1="0" y1="0" x2=".75" y2="1">
          <stop stopColor="#efffff"/><stop offset=".35" stopColor="#52f2df"/>
          <stop offset=".66" stopColor="#0ab4dc"/><stop offset="1" stopColor="#155fbb"/>
        </linearGradient>
        <linearGradient id={uid+'stream'} x1="0" y1="1" x2=".92" y2=".12">
          <stop stopColor="#55deed" stopOpacity="0"/><stop offset=".47" stopColor="#217dd3"/>
          <stop offset="1" stopColor="#20d5cc"/>
        </linearGradient>
        <radialGradient id={uid+'focus'}>
          <stop stopColor="#fff"/><stop offset=".42" stopColor="#9cffff" stopOpacity=".82"/>
          <stop offset="1" stopColor="#4bd2ef" stopOpacity="0"/>
        </radialGradient>
      </defs>
      <circle className="star-halo" cx="31" cy="24" r="24" fill={'url(#'+uid+'focus)'}/>
      <path d="M2 43Q10 26 28 22L31 28Q13 29 2 43M8 47Q13 36 27 31Q16 38 8 47" fill={'url(#'+uid+'stream)'}/>
      <path d="M6 40Q16 28 27 27" fill="none" stroke="#eeffff" strokeWidth="1.4"/>
      <path d={star} fill={'url(#'+uid+'ice)'} stroke="#087bb0" strokeWidth="1.5" strokeLinejoin="round"/>
      <path d="M31 9L31 24 16 24Q28 21 31 9" fill="#c9fffb"/>
      <path d="M31 39L31 24 46 24Q33 26 31 39" fill="#1876d0"/>
      <path className="star-heart" d="M31 16L33 22 39 24 32 26 31 32 29 26 23 24 29 22Z" fill="white"/>
      <g className="star-sparks">
        <path className="star-dust" d="M13 9L15 14 20 16 15 18 13 23 11 18 6 16 11 14Z" fill="#139db4"/>
        <circle cx="21" cy="7" r="1.7" fill="#4888eb"/>
        <circle cx="40" cy="36" r="1.5" fill="#28c6cf"/>
      </g>
    </svg>
  );
}

function CenterArtButton({ theme, active, holding, onClick, onHoldStart, onHoldEnd }) {
  const root = useRef(null);
  const id = theme.id;
  // Change speed without restarting either orbit or reversing it on release.
  useEffect(() => {
    if (id !== 'yunxiu' || matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const orbits = [...root.current.querySelectorAll('.jade-orbit')].flatMap(el => el.getAnimations());
    const from = orbits[0]?.playbackRate ?? 1;
    const to = holding ? 22 : 1;
    if (!orbits.length) return;
    if (from === to) {
      orbits.forEach(orbit => orbit.updatePlaybackRate(to));
      return;
    }
    const start = performance.now();
    let frame;
    const ramp = now => {
      const t = Math.min(1, Math.max(0, (now - start) / (holding ? 320 : 230)));
      const rate = from + (to - from) * t * t * (3 - 2*t);
      orbits.forEach(orbit => orbit.updatePlaybackRate(rate));
      if (t < 1) frame = requestAnimationFrame(ramp);
    };
    frame = requestAnimationFrame(ramp);
    return () => cancelAnimationFrame(frame);
  }, [id, holding]);

  const activate = () => {
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const animate = (selector, frames, duration, easing = 'ease-out') => {
      const el = root.current.querySelector(selector);
      if (el.getAnimations().length) return;
      el.animate(frames, { duration, easing });
    };
    if (id === 'yunxiu') {
      // Half a turn aligns the opposite arc exactly with the running orbit.
      for (const [ring, angle] of [[0, 180], [1, -180]]) {
        animate('.orbit-' + ring + ' .jade-boost',
          [{ transform:'rotate(0deg)' }, { transform:'rotate(' + angle + 'deg)' }],
          1050, 'cubic-bezier(.2, .05, .22, 1)');
      }
    } else if (id === 'sujian') {
      const lifted = 'translate(-5px,-6px) rotate(14deg)';
      const down = 'translate(0,0) rotate(0deg)';
      animate('.stamp-body', [
        { transform:lifted }, { transform:'translate(-6px,-9px) rotate(18deg)', offset:.23, easing:'ease-in' },
        { transform:down, offset:.47 }, { transform:down, offset:.56, easing:'ease-out' },
        { transform:'translate(-5px,-8px) rotate(12deg)', offset:.83 }, { transform:lifted },
      ], 740, 'linear');
      animate('.stamp-mark', [{ opacity:0 },{ opacity:0, offset:.47 },{ opacity:1, offset:.5 },{ opacity:1 }], 740, 'linear');
      animate('.stamp-shadow', [{ opacity:.16 },{ opacity:.06,offset:.23 },{ opacity:.46,offset:.48 },{ opacity:.22 }], 740, 'linear');
    } else {
      animate('.qh-star', [{ transform:'translate(-3px,2px) scale(.96)' },
        { transform:'translate(2px,-2px) scale(1.08)', offset:.53 }, { transform:'none' }], 520);
    }
  };
  React.useLayoutEffect(() => { if (active) activate(); }, [active]);
  return (
    <button className="art-button" ref={root} aria-label="智记" aria-current={active ? 'page' : undefined}
      style={{ color: theme.scroll ? theme.highlight : theme.primary }}
      data-holding={holding} onPointerDown={onHoldStart} onPointerUp={onHoldEnd} onPointerLeave={onHoldEnd}
      onClick={e => { if (onClick(e) && active) activate(); }}>
      {id === 'yunxiu' ? <BronzeCoin /> : id === 'sujian' ? <JadeSeal /> : <CrystalStar />}
    </button>
  );
}

// One damped light follows both swipes and presses. On quick reversals keep its
// current position and velocity, including when crossing the center button.
function MeteorLight({ slot, dragging }) {
  const ref = useRef(null);
  const state = useRef({ position:slot, velocity:0, time:0 });
  const uid = useId().replace(/:/g, '');
  React.useLayoutEffect(() => {
    const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches;
    const s = state.current;
    const style = ref.current.style;
    let frame;
    const tick = now => {
      const dt = Math.max(.001, Math.min(.05, (now - s.time) / 1000));
      s.time = now;
      const delta = s.position - slot;
      if (reduced) {
        s.position = slot;
        s.velocity = 0;
      } else if (dragging) {
        s.position = slot;
        s.velocity = Math.max(-12, Math.min(12, (s.velocity - delta * 75) * Math.exp(-dt * 12)));
      } else {
        // Analytic critically damped spring, in tab widths per second.
        const k = 17, decay = Math.exp(-k * dt);
        const v = s.velocity + k * delta;
        s.position = slot + (delta + v * dt) * decay;
        s.velocity = (s.velocity - k * v * dt) * decay;
      }
      const done = Math.abs(s.position - slot) < .001 && Math.abs(s.velocity) < .015;
      if (done) { s.position = slot; s.velocity = 0; }
      const speed = Math.min(1, Math.abs(s.velocity) / 12);
      style.setProperty('--slot', Math.min(4, Math.max(0, s.position)));
      style.setProperty('--spread', 1 + speed * .34);
      style.setProperty('--tail', Math.sign(s.velocity) * Math.sqrt(speed));
      style.setProperty('--glint', Math.min(1, speed * 3.5));
      if (!done) frame = requestAnimationFrame(tick);
    };
    const startTime = performance.now();
    if (dragging || reduced) tick(startTime);
    else {
      s.time = startTime;
      frame = requestAnimationFrame(tick);
    }
    return () => cancelAnimationFrame(frame);
  }, [slot, dragging]);
  return (
    <span ref={ref} className="meteor" aria-hidden="true" style={{ '--slot':state.current.position }}>
      <svg viewBox="0 0 98 14" className="meteor-tail">
        <defs>
          <linearGradient id={uid+'streak'}>
            <stop stopColor="#30c6ff" stopOpacity="0"/><stop offset=".48" stopColor="#38cedb"/>
            <stop offset=".86" stopColor="#009fea"/><stop offset="1" stopColor="#fff"/>
          </linearGradient>
        </defs>
        <path d="M0 1Q39 12 98 6V11Q54 13 0 1" fill={'url(#'+uid+'streak)'}/>
        <path d="M26 5Q64 12 97 8M62 13L86 12" stroke="white" strokeWidth="1.3" fill="none"/>
      </svg>
      <span className="meteor-core" />
    </span>
  );
}

function CenterAiButton({ theme, active, holding, onClick, onHoldStart, onHoldEnd }) {
  const id = theme.id;
  // 2. 玄天星象 · 浑天星仪 (Gilded Armillary Astrolabe Dial)
  if (id === 'xuantian') {
    return (
      <button
        onClick={onClick}
        onPointerDown={onHoldStart}
        onPointerUp={onHoldEnd}
        onPointerLeave={onHoldEnd}
        aria-label="智记" aria-current={active ? "page" : undefined}
        style={{ flex: 1.15, height: '100%', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 2, position: 'relative' }}
      >
        <div style={{ position: 'relative', width: 50, height: 50, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          {holding && <div className="qh-hold-ring" style={{ position: 'absolute', inset: -5, borderRadius: '50%', border: '2px solid #DFC080' }} />}
          <div style={{
            width: 50, height: 50, borderRadius: '50%', position: 'relative',
            background: active
              ? 'radial-gradient(circle at 32% 26%, #243C44 0%, #101E24 62%, #071014 100%)'
              : 'radial-gradient(circle at 32% 26%, #1B2E35 0%, #0D191E 68%, #071014 100%)',
            border: active ? '1.5px solid #DFC080' : '1.2px solid rgba(223,192,128,0.42)',
            boxShadow: active
              ? '0 8px 20px rgba(0,0,0,0.65), 0 0 14px rgba(223,192,128,0.28), inset 0 1px 2px rgba(255,244,210,0.28)'
              : '0 6px 14px rgba(0,0,0,0.52)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            transform: holding ? 'scale(0.92)' : 'scale(1)',
            transition: 'transform 0.2s cubic-bezier(0.34,1.56,0.64,1)',
          }}>
            <svg width="46" height="46" viewBox="0 0 46 46">
              {/* 12 Engraved brass degree ticks */}
              {Array.from({ length: 12 }).map((_, i) => {
                const a = (i * 30 * Math.PI) / 180;
                const r1 = i % 3 === 0 ? 19.2 : 20.2;
                const r2 = 22.0;
                return <line key={i} x1={23 + r1 * Math.cos(a)} y1={23 + r1 * Math.sin(a)} x2={23 + r2 * Math.cos(a)} y2={23 + r2 * Math.sin(a)} stroke="#DFC080" strokeWidth={i % 3 === 0 ? 1.3 : 0.8} opacity={active ? 0.85 : 0.45} />;
              })}
              {/* Dual tilted 3D elliptical armillary orbits */}
              <g className="qh-astro-spin">
                <ellipse cx="23" cy="23" rx="15.5" ry="6.2" transform="rotate(32 23 23)" fill="none" stroke="#DFC080" strokeWidth="1.15" opacity={active ? 0.88 : 0.48} />
                <circle cx="36.2" cy="31.2" r="1.7" fill="#FFF3CE" />
              </g>
              <g className="qh-astro-spin-rev">
                <ellipse cx="23" cy="23" rx="15.5" ry="6.2" transform="rotate(-32 23 23)" fill="none" stroke="#DFC080" strokeWidth="1" opacity={active ? 0.62 : 0.34} />
                <circle cx="10.2" cy="30.8" r="1.4" fill="#6DB8A6" />
              </g>
              {/* Faceted Gold Polaris Star */}
              <polygon points="23,13.5 25.3,20.7 32.5,23 25.3,25.3 23,32.5 20.7,25.3 13.5,23 20.7,20.7" fill={active ? '#FFF1C8' : '#DFC080'} />
              <polygon points="23,13.5 25.3,20.7 23,23 20.7,20.7" fill="#FFFFFF" opacity="0.7" />
            </svg>
          </div>
        </div>
      </button>
    );
  }

  return <CenterArtButton {...{ theme, active, holding, onClick, onHoldStart, onHoldEnd }} />;
}

function ThemeBottomBar({ theme, currentTab, onSelectTab, onVoiceTrigger, onVoiceEnd, blocked }) {
  const press = useRef(null);
  const [holding, setHolding] = useState(false);
  const timerRef = useRef(null);
  const longFiredRef = useRef(false);
  const feedbackRef = useRef(null);
  const clearTimers = () => {
    clearTimeout(feedbackRef.current);
    clearTimeout(timerRef.current);
  };
  useEffect(() => clearTimers, []);
  const startHold = e => {
    if (!e.isPrimary || e.button !== 0) return;
    clearTimers();
    longFiredRef.current = false;
    press.current = { pointer: e.pointerId, y: e.clientY };
    e.currentTarget.setPointerCapture(e.pointerId);
    if (theme.id === 'xuantian') setHolding(true);
    else feedbackRef.current = setTimeout(() => setHolding(true), 75);
    timerRef.current = setTimeout(() => {
      longFiredRef.current = true;
      setHolding(false);
      onVoiceTrigger();
    }, 420);
  };
  const endHold = e => {
    if (e && press.current && e.pointerId !== press.current.pointer) return;
    if (longFiredRef.current && press.current) onVoiceEnd?.(e?.type === 'pointercancel' || press.current.y - e?.clientY >= 56);
    press.current = null;
    setHolding(false);
    clearTimers();
  };

  const tabs = [
    { id: 'bills', label: '账单', icon: 'bills' },
    { id: 'stats', label: '统计', icon: 'stats' },
    { id: 'ai', label: '智记', center: true },
    { id: 'assets', label: '资产', icon: 'assets' },
    { id: 'mine', label: '我的', icon: 'mine' },
  ];

  const isGlass = theme.glass;
  const isScroll = theme.scroll;
  const activeColor = isScroll ? theme.highlight : isGlass ? '#005c73' : theme.primary;
  const [sliding, setSliding] = useState(null);
  const slide = useRef(null);
  const index = tabs.findIndex(t => t.id === currentTab);
  const dragTab = e => {
    const start = slide.current;
    if (!start || start.pointer !== e.pointerId || !e.buttons || (start.center && longFiredRef.current)) return;
    if (!start.moved && Math.abs(e.clientX - start.x) < 6) return;
    start.moved = true;
    endHold();
    const rect = e.currentTarget.getBoundingClientRect();
    start.slot = Math.max(0, Math.min(4, 5 * (e.clientX - rect.left) / rect.width - .5));
    setSliding(start.slot);
    e.currentTarget.setPointerCapture(e.pointerId);
  };
  const endSlide = e => {
    const start = slide.current;
    if (!start || start.pointer !== e.pointerId) return;
    slide.current = null;
    setSliding(null);
    if (start.moved && e.type === 'pointerup') onSelectTab(tabs[Math.round(start.slot)].id);
  };

  return (
    <div inert={blocked ? '' : undefined} style={{ position: 'relative', zIndex: 25, padding: isGlass ? '0 10px 10px' : '0', background: isGlass ? 'transparent' : theme.navBg, flexShrink: 0 }}>
      <div className="qh-nav" data-glass={isGlass} role="navigation" data-dragging={sliding !== null}
        onPointerDown={e => {
          if (isGlass && e.isPrimary) slide.current = { pointer: e.pointerId, x: e.clientX, center: !!e.target.closest('.art-button') };
        }}
        onPointerMove={e => {
          if (longFiredRef.current && press.current && press.current.y - e.clientY >= 56) endHold(e);
          dragTab(e);
        }} onPointerUp={endSlide} onPointerCancel={e => { endHold(e); endSlide(e); }}
        style={{
        height: isGlass ? 60 : 64,
        padding: isGlass ? 0 : '0 0 6px',
        backgroundColor: theme.navBg,
        backdropFilter: isGlass ? 'blur(26px) saturate(195%)' : 'none',
        WebkitBackdropFilter: isGlass ? 'blur(26px) saturate(195%)' : 'none',
        borderTop: isGlass ? 'none' : `1px solid ${theme.navBorder}`,
        border: isGlass ? `1.2px solid ${theme.navBorder}` : undefined,
        borderRadius: isGlass ? 30 : 0,
        boxShadow: isGlass
          ? '0 12px 30px rgba(10,104,126,0.18), inset 0 1.5px 1.5px rgba(255,255,255,0.96)'
          : (isScroll ? 'none' : '0 -4px 18px rgba(0,0,0,0.05)'),
        display: 'grid', gridTemplateColumns: 'repeat(5, minmax(0, 1fr))', alignItems: 'center',
      }}>
        {isGlass ? <MeteorLight slot={sliding ?? index} dragging={sliding !== null} /> : (
          <span aria-hidden="true" className="qh-nav-mark" data-center={index === 2} style={{ '--slot': index }} />
        )}
        {tabs.map((t) => {
          const active = currentTab === t.id;
          if (t.center) {
            return (
              <CenterAiButton
                key="ai"
                theme={theme}
                active={active}
                holding={holding}
                onClick={e => {
                  if (e.detail && longFiredRef.current) return false;
                  onSelectTab('ai');
                  return true;
                }}
                onHoldStart={startHold}
                onHoldEnd={endHold}
              />
            );
          }
          return (
            <button
              key={t.id}
              aria-current={active ? 'page' : undefined}
              onClick={() => onSelectTab(t.id)}
              className="qh-tap"
              style={{
                flex: 1, height: '100%', display: 'flex', flexDirection: 'column',
                alignItems: 'center', justifyContent: 'center', gap: 3, position: 'relative',
                color: active ? activeColor : theme.textSub,
              }}
            >
              <UiIcon name={t.icon} size={19} color={active ? activeColor : theme.textSub} strokeWidth={active ? 2.1 : 1.7} />
              <span style={{ fontSize: 10, fontWeight: active ? 700 : 500 }}>{t.label}</span>
            </button>
          );
        })}
      </div>
    </div>
  );
}

/* ================================================================
   10. VOICE OVERLAY (SenseVoice · 长按语音 + 上滑取消)
================================================================ */
function VoiceOverlay({ theme, onClose, onCommit }) {
  const [text, setText] = useState('中午和朋友吃日料 198 微信零钱通');
  return (
    <div className="qh-fade-in" style={{ position: 'absolute', inset: 0, zIndex: 70, background: 'rgba(6,16,18,0.56)', backdropFilter: 'blur(12px)', display: 'flex', flexDirection: 'column', justifyContent: 'flex-end', padding: 14 }}>
      <div className="qh-spring-up" style={{
        background: theme.surfaceSolid,
        backdropFilter: theme.glass ? 'blur(26px) saturate(190%)' : 'none',
        border: `1px solid ${theme.border}`,
        borderRadius: theme.scroll ? 6 : 24,
        padding: '18px 16px 16px',
        color: theme.text,
      }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 12 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
            <span style={{ width: 8, height: 8, borderRadius: '50%', background: theme.income, animation: 'qhPulseDot 1.2s infinite' }} />
            <span style={{ fontSize: 13, fontWeight: 700 }}>SenseVoice · 本机离线</span>
          </div>
          <button onClick={onClose} style={{ color: theme.textSub, padding: 4 }}><UiIcon name="close" size={16} /></button>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 5, height: 42, marginBottom: 12 }}>
          {[0.4, 0.78, 1, 0.65, 0.92, 0.52, 0.86, 0.62, 0.36].map((h, i) => (
            <div key={i} style={{
              width: 4, height: 34 * h, borderRadius: 99,
              background: theme.scroll ? (i === 4 ? theme.highlight : theme.primary) : theme.primary,
              animation: `qhWave ${0.52 + (i % 4) * 0.14}s ease-in-out infinite`,
            }} />
          ))}
        </div>
        <input
          value={text}
          onChange={e => setText(e.target.value)}
          style={{
            width: '100%', padding: '10px 12px', borderRadius: theme.innerRadius,
            background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
            color: theme.text, fontSize: 13.5, fontWeight: 500, marginBottom: 12,
          }}
        />
        <div style={{ display: 'flex', gap: 8 }}>
          <button onClick={onClose} className="qh-tap" style={{
            flex: 1, height: 40, borderRadius: theme.innerRadius,
            background: theme.btnSecBg, border: `1px solid ${theme.btnSecBorder}`,
            color: theme.btnSecText, fontSize: 13, fontWeight: 600,
          }}>取消</button>
          <button onClick={() => onCommit(text)} className="qh-tap" style={{
            flex: 1.4, height: 40, borderRadius: theme.innerRadius,
            background: theme.scroll ? theme.highlight : theme.primaryGrad,
            color: theme.scroll ? '#FAF7F0' : theme.onPrimary,
            fontSize: 13, fontWeight: 700,
          }}>直接入账</button>
        </div>
      </div>
    </div>
  );
}

/* ================================================================
   11. 3D LEDGER DRAWER (在用记账 vs 历史封存 · 支持搜索与设为默认)
================================================================ */
function LedgerDrawer({ theme, ledgers, mode = 'filter', selectedId, selectedIds = [], onSelect, onToggleMulti, onSetDefault, onOpenManager, onClose }) {
  const [query, setQuery] = useState('');
  const [showArchived, setShowArchived] = useState(false);

  const activeLedgers = ledgers.filter(l => l.enabledForBookkeeping);
  const archivedLedgers = ledgers.filter(l => !l.enabledForBookkeeping);

  const q = query.trim();
  const filteredActive = activeLedgers.filter(l => !q || l.name.includes(q));
  const filteredArchived = archivedLedgers.filter(l => !q || l.name.includes(q));
  const expandArchived = showArchived || !!q;

  const isMulti = mode === 'bookkeeping';

  return (
    <div className="qh-fade-in" onClick={onClose} style={{ position: 'absolute', inset: 0, zIndex: 75, background: 'rgba(6,16,18,0.46)', backdropFilter: 'blur(8px)', display: 'flex', flexDirection: 'column', justifyContent: 'flex-end' }}>
      <div className="qh-spring-up" onClick={e => e.stopPropagation()} style={{
        background: theme.surfaceSolid,
        backdropFilter: theme.glass ? 'blur(26px) saturate(190%)' : 'none',
        borderTop: `1px solid ${theme.border}`,
        borderRadius: theme.scroll ? '6px 6px 0 0' : '24px 24px 0 0',
        padding: '12px 14px 16px', maxHeight: '76%',
        display: 'flex', flexDirection: 'column', color: theme.text,
      }}>
        <div style={{ width: 34, height: 4, borderRadius: 99, background: theme.borderStrong, margin: '0 auto 10px' }} />
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 10 }}>
          <span className={theme.scroll ? 'serif' : ''} style={{ fontSize: 15, fontWeight: 700 }}>
            {isMulti ? '记入账本' : '切换账本'}
          </span>
          <button onClick={() => { onClose(); onOpenManager(); }} className="qh-tap" style={{ fontSize: 12, fontWeight: 600, color: theme.scroll ? theme.highlight : theme.primary }}>
            管理账本 ›
          </button>
        </div>

        {/* Search */}
        <div style={{
          display: 'flex', alignItems: 'center', gap: 7, padding: '8px 10px', marginBottom: 10,
          borderRadius: theme.innerRadius, background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
        }}>
          <UiIcon name="search" size={14} color={theme.textMute} />
          <input value={query} onChange={e => setQuery(e.target.value)} placeholder="搜索账本" style={{ flex: 1, border: 'none', background: 'transparent', fontSize: 12.5, color: theme.text }} />
          {query && <button onClick={() => setQuery('')} style={{ color: theme.textMute }}><UiIcon name="close" size={13} /></button>}
        </div>

        <div className="no-sb" style={{ overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
          {/* Quick Scopes for Filter Mode */}
          {!isMulti && !q && (
            <div style={{ display: 'flex', gap: 7 }}>
              {[
                { id: 'ALL', label: '全部账本' },
                { id: 'ACTIVE_ALL', label: '在用汇总' },
              ].map(sc => {
                const picked = selectedId === sc.id;
                return (
                  <button key={sc.id} onClick={() => { onSelect(sc.id); onClose(); }} className="qh-tap" style={{
                    flex: 1, padding: '8px 10px', borderRadius: theme.innerRadius, fontSize: 12, fontWeight: picked ? 700 : 600,
                    background: picked ? (theme.scroll ? theme.primary : theme.primarySoft) : theme.surfaceSoft,
                    color: picked ? (theme.scroll ? '#FAF7F0' : theme.primary) : theme.textSub,
                    border: `1px solid ${picked ? (theme.scroll ? theme.primary : theme.borderStrong) : theme.border}`,
                  }}>{sc.label}</button>
                );
              })}
            </div>
          )}

          {/* Active Bookkeeping Ledgers (3D Cover Cards) */}
          <div>
            <div style={{ fontSize: 11, fontWeight: 700, color: theme.textMute, marginBottom: 7 }}>
              正在使用
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
              {filteredActive.map(l => {
                const picked = isMulti ? selectedIds.includes(l.id) : selectedId === l.id;
                return (
                  <div
                    key={l.id}
                    onClick={() => {
                      if (isMulti) onToggleMulti(l.id);
                      else { onSelect(l.id); onClose(); }
                    }}
                    className="qh-tap"
                    style={{
                      padding: '9px', borderRadius: theme.innerRadius, cursor: 'pointer', position: 'relative',
                      background: picked ? theme.primarySoft : theme.surfaceSoft,
                      border: `1.2px solid ${picked ? (theme.scroll ? theme.highlight : theme.primary) : theme.border}`,
                      display: 'flex', alignItems: 'center', gap: 9,
                    }}
                  >
                    <LedgerCover3D ledger={l} themeId={theme.id} width={36} height={44} />
                    <div style={{ minWidth: 0, flex: 1 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                        <span style={{ fontSize: 12.5, fontWeight: 700, color: theme.text, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{l.name}</span>
                      </div>
                      <div className="tnum" style={{ fontSize: 10.5, color: theme.textMute, marginTop: 2 }}>{l.count} 笔</div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 4, marginTop: 4 }}>
                        {l.isDefault ? (
                          <span style={{
                            fontSize: 9.5, fontWeight: 700, padding: '1px 6px', borderRadius: theme.scroll ? 2 : 99,
                            background: theme.scroll ? theme.highlight : theme.primary,
                            color: theme.scroll ? '#FAF7F0' : theme.onPrimary,
                          }}>默认</span>
                        ) : (
                          <button
                            onClick={(e) => { e.stopPropagation(); onSetDefault(l.id); }}
                            style={{ fontSize: 9.5, fontWeight: 600, color: theme.textSub, padding: '1px 5px', borderRadius: 4, border: `1px solid ${theme.border}` }}
                          >设默认</button>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          {/* Historical Archived Ledgers (ONLY shown in Filter Mode!) */}
          {!isMulti && (
            <div>
              <button onClick={() => setShowArchived(s => !s)} style={{ width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '4px 0', marginBottom: 5 }}>
                <span style={{ fontSize: 11, fontWeight: 700, color: theme.textMute }}>
                  历史账本
                </span>
                <span style={{ fontSize: 11, color: theme.textMute, transform: expandArchived ? 'rotate(180deg)' : 'none', transition: 'transform 0.2s' }}>▾</span>
              </button>
              {expandArchived && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
                  {filteredArchived.map(l => {
                    const picked = selectedId === l.id;
                    return (
                      <button
                        key={l.id}
                        onClick={() => { onSelect(l.id); onClose(); }}
                        className="qh-tap"
                        style={{
                          padding: '8px 10px', borderRadius: theme.innerRadius, textAlign: 'left',
                          background: picked ? theme.primarySoft : 'transparent',
                          border: `1px solid ${picked ? theme.primary : theme.border}`,
                          display: 'flex', alignItems: 'center', justifyContent: 'space-between',
                        }}
                      >
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                          <LedgerCover3D ledger={l} themeId={theme.id} width={36} height={44} />
                          <div>
                            <div style={{ fontSize: 12.5, fontWeight: 600, color: theme.text }}>{l.name}</div>
                            <div className="tnum" style={{ fontSize: 10, color: theme.textMute }}>{l.period} · {l.count} 笔</div>
                          </div>
                        </div>
                        <span className="tnum" style={{ fontSize: 11.5, fontWeight: 600, color: theme.textSub }}>¥{l.totalExp.toLocaleString('zh-CN')}</span>
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          )}

          {isMulti && (
            <button onClick={onClose} className="qh-tap" style={{
              height: 38, borderRadius: theme.innerRadius,
              background: theme.scroll ? theme.highlight : theme.primaryGrad,
              color: theme.scroll ? '#FAF7F0' : theme.onPrimary, fontSize: 13, fontWeight: 700,
            }}>确定（已选 {selectedIds.length} 本）</button>
          )}
        </div>
      </div>
    </div>
  );
}

/* ================================================================
   12. FOUR DISTINCT AI CHAT SCREENS (智记 · 颜色完全收口 + 逐笔编辑 + 账本)
================================================================ */
// Bills and sessions use the same visible fields and the same amount/date normalization.
const BILL_TYPES = { expense:'支出', income:'收入', excluded:'不计' };
const searchText = value => String(value ?? '').normalize('NFKC').toLowerCase().trim();
function searchTerms(query) {
  return searchText(query).replace(/(\d),(?=\d{3}(?:\D|$))/g,'$1').split(/\s+/).filter(Boolean).map(word => {
    const money = word.match(/^([+-])?¥?(\d+(?:\.\d{1,2})?)元?$/);
    if (money) return {
      word, cents:Math.round(Number(money[2])*100), sign:money[1],
      number:/^\d+$/.test(word) ? new RegExp('(?:^|[^0-9.])'+word+'(?![0-9.])') : null,
    };
    const date = word.match(/^(?:(\d{4})[-/.年])?(\d{1,2})[-/月](\d{1,2})日?$/)
      || word.match(/^(\d{4})\.(\d{1,2})\.(\d{1,2})$/);
    return {word:date ? (date[1] ? date[1]+'年' : '')+Number(date[2])+'月'+Number(date[3])+'日' : word};
  });
}

function billFields(b) {
  const day = b.day?.split(' · ')[0] || '';
  const date = b.month && day && !day.includes('年') ? b.month.slice(0,5)+day : day;
  const dates = date.match(/^(\d{4})年(\d+)月(\d+)日$/);
  const iso = dates ? dates[1]+'-'+dates[2].padStart(2,'0')+'-'+dates[3].padStart(2,'0') : '';
  return [b.title, b.catName, b.sub, b.note, b.account, b.account?.replaceAll('·',''), b.person, b.ledgerName, BILL_TYPES[b.type],
    b.source, b.month, b.day, b.time, date, iso, iso.replaceAll('-','')].filter(Boolean);
}

function matchesSearch(terms, fields, bill) {
  if (!terms.length) return true;
  const text = fields.map(searchText);
  return terms.every(({word,cents,sign,number}) => {
    if (cents !== undefined) {
      if (bill && Math.round(bill.amount*100) === cents &&
          (!sign || bill.type === (sign==='+' ? 'income' : 'expense'))) return true;
      // Preserve numeric text such as account suffixes, but don't match 68 inside 268.
      if (!number) return false;
      // A bare number can be a card suffix, but month/day/time digits need date syntax.
      const numericFields = bill ? [bill.title,bill.account,bill.note,bill.person,bill.ledgerName] : fields;
      return numericFields.some(value=>number.test(searchText(value)));
    }
    return text.some(value=>value.includes(word));
  });
}

function sessionPreview(session, terms) {
  const recent = [...session.messages].reverse();
  const last = recent.find(m=>m.role==='user')?.text || '暂无消息';
  if (!terms.length) return last;
  const base = [session.title, session.time];
  if (matchesSearch(terms,base)) return last;
  for (const message of recent) {
    // Match a single bill or summary entry, never combine the amount of one with another's category.
    for (const b of message.drafts || []) {
      if (matchesSearch(terms,[...base,...billFields(b),message.undone?'已撤销':'已入账'],b))
        return '¥'+b.amount.toFixed(2)+' · '+b.title+' · '+b.account;
    }
    for (const item of message.items || []) {
      if (matchesSearch(terms,[...base,item.label,item.pct,'支出'],{amount:item.val,type:'expense'}))
        return item.label+' · ¥'+item.val.toFixed(2);
    }
    if (message.text && matchesSearch(terms,[...base,message.text])) return message.text;
  }
  return null;
}

function SessionList({ theme, drawer = false, backLabel = '返回我的', sessions, currentId, onSelect, onClose, onChange, onDelete, onManage }) {
  const [query, setQuery] = useState('');
  const [action, setAction] = useState(null);
  const [name, setName] = useState('');
  const target = sessions.find(s => s.id === action?.id);
  const swipe = useRef(null);
  const panel = useRef(null);
  const accent = theme.scroll ? theme.highlight : theme.glass ? '#00687d' : theme.primary;
  const title = drawer ? '历史会话' : '会话管理';
  const round = theme.scroll ? 3 : theme.dark ? 9 : theme.glass ? 20 : 15;
  const square = {display:'grid',placeItems:'center',width:32,height:32,flexShrink:0,borderRadius:round,color:accent};
  const field = {display:'flex', gap:7, alignItems:'center', padding:'0 10px', minHeight:36,
    background:theme.surface, border:'1px solid '+theme.borderStrong, borderRadius:round, color:theme.textSub};
  const inputStyle = {flex:1,minWidth:0,fontSize:12,background:'transparent',border:0,color:theme.text};
  const terms = searchTerms(query);
  const rows = sessions.map(s => ({...s, preview:sessionPreview(s,terms)}))
    .filter(row => row.preview !== null);
  useEffect(() => {
    panel.current?.focus({preventScroll:true});
  }, [drawer]);
  const close = () => {
    if (!action) return onClose();
    setAction(null);
    panel.current?.focus({preventScroll:true});
  };
  const menuBtn = {display:'flex',alignItems:'center',justifyContent:'center',gap:7,fontWeight:600,
    color:theme.text,fontSize:13,borderRadius:theme.innerRadius,background:theme.surfaceSoft,minHeight:39,flex:1};
  return (
    <div role={drawer ? 'dialog' : 'region'} aria-label={title} aria-modal={drawer || undefined}
      ref={panel} tabIndex={-1} onKeyDown={e => { if (e.key==='Escape') close(); }}
      onClick={e => { if (e.target === e.currentTarget && drawer) onClose(); }}
      style={{outline:'none',position:'absolute',inset:drawer ? '42px 0 0' : 0,zIndex:40,background:drawer ? '#08191666' : 'transparent'}}>
      <div className={drawer ? 'qh-history-drawer' : undefined}
        onPointerDown={e => {
          if (drawer && e.isPrimary && !e.target.closest('input')) swipe.current = {x:e.clientX, y:e.clientY};
        }}
        onPointerUp={e => {
          const start = swipe.current;
          swipe.current = null;
          if (start && start.x-e.clientX > 48 && Math.abs(start.y-e.clientY)<36) onClose();
        }}
        onPointerCancel={() => { swipe.current = null; }}
        style={{height:'100%', width:drawer ? '89%' : '100%', position:'relative',
          padding:drawer ? '5px 12px 16px' : '4px 13px 12px',
          background:drawer ? theme.backdropCss : 'transparent', borderRadius:drawer ? '0 '+round+'px '+round+'px 0' : 0,
          boxShadow:drawer ? '8px 0 40px #04181324' : 'none', touchAction:drawer ? 'pan-y' : 'auto'}}>
        <div inert={target ? '' : undefined} style={{display:'flex',flexDirection:'column',height:'100%',gap:10}}>
          <div style={{display:'flex',alignItems:'center',gap:6}}>
            <button aria-label={drawer ? '关闭历史会话' : backLabel} style={square} onClick={onClose}>
              <UiIcon name={drawer ? 'close' : 'back'} size={20}/>
            </button>
            <span className={theme.scroll ? 'serif' : ''} style={{fontSize:16,fontWeight:750,flex:1}}>{title}</span>
            {drawer ? <button onClick={onManage} style={{fontSize:12,color:accent,fontWeight:650,padding:7}}>管理</button>
              : <span className="tnum" style={{fontSize:11,color:theme.textSub,paddingRight:4}}>共 {sessions.length} 个</span>}
          </div>
          <div style={field}>
            <UiIcon name="search" size={16}/>
            <input aria-label="搜索会话" placeholder="标题、消息、金额、分类…" value={query} onChange={e=>setQuery(e.target.value)} style={inputStyle}/>
            {query && <button aria-label="清空搜索" style={{...square,width:23}} onClick={()=>setQuery('')}><UiIcon name="close" size={15}/></button>}
          </div>
          <div className="no-sb" style={{overflowY:'auto',flex:1,minHeight:0,paddingBottom:10}}>
            {!rows.length && <div style={{padding:'54px 0',textAlign:'center',fontSize:13,color:theme.textSub}}>{terms.length ? '没有找到匹配的会话' : '暂无历史会话'}</div>}
            {[true,false].map(pinned => {
              const group = rows.filter(row=>!!row.pinned===pinned);
              if (!group.length) return null;
              return (
                <section key={String(pinned)}>
                  <div style={{fontWeight:650,fontSize:11,color:theme.textSub,display:'flex',alignItems:'center',gap:5,padding:'7px 5px'}}>
                    {pinned && <UiIcon name="pin" size={14}/>}{pinned ? '置顶' : '最近'}
                    {theme.scroll && <span style={{flex:1,height:1,background:theme.border}}/>}
                  </div>
                  {group.map(s => {
                    const active = currentId === s.id;
                    return (
                      <div key={s.id} data-session={s.id} style={{
                        display:'flex',alignItems:'center',borderRadius:round,marginBottom:6,paddingRight:drawer ? 0 : 4,
                        background:active ? theme.primarySoft : theme.surface,
                        border:'1px solid '+(active ? accent : theme.border),backdropFilter:theme.glass?'blur(18px)':'none',
                      }}>
                        <button aria-label={s.title} aria-current={active ? 'true' : undefined} onClick={()=>onSelect(s.id)}
                          style={{flex:1,minWidth:0,textAlign:'left',padding:'11px 10px',display:'grid',gap:6,gridTemplateColumns:'minmax(0,1fr)'}}>
                          <span style={{display:'flex',alignItems:'center',gap:6}}>
                            <span className="qh-truncate" style={{fontSize:13,fontWeight:700,color:active ? accent : theme.text}}>{s.title}</span>
                            {active && <span style={{fontSize:10,fontWeight:600,color:accent,flexShrink:0}}>当前</span>}
                            <span className="tnum" style={{marginLeft:'auto',fontSize:10.5,color:theme.textSub,flexShrink:0}}>{s.time}</span>
                          </span>
                          <span className="qh-truncate" style={{color:theme.textSub,fontSize:11.5}}>{s.preview}</span>
                        </button>
                        {!drawer && <button aria-label={'管理会话：'+s.title} style={square}
                          onClick={()=>{setName(s.title);setAction({id:s.id,mode:'menu'});}}><UiIcon name="more" size={18}/></button>}
                      </div>
                    );
                  })}
                </section>
              );
            })}
          </div>
        </div>
        {target && (
          <div onClick={e=>{if(e.target===e.currentTarget)close();}} style={{position:'absolute',inset:0,
            display:'flex',alignItems:'flex-end',background:'#051c2366'}}>
            <div role="dialog" aria-label="会话操作" aria-modal="true" className="qh-spring-up" style={{
              width:'100%',display:'grid',gap:9,padding:'18px 16px 24px',background:theme.canvas,
              borderRadius:round+'px '+round+'px 0 0',borderTop:'1px solid '+theme.borderStrong}}>
              <b style={{fontSize:15,overflowWrap:'anywhere'}}>{action.mode==='rename' ? '重命名会话' :
                action.mode==='delete' ? '删除「'+target.title+'」？' : target.title}</b>
              {action.mode==='menu' ? <>
                <button autoFocus style={menuBtn} onClick={()=>{onChange(target.id,{pinned:!target.pinned});close();}}>
                  <UiIcon name="pin" size={16}/>{target.pinned?'取消置顶':'置顶'}</button>
                <button style={menuBtn} onClick={()=>setAction({...action,mode:'rename'})}><UiIcon name="edit" size={16}/>重命名</button>
                <button style={{...menuBtn,color:theme.expense}} onClick={()=>setAction({...action,mode:'delete'})}><UiIcon name="trash" size={16}/>删除会话</button>
                <button style={{...menuBtn,background:'transparent'}} onClick={close}>取消</button>
              </> : (
                <form style={{display:'grid',gap:13}} onSubmit={e=>{
                  e.preventDefault();
                  if (action.mode==='rename') {
                    if (!name.trim()) return;
                    onChange(target.id,{title:name.trim()});
                  } else onDelete(target.id);
                  close();
                }}>
                  {action.mode==='rename' ?
                    <div style={field}><input aria-label="会话名称" autoFocus maxLength={32} value={name}
                      onFocus={e=>e.target.select()} onChange={e=>setName(e.target.value)} style={inputStyle}/></div>
                    : <p style={{fontSize:12,lineHeight:1.6,color:theme.textSub}}>会话删除后无法恢复，已入账的账单会保留。</p>}
                  <div style={{display:'flex',gap:9}}>
                    <button autoFocus={action.mode==='delete'} type="button" style={menuBtn} onClick={close}>取消</button>
                    <button type="submit" disabled={action.mode==='rename' && !name.trim()}
                      style={{...menuBtn,background:action.mode==='delete'? theme.expense : theme.primaryGrad,
                        color:action.mode==='delete' ? (theme.dark ? theme.canvas : 'white') : theme.onPrimary,opacity:action.mode==='rename'&&!name.trim() ? .5 : 1}}>
                      {action.mode==='rename'?'保存':'确认删除'}</button>
                  </div>
                </form>
              )}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

function AiChatScreen({ theme, messages, sessionTitle, input, setInput, onNewSession, onHistory, activeProvider, activeLedger, onOpenLedgerDrawer, onSend, onUndo, onEditEntry, onOpenManual, onVoice, thinking }) {
  const toolStyle = {
    width: 30, height: 30, flexShrink: 0, display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
    borderRadius: theme.scroll ? 3 : theme.dark ? 9 : 16,
    color: theme.scroll ? theme.primary : theme.glass ? '#00687d' : theme.primary,
    background: theme.surfaceSoft, border: '1px solid ' + theme.border,
  };
  const [openTok, setOpenTok] = useState({});
  const scrollRef = useRef(null);

  useEffect(() => {
    if (scrollRef.current && (messages.length > 4 || thinking)) {
      scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
    }
  }, [messages.length, thinking]);

  const submit = () => {
    const t = input.trim();
    if (!t) return;
    onSend(t);
    setInput('');
  };

  const renderUsage = (u, msgId) => {
    if (!u) return null;
    const isOpen = !!openTok[msgId];
    return (
      <div style={{ marginTop: 7, borderTop: `1px solid ${theme.border}`, paddingTop: 6 }}>
        <button
          onClick={() => setOpenTok(p => ({ ...p, [msgId]: !p[msgId] }))}
          style={{ width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: 10.5, color: theme.textMute }}
        >
          <span className="tnum">{u.total.toLocaleString()} tok · 缓存 {u.cacheHit}% · ≈¥{u.cost.toFixed(4)}</span>
          <span style={{ transform: isOpen ? 'rotate(180deg)' : 'none', transition: 'transform 0.22s' }}>▾</span>
        </button>
        <div className={`qh-acc ${isOpen ? 'open' : ''}`}>
          <div>
            <div style={{
              marginTop: 6, padding: '7px 9px', borderRadius: theme.innerRadius - 2,
              background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
              fontSize: 10.5, color: theme.textSub, display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '3px 10px',
            }}>
              <span className="tnum">输入 <b style={{ color: theme.text }}>{u.prompt}</b></span>
              <span className="tnum">缓存 <b style={{ color: theme.income }}>{u.cached} ({u.cacheHit}%)</b></span>
              <span className="tnum">输出 <b style={{ color: theme.text }}>{u.completion}</b></span>
              <span className="tnum">估算 <b style={{ color: theme.text }}>¥{u.cost.toFixed(4)}</b></span>
              <span style={{ gridColumn: '1 / -1', color: theme.textMute, marginTop: 1 }}>{u.model} · {u.latency}s</span>
            </div>
          </div>
        </div>
      </div>
    );
  };

  // Unified balanced 50/50 Undo / Edit bar using STRICT theme tokens
  const renderActionBar = (m) => {
    const primaryCtaBg = theme.primaryGrad;
    const primaryCtaColor = theme.onPrimary;
    return (
      <div style={{ display: 'flex', gap: 8, marginTop: 9 }}>
        {m.undone ? (
          <button onClick={() => onUndo(m.id)} className="qh-tap" style={{
            flex: 1, height: 34, borderRadius: theme.innerRadius,
            background: theme.primarySoft, color: theme.primary,
            border: `1px solid ${theme.borderStrong}`, fontSize: 12, fontWeight: 700,
          }}>重新入账</button>
        ) : (
          <>
            <button onClick={() => onUndo(m.id)} className="qh-tap" style={{
              flex: 1, height: 34, borderRadius: theme.innerRadius,
              background: theme.btnSecBg, border: `1px solid ${theme.btnSecBorder}`,
              color: theme.btnSecText, fontSize: 12, fontWeight: 600,
              display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 5,
            }}>
              <UiIcon name="undo" size={13} color={theme.btnSecText} />撤销
            </button>
            <button onClick={() => onEditEntry(m.drafts[0])} className="qh-tap" style={{
              flex: 1, height: 34, borderRadius: theme.innerRadius,
              background: primaryCtaBg, color: primaryCtaColor,
              fontSize: 12, fontWeight: 700,
              display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 5,
            }}>
              <UiIcon name="edit" size={13} color={primaryCtaColor} />编辑
            </button>
          </>
        )}
      </div>
    );
  };

  const renderThinking = () => {
    if (!thinking) return null;
    if (theme.id === 'xuantian') {
      return (
        <div className="qh-spring-up" style={{ marginLeft: 18, padding: '10px 12px', borderRadius: 12, background: theme.surface, border: `1px solid ${theme.borderStrong}` }}>
          <div style={{ fontSize: 11, color: theme.primary, fontWeight: 600, marginBottom: 6 }}>星轨解析中…</div>
          <div className="qh-shimmer-bar" style={{ height: 3, borderRadius: 99, background: 'linear-gradient(90deg, transparent, #DFC080, transparent)' }} />
        </div>
      );
    }
    if (theme.id === 'sujian') {
      return (
        <div className="qh-spring-up" style={{ padding: '10px 12px', borderTop: `1.5px solid ${theme.primary}`, background: theme.surface }}>
          <span className="serif" style={{ fontSize: 12, color: theme.textSub }}>落笔核算中…</span>
        </div>
      );
    }
    return (
      <div className="qh-spring-up" style={{
        padding: '10px 12px', borderRadius: theme.cardRadius,
        background: theme.surface, border: `1px solid ${theme.border}`,
        backdropFilter: theme.glass ? 'blur(20px)' : 'none',
      }}>
        <div className="qh-shimmer-bar" style={{
          height: 10, width: '68%', borderRadius: 99,
          background: theme.glass
            ? 'linear-gradient(90deg, rgba(13,133,150,0.12), rgba(36,155,224,0.34), rgba(13,133,150,0.12))'
            : 'linear-gradient(90deg, #E3F0EB, #C4E2D8, #E3F0EB)',
        }} />
      </div>
    );
  };

  const sessionActions = (
    <div style={{display:'flex', gap:5, flexShrink:0}}>
      {[
        ['历史会话', 'history', onHistory],
        ['新建会话', 'newChat', onNewSession],
      ].map(([label, icon, action]) => (
        <button key={label} className="qh-tap" aria-label={label} title={label} onClick={action}
          style={{...toolStyle, width:32, height:32, background:theme.glass ? theme.surface : theme.surfaceSoft,
            color:theme.scroll && icon==='newChat' ? theme.highlight : toolStyle.color}}>
          <UiIcon name={icon} size={19}/>
        </button>
      ))}
    </div>
  );
  const status = (
    <div data-chat-status="" style={{
      display:'flex', alignItems:'center', justifyContent:'space-between', gap:5, whiteSpace:'nowrap',
      fontSize:10.5, color:theme.textSub, padding:theme.scroll || theme.dark ? '4px 0' : '3px 8px 3px 3px',
      border:theme.scroll || theme.dark ? 0 : '1px solid '+theme.border,
      borderTop:theme.dark ? '1px solid '+theme.borderStrong : undefined,
      borderBottom:'1px solid '+theme.border, borderRadius:theme.scroll || theme.dark ? 0 : 20,
      background:theme.scroll || theme.dark ? 'transparent' : theme.surface,
      backdropFilter:theme.glass ? 'blur(18px)' : 'none',
    }}>
      <button onClick={onOpenLedgerDrawer} className="qh-tap" style={{
        display:'flex', alignItems:'center', gap:3, minWidth:0, padding:'5px 7px', borderRadius:toolStyle.borderRadius,
        background:theme.primarySoft, color:theme.scroll ? theme.highlight : toolStyle.color, fontSize:11, fontWeight:700,
      }}>
        <span className="qh-truncate">{activeLedger.name}</span> ▾
      </button>
      <span style={{display:'flex', alignItems:'center', gap:4}}>
        月支 <AmountText value={activeLedger.monthExp ?? 2468.70} size={12.5} weight={700} color={theme.dark ? theme.primary : theme.text}/>
      </span>
    </div>
  );

  /* 4 DISTINCT TOP HEADERS + STATUS STRIPS */
  const renderHeader = () => {
    if (theme.id === 'qingbi') {
      // Twin Floating Liquid Glass Islands
      return (
        <div style={{ padding: '6px 12px 8px', display: 'flex', flexDirection: 'column', gap: 7, position: 'relative', zIndex: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6 }}>
            <div style={{
              display: 'inline-flex', alignItems: 'center', gap: 5, padding: '3px 8px 3px 4px', borderRadius: 999,
              background: 'rgba(255,255,255,0.72)', backdropFilter: 'blur(22px) saturate(190%)',
              border: '1.2px solid rgba(255,255,255,0.95)', boxShadow: '0 6px 16px rgba(13,133,150,0.14)',
              whiteSpace: 'nowrap', flexShrink: 0,
            }}>
              <img src={MASCOT_DATA_URL} alt="" style={{ width: 22, height: 22, borderRadius: '50%', objectFit: 'cover', flexShrink: 0 }} />
              <span style={{ fontSize: 12.5, fontWeight: 800, color: theme.text, whiteSpace: 'nowrap' }}>清欢智记</span>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3, padding: '2px 6px', borderRadius: 999, background: 'rgba(255,255,255,0.86)', fontSize: 10, fontWeight: 700, color: theme.primary, whiteSpace: 'nowrap' }}>
                <ProviderLogo id={activeProvider.id} size={12} />{activeProvider.name}
              </span>
            </div>
            {sessionActions}
          </div>
          {status}
        </div>
      );
    }

    if (theme.id === 'xuantian') {
      // Precision Gilded Instrument Header (Zero pill clutter)
      return (
        <div style={{ padding: '6px 14px 8px', position: 'relative', zIndex: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <img src={MASCOT_DATA_URL} alt="" style={{ width: 24, height: 24, borderRadius: '50%', border: '1px solid rgba(223,192,128,0.55)' }} />
              <span style={{ fontSize: 14, fontWeight: 700, letterSpacing: 0.4, color: theme.text }}>清欢智记</span>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, padding: '2px 7px', borderRadius: 6, background: theme.primarySoft, border: `1px solid ${theme.borderStrong}`, fontSize: 10, fontWeight: 700, color: theme.primary }}>
                <ProviderLogo id={activeProvider.id} size={12} />{activeProvider.name}
              </span>
            </div>
            {sessionActions}
          </div>
          {status}
        </div>
      );
    }

    if (theme.id === 'sujian') {
      // Editorial Scroll Masthead (Ink Rules + Serif + Cinnabar Seal Ledger Pill)
      return (
        <div style={{ padding: '6px 14px 8px', position: 'relative', zIndex: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', paddingBottom: 7, borderBottom: `1.5px solid ${theme.primary}` }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <img src={MASCOT_DATA_URL} alt="" style={{ width: 24, height: 24, borderRadius: 4, border: `1px solid ${theme.borderStrong}` }} />
              <span className="serif" style={{ fontSize: 15, fontWeight: 700, color: theme.text }}>清欢智记</span>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, padding: '2px 6px', borderRadius: 3, background: theme.surfaceSoft, border: `1px solid ${theme.border}`, fontSize: 10, fontWeight: 600, color: theme.textSub }}>
                <ProviderLogo id={activeProvider.id} size={12} />{activeProvider.name}
              </span>
            </div>
            {sessionActions}
          </div>
          {status}
        </div>
      );
    }

    // 云岫玉露 · 玉雾柔和眉栏
    return (
      <div style={{ padding: '6px 14px 8px', position: 'relative', zIndex: 10 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 7, gap: 6 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6, whiteSpace: 'nowrap', flexShrink: 0 }}>
            <img src={MASCOT_DATA_URL} alt="" style={{ width: 24, height: 24, borderRadius: '50%', border: '1.2px solid rgba(184,146,75,0.45)', flexShrink: 0 }} />
            <span className="serif" style={{ fontSize: 13.5, fontWeight: 700, color: theme.text, whiteSpace: 'nowrap' }}>清欢智记</span>
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3, padding: '2px 6px', borderRadius: 999, background: theme.primarySoft, fontSize: 10, fontWeight: 700, color: theme.primary, whiteSpace: 'nowrap' }}>
              <ProviderLogo id={activeProvider.id} size={12} />{activeProvider.name}
            </span>
          </div>
          {sessionActions}
        </div>
        {status}
      </div>
    );
  };

  /* 4 DISTINCT AI CARD ARCHITECTURES (with Per-Entry Click-to-Edit + Ledger Badge) */
  const renderAiCard = (m) => {
    const renderEntryRow = (d, idx, rowStyle) => (
      <div
        key={d.id}
        data-entry-id={d.id}
        onClick={() => !m.undone && onEditEntry(d)}
        className="qh-tap"
        style={{
          display: 'flex', alignItems: 'center', gap: 9, cursor: m.undone ? 'default' : 'pointer',
          opacity: m.undone ? 0.5 : 1, ...rowStyle,
        }}
      >
        <EntryIcon item={d} theme={theme} size={ICON_SIZE.list} />
        <div style={{ flex: 1, minWidth: 0 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
            <span style={{ fontSize: 12.5, fontWeight: 700, color: theme.text, textDecoration: m.undone ? 'line-through' : 'none', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {d.title}
            </span>
          </div>
          <div style={{ fontSize: 10.5, color: theme.textMute, marginTop: 1.5, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {d.sub} · {d.account}
          </div>
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-end', flexShrink: 0 }}>
          <AmountText value={d.amount} sign="-" size={13.5} weight={700} color={m.undone ? theme.textMute : theme.expense} />
        </div>
      </div>
    );

    if (m.kind === 'summary') {
      const boxBg = theme.surfaceSoft;
      return (
        <div className="qh-spring-up" style={{
          padding: '11px 12px', borderRadius: theme.cardRadius,
          background: theme.surface,
          backdropFilter: theme.glass ? 'blur(22px) saturate(190%)' : 'none',
          border: `1px solid ${theme.border}`,
          borderTop: theme.scroll ? `1.5px solid ${theme.primary}` : undefined,
          boxShadow: theme.cardShadow,
        }}>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
            {m.items.map((it, i) => (
              <div key={i} style={{ padding: '8px 10px', borderRadius: theme.innerRadius, background: boxBg, border: `1px solid ${theme.border}` }}>
                <div style={{ fontSize: 10.5, color: theme.textSub }}>{it.label} · {it.pct}</div>
                <div style={{ marginTop: 3 }}>
                  <AmountText value={it.val} size={15} weight={800} color={theme.id === 'xuantian' ? theme.primary : theme.text} />
                </div>
              </div>
            ))}
          </div>
          {renderUsage(m.usage, m.id)}
        </div>
      );
    }

    // 1. 玄天星象 · 星轨时间轴终端卡
    if (theme.id === 'xuantian') {
      const cardLedger = m.drafts[0]?.ledgerName || activeLedger.name;
      return (
        <div className="qh-spring-up" style={{ position: 'relative', paddingLeft: 12 }}>
          <div style={{ position: 'absolute', left: 4, top: 8, bottom: 4, width: 1, background: 'linear-gradient(180deg, rgba(223,192,128,0.6), rgba(223,192,128,0.08))' }} />
          <div style={{ position: 'absolute', left: 1, top: 10, width: 7, height: 7, borderRadius: '50%', background: m.undone ? theme.textMute : theme.primary, boxShadow: m.undone ? 'none' : '0 0 8px rgba(223,192,128,0.7)' }} />
          <div style={{
            padding: '10px 11px', borderRadius: theme.cardRadius,
            background: theme.surface, border: `1px solid ${theme.borderStrong}`, boxShadow: theme.cardShadow,
          }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 7 }}>
              <span style={{ fontSize: 11, fontWeight: 700, color: theme.primary, letterSpacing: 0.3 }}>星轨入账 · {cardLedger}</span>
              <span style={{ fontSize: 10, fontWeight: 600, color: m.undone ? theme.textMute : theme.income }}>
                {m.undone ? '已撤销' : '✓ 已入账'}
              </span>
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              {m.drafts.map((d, i) => renderEntryRow(d, i, {
                padding: '7px 8px', borderRadius: theme.innerRadius,
                background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
              }))}
            </div>
            {renderActionBar(m)}
            {renderUsage(m.usage, m.id)}
          </div>
        </div>
      );
    }

    // 2. 素笺道卷 · 竖格验算手笺 + 朱砂方印
    if (theme.id === 'sujian') {
      const cardLedger = m.drafts[0]?.ledgerName || activeLedger.name;
      return (
        <div className="qh-spring-up" style={{
          padding: '10px 12px', borderRadius: theme.cardRadius, position: 'relative',
          background: theme.surface, border: `1px solid ${theme.border}`,
          borderTop: `2px solid ${theme.primary}`,
        }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 7 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <div style={{ width: 16, height: 2, background: theme.highlight }} />
              <span style={{ fontSize: 10.5, fontWeight: 600, color: theme.textSub }}>{cardLedger}</span>
            </div>
            <span className={m.undone ? '' : 'qh-stamp-pop'} style={{
              fontSize: 10, fontWeight: 700, padding: '1px 6px', borderRadius: 2,
              border: `1.3px solid ${m.undone ? theme.textMute : theme.highlight}`,
              color: m.undone ? theme.textMute : theme.highlight,
            }}>{m.undone ? '已撤销' : '已入账'}</span>
          </div>
          <div style={{ display: 'flex', flexDirection: 'column' }}>
            {m.drafts.map((d, i) => renderEntryRow(d, i, {
              padding: '7px 0',
              borderTop: i > 0 ? `1px dashed ${theme.border}` : 'none',
            }))}
          </div>
          {renderActionBar(m)}
          {renderUsage(m.usage, m.id)}
        </div>
      );
    }

    // 3. 青碧琉璃 · Liquid Glass 悬浮晶卡
    if (theme.id === 'qingbi') {
      const cardLedger = m.drafts[0]?.ledgerName || activeLedger.name;
      return (
        <div className="qh-spring-up" style={{
          padding: '10px', borderRadius: theme.cardRadius,
          background: theme.surface, backdropFilter: 'blur(24px) saturate(195%)', WebkitBackdropFilter: 'blur(24px) saturate(195%)',
          border: `1.2px solid ${theme.border}`, boxShadow: theme.cardShadow,
        }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 3px 7px' }}>
            <span style={{ fontSize: 11.5, fontWeight: 700, color: theme.primary }}>实时入账 · {cardLedger}</span>
            <span style={{ fontSize: 10, fontWeight: 700, padding: '2px 8px', borderRadius: 999, background: 'rgba(255,255,255,0.75)', color: m.undone ? theme.textMute : theme.income }}>
              {m.undone ? '已撤销' : '已入账'}
            </span>
          </div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            {m.drafts.map((d, i) => renderEntryRow(d, i, {
              padding: '8px 9px', borderRadius: theme.innerRadius,
              background: 'rgba(255,255,255,0.68)', border: '1px solid rgba(255,255,255,0.94)',
            }))}
          </div>
          {renderActionBar(m)}
          {renderUsage(m.usage, m.id)}
        </div>
      );
    }

    // 4. 云岫玉露 · 金眉玉签卡
    const cardLedger = m.drafts[0]?.ledgerName || activeLedger.name;
    return (
      <div className="qh-spring-up" style={{
        padding: '10px 12px', borderRadius: theme.cardRadius, position: 'relative', overflow: 'hidden',
        background: theme.surface, border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow,
      }}>
        <div style={{ position: 'absolute', top: 0, left: 18, right: 18, height: 2, background: 'linear-gradient(90deg, transparent, rgba(184,146,75,0.58), transparent)' }} />
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 7 }}>
          <span className="serif" style={{ fontSize: 12, fontWeight: 700, color: theme.text }}>玉签入账 · <span style={{ fontFamily: 'inherit', fontSize: 10.5, fontWeight: 600, color: theme.textSub }}>{cardLedger}</span></span>
          <span style={{ fontSize: 10, fontWeight: 700, padding: '2px 8px', borderRadius: 999, background: theme.primarySoft, color: m.undone ? theme.textMute : theme.income }}>
            {m.undone ? '已撤销' : '✓ 已入账'}
          </span>
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
          {m.drafts.map((d, i) => renderEntryRow(d, i, {
            padding: '7px 8px', borderRadius: theme.innerRadius,
            background: theme.surfaceSoft,
          }))}
        </div>
        {renderActionBar(m)}
        {renderUsage(m.usage, m.id)}
      </div>
    );
  };

  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position: 'relative', zIndex: 5 }}>
      {renderHeader()}

      <div ref={scrollRef} aria-label={sessionTitle} role="log" className="no-sb" style={{ flex: 1, overflowY: 'auto', padding: '4px 12px 10px', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {!messages.length && (
          <div style={{margin:'auto', textAlign:'center', color:theme.textSub, maxWidth:'95%'}}>
            <Icon3D name="chats3d" themeId={theme.id} size={54}/>
            <div className={theme.scroll ? 'serif' : ''} style={{fontWeight:700,fontSize:16,color:theme.text,margin:'8px 0',overflowWrap:'anywhere'}}>{sessionTitle}</div>
            <div style={{fontSize:12}}>记一笔，或查查最近的开销</div>
          </div>
        )}
        {messages.map(m => (
          m.role === 'user' ? (
            <div key={m.id} style={{ display: 'flex', justifyContent: 'flex-end' }}>
              <div style={{
                maxWidth: '82%', overflowWrap:'anywhere', padding: '9px 13px',
                borderRadius: theme.scroll ? '4px 4px 1px 4px' : '18px 18px 5px 18px',
                background: theme.userBubbleBg, color: theme.userBubbleText,
                border: theme.userBubbleBorder,
                fontSize: 12.5, lineHeight: 1.48, fontWeight: 500,
                boxShadow: theme.scroll ? 'none' : '0 4px 12px rgba(0,0,0,0.08)',
              }}>{m.text}</div>
            </div>
          ) : (
            <div key={m.id} style={{ width: '100%' }}>{renderAiCard(m)}</div>
          )
        ))}
        {renderThinking()}
      </div>

      {/* Unified Single-Layer Composer (Manual Keypad + Receipt Camera + Input + Mic + Send) */}
      <div style={{ padding: '4px 12px 10px', flexShrink: 0 }}>
        <div style={{
          display: 'flex', alignItems: 'center', gap: 6, padding: '5px 6px 5px 7px',
          borderRadius: theme.scroll ? 5 : theme.dark ? 13 : 999,
          background: theme.surface,
          backdropFilter: theme.glass ? 'blur(24px) saturate(190%)' : 'none',
          border: `1.2px solid ${theme.borderStrong}`,
          boxShadow: theme.scroll ? 'none' : theme.cardShadow,
        }}>
          <button onClick={() => onOpenManual()} className="qh-tap" aria-label="手动记一笔" style={toolStyle}>
            <UiIcon name="keypad" size={18} />
          </button>
          <button onClick={() => onSend('小票识图：瑞幸咖啡 32 微信零钱通')} className="qh-tap" aria-label="拍小票" style={toolStyle}>
            <UiIcon name="camera" size={18} />
          </button>

          <input
            value={input}
            onChange={e => setInput(e.target.value)}
            onKeyDown={e => { if (e.key === 'Enter' && !e.nativeEvent.isComposing) submit(); }}
            placeholder="记一笔，或问账目…"
            style={{ flex: 1, minWidth: 0, border: 'none', background: 'transparent', fontSize: 12.5, color: theme.text }}
          />

          <button onClick={onVoice} className="qh-tap" aria-label="语音" style={{
            width: 28, height: 28, borderRadius: '50%', color: theme.textSub,
            display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0,
          }}><UiIcon name="mic" size={15} color={theme.textSub} /></button>

          <button onClick={submit} className="qh-tap" aria-label="发送" style={{
            height: 30, minWidth: theme.scroll ? 44 : 30, padding: theme.scroll ? '0 10px' : 0,
            borderRadius: theme.scroll ? 3 : '50%',
            background: input.trim()
              ? (theme.scroll ? theme.highlight : theme.primaryGrad)
              : theme.primarySoft,
            color: input.trim()
              ? (theme.scroll ? '#FAF7F0' : theme.onPrimary)
              : theme.primary,
            fontSize: 11.5, fontWeight: 700,
            display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0,
          }}>
            {theme.scroll ? '记下' : <UiIcon name="send" size={15} color={input.trim() ? theme.onPrimary : theme.primary} />}
          </button>
        </div>
      </div>
    </div>
  );
}

/* ================================================================
   13. MANUAL BOOKKEEPING SHEET (记一笔 · 多选在用账本 + 3D 分类 + 转出→转入 + 独立备注)
================================================================ */
function HighCardinalityDrawer({ theme, kind, value, onSelect, onClose }) {
  const [q, setQ] = useState('');
  const isAcc = kind === 'account' || kind === 'transferTo';
  const freq = isAcc ? FREQ_ACCOUNTS : FREQ_PEOPLE;
  const all = isAcc ? ALL_ACCOUNTS : ALL_PEOPLE;
  const filtered = all.filter(it => !q.trim() || it.name.includes(q.trim()) || (it.full && it.full.includes(q.trim())));
  const groups = useMemo(() => {
    const map = {};
    filtered.forEach(it => { (map[it.group] = map[it.group] || []).push(it); });
    return Object.entries(map);
  }, [filtered]);

  return (
    <div className="qh-fade-in" onClick={onClose} style={{ position: 'absolute', inset: 0, zIndex: 75, background: 'rgba(6,16,18,0.46)', backdropFilter: 'blur(8px)', display: 'flex', flexDirection: 'column', justifyContent: 'flex-end' }}>
      <div className="qh-spring-up" onClick={e => e.stopPropagation()} style={{
        background: theme.surfaceSolid, borderTop: `1px solid ${theme.border}`,
        borderRadius: theme.scroll ? '6px 6px 0 0' : '24px 24px 0 0',
        padding: '12px 14px 16px', maxHeight: '72%', display: 'flex', flexDirection: 'column', color: theme.text,
      }}>
        <div style={{ width: 34, height: 4, borderRadius: 99, background: theme.borderStrong, margin: '0 auto 10px' }} />
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: 14.5, fontWeight: 700, marginBottom: 9 }}>
          {kind === 'transferTo' ? '选择转入账户' : isAcc ? (onSelect ? '支付方式' : '账户管理') : '关联人'}
          <button aria-label="关闭列表" onClick={onClose} style={{ padding: 5 }}>
            <UiIcon name="close" size={ICON_SIZE.toolbar} color={theme.textSub} />
          </button>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 7, padding: '8px 10px', marginBottom: 10, borderRadius: theme.innerRadius, background: theme.surfaceSoft, border: `1px solid ${theme.border}` }}>
          <UiIcon name="search" size={14} color={theme.textMute} />
          <input value={q} onChange={e => setQ(e.target.value)} placeholder={isAcc ? '搜索账户' : '搜索关联人'} style={{ flex: 1, border: 'none', background: 'transparent', fontSize: 12.5, color: theme.text }} />
        </div>
        <div className="no-sb" style={{ overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
          {onSelect && !q && (
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
              {freq.map(it => {
                const picked = value === it.name;
                return (
                  <button key={it.id} onClick={() => { onSelect(it.name); onClose(); }} className="qh-tap" style={{
                    padding: '6px 10px', borderRadius: theme.scroll ? 3 : 999, fontSize: 11.5, fontWeight: picked ? 700 : 600,
                    background: picked ? (theme.scroll ? theme.primary : theme.primaryGrad) : theme.surfaceSoft,
                    color: picked ? (theme.scroll ? '#FAF7F0' : theme.onPrimary) : theme.text,
                    border: `1px solid ${picked ? 'transparent' : theme.border}`,
                  }}>{it.name}</button>
                );
              })}
            </div>
          )}
          {groups.map(([g, list]) => (
            <div key={g}>
              <div style={{ fontSize: 10.5, fontWeight: 700, color: theme.textMute, marginBottom: 5 }}>{g}</div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                {list.map(it => {
                  const picked = value === it.name;
                  return (
                    <button key={it.id} disabled={!onSelect} onClick={() => { onSelect(it.name); onClose(); }} className="qh-tap" style={{
                      padding: '8px 10px', borderRadius: theme.innerRadius, textAlign: 'left',
                      background: picked ? theme.primarySoft : 'transparent',
                      border: `1px solid ${picked ? theme.primary : theme.border}`,
                      display: 'flex', alignItems: 'center', justifyContent: 'space-between',
                      fontSize: 12.5, fontWeight: picked ? 700 : 500, color: theme.text,
                    }}>
                      <span>{it.full || it.name}</span>
                      {picked && <UiIcon name="check" size={14} color={theme.primary} />}
                    </button>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

const IconSettings = React.createContext(null);
const PRIMARY_ICONS = Object.fromEntries(Object.values(CATEGORIES).flat().map(c => [c.id, c.icon]));
function IconPreferences({ children }) {
  const [overrides, setOverrides] = useState({});
  const [recent, setRecent] = useState([]);
  const iconFor = (cat, sub) => overrides[sub ? cat + '/' + sub : cat] ||
    (sub && SUB_ICONS[sub]) || overrides[cat] || PRIMARY_ICONS[cat] || cat;
  const apply = (key, name) => {
    setOverrides(prev => ({ ...prev, [key]: name }));
    if (name) setRecent(prev => [name, ...prev.filter(item => item !== name)].slice(0, 12));
  };
  return <IconSettings.Provider value={{ iconFor, recent, apply }}>{children}</IconSettings.Provider>;
}

function EntryIcon({ item, theme, size, active }) {
  const { iconFor } = React.useContext(IconSettings);
  return <Icon3D name={iconFor(item.catId, item.sub)} themeId={theme.id} size={size} active={active} />;
}

function IconPicker({ theme, cat, sub, onClose }) {
  const { iconFor, recent, apply } = React.useContext(IconSettings);
  const [target, setTarget] = useState('sub');
  const [group, setGroup] = useState('全部');
  const [query, setQuery] = useState('');
  const [choice, setChoice] = useState(iconFor(cat.id, sub));
  const child = target === 'sub';
  const fallback = child ? SUB_ICONS[sub] : cat.icon;
  const label = child ? sub : cat.name;
  const term = query.trim().toLowerCase();
  const all = Object.keys(MINIATURES);
  const source = group === '最近' ? recent : ICON_GROUPS[group] || all;
  const results = term ? all.filter(id => {
    const art = MINIATURES[id];
    return (art.group + art.keywords).toLowerCase().includes(term);
  }) : source;
  const accent = theme.scroll ? theme.highlight : theme.primary;
  const action = theme.scroll ? theme.highlight : theme.primaryGrad;
  const radius = theme.scroll ? 3 : theme.glass ? 24 : theme.dark ? 9 : 15;
  return (
    <div role="dialog" aria-label="分类图标" className="qh-spring-up" style={{
      position: 'absolute', inset: 0, zIndex: 70, display: 'flex', flexDirection: 'column',
      background: theme.backdropCss, padding: '4px 12px 14px', gap: 9, color: theme.text,
    }}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <button aria-label="取消换图" onClick={onClose} style={{ width: 42, padding: 6 }}><UiIcon name="back" /></button>
        <b style={{ fontSize: 15 }}>分类图标</b>
        <button style={{ fontSize: 12, fontWeight: 600, color: accent, width: 42 }} onClick={() => setChoice(fallback)}>还原</button>
      </div>
      <div style={{ display: 'flex', gap: 7 }}>
        {[['primary', '一级', cat.name, iconFor(cat.id)], ['sub', '二级', sub, iconFor(cat.id, sub)]].map(([id, level, title, saved]) => {
          const active = target === id;
          return (
            <button key={id} aria-label={level + '分类图标'} aria-pressed={active}
              onClick={() => { if (!active) { setTarget(id); setChoice(saved); } }}
              style={{ flex: 1, display: 'flex', alignItems: 'center', gap: 7, textAlign: 'left',
                padding: '10px 7px', background: active ? theme.surfaceSolid : theme.surfaceSoft, borderRadius: radius,
                border: '1.5px solid ' + (active ? accent : theme.border), boxShadow: active ? theme.cardShadow : 'none' }}>
              <Icon3D name={active ? choice : saved} themeId={theme.id} size={38} active={active} />
              <div><div style={{ fontSize: 10, color: active ? accent : theme.textSub }}>{level}分类</div>
                <b style={{ fontSize: 12 }}>{title}</b></div>
            </button>
          );
        })}
      </div>
      <div style={{ display: 'flex', gap: 6, alignItems: 'center', background: theme.surface, borderRadius: radius,
        padding: '0 10px', minHeight: 36, border: '1px solid ' + theme.borderStrong }}>
        <UiIcon name="search" size={16} color={theme.textSub} />
        <input aria-label="搜索图标" placeholder="搜索图标，如咖啡、通勤" value={query} onChange={e => setQuery(e.target.value)}
          style={{ background: 'transparent', color: theme.text, fontSize: 12, border: 0, minWidth: 0, flex: 1 }} />
        {query && <button aria-label="清空搜索" onClick={() => setQuery('')}><UiIcon name="close" /></button>}
      </div>
      <div style={{ display: 'flex', gap: 6, alignItems: 'center', fontSize: 12 }}>
        {['全部', '最近'].map(tab => <button key={tab} aria-pressed={!term && group === tab}
          onClick={() => { setQuery(''); setGroup(tab); }} style={{ padding: '6px 11px', borderRadius: radius,
            background: !term && group === tab ? theme.primarySoft : 'transparent',
            color: !term && group === tab ? accent : theme.textSub, fontSize: 12, fontWeight: 700 }}>
          {tab === '最近' ? '最近使用' : tab}</button>)}
        <select aria-label="图标分组" value={group in ICON_GROUPS && !term ? group : ''}
          style={{ background: theme.surfaceSolid, color: theme.text, border: '1px solid ' + theme.borderStrong, padding: '5px 7px', fontSize: 12, borderRadius: radius }}
          onChange={e => { setGroup(e.target.value || '全部'); setQuery(''); }}>
          <option value="">分组</option>
          {Object.keys(ICON_GROUPS).map(g => <option key={g}>{g}</option>)}
        </select>
        <span className="tnum" style={{ marginLeft: 'auto', color: theme.textSub, fontSize: 11 }}>{results.length} 款</span>
      </div>
      <div key={term + group} className="no-sb" style={{ flex: 1, overflowY: 'auto', minHeight: 0 }}>
        {!results.length && <div style={{ fontSize: 13, color: theme.textSub, textAlign: 'center', paddingTop: 60 }}>
          {term ? '未找到相关图标' : '还没有使用记录'}</div>}
        {(term || group !== '全部' ? [[term ? '搜索结果' : group, results]] : Object.entries(ICON_GROUPS)).map(([title, names]) =>
          <div key={title}>
            {group === '全部' && !term && <div style={{ margin: '4px 3px 6px', fontSize: 12, fontWeight: 700, color: theme.textSub }}>{title}</div>}
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, minmax(0,1fr))', gap: '3px 2px', marginBottom: 10 }}>
              {names.map(name => <button data-choice={name} key={name} aria-pressed={choice === name}
                onClick={() => setChoice(name)} style={{
                  display: 'flex', alignItems: 'center', flexDirection: 'column', justifyContent: 'center', gap: 3,
                  padding: '5px 0', borderRadius: theme.innerRadius, background: choice === name ? theme.primarySoft : 'transparent',
                  border: '1px solid ' + (choice === name ? accent : 'transparent'),
                  fontSize: 11, color: choice === name ? accent : theme.text, fontWeight: choice === name ? 700 : 500,
                }}>
                <Icon3D name={name} themeId={theme.id} size={36} active={choice === name} />{name}
              </button>)}
            </div>
          </div>)}
      </div>
      <button onClick={() => { apply(child ? cat.id + '/' + sub : cat.id, choice === fallback ? null : choice); onClose(); }}
        aria-label="应用图标" style={{ padding: '11px 0', borderRadius: radius, background: action, fontSize: 14, fontWeight: 700,
          color: theme.scroll ? '#fff' : theme.onPrimary }}>应用到「{label}」</button>
    </div>
  );
}

function ManualBookkeepingSheet({ theme, ledgers, defaultLedger, initialDraft, onSave, onClose, onOpenLedgerManager, onSetDefault, showIcons }) {
  const [rootType, setRootType] = useState(initialDraft?.type || 'expense');
  const { iconFor } = React.useContext(IconSettings);
  const cats = CATEGORIES[rootType];
  const [catId, setCatId] = useState(initialDraft?.catId || cats[0].id);
  const currentCat = cats.find(c => c.id === catId) || cats[0];
  const [sub, setSub] = useState(initialDraft?.sub || currentCat.subs[0]);
  const [amountStr, setAmountStr] = useState(initialDraft?.amount ? String(initialDraft.amount) : '28.50');
  const [from, to] = (initialDraft?.account || '微信·零钱通').split(' → ');
  const [account, setAccount] = useState(from);
  const [transferTo, setTransferTo] = useState(to || '招行储蓄(6842)');
  const [person, setPerson] = useState(initialDraft?.person || '无');
  const [note, setNote] = useState(initialDraft?.note || '');
  const [selectedLedgerIds, setSelectedLedgerIds] = useState([initialDraft?.ledgerId || defaultLedger.id]);
  const [drawer, setDrawer] = useState(showIcons ? 'icons' : null);
  const [popKey, setPopKey] = useState(0);

  useEffect(() => {
    const nextCats = CATEGORIES[rootType];
    if (!nextCats.some(c => c.id === catId)) {
      setCatId(nextCats[0].id);
      setSub(nextCats[0].subs[0]);
    }
  }, [rootType]);

  const isTransfer = rootType === 'excluded' && catId === 'inner_tx';
  const activeLedgerNames = selectedLedgerIds.map(id => ledgers.find(l => l.id === id)?.name).filter(Boolean);
  const ledgerPillLabel = activeLedgerNames.length > 1 ? `${activeLedgerNames[0]} +${activeLedgerNames.length - 1}` : (activeLedgerNames[0] || defaultLedger.name);

  const pressKey = (k) => {
    setPopKey(p => p + 1);
    if (k === 'del') {
      setAmountStr(s => (s.length <= 1 ? '0' : s.slice(0, -1)));
    } else if (k === '+' || k === '-') {
      if (!/[+-]$/.test(amountStr)) setAmountStr(s => s + k);
    } else if (k === '.') {
      const last = amountStr.split(/[+-]/).pop();
      if (!last.includes('.')) setAmountStr(s => s + '.');
    } else {
      setAmountStr(s => (s === '0' ? k : s + k));
    }
  };

  const evalAmt = () => {
    try {
      const clean = amountStr.replace(/[+-]$/, '');
      const val = clean.split(/(?=[+-])/).reduce((acc, part) => acc + parseFloat(part || 0), 0);
      return Number.isFinite(val) && val > 0 ? Number(val.toFixed(2)) : 0;
    } catch { return 0; }
  };

  const commit = (stay = false) => {
    const val = evalAmt();
    if (val <= 0) return;
    const primaryLedger = ledgers.find(l => l.id === selectedLedgerIds[0]) || defaultLedger;
    onSave({
      id: initialDraft?.id || `m_${Date.now()}`,
      title: initialDraft?.title || note.trim() || `${currentCat.name} · ${sub}`,
      catId: currentCat.id, catName: currentCat.name, sub,
      account: isTransfer ? `${account} → ${transferTo}` : account,
      person,
      ledgerId: primaryLedger.id, ledgerName: primaryLedger.name,
      amount: val, type: rootType, note: note.trim(),
      day: initialDraft?.day || '12月24日 · 今日', month: initialDraft?.month || '2026年12月',
      time: initialDraft?.time || '09:42', source: initialDraft?.source || '手动',
    }, stay);
    if (stay) { setAmountStr('0'); setNote(''); }
  };

  const segIndex = rootType === 'expense' ? 0 : rootType === 'income' ? 1 : 2;
  const amountColor = rootType === 'income' ? theme.income : rootType === 'excluded' ? theme.excluded : theme.expense;

  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position: 'relative', zIndex: 10 }}>
      {/* Top Bar: Ledger Pill (Left) | 支出/收入/不计 (Center) | Close (Right) */}
      <div style={{ padding: '6px 12px 8px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
        <button onClick={() => setDrawer('ledger')} className="qh-tap" style={{
          display: 'inline-flex', alignItems: 'center', gap: 4, padding: '5px 9px', maxWidth: 104,
          borderRadius: theme.scroll ? 3 : 999,
          background: theme.surface, border: `1px solid ${theme.borderStrong}`,
          fontSize: 11.5, fontWeight: 700, color: theme.scroll ? theme.highlight : theme.primary,
        }}>
          <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{ledgerPillLabel}</span>
          <UiIcon name="down" size={12} color={theme.scroll ? theme.highlight : theme.primary} />
        </button>

        {/* Sliding 3-Segment Root Type Control */}
        <div style={{
          position: 'relative', display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)',
          width: 162, padding: 3, borderRadius: theme.scroll ? 4 : 999,
          background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
        }}>
          <div className="qh-pill-thumb" style={{
            width: 'calc((100% - 6px) / 3)',
            transform: `translateX(${segIndex * 100}%)`,
            borderRadius: theme.scroll ? 2 : 999,
            background: theme.surfaceSolid,
            boxShadow: theme.scroll ? 'none' : '0 2px 7px rgba(0,0,0,0.09)',
            border: theme.scroll ? `1px solid ${theme.borderStrong}` : 'none',
          }} />
          {[['expense', '支出'], ['income', '收入'], ['excluded', '不计']].map(([k, lb]) => (
            <button key={k} onClick={() => setRootType(k)} style={{
              position: 'relative', zIndex: 2, height: 25, fontSize: 11.5,
              fontWeight: rootType === k ? 700 : 500,
              color: rootType === k ? theme.text : theme.textSub,
            }}>{lb}</button>
          ))}
        </div>

        <button onClick={onClose} className="qh-tap" aria-label="关闭" style={{
          width: 28, height: 28, borderRadius: '50%',
          display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: theme.textSub,
        }}><UiIcon name="close" size={ICON_SIZE.toolbar} /></button>
      </div>

      {/* Selected Category + Split-Scale Amount Bar */}
      <div style={{ padding: '0 12px 5px' }}>
        <div style={{
          padding: '6px 12px', borderRadius: theme.cardRadius,
          background: theme.surface,
          backdropFilter: theme.glass ? 'blur(22px) saturate(190%)' : 'none',
          border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow,
          display: 'flex', alignItems: 'center', justifyContent: 'space-between',
        }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 9 }}>
            <button className="qh-tap" aria-label="自定义分类图标" onClick={() => setDrawer('icons')}
              style={{ position: 'relative', display: 'flex', padding: '1px 3px 1px 0' }}>
              <Icon3D name={iconFor(currentCat.id, sub)} themeId={theme.id} size={ICON_SIZE.category} active />
              <span style={{ position: 'absolute', bottom: -2, right: -2, padding: 2, display: 'flex',
                borderRadius: theme.scroll ? 3 : 99, background: theme.scroll ? theme.highlight : theme.primary,
                color: theme.scroll ? '#fff' : theme.onPrimary, boxShadow: '0 0 0 1.5px ' + theme.surfaceSolid }}>
                <UiIcon name="edit" size={11} strokeWidth={2.4} />
              </span>
            </button>
            <div>
              <div style={{ fontSize: 13.5, fontWeight: 700, color: theme.text }}>{currentCat.name}</div>
              <div style={{ fontSize: 11, color: theme.textSub }}>{sub}</div>
            </div>
          </div>
          <div key={popKey} className="qh-pop">
            {/[+-]/.test(amountStr) ? (
              <span className="tnum" style={{ fontSize: 22, fontWeight: 800, color: amountColor }}>¥{amountStr}</span>
            ) : (
              <AmountText value={evalAmt()} size={26} weight={800} color={amountColor} />
            )}
          </div>
        </div>
      </div>

      {/* 5-Column 3D Primary Category Grid */}
      <div className="no-sb" style={{ flex: 1, minHeight: 0, overflowY: 'auto', padding: '0 12px 6px' }}>
        <div role="group" aria-label="一级分类" style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', gap: '4px 3px', padding: cats.length <= 5 ? '12px 0' : 0 }}>
          {cats.map(c => {
            const active = c.id === currentCat.id;
            return (
              <button
                key={c.id} aria-pressed={active}
                onClick={() => { if (!active) { setCatId(c.id); setSub(c.subs[0]); } }}
                className="qh-tap"
                style={{
                  display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 2,
                  padding: '2px 0', borderRadius: theme.innerRadius,
                  background: active ? theme.primarySoft : 'transparent',
                }}
              >
                <Icon3D name={iconFor(c.id)} themeId={theme.id} size={ICON_SIZE.category} active={active} />
                <span style={{
                  fontSize: 11, lineHeight: '15px', fontWeight: active ? 700 : 500,
                  color: active ? (theme.scroll ? theme.highlight : theme.primary) : theme.textSub,
                  whiteSpace: 'nowrap',
                }}>{c.name}</span>
              </button>
            );
          })}
        </div>

        <div role="group" aria-label="二级分类" style={{
          display: 'grid', gridTemplateColumns: 'repeat(6, minmax(0, 1fr))', gap: 6, marginTop: cats.length <= 5 ? 16 : 8,
        }}>
          {currentCat.subs.map((s, index, list) => {
            const picked = sub === s;
            // Four choices use two equal rows. A final pair shares the full width.
            const pair = list.length === 4 || (list.length % 3 === 2 && index >= list.length - 2);
            return (
              <button key={s} aria-pressed={picked} onClick={() => setSub(s)} className="qh-tap" style={{
                gridColumn: pair ? 'span 3' : 'span 2', height: cats.length <= 5 ? 54 : 44,
                position: 'relative', display: 'flex', alignItems: 'center', justifyContent: 'center',
                gap: s.length >= 4 ? 2 : 5, padding: '0 1px',
                borderRadius: theme.scroll ? 3 : theme.glass ? 23 : theme.dark ? 9 : 14,
                fontSize: s.length > 4 ? 10 : s.length === 4 ? 11.5 : 12, fontWeight: picked ? 700 : 500,
                background: picked ? (theme.scroll ? theme.highlight : theme.primaryGrad) : theme.surface,
                color: picked ? (theme.scroll ? '#FAF7F0' : theme.onPrimary) : theme.text,
                boxShadow: picked ? theme.cardShadow : 'none', whiteSpace: 'nowrap',
                border: '1px solid ' + (picked ? 'transparent' : theme.borderStrong),
              }}>
                <Icon3D name={iconFor(currentCat.id, s)} themeId={theme.id} size={ICON_SIZE.secondary} />
                {s}
              </button>
            );
          })}
        </div>
      </div>

      {/* Bottom Dock: Row 1 (Attributes) + Row 2 (Dedicated Note) + Keypad */}
      <div style={{
        padding: '6px 12px 10px',
        background: theme.surface,
        backdropFilter: theme.glass ? 'blur(26px) saturate(190%)' : 'none',
        borderTop: `1px solid ${theme.border}`,
      }}>
        {/* Row 1: Date · Account(s) · Person */}
        <div style={{ display: 'flex', gap: 5, marginBottom: 7 }}>
          <div style={{
            padding: '6px 7px', borderRadius: theme.scroll ? 3 : 999,
            background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
            display: 'inline-flex', alignItems: 'center', gap: 3, fontSize: 10.5, fontWeight: 600, color: theme.textSub, flexShrink: 0, whiteSpace: 'nowrap',
          }}>
            <UiIcon name="calendar" size={ICON_SIZE.attribute} color={theme.textSub} />今天
          </div>

          {isTransfer ? (
            <div style={{ flex: 1, display: 'flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
              <button onClick={() => setDrawer('account')} className="qh-tap" style={{
                flex: 1, minWidth: 0, padding: '6px 7px', borderRadius: theme.scroll ? 3 : 999,
                background: theme.primarySoft, border: `1px solid ${theme.borderStrong}`,
                fontSize: 10.5, fontWeight: 700, color: theme.primary, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap',
              }}>{account} ▾</button>
              <UiIcon name="swap" size={ICON_SIZE.attribute} color={theme.textMute} />
              <button onClick={() => setDrawer('transferTo')} className="qh-tap" style={{
                flex: 1, minWidth: 0, padding: '6px 7px', borderRadius: theme.scroll ? 3 : 999,
                background: theme.primarySoft, border: `1px solid ${theme.borderStrong}`,
                fontSize: 10.5, fontWeight: 700, color: theme.primary, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap',
              }}>{transferTo} ▾</button>
            </div>
          ) : (
            <>
              <button onClick={() => setDrawer('account')} className="qh-tap" style={{
                flex: 1.32, minWidth: 0, padding: '6px 6px', borderRadius: theme.scroll ? 3 : 999,
                background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
                display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 3,
                fontSize: 10.5, fontWeight: 600, color: theme.text,
              }}>
                <UiIcon name="account" size={ICON_SIZE.attribute} color={theme.textSub} />
                <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{account}</span>
                <span style={{ color: theme.textMute, flexShrink: 0 }}>▾</span>
              </button>
              <button onClick={() => setDrawer('person')} className="qh-tap" style={{
                flex: 1.06, minWidth: 0, padding: '6px 6px', borderRadius: theme.scroll ? 3 : 999,
                background: person !== '无' ? theme.primarySoft : theme.surfaceSoft,
                border: `1px solid ${person !== '无' ? theme.borderStrong : theme.border}`,
                display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 2.5,
                fontSize: 10.5, fontWeight: 600, color: person !== '无' ? theme.primary : theme.textSub,
              }}>
                <UiIcon name="person" size={ICON_SIZE.attribute} color={person !== '无' ? theme.primary : theme.textSub} />
                <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>关联人·{person}</span>
              </button>
            </>
          )}
        </div>

        {/* Row 2: Dedicated Full-Width Note Input */}
        <div style={{
          display: 'flex', alignItems: 'center', gap: 7, padding: '8px 10px', marginBottom: 8,
          borderRadius: theme.innerRadius, background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
        }}>
          <UiIcon name="note" size={ICON_SIZE.attribute} color={theme.textMute} />
          <input
            value={note}
            onChange={e => setNote(e.target.value)}
            placeholder="备注"
            aria-label="备注"
            style={{ flex: 1, border: 'none', background: 'transparent', fontSize: 12.5, color: theme.text }}
          />
        </div>

        {/* Calculator Keypad */}
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 6 }}>
          {['7','8','9','del','4','5','6','+','1','2','3','-','再记','0','.','完成'].map(k => {
            const isDone = k === '完成';
            const isOp = ['del', '+', '-', '再记'].includes(k);
            return (
              <button
                key={k}
                onClick={() => isDone ? commit(false) : k === '再记' ? commit(true) : pressKey(k)}
                className="qh-key tnum"
                style={{
                  height: 43, borderRadius: theme.scroll ? 4 : 11,
                  fontSize: isDone || k === '再记' ? 13 : 16,
                  fontWeight: isDone ? 700 : 600,
                  background: isDone
                    ? (theme.scroll ? theme.highlight : theme.primaryGrad)
                    : isOp ? theme.primarySoft : theme.surfaceSoft,
                  color: isDone
                    ? (theme.scroll ? '#FAF7F0' : theme.onPrimary)
                    : isOp ? (theme.scroll ? theme.primary : theme.primary) : theme.text,
                  border: `1px solid ${isDone ? 'transparent' : theme.border}`,
                  display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
                }}
              >
                {k === 'del' ? <UiIcon name="backspace" size={16} color={theme.primary} /> : k}
              </button>
            );
          })}
        </div>
      </div>

      {drawer === 'icons' && <IconPicker theme={theme} cat={currentCat} sub={sub} onClose={() => setDrawer(null)} />}
      {drawer === 'ledger' && (
        <LedgerDrawer
          theme={theme}
          ledgers={ledgers}
          mode="bookkeeping"
          selectedIds={selectedLedgerIds}
          onToggleMulti={(id) => {
            setSelectedLedgerIds(prev => prev.includes(id) ? (prev.length > 1 ? prev.filter(x => x !== id) : prev) : [...prev, id]);
          }}
          onSetDefault={onSetDefault}
          onOpenManager={onOpenLedgerManager}
          onClose={() => setDrawer(null)}
        />
      )}
      {(drawer === 'account' || drawer === 'transferTo' || drawer === 'person') && (
        <HighCardinalityDrawer
          theme={theme}
          kind={drawer}
          value={drawer === 'transferTo' ? transferTo : drawer === 'account' ? account : person}
          onSelect={v => {
            if (drawer === 'transferTo') setTransferTo(v);
            else if (drawer === 'account') setAccount(v);
            else setPerson(v);
          }}
          onClose={() => setDrawer(null)}
        />
      )}
    </div>
  );
}

/* ================================================================
   14. BILLS SCREEN (账单 · 默认跟随默认账本 + 搜索 + 月切换 + 详情抽屉)
================================================================ */
function BillsScreen({ theme, bills, ledgers, selectedLedgerFilter, onOpenLedgerDrawer, onOpenEditor, onDeleteBill }) {
  const [searchOpen, setSearchOpen] = useState(false);
  const [keyword, setKeyword] = useState('');
  const [monthIdx, setMonthIdx] = useState(0);
  const [detailBill, setDetailBill] = useState(null);
  const months = ['2026年12月', '2025年11月'];

  const activeLedger = ledgers.find(l => l.id === selectedLedgerFilter);
  const ledgerTitle = selectedLedgerFilter === 'ALL'
    ? '全部账本'
    : selectedLedgerFilter === 'ACTIVE_ALL'
      ? '在用汇总'
      : (activeLedger?.name || '2026实习');
  const isArchivedView = activeLedger && !activeLedger.enabledForBookkeeping;

  const terms = searchTerms(keyword);
  const visibleBills = bills.filter(b => {
    if (selectedLedgerFilter === 'ACTIVE_ALL') {
      const l = ledgers.find(x => x.id === b.ledgerId);
      if (l && !l.enabledForBookkeeping) return false;
    } else if (selectedLedgerFilter !== 'ALL') {
      if (b.ledgerId !== selectedLedgerFilter) return false;
    }
    if (!isArchivedView && b.month !== months[monthIdx]) return false;
    return !terms.length || matchesSearch(terms,billFields(b),b);
  });

  const totalExp = visibleBills.filter(b => b.type === 'expense').reduce((s, b) => s + b.amount, 0);
  const totalIncome = visibleBills.filter(b => b.type === 'income').reduce((s, b) => s + b.amount, 0);
  const grouped = useMemo(() => {
    const m = {};
    visibleBills.forEach(b => { (m[b.day] = m[b.day] || []).push(b); });
    return Object.entries(m);
  }, [visibleBills]);

  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position: 'relative', zIndex: 5 }}>
      {/* Top Bar: Default Ledger Switcher | Month < > | Search & Add */}
      <div style={{ padding: '6px 12px 8px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6 }}>
        <button onClick={onOpenLedgerDrawer} className="qh-tap" style={{
          display: 'inline-flex', alignItems: 'center', gap: 3, padding: '5px 8px',
          borderRadius: theme.scroll ? 3 : 999,
          background: theme.surface, border: `1px solid ${theme.borderStrong}`,
          fontSize: 12, fontWeight: 700, color: theme.text, maxWidth: 112, whiteSpace: 'nowrap', flexShrink: 0,
        }}>
          <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{ledgerTitle}</span>
          {activeLedger?.isDefault && <span style={{ width: 5, height: 5, borderRadius: '50%', background: theme.scroll ? theme.highlight : theme.primary, flexShrink: 0 }} />}
          <UiIcon name="down" size={12} color={theme.textSub} />
        </button>

        <div style={{ display: 'inline-flex', alignItems: 'center', gap: 2, fontSize: 11.5, fontWeight: 600, color: theme.textSub, whiteSpace: 'nowrap', flexShrink: 0 }}>
          <button aria-label="上一月" disabled={isArchivedView} onClick={() => setMonthIdx(i => (i + 1) % months.length)} style={{ padding: 2 }}><UiIcon name="left" size={13} color={theme.textSub} /></button>
          <span className="tnum" style={{ whiteSpace: 'nowrap' }}>{isArchivedView ? activeLedger.period.slice(0, 7) : months[monthIdx]}</span>
          <button aria-label="下一月" disabled={isArchivedView} onClick={() => setMonthIdx(i => (i + 1) % months.length)} style={{ padding: 2 }}><UiIcon name="chevron" size={13} color={theme.textSub} /></button>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          <button onClick={() => { setKeyword(''); setSearchOpen(s => !s); }} className="qh-tap" aria-label={searchOpen ? "关闭搜索" : "搜索账单"} style={{
            width: 30, height: 30, borderRadius: theme.scroll ? 3 : '50%',
            background: searchOpen ? theme.primarySoft : theme.surface,
            border: `1px solid ${theme.border}`,
            display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
          }}>
            <UiIcon name={searchOpen ? 'close' : 'search'} size={ICON_SIZE.toolbar} color={searchOpen ? theme.primary : theme.textSub} />
          </button>
          <button onClick={() => onOpenEditor()} className="qh-tap" aria-label="记一笔" style={{
            width: 30, height: 30, borderRadius: theme.scroll ? 3 : '50%',
            background: theme.scroll ? theme.highlight : theme.primaryGrad,
            color: theme.scroll ? '#FAF7F0' : theme.onPrimary,
            display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
          }}>
            <UiIcon name="plus" size={ICON_SIZE.toolbar} color={theme.scroll ? '#FAF7F0' : theme.onPrimary} />
          </button>
        </div>
      </div>

      {searchOpen && (
        <div className="qh-fade-in" style={{ padding: '0 12px 8px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 7, padding: '7px 10px', borderRadius: theme.innerRadius, background: theme.surface, border: `1px solid ${theme.borderStrong}` }}>
            <UiIcon name="search" size={14} color={theme.textMute} />
            <input autoFocus aria-label="搜索账单" value={keyword} onChange={e => setKeyword(e.target.value)} placeholder="金额、分类、备注、账户等，空格组合" style={{ minWidth:0, flex: 1, border: 'none', background: 'transparent', fontSize: 12.5, color: theme.text }} />
          </div>
        </div>
      )}

      <div className="no-sb" style={{ flex: 1, overflowY: 'auto', padding: '0 12px 12px', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {terms.length ? (
          <div role="status" className="tnum" style={{display:'flex', alignItems:'center', gap:8, flexWrap:'wrap',
            padding:'4px 2px',fontSize:11,color:theme.textSub}}>
            <b style={{marginRight:'auto',color:theme.text}}>找到 {visibleBills.length} 笔</b>
            {totalIncome>0 && <span style={{color:theme.income}}>收入 ¥{totalIncome.toFixed(2)}</span>}
            {totalExp>0 && <span style={{color:theme.expense}}>支出 ¥{totalExp.toFixed(2)}</span>}
          </div>
        ) : (
        <div style={{
          padding: '14px 15px', borderRadius: theme.cardRadius,
          background: theme.scroll ? theme.surface : theme.heroBg,
          backdropFilter: theme.glass ? 'blur(24px) saturate(190%)' : 'none',
          border: `1px solid ${theme.scroll ? theme.border : (theme.dark ? theme.borderStrong : 'rgba(255,255,255,0.35)')}`,
          borderTop: theme.scroll ? `2px solid ${theme.primary}` : undefined,
          boxShadow: theme.cardShadow,
          color: theme.scroll ? theme.text : theme.heroText,
        }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 4 }}>
            <span style={{ fontSize: 11.5, opacity: theme.scroll ? 0.72 : 0.82 }}>
              {isArchivedView ? '历史账本 · 累计支出' : '本月净支出'}
            </span>
          </div>
          <div style={{ marginBottom: 10 }}>
            <AmountText value={isArchivedView ? activeLedger.totalExp : totalExp} size={29} weight={800} color={theme.scroll ? theme.text : theme.heroText} />
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 6, paddingTop: 9, borderTop: `1px solid ${theme.scroll ? theme.border : 'rgba(255,255,255,0.16)'}` }}>
            <div>
              <div style={{ fontSize: 10, opacity: 0.72 }}>预算</div>
              <div className="tnum" style={{ fontSize: 12.5, fontWeight: 700, marginTop: 2 }}>62%</div>
            </div>
            <div>
              <div style={{ fontSize: 10, opacity: 0.72 }}>收入</div>
              <div className="tnum" style={{ fontSize: 12.5, fontWeight: 700, marginTop: 2 }}>¥16,800</div>
            </div>
            <div>
              <div style={{ fontSize: 10, opacity: 0.72 }}>结余</div>
              <div className="tnum" style={{ fontSize: 12.5, fontWeight: 700, marginTop: 2 }}>+¥14,331</div>
            </div>
          </div>
        </div>

        )}

        {/* Bill List Grouped by Day */}
        {grouped.length === 0 ? (
          <div style={{ padding: '28px 14px', textAlign: 'center', color: theme.textMute, fontSize: 12.5 }}>该筛选下暂无流水</div>
        ) : grouped.map(([day, rows]) => {
          const daySum = rows.reduce((s, r) => s + (r.type === 'expense' ? r.amount : 0), 0);
          return (
            <div key={day}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 4px 5px', fontSize: 11, color: theme.textMute }}>
                <span style={{ fontWeight: 600 }}>{day}</span>
                {!terms.length && daySum > 0 && <span className="tnum">支出 ¥{daySum.toFixed(2)}</span>}
              </div>
              <div style={{
                borderRadius: theme.cardRadius, background: theme.surface,
                backdropFilter: theme.glass ? 'blur(22px) saturate(190%)' : 'none',
                border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow,
                overflow: 'hidden',
              }}>
                {rows.map((b, idx) => (
                  <div
                    key={b.id} data-bill={b.id}
                    onClick={() => setDetailBill(b)}
                    className="qh-tap"
                    style={{
                      display: 'flex', alignItems: 'center', gap: 10, padding: '10px 11px', cursor: 'pointer',
                      borderTop: idx > 0 ? `1px solid ${theme.border}` : 'none',
                    }}
                  >
                    <EntryIcon item={b} theme={theme} size={ICON_SIZE.list} />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                        <span style={{ fontSize: 13, fontWeight: 700, color: theme.text, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{b.title}</span>
                        {b.person && b.person !== '无' && (
                          <span style={{ fontSize: 9.5, padding: '1px 5px', borderRadius: 4, background: theme.primarySoft, color: theme.primary, fontWeight: 600, flexShrink: 0 }}>{b.person}</span>
                        )}
                      </div>
                      <div style={{ fontSize: 10.5, color: theme.textMute, marginTop: 2, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: terms.length ? 'normal' : 'nowrap', overflowWrap:'anywhere' }}>
                        {b.catName}·{b.sub} · {b.account} · {b.ledgerName}
                        {terms.length > 0 && b.note && b.note !== b.title && <div style={{color:theme.textSub,marginTop:2}}>{b.note}</div>}
                      </div>
                    </div>
                    <AmountText value={b.amount} sign={b.type === 'income' ? '+' : b.type === 'expense' ? '-' : ''} size={14} weight={700} color={theme[b.type]} />
                  </div>
                ))}
              </div>
            </div>
          );
        })}
      </div>

      {/* In-Place Bill Detail Drawer */}
      {detailBill && (
        <div className="qh-fade-in" onClick={() => setDetailBill(null)} style={{ position: 'absolute', inset: 0, zIndex: 75, background: 'rgba(6,16,18,0.46)', backdropFilter: 'blur(8px)', display: 'flex', flexDirection: 'column', justifyContent: 'flex-end' }}>
          <div className="qh-spring-up" onClick={e => e.stopPropagation()} style={{
            background: theme.surfaceSolid, borderTop: `1px solid ${theme.border}`,
            borderRadius: theme.scroll ? '6px 6px 0 0' : '24px 24px 0 0',
            padding: '14px 16px 18px', color: theme.text,
          }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                <EntryIcon item={detailBill} theme={theme} size={ICON_SIZE.category} active />
                <div>
                  <div style={{ fontSize: 15, fontWeight: 700 }}>{detailBill.title}</div>
                  <div style={{ fontSize: 11, color: theme.textMute }}>{detailBill.catName} · {detailBill.sub}</div>
                </div>
              </div>
              <AmountText value={detailBill.amount} sign={detailBill.type === "income" ? "+" : detailBill.type === "expense" ? "-" : ""} size={22} weight={800} color={theme[detailBill.type]} />
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, padding: '10px', borderRadius: theme.innerRadius, background: theme.surfaceSoft, fontSize: 11.5, marginBottom: 12 }}>
              <div><span style={{ color: theme.textMute }}>账本：</span><b>{detailBill.ledgerName}</b></div>
              <div><span style={{ color: theme.textMute }}>账户：</span><b>{detailBill.account}</b></div>
              <div><span style={{ color: theme.textMute }}>关联人：</span><b>{detailBill.person}</b></div>
              <div><span style={{ color: theme.textMute }}>时间：</span><b>{detailBill.time}</b></div>
              {detailBill.note && <div style={{gridColumn:'1 / -1',overflowWrap:'anywhere'}}><span style={{color:theme.textMute}}>备注：</span>{detailBill.note}</div>}
            </div>
            <div style={{ display: 'flex', gap: 8 }}>
              <button onClick={() => { onDeleteBill(detailBill.id); setDetailBill(null); }} className="qh-tap" style={{
                flex: 1, height: 38, borderRadius: theme.innerRadius, background: theme.btnSecBg,
                border: `1px solid ${theme.btnSecBorder}`, color: theme.expense, fontSize: 12.5, fontWeight: 700,
              }}>删除</button>
              <button onClick={() => { const b = detailBill; setDetailBill(null); onOpenEditor(b); }} className="qh-tap" style={{
                flex: 1.4, height: 38, borderRadius: theme.innerRadius,
                background: theme.primaryGrad, color: theme.onPrimary, fontSize: 12.5, fontWeight: 700,
              }}>编辑</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

/* ================================================================
   15. LEDGERS MANAGER SCREEN (账本管理 · 默认账本 + 正在使用 vs 历史账本)
================================================================ */
function LedgersManagerScreen({ theme, ledgers, onSetDefault, onToggleBookkeeping, onBack }) {
  const [q, setQ] = useState('');
  const def = ledgers.find(l => l.isDefault) || ledgers[0];
  const activeList = ledgers.filter(l => l.enabledForBookkeeping && (!q.trim() || l.name.includes(q.trim())));
  const archivedList = ledgers.filter(l => !l.enabledForBookkeeping && (!q.trim() || l.name.includes(q.trim())));

  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position: 'relative', zIndex: 5 }}>
      <div style={{ padding: '6px 12px 8px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <button onClick={onBack} className="qh-tap" style={{ width: 28, height: 28, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: theme.text }}>
          <UiIcon name="back" size={ICON_SIZE.toolbar} />
        </button>
        <span className={theme.scroll ? 'serif' : ''} style={{ fontSize: 15, fontWeight: 700, color: theme.text }}>账本管理</span>
        <span className="tnum" style={{ width: 46, marginLeft: -18, textAlign: 'right', fontSize: 11.5, fontWeight: 600, color: theme.textSub, whiteSpace: 'nowrap' }}>
          共 {ledgers.length} 本
        </span>
      </div>

      <div className="no-sb" style={{ flex: 1, overflowY: 'auto', padding: '0 12px 14px', display: 'flex', flexDirection: 'column', gap: 11 }}>
        {/* Pinned Default Ledger 3D Cover Card */}
        <div style={{
          padding: '12px 13px', borderRadius: theme.cardRadius,
          background: theme.scroll ? theme.surface : theme.heroBg,
          backdropFilter: theme.glass ? 'blur(22px) saturate(190%)' : 'none',
          border: `1px solid ${theme.scroll ? theme.highlight : (theme.dark ? theme.borderStrong : 'rgba(255,255,255,0.4)')}`,
          boxShadow: theme.cardShadow,
          display: 'flex', alignItems: 'center', gap: 12,
          color: theme.scroll ? theme.text : theme.heroText,
        }}>
          <LedgerCover3D ledger={def} themeId={theme.id} width={44} height={54} />
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <span style={{ fontSize: 15, fontWeight: 800 }}>{def.name}</span>
              <span style={{
                fontSize: 10, fontWeight: 700, padding: '1px 7px', borderRadius: theme.scroll ? 2 : 99,
                background: theme.scroll ? theme.highlight : 'rgba(255,255,255,0.22)',
                color: theme.scroll ? '#FAF7F0' : theme.heroText,
              }}>默认账本</span>
            </div>
            <div className="tnum" style={{ fontSize: 11, opacity: 0.78, marginTop: 4 }}>{def.count} 笔 · 本月 ¥{def.monthExp.toFixed(2)}</div>
          </div>
        </div>

        {/* Search */}
        <div style={{ display: 'flex', alignItems: 'center', gap: 7, padding: '8px 10px', borderRadius: theme.innerRadius, background: theme.surface, border: `1px solid ${theme.border}` }}>
          <UiIcon name="search" size={14} color={theme.textMute} />
          <input value={q} onChange={e => setQ(e.target.value)} placeholder="搜索账本" style={{ flex: 1, border: 'none', background: 'transparent', fontSize: 12.5, color: theme.text }} />
        </div>

        {/* Group 1: Active Bookkeeping Ledgers */}
        <div>
          <div style={{ padding: '0 4px 5px', fontSize: 12, fontWeight: 700, color: theme.textSub }}>正在使用</div>
          <div style={{ borderRadius: theme.cardRadius, background: theme.surface, backdropFilter: theme.glass ? 'blur(22px)' : 'none', border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow, overflow: 'hidden' }}>
            {activeList.map((l, idx) => (
              <div key={l.id} style={{
                display: 'flex', alignItems: 'center', gap: 10, padding: '9px 11px',
                borderTop: idx > 0 ? `1px solid ${theme.border}` : 'none',
              }}>
                <LedgerCover3D ledger={l} themeId={theme.id} width={30} height={38} />
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                    <span style={{ fontSize: 13, fontWeight: 700, color: theme.text }}>{l.name}</span>
                    {l.isDefault && (
                      <span style={{ fontSize: 9.5, fontWeight: 700, padding: '1px 6px', borderRadius: theme.scroll ? 2 : 99, background: theme.primarySoft, color: theme.scroll ? theme.highlight : theme.primary }}>默认</span>
                    )}
                  </div>
                  <div className="tnum" style={{ fontSize: 10.5, color: theme.textMute, marginTop: 1 }}>{l.count} 笔 · ¥{l.totalExp.toLocaleString('zh-CN')}</div>
                </div>
                {!l.isDefault && (
                  <button onClick={() => onSetDefault(l.id)} className="qh-tap" style={{
                    padding: '4px 8px', borderRadius: theme.scroll ? 3 : 99,
                    background: theme.surfaceSoft, border: `1px solid ${theme.border}`,
                    fontSize: 10.5, fontWeight: 600, color: theme.textSub,
                  }}>设默认</button>
                )}
                <Toggle label={l.name} checked={l.enabledForBookkeeping} onChange={() => onToggleBookkeeping(l.id)} theme={theme} />
              </div>
            ))}
          </div>
        </div>

        {/* Group 2: Historical Archived Ledgers (Data Kept, Hidden from Entry) */}
        <div>
          <div style={{ padding: '0 4px 5px', fontSize: 12, fontWeight: 700, color: theme.textSub }}>历史账本</div>
          <div style={{ borderRadius: theme.cardRadius, background: theme.surface, backdropFilter: theme.glass ? 'blur(22px)' : 'none', border: `1px solid ${theme.border}`, overflow: 'hidden' }}>
            {archivedList.map((l, idx) => (
              <div key={l.id} style={{
                display: 'flex', alignItems: 'center', gap: 10, padding: '9px 11px',
                borderTop: idx > 0 ? `1px solid ${theme.border}` : 'none',
              }}>
                <LedgerCover3D ledger={l} themeId={theme.id} width={30} height={38} />
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontSize: 13, fontWeight: 700, color: theme.text }}>{l.name}</div>
                  <div className="tnum" style={{ fontSize: 10.5, color: theme.textMute }}>{l.count} 笔 · ¥{l.totalExp.toLocaleString('zh-CN')}</div>
                </div>
                <Toggle label={l.name} checked={l.enabledForBookkeeping} onChange={() => onToggleBookkeeping(l.id)} theme={theme} />
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}

/* ================================================================
   16. STATS SCREEN (统计 · 支持历史/在用/默认账本切换 + 4套主题专属主图)
================================================================ */
function StatsScreen({ theme, ledgers, selectedLedgerFilter, onOpenLedgerDrawer }) {
  const [range, setRange] = useState(1); // 周/月/年
  const activeLedger = ledgers.find(l => l.id === selectedLedgerFilter);
  const ledgerTitle = selectedLedgerFilter === 'ALL' ? '全部账本' : selectedLedgerFilter === 'ACTIVE_ALL' ? '在用汇总' : (activeLedger?.name || '2026实习');
  const data = [
    { name: '餐饮食品', pct: 38, amt: 938, color: theme.chartColors[0] },
    { name: '日用购物', pct: 26, amt: 642, color: theme.chartColors[1] },
    { name: '订阅数码', pct: 18, amt: 444, color: theme.chartColors[2] },
    { name: '交通出行', pct: 11, amt: 272, color: theme.chartColors[3] },
    { name: '其他支出', pct: 7, amt: 172, color: theme.chartColors[4] },
  ];
  const bars = [120, 210, 165, 290, 185, 450, 230];

  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position: 'relative', zIndex: 5 }}>
      <div style={{ padding: '6px 12px 8px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6 }}>
        <span className={theme.scroll ? 'serif' : ''} style={{ fontSize: 15, fontWeight: 700, color: theme.text }}>
          {theme.id === 'xuantian' ? '星盘统计' : theme.id === 'sujian' ? '岁时统计' : '收支统计'}
        </span>

        <div style={{ position: 'relative', display: 'grid', gridTemplateColumns: 'repeat(3,1fr)', width: 102, padding: 2.5, borderRadius: theme.scroll ? 3 : 999, background: theme.surfaceSoft, border: `1px solid ${theme.border}` }}>
          <div className="qh-pill-thumb" style={{ width: 'calc((100% - 5px) / 3)', transform: `translateX(${range * 100}%)`, borderRadius: theme.scroll ? 2 : 999, background: theme.surfaceSolid }} />
          {['周', '月', '年'].map((lb, i) => (
            <button key={lb} onClick={() => setRange(i)} style={{ position: 'relative', zIndex: 2, height: 22, fontSize: 11, fontWeight: range === i ? 700 : 500, color: range === i ? theme.text : theme.textSub }}>{lb}</button>
          ))}
        </div>

        <button onClick={onOpenLedgerDrawer} className="qh-tap" style={{
          padding: '4px 8px', borderRadius: theme.scroll ? 3 : 999,
          background: theme.surface, border: `1px solid ${theme.borderStrong}`,
          fontSize: 11, fontWeight: 700, color: theme.scroll ? theme.highlight : theme.primary,
          maxWidth: 96, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap',
        }}>{ledgerTitle} ▾</button>
      </div>

      <div className="no-sb" style={{ flex: 1, overflowY: 'auto', padding: '0 12px 12px', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {/* 4 Distinct Theme Charts */}
        <div style={{
          padding: '13px', borderRadius: theme.cardRadius, background: theme.surface,
          backdropFilter: theme.glass ? 'blur(22px) saturate(190%)' : 'none',
          border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow,
        }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 10 }}>
            <span style={{ fontSize: 12.5, fontWeight: 700, color: theme.text }}>分类构成</span>
            <AmountText value={2468.70} size={14} weight={700} color={theme.text} />
          </div>

          {theme.id === 'sujian' ? (
            <div>
              <div style={{ display: 'flex', height: 14, borderRadius: 2, overflow: 'hidden', gap: 1.5, marginBottom: 8 }}>
                {data.map(d => <div key={d.name} style={{ width: `${d.pct}%`, background: d.color }} />)}
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 10.5, color: theme.textSub }}>
                {data.slice(0, 4).map(d => <span key={d.name}>{d.name.slice(0,2)} {d.pct}%</span>)}
              </div>
            </div>
          ) : theme.id === 'xuantian' ? (
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '4px 0' }}>
              <svg width="144" height="144" viewBox="0 0 144 144">
                {data.slice(0, 4).map((d, i) => {
                  const r = 58 - i * 11;
                  const c = 2 * Math.PI * r;
                  return (
                    <g key={d.name}>
                      <circle cx="72" cy="72" r={r} fill="none" stroke="rgba(223,192,128,0.12)" strokeWidth="6" />
                      <circle cx="72" cy="72" r={r} fill="none" stroke={d.color} strokeWidth="6" strokeDasharray={`${(c * d.pct) / 100} ${c}`} strokeLinecap="round" transform="rotate(-90 72 72)" />
                    </g>
                  );
                })}
                <text x="72" y="68" textAnchor="middle" fill={theme.textSub} fontSize="10">餐饮食品</text>
                <text x="72" y="84" textAnchor="middle" fill={theme.primary} fontSize="15" fontWeight="800">¥938</text>
              </svg>
            </div>
          ) : (
            <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
              <svg width="112" height="112" viewBox="0 0 112 112" style={{ flexShrink: 0 }}>
                {(() => {
                  let offset = 0;
                  const r = 42; const c = 2 * Math.PI * r;
                  return data.map(d => {
                    const len = (c * d.pct) / 100;
                    const el = <circle key={d.name} cx="56" cy="56" r={r} fill="none" stroke={d.color} strokeWidth="14" strokeDasharray={`${len - 2} ${c}`} strokeDashoffset={-offset} strokeLinecap={theme.glass ? 'round' : 'butt'} transform="rotate(-90 56 56)" />;
                    offset += len;
                    return el;
                  });
                })()}
                <text x="56" y="53" textAnchor="middle" fill={theme.textSub} fontSize="9.5">餐饮食品</text>
                <text x="56" y="68" textAnchor="middle" fill={theme.text} fontSize="13.5" fontWeight="800">¥938</text>
              </svg>
              <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 5 }}>
                {data.map(d => (
                  <div key={d.name} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: 11.5 }}>
                    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, color: theme.textSub }}>
                      <span style={{ width: 7, height: 7, borderRadius: '50%', background: d.color }} />{d.name}
                    </span>
                    <span className="tnum" style={{ fontWeight: 700, color: theme.text }}>{d.pct}%</span>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>

        {/* 7-Day Trend Bars */}
        <div style={{ padding: '13px', borderRadius: theme.cardRadius, background: theme.surface, backdropFilter: theme.glass ? 'blur(22px)' : 'none', border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 12 }}>
            <span style={{ fontSize: 12.5, fontWeight: 700, color: theme.text }}>近 7 日支出</span>
            <span className="tnum" style={{ fontSize: 11, color: theme.textMute }}>23日 ¥450</span>
          </div>
          <div style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', height: 74, padding: '0 4px' }}>
            {bars.map((v, i) => {
              const peak = i === 5;
              return (
                <div key={i} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 5 }}>
                  <div style={{
                    width: theme.scroll ? 10 : 12, height: Math.round((v / 450) * 56),
                    borderRadius: theme.scroll ? 1 : 99,
                    background: peak ? (theme.scroll ? theme.highlight : theme.primaryGrad) : theme.primarySoft,
                  }} />
                  <span className="tnum" style={{ fontSize: 10, fontWeight: peak ? 700 : 500, color: peak ? theme.text : theme.textMute }}>{18 + i}</span>
                </div>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
}

/* ================================================================
   17. ASSETS SCREEN (资产 · 三子页零说明文案 + 边界透传横滑)
================================================================ */
function AssetsScreen({ theme, subIdx, onSubChange }) {
  const [hidden, setHidden] = useState(false);
  const funds = [
    { name: '招行储蓄卡', sub: '6842', amt: 49500.00, icon: 'wallet3d' },
    { name: '微信零钱通', sub: '活期组合', amt: 34500.00, icon: 'income' },
    { name: '余额宝', sub: '货币基金', amt: 22600.00, icon: 'cloud3d' },
    { name: '微信零钱', sub: '日常流动', amt: 2120.00, icon: 'transfer' },
  ];
  const items = [
    { name: 'MacBook Pro 14"', sub: '已用 412 天 · 日均 ¥29.1', amt: 11999.00, icon: 'aiChip' },
    { name: '索尼微单 A7C2', sub: '已用 186 天 · 日均 ¥74.2', amt: 13800.00, icon: 'theme3d' },
    { name: '人体工学椅', sub: '已用 520 天 · 日均 ¥4.2', amt: 2199.00, icon: 'home' },
  ];
  const subs = [
    { name: 'AI 工具会员', sub: '每月 23 日续费', amt: 148.00, icon: 'sub' },
    { name: '云存储 2TB', sub: '每月 08 日续费', amt: 68.00, icon: 'cloud3d' },
    { name: '影音联合会员', sub: '年度均摊 · ¥16.5/月', amt: 198.00, icon: 'edu' },
  ];
  const list = subIdx === 0 ? funds : subIdx === 1 ? items : subs;

  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position: 'relative', zIndex: 5 }}>
      {/* Top Bar: Eye | Sliding 3-Subtab | Plus */}
      <div style={{ padding: '6px 12px 6px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <button onClick={() => setHidden(h => !h)} className="qh-tap" style={{ width: 28, height: 28, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: theme.textSub }}>
          <UiIcon name="eye" size={ICON_SIZE.toolbar} />
        </button>

        <div style={{ position: 'relative', display: 'grid', gridTemplateColumns: 'repeat(3,1fr)', width: 176, padding: 3, borderRadius: theme.scroll ? 4 : 999, background: theme.surfaceSoft, border: `1px solid ${theme.border}` }}>
          <div className="qh-pill-thumb" style={{ width: 'calc((100% - 6px) / 3)', transform: `translateX(${subIdx * 100}%)`, borderRadius: theme.scroll ? 2 : 999, background: theme.surfaceSolid }} />
          {ASSET_SUBS.map((lb, i) => (
            <button key={lb} onClick={() => onSubChange(i)} style={{ position: 'relative', zIndex: 2, height: 24, fontSize: 12, fontWeight: subIdx === i ? 700 : 500, color: subIdx === i ? theme.text : theme.textSub }}>{lb}</button>
          ))}
        </div>

        <div style={{ width: 28, height: 28, borderRadius: theme.scroll ? 3 : '50%', background: theme.surface, border: `1px solid ${theme.border}`, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: theme.primary }}>
          <UiIcon name="plus" size={ICON_SIZE.toolbar} color={theme.primary} />
        </div>
      </div>

      {/* Minimal 3-Dot Indicator (Zero Swipe Hint Text!) */}
      <div style={{ display: 'flex', justifyContent: 'center', gap: 5, marginBottom: 8 }}>
        {[0, 1, 2].map(i => (
          <span key={i} style={{
            width: subIdx === i ? 14 : 4, height: 4, borderRadius: 99,
            background: subIdx === i ? (theme.scroll ? theme.highlight : theme.primary) : theme.borderStrong,
            transition: 'width 0.25s cubic-bezier(0.34,1.32,0.64,1)',
          }} />
        ))}
      </div>

      <div className="no-sb" style={{ flex: 1, overflowY: 'auto', padding: '0 12px 12px', display: 'flex', flexDirection: 'column', gap: 10 }}>
        <div style={{
          padding: '14px 15px', borderRadius: theme.cardRadius,
          background: theme.scroll ? theme.surface : theme.heroBg,
          backdropFilter: theme.glass ? 'blur(24px) saturate(190%)' : 'none',
          border: `1px solid ${theme.scroll ? theme.border : (theme.dark ? theme.borderStrong : 'rgba(255,255,255,0.35)')}`,
          borderTop: theme.scroll ? `2px solid ${theme.primary}` : undefined,
          boxShadow: theme.cardShadow,
          color: theme.scroll ? theme.text : theme.heroText,
        }}>
          <div style={{ fontSize: 11.5, opacity: 0.78 }}>{subIdx === 0 ? '净资产' : subIdx === 1 ? '在用物品原值' : '月度订阅均摊'}</div>
          <div style={{ margin: '5px 0 10px' }}>
            {hidden ? (
              <span style={{ fontSize: 26, fontWeight: 800, letterSpacing: 3 }}>••••••</span>
            ) : (
              <AmountText value={subIdx === 0 ? 108040.00 : subIdx === 1 ? 27998.00 : 232.50} size={28} weight={800} color={theme.scroll ? theme.text : theme.heroText} />
            )}
          </div>
          <div style={{ display: 'flex', gap: 20, fontSize: 11, opacity: 0.86 }}>
            <span className="tnum">{subIdx === 0 ? '总资产 ¥108,720' : subIdx === 1 ? '在用 12 件' : '生效 6 项'}</span>
            <span className="tnum">{subIdx === 0 ? '负债 ¥680' : subIdx === 1 ? '日均 ¥107.5' : '年计 ¥2,790'}</span>
          </div>
        </div>

        <div style={{ borderRadius: theme.cardRadius, background: theme.surface, backdropFilter: theme.glass ? 'blur(22px)' : 'none', border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow, overflow: 'hidden' }}>
          {list.map((it, idx) => (
            <div key={it.name} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '10px 12px', borderTop: idx > 0 ? `1px solid ${theme.border}` : 'none' }}>
              <Icon3D name={it.icon} themeId={theme.id} size={ICON_SIZE.list} />
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontSize: 13, fontWeight: 700, color: theme.text }}>{it.name}</div>
                <div style={{ fontSize: 10.5, color: theme.textMute, marginTop: 1 }}>{it.sub}</div>
              </div>
              {hidden ? (
                <span style={{ fontSize: 13, color: theme.textMute }}>••••</span>
              ) : (
                <AmountText value={it.amt} size={14} weight={700} color={theme.text} />
              )}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

/* ================================================================
   18. MINE SCREEN (我的 · 3D 功能图标 + 清晰 3 分组 + 唯一隐私入口 + 账本管理)
================================================================ */
function MineScreen({ theme, activeProvider, ledgers, onNavigate, onCycleTheme, onPreview }) {
  const [directory, setDirectory] = useState(null);
  const def = ledgers.find(l => l.isDefault) || ledgers[0];

  const groups = [
    [
      { icon: 'bolt', title: '自动记账', value: '已开启 · 3 个应用', onClick: () => onPreview('自动记账') },
      { icon: 'aiChip', title: 'AI 服务商', value: activeProvider.name, onClick: () => onNavigate('providers') },
      { icon: 'chats3d', title: '会话管理', value: '', onClick: () => onNavigate('sessions') },
      { icon: 'mic3d', title: '离线语音', value: 'SenseVoice', onClick: () => onPreview('离线语音') },
    ],
    [
      { icon: 'ledger3d', title: '账本管理', value: `默认·${def.name}`, onClick: () => onNavigate('ledgers') },
      { icon: 'theme3d', title: '外观主题', value: theme.name, onClick: onCycleTheme },
      { icon: 'wallet3d', title: '账户管理', value: '63 个', onClick: () => setDirectory('account') },
      { icon: 'people3d', title: '关联人', value: '45 人', onClick: () => setDirectory('person') },
      { icon: 'import3d', title: '导入账单', value: '', onClick: () => onPreview('导入账单') },
      { icon: 'cloud3d', title: '数据备份', value: '2 天前', onClick: () => onPreview('数据备份') },
    ],
    [
      { icon: 'shield3d', title: '隐私与安全', value: '', onClick: () => onNavigate('privacy') },
    ],
  ];

  return (
    <div className="no-sb" style={{ flex: 1, overflowY: 'auto', padding: '3px 12px 6px', display: 'flex', flexDirection: 'column', gap: 8, position: 'relative', zIndex: 5 }}>
      {/* Clean Profile Header */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '6px 4px 2px' }}>
        <img src={MASCOT_DATA_URL} alt="" style={{
          width: 48, height: 48, borderRadius: theme.scroll ? 8 : '50%', objectFit: 'cover',
          border: `1.5px solid ${theme.borderStrong}`,
          boxShadow: theme.scroll ? 'none' : '0 4px 12px rgba(0,0,0,0.10)',
        }} />
        <div style={{ minWidth: 0 }}>
          <div className={theme.scroll ? 'serif' : ''} style={{ fontSize: 17, fontWeight: 800, color: theme.text }}>清欢账本</div>
          <div className="tnum" style={{ fontSize: 11.5, color: theme.textSub, marginTop: 2, whiteSpace: 'nowrap' }}>42 天 · 14,618 笔</div>
        </div>
      </div>

      {groups.map((grp, gi) => (
        <div key={gi} style={{
          borderRadius: theme.cardRadius, background: theme.surface,
          backdropFilter: theme.glass ? 'blur(22px) saturate(190%)' : 'none',
          border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow, overflow: 'hidden', flexShrink: 0,
        }}>
          {grp.map((row, ri) => (
            <button key={row.title} onClick={row.onClick} className="qh-tap" style={{
              width: '100%', display: 'flex', alignItems: 'center', gap: 10, padding: '3px 12px', textAlign: 'left',
              borderTop: ri > 0 ? `1px solid ${theme.border}` : 'none',
            }}>
              <Icon3D name={row.icon} themeId={theme.id} size={ICON_SIZE.list} />
              <span style={{ flex: 1, fontSize: 13.5, fontWeight: 600, color: theme.text }}>{row.title}</span>
              {row.value && (
                <span style={{ fontSize: 11, color: theme.textMute, maxWidth: 138, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{row.value}</span>
              )}
              <UiIcon name="chevron" size={14} color={theme.textMute} />
            </button>
          ))}
        </div>
      ))}
      {directory && <HighCardinalityDrawer theme={theme} kind={directory} onClose={() => setDirectory(null)} />}
    </div>
  );
}

/* ================================================================
   19. AI PROVIDERS SCREEN (官方 SVG 图标 + 月度 Token/缓存/费用面板 + 零重复隐私开关)
================================================================ */
function AiProvidersScreen({ theme, activeProviderId, onSelectProvider, onBack, onOpenPrivacy }) {
  const active = PROVIDERS.find(p => p.id === activeProviderId) || PROVIDERS[0];
  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position: 'relative', zIndex: 5 }}>
      <div style={{ padding: '6px 12px 8px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <button onClick={onBack} className="qh-tap" style={{ width: 28, height: 28, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: theme.text }}><UiIcon name="back" size={ICON_SIZE.toolbar} /></button>
        <span className={theme.scroll ? 'serif' : ''} style={{ fontSize: 15, fontWeight: 700, color: theme.text }}>AI 服务商</span>
        <div style={{ width: 28, height: 28, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: theme.primary }}><UiIcon name="plus" size={ICON_SIZE.toolbar} color={theme.primary} /></div>
      </div>

      <div className="no-sb" style={{ flex: 1, overflowY: 'auto', padding: '0 12px 14px', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {/* Monthly Token / Cache Hit / Estimated Cost Dashboard */}
        <div style={{
          padding: '12px 13px', borderRadius: theme.cardRadius, background: theme.surface,
          backdropFilter: theme.glass ? 'blur(22px) saturate(190%)' : 'none',
          border: `1px solid ${theme.borderStrong}`, boxShadow: theme.cardShadow,
        }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 9 }}>
              <ProviderLogo id={active.id} size={ICON_SIZE.provider} />
              <div>
                <div style={{ fontSize: 13.5, fontWeight: 700, color: theme.text }}>{active.name}</div>
                <div style={{ fontSize: 10.5, color: theme.textMute }}>{active.model}</div>
              </div>
            </div>
            <span style={{ fontSize: 12, fontWeight: 600, color: theme.primary }}>当前服务商</span>
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 6, paddingTop: 9, borderTop: `1px solid ${theme.border}` }}>
            <div>
              <div style={{ fontSize: 10, color: theme.textMute }}>本月 Token</div>
              <div className="tnum" style={{ fontSize: 14, fontWeight: 800, color: theme.text, marginTop: 2 }}>148.2K</div>
            </div>
            <div>
              <div style={{ fontSize: 10, color: theme.textMute }}>缓存命中</div>
              <div className="tnum" style={{ fontSize: 14, fontWeight: 800, color: theme.income, marginTop: 2 }}>78.4%</div>
            </div>
            <div>
              <div style={{ fontSize: 10, color: theme.textMute }}>估算费用</div>
              <div className="tnum" style={{ fontSize: 14, fontWeight: 800, color: theme.text, marginTop: 2 }}>¥0.18</div>
            </div>
          </div>
        </div>

        {/* Official Brand Provider List */}
        <div style={{ borderRadius: theme.cardRadius, background: theme.surface, backdropFilter: theme.glass ? 'blur(22px)' : 'none', border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow, overflow: 'hidden' }}>
          {PROVIDERS.slice(0, 6).map((p, idx) => {
            const isCur = p.id === active.id;
            return (
              <div key={p.id} onClick={() => onSelectProvider(p.id)} className="qh-tap" style={{
                display: 'flex', alignItems: 'center', gap: 10, padding: '10px 12px', cursor: 'pointer',
                background: isCur ? theme.primarySoft : 'transparent',
                borderTop: idx > 0 ? `1px solid ${theme.border}` : 'none',
              }}>
                <ProviderLogo id={p.id} size={ICON_SIZE.provider} />
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                    <span style={{ fontSize: 13, fontWeight: 700, color: theme.text }}>{p.name}</span>
                    {p.vision && <span style={{ fontSize: 9.5, padding: '1px 5px', borderRadius: 4, background: theme.surfaceSoft, color: theme.textSub }}>识图</span>}
                  </div>
                  <div className="tnum" style={{ fontSize: 10.5, color: theme.textMute, marginTop: 1 }}>{p.model} · ¥{p.inPrice}/M</div>
                </div>
                {isCur ? (
                  <span style={{
                    fontSize: 10.5, fontWeight: 700, padding: '3px 9px', borderRadius: theme.scroll ? 3 : 99,
                    background: theme.scroll ? theme.highlight : theme.primaryGrad,
                    color: theme.scroll ? '#FAF7F0' : theme.onPrimary,
                  }}>使用中</span>
                ) : (
                  <span style={{ fontSize: 11, fontWeight: 600, color: theme.textSub }}>切换</span>
                )}
              </div>
            );
          })}
        </div>

        {/* Quiet Single Redirect Link to Unique Privacy Hub */}
        <button onClick={onOpenPrivacy} style={{ textAlign: 'center', fontSize: 11.5, color: theme.textMute, padding: '6px 0' }}>
          隐私与安全 ›
        </button>
      </div>
    </div>
  );
}

/* ================================================================
   20. UNIQUE PRIVACY HUB (全应用唯一隐私与安全总控)
================================================================ */
function PrivacyHubScreen({ theme, onBack, sw, onChange }) {
  const sections = [
    { title: '访问保护', rows: [['应用锁', 'lock'], ['防截屏', 'shot'], ['多任务隐藏', 'recents']] },
    { title: 'AI 外发授权', rows: [['小票图片', 'img'], ['分类名录', 'cat'], ['对话上下文', 'ctx'], ['月度汇总', 'sum']] },
  ];
  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position: 'relative', zIndex: 5 }}>
      <div style={{ padding: '6px 12px 8px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <button onClick={onBack} className="qh-tap" style={{ width: 28, height: 28, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: theme.text }}><UiIcon name="back" size={ICON_SIZE.toolbar} /></button>
        <span className={theme.scroll ? 'serif' : ''} style={{ fontSize: 15, fontWeight: 700, color: theme.text }}>隐私与安全</span>
        <div style={{ width: 28 }} />
      </div>

      <div className="no-sb" style={{ flex: 1, overflowY: 'auto', padding: '0 12px 14px', display: 'flex', flexDirection: 'column', gap: 11 }}>
        {sections.map(sec => (
          <div key={sec.title}>
            <div style={{ fontSize: 11, fontWeight: 700, color: theme.textMute, padding: '0 4px 5px' }}>{sec.title}</div>
            <div style={{ borderRadius: theme.cardRadius, background: theme.surface, backdropFilter: theme.glass ? 'blur(22px)' : 'none', border: `1px solid ${theme.border}`, boxShadow: theme.cardShadow, overflow: 'hidden' }}>
              {sec.rows.map(([label, key], idx) => (
                <div key={key} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '10px 12px', borderTop: idx > 0 ? `1px solid ${theme.border}` : 'none' }}>
                  <span style={{ fontSize: 13, fontWeight: 600, color: theme.text }}>{label}</span>
                  <Toggle label={label} checked={sw[key]} onChange={value => onChange(key, value)} theme={theme} />
                </div>
              ))}
            </div>
          </div>
        ))}
        <div>
          <div style={{ fontSize: 11, fontWeight: 700, color: theme.textMute, padding: '0 4px 5px' }}>本地安全</div>
          <div style={{ borderRadius: theme.cardRadius, background: theme.surface, backdropFilter: theme.glass ? 'blur(22px)' : 'none', border: `1px solid ${theme.border}`, overflow: 'hidden' }}>
            {[['数据库加密', 'SQLCipher 已启用'], ['密钥存储', '系统安全区']].map(([k, v], i) => (
              <div key={k} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '10px 12px', borderTop: i > 0 ? `1px solid ${theme.border}` : 'none' }}>
                <span style={{ fontSize: 13, fontWeight: 600, color: theme.text }}>{k}</span>
                <span style={{ fontSize: 11.5, fontWeight: 600, color: theme.income }}>{v}</span>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}

/* ================================================================
   21. INTERACTIVE ANDROID PHONE FRAME (with Nested Boundary Swipe)
================================================================ */
function QingHuanPhone({ themeId, initialScreen = 'ai', compact = false, externalThemeCycle }) {
  const theme = THEMES[themeId];
  const [screen, setScreen] = useState(initialScreen);
  const [privacy, setPrivacy] = useState({
    lock: true, shot: false, recents: false, img: true, cat: false, ctx: false, sum: false,
  });
  const [assetSub, setAssetSub] = useState(0);
  const [ledgers, setLedgers] = useState(INITIAL_LEDGERS);
  const defaultLedger = ledgers.find(l => l.isDefault) || ledgers[0];
  const [selectedLedgerFilter, setSelectedLedgerFilter] = useState(defaultLedger.id);
  const [aiTargetLedgerId, setAiTargetLedgerId] = useState(defaultLedger.id);
  const [ledgerDrawerMode, setLedgerDrawerMode] = useState(null); // null | 'filter' | 'aiTarget'
  const [bills, setBills] = useState(INITIAL_BILLS);
  const [activeProviderId, setActiveProviderId] = useState('deepseek');
  // Keep the calling screen mounted so returning restores its filters and scroll position.
  const [editor, setEditor] = useState(null);
  const openEditor = (draft = null) => setEditor({draft});
  const closeEditor = () => {
    if (editor) setEditor(null);
    else setScreen('ai'); // Standalone editor in the design gallery.
  };
  const [voiceOpen, setVoiceOpen] = useState(false);
  const [blankInput, setBlankInput] = useState('');
  const [toast, setToast] = useState(null);

  const [sessions, setSessions] = useState(() => {
    const initialMessages = [
      { id: 'u1', role: 'user', text: '昨晚和朋友吃海底捞 268 微信付，顺便买两杯霸王茶姬 34' },
      {
        id: 'a1', role: 'ai', kind: 'booked', undone: false,
        drafts: INITIAL_BILLS.filter(b => ['b4','b5'].includes(b.id)),
        usage: { prompt: 1080, cached: 875, completion: 160, total: 1240, cacheHit: 81, cost: 0.0012, model: 'deepseek-chat', latency: 0.78 },
      },
      { id: 'u2', role: 'user', text: '这个月餐饮和订阅各花了多少？' },
      {
        id: 'a2', role: 'ai', kind: 'summary',
        items: [
          { label: '餐饮食品', pct: '38%', val: 938.00 },
          { label: '订阅数码', pct: '18%', val: 444.00 },
        ],
        usage: { prompt: 1220, cached: 1040, completion: 190, total: 1410, cacheHit: 85, cost: 0.0014, model: 'deepseek-chat', latency: 0.64 },
      },
    ];
    const recap = (id, title, time, text, labels, amounts) => ({
      id, title, time, messages: [
        { id:id+'-q', role:'user', text },
        { id:id+'-a', role:'ai', kind:'summary', items:labels.map((label,i)=>({
          label, val:amounts[i], pct:Math.round(100*amounts[i]/(amounts[0]+amounts[1]))+'%',
        })) },
      ],
    });
    return [
      {id:'meals', title:'聚餐与本月开销', time:'09:40', messages:initialMessages},
      {...recap('travel','杭州出行','昨天','去杭州的车票和住宿分别花了多少？',['交通出行','住宿'],[216,480]), pinned:true},
      recap('monthly','订阅整理','12月22日','看看本月软件和影音会员的开销',['软件订阅','影音会员'],[148,39]),
      recap('home','周末采购','12月20日','上周生鲜和日用品分别花了多少？',['生鲜','日用品'],[84.2,65]),
      recap('rides','通勤开销','12月18日','对比这周的地铁和打车支出',['公交地铁','打车'],[42,96]),
      recap('coffee','咖啡与早餐','12月15日','工作日早餐和咖啡各花了多少？',['早餐','咖啡'],[68,112]),
    ];
  });
  const [sessionId, setSessionId] = useState('meals');
  const [historyOpen, setHistoryOpen] = useState(false);
  const [fromHistory, setFromHistory] = useState(false);
  const current = sessions.find(s => s.id === sessionId);
  const messages = current?.messages || [];
  const replies = useRef(new Map());
  useEffect(() => () => replies.current.forEach((id, timer)=>clearTimeout(timer)), []);
  const patchSession = (id, update) => setSessions(list=>list.map(s=>s.id!==id ? s :
    {...s,...(typeof update==='function' ? update(s) : update)}));
  const selectSession = id => {
    setSessionId(id);
    setHistoryOpen(false);
    setScreen('ai');
  };
  const startSession = () => {
    if (!current) {
      showToast('已在新会话中');
      return;
    }
    selectSession(null);
  };
  const deleteSession = id => {
    replies.current.forEach((owner,timer)=>{
      if (owner === id) {clearTimeout(timer); replies.current.delete(timer);}
    });
    setSessions(list=>list.filter(s=>s.id!==id));
    if (id===sessionId) setSessionId(null);
  };
  useEffect(() => { setScreen(initialScreen); setEditor(null); setHistoryOpen(false); setFromHistory(false); }, [initialScreen]);

  const showToast = (msg) => {
    setToast(msg);
    setTimeout(() => setToast(t => (t === msg ? null : t)), 2000);
  };

  const activeProvider = PROVIDERS.find(p => p.id === activeProviderId) || PROVIDERS[0];
  const aiLedger = ledgers.find(l => l.id === aiTargetLedgerId && l.enabledForBookkeeping) || defaultLedger;

  // Nested horizontal swipe (Main 5 tabs + Assets 3 sub-tabs with boundary passthrough + rubber-band)
  const dragRef = useRef({ active: false, x0: 0, dx: 0 });
  const [dragOffset, setDragOffset] = useState(0);

  const onPointerDown = (e) => {
    if (editor || historyOpen || !MAIN_TABS.includes(screen) || e.target.closest('input, button, .qh-nav')) return;
    dragRef.current = { active: true, x0: e.clientX, dx: 0 };
  };
  const onPointerMove = (e) => {
    if (!dragRef.current.active) return;
    const dx = e.clientX - dragRef.current.x0;
    dragRef.current.dx = dx;
    const idx = MAIN_TABS.indexOf(screen);
    const atLeftEdge = idx === 0 && dx > 0;
    const atRightEdge = idx === MAIN_TABS.length - 1 && dx < 0;
    setDragOffset(atLeftEdge || atRightEdge ? dx * 0.22 : dx * 0.48);
  };
  const onPointerUp = () => {
    if (!dragRef.current.active) return;
    const dx = dragRef.current.dx;
    dragRef.current.active = false;
    setDragOffset(0);
    if (Math.abs(dx) < 52) return;
    const idx = MAIN_TABS.indexOf(screen);
    if (screen === 'assets') {
      if (dx < 0) {
        if (assetSub < 2) setAssetSub(s => s + 1);
        else setScreen('mine');
      } else {
        if (assetSub > 0) setAssetSub(s => s - 1);
        else setScreen('ai');
      }
      return;
    }
    if (dx < 0 && idx < MAIN_TABS.length - 1) setScreen(MAIN_TABS[idx + 1]);
    else if (dx > 0 && idx > 0) setScreen(MAIN_TABS[idx - 1]);
  };

  const handleSetDefaultLedger = (id) => {
    if (!ledgers.some(l => l.id === id && l.enabledForBookkeeping)) return;
    setLedgers(prev => prev.map(l => ({ ...l, isDefault: l.id === id })));
    setSelectedLedgerFilter(id);
    setAiTargetLedgerId(id);
    const target = ledgers.find(l => l.id === id);
    if (target) showToast(`已设「${target.name}」为默认账本`);
  };

  const handleToggleBookkeeping = (id) => {
    const target = ledgers.find(l => l.id === id);
    if (!target) return;
    if (target.isDefault) {
      showToast('请先将其他账本设为默认');
      return;
    }
    const enabled = !target.enabledForBookkeeping;
    setLedgers(prev => prev.map(l => l.id === id ? { ...l, enabledForBookkeeping: enabled } : l));
    showToast(enabled ? `「${target.name}」已启用记账` : `「${target.name}」已移至历史账本`);
  };

  const handleSendAi = (text) => {
    const numMatch = text.match(/(\d+(?:\.\d{1,2})?)/);
    const amt = numMatch ? parseFloat(numMatch[1]) : 45.00;
    const title = text.replace(/小票识图：/, '').replace(/\d+(?:\.\d{1,2})?/, '').replace(/微信.*|支付宝.*/, '').trim() || '日常消费';
    const userMsg = { id: `u_${Date.now()}`, role: 'user', text };
    const owner = sessionId || 'chat-'+Date.now();
    if (!sessionId) { setSessionId(owner); setBlankInput(''); }
    // Keep replies attached to their source, even when the user switches away.
    setSessions(list => {
      const session = list.find(s => s.id === owner) || {id:owner,messages:[]};
      return [{
        ...session, title:session.messages.length ? session.title : text.slice(0,24),
        messages:[...session.messages, userMsg], time:'刚刚', pending:(session.pending || 0)+1,
      }, ...list.filter(s=>s.id!==owner)];
    });
    const timer = setTimeout(() => {
      replies.current.delete(timer);
      const newBill = {
        id: `ai_${Date.now()}`, title, catId: 'food', catName: '餐饮食品', sub: '饭店',
        account: '微信·零钱通', person: text.includes('朋友') ? '朋友A' : '无',
        ledgerId: aiLedger.id, ledgerName: aiLedger.name, amount: amt, type: 'expense',
        day: '12月24日 · 今日', month: '2026年12月', time: '09:41', source: '智记', note: title,
      };
      setBills(p => [newBill, ...p]);
      patchSession(owner, s => ({ pending:s.pending-1, messages:[...s.messages, {
        id: `a_${Date.now()}`, role: 'ai', kind: 'booked', undone: false,
        drafts: [newBill],
        usage: { prompt: 960, cached: 800, completion: 120, total: 1080, cacheHit: 83, cost: 0.0009, model: activeProvider.model, latency: 0.62 },
      }] }));
    }, 360);
    replies.current.set(timer,owner);
  };

  const handleUndoAi = (msgId) => {
    const target = messages.find(m => m.id === msgId);
    if (!target || !target.drafts) return;
    const willUndo = !target.undone;
    patchSession(sessionId, { messages:messages.map(m => m.id === msgId ? { ...m, undone: willUndo } : m) });
    const ids = new Set(target.drafts.map(d => d.id));
    if (willUndo) {
      setBills(p => p.filter(b => !ids.has(b.id)));
      showToast('已撤销并移出账单');
    } else {
      setBills(p => [...target.drafts, ...p]);
      showToast('已重新入账');
    }
  };

  const handleSaveManual = (bill, stay) => {
    setBills(prev => {
      const idx = prev.findIndex(b => b.id === bill.id);
      if (idx >= 0) {
        const copy = [...prev];
        copy[idx] = bill;
        return copy;
      }
      return [bill, ...prev];
    });
    // Editing from Bills can affect a session that is not currently open.
    setSessions(list => list.map(s => ({
      ...s, messages:s.messages.map(m => !m.drafts ? m : ({
        ...m, drafts:m.drafts.map(d => d.id === bill.id ? { ...d, ...bill } : d),
      })),
    })));
    showToast(`已记入「${bill.ledgerName}」`);
    if (!stay) closeEditor();
    else if (editor?.draft) openEditor();
  };

  const showBottomBar = !editor && MAIN_TABS.includes(screen);

  return (
    <div data-theme={themeId} style={{
      width: compact ? 314 : 332,
      height: compact ? 678 : 716,
      borderRadius: 42,
      padding: 8,
      background: '#161B1D',
      boxShadow: '0 22px 54px rgba(14,24,28,0.22), 0 4px 14px rgba(0,0,0,0.12)',
      position: 'relative', flexShrink: 0,
      '--ph-color': theme.placeholder,
    }}>
      <div
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerLeave={onPointerUp}
        style={{
          width: '100%', height: '100%', borderRadius: 35, overflow: 'hidden',
          position: 'relative', display: 'flex', flexDirection: 'column',
          background: theme.canvas, color: theme.text, userSelect: 'none',
        }}
      >
        <ThemeBackdrop theme={theme} />
        <StatusBar theme={theme} />

        {toast && (
          <div className="qh-toast" style={{ background: theme.dark ? '#DFC080' : '#182A26', color: theme.dark ? '#141008' : '#FFFFFF' }}>
            {toast}
          </div>
        )}

        <div inert={historyOpen ? '' : undefined} style={{
          flex: 1, display: 'flex', flexDirection: 'column', minHeight: 0, position:'relative',
          transform: dragOffset ? `translateX(${dragOffset}px)` : 'none',
          transition: dragOffset ? 'none' : 'transform 0.28s cubic-bezier(0.22,1,0.36,1)',
        }}>
          {(editor || screen === 'editor' || screen === 'icons') && (
            <ManualBookkeepingSheet key={screen} showIcons={screen === 'icons'}
              theme={theme}
              ledgers={ledgers}
              defaultLedger={defaultLedger}
              initialDraft={editor?.draft}
              onSave={handleSaveManual}
              onClose={closeEditor}
              onSetDefault={handleSetDefaultLedger}
              onOpenLedgerManager={() => { setEditor(null); setScreen('ledgers'); }}
            />
          )}
          <div style={{display:editor ? 'none' : 'contents'}}>
            {screen === 'ai' && (
              <AiChatScreen key={sessionId || 'blank'}
                sessionTitle={current?.title || '新会话'}
                input={current ? current.input || '' : blankInput}
                setInput={input => current ? patchSession(sessionId,{input}) : setBlankInput(input)}
                onNewSession={startSession}
                onHistory={() => setHistoryOpen(true)}
                theme={theme}
                messages={messages}
                activeProvider={activeProvider}
                activeLedger={aiLedger}
                onOpenLedgerDrawer={() => setLedgerDrawerMode('aiTarget')}
                onSend={handleSendAi}
                onUndo={handleUndoAi}
                onEditEntry={openEditor}
                onOpenManual={() => openEditor()}
                onVoice={() => setVoiceOpen(true)}
                thinking={!!current?.pending}
              />
            )}
            {screen === 'bills' && (
              <BillsScreen
                theme={theme}
                bills={bills}
                ledgers={ledgers}
                selectedLedgerFilter={selectedLedgerFilter}
                onOpenLedgerDrawer={() => setLedgerDrawerMode('filter')}
                onOpenEditor={openEditor}
                onDeleteBill={(id) => { setBills(p => p.filter(x => x.id !== id)); showToast('已移入回收站'); }}
              />
            )}
          </div>
          {screen === 'ledgers' && (
            <LedgersManagerScreen
              theme={theme}
              ledgers={ledgers}
              onSetDefault={handleSetDefaultLedger}
              onToggleBookkeeping={handleToggleBookkeeping}
              onBack={() => setScreen('mine')}
            />
          )}
          {screen === 'stats' && (
            <StatsScreen
              theme={theme}
              ledgers={ledgers}
              selectedLedgerFilter={selectedLedgerFilter}
              onOpenLedgerDrawer={() => setLedgerDrawerMode('filter')}
            />
          )}
          {screen === 'assets' && (
            <AssetsScreen theme={theme} subIdx={assetSub} onSubChange={setAssetSub} />
          )}
          {screen === 'mine' && (
            <MineScreen
              theme={theme}
              activeProvider={activeProvider}
              ledgers={ledgers}
              onNavigate={s => { setFromHistory(false); setScreen(s); }}
              onPreview={title => showToast(title + ' · 仅展示入口')}
              onCycleTheme={() => externalThemeCycle && externalThemeCycle()}
            />
          )}
          {screen === 'sessions' && (
            <SessionList theme={theme} sessions={sessions} currentId={sessionId}
              backLabel={fromHistory ? '返回历史会话' : '返回我的'}
              onSelect={selectSession} onChange={patchSession} onDelete={deleteSession}
              onClose={() => {
                setScreen(fromHistory ? 'ai' : 'mine');
                setHistoryOpen(fromHistory);
                setFromHistory(false);
              }}/>
          )}
          {screen === 'providers' && (
            <AiProvidersScreen
              theme={theme}
              activeProviderId={activeProviderId}
              onSelectProvider={(id) => { setActiveProviderId(id); showToast('已切换服务商'); }}
              onBack={() => setScreen('mine')}
              onOpenPrivacy={() => setScreen('privacy')}
            />
          )}
          {screen === 'privacy' && (
            <PrivacyHubScreen theme={theme} onBack={() => setScreen('mine')} sw={privacy}
              onChange={(key, value) => setPrivacy(prev => ({ ...prev, [key]: value }))} />
          )}
        </div>

        {showBottomBar && (
          <ThemeBottomBar blocked={historyOpen}
            theme={theme}
            currentTab={screen}
            onSelectTab={(t) => setScreen(t)}
            onVoiceTrigger={() => setVoiceOpen(true)}
          />
        )}

        {historyOpen && (
          <SessionList drawer theme={theme} sessions={sessions} currentId={sessionId}
            onSelect={selectSession} onClose={()=>setHistoryOpen(false)}
            onManage={()=>{setHistoryOpen(false);setFromHistory(true);setScreen('sessions');}}/>
        )}

        {voiceOpen && (
          <VoiceOverlay
            theme={theme}
            onClose={() => setVoiceOpen(false)}
            onCommit={(t) => { setVoiceOpen(false); setScreen('ai'); handleSendAi(t); }}
          />
        )}

        {ledgerDrawerMode && (
          <LedgerDrawer
            theme={theme}
            ledgers={ledgers}
            mode={ledgerDrawerMode === 'aiTarget' ? 'bookkeeping' : 'filter'}
            selectedId={selectedLedgerFilter}
            selectedIds={[aiLedger.id]}
            onSelect={(id) => setSelectedLedgerFilter(id)}
            onToggleMulti={(id) => { setAiTargetLedgerId(id); setLedgerDrawerMode(null); showToast('已切换智记目标账本'); }}
            onSetDefault={handleSetDefaultLedger}
            onOpenManager={() => setScreen('ledgers')}
            onClose={() => setLedgerDrawerMode(null)}
          />
        )}
      </div>
    </div>
  );
}

/* ================================================================
   22. SHOWCASE STAGE (四主题同屏对比 / 单主题 9 屏全景)
================================================================ */
function App() {
  const [mode, setMode] = useState('matrix'); // 'matrix' | 'gallery'
  const [activePage, setActivePage] = useState('ai');
  const [galleryTheme, setGalleryTheme] = useState('yunxiu');
  const themeOrder = ['yunxiu', 'xuantian', 'sujian', 'qingbi'];

  const cycleTheme = () => {
    setGalleryTheme(cur => themeOrder[(themeOrder.indexOf(cur) + 1) % themeOrder.length]);
  };

  const bgStyle = mode === 'gallery'
    ? (galleryTheme === 'xuantian'
        ? '#0B1418'
        : galleryTheme === 'sujian'
          ? '#ECE5D6'
          : galleryTheme === 'qingbi'
            ? 'linear-gradient(140deg, #C7EFEF 0%, #D9EFFD 100%)'
            : '#E9F2EE')
    : '#EAEEF0';
  const isDarkStage = mode === 'gallery' && galleryTheme === 'xuantian';

  return (
    <div style={{ minHeight: '100vh', background: bgStyle, color: isDarkStage ? '#F1F3EE' : '#162925', padding: '18px 24px 36px', transition: 'background 0.3s ease' }}>
      {/* Top Showcase Toolbar */}
      <div style={{ maxWidth: 1420, margin: '0 auto 18px', display: 'flex', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 11 }}>
          <img src={MASCOT_DATA_URL} alt="" style={{ width: 34, height: 34, borderRadius: 10, objectFit: 'cover', boxShadow: '0 4px 12px rgba(0,0,0,0.12)' }} />
          <div>
            <div style={{ fontSize: 16, fontWeight: 800 }}>清欢账本 · v5 交互原型</div>
            <div style={{ fontSize: 11.5, opacity: 0.68 }}>四主题底栏 · 立体分类 · 120 款可选图标</div>
          </div>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <div style={{ display: 'inline-flex', padding: 3, borderRadius: 999, background: isDarkStage ? 'rgba(255,255,255,0.08)' : 'rgba(255,255,255,0.85)', border: '1px solid rgba(0,0,0,0.08)' }}>
            {[['matrix', '四主题同屏对比'], ['gallery', '单主题 9 屏全景']].map(([k, lb]) => (
              <button key={k} onClick={() => setMode(k)} style={{
                padding: '6px 14px', borderRadius: 999, fontSize: 12, fontWeight: 700,
                background: mode === k ? (isDarkStage ? '#DFC080' : '#162925') : 'transparent',
                color: mode === k ? (isDarkStage ? '#141008' : '#FFFFFF') : (isDarkStage ? '#B6C7C4' : '#4E635E'),
              }}>{lb}</button>
            ))}
          </div>

          {mode === 'gallery' && (
            <div style={{ display: 'inline-flex', padding: 3, borderRadius: 999, background: isDarkStage ? 'rgba(255,255,255,0.08)' : 'rgba(255,255,255,0.85)', border: '1px solid rgba(0,0,0,0.08)' }}>
              {themeOrder.map(tid => (
                <button key={tid} onClick={() => setGalleryTheme(tid)} style={{
                  padding: '6px 12px', borderRadius: 999, fontSize: 12, fontWeight: 700,
                  background: galleryTheme === tid ? THEMES[tid].primary : 'transparent',
                  color: galleryTheme === tid ? THEMES[tid].onPrimary : (isDarkStage ? '#B6C7C4' : '#4E635E'),
                }}>{THEMES[tid].name}</button>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Matrix Mode: 4 Themes Side-by-Side */}
      {mode === 'matrix' ? (
        <div style={{ maxWidth: 1420, margin: '0 auto' }}>
          <div style={{ display: 'flex', justifyContent: 'center', flexWrap: 'wrap', gap: 7, marginBottom: 20 }}>
            {[...PAGES, { id: 'sessions', label: '会话管理' }, { id: 'icons', label: '图标库' }].map(p => {
              const active = activePage === p.id;
              return (
                <button key={p.id} onClick={() => setActivePage(p.id)} className="qh-tap" style={{
                  padding: '6px 14px', borderRadius: 999, fontSize: 12.5, fontWeight: active ? 700 : 600,
                  background: active ? '#1F6B5B' : 'rgba(255,255,255,0.86)',
                  color: active ? '#FFFFFF' : '#3C544E',
                  border: '1px solid rgba(0,0,0,0.07)',
                  boxShadow: active ? '0 4px 12px rgba(31,107,91,0.25)' : 'none',
                }}>{p.label}</button>
              );
            })}
          </div>

          <div data-matrix style={{ display: 'flex', flexWrap: 'wrap', justifyContent: 'center', gap: 22 }}>
            {themeOrder.map(tid => (
              <div key={tid} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
                <div style={{ textAlign: 'center' }}>
                  <div style={{ fontSize: 14, fontWeight: 800 }}>{THEMES[tid].name}</div>
                  <div style={{ fontSize: 11, color: '#5A706B', marginTop: 2 }}>{THEMES[tid].subtitle}</div>
                </div>
                <QingHuanPhone themeId={tid} initialScreen={activePage} compact />
              </div>
            ))}
          </div>
        </div>
      ) : (
        /* Gallery Mode: Single Theme All 9 Screens */
        <div style={{ maxWidth: 1460, margin: '0 auto', display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', justifyItems: 'center', gap: '26px 18px' }}>
          {PAGES.map(p => (
            <div key={`${galleryTheme}-${p.id}`} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 9 }}>
              <div style={{ fontSize: 13, fontWeight: 700, opacity: 0.84 }}>{p.label}</div>
              <QingHuanPhone themeId={galleryTheme} initialScreen={p.id} compact externalThemeCycle={cycleTheme} />
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

