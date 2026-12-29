// 启动守卫：单标签页（数据库与下载只能由一个页面持有）、环境检查、崩溃页。
(() => {
  const notice = (html, buttons = []) => {
    let n = document.getElementById('notice');
    if (!n) { n = document.createElement('div'); n.id = 'notice'; document.body.append(n); }
    n.innerHTML = '<div></div>';
    n.firstChild.innerHTML = html;
    for (const [label, fn] of buttons) { const b = document.createElement('button'); b.textContent = label; b.onclick = fn; n.firstChild.append(b); }
    return n;
  };
  const esc = s => String(s).replace(/[&<>]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' })[c]);
  hweb.bootFailed = s => { console.error(s); notice('<h3>启动失败</h3><pre>' + esc(s) + '</pre>', [['重试', () => location.reload()]]); };
  /** 对应 app 的 CrashX 页面 */
  hweb.crashPage = (title, message, restart, close, details, report, copy, text, image) => {
    const n = notice(`<img src="${image}" alt=""><h3>${esc(title)}</h3><p>${esc(message)}</p><pre hidden>${esc(text)}</pre>`, [
      [restart, () => { hweb.ui.leaving = true; location.reload(); }], [close, () => n.remove()],
      [details, () => { n.querySelector('pre').hidden = false; }], [report, () => hweb.ui.share(title, text)], [copy, () => hweb.ui.copy(text)],
    ]);
  };
  /** 未捕获的 wasm 异常 → Kotlin 侧的默认异常处理器 */
  hweb.watchCrash = fn => {
    const seen = e => { const s = e && e.stack; if (s && s.includes('wasm') && !s.includes('exitProcess(')) fn((e.name && !s.startsWith(e.name) ? e.name + ': ' + e.message + '\n' : '') + s); };
    addEventListener('error', e => seen(e.error)); addEventListener('unhandledrejection', e => seen(e.reason));
  };
  const start = () => { const s = document.createElement('script'); s.src = 'han1meviewer.js'; s.onerror = () => hweb.bootFailed('han1meviewer.js 加载失败'); document.body.append(s); };
  if (!navigator.locks) return start();
  navigator.locks.request('han1meviewer', { ifAvailable: true }, lock => {
    if (lock) { start(); return new Promise(() => {}); }
    notice('<h3>Han1meViewer 已在另一个标签页打开</h3><p>为避免数据互相覆盖，同一时间只能运行一个。</p>', [['在此处使用', () => {
      navigator.locks.request('han1meviewer', { steal: true }, () => { document.getElementById('notice').remove(); start(); return new Promise(() => {}); });
    }]]);
  }).catch(() => {
    // 被另一个标签页接管
    notice('<h3>已切换到另一个标签页</h3>', [['重新使用', () => location.reload()]]);
    for (const p of hweb.player.live) p.pause();
  });
})();
