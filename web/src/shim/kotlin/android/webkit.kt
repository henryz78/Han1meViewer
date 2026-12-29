package android.webkit

import android.content.Context
import android.net.Uri
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 站点禁止被嵌进 iframe，登录 / Cloudflare 验证在网页里没法像 WebView 那样内嵌完成。
 * 这里渲染一块引导面板：在新标签页打开目标网址，完成后把 Cookie 粘贴回来，交还给原有流程处理。
 */
class WebView(context: Context) : View(context) {
    val settings = WebSettings()
    var webViewClient: WebViewClient? = null
    var webChromeClient: WebChromeClient? = null
    var url: String? = null; private set
    fun loadUrl(u: String) { url = u; android.os.Handler().post { webChromeClient?.onProgressChanged(this, 100); webViewClient?.onPageFinished(this, u) } }
    fun reload() { url?.let(::loadUrl) }
    fun canGoBack() = false
    fun goBack() {}
    fun removeAllViews() {}
    fun destroy() {}
    fun evaluateJavascript(js: String, cb: (String) -> Unit) = cb(if ("userAgent" in js) web.userAgent() else "")
    /** 用户粘贴 Cookie 后调用。 */
    fun submitCookies(cookies: String) {
        val u = url ?: return
        CookieManager.getInstance().store(Uri.parse(u).host.orEmpty(), cookies)
        webViewClient?.shouldOverrideUrlLoading(this, WebResourceRequest(Uri.parse(web.homeOf(u)), isRedirect = true, isForMainFrame = true))
        webChromeClient?.onProgressChanged(this, 100)
    }
    /** 改用应用自带的账号密码登录。 */
    fun fallback() { webViewClient?.onReceivedError(this, WebResourceRequest(Uri.parse(url.orEmpty()), false, true), WebResourceError()) }
    @Composable override fun Content(modifier: Modifier) = web.WebViewPanel(this, modifier)
}
class WebSettings {
    var javaScriptEnabled = false; var domStorageEnabled = false; var userAgentString: String = ""; var mixedContentMode = 0; var javaScriptCanOpenWindowsAutomatically = false
    companion object { const val MIXED_CONTENT_ALWAYS_ALLOW = 0 }
}
open class WebViewClient {
    open fun onPageFinished(view: WebView, url: String) {}
    open fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = false
    open fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {}
}
open class WebChromeClient { open fun onProgressChanged(view: WebView?, newProgress: Int) {} }
class WebResourceRequest(val url: Uri, val isRedirect: Boolean, val isForMainFrame: Boolean)
class WebResourceError
class CookieManager private constructor() {
    private val m = HashMap<String, String>()
    internal fun store(host: String, c: String) { m[host] = c }
    fun getCookie(u: String?): String = u?.let { m[it] ?: m[Uri.parse(it).host.orEmpty()] }.orEmpty()
    fun setCookie(u: String, c: String) { store(Uri.parse(u).host ?: u, c) }
    fun removeAllCookies(cb: ((Boolean) -> Unit)?) { m.clear(); cb?.invoke(true) }
    fun setAcceptCookie(b: Boolean) {}
    fun setAcceptThirdPartyCookies(w: WebView, b: Boolean) {}
    fun flush() {}
    companion object { private val i = CookieManager(); fun getInstance() = i }
}
