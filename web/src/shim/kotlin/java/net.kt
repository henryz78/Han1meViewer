package java.net

open class SocketException(message: String? = null) : java.io.IOException(message)
open class ConnectException(message: String? = null) : SocketException(message)
open class NoRouteToHostException(message: String? = null) : SocketException(message)
open class SocketTimeoutException(message: String? = null) : java.io.IOException(message)
open class UnknownHostException(message: String? = null) : java.io.IOException(message)

object URLDecoder {
    fun decode(s: String, charset: String): String = runCatching { dec(s) }.getOrDefault(s)
    private fun dec(s: String) = jsDecode(s)
}
private fun jsDecode(s: String): String = js("{ try { return decodeURIComponent(s.replace(/\\+/g, ' ')) } catch (e) { return s } }")

object URLEncoder { fun encode(s: String, charset: String): String = jsEncode(s) }
private fun jsEncode(s: String): String = js("encodeURIComponent(s).replace(/%20/g, '+')")

class URISyntaxException(message: String) : Exception(message)

class URI(private val raw: String) {
    private val m = Regex("^(?:([^:/?#]+):)?(?://([^/?#]*))?([^?#]*)(?:\\?([^#]*))?(?:#(.*))?$").matchEntire(raw) ?: throw URISyntaxException(raw)
    private fun g(i: Int) = m.groups[i]?.value
    val scheme get() = g(1)
    val authority get() = g(2)
    val host get() = authority?.substringAfterLast('@')?.substringBefore(':')?.ifEmpty { null }
    val port get() = authority?.substringAfterLast('@')?.substringAfter(':', "")?.toIntOrNull() ?: -1
    val path get() = g(3)
    val query get() = g(4)
    val rawQuery get() = g(4)
    val fragment get() = g(5)
    fun resolve(s: String) = URI(resolveUrl(raw, s))
    override fun toString() = raw
    companion object { fun create(s: String) = URI(s) }
}
private fun resolveUrl(base: String, s: String): String = js("new URL(s, base).href")
