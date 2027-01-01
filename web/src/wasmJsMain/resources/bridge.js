/*
 * 浏览器桥接层：Kotlin 侧通过 external object 调用（见 src/shim/kotlin/web/Bridge.kt）。
 * 只放「用 JS 写明显更直接」的东西：IndexedDB 文件存储、流式 fetch、文件选择 / 保存。
 */
(() => {
  const CHUNK = 1 << 20;
  const req = r => new Promise((ok, no) => { r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error); });
  const done = t => new Promise((ok, no) => { t.oncomplete = () => ok(); t.onerror = t.onabort = () => no(t.error); });

  // ---------------------------------------------------------------- 文件系统
  // meta: { id, path, dir, length, mtime, big, durable }；data: 小文件整块 [id] / 大文件分块 [id, n]
  let db;
  let queue = Promise.resolve();
  let lastError = null;
  const enqueue = f => (queue = queue.then(f).catch(e => { lastError = String(e && e.name || e); console.error('[vfs]', e); }));

  // 大文件写入：open 为尚未提交的合并缓冲，pending 为未落盘字节数。
  const open = new Map();
  let pending = 0;
  function commitWrite(id) {
    const w = open.get(id);
    if (!w) return;
    open.delete(id); clearTimeout(w.timer);
    const src = w.parts.length === 1 ? w.parts[0] : new Uint8Array(w.size);
    if (w.parts.length > 1) { let o = 0; for (const p of w.parts) { src.set(p, o); o += p.length; } }
    enqueue(async () => {
      try {
        const t = db.transaction(['meta', 'data'], 'readwrite'), data = t.objectStore('data'), metas = t.objectStore('meta');
        let off = 0;
        while (off < src.length) {
          const at = w.pos + off, n = Math.floor(at / CHUNK), inner = at % CHUNK, len = Math.min(CHUNK - inner, src.length - off);
          let block = src.subarray(off, off + len);
          const old = inner > 0 || len < CHUNK ? await req(data.get([id, n])) : null;
          if (old || inner > 0) {
            const oldBytes = new Uint8Array(old || 0);
            const merged = new Uint8Array(Math.max(oldBytes.length, inner + len));
            merged.set(oldBytes); merged.set(block, inner); block = merged;
          } else block = block.slice();
          data.put(block.buffer, [id, n]);
          off += len;
        }
        // durable：从 0 起连续落盘的长度，与数据同一事务提交
        const m = await req(metas.get(id));
        if (m) {
          if (w.pos === 0) m.durable = src.length; else if (w.pos <= m.durable) m.durable = Math.max(m.durable, w.pos + src.length);
          m.length = Math.max(m.length, w.pos + src.length);
          metas.put(m);
        }
        await done(t);
        if (m) w.cb(m.durable);
      } finally { pending -= src.length; }
    });
  }

  // 放到服务器上的设置与登录状态（见 sync.js）
  const SYNCED = /^\/data\/datastore\/(app_settings\.json|session\.json)$/;
  async function pullSettings() {
    for (const name of ['app_settings.json', 'session.json']) {
      const path = '/data/datastore/' + name, old = (await req(db.transaction('meta').objectStore('meta').getAll())).find(m => m.path === path);
      const local = old && await req(db.transaction('data').objectStore('data').get([old.id]));
      const dirty = await hwebSync.pull(name, async bytes => {
        if (name === 'app_settings.json') {
          // 下载目录是本机的文件夹，每台设备各用各的
          const all = JSON.parse(new TextDecoder().decode(bytes)), mine = local && local.byteLength ? JSON.parse(new TextDecoder().decode(local)).download : null;
          all.download = { ...all.download, usePrivateStorage: mine ? mine.usePrivateStorage : true, safTreeUri: mine ? mine.safTreeUri : null };
          bytes = new TextEncoder().encode(JSON.stringify(all));
        }
        const id = old ? old.id : hwebSync.newId(), t = db.transaction(['meta', 'data'], 'readwrite');
        t.objectStore('meta').put({ id, path, dir: false, length: bytes.length, mtime: Date.now(), big: false, durable: 0 });
        t.objectStore('data').put(bytes.slice().buffer, [id]);
        await done(t);
      });
      if (dirty && local) await hwebSync.changed(name, new Uint8Array(local));
    }
  }

  const fs = {
    async init() {
      const r = indexedDB.open('han1meviewer-fs', 1);
      r.onupgradeneeded = () => {
        r.result.createObjectStore('meta', { keyPath: 'id' });
        r.result.createObjectStore('data');
      };
      db = await req(r);
      await pullSettings();
      const t = db.transaction(['meta', 'data']);
      const metas = await req(t.objectStore('meta').getAll());
      const data = t.objectStore('data');
      const out = [];
      for (const m of metas) if (m.id !== '#saf') out.push({ ...m, bytes: m.big || m.dir ? null : new Int8Array((await req(data.get([m.id]))) || new ArrayBuffer(0)) });
      return out;
    },
    putMeta(id, path, dir, length, mtime, big, external) {
      commitWrite(id);
      enqueue(async () => {
        const t = db.transaction('meta', 'readwrite'), s = t.objectStore('meta');
        const old = await req(s.get(id));
        s.put({ id, path, dir, length, mtime, big, external, durable: old ? Math.min(old.durable, length) : 0 });
        await done(t);
      });
    },
    putSmall(id, path, bytes, mtime) {
      const buf = bytes.slice().buffer, synced = SYNCED.exec(path);
      enqueue(async () => {
        if (synced) await hwebSync.changed(synced[1], new Uint8Array(buf));
        const t = db.transaction(['meta', 'data'], 'readwrite');
        t.objectStore('meta').put({ id, path, dir: false, length: buf.byteLength, mtime, big: false, durable: 0 });
        t.objectStore('data').put(buf, [id]);
        await done(t);
      });
    },
    /** 任意偏移写入大文件。相邻写入先在内存里攒到 1MB（或 300ms）再合并提交，避免每 8KB 一个事务。 */
    writeAt(id, pos, bytes, onDurable) {
      const src = new Uint8Array(bytes.buffer, bytes.byteOffset, bytes.length).slice();
      const p = open.get(id);
      if (p && p.pos + p.size === pos) { p.parts.push(src); p.size += src.length; p.cb = onDurable; }
      else { if (p) commitWrite(id); open.set(id, { pos, size: src.length, parts: [src], cb: onDurable, timer: setTimeout(() => commitWrite(id), 300) }); }
      pending += src.length;
      if (open.get(id).size >= CHUNK) commitWrite(id);
    },
    /** 待落盘数据过多时返回 Promise（下载循环据此减速），否则 null。 */
    pressure() { return lastError || pending > 8 * CHUNK ? fs.flush() : null; },
    remove(id) {
      const w = open.get(id);
      if (w) { clearTimeout(w.timer); open.delete(id); pending -= w.size; }
      enqueue(async () => {
        const t = db.transaction(['meta', 'data'], 'readwrite');
        t.objectStore('meta').delete(id);
        t.objectStore('data').delete(IDBKeyRange.bound([id], [id, Infinity]));
        await done(t);
      });
    },
    /** 大文件 → Blob。逐块转 Blob 让浏览器把数据放到磁盘，避免整部影片进内存。 */
    async blob(id, length, mime) {
      commitWrite(id); await queue;
      const parts = [];
      for (let n = 0; n * CHUNK < length; n++) {
        const b = await req(db.transaction('data').objectStore('data').get([id, n]));
        const want = Math.min(CHUNK, length - n * CHUNK);
        parts.push(new Blob([b ? b.slice(0, want) : new ArrayBuffer(want)]));
      }
      return new Blob(parts, { type: mime });
    },
    /** 只丢弃正文（已搬到用户目录），保留元数据。 */
    dropData(id) {
      enqueue(async () => {
        const t = db.transaction('data', 'readwrite');
        t.objectStore('data').delete(IDBKeyRange.bound([id], [id, Infinity]));
        await done(t);
      });
    },
    async writeBig(id, blob, onProgress) {
      for (let n = 0; n * CHUNK < blob.size; n++) {
        const buf = await blob.slice(n * CHUNK, (n + 1) * CHUNK).arrayBuffer();
        const t = db.transaction('data', 'readwrite');
        t.objectStore('data').put(buf, [id, n]);
        await done(t);
        onProgress(Math.min((n + 1) * CHUNK, blob.size));
      }
      const t = db.transaction('meta', 'readwrite'), s = t.objectStore('meta'), m = await req(s.get(id));
      s.put({ ...m, length: blob.size, durable: blob.size, big: true });
      await done(t);
    },
    async flush() { for (const id of [...open.keys()]) commitWrite(id); await queue; const e = lastError; lastError = null; return e; },
    async estimate() { const e = navigator.storage && navigator.storage.estimate ? await navigator.storage.estimate() : {}; return (e.quota || 0) - (e.usage || 0); },
  };

  // Compose 在文本变短时会用旧的光标位置设置选区并抛异常（之后输入框就不再同步），这里收紧到合法范围
  const select = Selection.prototype.setBaseAndExtent, fit = (n, o) => Math.min(o, n.nodeType === 3 ? n.length : n.childNodes.length);
  Selection.prototype.setBaseAndExtent = function (a, ao, f, fo) { return select.call(this, a, fit(a, ao), f, fit(f, fo)); };

  // ---------------------------------------------------------------- 网络
  // 目标站点不发 CORS 头，且 Referer / Cookie / User-Agent 都是浏览器禁止脚本设置的头，全部改走同源代理。
  const PROXY = new URL('proxy', document.baseURI).href;
  const proxied = (url, referer) => /^https?:/.test(url) && !url.startsWith(location.origin)
    ? PROXY + '?u=' + encodeURIComponent(url) + (referer ? '&r=' + encodeURIComponent(referer) : '') : url;
  const net = {
    proxied,
    /** meta: JSON { method, headers, ips, proxy, connectMs, readMs }。返回 { status, message, headers:[k,v…], url, read(), cancel() } */
    async fetch(url, meta, body) {
      const ctl = new AbortController();
      let res;
      try {
        const get = JSON.parse(meta).cache;
        res = await fetch(PROXY + '?u=' + encodeURIComponent(url), {
          method: get ? 'GET' : 'POST', signal: ctl.signal, credentials: 'same-origin', cache: get ? 'default' : 'no-store',
          headers: { 'x-proxy': encodeURIComponent(meta) }, body: body || undefined,
        });
      } catch (e) {
        throw new Error('connect: 无法连接代理服务：' + (e && e.message || e));
      }
      const info = res.headers.get('x-proxy');
      if (!info) throw new Error('connect: 代理服务未就绪（HTTP ' + res.status + '）');
      const m = JSON.parse(decodeURIComponent(info));
      if (m.error) throw new Error(m.error);
      const reader = res.body ? res.body.getReader() : null;
      return {
        status: m.status, message: m.message || '', headers: m.headers.flat(),
        async read() {
          if (!reader) return null;
          let r;
          try { r = await reader.read(); } catch (e) { throw new Error(ctl.signal.aborted ? 'canceled: Canceled' : 'reset: ' + e.message); }
          return r.done ? null : new Int8Array(r.value.buffer, r.value.byteOffset, r.value.length);
        },
        cancel() { ctl.abort(); },
      };
    },
    /** 代理的辅助接口（dns / ping），返回 JSON 文本。 */
    async api(path) {
      try { return await (await fetch(new URL(path, document.baseURI), { cache: 'no-store' })).text(); }
      catch (e) { throw new Error('connect: 无法连接代理服务：' + (e && e.message || e)); }
    },
  };

  // ---------------------------------------------------------------- 文件选择 / 保存
  const files = {
    pick: (accept, dir) => new Promise(ok => {
      const i = document.createElement('input');
      i.type = 'file'; i.accept = accept; i.style.display = 'none';
      if (dir) i.webkitdirectory = true;
      i.onchange = () => { ok([...i.files]); i.remove(); };
      i.oncancel = () => { ok([]); i.remove(); };
      document.body.append(i); i.click();
    }),
    async bytes(f) { return new Int8Array(await f.arrayBuffer()); },
    save(blob, name) {
      const a = document.createElement('a');
      a.href = URL.createObjectURL(blob); a.download = name; a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 60000);
    },
    url: blob => URL.createObjectURL(blob),
    revoke: url => URL.revokeObjectURL(url),
    /** deflate-raw 流：push 压缩块 / null 结束；pull 返回 'more'（需要更多输入）/ 数据 / null（完） */
    inflater() {
      const ds = new DecompressionStream('deflate-raw'), w = ds.writable.getWriter(), r = ds.readable.getReader();
      let next = null, ended = false;
      return {
        push(b) { if (b) w.write(b.slice()).catch(() => {}); else { ended = true; w.close().catch(() => {}); } },
        async pull() {
          next = next || r.read();
          const got = await Promise.race([next, new Promise(ok => ended ? 0 : setTimeout(() => ok('more'), 0))]);
          if (got === 'more') return 'more';
          next = null;
          return got.done ? null : new Int8Array(got.value.buffer, got.value.byteOffset, got.value.length);
        },
      };
    },
    toBlob: (bytes, mime) => new Blob([bytes.slice().buffer], { type: mime }),
  };

  // ---------------------------------------------------------------- 用户选择的真实下载目录（File System Access API）
  // 句柄存在 meta 表的 '#saf' 记录里；浏览器重启后可能要重新授权，首次点击页面时自动补请求。
  let root = null;
  const split = p => p.split('/').filter(Boolean);
  async function dirOf(parts, create) { let d = root; for (const p of parts) d = await d.getDirectoryHandle(p, { create }); return d; }
  const granted = async h => (await h.queryPermission({ mode: 'readwrite' })) === 'granted';
  const saf = {
    supported: () => typeof showDirectoryPicker === 'function',
    async pick() {
      let h;
      try { h = await showDirectoryPicker({ id: 'han1meviewer', mode: 'readwrite', startIn: 'downloads' }); } catch (e) { return null; }
      root = h;
      const t = db.transaction('meta', 'readwrite');
      t.objectStore('meta').put({ id: '#saf', path: '#saf', handle: h }); await done(t);
      return h.name;
    },
    /** 恢复上次的目录：返回 { name, granted } 或 null。 */
    async restore() {
      const m = await req(db.transaction('meta').objectStore('meta').get('#saf'));
      if (!m) return null;
      root = m.handle;
      return { name: root.name, granted: await granted(root) };
    },
    async request() { return !!root && ((await granted(root)) || (await root.requestPermission({ mode: 'readwrite' })) === 'granted'); },
    async scan() {
      const out = [];
      const walk = async (d, prefix) => {
        for await (const [name, h] of d.entries()) {
          const path = prefix + '/' + name;
          if (h.kind === 'directory') { out.push({ path, dir: true, length: 0, mtime: 0 }); await walk(h, path); }
          else { const f = await h.getFile(); out.push({ path, dir: false, length: f.size, mtime: f.lastModified }); }
        }
      };
      await walk(root, '');
      return out;
    },
    mkdir(path) { enqueue(async () => { await dirOf(split(path), true); }); },
    async file(path) { const p = split(path), n = p.pop(); return (await (await dirOf(p, false)).getFileHandle(n)).getFile(); },
    write(path, blob) {
      return new Promise((ok, no) => enqueue(async () => {
        try {
          const p = split(path), n = p.pop(), w = await (await (await dirOf(p, true)).getFileHandle(n, { create: true })).createWritable();
          await w.write(blob); await w.close(); ok();
        } catch (e) { no(e); throw e; }
      }));
    },
    remove(path) { enqueue(async () => { const p = split(path), n = p.pop(); try { await (await dirOf(p, false)).removeEntry(n, { recursive: true }); } catch (e) { if (e.name !== 'NotFoundError') throw e; } }); },
  };

  // ---------------------------------------------------------------- 系统能力
  const root$ = document.documentElement;
  const meta$ = (n, v) => { let m = document.querySelector(`meta[name="${n}"]`); if (!m) { m = document.createElement('meta'); m.name = n; document.head.append(m); } m.content = v; };
  let wake = null, wakeWanted = false;
  const lockWake = async () => { if (wakeWanted && !wake && navigator.wakeLock && document.visibilityState === 'visible') try { wake = await navigator.wakeLock.request('screen'); wake.onrelease = () => { wake = null; }; } catch (e) {} };
  document.addEventListener('visibilitychange', lockWake);
  const notes = new Map();
  let clip = null;
  /** 等数据库 Worker 把快照写完（最多 5 秒，Worker 坏了也不能卡住刷新）。 */
  const flushDb = () => new Promise(ok => {
    if (!globalThis.hwebDb) return ok();
    const c = new MessageChannel();
    c.port1.onmessage = ok; setTimeout(ok, 5000);
    hwebDb.postMessage({ flush: c.port2 }, [c.port2]);
  });
  const ui = {
    openTab(url) { const w = window.open(url, '_blank', 'noopener'); return w; },
    /** 分享：优先系统分享面板；不支持时返回 false。 */
    async share(title, text, blob, name) {
      const d = {};
      if (title) d.title = title;
      if (text) d.text = text;
      if (blob) d.files = [new File([blob], name, { type: blob.type })];
      if (!navigator.share || (navigator.canShare && !navigator.canShare(d))) return false;
      try { await navigator.share(d); return true; } catch (e) { return e.name === 'AbortError'; }
    },
    copy(text) {
      clip = text;
      const legacy = () => {
        const t = document.createElement('textarea'); t.value = text; t.style.cssText = 'position:fixed;opacity:0';
        document.body.append(t); t.select(); try { document.execCommand('copy'); } catch (e) {} t.remove();
      };
      if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(text).catch(legacy); else legacy();
    },
    clipText: () => clip,
    /** 仅在已授权时读剪贴板，不主动弹权限框。 */
    async refreshClip() {
      try {
        const p = await navigator.permissions.query({ name: 'clipboard-read' });
        if (p.state === 'granted') clip = await navigator.clipboard.readText();
      } catch (e) {}
    },
    async askClip() { try { clip = await navigator.clipboard.readText(); } catch (e) {} },
    vibrate(ms) { if (navigator.vibrate && navigator.userActivation && navigator.userActivation.hasBeenActive) navigator.vibrate(ms); },
    wakeLock(on) { wakeWanted = on; if (on) lockWake(); else if (wake) { wake.release(); wake = null; } },
    enterFullscreen() { ui.full = true; if (!document.fullscreenElement && root$.requestFullscreen) root$.requestFullscreen({ navigationUI: 'hide' }).catch(() => {}); },
    exitFullscreen() { ui.full = false; if (document.fullscreenElement) document.exitFullscreen().catch(() => {}); },
    lockOrientation(o) { const s = screen.orientation; if (!s) return; if (!o) { try { s.unlock(); } catch (e) {} } else if (s.lock) s.lock(o).catch(() => {}); },
    background(css) { document.body.style.background = css; root$.style.background = css; meta$('theme-color', css); },
    brightness(v) {
      let d = document.getElementById('dim');
      if (!d) { d = document.createElement('div'); d.id = 'dim'; d.style.cssText = 'position:fixed;inset:0;background:#000;pointer-events:none;z-index:2147483647'; document.body.append(d); }
      d.style.opacity = String((1 - v) * 0.85); d.style.display = v >= 1 ? 'none' : '';
    },
    notifyState: () => typeof Notification === 'undefined' ? 'denied' : Notification.permission,
    async askNotify() { return typeof Notification !== 'undefined' && (await Notification.requestPermission()) === 'granted'; },
    notify(id, title, body, icon, ongoing, onClick) {
      if (ui.notifyState() !== 'granted') return;
      const old = notes.get(id), now = Date.now();
      if (ongoing && old && old.ongoing && now - old.at < 3000) return;
      try {
        const n = new Notification(title, { body, icon, tag: 'hv' + id, silent: ongoing });
        n.onclick = () => { window.focus(); n.close(); onClick(); };
        notes.set(id, { n, at: now, ongoing });
      } catch (e) { /* 移动端 Chrome 只允许 Service Worker 发通知 */ }
    },
    cancelNotify(id, onlyOngoing) { const o = notes.get(id); if (o && (!onlyOngoing || o.ongoing)) { o.n.close(); notes.delete(id); } },
    identity(title, icon) {
      document.title = title;
      let l = document.querySelector('link[rel~="icon"]');
      if (!l) { l = document.createElement('link'); l.rel = 'icon'; document.head.append(l); }
      l.href = icon;
    },
    /** 平台验证器（指纹 / 面容 / 设备密码）。首次使用会注册一个仅存在本机的凭据。 */
    lockSupported: () => isSecureContext && typeof PublicKeyCredential === 'function',
    async unlock(title, saved) {
      const rnd = n => crypto.getRandomValues(new Uint8Array(n));
      const b64 = b => btoa(String.fromCharCode(...new Uint8Array(b)));
      const from = s => Uint8Array.from(atob(s), c => c.charCodeAt(0));
      if (saved) {
        await navigator.credentials.get({ publicKey: { challenge: rnd(32), userVerification: 'required', allowCredentials: [{ type: 'public-key', id: from(saved), transports: ['internal'] }], timeout: 120000 } });
        return saved;
      }
      const c = await navigator.credentials.create({ publicKey: {
        challenge: rnd(32), rp: { name: title }, user: { id: rnd(16), name: 'local', displayName: 'local' },
        pubKeyCredParams: [{ type: 'public-key', alg: -7 }, { type: 'public-key', alg: -257 }],
        authenticatorSelection: { authenticatorAttachment: 'platform', userVerification: 'required' }, timeout: 120000 } });
      return b64(c.rawId);
    },
    /** 数据库快照是延迟写的，刷新前必须等 Worker 回执，否则刚导入的备份等改动会丢。 */
    reload() { Promise.all([fs.flush(), flushDb()]).then(() => { ui.leaving = true; location.reload(); }); },
    /** 历史守卫：始终在当前条目上方多压一条，浏览器返回键被消费后立即补回。 */
    guardBack(onBack) {
      // 用 Esc 或浏览器自带按钮退出全屏 = 按返回键退出（先收起全屏里打开的面板）
      document.addEventListener('fullscreenchange', async () => {
        if (document.fullscreenElement) return;
        for (let i = 0; i < 4 && ui.full && !document.fullscreenElement; i++) { onBack(); await new Promise(r => setTimeout(r, 80)); }
        ui.full = false;
      });
      history.pushState({ hv: 1 }, '');
      // Esc 等同返回键（与安卓模拟器一致），先于 Compose 处理
      addEventListener('keydown', e => {
        if (e.key !== 'Escape' || e.isComposing || document.fullscreenElement) return;
        e.preventDefault(); e.stopImmediatePropagation();
        if (!e.repeat) onBack();
      }, true);
      addEventListener('popstate', () => { if (ui.leaving) return; if (onBack()) history.pushState({ hv: 1 }, ''); });
    },
    leave() { ui.leaving = true; history.go(-1); setTimeout(() => { ui.leaving = false; history.pushState({ hv: 1 }, ''); }, 600); },
  };
  addEventListener('beforeunload', e => { if (pending > 0 && !ui.leaving) { e.preventDefault(); e.returnValue = ''; } });

  globalThis.hweb = { fs, net, files, saf, ui };
})();
