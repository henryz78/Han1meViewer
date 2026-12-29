package retrofit2

import jvmshim.Class
import kotlin.reflect.KClass
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.ResponseBody

class Response<T> internal constructor(private val raw: okhttp3.Response, private val b: T?, private val e: ResponseBody?) {
    val isSuccessful get() = raw.isSuccessful
    fun code() = raw.code
    fun message() = raw.message
    fun headers() = raw.headers
    fun body(): T? = b
    fun errorBody(): ResponseBody? = e
    fun raw() = raw
    override fun toString() = raw.toString()
}

class Converter internal constructor(internal val json: Json)

class Retrofit private constructor(val baseUrl: HttpUrl, internal val client: OkHttpClient, internal val json: Json?) {
    @Suppress("UNCHECKED_CAST") fun <T : Any> create(c: Class<T>): T = (services[c.kotlin] ?: error("未登记的接口：${c.name}"))(this) as T
    class Builder {
        private var u: HttpUrl? = null; private var c = OkHttpClient(); private var j: Json? = null
        fun baseUrl(s: String) = apply { u = s.toHttpUrl().also { require(it.encodedPath.endsWith("/")) { "baseUrl must end in /: $s" } } }
        fun client(x: OkHttpClient) = apply { c = x }
        fun addConverterFactory(f: Converter) = apply { j = f.json }
        fun build() = Retrofit(u!!, c, j)
    }
    companion object {
        private val services = HashMap<KClass<*>, (Retrofit) -> Any>()
        fun <T : Any> register(c: KClass<T>, make: (Retrofit) -> T) { services[c] = make }
    }
}

/** 由 KSP 生成的 Xxx_Impl 使用。 */
class RequestFactory(private val r: Retrofit, private val method: String, private var path: String) {
    private val query = mutableListOf<String>()
    private val headers = Headers.Builder()
    private var form: FormBody.Builder? = null
    private var parts: MutableList<MultipartBody.Part>? = null
    private var body: RequestBody? = null

    fun formEncoded() { form = FormBody.Builder() }
    fun multipart() { parts = mutableListOf() }
    fun headerLine(s: String) { headers.add(s.substringBefore(':').trim(), s.substringAfter(':').trim()) }
    private fun enc(s: String) = android.net.Uri.encode(s)
    fun path(n: String, v: Any?, encoded: Boolean) { path = path.replace("{$n}", if (encoded) v.toString() else enc(requireNotNull(v) { "Path parameter \"$n\" value must not be null." }.toString())) }
    fun query(n: String, v: Any?, encoded: Boolean) { each(v) { query += if (encoded) "$n=$it" else "${enc(n)}=${enc(it)}" } }
    fun field(n: String, v: Any?, encoded: Boolean) { each(v) { form!!.add(n, it) } }
    private fun each(v: Any?, f: (String) -> Unit) { when (v) { null -> {}; is Iterable<*> -> v.forEach { if (it != null) f(it.toString()) }; else -> f(v.toString()) } }
    fun header(n: String, v: Any?) { if (v != null) headers.add(n, v.toString()) }
    fun part(n: String, v: Any?) { when (v) { null -> {}; is MultipartBody.Part -> parts!! += v; is RequestBody -> parts!! += MultipartBody.Part.createFormData(n, null, v) } }
    fun url(v: Any?) { path = v.toString() }
    fun body(v: RequestBody) { body = v }

    private suspend fun call(): okhttp3.Response {
        var u = requireNotNull(r.baseUrl.resolve(path)) { "Malformed URL. Base: ${r.baseUrl}, Relative: $path" }.toString()
        if (query.isNotEmpty()) u += (if ('?' in u) "&" else "?") + query.joinToString("&")
        val b = body ?: form?.build() ?: parts?.let { MultipartBody(it) } ?: if (method in setOf("POST", "PUT", "PATCH")) with(RequestBody) { ByteArray(0).toRequestBody() } else null
        return r.client.newCall(Request.Builder().url(u).method(method, b).headers(headers.build()).build()).execute()
    }
    suspend fun executeRaw(streaming: Boolean): Response<ResponseBody> = call().let { if (it.isSuccessful) Response(it, it.body, null) else Response(it, null, it.body) }
    suspend fun <T> execute(s: DeserializationStrategy<T>): Response<T> = call().let { if (it.isSuccessful) Response(it, r.json!!.decodeFromString(s, it.body.string()), null) else Response(it, null, it.body) }
}
