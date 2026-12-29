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
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(24.dp).padding(bottom = 88.dp), Arrangement.spacedBy(16.dp)) {
            Text(if (login) "登录 $url" else "完成 Cloudflare 验证", style = MaterialTheme.typography.titleLarge)
            Text("站点不允许嵌入网页，请分两步完成：", style = MaterialTheme.typography.bodyMedium)
            Text("1. 在新标签页打开站点并${if (login) "登录" else "通过人机验证"}（请使用当前这个浏览器）。", style = MaterialTheme.typography.bodyMedium)
            Button({ Hweb.ui.openTab(url) }) { Text("打开站点") }
            Text(
                "2. 在站点页面按 F12 →「应用 / Application」→ Cookie，选中全部行复制后粘贴到下面；" +
                    "也可以粘贴请求头里的 Cookie 字符串，或 Cookie-Editor 等扩展导出的 JSON。", style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(text, { text = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Cookie") }, minLines = 3, maxLines = 8, isError = error != null, supportingText = error?.let { { Text(it) } })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({
                    val c = parseCookies(text)
                    val need = if (login) "hanime1_session" else "cf_clearance"
                    if (c.keys.none { it == need }) error = "没有找到 $need" else view.submitCookies(c.entries.joinToString("; ") { "${it.key}=${it.value}" })
                }, enabled = text.isNotBlank()) { Text("完成") }
                if (login) OutlinedButton(view::fallback) { Text("改用账号密码登录") }
            }
        }
    }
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
