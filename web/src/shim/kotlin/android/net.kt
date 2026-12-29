package android.net

class Uri private constructor(private val raw: String) {
    private val m = Regex("^(?:([^:/?#]+):)?(?://([^/?#]*))?([^?#]*)(?:\\?([^#]*))?(?:#(.*))?$").matchEntire(raw)!!
    private fun g(i: Int) = m.groups[i]?.value
    val scheme get() = g(1)
    val authority get() = g(2)
    val encodedAuthority get() = g(2)
    val host get() = authority?.substringAfterLast('@')?.substringBefore(':')
    val port get() = authority?.substringAfter(':', "")?.toIntOrNull() ?: -1
    val path: String? get() = g(3)?.let(::dec)
    val encodedPath get() = g(3)
    val query get() = g(4)?.let(::dec)
    val encodedQuery get() = g(4)
    val fragment get() = g(5)
    val pathSegments get() = g(3).orEmpty().split('/').filter { it.isNotEmpty() }.map(::dec)
    val lastPathSegment get() = pathSegments.lastOrNull()
    private val params get() = g(4).orEmpty().split('&').filter { it.isNotEmpty() }.map { dec(it.substringBefore('=')) to dec(it.substringAfter('=', "").replace('+', ' ')) }
    val queryParameterNames get() = params.map { it.first }.toSet()
    fun getQueryParameter(k: String) = params.firstOrNull { it.first == k }?.second
    fun getQueryParameters(k: String) = params.filter { it.first == k }.map { it.second }
    fun getBooleanQueryParameter(k: String, d: Boolean) = getQueryParameter(k)?.let { it != "false" && it != "0" } ?: d
    fun buildUpon() = Builder(raw)
    override fun toString() = raw
    override fun equals(other: Any?) = other is Uri && other.raw == raw
    override fun hashCode() = raw.hashCode()
    class Builder(private var s: String = "") {
        fun scheme(v: String) = apply { s = "$v://" }
        fun authority(v: String) = apply { s += v }
        fun appendPath(p: String) = apply { s = s.trimEnd('/') + "/" + encode(p) }
        fun appendQueryParameter(k: String, v: String) = apply { s += (if ('?' in s) "&" else "?") + encode(k) + "=" + encode(v) }
        fun clearQuery() = apply { s = s.substringBefore('?') }
        fun build() = Uri(s)
    }
    companion object {
        val EMPTY = Uri("")
        fun parse(s: String) = Uri(s)
        fun fromFile(f: java.io.File) = Uri("file://" + f.absolutePath.split('/').joinToString("/") { encode(it) })
        fun encode(s: String): String = jsEnc(s)
        fun decode(s: String): String = dec(s)
        private fun dec(s: String): String = jsDec(s)
    }
}
private fun jsEnc(s: String): String = js("encodeURIComponent(s)")
private fun jsDec(s: String): String = js("{ try { return decodeURIComponent(s) } catch (e) { return s } }")

class Network
/** 只有浏览器明确报告蜂窝网络时才算「非 Wi-Fi」。 */
class NetworkCapabilities {
    fun hasTransport(t: Int) = when (t) { TRANSPORT_CELLULAR -> connectionType() == "cellular"; TRANSPORT_WIFI -> connectionType() != "cellular"; else -> false }
    fun hasCapability(c: Int) = online()
    companion object { const val TRANSPORT_CELLULAR = 0; const val TRANSPORT_WIFI = 1; const val TRANSPORT_ETHERNET = 3; const val TRANSPORT_VPN = 4; const val NET_CAPABILITY_INTERNET = 12; const val NET_CAPABILITY_VALIDATED = 16 }
}
class ConnectivityManager { val activeNetwork: Network? get() = if (online()) Network() else null; fun getNetworkCapabilities(n: Network?): NetworkCapabilities? = n?.let { NetworkCapabilities() } }
private fun online(): Boolean = js("navigator.onLine !== false")
private fun connectionType(): String = js("(navigator.connection && navigator.connection.type) || ''")
