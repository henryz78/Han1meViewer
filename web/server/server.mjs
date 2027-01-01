#!/usr/bin/env node
// Han1meViewer 网页版的本地服务：发布静态文件 + 代发网络请求（浏览器受 CORS / 禁用请求头限制，不能直连目标站）。
// 零依赖，Node >= 20。环境变量：
//   PORT=8787  HOST=127.0.0.1  DIST=<静态目录>
//   DATA_DIR=<目录>   把历史、设置、登录状态等存在服务器上；首次打开网页时设置密码
//   PASSWORD=…        直接指定密码（覆盖网页上设的）。监听非本机地址时，它与 DATA_DIR 至少要有一个
//   ALLOW_PRIVATE=1   允许代理访问内网地址（默认拒绝）
//   HTTPS_PROXY / HTTP_PROXY / ALL_PROXY / NO_PROXY   应用内「系统代理」所指的线路，支持 http:// 与 socks5://
import http from 'node:http';
import https from 'node:https';
import http2 from 'node:http2';
import net from 'node:net';
import tls from 'node:tls';
import dns from 'node:dns';
import zlib from 'node:zlib';
import crypto from 'node:crypto';
import path from 'node:path';
import fs from 'node:fs';
import { pipeline } from 'node:stream';
import { fileURLToPath } from 'node:url';

const env = process.env;
const PORT = +(env.PORT || 8787), HOST = env.HOST || '127.0.0.1', PASSWORD = env.PASSWORD || '', DATA = env.DATA_DIR ? path.resolve(env.DATA_DIR) : '';
const here = path.dirname(fileURLToPath(import.meta.url));
const DIST = path.resolve(env.DIST || [path.join(here, 'public'), path.join(here, '../build/dist/wasmJs/productionExecutable')].find(d => fs.existsSync(d)) || path.join(here, 'public'));
const LOOPBACK = HOST === 'localhost' || HOST === '::1' || HOST.startsWith('127.');
if (!LOOPBACK && !PASSWORD && !DATA) { console.error('监听非本机地址时必须设置 PASSWORD 或 DATA_DIR，否则会成为公开代理。'); process.exit(1); }

const fail = (kind, message) => Object.assign(new Error(message), { kind });
const describe = e => {
  if (e.kind) return `${e.kind}: ${e.message}`;
  const c = e.code || '';
  if (/^(ENOTFOUND|EAI_|ENODATA|ESERVFAIL)/.test(c)) return 'dns: ' + e.message;
  if (/TIMEDOUT/.test(c)) return 'timeout: ' + e.message;
  if (/^(ECONNREFUSED|EHOSTUNREACH|ENETUNREACH|EADDRNOTAVAIL)/.test(c)) return 'connect: ' + e.message;
  if (/^(ERR_TLS|ERR_SSL|CERT_|UNABLE_|DEPTH_ZERO|SELF_SIGNED|EPROTO)/.test(c)) return 'ssl: ' + e.message;
  return 'reset: ' + (e.message || c);
};

// ------------------------------------------------------------------ 地址
const priv = new net.BlockList(), fake = new net.BlockList();
for (const [a, n] of [['0.0.0.0', 8], ['10.0.0.0', 8], ['100.64.0.0', 10], ['127.0.0.0', 8], ['169.254.0.0', 16], ['172.16.0.0', 12], ['192.168.0.0', 16], ['224.0.0.0', 3]]) priv.addSubnet(a, n, 'ipv4');
for (const [a, n] of [['::', 127], ['fc00::', 7], ['fe80::', 10], ['ff00::', 8]]) priv.addSubnet(a, n, 'ipv6');
// Clash / sing-box 的 fake-ip 段，必须放行
fake.addSubnet('fc00::', 18, 'ipv6'); fake.addSubnet('fdfe:dcba:9876::', 48, 'ipv6');
const fam = ip => 'ipv' + net.isIP(ip);
const isPrivate = ip => {
  const m = /^::ffff:(\d+\.\d+\.\d+\.\d+)$/i.exec(ip);
  if (m) ip = m[1];
  return priv.check(ip, fam(ip)) && !fake.check(ip, fam(ip));
};
const guard = ip => { if (!env.ALLOW_PRIVATE && isPrivate(ip)) throw fail('connect', '拒绝访问内网地址 ' + ip); return ip; };
const lookup = host => net.isIP(host) ? Promise.resolve([host])
  : dns.promises.lookup(host, { all: true, verbatim: true }).then(l => l.map(a => a.address));

