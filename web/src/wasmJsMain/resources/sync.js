// 把小文件（数据库快照、设置、登录状态）同步到服务器；页面与数据库 Worker 各加载一份，各管各的文件。
// 浏览器里始终留有一份：断网或没传完就关掉页面时，下次打开再补传。服务器没开数据目录时什么都不做。
(() => {
  const req = r => new Promise((ok, no) => { r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error); });
  // 文件名 → { revs, dirty }。revs 是服务器上可能停留的版本：已确认的那个，加上发出后没收到回应的
  const states = (() => {
    const r = indexedDB.open('han1meviewer-sync', 1);
    r.onupgradeneeded = () => r.result.createObjectStore('state');
    return req(r);
  })();
  states.catch(() => {});
  const persist = async f => req((await states).transaction('state', 'readwrite').objectStore('state').put({ revs: f.revs, dirty: f.dirty }, f.name));
  const url = name => new URL('store/' + name, location.href);
  const newRev = () => [...crypto.getRandomValues(new Uint8Array(16))].map(b => b.toString(16).padStart(2, '0')).join('');
  const through = (bytes, t) => new Response(new Blob([bytes]).stream().pipeThrough(t)).arrayBuffer();

  const files = new Map();
  let stopped = false, chain = Promise.resolve();
  const channel = new BroadcastChannel('han1meviewer-sync');
  const conflict = () => { stopped = true; channel.postMessage('conflict'); };

  /** 启动时取服务器上的新版本，有则交给 save 存进浏览器。返回 true 表示本机的版本还要上传。 */
  async function pull(name, save) {
    const s = (await req((await states).transaction('state').objectStore('state').get(name))) || { revs: [''], dirty: false };
    const f = { name, revs: s.revs, dirty: s.dirty, body: null, tried: null, timer: 0 };
    let res;
    for (let i = 0; i < 3 && !(res && res.ok); i++) {
      if (i) await new Promise(ok => setTimeout(ok, 1000));
      res = await fetch(url(name), { headers: { 'x-rev': f.revs.join() }, cache: 'no-store' }).catch(() => null);
      if (res && res.status === 404) return false;
    }
    if (res && res.ok) {
      const rev = res.headers.get('x-rev') || '';
      if (!rev) f.dirty = true;                        // 服务器上还没有：把本机的传上去
      else if (!f.revs.includes(rev)) { await save(new Uint8Array(await through(await res.arrayBuffer(), new DecompressionStream('gzip')))); f.dirty = false; }
      f.revs = [rev];
      await persist(f);                                // 必须在 save 之后，否则中途关掉会把旧数据当成新的
    }
    files.set(name, f);
    return f.dirty;
  }

  /** 文件有了新内容。先记下「没传完」再由调用方写进浏览器，攒 2 秒一起上传。 */
  async function changed(name, bytes) {
    const f = files.get(name);
    if (!f || stopped) return;
    f.body = bytes;
    if (!f.timer) f.timer = setTimeout(() => upload(f), 2000);
    if (!f.dirty) { f.dirty = true; await persist(f); }
  }
  const upload = f => { clearTimeout(f.timer); f.timer = 0; return chain = chain.then(() => send(f)).catch(e => { console.error('[sync]', e); again(f); }); };
  const again = f => { if (!f.timer && !stopped) f.timer = setTimeout(() => upload(f), 10000); };
  async function send(f) {
    const body = f.body;
    if (stopped || !body) return;
    if (f.tried !== body) { f.tried = body; f.revs.push(newRev()); await persist(f); }
    const rev = f.revs[f.revs.length - 1];
    const res = await fetch(url(f.name), { method: 'PUT', headers: { 'x-base': f.revs.slice(0, -1).join(), 'x-rev': rev }, body: await through(body, new CompressionStream('gzip')) });
    if (res.status === 409) return conflict();
    if (!res.ok) throw new Error('HTTP ' + res.status);
    f.revs = [rev];
    if (f.body === body) { f.body = null; f.dirty = false; }
    await persist(f);
  }
  const flush = () => { for (const f of files.values()) if (f.body) upload(f); };
  /** 切回页面时看看别的设备有没有改过，免得在旧数据上继续用。与上传排队，避免看到传到一半的状态。 */
  const check = () => { chain = chain.then(async () => {
    if (stopped || !files.size) return;
    const now = await (await fetch(url(''), { cache: 'no-store' })).json();
    for (const f of files.values()) if (!f.revs.includes(now[f.name] || '')) return conflict();
  }).catch(e => console.warn('[sync]', e)); };

  const on = { conflict() { stopped = true; }, flush, check };
  channel.onmessage = ({ data }) => on[data] && on[data]();
  // 切走时立刻上传（页面可能就此关掉），切回时检查；Worker 收不到这个事件，由页面转告
  if (globalThis.document) document.addEventListener('visibilitychange', () => {
    const what = document.visibilityState === 'hidden' ? 'flush' : 'check';
    on[what](); channel.postMessage(what);
  });

  globalThis.hwebSync = { pull, changed, newId: newRev, stop() { stopped = true; } };
})();
