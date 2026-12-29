package web

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlin.reflect.KClass
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch

/** Activity 栈：生命周期、结果回传、返回键与外部 Intent 分发。 */
@OptIn(DelicateCoroutinesApi::class)
object Activities {
    private val factories = HashMap<KClass<*>, () -> ComponentActivity>()
    private val stack = mutableStateListOf<ComponentActivity>()
    private val callbacks = HashMap<ComponentActivity, (Int, Intent?) -> Unit>()
    private val app get() = application
    fun <T : ComponentActivity> register(c: KClass<T>, make: () -> T) { factories[c] = make }
    fun create(c: KClass<out ComponentActivity>) = factories.getValue(c)()
    fun top(): ComponentActivity? = stack.lastOrNull()

    fun start(from: Activity?, i: Intent, code: Int, result: ((Int, Intent?) -> Unit)? = null) {
        val target = i.target?.kotlin
        if (target != null) {
            stack.lastOrNull { it::class == target }?.takeIf { it === stack.first() }?.let { root ->  // singleTask 的主页面
                while (stack.last() !== root) finish(stack.last())
                return root.onNewIntent(i)
            }
            return push((factories[target] ?: throw ActivityNotFoundException(target.toString()))(), i, result)
        }
        external(i)
        result?.invoke(Activity.RESULT_CANCELED, null)
    }

    private fun push(a: ComponentActivity, i: Intent, result: ((Int, Intent?) -> Unit)?) {
        if (result != null) callbacks[a] = result
        top()?.let(::toBackground)
        a.intent = i
        a.attach(RootWithNight())
        a.configuration = android.content.res.Configuration(a.resources.configuration)
        stack += a
        a.onCreate(null); a.event(Lifecycle.Event.ON_CREATE); app.callbacks.toList().forEach { it.onActivityCreated(a, null) }
        if (!a.isFinishing) toForeground(a)
    }
    private class RootWithNight : android.content.ContextWrapper(app) {
        private val res = android.content.res.Resources(baseConfig())
        override fun getResources() = res
        override fun getApplicationContext(): android.content.Context = app
    }
    private fun baseConfig() = WebDisplay.current().also(AppCompatDelegate::apply)

    private fun toForeground(a: ComponentActivity) {
        if (!a.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) { a.onStart(); a.event(Lifecycle.Event.ON_START); app.callbacks.toList().forEach { it.onActivityStarted(a) } }
        a.onResume(); a.event(Lifecycle.Event.ON_RESUME); app.callbacks.toList().forEach { it.onActivityResumed(a) }
        focus(a)
    }
    /** 与 Android 一样，获得焦点后才能读剪贴板。 */
    private fun focus(a: ComponentActivity) { GlobalScope.launch { if (document.hasFocus()) { Clipboard.refresh(); if (a === top()) a.onWindowFocusChanged(true) } } }
    private fun pause(a: ComponentActivity): Boolean {
        if (a.lifecycle.currentState != Lifecycle.State.RESUMED) return false
        a.event(Lifecycle.Event.ON_PAUSE); a.onPause(); app.callbacks.toList().forEach { it.onActivityPaused(a) }
        return true
    }
    /** 切走标签页：与按 Home 键一致，能进画中画就只暂停界面，否则整个进入后台。 */
    private fun leave(a: ComponentActivity) {
        a.onUserLeaveHint()
        pause(a)
        GlobalScope.launch { if (!Pip.settle() && jsHidden() && a === top()) toBackground(a) }
    }
    internal fun pipClosed() { if (jsHidden()) top()?.let(::toBackground) }
    private fun toBackground(a: ComponentActivity) {
        if (!pause(a) && a.lifecycle.currentState != Lifecycle.State.STARTED) return
        a.event(Lifecycle.Event.ON_STOP); a.onStop(); app.callbacks.toList().forEach { it.onActivityStopped(a) }
    }

    fun finish(a: Activity) {
        a as ComponentActivity
        if (stack.firstOrNull() === a && stack.size == 1) return Hweb.ui.leave()   // 主页面：离开站点
        if (a.isFinishing) return
        a.isFinishing = true
        toBackground(a)
        stack.remove(a)
        a.event(Lifecycle.Event.ON_DESTROY); a.onDestroy(); a.isDestroyed = true; a.viewModelStore.clear()
        app.callbacks.toList().forEach { it.onActivityDestroyed(a) }
        top()?.let(::toForeground)
        callbacks.remove(a)?.invoke(a.resultCode, a.resultData)
    }
    fun recreate(a: Activity) = Hweb.ui.reload()

    /** 窗口尺寸 / 明暗 / 应用内夜间模式变化。 */
    fun dispatchConfiguration() {
        val c = appContext().resources.configuration; val locale = c.locale
        WebDisplay.fill(c); c.locale = locale
        stack.toList().forEach(::applyConfiguration)
    }

    private fun applyConfiguration(a: ComponentActivity) {
        val c = baseConfig()
        a.resources.updateConfiguration(c, null)
        a.onConfigurationChanged(c)
        a.configuration = c
    }

    fun install(root: () -> ComponentActivity, launch: Intent) {
        window.addEventListener("resize", { dispatchConfiguration() })
        window.matchMedia("(prefers-color-scheme: dark)").addListener { dispatchConfiguration() }
        document.addEventListener("visibilitychange", {
            val a = top()
            if (a != null) if (jsHidden()) leave(a) else { if (Pip.active) Hweb.player.exitPip(); if (a.lifecycle.currentState != Lifecycle.State.RESUMED) toForeground(a) }
        })
        window.addEventListener("focus", { top()?.let(::focus) })
        window.addEventListener("blur", { top()?.onWindowFocusChanged(false) })
        push(root(), launch, null)
        Hweb.ui.guardBack { val a = top(); if (a != null && !a.onKeyDown(android.view.KeyEvent.KEYCODE_BACK, null)) a.onBackPressedDispatcher.onBackPressed(); true }
    }

