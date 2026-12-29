package okhttp3

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import web.NetClient

class HttpUrl private constructor(private val href: String) {
    private val u = URI(href)
    val scheme: String get() = u.scheme!!
    val host: String get() = u.authority.orEmpty().substringAfterLast('@').let { if (it.startsWith("[")) it.substringAfter('[').substringBefore(']') else it.substringBefore(':') }
    val port: Int get() = u.authority.orEmpty().substringAfterLast(']').substringAfterLast(':', "").toIntOrNull() ?: if (scheme == "https") 443 else 80
    val encodedPath: String get() = u.path!!.ifEmpty { "/" }
    val pathSegments get() = encodedPath.drop(1).split('/')
    val encodedQuery: String? get() = u.rawQuery
    val query get() = u.rawQuery?.let { URLDecoder.decode(it, "UTF-8") }
    fun queryParameter(k: String) = u.rawQuery?.split('&')?.firstOrNull { it.substringBefore('=') == k }?.let { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
    fun resolve(link: String): HttpUrl? = parse(web.resolveUrl(href, link))
    fun toUri() = u
    override fun toString() = href
    override fun equals(other: Any?) = other is HttpUrl && other.href == href
    override fun hashCode() = href.hashCode()
    companion object {
        private fun parse(s: String?): HttpUrl? = s?.takeIf { it.startsWith("http:", true) || it.startsWith("https:", true) }?.let { web.resolveUrl(null, it) }?.let(::HttpUrl)
        fun String.toHttpUrlOrNull() = parse(this)
        fun String.toHttpUrl() = parse(this) ?: throw IllegalArgumentException("Expected URL scheme 'http' or 'https' but was: $this")
    }
}

class MediaType private constructor(private val s: String) {
    val type = s.substringBefore('/').trim().lowercase()
    val subtype = s.substringAfter('/').substringBefore(';').trim().lowercase()
    override fun toString() = s
    override fun equals(other: Any?) = other is MediaType && other.s == s
    override fun hashCode() = s.hashCode()
    companion object {
        private val RE = Regex("[a-zA-Z0-9-!#$%&'*+.^_`{|}~]+/[a-zA-Z0-9-!#$%&'*+.^_`{|}~]+.*")
        fun String.toMediaTypeOrNull() = if (RE.matches(this)) MediaType(this) else null
        fun String.toMediaType() = toMediaTypeOrNull() ?: throw IllegalArgumentException("No subtype found for: \"$this\"")
    }
}

class Headers internal constructor(internal val l: List<Pair<String, String>>) : Iterable<Pair<String, String>> {
    val size get() = l.size
    operator fun get(n: String) = l.lastOrNull { it.first.equals(n, true) }?.second
    fun values(n: String) = l.filter { it.first.equals(n, true) }.map { it.second }
    fun names() = l.map { it.first }.toSet()
    override fun iterator() = l.iterator()
    fun newBuilder() = Builder().also { it.l += l }
    override fun toString() = l.joinToString("") { "${it.first}: ${it.second}\n" }
    class Builder {
        internal val l = mutableListOf<Pair<String, String>>()
        fun add(n: String, v: String) = apply { l += n to v }
        fun set(n: String, v: String) = apply { removeAll(n); add(n, v) }
        fun removeAll(n: String) = apply { l.removeAll { it.first.equals(n, true) } }
        fun build() = Headers(l.toList())
    }
}

abstract class RequestBody {
    abstract fun contentType(): MediaType?
    internal abstract fun bytes(): ByteArray
    fun contentLength() = bytes().size.toLong()
    companion object {
        private fun of(t: MediaType?, b: () -> ByteArray) = object : RequestBody() { override fun contentType() = t; override fun bytes() = b() }
        fun String.toRequestBody(t: MediaType? = null) = encodeToByteArray().let { b -> of(t) { b } }
        fun ByteArray.toRequestBody(t: MediaType? = null) = of(t) { this }
        fun File.asRequestBody(t: MediaType? = null) = of(t) { readBytes() }
    }
}
class FormBody internal constructor(private val f: List<Pair<String, String>>) : RequestBody() {
    override fun contentType() = with(MediaType) { "application/x-www-form-urlencoded".toMediaType() }
    override fun bytes() = f.joinToString("&") { URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8") }.encodeToByteArray()
    class Builder { private val f = mutableListOf<Pair<String, String>>(); fun add(k: String, v: String) = apply { f += k to v }; fun build() = FormBody(f) }
}
class MultipartBody internal constructor(private val parts: List<Part>) : RequestBody() {
    private val boundary = java.util.UUID.randomUUID().toString()
    override fun contentType() = with(MediaType) { "multipart/form-data; boundary=$boundary".toMediaType() }
    override fun bytes(): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        fun w(s: String) = o.write(s.encodeToByteArray())
        parts.forEach { p ->
            val b = p.body.bytes()
            w("--$boundary\r\nContent-Disposition: form-data; name=${q(p.name)}${p.filename?.let { "; filename=${q(it)}" }.orEmpty()}\r\n")
            p.body.contentType()?.let { w("Content-Type: $it\r\n") }
            w("Content-Length: ${b.size}\r\n\r\n"); o.write(b); w("\r\n")
        }
        w("--$boundary--\r\n")
        return o.toByteArray()
    }
    private fun q(s: String) = "\"" + s.replace("\n", "%0A").replace("\r", "%0D").replace("\"", "%22") + "\""
    class Part internal constructor(val name: String, val filename: String?, val body: RequestBody) {
        companion object {
            fun createFormData(n: String, f: String?, b: RequestBody) = Part(n, f, b)
            fun createFormData(n: String, v: String) = Part(n, null, with(RequestBody) { v.toRequestBody() })
        }
    }
}

class Request internal constructor(val url: HttpUrl, val method: String, val headers: Headers, val body: RequestBody?, private val tags: Map<kotlin.reflect.KClass<*>, Any> = emptyMap()) {
    fun tag(c: kotlin.reflect.KClass<*>) = tags[c]
    fun header(n: String) = headers[n]
    fun newBuilder() = Builder().also { it.url = url; it.method = method; it.h = headers.newBuilder(); it.body = body; it.tags += tags }
    class Builder {
        internal var url: HttpUrl? = null; internal var method = "GET"; internal var h = Headers.Builder(); internal var body: RequestBody? = null; internal val tags = HashMap<kotlin.reflect.KClass<*>, Any>()
        fun tag(c: kotlin.reflect.KClass<*>, v: Any) = apply { tags[c] = v }
        fun url(u: String) = apply { url = with(HttpUrl) { u.toHttpUrl() } }
        fun url(u: HttpUrl) = apply { url = u }
        fun header(n: String, v: String) = apply { h.set(n, v) }
        fun addHeader(n: String, v: String) = apply { h.add(n, v) }
        fun removeHeader(n: String) = apply { h.removeAll(n) }
        fun headers(x: Headers) = apply { h = x.newBuilder() }
        fun get() = method("GET", null)
        fun head() = method("HEAD", null)
        fun post(b: RequestBody) = method("POST", b)
        fun method(m: String, b: RequestBody?) = apply { method = m; body = b }
        fun build() = Request(url!!, method, h.build(), body, tags.toMap())
    }
}

/** 下载等流式响应只能挂起着读；其余响应在返回前已整体读完，因此 string() 可同步调用。 */
abstract class ResponseBody : java.io.Closeable {
    abstract fun contentType(): MediaType?
    abstract fun contentLength(): Long
    /** 下一块数据，null 表示读完。 */
    abstract suspend fun nextChunk(): ByteArray?
    /** 已全部在内存里的内容；流式响应为 null。 */
    open val buffered: ByteArray? get() = null
    fun bytes(): ByteArray = buffered ?: throw IOException("流式响应请使用 byteStream()")
    fun string(): String = contentType()?.toString()?.substringAfter("charset=", "")?.substringBefore(';')?.trim('"', ' ')?.takeIf { it.isNotEmpty() && !it.equals("utf-8", true) }
        ?.let { web.decodeText(bytes(), it) } ?: bytes().decodeToString()
    fun byteStream(): InputStream = BodyStream(this)
    override fun close() {}
    companion object {
        fun ByteArray.toResponseBody(t: MediaType? = null): ResponseBody = MemoryBody(t, this)
        fun String.toResponseBody(t: MediaType? = null): ResponseBody = MemoryBody(t, encodeToByteArray())
    }
}
internal class MemoryBody(private val t: MediaType?, private val b: ByteArray) : ResponseBody() {
    private var read = false
    override fun contentType() = t
    override fun contentLength() = b.size.toLong()
    override val buffered get() = b
    override suspend fun nextChunk() = if (read) null else b.also { read = true }
}
class BodyStream internal constructor(private val body: ResponseBody) : InputStream(), java.io.SuspendInput {
    private var cur: ByteArray? = body.buffered; private var pos = 0
    private fun take(b: ByteArray, off: Int, len: Int): Int { val c = cur ?: return 0; val n = minOf(len, c.size - pos); c.copyInto(b, off, pos, pos + n); pos += n; return n }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (body.buffered == null) throw IOException("流式响应请使用 readSuspend()")
        return if (pos >= cur!!.size) -1 else take(b, off, len)
    }
    override suspend fun readChunk(b: ByteArray): Int {
        web.Vfs.backpressure()
        while (cur == null || pos >= cur!!.size) { if (body.buffered != null) return -1; cur = body.nextChunk() ?: return -1; pos = 0 }
        return take(b, 0, b.size)
    }
    override fun close() = body.close()
}

