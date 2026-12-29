// Room 的 SQLite 驱动 Worker：内存数据库，改动后把整库快照写回 IndexedDB。
// 协议见 androidx.sqlite.driver.web.WebWorkerSQLiteDriver：open / prepare / step / close。
importScripts('vendor/sqlite3.js');

const idb = new Promise((ok, no) => {
  const r = indexedDB.open('han1meviewer-sqlite', 1);
  r.onupgradeneeded = () => r.result.createObjectStore('db');
  r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error);
});
const ready = sqlite3InitModule({ print() {}, printErr: console.warn, locateFile: f => 'vendor/' + f });
const done = t => new Promise((ok, no) => { t.oncomplete = ok; t.onerror = t.onabort = () => no(t.error); });

let S, next = 1;
const files = new Map();   // 文件名 → { db, name, saved, timer }
const conns = new Map();   // databaseId → file
const stmts = new Map();   // statementId → { st, file, readonly }

async function openFile(name) {
  let f = files.get(name);
  if (f) return f;
  const bytes = await new Promise(async (ok, no) => { const q = (await idb).transaction('db').objectStore('db').get(name); q.onsuccess = () => ok(q.result); q.onerror = () => no(q.error); });
  const db = new S.oo1.DB(':memory:', 'c');
  if (bytes && bytes.byteLength) {
    const p = S.wasm.allocFromTypedArray(new Uint8Array(bytes));
    db.checkRc(S.capi.sqlite3_deserialize(db.pointer, 'main', p, bytes.byteLength, bytes.byteLength, S.capi.SQLITE_DESERIALIZE_FREEONCLOSE | S.capi.SQLITE_DESERIALIZE_RESIZEABLE));
  }
  f = { db, name, saved: S.capi.sqlite3_total_changes(db.pointer), schema: -1, timer: 0 };
  files.set(name, f);
  return f;
}
async function save(f) {
  f.timer = 0;
  if (!S.capi.sqlite3_get_autocommit(f.db.pointer)) return schedule(f);   // 事务中途不落盘
  const bytes = S.capi.sqlite3_js_db_export(f.db.pointer);
  const t = (await idb).transaction('db', 'readwrite', { durability: 'strict' });
  t.objectStore('db').put(bytes.buffer, f.name);
  await done(t);
}
function schedule(f) { if (!f.timer) f.timer = setTimeout(() => save(f).catch(e => console.error('sqlite save', e)), 120); }

const isWrite = sql => !/^\s*(SELECT|PRAGMA\s+\w+\s*;?\s*$|EXPLAIN)/i.test(sql);
const handlers = {
  async open({ fileName }) { const f = await openFile(fileName); const id = next++; conns.set(id, f); return { databaseId: id }; },
  prepare({ databaseId, sql }) {
    const file = conns.get(databaseId), st = file.db.prepare(sql), id = next++;
    stmts.set(id, { st, file, write: isWrite(sql) });
    return { statementId: id, parameterCount: st.parameterCount, columnNames: st.columnCount ? st.getColumnNames() : [] };
  },
  step({ statementId, bindings }) {
    const { st, file, write } = stmts.get(statementId), rows = [], types = [];
    st.reset(true);
    (bindings || []).forEach((v, i) => st.bind(i + 1, v === undefined ? null : v));
    try {
      while (st.step()) {
        const row = [];
        for (let i = 0; i < st.columnCount; i++) { if (!rows.length) types.push(S.capi.sqlite3_column_type(st.pointer, i)); let v = st.get(i); row.push(typeof v === 'bigint' ? Number(v) : v); }
        rows.push(row);
      }
    } finally { st.reset(); }
    if (write) schedule(file);
    return { rows, columnTypes: types };
  },
  close({ statementId, databaseId }) {
    if (statementId != null) { const s = stmts.get(statementId); if (s) { s.st.finalize(); stmts.delete(statementId); } }
    if (databaseId != null) conns.delete(databaseId);
  },
};

let queue = Promise.resolve();
onmessage = ({ data: m }) => {
  if (m === 'flush') { queue = queue.then(async () => { for (const f of files.values()) if (f.timer) { clearTimeout(f.timer); await save(f); } }).catch(console.error); return; }
  queue = queue.then(async () => {
    try {
      S = S || await ready;
      const data = await handlers[m.data.cmd](m.data);
      if (m.data.cmd !== 'close') postMessage({ id: m.id, data, error: null });
    } catch (e) { postMessage({ id: m.id, data: null, error: String(e && e.message || e) }); }
  });
};
