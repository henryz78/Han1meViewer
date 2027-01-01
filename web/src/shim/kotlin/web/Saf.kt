package web

import android.net.Uri
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.w3c.files.Blob

/**
 * Android「选择下载目录」（SAF）→ 浏览器的 File System Access API。
 *
 * 选中的真实目录挂载为虚拟目录 `/saf/<目录名>`：小文件双写；视频先在 IndexedDB 里断点下载，
 * 写完再整体搬进真实目录并释放副本。目录里已有的文件（例如从手机拷来的下载）启动时会扫描进来。
 */
@OptIn(DelicateCoroutinesApi::class)
object Saf {
    private const val MOUNT = "/saf"
    private var name: String? = null
    private var granted = false
    private var syncing = false
    private val moves = HashMap<String, kotlinx.coroutines.Job>()

    private fun rel(path: String): String? = name?.takeIf { granted && !syncing }?.let { n -> path.takeIf { it.startsWith("$MOUNT/$n/") }?.removePrefix("$MOUNT/$n") }
    fun writable(f: java.io.File) = f.absolutePath.let { it == "$MOUNT/$name" || it.startsWith("$MOUNT/$name/") } && granted

    /** 启动时恢复；浏览器要求重新授权时，等用户第一次点击页面再请求。 */
    suspend fun restore() {
        val r = Hweb.saf.restore().await<JsSafRoot?>() ?: return
        name = r.name; granted = r.granted
        if (granted) return scan()
        // 授权恢复前先按「可写」对待，避免应用误判权限丢失而要求重选目录
        granted = true
        var done = false
        kotlinx.browser.window.addEventListener("pointerup", {
            if (!done) { done = true; GlobalScope.launch { granted = Hweb.saf.request().await<JsBoolean>().toBoolean(); if (granted) scan() } }
        })
    }

    fun pickDirectory(cb: (Uri?) -> Unit) {
        if (!Hweb.saf.supported()) { toast("当前浏览器不支持选择本地目录，请使用桌面版 Chrome / Edge，或改用「内部存储」"); return cb(null) }
        GlobalScope.launch {
            val n = Hweb.saf.pick().await<JsString?>()?.toString() ?: return@launch cb(null)
            if (name != null && name != n) Vfs.under("$MOUNT/").forEach(Vfs::drop)
            name = n; granted = true
            Vfs.mkdirs("$MOUNT/$n")
            scan()
            cb(vfsUri("$MOUNT/$n"))
        }
    }

    private suspend fun scan() {
        syncing = true
        try {
            val base = "$MOUNT/$name"
            Vfs.mkdirs(base)
            val found = Hweb.saf.scan().await<JsArray<JsMeta>>().toKList()
            val seen = found.map { base + it.path }.toSet()
            // 目录里已被用户删掉的文件；仍在下载、尚未搬过去的除外
            Vfs.under("$base/").filter { it !in seen }.forEach { p -> if (Vfs[p]?.let { it.big && !it.external } != true && Vfs.under("$p/").none { c -> Vfs[c]?.let { it.big && !it.external } == true }) Vfs.drop(p) }
            found.forEach { f ->
                val p = base + f.path
                if (f.dir) { Vfs.mkdirs(p); return@forEach }
                val old = Vfs[p]
                if (old != null && old.length == f.length.toLong()) return@forEach
                if (old != null && old.big && !old.external) return@forEach
                if (old != null) Vfs.drop(p)
                if (f.length < 4 * 1024 * 1024) Vfs.write(p, Hweb.saf.file(f.path).await<Blob>().readBytes())
                else VfsNode(java.util.UUID.randomUUID().toString(), p, false, f.length.toLong(), f.mtime.toLong(), true, f.length.toLong(), external = true).also { Vfs.put(it); Vfs.touch(it) }
            }
        } catch (e: Throwable) { android.util.Log.w("Saf", "扫描下载目录失败", e) } finally { syncing = false }
    }

    internal fun onMkdir(path: String) { rel(path)?.let { Hweb.saf.mkdir(it) } }
    /** 必须当场排队：放进协程会晚于紧随其后的 [onDelete]，先删后写，留下本该删掉的文件。 */
    internal fun onWrite(path: String, bytes: ByteArray) { rel(path)?.let { r -> Hweb.saf.write(r, bytes.toBlob(mimeOf(path))).catch<JsAny?> { null } } }
    internal fun onDelete(path: String) { rel(path)?.let { Hweb.saf.remove(it) } }
    internal suspend fun read(path: String): Blob? = rel(path)?.let { r -> runCatching { Hweb.saf.file(r).await<Blob>() }.getOrNull() }

    /** 把一个大文件直接写进真实目录；路径不在已授权的目录里时返回 false。 */
    internal suspend fun importBig(path: String, blob: Blob): Boolean {
        val r = rel(path) ?: return false
        try { Hweb.saf.write(r, blob).await<JsAny?>() } catch (e: Throwable) { throw java.io.IOException("写入 $path 失败：${e.message}") }
        Vfs.drop(path)
        val len = blob.size.toDouble().toLong()
        VfsNode(java.util.UUID.randomUUID().toString(), path, false, len, jvmshim.System.currentTimeMillis(), true, len, external = true).also { Vfs.put(it); Vfs.touch(it) }
        return true
    }

    /** 下载写入流关闭：若已写满，则搬进真实目录。 */
    internal fun onBigFileClosed(n: VfsNode) {
        val r = rel(n.path) ?: return
        if (n.external || moves[n.path]?.isActive == true) return
        moves[n.path] = GlobalScope.launch {
            Vfs.flush()
            if (n.length == 0L || n.durable < n.length || Vfs[n.path] !== n) return@launch
            runCatching {
                Hweb.saf.write(r, Vfs.blob(n.path, mimeOf(n.path))!!).await<JsAny?>()
                n.external = true; Vfs.touch(n); Hweb.fs.dropData(n.id)
            }.onFailure { android.util.Log.w("Saf", "写入下载目录失败，视频暂存于浏览器内", it) }
        }
    }
}