class Response internal constructor(val request: Request, val code: Int, val message: String, val headers: Headers, val body: ResponseBody) : java.io.Closeable {
    val isSuccessful get() = code in 200..299
    fun header(n: String, d: String? = null) = headers[n] ?: d
    fun headers(n: String) = headers.values(n)
    fun newBuilder() = Builder(this)
    override fun close() = body.close()
    override fun toString() = "Response{code=$code, message=$message, url=${request.url}}"
    class Builder internal constructor(private val r: Response) { private var b = r.body; fun body(x: ResponseBody) = apply { b = x }; fun build() = Response(r.request, r.code, r.message, r.headers, b) }
}

fun interface Interceptor {
    suspend fun intercept(chain: Chain): Response
    interface Chain { fun request(): Request; suspend fun proceed(request: Request): Response; fun call(): Call }
}
interface Callback { fun onFailure(call: Call, e: IOException); fun onResponse(call: Call, response: Response) }
interface Call {
    fun request(): Request
    suspend fun execute(): Response
    fun enqueue(cb: Callback)
    fun cancel()
    fun isCanceled(): Boolean
    fun interface Factory { fun newCall(request: Request): Call }
}

class Cookie internal constructor(
    val name: String, val value: String, val expiresAt: Long, val domain: String, val path: String, val secure: Boolean, val httpOnly: Boolean, val hostOnly: Boolean,
) {
    fun matches(url: HttpUrl): Boolean {
        val h = url.host
        if (!(if (hostOnly) h == domain else h == domain || h.endsWith(".$domain"))) return false
        val p = url.encodedPath
        if (!(p == path || p.startsWith(path) && (path.endsWith("/") || p[path.length] == '/'))) return false
        return !secure || url.scheme == "https"
    }
    override fun toString() = "$name=$value"
    class Builder {
        private var n = ""; private var v = ""; private var d = ""; private var p = "/"; private var e = Long.MAX_VALUE; private var ho = false
        fun name(x: String) = apply { require(x.trim() == x); n = x }
        fun value(x: String) = apply { require(x.trim() == x); v = x }
        fun domain(x: String) = apply { d = x.lowercase() }
        fun hostOnlyDomain(x: String) = apply { d = x.lowercase(); ho = true }
        fun path(x: String) = apply { require(x.startsWith("/")); p = x }
        fun expiresAt(x: Long) = apply { e = x }
        fun build(): Cookie { require(n.isNotEmpty() && d.isNotEmpty()); return Cookie(n, v, e, d, p, false, false, ho) }
    }
    companion object {
        fun parse(url: HttpUrl, s: String): Cookie? {
            val parts = s.split(';')
            val name = parts[0].substringBefore('=', "").trim().ifEmpty { return null }
            val value = parts[0].substringAfter('=').trim()
            var exp = Long.MAX_VALUE; var maxAge: Long? = null; var dom: String? = null; var path: String? = null; var sec = false; var http = false
            parts.drop(1).forEach { a ->
                val v = a.substringAfter('=', "").trim()
                when (a.substringBefore('=').trim().lowercase()) {
                    "expires" -> web.parseHttpDate(v)?.let { exp = it }
                    "max-age" -> maxAge = v.toLongOrNull()
                    "domain" -> dom = v.removePrefix(".").lowercase()
                    "path" -> path = v
                    "secure" -> sec = true
                    "httponly" -> http = true
                }
            }
            maxAge?.let { exp = if (it <= 0) 0 else jvmshim.System.currentTimeMillis() + it * 1000 }
            val d = dom?.also { if (url.host != it && !url.host.endsWith(".$it")) return null }
            return Cookie(name, value, exp, d ?: url.host, path?.takeIf { it.startsWith("/") } ?: url.encodedPath.substringBeforeLast('/').ifEmpty { "/" }, sec, http, d == null)
        }
    }
}
interface CookieJar {
    fun loadForRequest(url: HttpUrl): List<Cookie>
    fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>)
    companion object { val NO_COOKIES = object : CookieJar { override fun loadForRequest(url: HttpUrl) = emptyList<Cookie>(); override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {} } }
}

