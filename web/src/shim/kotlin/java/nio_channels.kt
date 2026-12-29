package java.nio.channels

class FileChannel internal constructor(f: java.io.File) : java.io.Closeable {
    private val raf = java.io.RandomAccessFile(f, "rw")
    private var pos = 0L
    /** 只认已真正落盘的长度，断点续传不会跳过未写完的尾部。 */
    fun size() = raf.durable(raf.length())
    fun position(p: Long) { pos = p; raf.seek(p) }
    fun position() = pos
    fun write(b: java.nio.ByteBuffer): Int { val n = b.remaining(); with(b) { raf.write(a, this.pos, n); this.pos = end }; pos += n; return n }
    override fun close() = raf.close()
}
