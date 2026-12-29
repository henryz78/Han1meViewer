package android.util

import android.content.res.Configuration

object Log {
    const val VERBOSE = 2; const val DEBUG = 3; const val INFO = 4; const val WARN = 5; const val ERROR = 6; const val ASSERT = 7
    private fun out(l: Int, tag: String?, msg: String?, t: Throwable?): Int {
        val s = "$tag: $msg" + (t?.let { "\n" + it.stackTraceToString() } ?: "")
        when (l) { ERROR -> jsError(s); WARN -> jsWarn(s); INFO -> jsInfo(s); else -> jsDebug(s) }
        return 0
    }
    fun v(tag: String?, m: String?) = out(VERBOSE, tag, m, null)
    fun d(tag: String?, m: String?, t: Throwable? = null) = out(DEBUG, tag, m, t)
    fun i(tag: String?, m: String?, t: Throwable? = null) = out(INFO, tag, m, t)
    fun w(tag: String?, m: String?, t: Throwable? = null) = out(WARN, tag, m, t)
    fun w(tag: String?, t: Throwable?) = out(WARN, tag, "", t)
    fun e(tag: String?, m: String?, t: Throwable? = null) = out(ERROR, tag, m, t)
    fun println(p: Int, tag: String?, m: String) = out(p, tag, m, null)
    fun getStackTraceString(t: Throwable?) = t?.stackTraceToString().orEmpty()
    fun isLoggable(tag: String?, l: Int) = true
}
private fun jsError(s: String): Unit = js("console.error(s)")
private fun jsWarn(s: String): Unit = js("console.warn(s)")
private fun jsInfo(s: String): Unit = js("console.info(s)")
private fun jsDebug(s: String): Unit = js("console.debug(s)")

class DisplayMetrics {
    var density = 1f; var densityDpi = 160; var scaledDensity = 1f; var widthPixels = 0; var heightPixels = 0; var xdpi = 160f; var ydpi = 160f
    companion object {
        const val DENSITY_DEFAULT = 160
        fun of(c: Configuration) = DisplayMetrics().apply {
            density = c.densityDpi / 160f; densityDpi = c.densityDpi; scaledDensity = density * c.fontScale
            widthPixels = (c.screenWidthDp * density).toInt(); heightPixels = (c.screenHeightDp * density).toInt()
        }
    }
}

class Size(val width: Int, val height: Int)
class Rational(val numerator: Int, val denominator: Int) { fun toFloat() = numerator.toFloat() / denominator }

class SparseArray<E>(cap: Int = 10) {
    internal val m = HashMap<Int, E>()
    operator fun get(k: Int): E? = m[k]
    fun get(k: Int, d: E): E = m[k] ?: d
    fun put(k: Int, v: E) { m[k] = v }
    operator fun set(k: Int, v: E) { m[k] = v }
    fun append(k: Int, v: E) { m[k] = v }
    fun remove(k: Int) { m.remove(k) }
    fun clear() = m.clear()
    fun size() = m.size
    fun keyAt(i: Int) = m.keys.sorted()[i]
    fun valueAt(i: Int): E = m.getValue(keyAt(i))
    fun indexOfKey(k: Int) = m.keys.sorted().indexOf(k)
    fun contains(k: Int) = k in m
}

object Base64 {
    const val DEFAULT = 0; const val NO_WRAP = 2; const val URL_SAFE = 8; const val NO_PADDING = 1
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    private fun codec(f: Int) = (if (f and URL_SAFE != 0) kotlin.io.encoding.Base64.UrlSafe else kotlin.io.encoding.Base64.Default)
        .withPadding(if (f and NO_PADDING != 0) kotlin.io.encoding.Base64.PaddingOption.ABSENT else kotlin.io.encoding.Base64.PaddingOption.PRESENT)
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class) fun encodeToString(b: ByteArray, f: Int) = codec(f).encode(b)
    fun decode(b: ByteArray, f: Int) = decode(b.decodeToString(), f)
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class) fun decode(s: String, f: Int) =
        codec(f).withPadding(kotlin.io.encoding.Base64.PaddingOption.PRESENT_OPTIONAL).decode(s.filterNot(Char::isWhitespace))
}