/** 竞速连接：每 300ms 追加一个地址，先连上的胜出（等价于 OkHttp 的 fast fallback）。 */
const race = (ips, port, ms) => new Promise((ok, no) => {
  const socks = new Set(); let i = 0, last, done = false, step;
  const end = (f, v) => { if (done) return; done = true; clearTimeout(step); clearTimeout(all); for (const s of socks) if (s !== v) s.destroy(); f(v); };
  const all = setTimeout(() => end(no, fail('timeout', 'connect timed out')), ms || 30000);
  const next = () => {
    clearTimeout(step);
    if (done || i >= ips.length) { if (!done && !socks.size) end(no, last); return; }
    const s = net.connect({ host: ips[i++], port }); socks.add(s);
    s.once('connect', () => end(ok, s));
    s.on('error', e => { last = e; if (socks.delete(s)) next(); });
    if (i < ips.length) step = setTimeout(next, 300);
  };
  next();
});

// ------------------------------------------------------------------ 上游代理
const parseProxy = s => { const u = new URL(/:\/\//.test(s) ? s : 'http://' + s); const socks = u.protocol.startsWith('socks');
  return { type: socks ? 'SOCKS' : 'HTTP', host: u.hostname.replace(/^\[|\]$/g, ''), port: +u.port || (socks ? 1080 : 80), auth: u.username ? [decodeURIComponent(u.username), decodeURIComponent(u.password)] : null }; };
const ev = n => env[n] || env[n.toLowerCase()] || '';
const systemProxy = (host, secure) => {
  const p = (secure ? ev('HTTPS_PROXY') : ev('HTTP_PROXY')) || ev('ALL_PROXY');
  if (!p) return null;
  for (const n of ev('NO_PROXY').split(',').map(x => x.trim().replace(/^\*?\./, '')).filter(Boolean)) if (n === '*' || host === n || host.endsWith('.' + n)) return null;
  return parseProxy(p);
};
const reader = s => { // 从套接字精确读取 n 字节 / 到分隔符
  let buf = Buffer.alloc(0), want = null;
  const onData = d => { buf = Buffer.concat([buf, d]); want && want(); };
  const wait = test => new Promise((ok, no) => {
    const err = e => no(e || fail('reset', '代理断开了连接'));
    s.once('error', err); s.once('close', err);
    want = () => { const n = test(buf); if (n < 0) return; want = null; s.off('error', err); s.off('close', err); const r = buf.subarray(0, n); buf = buf.subarray(n); ok(r); };
    want();
  });
  s.on('data', onData);
  return { bytes: n => wait(b => b.length >= n ? n : -1), until: t => wait(b => { const i = b.indexOf(t); return i < 0 ? -1 : i + t.length; }), stop() { s.off('data', onData); s.pause(); if (buf.length) s.unshift(buf); } };
};
async function tunnel(p, host, port, ms) {
  const s = await race(await lookup(p.host), p.port, ms);
  const t = setTimeout(() => s.destroy(fail('timeout', '代理握手超时')), ms || 30000);
  const r = reader(s);
  try {
    if (p.type === 'HTTP') {
      const h = net.isIPv6(host) ? `[${host}]` : host;
      s.write(`CONNECT ${h}:${port} HTTP/1.1\r\nHost: ${h}:${port}\r\n${p.auth ? 'Proxy-Authorization: Basic ' + Buffer.from(p.auth.join(':')).toString('base64') + '\r\n' : ''}\r\n`);
      const line = (await r.until('\r\n\r\n')).toString('latin1').split('\r\n')[0];
      if (!/^HTTP\/1\.\d 2\d\d/.test(line)) throw fail('connect', 'Unexpected response code for CONNECT: ' + line);
    } else {
      s.write(p.auth ? Buffer.from([5, 2, 0, 2]) : Buffer.from([5, 1, 0]));
      const m = (await r.bytes(2))[1];
      if (m === 2 && p.auth) {
        const [u, w] = p.auth.map(x => Buffer.from(x));
        s.write(Buffer.concat([Buffer.from([1, u.length]), u, Buffer.from([w.length]), w]));
        if ((await r.bytes(2))[1] !== 0) throw fail('connect', 'SOCKS 认证失败');
      } else if (m !== 0) throw fail('connect', 'SOCKS 认证方式不支持');
      const h = Buffer.from(host);
      const addr = net.isIPv4(host) ? Buffer.from([1, ...host.split('.').map(Number)]) : Buffer.concat([Buffer.from([3, h.length]), h]);
      s.write(Buffer.concat([Buffer.from([5, 1, 0]), addr, Buffer.from([port >> 8, port & 255])]));
      const [, code, , kind] = await r.bytes(4);
      if (code) throw fail('connect', 'SOCKS 连接失败，代码 ' + code);
      await r.bytes((kind === 1 ? 4 : kind === 4 ? 16 : (await r.bytes(1))[0]) + 2);
    }
    r.stop();
    return s;
  } catch (e) { s.destroy(); throw e; } finally { clearTimeout(t); }
}

// ------------------------------------------------------------------ 连接池
// 与 OkHttp 一样在 TLS 握手时协商 h2 / http1.1：h2 的源站每条线路共用一个会话，其余走 keep-alive 连接池。
// 只声明 http/1.1 的握手会被部分站点的 Cloudflare 直接 403。
async function open(secure, host, port, route) {
  const p = route.proxy;
  if (p && net.isIP(host)) guard(host);
  if (p && /(^|\.)localhost$/i.test(host)) guard('127.0.0.1');
  const s = p ? await tunnel(p, host, port, route.ms) : await race((route.ips || await lookup(host)).map(guard), port, route.ms);
  s.setNoDelay(true);
  if (!secure) return s;
  return await new Promise((ok, no) => {
    const t = tls.connect({ socket: s, servername: net.isIP(host) ? undefined : host, ALPNProtocols: ['h2', 'http/1.1'] });
    const timer = setTimeout(() => t.destroy(fail('timeout', 'TLS 握手超时')), route.ms || 30000);
    t.once('error', e => { clearTimeout(timer); no(e); });
    t.once('secureConnect', () => { clearTimeout(timer); ok(t); });
  });
}
const agents = new Map();
function agentFor(secure, route) {
  const key = JSON.stringify([secure, route]);
  let a = agents.get(key);
  if (a) return a;
  a = new (secure ? https : http).Agent({ keepAlive: true, maxFreeSockets: 8, timeout: 60000 });
  // 协商时已经连好的套接字先拿来用
  a.createConnection = (o, cb) => {
    const spare = o.spare && o.spare.splice(0)[0];
    (spare ? Promise.resolve(spare) : open(secure, o.host, +o.port || (secure ? 443 : 80), route)).then(s => {
      if (s.alpnProtocol === 'h2') { s.destroy(); throw fail('reset', '服务器切换了协议'); }
      cb(null, s);
    }).catch(cb);
  };
  agents.set(key, a);
  if (agents.size > 64) { const k = agents.keys().next().value; agents.get(k).destroy(); agents.delete(k); }
  return a;
}

/** 源站 + 线路 → 连接中的 Promise / h2 会话 / 'h1' */
const origins = new Map();
const drop = (key, v) => { if (origins.get(key) === v) origins.delete(key); };
/** 返回可用的 h2 会话；源站不支持时返回 null，spare 里可能带一个刚连好的套接字。 */
async function h2For(host, port, route, spare) {
  const key = JSON.stringify([host, port, route]);
  const known = origins.get(key);
  if (known === 'h1') return null;
  if (known) { const s = await known; return s === 'h1' ? null : s; }
  const p = open(true, host, port, route).then(sock => {
    if (sock.alpnProtocol !== 'h2') {
      spare.push(sock); origins.set(key, 'h1');
      if (origins.size > 512) origins.delete(origins.keys().next().value);
      return 'h1';
    }
    // 单流 8 MiB（默认 64 KiB 会限制影片速度）；连接窗口取上限，否则一路暂停读取的影片会占满它，卡死同源的其他请求
    const s = http2.connect('https://' + (net.isIPv6(host) ? `[${host}]` : host) + ':' + port, { createConnection: () => sock, settings: { enablePush: false, initialWindowSize: 8 << 20 } });
    s.once('connect', () => s.setLocalWindowSize(0x7fffffff));
    s.on('error', () => {});
    s.setTimeout(60000, () => s.close());
    for (const e of ['close', 'goaway', 'error']) s.once(e, () => drop(key, p));
    s.forget = () => { drop(key, p); s.close(); };
    return s;
  });
  origins.set(key, p);
  p.catch(() => drop(key, p));
  const s = await p;
  return s === 'h1' ? null : s;
}
const HOP = /^(host|connection|keep-alive|proxy-connection|transfer-encoding|upgrade|http2-settings|te)$/i;
const h2Request = (s, u, { method, headers, body, readMs }, signal) => new Promise((ok, no) => {
  const h = { ':method': method, ':scheme': 'https', ':authority': String(headers.Host || headers.host || u.host), ':path': u.pathname + u.search };
  for (const [k, v] of Object.entries(headers)) if (!HOP.test(k)) h[k.toLowerCase()] = Array.isArray(v) && /^(user-agent|referer|content-type|content-length|authorization|range|if-range)$/i.test(k) ? v[v.length - 1] : v;
  const st = s.request(h, { endStream: !(body && body.length), signal });
  let got = false;
  // 读超时多半是连接已经失效（休眠、切网），后面的请求换新连接
  if (readMs) st.setTimeout(readMs, () => { s.forget(); st.destroy(fail('timeout', 'timeout')); });
  st.on('error', e => { if (!got) no(e); });
  st.on('close', () => { if (!got) no(Object.assign(new Error('stream closed'), { code: 'ECONNRESET' })); });
  st.on('response', (hs, _, raw) => {
    got = true;
    const rawHeaders = [];
    for (let i = 0; i < raw.length; i += 2) if (raw[i][0] !== ':') rawHeaders.push(raw[i], raw[i + 1]);
    ok(Object.assign(st, { statusCode: hs[':status'], statusMessage: '', headers: hs, rawHeaders }));
  });
  if (body && body.length) st.end(body);
});

/** 发一次请求，返回上游响应（不跟随重定向）。 */
async function send(url, { method = 'GET', headers, body, ips, proxy, connectMs, readMs }, signal) {
  const u = new URL(url), secure = u.protocol === 'https:';
  if (!/^https?:$/.test(u.protocol)) throw fail('connect', '不支持的协议 ' + u.protocol);
  const host = u.hostname.replace(/^\[|\]$/g, '');
  const p = !proxy ? null : proxy.type === 'SYSTEM' ? systemProxy(host, secure) : proxy.type === 'DIRECT' ? null : proxy;
  const route = { proxy: p, ips: p ? null : ips && ips.length ? ips : null, ms: connectMs }, spare = [];
  if (secure) for (let retry = false; ; retry = true) {
    const s = await h2For(host, +u.port || 443, route, spare);
    if (!s) break;
    const reused = s.used; s.used = true;
    try { return await h2Request(s, u, { method, headers, body, readMs }, signal); } catch (e) {
      // 复用的会话可能刚被对端关掉：没发出去的都能重试，其余只重试幂等请求
      const unsent = /INVALID_SESSION|GOAWAY/.test(e.code || '') || /REFUSED_STREAM/.test(e.message);
      if (retry || !reused || e.kind || (signal && signal.aborted) || !(unsent || /^(GET|HEAD)$/.test(method))) throw e;
      s.forget();
    }
  }
  const attempt = retry => new Promise((ok, no) => {
    const req = (secure ? https : http).request({ host, port: u.port, path: u.pathname + u.search, method, headers, signal, setHost: false, spare, agent: agentFor(secure, route) });
    if (readMs) req.setTimeout(readMs, () => { const e = fail('timeout', 'timeout'); req.destroy(e); req.res && req.res.destroy(e); });
    req.on('error', e => (e.code === 'ECONNRESET' && req.reusedSocket && !retry ? attempt(true).then(ok, no) : no(e)));
    req.on('response', ok);
    req.end(body);
  });
  return attempt(false);
}

const pairs = raw => { const o = []; for (let i = 0; i < raw.length; i += 2) o.push([raw[i], raw[i + 1]]); return o; };
const flat = list => { const o = {}; for (const [k, v] of list) { const n = Object.keys(o).find(x => x.toLowerCase() === k.toLowerCase()); n ? o[n] = [].concat(o[n], v) : o[k] = v; } return o; };
const decoder = enc => ({ gzip: () => zlib.createGunzip(), 'x-gzip': () => zlib.createGunzip(), deflate: () => zlib.createInflate(), br: () => zlib.createBrotliDecompress() })[enc];
const readBody = (req, max = 64 << 20) => new Promise((ok, no) => { const c = []; let n = 0; req.on('data', d => { c.push(d); if ((n += d.length) > max) { no(fail('reset', '请求体过大')); req.destroy(); } }); req.on('end', () => ok(Buffer.concat(c))); req.on('error', no); });

/** 应用的 OkHttp 请求。 */
async function appRequest(req, res, url, signal) {
  const meta = JSON.parse(decodeURIComponent(req.headers['x-proxy']));
  const list = meta.headers || [];
  const has = n => list.some(([k]) => k.toLowerCase() === n);
  const headers = flat(list);
  const target = new URL(url);
  if (!has('host')) headers.Host = target.host;
  const auto = !has('accept-encoding') && !has('range');
  if (auto) headers['Accept-Encoding'] = 'gzip, br';
  if (!has('user-agent')) headers['User-Agent'] = req.headers['user-agent'] || 'okhttp';
  const body = req.method === 'POST' ? await readBody(req) : null;
  if (body && body.length) headers['Content-Length'] = body.length;
  else if (!/^(GET|HEAD)$/.test(meta.method)) headers['Content-Length'] = 0;
  const up = await send(url, { ...meta, headers, body }, signal);
  let hs = pairs(up.rawHeaders), dec = auto && decoder(String(up.headers['content-encoding'] || '').toLowerCase());
  const empty = meta.method === 'HEAD' || up.statusCode === 204 || up.statusCode === 304;
  if (dec && !empty) hs = hs.filter(([k]) => !/^content-(encoding|length)$/i.test(k)); else dec = null;
  const out = { 'x-proxy': encodeURIComponent(JSON.stringify({ status: up.statusCode, message: up.statusMessage, headers: hs })), 'content-type': 'application/octet-stream',
    'cache-control': req.method === 'GET' && up.statusCode >= 200 && up.statusCode < 300 ? 'public, max-age=2592000, immutable' : 'no-store' };
  if (!dec && up.headers['content-length'] && !empty) out['content-length'] = up.headers['content-length'];
  res.writeHead(200, out);
  if (empty) { up.resume(); return res.end(); }
  pipeline(...(dec ? [up, dec(), res] : [up, res]), () => {});
}

/** <video> / <img> / hls.js 的直接 GET：跟随重定向、透传 Range。 */
async function mediaRequest(req, res, url, q, signal) {
  const p = q.get('p'), i = p ? p.split(':') : null;
  const proxy = i ? { type: i[0], host: i.slice(1, -1).join(':'), port: +i[i.length - 1] } : { type: 'SYSTEM' };
  let up, cur = url;
  for (let hop = 0; ; hop++) {
    const headers = { Host: new URL(cur).host, 'User-Agent': req.headers['user-agent'] || '', Accept: req.headers.accept || '*/*', 'Accept-Encoding': 'identity' };
    if (req.headers['accept-language']) headers['Accept-Language'] = req.headers['accept-language'];
    if (q.get('r')) headers.Referer = q.get('r');
    if (req.headers.range) headers.Range = req.headers.range;
    if (req.headers['if-range']) headers['If-Range'] = req.headers['if-range'];
    up = await send(cur, { method: req.method, headers, proxy, connectMs: 15000, readMs: 60000 }, signal);
    if (![301, 302, 303, 307, 308].includes(up.statusCode) || !up.headers.location) break;
    if (hop >= 20) throw fail('reset', '重定向次数过多');
    up.resume();
    cur = new URL(up.headers.location, cur).href;
  }
  const out = { 'x-final-url': encodeURIComponent(cur), 'x-content-type-options': 'nosniff' };
  // 站外网页不能以本站身份运行；纯媒体要放行，否则单独打开时放不出来
  if (!/^(video|audio)\//i.test(up.headers['content-type'] || '')) out['content-security-policy'] = 'sandbox';
  for (const k of ['content-type', 'content-length', 'content-range', 'accept-ranges', 'last-modified', 'etag', 'cache-control', 'content-encoding']) if (up.headers[k]) out[k] = up.headers[k];
  res.writeHead(up.statusCode, out);
  pipeline(up, res, () => {});
}

// ------------------------------------------------------------------ DNS over HTTPS（RFC 8484）
const query = (host, type) => {
  const labels = host.split('.').flatMap(l => { const b = Buffer.from(l); return [Buffer.from([b.length]), b]; });
  return Buffer.concat([Buffer.from([0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0]), ...labels, Buffer.from([0, 0, type, 0, 1])]);
};
const answers = b => {
  if (b.length < 12) throw fail('dns', 'DoH 响应无效');
  const rcode = b[3] & 15; if (rcode === 3) throw fail('dns', 'NXDOMAIN'); if (rcode) throw fail('dns', 'DoH rcode ' + rcode);
  const name = i => { while (b[i]) { if (b[i] >= 192) return i + 2; i += b[i] + 1; } return i + 1; };
  let i = 12; const out = [];
  for (let n = b.readUInt16BE(4); n--;) i = name(i) + 4;
  for (let n = b.readUInt16BE(6); n--;) {
    i = name(i); const t = b.readUInt16BE(i), len = b.readUInt16BE(i + 8); i += 10;
    if (t === 1 && len === 4) out.push([...b.subarray(i, i + 4)].join('.'));
    if (t === 28 && len === 16) out.push(new URL('http://[' + b.subarray(i, i + 16).toString('hex').match(/.{4}/g).join(':') + ']').hostname.slice(1, -1));
    i += len;
  }
  return out;
};
async function doh(host, url, boot, ms, signal) {
  const ask = async type => {
    const u = new URL(url); u.searchParams.set('dns', query(host, type).toString('base64url'));
    // 有系统代理时 DoH 也走系统代理，与 OkHttp 一致
    const r = await send(u.href, { headers: { Host: u.host, Accept: 'application/dns-message' }, ips: boot, proxy: { type: 'SYSTEM' }, connectMs: ms, readMs: ms }, signal);
    const c = []; for await (const d of r) c.push(d);
    if (r.statusCode !== 200) throw fail('dns', 'DoH HTTP ' + r.statusCode);
    return answers(Buffer.concat(c));
  };
  const got = await Promise.allSettled([ask(1), ask(28)]);
  const ips = got.flatMap(x => x.value || []);
  if (!ips.length) throw fail('dns', (got.find(x => x.reason)?.reason.message) || host + ': 无解析结果');
  return ips;
}

// ------------------------------------------------------------------ 静态文件
const MIME = { html: 'text/html; charset=utf-8', js: 'text/javascript', mjs: 'text/javascript', wasm: 'application/wasm', json: 'application/json', webmanifest: 'application/manifest+json', css: 'text/css', png: 'image/png', webp: 'image/webp', svg: 'image/svg+xml', ico: 'image/x-icon', ttf: 'font/ttf', txt: 'text/plain; charset=utf-8', map: 'application/json', xml: 'text/xml' };
const packed = new Map(), tags = new Map();
/** 按内容算：打包出来的文件时间是固定的，只看大小和时间会把新版本当成没变过，浏览器就一直用旧文件。 */
function tagOf(file, st) {
  const key = [file, st.size, st.mtimeMs].join();
  if (!tags.has(key)) tags.set(key, fs.promises.readFile(file).then(b => `"${crypto.createHash('sha256').update(b).digest('base64url').slice(0, 22)}"`, e => { tags.delete(key); throw e; }));
  return tags.get(key);
}
function serve(req, res, name) {
  const file = path.join(DIST, path.normalize('/' + name));
  fs.stat(file, async (e, st) => {
    const etag = !e && st.isFile() && await tagOf(file, st).catch(() => null);
    if (!etag) { res.writeHead(404, { 'content-type': 'text/plain; charset=utf-8' }); return res.end('404'); }
    const ext = path.extname(file).slice(1);
    const h = { 'content-type': MIME[ext] || 'application/octet-stream', etag, 'cache-control': 'no-cache', 'x-content-type-options': 'nosniff', 'cross-origin-resource-policy': 'same-origin' };
    if (ext === 'html') h['x-frame-options'] = 'DENY';
    if (req.headers['if-none-match'] === etag) { res.writeHead(304, h); return res.end(); }
    // 本机访问不压缩；远程访问压缩一次后留在内存
    const local = /^(::ffff:)?127\.|^::1$/.test(req.socket.remoteAddress);
    if (local || !/^(html|js|mjs|wasm|json|txt|xml|ttf|css)$/.test(ext) || !/\bgzip\b/.test(req.headers['accept-encoding'] || '')) {
      h['content-length'] = st.size; res.writeHead(200, h);
      return req.method === 'HEAD' ? res.end() : pipeline(fs.createReadStream(file), res, () => {});
    }
    let z = packed.get(file + etag);
    if (!z) packed.set(file + etag, z = fs.promises.readFile(file).then(b => new Promise((ok, no) => zlib.gzip(b, (x, r) => x ? no(x) : ok(r)))));
    z.then(b => { res.writeHead(200, { ...h, 'content-encoding': 'gzip', 'content-length': b.length, vary: 'accept-encoding' }); res.end(req.method === 'HEAD' ? undefined : b); }, () => res.destroy());
  });
}

// ------------------------------------------------------------------ 数据文件
// 网页把数据库快照与设置整份存在这里。文件 = 32 位版本号 + 正文（gzip，服务器不解读）；
// 写入时要报出自己基于哪个版本，对不上说明别的设备改过，返回 409，不会互相覆盖。
const writeAtomic = (file, data) => { fs.writeFileSync(file + '.tmp', data, { mode: 0o600, flush: true }); fs.renameSync(file + '.tmp', file); };
const STORE = DATA && path.join(DATA, 'store'), STORE_NAME = /^[a-z_]+(\.(db|json))?$/, revs = new Map();
if (STORE) {
  fs.mkdirSync(STORE, { recursive: true });
  for (const n of fs.readdirSync(STORE)) if (STORE_NAME.test(n)) revs.set(n, fs.readFileSync(path.join(STORE, n)).subarray(0, 32).toString('latin1'));
}
async function store(req, res, name, json) {
  if (!STORE) return json({ error: 'off' }, 404);
  if (!name) return json(Object.fromEntries(revs));
  if (!STORE_NAME.test(name)) return json({ error: 'bad name' }, 400);
  const file = path.join(STORE, name);
  if (req.method === 'GET') {
    // 对方已有的版本不再传正文
    const rev = revs.get(name) || '', known = (req.headers['x-rev'] || '').split(',').includes(rev);
    const body = rev && !known ? fs.readFileSync(file).subarray(32) : Buffer.alloc(0);
    res.writeHead(200, { 'x-rev': rev, 'content-type': 'application/octet-stream', 'content-length': body.length, 'cache-control': 'no-store' });
    return res.end(body);
  }
  const rev = req.headers['x-rev'] || '', base = (req.headers['x-base'] || '').split(',');
  if (req.method !== 'PUT' || !/^[0-9a-f]{32}$/.test(rev)) return json({ error: 'bad request' }, 400);
  const body = await readBody(req), now = revs.get(name) || '';
  if (now === rev) return json({});   // 上次其实写成功了，只是回应丢了
  if (!base.includes(now)) return json({ error: 'conflict' }, 409);
  writeAtomic(file, Buffer.concat([Buffer.from(rev, 'latin1'), body]));
  revs.set(name, rev);
  json({});
}

// ------------------------------------------------------------------ 密码与登录
const AUTH = !!(PASSWORD || DATA), AUTH_FILE = DATA && path.join(DATA, 'auth.json'), SESSION_S = 180 * 86400;
const same = (a, b) => crypto.timingSafeEqual(crypto.createHash('sha256').update(a).digest(), crypto.createHash('sha256').update(b).digest());
const hashOf = (password, salt) => crypto.scryptSync(password, salt, 32).toString('hex');
/** { salt, hash }；没设过密码时为 null。 */
let cred = AUTH_FILE && fs.existsSync(AUTH_FILE) ? JSON.parse(fs.readFileSync(AUTH_FILE, 'utf8')) : null;
const matches = password => same(hashOf(password, cred.salt), cred.hash);
function setPassword(password) {
  // 没有数据目录时盐固定，重启后登录仍有效
  const salt = DATA ? crypto.randomBytes(16).toString('hex') : 'han1meviewer', next = { salt, hash: hashOf(password, salt) };
  if (AUTH_FILE) writeAtomic(AUTH_FILE, JSON.stringify(next));
  cred = next;
}
if (PASSWORD && !(cred && matches(PASSWORD))) setPassword(PASSWORD);
// 登录凭据 = 到期时间 + 用密码哈希签的名：不用存会话，换密码后旧的全部失效
const sign = exp => crypto.createHmac('sha256', cred.hash).update(String(exp)).digest('hex');
const signedIn = req => {
  const m = /(?:^|;\s*)hv=(\d{1,12})\.([0-9a-f]{64})(?:;|$)/.exec(req.headers.cookie || '');
  return !!(cred && m && +m[1] > Date.now() / 1000 && same(m[2], sign(m[1])));
};
function loginPage(res, status = 401, error = '') {
  const setup = !cred, field = (id, label, auto) => `<label for="${id}">${label}</label><input id="${id}" name="${id}" type="password" autocomplete="${auto}" required${setup ? ' minlength="8"' : ''}>`;
  res.writeHead(status, { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store', 'x-frame-options': 'DENY', 'content-security-policy': "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'" });
  res.end(`<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Han1meViewer</title>
<style>:root{color-scheme:light dark}body{margin:0;min-height:100vh;display:grid;place-items:center;font:16px/1.6 system-ui,sans-serif}form{width:min(320px,86vw)}h1{font-size:22px}label{display:block;margin-top:14px}input,button{box-sizing:border-box;width:100%;padding:10px 12px;font:inherit;border:1px solid #8888;border-radius:10px}button{margin-top:20px;border:0;background:#b3261e;color:#fff;cursor:pointer}[role=alert]{color:#d9453b}</style>
<form method="post" action="login"><h1>${setup ? '设置密码' : '登录'}</h1>${setup ? '<p>第一次使用，请设置访问密码（至少 8 位）。</p>' : ''}${error ? `<p role="alert">${error}</p>` : ''}
${setup ? field('password', '密码', 'new-password') + field('confirm', '再输一次', 'new-password') : field('password', '密码', 'current-password')}<button>${setup ? '保存并进入' : '登录'}</button></form></html>`);
}
// shortcut: 不分访客统一限次，被人恶意尝试时本人也要等一分钟（已登录的不受影响）；介意时改成按 IP 计
let fails = 0, failedAt = 0;
async function login(req, res) {
  const form = new URLSearchParams((await readBody(req, 4096)).toString()), password = form.get('password') || '';
  if (Date.now() - failedAt > 60000) fails = 0;
  if (fails >= 10) return loginPage(res, 429, '尝试次数过多，请一分钟后再试');
  if (!cred) {
    if ([...password].length < 8) return loginPage(res, 400, '密码至少 8 位');
    if (password !== form.get('confirm')) return loginPage(res, 400, '两次输入的密码不一样');
    setPassword(password);
  } else if (!matches(password)) { fails++; failedAt = Date.now(); return loginPage(res, 401, '密码不对'); }
  const exp = Math.floor(Date.now() / 1000) + SESSION_S, secure = /^https:/.test(req.headers.origin || '') ? '; Secure' : '';
  res.writeHead(303, { location: './', 'cache-control': 'no-store', 'set-cookie': `hv=${exp}.${sign(exp)}; Path=/; Max-Age=${SESSION_S}; HttpOnly; SameSite=Lax${secure}` });
  res.end();
}

// ------------------------------------------------------------------ 入口
const plain = (res, status, text) => { res.writeHead(status, { 'content-type': 'text/plain; charset=utf-8', 'cache-control': 'no-store' }); res.end(text); };
const server = http.createServer(async (req, res) => {
  // 防 DNS 重绑定：只监听本机时 Host 必须是本机
  if (LOOPBACK && !/^(localhost|127\.\d+\.\d+\.\d+|\[::1\])(:\d+)?$/i.test(req.headers.host || '')) return plain(res, 403, '禁止访问');
  const u = new URL(req.url, 'http://x'), name = u.pathname.slice(1), q = u.searchParams;
  // 接口只给本页面用，别的网站不能借道
  const foreign = !['same-origin', 'none', undefined].includes(req.headers['sec-fetch-site']);
  if (name === 'health') return plain(res, 200, 'ok');
  if (AUTH && name === 'login' && req.method === 'POST') return foreign ? plain(res, 403, '禁止访问') : login(req, res).catch(e => { console.error('login', e); res.headersSent ? res.destroy() : plain(res, 500, '保存失败'); });
  if (AUTH && !signedIn(req)) return ['', 'index.html', 'login'].includes(name) ? loginPage(res) : plain(res, 401, '需要登录');
  if (name === 'login') { res.writeHead(303, { location: './' }); return res.end(); }
  const json = (o, s = 200) => { if (!res.headersSent) res.writeHead(s, { 'content-type': 'application/json', 'cache-control': 'no-store' }); res.end(JSON.stringify(o)); };
  if (!['proxy', 'dns', 'ping', 'info'].includes(name) && !name.startsWith('store/')) {
    if (!/^(GET|HEAD)$/.test(req.method)) { res.writeHead(405); return res.end(); }
    let f; try { f = decodeURIComponent(name); } catch { f = '\0'; }
    return f.includes('\0') ? (res.writeHead(400), res.end()) : serve(req, res, f || 'index.html');
  }
  if (foreign) return plain(res, 403, '禁止访问');
  const ctl = new AbortController();
  res.on('close', () => ctl.abort());
  try {
    if (name.startsWith('store/')) return await store(req, res, name.slice(6), json);
    if (name === 'info') return json({ systemProxy: !!(ev('HTTPS_PROXY') || ev('ALL_PROXY')) });
    if (name === 'dns') {
      const host = q.get('host') || '';
      return json({ ips: q.get('doh') ? await doh(host, q.get('doh'), (q.get('boot') || '').split(',').filter(Boolean), +q.get('timeout') || 5000, ctl.signal) : await lookup(host) });
    }
    if (name === 'ping') {
      const ip = q.get('ip') || '';
      if (!net.isIP(ip)) return json({ ok: false });
      guard(ip);
      return json({ ok: await race([ip], 443, +q.get('timeout') || 2000).then(s => (s.destroy(), true), e => e.code === 'ECONNREFUSED') });
    }
    const url = q.get('u') || '';
    if (req.headers['x-proxy']) await appRequest(req, res, url, ctl.signal);
    else if (/^(GET|HEAD)$/.test(req.method)) await mediaRequest(req, res, url, q, ctl.signal);
    else json({ error: 'bad request' }, 400);
  } catch (e) {
    if (ctl.signal.aborted || res.headersSent) return res.destroy();
    const m = describe(e);
    if (name.startsWith('store/')) { console.error('store', e); return json({ error: m }, 500); }
    if (name !== 'proxy') return json({ error: m });
    if (req.headers['x-proxy']) { res.writeHead(200, { 'x-proxy': encodeURIComponent(JSON.stringify({ error: m })), 'cache-control': 'no-store' }); return res.end(); }
    res.writeHead(502, { 'x-proxy-error': encodeURIComponent(m), 'cache-control': 'no-store' }); res.end();
  }
});
server.requestTimeout = 0;
server.on('error', e => { console.error(e.code === 'EADDRINUSE' ? `端口 ${PORT} 已被占用，可用 PORT=… 换一个。` : e); process.exit(1); });
server.listen(PORT, HOST, () => {
  if (!fs.existsSync(path.join(DIST, 'index.html'))) console.warn(`找不到 ${DIST}/index.html，请先构建网页（见 web/README.md）。`);
  console.log(`Han1meViewer 网页版：http://${LOOPBACK ? 'localhost' : HOST}:${server.address().port}/`);
});
for (const s of ['SIGINT', 'SIGTERM']) process.on(s, () => process.exit(0));
process.on('uncaughtException', e => console.error('uncaught', e));
