package java.util.zip

import java.io.InputStream
import java.io.SuspendInput
import jvmshim.readSuspend
import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import org.khronos.webgl.toInt8Array

class ZipEntry(val name: String, internal val method: Int, internal val packed: Long)

/** 只读首个条目即可满足 CI 压缩包（内含一个 APK）；解压用浏览器原生 DecompressionStream。 */
class ZipInputStream(private val src: InputStream) : InputStream(), SuspendInput {
    private var rest = ByteArray(0)
    private var left = -1L
    private var inflater: web.JsInflater? = null
    private var out: ByteArray? = null; private var pos = 0
    private suspend fun pull(): ByteArray? { val b = ByteArray(256 * 1024); val n = src.readSuspend(b); return if (n < 0) null else b.copyOf(n) }
    private suspend fun need(n: Int): Boolean { while (rest.size < n) rest += pull() ?: return false; return true }
    private fun u(o: Int, n: Int): Long { var v = 0L; for (i in n - 1 downTo 0) v = (v shl 8) or (rest[o + i].toLong() and 255); return v }

    suspend fun nextEntry(): ZipEntry? {
        if (!need(30) || u(0, 4) != 0x04034b50L) return null
        val flags = u(6, 2).toInt(); val method = u(8, 2).toInt(); val packed = u(18, 4); val nl = u(26, 2).toInt(); val xl = u(28, 2).toInt()
        if (!need(30 + nl + xl)) return null
        val e = ZipEntry(rest.decodeToString(30, 30 + nl), method, packed)
        rest = rest.copyOfRange(30 + nl + xl, rest.size)
        left = if (flags and 8 != 0) -1 else packed
        if (method == 8) inflater = web.Hweb.files.inflater()
        return e
    }
    private suspend fun raw(): ByteArray? {
        if (left == 0L) return null
        val b = if (rest.isNotEmpty()) rest.also { rest = ByteArray(0) } else pull() ?: return null
        if (left < 0) return b
        return (if (b.size > left) b.copyOf(left.toInt()) else b).also { left -= it.size }
    }
    override suspend fun readChunk(b: ByteArray): Int {
        while (out == null || pos >= out!!.size) {
            val z = inflater
            out = if (z == null) raw() ?: return -1 else {
                val r = z.pull().await<JsAny?>()
                if (r is JsString) { val i = raw(); z.push(i?.toInt8Array()); ByteArray(0) } else r?.unsafeCast<Int8Array>()?.toByteArray() ?: return -1
            }
            pos = 0
        }
        val n = minOf(b.size, out!!.size - pos); out!!.copyInto(b, 0, pos, pos + n); pos += n
        return n
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int = throw java.io.IOException("请使用 readSuspend()")
    override fun close() = src.close()
}
