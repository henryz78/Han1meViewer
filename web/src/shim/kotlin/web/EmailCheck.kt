package web

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.yenaly.han1meviewer.logic.network.ServiceCreator
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.ResponseBody
import retrofit2.Response

/** 站点要求先验证注册邮箱才能评论：弹窗收验证码，通过后把被拒的请求重发一次。 */
object EmailCheck {
    internal class Pending(val from: Request, val result: CompletableDeferred<Boolean>)
    internal var pending by mutableStateOf<Pending?>(null)
        private set
    /** 站点限制 60 秒发一次，关掉弹窗再打开也要接着算。 */
    internal var resendAt: TimeMark? = null

    suspend fun guard(request: suspend () -> Response<ResponseBody>): Response<ResponseBody> {
        val r = request()
        if (r.code() != 403 || field(r.errorBody()?.string(), "error") != "unverified") return r
        val p = pending ?: Pending(r.raw().request, CompletableDeferred()).also { pending = it }
        val passed = try { p.result.await() } finally { if (pending === p) pending = null }
        return if (passed) request() else r
    }

    /** 返回是否成功与要显示的文字（优先用站点原话）。 */
    internal suspend fun post(path: String, vararg form: Pair<String, String>): Pair<Boolean, String?> = try {
        val from = pending!!.from
        val token = from.header("X-CSRF-TOKEN").orEmpty()
        val body = FormBody.Builder().add("_token", token).also { b -> form.forEach { b.add(it.first, it.second) } }.build()
        val r = ServiceCreator.hClient.newCall(
            Request.Builder().url(from.url.resolve(path)!!).header("X-CSRF-TOKEN", token).header("X-Requested-With", "XMLHttpRequest").header("Accept", "application/json").post(body).build(),
        ).execute()
        r.isSuccessful to (field(r.body.string(), "message") ?: if (r.isSuccessful) null else "请求失败（${r.code}），请稍后重试")
    } catch (e: CancellationException) { throw e } catch (e: Exception) { false to (e.message ?: "请求失败，请稍后重试") }

    private fun field(body: String?, name: String) = runCatching { Json.parseToJsonElement(body!!).jsonObject[name]?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }
}

@Composable
fun EmailCheckDialog() {
    val p = EmailCheck.pending ?: return
    key(p) {
        val scope = rememberCoroutineScope()
        var code by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var ok by remember { mutableStateOf(true) }
        var status by remember { mutableStateOf<String?>(null) }
        var wait by remember { mutableIntStateOf(0) }
        var tick by remember { mutableIntStateOf(0) }
        LaunchedEffect(tick) {
            while (true) {
                wait = EmailCheck.resendAt?.let { (-it.elapsedNow()).inWholeSeconds.toInt() + 1 }?.coerceAtLeast(0) ?: 0
                if (wait == 0) break
                delay(1000)
            }
        }
        fun run(block: suspend () -> Unit) { if (!busy) scope.launch { busy = true; status = null; try { block() } finally { busy = false } } }
        fun send() = run {
            val (sent, text) = EmailCheck.post("/email/send-otp")
            ok = sent; status = text ?: "验证码已发送，请查看邮箱"
            if (sent) { EmailCheck.resendAt = TimeSource.Monotonic.markNow() + 60.seconds; tick++ }
        }
        fun verify() = run {
            val (passed, text) = EmailCheck.post("/email/verify-otp", "otp" to code)
            if (passed) p.result.complete(true) else { ok = false; status = text }
        }
        AlertDialog(
            onDismissRequest = { p.result.complete(false) },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text("验证邮箱") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("站点要求先验证注册邮箱才能评论。验证码会发到你的注册邮箱，通过后会自动发出刚才的内容。")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            code, { code = it.filter { c -> c in '0'..'9' }.take(6) }, Modifier.weight(1f), label = { Text("6 位验证码") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (code.length == 6) verify() }),
                        )
                        TextButton(::send, enabled = !busy && wait == 0) { Text(if (wait > 0) "重新发送 ${wait}s" else "获取验证码") }
                    }
                    status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(::verify, enabled = !busy && code.length == 6) { Text("确认") } },
            dismissButton = { TextButton({ p.result.complete(false) }) { Text("取消") } },
        )
    }
}
