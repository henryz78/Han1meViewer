// 在真实浏览器里走一遍：首次设密码 → 数据传到服务器 → 第二台设备登录后读到 → 改动后第一台收到提示。
// 用法：node e2e.mjs <网址>（全新的服务，需要 puppeteer-core 与 Chrome）
import puppeteer from 'puppeteer-core';
import assert from 'node:assert/strict';

const url = process.argv[2], password = 'e2e-password';
const browser = await puppeteer.launch({ executablePath: process.env.CHROME_BIN || '/usr/bin/google-chrome', args: ['--no-sandbox', '--enable-unsafe-swiftshader'] });
const outside = new Set();
const store = page => page.evaluate(async () => (await fetch('store/', { cache: 'no-store' })).json());
const booted = page => page.waitForFunction(() => !document.getElementById('splash') || document.getElementById('splash').classList.contains('gone') || document.getElementById('notice'), { timeout: 90000 })
  .then(() => page.evaluate(() => document.getElementById('notice')?.innerText || '')).then(text => assert.equal(text, ''));
async function device(name, fields) {
  const page = await (await browser.createBrowserContext()).newPage();
  page.on('console', m => ['error', 'warn'].includes(m.type()) && console.log(`[${name}]`, m.text().slice(0, 300)));
  page.on('pageerror', e => console.log(`[${name}]`, String(e).slice(0, 300)));
  page.on('request', r => /^https?:/.test(r.url()) && new URL(r.url()).origin !== new URL(url).origin && outside.add(r.url()));
  await page.goto(url);
  for (const f of fields) await page.type('#' + f, password);
  await Promise.all([page.waitForNavigation(), page.click('button')]);
  await booted(page);
  return page;
}
const until = async (what, f) => { for (let i = 0; i < 60; i++) { const v = await f(); if (v) return v; await new Promise(ok => setTimeout(ok, 500)); } throw new Error('等不到：' + what); };
/** 等于应用保存了一次设置。 */
const edit = page => page.evaluate(() => hwebSync.changed('app_settings.json', new TextEncoder().encode('{}')));
/** 用应用的数据库 Worker 执行 SQL（应用启动时还不会打开历史库），返回最后一句的结果。 */
const sql = (page, file, ...statements) => page.evaluate(async (file, statements) => {
  const w = globalThis.e2eDb ||= new Worker('sqlite-worker.js', { type: 'module' });
  const call = data => new Promise((ok, no) => {
    const id = Math.random();
    w.addEventListener('message', function on({ data: m }) { if (m.id !== id) return; w.removeEventListener('message', on); m.error ? no(new Error(m.error)) : ok(m.data); });
    w.postMessage({ id, data });
  });
  const { databaseId } = await call({ cmd: 'open', fileName: file });
  let rows;
  for (const sql of statements) ({ rows } = await call({ cmd: 'step', statementId: (await call({ cmd: 'prepare', databaseId, sql })).statementId }));
  return rows;
}, file, statements);

try {
  const a = await device('A', ['password', 'confirm']);
  await sql(a, 'history.db', 'CREATE TABLE e2e(x)', "INSERT INTO e2e VALUES ('来自第一台')");
  await until('数据库上传', async () => (await store(a))['history.db']);
  await edit(a);
  const before = await until('设置上传', async () => (await store(a))['app_settings.json']);

  const b = await device('B', ['password']);
  assert.deepEqual(await sql(b, 'history.db', 'SELECT x FROM e2e'), [['来自第一台']]);
  await edit(b);
  await until('第二台的改动上传', async () => (await store(b))['app_settings.json'] !== before);

  await a.bringToFront();
  await a.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));
  await a.waitForFunction(() => document.getElementById('notice')?.innerText.includes('数据已在别的设备上更新'), { timeout: 15000 });
  await Promise.all([a.waitForNavigation(), a.click('#notice button')]);
  await booted(a);
  assert.deepEqual([...outside], [], '浏览器不应直连其他网站');
  console.log('浏览器检查通过');
} finally { await browser.close(); }
