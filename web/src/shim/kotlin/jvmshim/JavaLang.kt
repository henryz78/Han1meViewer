@file:Suppress("NOTHING_TO_INLINE", "UNUSED_PARAMETER")

/**
 * JVM 默认导入的 java.lang.* 与 kotlin-stdlib 的 JVM 专有部分。
 * 同步任务会给每个 app 源文件注入 `import jvmshim.*`，因此这里的声明对原代码「天然可见」。
 */
package jvmshim

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlin.reflect.KClass

/** 浏览器单线程，IO 与 Default 等价。 */
val Dispatchers.IO: CoroutineDispatcher get() = Dispatchers.Default

@Retention(AnnotationRetention.SOURCE) annotation class JvmField
@Retention(AnnotationRetention.SOURCE) annotation class JvmStatic
@Retention(AnnotationRetention.SOURCE) annotation class JvmOverloads
@Retention(AnnotationRetention.SOURCE) annotation class JvmInline
@Retention(AnnotationRetention.SOURCE) annotation class Volatile
@Retention(AnnotationRetention.SOURCE) annotation class Synchronized
@Retention(AnnotationRetention.SOURCE) annotation class JvmDefaultWithoutCompatibility
@Retention(AnnotationRetention.SOURCE) annotation class JvmName(val name: String)

inline fun <T> synchronized(lock: Any, block: () -> T): T = block()

class Class<T : Any>(val kotlin: KClass<T>) {
    val simpleName: String get() = kotlin.simpleName ?: "Unknown"
    val name: String get() = kotlin.qualifiedName ?: simpleName
    override fun equals(other: Any?) = other is Class<*> && other.kotlin == kotlin
    override fun hashCode() = kotlin.hashCode()
}

val <T : Any> KClass<T>.java: Class<T> get() = Class(this)
@Suppress("UNCHECKED_CAST") val <T : Any> T.javaClass: Class<T> get() = Class(this::class as KClass<T>)

object System {
    fun currentTimeMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
    fun nanoTime(): Long = (performanceNow() * 1e6).toLong()
    private val props = mutableMapOf<Any, Any>()
    fun getProperties() = props
    fun getProperty(name: String): String? = props[name]?.toString()
}

private fun performanceNow(): Double = js("performance.now()")

object Math {
    fun abs(v: Int) = kotlin.math.abs(v)
    fun max(a: Int, b: Int) = maxOf(a, b)
    fun min(a: Int, b: Int) = minOf(a, b)
}

fun interface Runnable { fun run() }

class Thread(private val block: () -> Unit = {}, var name: String = "main") {
    var priority = 5
    val id = 1L
    val stackTrace: Array<StackTraceElement> get() = emptyArray()
    fun start() = block()
    fun interrupt() {}
    fun interface UncaughtExceptionHandler { fun uncaughtException(t: Thread, e: Throwable) }
    companion object {
        const val NORM_PRIORITY = 5
        private val main = Thread()
        private var handler: UncaughtExceptionHandler? = null
        fun currentThread() = main
        fun getDefaultUncaughtExceptionHandler() = handler
        fun setDefaultUncaughtExceptionHandler(h: UncaughtExceptionHandler?) { handler = h }
    }
}

class StackTraceElement(val className: String, val methodName: String, val fileName: String?, val lineNumber: Int)

val Throwable.stackTrace: Array<StackTraceElement> get() = emptyArray()
val Throwable.localizedMessage: String? get() = message

open class ClassNotFoundException(message: String? = null) : Exception(message)
open class InterruptedException(message: String? = null) : Exception(message)
open class SecurityException(message: String? = null, cause: Throwable? = null) : RuntimeException(message, cause)
open class UnsatisfiedLinkError(message: String? = null) : Error(message)
open class OutOfMemoryError(message: String? = null) : Error(message)

// region String.format

fun String.format(vararg args: Any?): String = formatImpl(this, args)
fun String.format(locale: java.util.Locale?, vararg args: Any?): String = formatImpl(this, args)
fun String.Companion.format(format: String, vararg args: Any?): String = formatImpl(format, args)
fun String.Companion.format(locale: java.util.Locale?, format: String, vararg args: Any?): String = formatImpl(format, args)

private val SPEC = Regex("%(\\d+\\$)?([-#+ 0,(]*)?(\\d+)?(\\.\\d+)?([a-zA-Z%])")

internal fun formatImpl(format: String, args: Array<out Any?>): String {
    var next = 0
    return SPEC.replace(format) { m ->
        val (index, flags, width, precision, conv) = m.destructured
        if (conv == "%") return@replace "%"
        if (conv == "n") return@replace "\n"
        val i = if (index.isEmpty()) next++ else index.dropLast(1).toInt() - 1
        if (i !in args.indices) throw IllegalArgumentException("Format specifier '${m.value}'")
        val arg = args[i]
        var body = when (conv) {
            "d" -> arg.toString().let { if (',' in flags) group(it) else it }
            "f" -> fixed((arg as Number).toDouble(), precision.drop(1).toIntOrNull() ?: 6).let {
                if (',' in flags) group(it.substringBefore('.')) + it.substring(it.substringBefore('.').length) else it
            }
            "x" -> hex(arg)
            "X" -> hex(arg).uppercase()
            "S" -> arg.toString().uppercase()
            else -> arg.toString().let { s -> precision.drop(1).toIntOrNull()?.let(s::take) ?: s }
        }
        if ('+' in flags && !body.startsWith('-')) body = "+$body"
        val w = width.toIntOrNull() ?: 0
        when {
            '-' in flags -> body.padEnd(w)
            '0' in flags -> if (body.startsWith('-')) "-" + body.drop(1).padStart(w - 1, '0') else body.padStart(w, '0')
            else -> body.padStart(w)
        }
    }
}