fun interface Dns {
    suspend fun lookup(hostname: String): List<InetAddress>
    companion object { val SYSTEM = Dns { NetClient.systemLookup(it) } }
}
enum class Protocol { HTTP_1_1, HTTP_2 }
/** HTTP 缓存交给浏览器 / 代理，接口仅为兼容。 */
class Cache(directory: File, maxSize: Long) { fun evictAll() {}; fun size() = 0L }

class OkHttpClient internal constructor(internal val b: Builder) : Call.Factory {
    constructor() : this(Builder())
    val dns get() = b.dns
    val interceptors: List<Interceptor> get() = b.interceptors
    fun newBuilder() = Builder().also { it.interceptors += b.interceptors; it.dns = b.dns; it.connectMs = b.connectMs; it.readMs = b.readMs; it.jar = b.jar; it.proxies = b.proxies; it.follow = b.follow }
    override fun newCall(request: Request): Call = RealCall(b, request)
    class Builder {
        internal val interceptors = mutableListOf<Interceptor>(); internal var dns: Dns = Dns.SYSTEM; internal var connectMs = 10_000; internal var readMs = 10_000
        internal var jar: CookieJar = CookieJar.NO_COOKIES; internal var proxies: ProxySelector? = null; internal var follow = true
        private fun ms(t: Long, u: TimeUnit) = u.toMillis(t).toInt()
        fun connectTimeout(t: Long, u: TimeUnit) = apply { connectMs = ms(t, u) }
        fun readTimeout(t: Long, u: TimeUnit) = apply { readMs = ms(t, u) }
        fun writeTimeout(t: Long, u: TimeUnit) = this
        fun callTimeout(t: Long, u: TimeUnit) = this
        fun addInterceptor(i: Interceptor) = apply { interceptors += i }
        fun cookieJar(j: CookieJar) = apply { jar = j }
        fun proxySelector(p: ProxySelector) = apply { proxies = p }
        fun dns(d: Dns) = apply { dns = d }
        fun protocols(p: List<Protocol>) = this
        fun cache(c: Cache?) = this
        fun followRedirects(f: Boolean) = apply { follow = f }
        fun build() = OkHttpClient(this)
    }
}

