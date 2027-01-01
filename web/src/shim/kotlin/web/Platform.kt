package web

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.reflect.KClass
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.js.Promise
import org.w3c.files.File as JsFile

lateinit var application: android.app.Application
fun appContext(): Context = application.applicationContext

fun toast(m: String) = com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts.show(m, level = com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts.ToastLevel.WARNING)
fun userAgent(): String = window.navigator.userAgent
fun homeOf(u: String) = Uri.parse(u).let { "${it.scheme}://${it.authority}/" }
fun vfsUri(path: String): Uri = Uri.parse("content://vfs" + path.split('/').joinToString("/") { Uri.encode(it) })
fun mimeOf(name: String) = when (name.substringAfterLast('.').lowercase()) {
    "mp4", "m4v" -> "video/mp4"; "webm" -> "video/webm"; "mkv" -> "video/x-matroska"; "mov" -> "video/quicktime"; "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "webp" -> "image/webp"; "gif" -> "image/gif"
    "json" -> "application/json"; "txt" -> "text/plain"; "ics" -> "text/calendar"; "apk" -> "application/vnd.android.package-archive"; else -> "application/octet-stream"
}
fun vibrate(ms: Int) = Hweb.ui.vibrate(ms)
fun setPageBackground(argb: Int) = Hweb.ui.background("#" + (argb and 0xffffff).toString(16).padStart(6, '0'))

object Services {
    private val byName by lazy { mapOf<String, Any>(
        Context.CLIPBOARD_SERVICE to android.content.ClipboardManager(), Context.KEYGUARD_SERVICE to android.app.KeyguardManager(), Context.APP_OPS_SERVICE to android.app.AppOpsManager(),
        Context.AUDIO_SERVICE to android.media.AudioManager(), Context.ACTIVITY_SERVICE to android.app.ActivityManager(), Context.CONNECTIVITY_SERVICE to android.net.ConnectivityManager(),
    ) }
    fun get(n: String): Any? = byName[n]
    fun get(c: KClass<*>): Any? = byName.values.firstOrNull { it::class == c }
}

/** Application 的底层 Context。 */
class RootContext : Context() {
    private val res = Resources(WebDisplay.current())
    override fun getResources() = res
    override fun getAssets() = res.assets
    override fun getApplicationContext(): Context = application
    override fun startActivity(i: Intent) = Activities.start(null, i, -1)
}
class ConfigContext(base: Context, c: Configuration) : ContextWrapper(base) {
    private val res = Resources(Configuration(c))
    override fun getResources() = res
}

object Broadcasts {
    private val l = mutableListOf<Pair<BroadcastReceiver, IntentFilter>>()
    fun register(c: Context, r: BroadcastReceiver?, f: IntentFilter): Intent? {
        if (Intent.ACTION_BATTERY_CHANGED in f.actions) return Battery.intent()
        if (r != null) l += r to f
        return null
    }
    fun unregister(r: BroadcastReceiver) { l.removeAll { it.first === r } }
    fun send(i: Intent) = l.toList().forEach { (r, f) -> if (i.action in f.actions) r.onReceive(appContext(), i) }
}

object Battery {
    private var level = 100; private var charging = true; private var known = false
    fun init() { jsBattery { l, c -> level = l; charging = c; known = true } }
    fun intent() = if (!known) null else Intent(Intent.ACTION_BATTERY_CHANGED).putExtra("level", level).putExtra("scale", 100).putExtra("status", if (charging) 2 else 3).putExtra("plugged", if (charging) 1 else 0)
}
private fun jsBattery(cb: (Int, Boolean) -> Unit): Unit = js("{ if (navigator.getBattery) navigator.getBattery().then(b => { const f = () => cb(Math.round(b.level * 100), b.charging); f(); b.onlevelchange = b.onchargingchange = f; }); }")

object Clipboard { val text: String? get() = Hweb.ui.clipText(); fun write(s: String) = Hweb.ui.copy(s); suspend fun refresh() { Hweb.ui.refreshClip().await<JsAny?>() } }

/** 导航栈里的「伪装图标」：换标签页标题与图标。 */
object LauncherAlias {
    private var current = "com.yenaly.han1meviewer.LauncherAliasDefault"
    fun isEnabled(n: String) = n == current
    fun set(n: String, on: Boolean) {
        if (!on) return
        current = n
        val (title, icon) = when (n.substringAfterLast('.')) {
            "LauncherFakeCalc" -> com.yenaly.han1meviewer.R.string.app_name_fake_calc to "icons/calc.webp"
            "LauncherFakeCornhub" -> com.yenaly.han1meviewer.R.string.app_name_fake_cornhub to "icons/cornhub.webp"
            "LauncherFakeXxt" -> com.yenaly.han1meviewer.R.string.app_name_fake_xxt to "icons/xxt.webp"
            else -> com.yenaly.han1meviewer.R.string.app_launcher_name to "icons/default.webp"
        }
        Hweb.ui.identity(appContext().getString(title), icon)
    }
}

object PlayerVolume {
    private var state by mutableFloatStateOf(1f)
    var value: Float get() = state; set(v) { state = v; Hweb.player.volume(v.toDouble()) }
}
object Brightness { var value = 1f; set(v) { field = v; Hweb.ui.brightness(v.toDouble()) } }
object WakeLock { private val on = mutableSetOf<Any>(); fun set(k: Any, v: Boolean) { if (v) on += k else on -= k; Hweb.ui.wakeLock(on.isNotEmpty()) } }
object Fullscreen { fun enter() = Hweb.ui.enterFullscreen(); fun exit() = Hweb.ui.exitFullscreen(); val active get() = document.asDynamicFullscreen() }
private fun org.w3c.dom.Document.asDynamicFullscreen(): Boolean = jsFull()
private fun jsFull(): Boolean = js("!!document.fullscreenElement")

