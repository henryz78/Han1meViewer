package coil3.network.okhttp

import coil3.network.*
import coil3.request.Options
import okhttp3.Call
import okhttp3.Request
import okio.Buffer

/** coil-network-okhttp 只有 JVM 版，这里用 OkHttp 垫片实现同一个工厂。 */
@OptIn(coil3.annotation.ExperimentalCoilApi::class, coil3.annotation.InternalCoilApi::class)
fun OkHttpNetworkFetcherFactory(callFactory: () -> Call.Factory, cacheStrategy: () -> CacheStrategy = { CacheStrategy.DEFAULT }): NetworkFetcher.Factory =
    NetworkFetcher.Factory(networkClient = { Client(callFactory()) }, cacheStrategy = cacheStrategy)

@OptIn(coil3.annotation.ExperimentalCoilApi::class)
private class Client(private val calls: Call.Factory) : NetworkClient {
    override suspend fun <T> executeRequest(request: NetworkRequest, block: suspend (NetworkResponse) -> T): T {
        val b = Request.Builder().url(request.url).method(request.method, null).tag(web.BrowserCache::class, web.BrowserCache)
        request.headers.asMap().forEach { e -> e.value.forEach { b.addHeader(e.key, it) } }
        val r = calls.newCall(b.build()).execute()
        val headers = NetworkHeaders.Builder().apply { r.headers.forEach { h -> add(h.first, h.second) } }.build()
        val body = Buffer()
        while (true) body.write(r.body.nextChunk() ?: break)
        return block(NetworkResponse(r.code, headers = headers, body = NetworkResponseBody(body), delegate = r) )
    }
}
