package web

import kotlinx.coroutines.await
import org.khronos.webgl.toByteArray
import org.khronos.webgl.toInt8Array
import org.w3c.files.Blob
import kotlin.js.Promise

class VfsNode internal constructor(
    val id: String, var path: String, val dir: Boolean, var length: Long, var mtime: Long,
    val big: Boolean, var durable: Long = 0, var bytes: ByteArray? = null,
    /** 正文在用户选择的真实目录里（见 [Saf]），这里只有元数据。 */
    var external: Boolean = false,
)

/**
 * java.io.File 垫片的存储层：目录树与小文件常驻内存（因此能同步读写），变更异步写进 IndexedDB；
 * 下载的视频等大文件只留元数据，正文按 1MB 分块存放。启动时必须先 [load]。
 */
object Vfs {
    private const val BIG = 16 * 1024 * 1024
    private val nodes = HashMap<String, VfsNode>()
    internal fun put(n: VfsNode) { nodes[n.path] = n }
    internal fun drop(path: String) { nodes.remove(path)?.let { Hweb.fs.remove(it.id) } }
    internal fun under(prefix: String) = nodes.keys.filter { it.startsWith(prefix) }
    var usableSpace: Long = Long.MAX_VALUE
        private set

    suspend fun load() {
        Hweb.fs.init().await<JsArray<JsMeta>>().toKList().forEach { m ->
            nodes[m.path] = VfsNode(m.id, m.path, m.dir, m.length.toLong(), m.mtime.toLong(), m.big, m.durable.toLong(), m.bytes?.toByteArray(), m.external == true)
        }
        listOf("/data/files", "/data/cache", "/data/datastore", "/storage/Download").forEach(::mkdirs)
        refreshSpace()
    }

    suspend fun refreshSpace() { usableSpace = Hweb.fs.estimate().await<JsNumber>().toDouble().toLong() }

    /** 等所有挂起的写入落盘；返回首个错误（如 QuotaExceededError）。 */
    suspend fun backpressure() { Hweb.fs.pressure()?.await<JsString?>()?.let { throw java.io.IOException(if ("Quota" in it.toString()) "No space left on device" else it.toString()) } }
    suspend fun flush(): String? = Hweb.fs.flush().await<JsString?>()?.toString()

    operator fun get(path: String): VfsNode? = nodes[path]

    fun children(path: String): List<String> {
        val prefix = if (path == "/") "/" else "$path/"
        return nodes.keys.filter { it.startsWith(prefix) && it.length > prefix.length && '/' !in it.substring(prefix.length) }.sorted()
    }

    private fun now() = jvmshim.System.currentTimeMillis()
    private fun newId() = java.util.UUID.randomUUID().toString()
    private fun parentOf(p: String) = p.substringBeforeLast('/', "")

    private fun touchParent(p: String) { nodes[parentOf(p)]?.let { it.mtime = now() } }

    fun touch(n: VfsNode) = Hweb.fs.putMeta(n.id, n.path, n.dir, n.length.toDouble(), n.mtime.toDouble(), n.big, n.external)

    fun mkdirs(path: String): Boolean {
        if (path.isEmpty() || path == "/") return false
        nodes[path]?.let { return false }
        val up = parentOf(path)
        if (up.isNotEmpty() && nodes[up] == null) mkdirs(up)
        if (nodes[up]?.dir == false) return false
        nodes[path] = VfsNode(newId(), path, true, 0, now(), false).also(::touch)
        Saf.onMkdir(path)
        return true
    }

    fun read(path: String): ByteArray? {
        val n = nodes[path]?.takeUnless { it.dir } ?: return null
        return n.bytes ?: if (n.length == 0L) ByteArray(0) else throw java.io.IOException("$path 是大文件，请使用 Vfs.blob 异步读取")
    }

    fun write(path: String, bytes: ByteArray) {
        if (bytes.size > BIG) { val n = openBig(path); n.length = 0; writeAt(n, 0, bytes, 0, bytes.size); return }
        val old = nodes[path]
        if (old?.big == true) delete(path)
        val n = old?.takeUnless { it.big } ?: VfsNode(newId(), path, false, 0, 0, false).also { nodes[path] = it }
        n.bytes = bytes; n.length = bytes.size.toLong(); n.mtime = now()
        touchParent(path)
        Hweb.fs.putSmall(n.id, path, bytes.toInt8Array(), n.mtime.toDouble())
        Saf.onWrite(path, bytes)
    }

    fun openBig(path: String): VfsNode {
        nodes[path]?.let { if (it.big && !it.external) return it else delete(path) }
        return VfsNode(newId(), path, false, 0, now(), true).also { nodes[path] = it; touch(it) }
    }

    fun setLength(n: VfsNode, len: Long) { n.length = len; touch(n) }

    fun writeAt(n: VfsNode, pos: Long, b: ByteArray, off: Int, len: Int) {
        n.length = maxOf(n.length, pos + len); n.mtime = now()
        Hweb.fs.writeAt(n.id, pos.toDouble(), b.copyOfRange(off, off + len).toInt8Array()) { n.durable = it.toLong() }
    }

    fun delete(path: String): Boolean {
        val n = nodes[path] ?: return false
        if (n.dir && children(path).isNotEmpty()) return false
        nodes.remove(path); touchParent(path)
        Hweb.fs.remove(n.id)
        Saf.onDelete(path)
        return true
    }

    fun rename(from: String, to: String): Boolean {
        val n = nodes[from] ?: return false
        if (nodes[to]?.dir == false) delete(to) else if (nodes[to] != null) return false
        if (nodes[parentOf(to)]?.dir != true) return false
        val moved = if (n.dir) nodes.keys.filter { it.startsWith("$from/") } else emptyList()
        (moved + from).forEach { p ->
            val m = nodes.remove(p)!!
            m.path = to + p.removePrefix(from); nodes[m.path] = m; touch(m)
        }
        return true
    }

    fun copy(from: String, to: String) { write(to, read(from) ?: throw java.io.FileNotFoundException(from)) }

    /** 复制任意大小的文件（目标在用户选择的真实目录里时直接写进去，不在浏览器内留副本）。 */
    suspend fun copyTo(from: java.io.File, to: android.net.Uri) {
        val src = from.absolutePath
        val dst = android.content.ContentResolver.pathOf(to) ?: throw java.io.FileNotFoundException(to.toString())
        if (nodes[src]?.big != true) return copy(src, dst)
        flush()?.let { throw java.io.IOException(it) }
        val blob = blob(src, mimeOf(src)) ?: throw java.io.FileNotFoundException(src)
        if (!Saf.importBig(dst, blob)) writeBlob(dst, blob)
    }

    /** 任意大小的文件内容；大文件由磁盘支撑，不进内存。 */
    suspend fun blob(path: String, mime: String): Blob? {
        val n = nodes[path]?.takeUnless { it.dir } ?: return null
        n.bytes?.let { return it.toBlob(mime) }
        if (n.external) return Saf.read(path)
        return Hweb.fs.blob(n.id, n.length.toDouble(), mime).await<Blob>()
    }

    suspend fun writeBlob(path: String, blob: Blob, onProgress: (Long) -> Unit = {}) {
        val n = openBig(path)
        Hweb.fs.flush().await<JsString?>()
        n.length = blob.size.toDouble().toLong()
        Hweb.fs.writeBig(n.id, blob) { onProgress(it.toLong()) }.await<JsAny?>()
        n.durable = n.length
    }
}