object ScreenOrientation {
    fun request(o: Int) = Hweb.ui.lockOrientation(when (o) {
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> "landscape"
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE -> "landscape-secondary"
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT -> "portrait"
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT -> "portrait-secondary"
        else -> null
    })
}
/** 屏幕方向（度数含义同 OrientationEventListener：0 竖、90 右横、270 左横）。返回取消函数。 */
fun onScreenOrientation(cb: (Int) -> Unit): () -> Unit = jsOrientation { a -> cb((360 - a) % 360) }
private fun jsOrientation(cb: (Int) -> Unit): () -> Unit = js("{ const s = screen.orientation; if (!s) return () => {}; const f = () => cb(s.angle); s.addEventListener('change', f); return () => s.removeEventListener('change', f); }")

fun pipSupported(): Boolean = jsPip()
private fun jsPip(): Boolean = js("!!document.pictureInPictureEnabled || (typeof HTMLVideoElement !== 'undefined' && 'webkitSetPresentationMode' in HTMLVideoElement.prototype)")
/** 视频画面的宿主元素，位于 Compose 画布下层。fit：contain 保持比例 / fill 铺满。 */
class VideoHost(fit: String) { val js = Hweb.player.host(fit) }

/** 画中画由当前播放器的 <video> 进入；窗口里的播放/暂停由浏览器直接控制视频元素。 */
object Pip {
    var active by mutableStateOf(false); private set
    private var auto = false
    /** 已请求进入画中画、结果尚未返回。 */
    var pending = false
    var params: android.app.PictureInPictureParams? = null
        set(v) { field = v; v?.autoEnter?.takeIf { it != auto }?.let { auto = Hweb.player.autoPip(it) && it } }
    var enterVideo: (() -> Boolean)? = null
    fun enter() = (enterVideo?.invoke() ?: false).also { pending = it }
    /** 离开页面时等画中画请求的结果（浏览器是异步的），返回是否已进入。 */
    suspend fun settle(): Boolean {
        repeat(if (pending || auto) 12 else 0) { if (!active) kotlinx.coroutines.delay(40) }
        pending = false
        return active
    }
    fun onChanged(on: Boolean) {
        if (active == on) return
        active = on
        if (!on) Activities.pipClosed()
        Activities.top()?.let { it.onPictureInPictureModeChanged(on, it.resources.configuration) }
    }
}

object Permissions {
    fun granted(p: String) = p != android.Manifest.permission.POST_NOTIFICATIONS || Hweb.ui.notifyState() == "granted"
    @OptIn(DelicateCoroutinesApi::class)
    fun request(p: String, cb: (Boolean) -> Unit) { if (granted(p)) cb(true) else GlobalScope.launch { cb(Hweb.ui.askNotify().await<JsBoolean>().toBoolean()) } }
}
object Notifications {
    val enabled get() = Hweb.ui.notifyState() == "granted"
    fun show(id: Int, n: Notification) = Hweb.ui.notify(id, n.title, if (n.progressMax > 0 && n.text.isEmpty()) "${n.progress}%" else n.text, "icons/default.webp", n.ongoing) { n.contentIntent?.send() }
    fun cancel(id: Int) = Hweb.ui.cancelNotify(id, false)
    fun cancelOngoing(id: Int) = Hweb.ui.cancelNotify(id, true)
}

@OptIn(DelicateCoroutinesApi::class)
fun pickFile(accept: String, cb: (Uri?) -> Unit) {
    val p = Hweb.files.pick(accept, false)
    GlobalScope.launch {
        val f = p.await<JsArray<JsFile>>().toKList().firstOrNull() ?: return@launch cb(null)
        val path = "/data/cache/picked/${java.util.UUID.randomUUID()}/${f.name}"
        Vfs.mkdirs(path.substringBeforeLast('/'))
        if (f.size.toDouble() > 16 * 1024 * 1024) Vfs.writeBlob(path, f) else Vfs.write(path, f.readBytes())
        cb(vfsUri(path))
    }
}

object Splash {
    var keep: () -> Boolean = { false }
    /** 首帧之后每 50ms 检查一次条件，满足即淡出静态开屏。 */
    fun start() { if (keep()) window.setTimeout({ start(); null }, 50) else window.requestAnimationFrame { document.getElementById("splash")?.let { it.classList.add("gone"); window.setTimeout({ it.remove(); null }, 260) } } }
}

object Online {
    private val s = MutableStateFlow(window.navigator.onLine)
    init { window.addEventListener("online", { s.value = true }); window.addEventListener("offline", { s.value = false }) }
    suspend fun first(p: (Boolean) -> Boolean) { s.first(p) }
}

/** 应用锁：平台验证器。凭据 id 只存本机。 */
@OptIn(DelicateCoroutinesApi::class)
object AppLock {
    private const val KEY = "hv-lock"
    val supported get() = Hweb.ui.lockSupported()
    /** 一直等到验证通过：启动时自动验证一次，失败后由用户点按钮重试。 */
    fun authenticate(title: String, button: String, onSuccess: () -> Unit) { GlobalScope.launch {
        while (true) {
            // 浏览器拒绝时抛出的异常类型不固定，一律算没通过
            val id = runCatching { Hweb.ui.unlock(title, window.localStorage.getItem(KEY)).await<JsString>().toString() }.getOrNull()
            if (id != null) { window.localStorage.setItem(KEY, id); return@launch onSuccess() }
            lockPage(title, button).await<JsAny?>()
        }
    } }
}
private fun lockPage(title: String, button: String): Promise<JsAny?> = js("hweb.lockPage(title, button)")