/** 拦截器链、Cookie、重定向都在客户端按 OkHttp 语义实现；每一跳由同源代理原样转发。 */
private class RealCall(private val c: OkHttpClient.Builder, private val original: Request) : Call {
    private var canceled = false
    private var job: Job? = null
    private val live = mutableListOf<web.JsResponse>()
    override fun request() = original
    override fun isCanceled() = canceled
    override fun cancel() { if (!canceled) { canceled = true; live.forEach { it.cancel() }; job?.cancel(CancellationException("Canceled")) } }

    override suspend fun execute(): Response = chain(0).proceed(original)

    @OptIn(DelicateCoroutinesApi::class)
    override fun enqueue(cb: Callback) {
        job = GlobalScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val r = try { execute() } catch (e: CancellationException) { return@launch cb.onFailure(this@RealCall, IOException("Canceled")) }
            catch (e: IOException) { return@launch cb.onFailure(this@RealCall, if (canceled) IOException("Canceled") else e) }
            catch (e: Throwable) { return@launch cb.onFailure(this@RealCall, IOException(e.message, e)) }
            if (canceled) { r.close(); cb.onFailure(this@RealCall, IOException("Canceled")) } else cb.onResponse(this@RealCall, r)
        }
    }

    private fun chain(i: Int, req: Request = original): Interceptor.Chain = object : Interceptor.Chain {
        override fun request() = req
        override fun call() = this@RealCall
        override suspend fun proceed(request: Request): Response = c.interceptors.getOrNull(i)?.intercept(chain(i + 1, request)) ?: follow(request)
    }

    private suspend fun follow(first: Request): Response {
        var req = first
        for (hop in 0..20) {
            val r = hop(req)
            val loc = r.header("Location")
            if (!c.follow || r.code !in intArrayOf(300, 301, 302, 303, 307, 308) || loc == null) return r
            val next = req.url.resolve(loc) ?: return r
            r.close()
            val nb = req.newBuilder().url(next)
            if (req.method != "GET" && req.method != "HEAD" && r.code !in intArrayOf(307, 308)) { nb.method("GET", null).removeHeader("Content-Type").removeHeader("Content-Length").removeHeader("Transfer-Encoding") }
            if (next.host != req.url.host || next.port != req.url.port || next.scheme != req.url.scheme) nb.removeHeader("Authorization")
            req = nb.build()
        }
        throw ProtocolException("Too many follow-up requests: 21")
    }

    private suspend fun hop(req: Request): Response {
        val h = req.headers.newBuilder()
        req.body?.contentType()?.let { h.set("Content-Type", it.toString()) }
        if (req.headers["Cookie"] == null) c.jar.loadForRequest(req.url).takeIf { it.isNotEmpty() }?.let { l -> h.set("Cookie", l.joinToString("; ") { "${it.name}=${it.value}" }) }
        val js = NetClient.fetch(req, h.build(), c) { live += it }
        val hs = Headers(js.headers.let { a -> List(a.length / 2) { a[it * 2].toString() to a[it * 2 + 1].toString() } })
        hs.values("Set-Cookie").mapNotNull { Cookie.parse(req.url, it) }.takeIf { it.isNotEmpty() }?.let { c.jar.saveFromResponse(req.url, it) }
        val type = hs["Content-Type"]?.let { with(MediaType) { it.toMediaTypeOrNull() } }
        val len = hs["Content-Length"]?.toLongOrNull() ?: -1L
        val stream = NetBody(type, len, js) { canceled }
        val body = if (len > STREAM_FROM) stream else MemoryBody(type, stream.readAll())
        return Response(req, js.status, js.message, hs, body)
    }
    private companion object { const val STREAM_FROM = 4L * 1024 * 1024 }
}

private class NetBody(private val t: MediaType?, private val len: Long, private val js: web.JsResponse, private val canceled: () -> Boolean) : ResponseBody() {
    override fun contentType() = t
    override fun contentLength() = len
    override suspend fun nextChunk(): ByteArray? = if (canceled()) throw IOException("Canceled") else NetClient.read(js)
    suspend fun readAll(): ByteArray {
        val parts = mutableListOf<ByteArray>()
        while (true) parts += nextChunk() ?: break
        if (parts.size == 1) return parts[0]
        val out = ByteArray(parts.sumOf { it.size }); var p = 0
        parts.forEach { it.copyInto(out, p); p += it.size }
        return out
    }
    override fun close() = js.cancel()
}

class ProtocolException(m: String) : IOException(m)
