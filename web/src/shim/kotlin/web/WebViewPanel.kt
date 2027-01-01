package web

import android.webkit.WebView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.*

/** 登录 / Cloudflare 验证的引导面板，见 [WebView]。 */
@Composable
fun WebViewPanel(view: WebView, modifier: Modifier) {
    val url = view.url.orEmpty()
    val login = "/login" in url
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Box(modifier.verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        // 验证页的内容会铺到顶栏和底部提示卡片下面，要自己让开
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(24.dp).padding(top = if (login) 0.dp else 64.dp, bottom = if (login) 88.dp else 160.dp), Arrangement.spacedBy(16.dp)) {
            if (login) Text("登录 $url", style = MaterialTheme.typography.titleLarge)
            Step(
                if (login) "1. 打开登录页，填写账号密码，勾选「我是人類」并登录。" else "1. 打开站点并通过人机验证。",
                if (login) "这个勾选只能在站点自己的页面上完成，所以不能在这里直接填账号密码。" else "请使用当前这个浏览器，网络或代理也要和这里一致。",
            )
            Button({ Hweb.ui.openTab(url) }) { Text(if (login) "打开登录页" else "打开站点") }
            Step(
                "2. ${if (login) "登录后" else "通过后"}在站点页面按 F12 →「网络 / Network」，刷新页面，点列表最上面一条，在「请求标头 / Request Headers」里复制 Cookie 后面的整段内容。",
                "手机浏览器没有 F12，可以用 Cookie-Editor 等扩展导出 JSON" + if (login) "，或者在电脑上复制后发到手机。" else "。",
            )
            Step(
                "3. 粘贴到下面，点「完成」。",
                if (login) "之后不要在站点页面退出登录，否则这里也会失效。Cookie 等同于登录凭证，不要发给别人。" else "验证会过期，过期后需要重新做一次。",
            )
            OutlinedTextField(text, { text = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Cookie") }, minLines = 3, maxLines = 8, isError = error != null, supportingText = error?.let { { Text(it) } })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({
                    val c = parseCookies(text)
                    val need = if (login) "hanime1_session" else "cf_clearance"
                    if (c.keys.none { it == need }) error = "没有找到 $need，请确认${if (login) "已经登录" else "已经通过验证"}，并复制了完整的 Cookie" else view.submitCookies(c.entries.joinToString("; ") { "${it.key}=${it.value}" })
                }, enabled = text.isNotBlank()) { Text("完成") }
            }
        }
    }
}

@Composable
private fun Step(text: String, note: String) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** 支持 Cookie 请求头、开发者工具表格（制表符分隔）、扩展导出的 JSON、Netscape cookies.txt。 */
internal fun parseCookies(raw: String): Map<String, String> {
    val s = raw.trim()
    if (s.startsWith("[") || s.startsWith("{")) runCatching {
        val e = Json.parseToJsonElement(s)
        val a = e as? JsonArray ?: (e as JsonObject)["cookies"] as? JsonArray
        return a!!.associate { it.jsonObject.getValue("name").jsonPrimitive.content to it.jsonObject.getValue("value").jsonPrimitive.content }
    }
    if ('\t' in s) return s.lines().filter { '\t' in it && !it.startsWith("# ") }.associate { l ->
        val f = l.split('\t')
        if (f.size == 7 && f[1] in listOf("TRUE", "FALSE")) f[5] to f[6] else f[0].trim() to f[1].trim()
    }
    return s.removePrefix("Cookie:").removePrefix("cookie:").split(';', '\n').mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it).trim() to p.substring(it + 1).trim() } }.toMap()
}