    // region 外部 Intent

    private fun external(i: Intent) {
        when (i.action) {
            Intent.ACTION_MAIN -> {}   // 重启：随后的 exitProcess 会刷新页面
            Intent.ACTION_CHOOSER -> external(i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!)
            Intent.ACTION_SEND -> share(i)
            Intent.ACTION_INSERT -> if (i.data == CalendarContract.Events.CONTENT_URI) calendar(i) else throw ActivityNotFoundException(i.action)
            Intent.ACTION_VIEW -> view(i)
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "android.settings.PICTURE_IN_PICTURE_SETTINGS" -> toast("请点击地址栏左侧的站点图标，在浏览器的站点设置里管理权限")
            else -> throw ActivityNotFoundException("No Activity found to handle Intent ${i.action}")
        }
    }

    private fun view(i: Intent) {
        val u = i.data ?: throw ActivityNotFoundException()
        val path = ContentResolver.pathOf(u)
        when {
            path != null -> {
                // 先同步开好标签页，避免异步取文件后被当成弹窗拦截
                val name = path.substringAfterLast('/')
                val download = i.type == "application/vnd.android.package-archive"
                val tab = if (download) null else jsOpenBlank()
                GlobalScope.launch {
                    val blob = Vfs.blob(path, mimeOf(name)) ?: return@launch
                    if (download) Hweb.files.save(blob, name) else jsGo(tab, Hweb.files.url(blob))
                }
            }
            u.scheme == "http" || u.scheme == "https" -> Hweb.ui.openTab(if (i.type?.startsWith("video/") == true) proxied(u.toString(), com.yenaly.han1meviewer.constant.HANIME_BASE_URL) else u.toString())
            else -> jsNavigate(u.toString())
        }
    }

    private fun share(i: Intent) { GlobalScope.launch {
        val stream = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        val text = i.getStringExtra(Intent.EXTRA_TEXT)
        val path = stream?.let(ContentResolver::pathOf)
        val name = path?.substringAfterLast('/')
        val blob = path?.let { Vfs.blob(it, mimeOf(it)) }
        if (Hweb.ui.share(null, text, blob, name).await<JsBoolean>().toBoolean()) return@launch
        if (blob != null) Hweb.files.save(blob, name!!)
        if (text != null) { Clipboard.write(text); com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts.show(appContext().getString(com.yenaly.han1meviewer.R.string.copy_to_clipboard)) }
    } }

    private fun calendar(i: Intent) {
        fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString().replace("-", "")
        fun esc(s: String?) = s.orEmpty().replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n")
        val b = i.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0); val e = i.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, b)
        val ics = listOf(
            "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Han1meViewer//Web//ZH", "BEGIN:VEVENT", "UID:${java.util.UUID.randomUUID()}", "DTSTAMP:${day(b)}T000000Z",
            "DTSTART;VALUE=DATE:${day(b)}", "DTEND;VALUE=DATE:${day(e)}", "SUMMARY:${esc(i.getStringExtra(CalendarContract.Events.TITLE))}",
            "DESCRIPTION:${esc(i.getStringExtra(CalendarContract.Events.DESCRIPTION))}", "LOCATION:${esc(i.getStringExtra(CalendarContract.Events.EVENT_LOCATION))}", "TRANSP:TRANSPARENT", "END:VEVENT", "END:VCALENDAR", "",
        ).joinToString("\r\n")
        Hweb.files.save(ics.encodeToByteArray().toBlob("text/calendar"), "event-${day(b)}.ics")
    }
    // endregion

    @Composable
    fun Host() = Box(Modifier.fillMaxSize()) {
        stack.forEachIndexed { index, a ->
            key(a) {
                val enter = remember { Animatable(if (index == 0) 1f else 0f) }
                LaunchedEffect(Unit) { enter.animateTo(1f, tween(260)) }
                val below = index < stack.lastIndex
                // 被盖住的页面保留组合状态但不摆放，等价于 stopped
                Box(Modifier.fillMaxSize().layout { m, c -> val p = m.measure(c); layout(p.width, p.height) { if (!below) p.place(0, 0) } }
                    .graphicsLayer { alpha = enter.value; translationX = (1 - enter.value) * size.width * 0.12f }) { Layer(a) }
            }
        }
    }

    @Composable
    private fun Layer(a: ComponentActivity) {
        val conf = a.configuration
        CompositionLocalProvider(
            LocalContext provides a, LocalActivity provides a, LocalView provides a.window.decorView, LocalConfiguration provides conf,
            LocalDensity provides Density(a.resources.displayMetrics.density, a.resources.configuration.fontScale),
            LocalLifecycleOwner provides a, LocalViewModelStoreOwner provides a, LocalNavigationEventDispatcherOwner provides a,
        ) { a.content?.invoke() }
    }
}
private fun jsHidden(): Boolean = js("document.visibilityState === 'hidden'")
private fun jsOpenBlank(): JsAny? = js("window.open('', '_blank')")
private fun jsGo(w: JsAny?, u: String): Unit = js("{ if (w) w.location.href = u; else window.open(u, '_blank'); }")
private fun jsNavigate(u: String): Unit = js("{ location.href = u; }")
