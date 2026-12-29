package okhttp3.internal.proxy

import java.net.*

object NullProxySelector : ProxySelector() {
    override fun select(uri: URI?): MutableList<Proxy> = mutableListOf(Proxy.NO_PROXY)
    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?) {}
}
