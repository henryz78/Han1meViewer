package okhttp3.dnsoverhttps

import java.net.InetAddress
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/** 查询由代理服务执行（浏览器无法指定引导 IP）。 */
class DnsOverHttps private constructor(private val b: Builder) : Dns {
    override suspend fun lookup(hostname: String): List<InetAddress> = web.NetClient.dohLookup(hostname, b.url!!.toString(), b.boot.map { it.hostAddress }, b.client?.b?.connectMs ?: 10_000)
    class Builder {
        internal var client: OkHttpClient? = null; internal var url: HttpUrl? = null; internal var boot: List<InetAddress> = emptyList()
        fun client(c: OkHttpClient) = apply { client = c }
        fun url(u: HttpUrl) = apply { url = u }
        fun includeIPv6(b: Boolean) = this
        fun post(b: Boolean) = this
        fun resolvePrivateAddresses(b: Boolean) = this
        fun resolvePublicAddresses(b: Boolean) = this
        fun bootstrapDnsHosts(l: List<InetAddress>) = apply { boot = l }
        fun build() = DnsOverHttps(this)
    }
}
