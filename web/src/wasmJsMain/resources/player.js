// 播放器底层：<video> + hls.js，以及一个 mpv 用户着色器（//!HOOK …）的 WebGL2 运行器，用来原样运行 app 的 Anime4K 着色器。
// 画面放在 Compose 画布的下层，由画布「挖洞」露出来，控件照常画在上面。
(() => {
  const live = new Set();
  let volume = 1;

  // ------------------------------------------------------------------ mpv user shader 运行器
  class ShaderChain {
    constructor(sources) {
      this.canvas = document.createElement('canvas');
      this.canvas.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;pointer-events:none;object-fit:contain';
      const gl = this.gl = this.canvas.getContext('webgl2', { alpha: false, antialias: false, powerPreference: 'high-performance' });
      if (!gl || !gl.getExtension('EXT_color_buffer_float') && !gl.getExtension('EXT_color_buffer_half_float')) throw new Error('当前浏览器不支持 WebGL2 浮点渲染，无法启用超分辨率');
      this.vao = gl.createVertexArray();
      this.source = gl.createTexture();
      this.passes = sources.flatMap(src => src.split(/(?=^\/\/!DESC)/m)).filter(s => /^\/\/!HOOK/m.test(s)).map(s => {
        const p = { bind: [], hook: '', save: '', desc: '', w: null, h: null, when: null, prog: null };
        const body = s.split('\n').filter(l => {
          const m = /^\/\/!(\w+)\s+(.*?)\s*$/.exec(l);
          if (!m) return true;
          const [, k, v] = m;
          if (k === 'BIND') p.bind.push(v); else if (k === 'HOOK') p.hook = v; else if (k === 'SAVE') p.save = v; else if (k === 'DESC') p.desc = v;
          else if (k === 'WIDTH') p.w = v.split(/\s+/); else if (k === 'HEIGHT') p.h = v.split(/\s+/); else if (k === 'WHEN') p.when = v.split(/\s+/);
          return false;
        });
        // 与 mpv 一致：绑定 HOOKED 时，挂载点本名（如 MAIN）同样可用
        if (p.bind.includes('HOOKED') && !p.bind.includes(p.hook)) p.bind.push(p.hook);
        p.body = body.join('\n');
        return p;
      });
      this.pool = new Map();
      this.blit = this.compile('vec4 hook() { return SRC_tex(SRC_pos); }', ['SRC'], true);
    }
    compile(body, names, flip) {
      const gl = this.gl;
      const vs = '#version 300 es\nvoid main() { vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2); gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0); }';
      const decl = names.map(n => `uniform sampler2D ${n}_raw; uniform vec2 ${n}_size;
#define ${n}_pos (_uv)
#define ${n}_pt (1.0 / ${n}_size)
#define ${n}_tex(p) texture(${n}_raw, p)
#define ${n}_texOff(o) texture(${n}_raw, _uv + vec2(o) / ${n}_size)`).join('\n');
      const fs = `#version 300 es
precision highp float; precision highp int; precision highp sampler2D;
uniform vec2 _out; out vec4 _color;
vec2 _uv;
${decl}
${body}
void main() { _uv = gl_FragCoord.xy / _out; ${flip ? '_uv.y = 1.0 - _uv.y;' : ''} _color = hook(); }`;
      const prog = gl.createProgram();
      for (const [t, src] of [[gl.VERTEX_SHADER, vs], [gl.FRAGMENT_SHADER, fs]]) { const s = gl.createShader(t); gl.shaderSource(s, src); gl.compileShader(s); gl.attachShader(prog, s); prog['s' + t] = s; }
      gl.linkProgram(prog);
      if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) throw new Error('着色器编译失败：' + (gl.getShaderInfoLog(prog['s' + gl.FRAGMENT_SHADER]) || gl.getProgramInfoLog(prog)));
      return { prog, out: gl.getUniformLocation(prog, '_out'), tex: names.map(n => [gl.getUniformLocation(prog, n + '_raw'), gl.getUniformLocation(prog, n + '_size')]) };
    }
    draw(c, inputs, target) {
      const gl = this.gl;
      gl.bindFramebuffer(gl.FRAMEBUFFER, target.fbo || null);
      gl.viewport(0, 0, target.w, target.h);
      gl.useProgram(c.prog); gl.uniform2f(c.out, target.w, target.h);
      inputs.forEach((t, i) => { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, t.tex); gl.uniform1i(c.tex[i][0], i); gl.uniform2f(c.tex[i][1], t.w, t.h); });
      gl.bindVertexArray(this.vao); gl.drawArrays(gl.TRIANGLES, 0, 3);
    }
    params(linear = true) { const gl = this.gl, f = linear ? gl.LINEAR : gl.NEAREST; for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, f], [gl.TEXTURE_MAG_FILTER, f], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v); }
    target(i, w, h) {
      const gl = this.gl, old = this.pool.get(i);
      if (old && old.w === w && old.h === h) return old;
      if (old) { gl.deleteTexture(old.tex); gl.deleteFramebuffer(old.fbo); }
      const tex = gl.createTexture(), fbo = gl.createFramebuffer();
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, tex); gl.texStorage2D(gl.TEXTURE_2D, 1, gl.RGBA16F, w, h); this.params();
      gl.bindFramebuffer(gl.FRAMEBUFFER, fbo); gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, tex, 0);
      const t = { tex, fbo, w, h };
      this.pool.set(i, t);
      return t;
    }
    /** 逆波兰表达式，如 "OUTPUT.w MAIN.w / 1.2 >" */
    static rpn(e, tex) {
      const st = [];
      for (const t of e) {
        if (/^[-+*/<>=!]$/.test(t)) {
          if (t === '!') { st.push(st.pop() ? 0 : 1); continue; }
          const b = st.pop(), a = st.pop();
          st.push(t === '+' ? a + b : t === '-' ? a - b : t === '*' ? a * b : t === '/' ? a / b : t === '<' ? +(a < b) : t === '>' ? +(a > b) : +(a === b));
        } else if (/\.(w|h)$/.test(t)) { const [n, d] = t.split('.'); st.push(tex[n] ? tex[n][d] : 0); } else st.push(+t);
      }
      return st[0];
    }
    render(video, outW, outH) {
      const gl = this.gl, w = video.videoWidth, h = video.videoHeight;
      if (!w || !h || gl.isContextLost()) return;
      const k = Math.min(outW / w, outH / h), OUTPUT = { w: Math.max(1, Math.round(w * k)), h: Math.max(1, Math.round(h * k)) };
      if (this.canvas.width !== OUTPUT.w || this.canvas.height !== OUTPUT.h) { this.canvas.width = OUTPUT.w; this.canvas.height = OUTPUT.h; }
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, this.source); this.params();
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, video);
      const tex = { NATIVE: { tex: this.source, w, h }, MAIN: { tex: this.source, w, h }, OUTPUT };
      let n = 0;
      this.ran = [];
      for (const stage of ['MAIN', 'PREKERNEL']) {
        if (stage === 'PREKERNEL') tex.PREKERNEL = tex.MAIN;
        for (const p of this.passes) {
          if (p.hook !== stage) continue;
          const i = n++;
          tex.HOOKED = tex[stage];
          if (p.when && !ShaderChain.rpn(p.when, tex)) continue;
          p.prog = p.prog || this.compile(p.body, p.bind, false);
          const t = this.target(i, Math.round(p.w ? ShaderChain.rpn(p.w, tex) : tex.HOOKED.w), Math.round(p.h ? ShaderChain.rpn(p.h, tex) : tex.HOOKED.h));
          this.draw(p.prog, p.bind.map(b => tex[b]), t);
          const save = !p.save || p.save === 'HOOKED' ? stage : p.save;
          tex[save] = t; this.ran.push(p.desc);
        }
      }
      this.draw(this.blit, [tex.PREKERNEL], OUTPUT);
    }
    destroy() { const e = this.gl.getExtension('WEBGL_lose_context'); if (e) e.loseContext(); this.canvas.remove(); }
  }

  // ------------------------------------------------------------------ 宿主（对应 SurfaceTexture）
  function host(fit) {
    const el = document.createElement('div');
    el.style.cssText = 'position:fixed;left:0;top:0;width:0;height:0;overflow:hidden;background:#000;pointer-events:none;visibility:hidden';
    document.getElementById('video-layer').append(el);
    return {
      el, fit,
      place(x, y, w, h, visible) { const s = el.style; s.transform = `translate(${x}px,${y}px)`; s.width = w + 'px'; s.height = h + 'px'; s.visibility = visible ? 'visible' : 'hidden'; },
      dispose() { el.remove(); },
    };
  }

  // ------------------------------------------------------------------ 播放器
  function create(emit) {
    const v = document.createElement('video');
    v.playsInline = true; v.preload = 'auto'; v.volume = volume; v.preservesPitch = true;
    v.style.cssText = 'position:absolute;inset:0;width:100%;height:100%';
    let hls = null, want = false, released = false, loaded = false, framed = false, at = null, chain = null, raf = 0, startAt = 0, readySent = false;
    const buffered = () => {
      const t = v.currentTime, b = v.buffered;
      for (let i = 0; i < b.length; i++) if (b.start(i) <= t + 0.3 && t <= b.end(i) + 0.05) return b.end(i);
      return t;
    };
    const E = (k, a, b) => { if (!released) emit(k, a || 0, b || 0, ''); };
    const fail = (kind, msg) => { if (!released) emit('error', kind, 0, String(msg || '')); };
    const ready = () => { if (!loaded) return; readySent = true; E(want ? 'ready-playing' : 'ready-paused'); };
    const on = (n, f) => v.addEventListener(n, f);
    on('loadedmetadata', () => { loaded = true; if (startAt > 0 && !hls) v.currentTime = startAt; v.playbackRate = v.defaultPlaybackRate; });
    on('resize', () => E('size', v.videoWidth, v.videoHeight));
    on('canplay', ready);
    on('waiting', () => { if (!v.ended) E('buffering'); });
    on('playing', () => { if (readySent) E('playing'); });
    on('pause', () => { if (!v.ended && !v.seeking && !want && v.readyState >= 3) E('paused'); });
    on('seeked', () => { E('seeked'); if (v.readyState >= 3) E(want ? 'playing' : 'paused'); });
    on('ended', () => E('ended'));
    on('progress', () => { if (v.duration) E('buffered', Math.min(100, Math.floor(buffered() / v.duration * 100))); });
    on('timeupdate', () => { if (v.duration) E('buffered', Math.min(100, Math.floor(buffered() / v.duration * 100))); });
    on('error', async () => {
      const e = v.error;
      if (released || !e || !v.getAttribute('src')) return;
      if (e.code === 2) return fail(1, e.message);
      if (e.code === 3) return fail(4, e.message);
      // SRC_NOT_SUPPORTED 也可能是 HTTP 失败，探一下
      const u = v.currentSrc || v.src;
      if (/^blob:/.test(u)) return fail(5, e.message);
      try {
        const r = await fetch(u, { headers: { range: 'bytes=0-1' } });
        const x = decodeURIComponent(r.headers.get('x-proxy-error') || '');
        r.body && r.body.cancel();
        if (x) return fail(x.startsWith('timeout') ? 2 : 1, x);
        if (!r.ok) return fail(3, 'HTTP ' + r.status);
        fail(6, e.message);
      } catch (err) { fail(1, err.message); }
    });
    // 用户用系统媒体键 / 画中画窗口操作时，状态要同步回来
    on('play', () => { if (!want) { want = true; if (v.readyState >= 3) E('playing'); } });
    on('pause', () => { if (want && !v.ended && !v.seeking && v.readyState >= 3 && !v.error) { want = false; E('paused'); } });
    on('enterpictureinpicture', () => E('pip', 1));
    on('leavepictureinpicture', () => E('pip', 0));
    const frame = () => { if (released) return; if (!framed) { framed = true; E('frame'); } paint(); };
    const onFrame = () => { if (released) return; frame(); v.requestVideoFrameCallback(onFrame); };
    if (v.requestVideoFrameCallback) v.requestVideoFrameCallback(onFrame); else on('loadeddata', frame);
    const paint = () => {
      if (!chain || !at) return;
      const r = at.el.getBoundingClientRect(), d = devicePixelRatio || 1;
      if (!r.width || !r.height) return;
      try { chain.render(v, r.width * d, r.height * d); } catch (e) { api.shaders(null); fail(-1, e.message); }
    };
    const play = () => {
      want = true;
      const p = v.play();
      if (p) p.catch(e => { if (e.name === 'NotAllowedError' && !released) { want = false; E('blocked'); ready(); } });
    };
    const api = {
      video: v,
      load(url, isHls, start, speed, loop, paused) {
        startAt = start; want = !paused; v.loop = loop; v.defaultPlaybackRate = speed; v.playbackRate = speed;
        E('preparing');
        if (isHls && globalThis.Hls && Hls.isSupported()) {
          // 清单里的相对地址要按原始地址解析，所以在加载器里做代理映射
          class Loader extends Hls.DefaultConfig.loader {
            load(ctx, cfg, cb) {
              const real = ctx.url, ok = cb.onSuccess;
              ctx.url = hweb.net.proxied(real, hls.referer);
              super.load(ctx, cfg, { ...cb, onSuccess: (res, st, c, net) => { const f = net && net.getResponseHeader && net.getResponseHeader('x-final-url'); ctx.url = real; res.url = f ? decodeURIComponent(f) : real; ok(res, st, c, net); } });
            }
          }
          hls = new Hls({ loader: Loader, startPosition: start > 0 ? start : -1, maxBufferLength: 40, maxMaxBufferLength: 60, maxBufferSize: 96 * 1024 * 1024 });
          hls.referer = api.referer;
          let recovered = 0;
          hls.on(Hls.Events.ERROR, (_, d) => {
            if (!d.fatal) return;
            if (d.type === 'mediaError' && recovered++ < 2) return hls.recoverMediaError();
            const code = d.response && d.response.code;
            fail(d.type === 'networkError' ? (code >= 400 ? 3 : /timeout/i.test(d.details) ? 2 : 1) : d.type === 'mediaError' ? 4 : 7, d.details + (code ? ' HTTP ' + code : ''));
          });
          hls.loadSource(url); hls.attachMedia(v);
        } else v.src = hweb.net.proxied(url, api.referer) + (api.route || '');
        if (!paused) play();
      },
      referer: null, route: '',
      play, pause() { want = false; if (v.paused) { if (v.readyState >= 3) E('paused'); } else v.pause(); },
      seek(t) { if (t >= buffered() && loaded) E('buffering'); v.currentTime = t; },
      speed(s) { v.defaultPlaybackRate = s; v.playbackRate = s; },
      loop(b) { v.loop = b; },
      wants: () => want,
      position: () => v.currentTime * 1000, duration: () => isFinite(v.duration) ? v.duration * 1000 : 0, cached: () => buffered() - v.currentTime,
      mount(h) { at = h; if (h) { v.style.objectFit = h.fit; h.el.append(v); if (chain) h.el.append(chain.canvas); } else { v.remove(); if (chain) chain.canvas.remove(); } },
      /** sources: 着色器源码数组（按 app 的顺序）；null 关闭 */
      shaders(sources) {
        if (chain) { chain.destroy(); chain = null; }
        if (!sources) return;
        try { chain = new ShaderChain(sources); if (at) at.el.append(chain.canvas); if (v.readyState >= 2) paint(); } catch (e) { fail(-1, e.message); }
      },
      ran: () => chain ? chain.ran || [] : [],
      pip() {
        if (document.pictureInPictureElement === v) return true;
        if (v.requestPictureInPicture && document.pictureInPictureEnabled) { v.requestPictureInPicture().catch(e => console.warn('pip', e)); return true; }
        if (v.webkitSetPresentationMode) { v.webkitSetPresentationMode('picture-in-picture'); return true; }
        return false;
      },
      release() {
        released = true; live.delete(api); api.shaders(null);
        if (document.pictureInPictureElement === v) document.exitPictureInPicture().catch(() => {});
        if (hls) hls.destroy();
        v.pause(); v.removeAttribute('src'); v.load(); v.remove();
      },
    };
    live.add(api);
    return api;
  }

  /** 播放中切走标签页时自动进入画中画（浏览器把它作为媒体会话的一个动作提供）。 */
  function autoPip(on) {
    try {
      navigator.mediaSession.setActionHandler('enterpictureinpicture', on ? () => { const p = [...live].find(p => p.wants()); if (p) p.pip(); } : null);
      return true;
    } catch (e) { return false; }
  }

  hweb.player = { create, host, autoPip, exitPip() { if (document.pictureInPictureElement) document.exitPictureInPicture().catch(() => {}); }, volume(x) { volume = x; for (const p of live) p.video.volume = x; }, live };
})();
