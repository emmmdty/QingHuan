// Build standalone offline v7 interactive prototype (Zero external requests, CSP-locked).
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';

const dir = fileURLToPath(new URL('../', import.meta.url));
const read = (file) => fs.readFileSync(path.join(dir, file), 'utf8').replaceAll('\r\n', '\n');
const runtimeFiles = {
  'react.production.min.js': 'react/umd/react.production.min.js',
  'react-dom.production.min.js': 'react-dom/umd/react-dom.production.min.js',
  'React-LICENSE.txt': 'react/LICENSE',
  'babel.min.js': '@babel/standalone/babel.min.js',
};
const runtimePath = file => path.join(dir, 'node_modules', runtimeFiles[file]);

const checked = (file, sha) => {
  const data = fs.readFileSync(runtimePath(file));
  assert.equal(crypto.createHash('sha256').update(data).digest('hex').toUpperCase(), sha, file);
  return data.toString('utf8');
};
const react = checked(
  'react.production.min.js',
  'D949F1C3687AEDADCEDAC85261865F29B17CD273997E7F6B2BFC53B2F9D4C4DD',
);
const dom = checked(
  'react-dom.production.min.js',
  '35F4F974F4B2BCD44DA73963347F8952E341F83909E4498227D4E26B98F66F0D',
);
const license = checked(
  'React-LICENSE.txt',
  '52412D7BC7CE4157EA628BBAACB8829E0A9CB3C58F57F99176126BC8CF2BFC85',
);
checked('babel.min.js', '2623A9E22809915CE789B4461154E277DDCE520D5A4320C14D44332A5D0DCEA0');
const babel = createRequire(import.meta.url)(runtimePath('babel.min.js'));

const kotlin = '../app/src/main/java/com/tuanji/bookkeeping/';
const seed = read(kotlin + 'data/local/SeedData.kt');
const icons = read(kotlin + 'ui/theme/CartoonIcons.kt');
const pairs = (txt, re) => [...txt.matchAll(re)].map((m) => ({ name: m[1], iconKey: m[2] }));
const catalog = Object.fromEntries(
  [...icons.matchAll(/CartoonIconDef\("(\w+)", [^,]+, "([^"]+)"/g)].map((m) => [m[1], m[2]]),
);
catalog.pending_help = '待分类';

const builtin = {};
for (const [name, cls] of Object.entries({
  ledgers: 'Ledger',
  accounts: 'PaymentAccount',
  platforms: 'Platform',
})) {
  builtin[name] = pairs(seed, new RegExp(cls + 'Entity\\(name = "([^"]+)",[^\\n]*?iconKey = "(\\w+)"', 'g'));
}
const accountInfo = [
  ...seed.matchAll(
    /PaymentAccountEntity\(name = "([^"]+)", groupType = AccountGroupType\.(\w+), institution = "([^"]*)"/g,
  ),
];
for (const r of builtin.accounts) {
  const m = accountInfo.find((x) => x[1] === r.name);
  assert.ok(m, r.name);
  r.groupType = m[2];
  r.institution = m[3];
  r.isLiability = r.groupType === 'CREDIT';
}
builtin.people = [];
for (const [, name, iconKey, children] of seed.matchAll(/group\("([^"]+)", "(\w+)", .*?listOf\((.*?)\)\)/g)) {
  const id = builtin.people.length + 1;
  builtin.people.push({ name, iconKey });
  for (const m of pairs(children, /"([^"]+)" to "(person_\w+)"/g))
    builtin.people.push({ ...m, parentId: id });
}
assert.equal(builtin.people.length, 9);
builtin.categories = [];
let rootType, parentId;
for (const line of seed.split('\n')) {
  const group = line.match(/RootType\.(EXPENSE|INCOME|EXCLUDED), "([^"]+)", "(\w+)"/);
  const sub = line.match(/Triple\("([^"]+)", "(\w+)"/);
  if (group) {
    rootType = group[1];
    parentId = builtin.categories.length + 1;
    builtin.categories.push({ id: parentId, name: group[2], iconKey: group[3], rootType });
  }
  if (sub) {
    builtin.categories.push({
      id: builtin.categories.length + 1,
      name: sub[1],
      iconKey: sub[2],
      parentId,
      rootType,
    });
  }
}
for (const list of Object.values(builtin))
  for (const row of list) assert.ok(catalog[row.iconKey], row.iconKey);
assert.equal(builtin.ledgers.length, 5);
assert.ok(builtin.categories.length >= 70);

const source =
  read('v7/v7-base-runtime.jsx') +
  '\nconst CATALOG=' +
  JSON.stringify(catalog) +
  ';\nconst SEEDS=' +
  JSON.stringify(builtin) +
  ';\n' +
  read('v7/ReviewV7.jsx');

const compiled = babel.transform(source, {
  presets: ['react'],
  comments: false,
  compact: true,
  sourceType: 'script',
}).code;

const inline = (s) => '<script>' + s.replace(/<\/script/gi, '<\\/script') + '</script>';
const base64 = file => fs.readFileSync(path.join(dir, file), 'base64');
const assets = [
  `window.__QH_MASCOT__ = "data:image/png;base64,${base64('../app/src/main/res/drawable-nodpi/qinghuan_mascot.png')}";`,
  `window.__QH_JADE_SEAL__ = "data:image/webp;base64,${base64('v7/jade-seal.webp')}";`,
  `window.__AI_LOGOS__ = ${read('v7/provider-logos.json').trim()};`,
].join('\n') + '\n';
const page =
  '<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">' +
  "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; connect-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'\">" +
  '<title>清欢账本 · v7 定稿交互原型（Compose 1:1 映射）</title>' +
  '<style>' +
  read('v7/v7-base.css') +
  '\n' +
  read('v7/review-v7.css') +
  '</style></head><body><div id="root"></div>' +
  inline('/*\n' + license + '\n*/\n' + react + '\n' + dom) +
  inline(assets) +
  inline(compiled) +
  '</body></html>\n';

const outPath = path.join(dir, 'redesign-v7.html');
const normalizedPage = page.replaceAll('\r\n', '\n');
const existingPage = fs.existsSync(outPath) ? fs.readFileSync(outPath, 'utf8') : null;
if (existingPage === null || existingPage.replaceAll('\r\n', '\n') !== normalizedPage) {
  fs.writeFileSync(outPath, normalizedPage, 'utf8');
}
console.log(
  'v7 built:',
  normalizedPage.length,
  'chars,',
  Object.keys(catalog).length,
  'icon keys,',
  Object.entries(builtin).map(([k, v]) => `${k}:${v.length}`).join(', '),
);
