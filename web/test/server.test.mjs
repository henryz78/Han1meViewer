// 本地服务的登录与数据存取：node --test web/test/server.test.mjs
import { test, after } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const root = fs.mkdtempSync(path.join(os.tmpdir(), 'hv-')), dist = path.join(root, 'public');
fs.mkdirSync(dist); fs.writeFileSync(path.join(dist, 'index.html'), 'APP');
const running = new Set();
after(() => { for (const p of running) p.kill(); fs.rmSync(root, { recursive: true, force: true }); });

async function start(vars) {
  const p = spawn(process.execPath, [new URL('../server/server.mjs', import.meta.url).pathname], { env: { PATH: process.env.PATH, DIST: dist, PORT: '0', ...vars }, stdio: ['ignore', 'pipe', 'inherit'] });
  running.add(p);
  const url = /http:\/\/\S+/.exec(String((await once(p.stdout, 'data'))[0]))[0].replace('0.0.0.0', '127.0.0.1');
  return { url, stop: async () => { running.delete(p); p.kill(); await once(p, 'exit'); } };
}
const login = (s, form, headers = {}) => fetch(s.url + 'login', { method: 'POST', body: new URLSearchParams(form), redirect: 'manual', headers });
const cookieOf = r => r.headers.get('set-cookie').split(';')[0];
const rev = c => c.repeat(32);

test('监听外网又没有密码和数据目录时拒绝启动', async () => {
  const p = spawn(process.execPath, [new URL('../server/server.mjs', import.meta.url).pathname], { env: { PATH: process.env.PATH, DIST: dist, PORT: '0', HOST: '0.0.0.0' }, stdio: 'ignore' });
  assert.equal((await once(p, 'exit'))[0], 1);
});

test('只在本机用时不需要登录，数据留在浏览器', async () => {
  const s = await start({});
  assert.equal(await (await fetch(s.url)).text(), 'APP');
  assert.equal((await fetch(s.url + 'store/history.db')).status, 404);
  await s.stop();
});

test('文件换了内容就要重新下载，哪怕大小和时间都没变', async () => {
  const file = path.join(dist, 'app.js'), write = text => { fs.writeFileSync(file, text); fs.utimesSync(file, 1, 1); };
  write('old'); let s = await start({});
  const headers = { 'if-none-match': (await fetch(s.url + 'app.js')).headers.get('etag') };
  assert.equal((await fetch(s.url + 'app.js', { headers })).status, 304);
  await s.stop(); write('new'); s = await start({});
  assert.equal(await (await fetch(s.url + 'app.js', { headers })).text(), 'new');
  await s.stop();
});

test('首次设置密码、登录、存取数据', async () => {
  const data = path.join(root, 'data'), vars = { HOST: '0.0.0.0', DATA_DIR: data };
  let s = await start(vars);

  assert.equal((await fetch(s.url + 'health')).status, 200);
  assert.match(await (await fetch(s.url)).text(), /设置密码/);
  for (const p of ['store/', 'proxy?u=http://example.com/', 'info', 'bridge.js']) assert.equal((await fetch(s.url + p)).status, 401, p);

  assert.equal((await login(s, { password: 'short', confirm: 'short' })).status, 400);
  assert.equal((await login(s, { password: 'long-enough', confirm: 'different!' })).status, 400);
  assert.equal((await login(s, { password: 'long-enough', confirm: 'long-enough' }, { 'sec-fetch-site': 'cross-site' })).status, 403);
  const first = await login(s, { password: 'long-enough', confirm: 'long-enough' }, { origin: 'https://x.test' });
  assert.equal(first.status, 303);
  assert.match(first.headers.get('set-cookie'), /HttpOnly; SameSite=Lax; Secure/);
  assert.ok(!fs.readFileSync(path.join(data, 'auth.json'), 'utf8').includes('long-enough'));

  // 设过之后不能再被别人重设
  assert.match(await (await fetch(s.url)).text(), /<h1>登录/);
  assert.equal((await login(s, { password: 'attacker-1', confirm: 'attacker-1' })).status, 401);
  const headers = { cookie: cookieOf(await login(s, { password: 'long-enough' })) };
  assert.equal(await (await fetch(s.url, { headers })).text(), 'APP');
  assert.equal((await fetch(s.url, { headers: { cookie: headers.cookie.slice(0, -1) + (headers.cookie.endsWith('0') ? '1' : '0') } })).status, 401);

  const put = (base, r, body, name = 'history.db') => fetch(s.url + 'store/' + name, { method: 'PUT', headers: { ...headers, 'x-base': base, 'x-rev': r }, body });
  const get = known => fetch(s.url + 'store/history.db', { headers: { ...headers, 'x-rev': known } });
  assert.equal((await get('')).headers.get('x-rev'), '');
  assert.equal((await put('', rev('a'), 'one')).status, 200);
  assert.equal((await put('', rev('a'), 'one')).status, 200, '重发同一版本');
  assert.equal((await put('', rev('b'), 'stale')).status, 409);
  assert.equal((await put(rev('c') + ',' + rev('a'), rev('b'), 'two')).status, 200);
  assert.equal(await (await get(rev('a'))).text(), 'two');
  assert.equal(await (await get(rev('b'))).text(), '', '已有的版本不再传');
  assert.equal((await put('', rev('a'), 'x', '..%2Fauth.json')).status, 400);
  assert.equal((await put('', 'zz', 'x')).status, 400);

  // 重启后数据与登录都还在；PASSWORD 会改掉密码并让旧登录失效
  await s.stop(); s = await start(vars);
  assert.deepEqual(await (await fetch(s.url + 'store/', { headers })).json(), { 'history.db': rev('b') });
  await s.stop(); s = await start({ ...vars, PASSWORD: 'replacement' });
  assert.equal((await fetch(s.url + 'store/', { headers })).status, 401);
  await s.stop(); s = await start(vars);
  assert.equal((await login(s, { password: 'replacement' })).status, 303);

  for (let i = 0; i < 10; i++) assert.equal((await login(s, { password: 'wrong' + i })).status, 401);
  assert.equal((await login(s, { password: 'replacement' })).status, 429);
  await s.stop();
});
