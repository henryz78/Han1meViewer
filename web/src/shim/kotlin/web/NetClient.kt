package web

import java.io.IOException
import java.net.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.await
import kotlinx.serialization.json.*
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import org.khronos.webgl.toInt8Array

/** 与本地代理（web/server）通信的唯一出口。 */
internal object NetClient {
    suspend fun fetch(req: Request, headers: Headers, c: OkHttpClient.Builder, onOpen: (JsResponse) -> Unit): JsResponse {
        val proxy = (c.proxies ?: ProxySelector.getDefault())?.select(req.url.toUri())?.firstOrNull() ?: Proxy.NO_PROXY
        val viaProxy = proxy.type == Proxy.Type.HTTP || proxy.type == Proxy.Type.SOCKS
        // 系统代理由代理服务所在机器决定；走代理时目标域名交给代理解析，与 OkHttp 一致
        val ips = if (viaProxy || (proxy.type != Proxy.Type.DIRECT && systemProxy())) emptyList() else c.dns.lookup(req.url.host).map { it.hostAddress }
        val meta = buildJsonObject {
            put("method", req.method)
            put("headers", buildJsonArray { headers.forEach { (k, v) -> add(buildJsonArray { add(k); add(v) }) } })
            if (req.tag(BrowserCache::class) != null) put("cache", true)
            put("connectMs", c.connectMs); put("readMs", c.readMs)
            if (ips.isNotEmpty()) put("ips", JsonArray(ips.map(::JsonPrimitive)))
            if (proxy.type != Proxy.Type.DIRECT) put("proxy", buildJsonObject {
                put("type", proxy.type.name)
                (proxy.address as? InetSocketAddress)?.let { put("host", it.hostString); put("port", it.port) }
            })
        }
        return guard { Hweb.net.fetch(req.url.toString(), meta.toString(), req.body?.bytes()?.toInt8Array()).await<JsResponse>().also(onOpen) }
    }

    suspend fun read(r: JsResponse): ByteArray? = guard { r.read().await<Int8Array?>()?.toByteArray() }

    private suspend fun <T> guard(block: suspend () -> T): T = try { block() } catch (e: CancellationException) { throw e } catch (e: IOException) { throw e } catch (e: Throwable) { throw map(e.message.orEmpty()) }

    /** 代理的错误串形如 "dns: xxx" / "timeout: xxx"。 */
    private fun map(m: String): IOException {
        val s = m.removePrefix("Error: "); val detail = s.substringAfter(": ", s)
        return when (s.substringBefore(':')) {
            "dns" -> UnknownHostException(detail)
            "timeout" -> SocketTimeoutException(detail)
            "connect" -> ConnectException(detail)
            "ssl" -> javax.net.ssl.SSLHandshakeException(detail)
            "reset" -> SocketException(detail)
            "canceled" -> IOException("Canceled")
            else -> IOException(s)
        }
    }

    private suspend fun api(path: String): JsonObject = guard {
        val o = Json.parseToJsonElement(Hweb.net.api(path).await<JsString>().toString()).jsonObject
        o["error"]?.jsonPrimitive?.contentOrNull?.let { throw map(it) }
        o
    }
    private var hasSystemProxy: Boolean? = null
    private suspend fun systemProxy(): Boolean = hasSystemProxy ?: api("info").getValue("systemProxy").jsonPrimitive.boolean.also { hasSystemProxy = it }
    private val cache = HashMap<String, Pair<Long, Deferred<List<InetAddress>>>>()
    /** 同时发起的相同查询共用一次请求；放在 GlobalScope 里，某个调用方取消不会连累其他调用方。失败不缓存。 */
    @OptIn(DelicateCoroutinesApi::class)
    private suspend fun lookup(host: String, query: String): List<InetAddress> {
        val now = jvmshim.System.currentTimeMillis()
        cache[query]?.let { (t, l) -> if (now - t < 60_000) return l.await() }
        val l = GlobalScope.async {
            try {
                api("dns?$query").getValue("ips").jsonArray.map { InetAddress.getByAddress(host, InetAddress.getByName(it.jsonPrimitive.content).address) }
                    .ifEmpty { throw UnknownHostException(host) }
            } catch (e: Throwable) { cache.remove(query); throw e }
        }
        cache[query] = now to l
        return l.await()
    }
    suspend fun systemLookup(host: String): List<InetAddress> =
        runCatching { InetAddress.getByName(host) }.getOrNull()?.let(::listOf) ?: lookup(host, "host=${enc(host)}")
    suspend fun dohLookup(host: String, url: String, boot: List<String>, timeoutMs: Int) =
        lookup(host, "host=${enc(host)}&doh=${enc(url)}&boot=${enc(boot.joinToString(","))}&timeout=$timeoutMs")
    suspend fun reachable(ip: String, timeoutMs: Int): Boolean =
        runCatching { api("ping?ip=${enc(ip)}&timeout=$timeoutMs").getValue("ok").jsonPrimitive.boolean }.getOrElse { if (it is CancellationException) throw it; false }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}

fun resolveUrl(base: String?, s: String): String? = jsResolve(base, s)
private fun jsResolve(b: String?, s: String): String? = js("{ try { return b ? new URL(s, b).href : new URL(s).href } catch (e) { return null } }")
fun parseHttpDate(s: String): Long? = jsDate(s).takeIf { !it.isNaN() }?.toLong()
private fun jsDate(s: String): Double = js("Date.parse(s.replace(/-/g, ' '))")
fun decodeText(b: ByteArray, charset: String): String = jsDecode(b.toInt8Array(), charset)
private fun jsDecode(b: Int8Array, c: String): String = js("{ try { return new TextDecoder(c).decode(b) } catch (e) { return new TextDecoder().decode(b) } }")

/** 媒体 GET 请求的线路参数：与 ProxySelector 一致。 */
fun routeParam(url: String): String {
    val p = runCatching { ProxySelector.getDefault()?.select(URI(url))?.firstOrNull() }.getOrNull() ?: return ""
    val a = p.address as? InetSocketAddress ?: return ""
    return "&p=" + URLEncoder.encode("${p.type.name}:${a.hostString}:${a.port}", "UTF-8")
}
fun nowMs(): Double = jsNow()
private fun jsNow(): Double = js("performance.now()")

/** 请求标记：图片走 GET，交给浏览器 HTTP 缓存（对应 app 的 Coil 磁盘缓存）。 */
object BrowserCache
