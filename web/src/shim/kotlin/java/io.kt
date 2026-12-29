package java.io

import web.Vfs
import web.VfsNode

interface Closeable : AutoCloseable
/** JVM 上 String / Int 等都实现了它；只被当作类型参数使用。 */
typealias Serializable = Any
open class IOException(message: String? = null, cause: Throwable? = null) : Exception(message, cause) { constructor(cause: Throwable) : this(cause.message, cause) }
open class FileNotFoundException(message: String? = null) : IOException(message)
open class EOFException(message: String? = null) : IOException(message)

abstract class InputStream : Closeable {
    abstract fun read(b: ByteArray, off: Int, len: Int): Int
    fun read(b: ByteArray): Int = read(b, 0, b.size)
    fun read(): Int { val b = ByteArray(1); return if (read(b) < 0) -1 else b[0].toInt() and 255 }
    open fun available(): Int = 0
    open fun skip(n: Long): Long { var left = n; val b = ByteArray(8192); while (left > 0) { val r = read(b, 0, minOf(left, 8192L).toInt()); if (r < 0) break; left -= r }; return n - left }
    open fun readBytes(): ByteArray { val o = ByteArrayOutputStream(); copyTo(o); return o.toByteArray() }
    override fun close() {}
}

open class ByteArrayInputStream(private val buf: ByteArray) : InputStream() {
    private var pos = 0
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (pos >= buf.size) return -1
        val n = minOf(len, buf.size - pos)
        buf.copyInto(b, off, pos, pos + n); pos += n
        return n
    }
    override fun available() = buf.size - pos
}
class FileInputStream(f: File) : ByteArrayInputStream(f.readBytes())

abstract class OutputStream : Closeable {
    abstract fun write(b: ByteArray, off: Int, len: Int)
    fun write(b: ByteArray) = write(b, 0, b.size)
    fun write(b: Int) = write(byteArrayOf(b.toByte()))
    open fun flush() {}
    override fun close() {}
}

open class ByteArrayOutputStream(size: Int = 32) : OutputStream() {
    private var buf = ByteArray(maxOf(size, 32)); private var n = 0
    override fun write(b: ByteArray, off: Int, len: Int) {
        if (n + len > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, n + len))
        b.copyInto(buf, n, off, off + len); n += len
    }
    fun toByteArray() = buf.copyOf(n)
    fun size() = n
    fun reset() { n = 0 }
    override fun toString() = toByteArray().decodeToString()
}

class FileDescriptor(internal val file: File? = null) { fun sync() {} }

/** 内容在内存里累积，flush / close 时整体落到虚拟文件系统。 */
class FileOutputStream private constructor(private val f: File, append: Boolean, private val viaFd: Boolean) : ByteArrayOutputStream() {
    constructor(f: File, append: Boolean = false) : this(f, append, false)
    /** SAF 下载：经由 channel 按偏移写入，不走整体提交。 */
    constructor(fd: FileDescriptor) : this(fd.file!!, false, true)
    val channel get() = java.nio.channels.FileChannel(f)
    val fd = FileDescriptor()
    private var closed = false
    init {
        if (f.isDirectory || f.parentFile?.isDirectory == false) throw FileNotFoundException("${f.path}: open failed: ENOENT")
        if (viaFd) {} else if (append && f.exists()) write(f.readBytes()) else commit()
    }
    private fun commit() { Vfs.write(f.absolutePath, toByteArray()) }
    override fun flush() { if (!closed && !viaFd) commit() }
    override fun close() { if (!closed) { if (!viaFd) commit(); closed = true } }
}

/** 大文件（下载的视频）走分块存储，不进内存。 */
class RandomAccessFile(private val f: File, mode: String) : Closeable {
    private var pos = 0L
    private val node: VfsNode = Vfs.openBig(f.absolutePath)
    fun setLength(n: Long) = Vfs.setLength(node, n)
    fun length() = node.length
    fun seek(p: Long) { pos = p }
    fun write(b: ByteArray, off: Int, len: Int) { Vfs.writeAt(node, pos, b, off, len); pos += len }
    /** 已真正落盘的连续长度：断点续传以它为准，避免关页面时丢掉尾部却当作已下载。 */
    fun durable(wanted: Long) = minOf(wanted, node.durable)
    /** 下载目录是用户选的真实目录时，写完后搬过去。 */
    override fun close() = web.Saf.onBigFileClosed(node)
}

fun interface FileFilter { fun accept(f: File): Boolean }

