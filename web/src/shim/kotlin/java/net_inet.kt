package java.net

class InetAddress private constructor(private val host: String?, val address: ByteArray) {
    val hostAddress: String get() = if (address.size == 4) address.joinToString(".") { (it.toInt() and 255).toString() }
        else (0 until 8).joinToString(":") { (((address[it * 2].toInt() and 255) shl 8) or (address[it * 2 + 1].toInt() and 255)).toString(16) }
    val hostName get() = host ?: hostAddress
    /** 由代理服务探测。 */
    suspend fun isReachable(timeout: Int): Boolean = web.NetClient.reachable(hostAddress, timeout)
    override fun toString() = "${host.orEmpty()}/$hostAddress"
    override fun equals(other: Any?) = other is InetAddress && other.address.contentEquals(address)
    override fun hashCode() = address.contentHashCode()
    companion object {
        fun getByAddress(host: String?, a: ByteArray) = InetAddress(host, a)
        /** 仅支持字面 IP；域名解析请走 Dns。 */
        fun getByName(s: String): InetAddress = InetAddress(null, v4(s) ?: v6(s.removeSurrounding("[", "]")) ?: throw UnknownHostException(s))
        private fun v4(s: String): ByteArray? = s.split('.').takeIf { it.size == 4 }?.map { p -> p.toIntOrNull()?.takeIf { it in 0..255 && p.length <= 3 } ?: return null }?.let { l -> ByteArray(4) { l[it].toByte() } }
        private fun v6(s: String): ByteArray? {
            if (':' !in s || s.split("::").size > 2) return null
            fun groups(x: String): List<Int>? = if (x.isEmpty()) emptyList() else x.split(':').flatMap { g ->
                if ('.' in g) { val b = v4(g) ?: return null; listOf(((b[0].toInt() and 255) shl 8) or (b[1].toInt() and 255), ((b[2].toInt() and 255) shl 8) or (b[3].toInt() and 255)) }
                else listOf(g.toIntOrNull(16)?.takeIf { it in 0..0xffff && g.length <= 4 } ?: return null)
            }
            val all = if ("::" in s) {
                val a = groups(s.substringBefore("::")) ?: return null; val b = groups(s.substringAfter("::")) ?: return null
                if (a.size + b.size > 7) return null
                a + List(8 - a.size - b.size) { 0 } + b
            } else groups(s)?.takeIf { it.size == 8 } ?: return null
            return ByteArray(16) { (all[it / 2] shr (if (it % 2 == 0) 8 else 0)).toByte() }
        }
    }
}
abstract class SocketAddress
class InetSocketAddress(val address: InetAddress, val port: Int) : SocketAddress() { val hostString get() = address.hostAddress }
class Proxy(val type: Type, val address: SocketAddress?) {
    enum class Type { DIRECT, HTTP, SOCKS, /** 交给代理服务按其环境变量（HTTPS_PROXY 等）决定 */ SYSTEM }
    fun type() = type
    companion object { val NO_PROXY = Proxy(Type.DIRECT, null) }
}
abstract class ProxySelector {
    abstract fun select(uri: URI?): MutableList<Proxy>
    abstract fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?)
    companion object {
        private var d: ProxySelector? = object : ProxySelector() {
            override fun select(uri: URI?) = mutableListOf(Proxy(Proxy.Type.SYSTEM, null))
            override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?) {}
        }
        fun getDefault() = d
        fun setDefault(p: ProxySelector?) { d = p }
    }
}
