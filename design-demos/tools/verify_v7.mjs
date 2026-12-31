// Offline Playwright Edge regression for redesign-v7.html
import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';
import { fileURLToPath, pathToFileURL } from 'node:url';
import assert from 'node:assert/strict';

const require = createRequire(import.meta.url);
// Prefer a local Playwright. Windows developer machines may use the shared CLI.
const pw = require(require.resolve('playwright-core', {
  paths: [fileURLToPath(new URL('../', import.meta.url)),
    ...(process.env.APPDATA ? [path.join(process.env.APPDATA, 'npm/node_modules/@playwright/cli')] : [])],
}));
const dir = fileURLToPath(new URL('../', import.meta.url));
const target = pathToFileURL(path.join(dir, 'redesign-v7.html')).href;
const out = path.join(dir, 'screenshots/v7');

// Check the compiled file and the values inherited by each rendered screen against the Android contract.
const standard = fs.readFileSync(path.join(dir, '../docs/design-system-v7.md'), 'utf8');
const palette = new Map();
for (const line of standard.split(/\r?\n/)) {
  const row = /^\| `([A-Z]+)_[A-Z]+` /.exec(line);
  if (!row) continue;
  const [, , , primary, semantic] = line.split('|');
  const accent = primary.match(/#[A-F0-9]{6}/)?.[0];
  const expense = semantic.match(/(?:支 |朱砂 )`(#[A-F0-9]{6})/)?.[1];
  const income = semantic.match(/收 `(#[A-F0-9]{6})/)?.[1];
  assert.ok(accent && expense && income, 'missing theme roles: ' + row[1]);
  palette.set(row[1].toLowerCase(), [accent, expense, income]);
}
assert.equal(palette.size, 4, 'expected one Android token row per theme');
assert.doesNotMatch(fs.readFileSync(path.join(dir, 'redesign-v7.html'), 'utf8'),
  /#(?:0d8596|1b82c4|e47c70|9e2431|9e2b22|a82e26|b53e32|a63329|08635a|255a4c|0f664e|bb4229)/i,
  'obsolete semantic color in compiled prototype');

const browser = await pw.chromium.launch({ channel: 'msedge', headless: true });
try {
  const context = await browser.newContext({ offline: true, viewport: { width: 1440, height: 920 } });
  const p = await context.newPage();
  const errors = [];
  const remote = [];
  p.on('pageerror', (e) => errors.push(`pageerror: ${e.message}`));
  p.on('request', (r) => {
    if (/^https?:/.test(r.url())) remote.push(r.url());
  });
  p.on('console', (m) => {
    if (m.type() === 'error') errors.push(`console.error: ${m.text()}`);
  });
  p.setDefaultTimeout(6000);
  await p.goto(target);

  const aside = p.locator('aside');
  const personal = p.locator('[data-mode="personal"]');
  const pub = p.locator('[data-mode="public"]');
  const nav = (label) => aside.getByRole('button', { name: label, exact: true }).click();
  const snap = async (name) => {
    if (process.argv.includes('--screenshots')) {
      fs.mkdirSync(out, { recursive: true });
      await p.waitForTimeout(200);
      await p.screenshot({ path: path.join(out, name + '.png'), animations: 'disabled' });
    }
  };

  // 1. Verify all 24 sidebar pages render cleanly with 0 horizontal overflow
  const pages = [
    ['新手引导', 'onboarding'],
    ['智记', 'ai'],
    ['记一笔', 'editor'],
    ['账单', 'bills'],
    ['统计', 'stats'],
    ['资产', 'assets'],
    ['我的', 'mine'],
    ['AI 服务商', 'providers'],
    ['服务商编辑', 'providerEdit'],
    ['隐私与安全', 'privacy'],
    ['自动记账', 'automation'],
    ['离线语音', 'voice'],
    ['会话管理', 'sessions'],
    ['外观主题', 'themes'],
    ['账本管理', 'ledgers'],
    ['分类与目录', 'directory'],
    ['图标库', 'library'],
    ['记账习惯', 'habits'],
    ['数据管理', 'data'],
    ['待核对', 'review'],
    ['周期账单', 'recurring'],
    ['AA 活动', 'events'],
    ['常用模板', 'templates'],
    ['指南与关于', 'guide'],
  ];

  const themes = { 玄天星象: 'xuantian', 素笺道卷: 'sujian', 青碧琉璃: 'qingbi', 云岫玉露: 'yunxiu' };
  let checked = 0;
  for (const [theme, id] of Object.entries(themes)) {
    await nav(theme);
    for (const [label, routeId] of pages) {
      await nav(label);
      for (const mode of ['public', 'personal']) {
        const screen = p.locator(`[data-mode="${mode}"][data-theme="${id}"] .screen[data-route="${routeId}"]`);
        await screen.waitFor({ state: 'visible' });
        const roles = await screen.evaluate(n => ['--accent', '--expense', '--income'].map(
          role => getComputedStyle(n).getPropertyValue(role).trim().toUpperCase()));
        assert.deepEqual(roles, palette.get(id), `${theme}/${label}/${mode}: Android semantic colors`);
        const overflow = await screen.evaluate(n => n.scrollWidth - n.clientWidth);
        assert.ok(overflow <= 2, `${theme}/${label}/${mode}: overflow ${overflow}px`);
        const issues = await screen.evaluate(root => {
          const visible = selector => [...root.querySelectorAll(selector)].filter(el => el.offsetWidth && el.offsetHeight);
          const small = visible('button, [role="tab"], a').filter(el => el.offsetWidth < 48 || el.offsetHeight < 48);
          const clipped = visible('.line small, .v7-provider-row small, .seg button, .bubble')
            .filter(el => el.scrollWidth > el.clientWidth + 2 || el.scrollHeight > el.clientHeight + 2);
          return [...small, ...clipped].map(el => [
            el.ariaLabel || el.textContent.slice(0, 25), el.offsetWidth, el.offsetHeight
          ]);
        });
        assert.deepEqual(issues, [], `${theme}/${label}/${mode}: touch targets or clipped labels`);
        if (routeId === 'bills') {
          const positions = await screen.locator('header > button').evaluateAll(nodes =>
            nodes.map(el => el.getBoundingClientRect().top));
          assert.ok(positions.length >= 3 && Math.max(...positions) - Math.min(...positions) < 2,
            `${theme}/${mode}: bill actions wrapped separately`);
        }
        if (routeId === 'ai') {
          const draft = screen.getByPlaceholder('记账或查账');
          const original = await draft.inputValue();
          const sample = '午餐28 咖啡19.5 打车32.5 奶茶一共26 晚饭实付48。'.repeat(10);
          await draft.fill(sample);
          const geometry = await draft.evaluate(field => {
            const bar = field.parentElement;
            const text = field.getBoundingClientRect();
            const keys = [...bar.querySelectorAll('button')].map(key => key.getBoundingClientRect());
            return {
              wide: text.width > bar.clientWidth * .85,
              below: keys.length === 4 && keys.every(key => key.top >= text.bottom && key.width >= 48 && key.height >= 48),
              scrollable: field.scrollHeight > field.clientHeight
            };
          });
          assert.deepEqual(geometry, {wide:true, below:true, scrollable:true}, `${theme}/${mode} long composer`);
          await draft.fill('午饭28');
          assert.ok(await draft.evaluate(field => field.getBoundingClientRect().bottom >
            field.parentElement.querySelector('button').getBoundingClientRect().top));
          await draft.fill(original);
        }
        if (routeId === 'editor') {
          const columns = await screen.locator('.catScroll .grid6').evaluate(grid => {
            const initial = grid.style.cssText;
            grid.style.cssText = 'width: 288px; font-size: 24px';
            const count = getComputedStyle(grid).gridTemplateColumns.split(' ').length;
            grid.style.cssText = initial;
            return count;
          });
          assert.equal(columns, 2, `${theme}/${mode}: narrow category layout`);
        }
        checked++;
      }
    }
  }

  await nav('智记');
  await pub.getByRole('button', { name: '试试「午餐28 咖啡19」' }).click();
  assert.ok((await pub.innerText()).includes('已入账'));
  await personal.getByRole('button', { name: /809 tok/ }).first().click();
  await personal.getByRole('dialog', { name: '本次与会话 Token 用量' }).waitFor();
  await personal.getByRole('button', { name: '知道了' }).click();
  const input = personal.getByPlaceholder('记账或查账');
  await personal.getByRole('button', {name:'选择账单文件'}).click();
  await personal.getByRole('button', {name:'填入示例文字'}).click();
  assert.match(await input.inputValue(), /午餐28 咖啡19.5/);
  await input.fill('以后咖啡都记奶茶咖啡');
  await input.press('Enter');
  await personal.getByRole('button', { name: '撤销习惯变更' }).click();
  assert.ok((await personal.innerText()).includes('已撤销本次习惯变更'));
  assert.ok(!(await personal.innerText()).includes('外发内容确认'));

  // Start in the app and exercise nested navigation without sidebar shortcuts.
  const goBack = () => personal.getByRole('button', { name: '返回', exact: true }).click();
  await personal.locator('header .v7-badge').click();
  await personal.getByText('隐私与安全 ›').click();
  await goBack();
  await goBack();
  await personal.locator('[data-route="ai"]').waitFor();
  await personal.locator('.v7-ai-actions .edit-btn').first().click();
  await personal.getByText(/^第2笔 · 霸王茶姬/).click();
  assert.match(await personal.innerText(), /34.00/);
  await nav('资产');
  await personal.getByText('订阅', { exact: true }).click();
  await personal.getByText('云端空间', { exact: true }).click();
  await personal.getByText('编辑订阅', { exact: true }).click();
  await personal.getByText('已暂停', { exact: true }).click();
  await personal.getByText('保存订阅', { exact: true }).click();
  await personal.getByText('订阅详情', { exact: true }).waitFor();
  assert.ok((await personal.innerText()).includes('已暂停'));
  assert.ok(!(await personal.innerText()).includes('添加到周期账单'));
  await nav('账单');
  await pub.getByText('常用模板', { exact: true }).click();
  await pub.getByText('新增模板', { exact: true }).click();
  await pub.locator('.keys').getByText('8', { exact: true }).click();
  await pub.getByText('保存模板', { exact: true }).click();
  await pub.getByRole('button', { name: /^删除模板 / }).click();
  await pub.getByText('取消', { exact: true }).click();
  assert.equal(await pub.locator('.v7-template').count(), 1);
  await pub.getByRole('button', { name: /^删除模板 / }).click();
  await pub.getByText('确认删除', { exact: true }).click();
  assert.equal(await pub.locator('.v7-template').count(), 0);

  // 2. Three direct groups with 15 entries (including top-level Recycle Bin)
  await nav('我的');
  const mineText = await personal.innerText();
  assert.ok(!mineText.includes('今日已记录'), 'Mine must not contain 今日已记录');
  assert.ok(!mineText.includes('今天还没有记录'), 'Mine must not contain 今天还没有记录');
  for (const kw of ['自动记账', 'AI 服务商', '会话管理', '离线语音', '账本管理', '外观主题', '收支分类', '支付账户', '关联人', '消费平台', '记账习惯', '数据管理', '回收站', '隐私与安全', '使用指南与关于']) {
    assert.ok(mineText.includes(kw), `Mine missing direct item: ${kw}`);
  }
  await snap('v7-mine');

  // 3. Verify AI Providers (Finalized: Tap-row switch + Right Edit button)
  await nav('AI 服务商');
  const provText = await personal.innerText();
  assert.ok(provText.includes('编辑') && provText.includes('使用中'), 'Providers must use tap-row switch + right edit');
  await snap('v7-providers');
  await personal.getByRole('button', { name: '编辑', exact: true }).first().click();
  await personal.locator('[data-route="providerEdit"]').waitFor({ state: 'visible' });
  await personal.getByRole('button', { name: '拉取模型' }).click();
  await personal.getByRole('button', { name: '测试连通' }).click();
  assert.ok((await personal.innerText()).includes('连接正常'), 'Provider connectivity test failed');
  await snap('v7-provider-edit');

  // 3b. Verify Bills 4-tool bar (Finalized)
  await nav('账单');
  const billsText = await personal.innerText();
  for (const kw of ['待核对', '周期账单', 'AA 活动', '常用模板']) {
    assert.ok(billsText.includes(kw), `Bills missing tool pill: ${kw}`);
  }
  await snap('v7-bills');

  // 3c. Verify Stats Large Centered Chart + Top5 Progress Bars & Xuantian Star Mandala (No Yin-Yang, high-contrast core)
  await nav('玄天星象');
  await nav('统计');
  await personal.locator('[data-route="stats"]').waitFor({ state: 'visible' });
  assert.ok((await personal.locator('.v7-prog-row').count()) >= 1, 'Stats must render Top5 progress rows');
  const xuantianCoreText = await personal.locator('.composition .core').innerText();
  assert.ok(xuantianCoreText.includes('%'), 'Xuantian Star Mandala must render high-contrast core metric');
  const yinyangPaths = await personal.locator('.composition svg path[d*="a20 20 0 0 0 0 40"]').count();
  assert.equal(yinyangPaths, 0, 'Xuantian Star Mandala must NOT contain dark-on-dark Yin-Yang path');
  await snap('v7-stats-xuantian');
  await nav('云岫玉露');
  await snap('v7-stats-yunxiu');

  // 4. Verify Privacy has all 3 groups (访问保护 / AI 外发授权 / 本地安全)
  await nav('隐私与安全');
  const privText = await personal.innerText();
  for (const kw of ['访问保护', 'AI 外发授权', '小票图片', '分类名录', '对话上下文', '月度汇总', '本地安全', '本地全库加密']) {
    assert.ok(privText.includes(kw), `Privacy missing ${kw}`);
  }

  // 5. Verify Onboarding Phase 0 (Theme Picker) -> Phase 1 (Live Spotlight Callout)
  await nav('新手引导');
  await personal.getByRole('button', { name: '选好了，开始上手引导' }).click();
  await personal.locator('.v7-spotlight-layer').waitFor({ state: 'visible' });
  await snap('v7-onboarding-spotlight');
  await personal.getByRole('button', { name: '下一步' }).click();
  await personal.getByRole('button', { name: '下一步' }).click();
  await personal.getByRole('button', { name: '开始记账' }).click();
  await personal.locator('[data-route="ai"]').waitFor({ state: 'visible' });

  // 6. Verify Editor default mood = 平静
  await nav('记一笔');
  assert.ok((await personal.innerText()).includes('平静'), 'Editor default mood must be 平静');

  // 7. Verify Voice 4-state overlay (horizontal 取消 button! debug switcher moved to sidebar)
  await nav('离线语音');
  await aside.getByRole('button', { name: '下载', exact: true }).click();
  const cancelHeight = await personal.getByRole('button', { name: '取消', exact: true }).boundingBox();
  assert.ok(cancelHeight && cancelHeight.height <= 56 && cancelHeight.width >= 60, 'Voice cancel button must stay horizontal');
  await aside.getByRole('button', { name: '就绪', exact: true }).click();

  await nav('账单');
  const center = personal.getByRole('button', { name: '智记', exact: true });
  await center.hover();
  await p.mouse.down();
  await personal.getByText(/松开停止/).waitFor();
  await p.mouse.up();
  const draft = personal.getByPlaceholder('记账或查账');
  await personal.getByRole('button', {name:'发送',exact:true}).waitFor();
  assert.match(await draft.inputValue(), /午餐/);
  await draft.fill('原文');
  await center.hover();
  await p.mouse.down();
  await personal.getByText(/松开停止/).waitFor();
  const box = await center.boundingBox();
  await p.mouse.move(box.x + box.width/2, box.y - 85);
  await p.mouse.up();
  assert.equal(await draft.inputValue(), '原文');
  await draft.fill('');
  await personal.getByRole('button', {name:'离线语音',exact:true}).click();
  await personal.getByRole('button', {name:'停止语音输入'}).click();
  await personal.getByRole('button', {name:'发送',exact:true}).waitFor();
  assert.match(await draft.inputValue(), /午餐/);

  // 8. Verify 134 icons in library
  await nav('图标库');
  assert.equal(await personal.locator('[data-glyph] svg').count(), 134, 'Icon library must render 134 SVG motifs');

  // 9. Landscape NavigationRail mode
  await nav('统计');
  await nav('横屏双栏');
  await p.locator('[data-mode="landscape"]').waitFor({ state: 'visible' });
  await snap('v7-landscape');

  assert.deepEqual(remote, [], `Unexpected external requests: ${remote.join(', ')}`);
  assert.deepEqual(errors, [], `Browser errors: ${errors.join('; ')}`);
  console.log(`verify_v7 PASS: ${pages.length} pages, ${Object.keys(themes).length} themes, ${checked} layout checks, 134 icons, landscape rail, 0 errors, 0 remote requests.`);
} finally {
  await browser.close();
}