class File(path: String) : Comparable<File> {
    constructor(parent: File?, child: String) : this(if (parent == null) child else parent.path + "/" + child)
    constructor(parent: String?, child: String) : this(if (parent == null) child else "$parent/$child")

    val path: String = path.replace(Regex("/+"), "/").let { if (it.length > 1) it.trimEnd('/') else it }
    val absolutePath: String get() = if (path.startsWith("/")) path else "/$path"
    val canonicalPath: String get() = absolutePath
    val absoluteFile: File get() = File(absolutePath)
    val name: String get() = path.substringAfterLast('/')
    val parent: String? get() = path.lastIndexOf('/').let { if (it > 0) path.substring(0, it) else if (it == 0 && path.length > 1) "/" else null }
    val parentFile: File? get() = parent?.let(::File)
    val extension: String get() = name.substringAfterLast('.', "")
    val nameWithoutExtension: String get() = name.substringBeforeLast('.')
    private val node get() = Vfs[absolutePath]

    fun exists() = node != null
    val isDirectory get() = node?.dir == true
    val isFile get() = node?.dir == false
    fun length() = node?.length ?: 0L
    fun lastModified() = node?.mtime ?: 0L
    fun setLastModified(t: Long): Boolean = node?.let { it.mtime = t; Vfs.touch(it); true } ?: false
    fun canWrite() = true
    fun canRead() = exists()
    fun mkdir() = Vfs.mkdirs(absolutePath)
    fun mkdirs() = Vfs.mkdirs(absolutePath)
    fun createNewFile(): Boolean = if (exists()) false else { Vfs.write(absolutePath, ByteArray(0)); true }
    fun delete(): Boolean = Vfs.delete(absolutePath)
    fun deleteRecursively(): Boolean { listFiles()?.forEach { it.deleteRecursively() }; return !exists() || delete() }
    fun renameTo(o: File): Boolean = Vfs.rename(absolutePath, o.absolutePath)
    fun listFiles(): Array<File>? = if (isDirectory) Vfs.children(absolutePath).map(::File).toTypedArray() else null
    fun listFiles(filter: (File) -> Boolean): Array<File>? = listFiles()?.filter(filter)?.toTypedArray()
    fun list(): Array<String>? = listFiles()?.map { it.name }?.toTypedArray()
    fun readBytes(): ByteArray = Vfs.read(absolutePath) ?: throw FileNotFoundException("$absolutePath: open failed: ENOENT (No such file or directory)")
    fun readText(): String = readBytes().decodeToString()
    fun readLines(): List<String> = readText().lines().let { if (it.last().isEmpty()) it.dropLast(1) else it }
    fun writeBytes(b: ByteArray) { outputStream().use { it.write(b) } }
    fun writeText(s: String) = writeBytes(s.encodeToByteArray())
    fun appendText(s: String) = writeBytes((if (exists()) readBytes() else ByteArray(0)) + s.encodeToByteArray())
    fun inputStream() = FileInputStream(this)
    fun outputStream() = FileOutputStream(this)
    fun copyTo(o: File, overwrite: Boolean = false): File {
        if (o.exists() && !overwrite) throw IOException("The destination file already exists.")
        o.parentFile?.mkdirs(); Vfs.copy(absolutePath, o.absolutePath); return o
    }
    fun walkTopDown(): Sequence<File> = sequence { yield(this@File); listFiles()?.forEach { yieldAll(it.walkTopDown()) } }
    val usableSpace: Long get() = Vfs.usableSpace
    override fun compareTo(other: File) = path.compareTo(other.path)
    override fun equals(other: Any?) = other is File && other.path == path
    override fun hashCode() = path.hashCode()
    override fun toString() = path
    companion object {
        const val separator = "/"
        private var seq = 0
        fun createTempFile(prefix: String, suffix: String?, dir: File? = null) = File(dir ?: File("/cache"), "$prefix${jvmshim.System.currentTimeMillis()}${seq++}${suffix ?: ".tmp"}").also { it.parentFile?.mkdirs(); it.createNewFile() }
    }
}

fun InputStream.copyTo(out: OutputStream, bufferSize: Int = 8192): Long {
    val b = ByteArray(bufferSize); var total = 0L
    while (true) { val r = read(b); if (r < 0) return total; out.write(b, 0, r); total += r }
}

/** 网络流等只能挂起着读的输入流。 */
interface SuspendInput { suspend fun readChunk(b: ByteArray): Int }