private fun hex(v: Any?): String = when (v) {
    is Byte -> (v.toInt() and 0xff).toString(16).padStart(2, '0')
    is Int -> v.toUInt().toString(16)
    is Long -> v.toULong().toString(16)
    else -> v.toString()
}

private fun group(s: String): String {
    val neg = s.startsWith('-')
    return (if (neg) "-" else "") + s.removePrefix("-").reversed().chunked(3).joinToString(",").reversed()
}

private fun toFixed(v: Double, digits: Int): String = js("v.toFixed(digits)")

fun fixed(v: Double, digits: Int): String = if (v.isNaN()) "NaN" else toFixed(v, digits)

// endregion

fun <K : Comparable<K>, V> Map<out K, V>.toSortedMap(): Map<K, V> = entries.sortedBy { it.key }.associate { it.key to it.value }
fun <K, V> Map<out K, V>.toSortedMap(comparator: Comparator<in K>): Map<K, V> =
    entries.sortedWith { a, b -> comparator.compare(a.key, b.key) }.associate { it.key to it.value }

fun <K, V> MutableMap<K, V>.putIfAbsent(k: K, v: V): V? = this[k] ?: run { put(k, v); null }
fun <K, V : Any> MutableMap<K, V>.computeIfAbsent(k: K, f: (K) -> V): V = getOrPut(k) { f(k) }
fun <K, V : Any> MutableMap<K, V>.computeIfPresent(k: K, f: (K, V) -> V?): V? = this[k]?.let { o -> f(k, o).also { if (it == null) remove(k) else put(k, it) } }
fun <K, V : Any> MutableMap<K, V>.compute(k: K, f: (K, V?) -> V?): V? = f(k, this[k]).also { if (it == null) remove(k) else put(k, it) }
fun <K, V : Any> MutableMap<K, V>.merge(k: K, v: V, f: (V, V) -> V?): V? = compute(k) { _, o -> if (o == null) v else f(o, v) }
fun <T> MutableCollection<T>.removeIf(p: (T) -> Boolean): Boolean { val it = iterator(); var r = false; while (it.hasNext()) if (p(it.next())) { it.remove(); r = true }; return r }

// region kotlin.io / kotlin.text 的 JVM 部分

const val DEFAULT_BUFFER_SIZE = 8 * 1024

object Charsets { val UTF_8 = java.nio.charset.StandardCharsets.UTF_8 }

fun String.toByteArray(charset: java.nio.charset.Charset = Charsets.UTF_8): ByteArray = encodeToByteArray()
@Suppress("FunctionName") fun String(bytes: ByteArray, charset: java.nio.charset.Charset = Charsets.UTF_8): String = web.decodeText(bytes, charset.name())

fun java.io.InputStream.buffered() = this
fun java.io.OutputStream.buffered() = this

class TextReader(private val s: java.io.InputStream) : java.io.Closeable {
    fun readText() = s.readBytes().decodeToString()
    fun readLines(): List<String> = readText().let { t -> if (t.isEmpty()) emptyList() else t.removeSuffix("\n").lines() }
    fun <T> useLines(block: (Sequence<String>) -> T): T = block(readLines().asSequence())
    override fun close() = s.close()
}
class TextWriter(private val s: java.io.OutputStream) : java.io.Closeable {
    fun write(t: String) = s.write(t.encodeToByteArray())
    fun append(t: CharSequence): TextWriter { write(t.toString()); return this }
    fun newLine() = write("\n")
    fun flush() = s.flush()
    override fun close() = s.close()
}
fun java.io.InputStream.bufferedReader(charset: java.nio.charset.Charset = Charsets.UTF_8) = TextReader(this)
fun java.io.OutputStream.bufferedWriter(charset: java.nio.charset.Charset = Charsets.UTF_8) = TextWriter(this)
fun java.io.File.bufferedReader(charset: java.nio.charset.Charset = Charsets.UTF_8) = TextReader(inputStream())
fun java.io.File.bufferedWriter(charset: java.nio.charset.Charset = Charsets.UTF_8) = TextWriter(outputStream())
// endregion

// region 其它默认导入

val com.fleeksoft.ksoup.nodes.Comment.data: String get() = getData()
fun ByteArray.toString(cs: java.nio.charset.Charset): String = web.decodeText(this, cs.name())
fun String.lowercase(l: java.util.Locale): String = lowercase()
fun String.uppercase(l: java.util.Locale): String = uppercase()
fun java.io.InputStream.copyTo(out: java.io.OutputStream, bufferSize: Int = 8192): Long {
    val b = ByteArray(bufferSize); var total = 0L
    while (true) { val n = read(b); if (n < 0) return total; out.write(b, 0, n); total += n }
}
suspend fun java.io.InputStream.readSuspend(b: ByteArray): Int = (if (this is java.io.SuspendInput) readChunk(b) else read(b)).also { web.Vfs.backpressure() }

/** java.util.LinkedHashMap(…, accessOrder = true)，支持 removeEldestEntry。 */
open class LruMap<K, V> : AbstractMutableMap<K, V>() {
    private val m = LinkedHashMap<K, V>()
    override val entries get() = m.entries
    override val size get() = m.size
    override fun get(key: K): V? = m.remove(key)?.also { m[key] = it }
    override fun containsKey(key: K) = m.containsKey(key)
    override fun remove(key: K) = m.remove(key)
    override fun clear() = m.clear()
    override fun put(key: K, value: V): V? { val old = m.remove(key); m[key] = value; if (removeEldestEntry(m.entries.first())) m.remove(m.keys.first()); return old }
    protected open fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = false
}
// endregion
